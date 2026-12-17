//
//  CertificateCardImageProcessor.swift
//  DiveHub
//

import UIKit
import Vision
import CoreImage

nonisolated struct ProcessedCertCard: Sendable {
    let jpegData: Data
    let wasCropped: Bool
}

nonisolated enum CertificateCardImageProcessor {
    private static let cropPadding: CGFloat = 0.02
    private static let quadOutsetFraction: CGFloat = 0.03
    private static let analysisMaxDimension: CGFloat = 1400
    private static let ciContext = CIContext(options: [.useSoftwareRenderer: false])

    /// Fewer rotations for OCR on an already cropped/upright card (keeps quality, saves time).
    nonisolated static func ocrOrientationCandidates(for image: UIImage) -> [UIImage] {
        [image, rotatedHalfTurn(image)]
    }

    /// Reuse one downscaled Vision pass for rectangles + fast text on the oriented frame.
    private struct CardVisionCache {
        let sourceCG: CGImage
        let sourceSize: CGSize
        let analysisCG: CGImage
        let analysisSize: CGSize
        let pixelsPerSourcePoint: CGFloat

        private var rectangles: [VNRectangleObservation]?
        private var fastText: [VNRecognizedTextObservation]?

        init(oriented: UIImage, cgImage: CGImage) {
            sourceCG = cgImage
            sourceSize = CGSize(width: cgImage.width, height: cgImage.height)
            let (analysis, scale) = CertificateCardImageProcessor.analysisImage(from: oriented, cgImage: cgImage)
            guard let analysisCG = analysis.cgImage else {
                self.analysisCG = cgImage
                self.analysisSize = sourceSize
                self.pixelsPerSourcePoint = 1
                return
            }
            self.analysisCG = analysisCG
            self.analysisSize = CGSize(width: analysisCG.width, height: analysisCG.height)
            self.pixelsPerSourcePoint = scale < 1
                ? sourceSize.width / max(self.analysisSize.width, 1)
                : 1
        }

        mutating func rectangleObservations() -> [VNRectangleObservation] {
            if let rectangles { return rectangles }
            let found = CertificateCardImageProcessor.rectangleCandidates(
                in: sourceCG,
                imageSize: sourceSize
            )
            rectangles = found
            return found
        }

        mutating func fastTextObservations() -> [VNRecognizedTextObservation] {
            if let fastText { return fastText }
            fastText = CertificateCardImageProcessor.performFastTextRecognition(
                cgImage: analysisCG
            )
            return fastText ?? []
        }
    }

    nonisolated static func imageFromPhotoData(_ data: Data) -> UIImage? {
        UIImage(data: data)
    }

    nonisolated static func readingOrientationCandidates(for image: UIImage) -> [UIImage] {
        [
            image,
            rotatedHalfTurn(image),
            rotatedQuarterTurn(image, clockwise: true),
            rotatedQuarterTurn(image, clockwise: false),
        ]
    }

    nonisolated static func processCard(fromJPEG jpegData: Data, aggressive: Bool = false) -> ProcessedCertCard {
        guard !jpegData.isEmpty, let image = UIImage(data: jpegData) else {
            return ProcessedCertCard(jpegData: jpegData, wasCropped: false)
        }
        let result = processCardUIImage(from: image, aggressive: aggressive)
        let outputJPEG = result.image.jpegData(compressionQuality: 0.9) ?? jpegData
        return ProcessedCertCard(jpegData: outputJPEG, wasCropped: result.wasCropped)
    }

    nonisolated static func processCard(from image: UIImage, aggressive: Bool = false) -> ProcessedCertCard {
        let inputJPEG = image.jpegData(compressionQuality: 0.95) ?? Data()
        return processCard(fromJPEG: inputJPEG, aggressive: aggressive)
    }

    private struct UIImageProcessResult {
        let image: UIImage
        let wasCropped: Bool
    }

    nonisolated private static func processCardUIImage(from image: UIImage, aggressive: Bool = false) -> UIImageProcessResult {
        let normalized = normalizeOrientation(image)
        let oriented = bestOrientationForReading(normalized)
        guard let cgImage = oriented.cgImage else {
            return UIImageProcessResult(image: oriented, wasCropped: false)
        }

        let imageSize = CGSize(width: cgImage.width, height: cgImage.height)
        var visionCache = CardVisionCache(oriented: oriented, cgImage: cgImage)
        let baseScore = max(
            fastReadableScore(oriented),
            fastReadableScore(
                from: visionCache.fastTextObservations(),
                imageSize: visionCache.analysisSize
            )
        )

        struct CropOption {
            let image: UIImage
            let areaFrac: CGFloat
            let detectScore: CGFloat
        }

        var options: [CropOption] = []
        let rectangles = visionCache.rectangleObservations()
        let maxSkew = rectangles.prefix(6).map(rectangleSkew).max() ?? 0

        if let textCrop = textClusterCrop(from: oriented, imageSize: imageSize, cache: &visionCache) {
            // Loose text unions often leave desk margins; demote when a strong tilted quad exists.
            let textScore: CGFloat = maxSkew > 0.12 ? 0.95 : 1.15
            options.append(CropOption(
                image: textCrop,
                areaFrac: areaFraction(of: textCrop, relativeTo: imageSize),
                detectScore: textScore
            ))
        }

        for observation in rectangles.prefix(6) {
            let rect = axisAlignedBounds(of: observation, imageSize: imageSize)
            let areaFrac = (rect.width * rect.height) / max(1, imageSize.width * imageSize.height)
            guard let padded = paddedRect(rect, imageSize: imageSize),
                  isAcceptableCropRect(padded, imageSize: imageSize),
                  let cropped = crop(oriented, pixelRect: padded) else { continue }
            let skew = rectangleSkew(observation)
            // AABB of a tilted card always includes background corners — demote heavily when skewed.
            let skewPenalty = 1.0 - min(0.65, skew * 1.4)
            options.append(CropOption(
                image: cropped,
                areaFrac: areaFrac,
                detectScore: rectangleSelectionScore(observation: observation, imageSize: imageSize) * skewPenalty
            ))
        }

        if let warped = perspectiveCorrectedCard(
            from: oriented,
            cgImage: cgImage,
            imageSize: imageSize,
            rectangles: rectangles
        ) {
            // Prefer warp when the card is visibly tilted so desk corners don't remain in the crop.
            let warpBoost: CGFloat = 1.2 + min(0.55, maxSkew * 1.5)
            options.append(CropOption(
                image: warped,
                areaFrac: areaFraction(of: warped, relativeTo: imageSize),
                detectScore: warpBoost
            ))
        }

        if let docCrop = documentSegmentationCrop(from: oriented, cgImage: cgImage, imageSize: imageSize) {
            let docScore: CGFloat = maxSkew > 0.12 ? 1.05 : 1.25
            options.append(CropOption(
                image: docCrop,
                areaFrac: areaFraction(of: docCrop, relativeTo: imageSize),
                detectScore: docScore
            ))
        }

        let maxAreaFrac: CGFloat = aggressive ? 0.68 : 0.58
        var bestImage = oriented
        var wasCropped = false

        if let winner = options
            .filter({ $0.areaFrac >= 0.05 && $0.areaFrac <= maxAreaFrac })
            .max(by: { lhs, rhs in
                let lhsRank = lhs.detectScore * areaWeightForCard(lhs.areaFrac)
                let rhsRank = rhs.detectScore * areaWeightForCard(rhs.areaFrac)
                return lhsRank < rhsRank
            }) {
            let cropScore = fastReadableScore(winner.image)
            if shouldPreferCroppedImage(
                cropAreaFrac: winner.areaFrac,
                cropScore: cropScore,
                baseScore: baseScore
            ), isMeaningfulCrop(winner.image, relativeTo: imageSize, relaxed: aggressive) {
                bestImage = winner.image
                wasCropped = true
            }
        }

        if !wasCropped,
           let rectCrop = bestAxisAlignedCardCrop(
            from: oriented,
            imageSize: imageSize,
            rectangles: rectangles,
            relaxed: aggressive
           ) {
            let cropScore = fastReadableScore(rectCrop)
            if shouldPreferCroppedImage(
                cropAreaFrac: areaFraction(of: rectCrop, relativeTo: imageSize),
                cropScore: cropScore,
                baseScore: baseScore
            ) {
                bestImage = rectCrop
                wasCropped = true
            }
        }

        bestImage = finalizeReadingOrientation(bestImage, scale: oriented.scale)

        if wasCropped, !isMeaningfulCrop(bestImage, relativeTo: imageSize, relaxed: aggressive) {
            bestImage = finalizeReadingOrientation(oriented, scale: oriented.scale)
            wasCropped = false
        }

        return UIImageProcessResult(image: bestImage, wasCropped: wasCropped)
    }

    /// Prefer a card-sized subregion over the full desk/keyboard frame even when OCR score is slightly lower.
    nonisolated private static func shouldPreferCroppedImage(
        cropAreaFrac: CGFloat,
        cropScore: CGFloat,
        baseScore: CGFloat
    ) -> Bool {
        guard cropAreaFrac >= 0.05, cropAreaFrac <= 0.68 else { return false }
        if cropAreaFrac <= 0.55 {
            return cropScore >= baseScore * 0.35
        }
        return cropScore > baseScore * 0.85
    }

    /// True when the output is smaller than the source and card-shaped (portrait or landscape).
    nonisolated private static func isMeaningfulCrop(
        _ image: UIImage,
        relativeTo originalSize: CGSize,
        relaxed: Bool = false
    ) -> Bool {
        let frac = cropAreaFraction(image, relativeTo: originalSize)
        guard frac >= (relaxed ? 0.04 : 0.06), frac <= (relaxed ? 0.68 : 0.52) else { return false }
        guard let cg = image.cgImage else { return false }
        let bounds = CGRect(x: 0, y: 0, width: CGFloat(cg.width), height: CGFloat(cg.height))
        let ratio = bounds.width / max(bounds.height, 1)
        guard ratio >= 0.52, ratio <= 2.1 else { return false }
        return cardAspectScore(for: bounds) >= (relaxed ? 0.28 : 0.38)
    }

    nonisolated private static func cropAreaFraction(_ image: UIImage, relativeTo originalSize: CGSize) -> CGFloat {
        guard let cg = image.cgImage else { return 1 }
        let cropArea = CGFloat(cg.width) * CGFloat(cg.height)
        let origArea = max(1, originalSize.width * originalSize.height)
        return cropArea / origArea
    }

    nonisolated private static func clampRectToMaxAreaFraction(
        _ rect: CGRect,
        imageSize: CGSize,
        maxFraction: CGFloat
    ) -> CGRect {
        let maxArea = imageSize.width * imageSize.height * maxFraction
        let currentArea = rect.width * rect.height
        guard currentArea > maxArea, currentArea > 0 else { return rect }
        let scale = sqrt(maxArea / currentArea)
        let newSize = CGSize(width: rect.width * scale, height: rect.height * scale)
        return CGRect(
            x: rect.midX - newSize.width / 2,
            y: rect.midY - newSize.height / 2,
            width: newSize.width,
            height: newSize.height
        )
    }

    /// Smallest high-confidence rectangle — best for card-in-hand photos.
    nonisolated private static func documentSegmentationCrop(
        from image: UIImage,
        cgImage: CGImage,
        imageSize: CGSize
    ) -> UIImage? {
        let request = VNDetectDocumentSegmentationRequest()
        let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
        try? handler.perform([request])
        guard let maskObservation = request.results?.first as? VNPixelBufferObservation else {
            return nil
        }
        guard let pixelRect = boundingBoxInDocumentMask(maskObservation.pixelBuffer) else {
            return nil
        }
        let maskW = CGFloat(CVPixelBufferGetWidth(maskObservation.pixelBuffer))
        let maskH = CGFloat(CVPixelBufferGetHeight(maskObservation.pixelBuffer))
        guard maskW > 0, maskH > 0 else { return nil }
        let scaled = CGRect(
            x: pixelRect.origin.x * (imageSize.width / maskW),
            y: pixelRect.origin.y * (imageSize.height / maskH),
            width: pixelRect.width * (imageSize.width / maskW),
            height: pixelRect.height * (imageSize.height / maskH)
        )
        let padded = paddedRect(scaled, imageSize: imageSize) ?? scaled
        guard isAcceptableCropRect(padded, imageSize: imageSize),
              let cropped = crop(image, pixelRect: padded) else { return nil }
        return cropped
    }

    nonisolated private static func boundingBoxInDocumentMask(_ pixelBuffer: CVPixelBuffer) -> CGRect? {
        CVPixelBufferLockBaseAddress(pixelBuffer, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(pixelBuffer, .readOnly) }

        let width = CVPixelBufferGetWidth(pixelBuffer)
        let height = CVPixelBufferGetHeight(pixelBuffer)
        guard width > 0, height > 0,
              let base = CVPixelBufferGetBaseAddress(pixelBuffer) else { return nil }

        let bytesPerRow = CVPixelBufferGetBytesPerRow(pixelBuffer)
        let step = max(1, min(width, height) / 180)
        var minX = width
        var minY = height
        var maxX = 0
        var maxY = 0
        var hits = 0

        let format = CVPixelBufferGetPixelFormatType(pixelBuffer)
        let isFloat = format == kCVPixelFormatType_OneComponent32Float

        for y in stride(from: 0, to: height, by: step) {
            let row = base.advanced(by: y * bytesPerRow)
            for x in stride(from: 0, to: width, by: step) {
                let value: Int
                if isFloat {
                    let f = row.assumingMemoryBound(to: Float.self)[x]
                    value = f > 0.45 ? 255 : 0
                } else {
                    value = Int(row.assumingMemoryBound(to: UInt8.self)[x])
                }
                guard value > 48 else { continue }
                hits += 1
                minX = min(minX, x)
                minY = min(minY, y)
                maxX = max(maxX, x)
                maxY = max(maxY, y)
            }
        }

        guard hits > 12, maxX > minX, maxY > minY else { return nil }
        let padX = CGFloat(max(4, (maxX - minX) / 20))
        let padY = CGFloat(max(4, (maxY - minY) / 20))
        let boxW = CGFloat(maxX - minX + 1)
        let boxH = CGFloat(maxY - minY + 1)
        let originX = max(0, CGFloat(minX) - padX)
        let originY = max(0, CGFloat(minY) - padY)
        let cropW = min(CGFloat(width) - originX, boxW + padX * 2)
        let cropH = min(CGFloat(height) - originY, boxH + padY * 2)
        return CGRect(x: originX, y: originY, width: cropW, height: cropH)
    }

    nonisolated private static func bestAxisAlignedCardCrop(
        from image: UIImage,
        imageSize: CGSize,
        rectangles: [VNRectangleObservation],
        relaxed: Bool = false
    ) -> UIImage? {
        var best: (image: UIImage, score: CGFloat)?

        for observation in rectangles {
            let rect = axisAlignedBounds(of: observation, imageSize: imageSize)
            let areaFrac = (rect.width * rect.height) / max(1, imageSize.width * imageSize.height)
            let maxFrac: CGFloat = relaxed ? 0.62 : 0.52
            guard areaFrac >= 0.06, areaFrac <= maxFrac else { continue }
            guard let padded = paddedRect(rect, imageSize: imageSize),
                  isAcceptableCropRect(padded, imageSize: imageSize),
                  let cropped = crop(image, pixelRect: padded) else { continue }
            guard isMeaningfulCrop(cropped, relativeTo: imageSize, relaxed: relaxed) else { continue }

            let score = CGFloat(observation.confidence)
                * cardAspectScore(for: rect)
                * areaWeightForCard(areaFrac)
                * (1.1 - areaFrac)
            if best == nil || score > best!.score {
                best = (cropped, score)
            }
        }
        return best?.image
    }

    nonisolated private static func areaFraction(of image: UIImage, relativeTo fullSize: CGSize) -> CGFloat {
        guard let cg = image.cgImage else { return 1 }
        let cropArea = CGFloat(cg.width) * CGFloat(cg.height)
        let fullArea = max(1, fullSize.width * fullSize.height)
        return cropArea / fullArea
    }

    nonisolated static func autoCropCard(from image: UIImage) -> UIImage {
        let card = processCard(from: image)
        return UIImage(data: card.jpegData) ?? image
    }

    nonisolated static func prepareForOCR(from image: UIImage) -> UIImage {
        let card = processCard(from: image)
        return UIImage(data: card.jpegData) ?? image
    }

    // MARK: - Perspective

    nonisolated private static func perspectiveCorrectedCard(
        from image: UIImage,
        cgImage: CGImage,
        imageSize: CGSize,
        rectangles: [VNRectangleObservation]
    ) -> UIImage? {
        var best: UIImage?
        var bestScore: CGFloat = 0

        for observation in rectangles.prefix(4) {
            let rect = axisAlignedBounds(of: observation, imageSize: imageSize)
            let areaFrac = (rect.width * rect.height) / max(1, imageSize.width * imageSize.height)
            for quad in cornerVariants(from: observation, imageSize: imageSize).prefix(2) {
                for variant in [quad, outsetQuad(quad, fraction: quadOutsetFraction)] {
                    guard isValidCardQuad(variant, imageSize: imageSize, strict: false) else { continue }
                    guard let warped = applyPerspectiveCorrection(
                        to: CIImage(cgImage: cgImage),
                        tl: variant.tl, tr: variant.tr, br: variant.br, bl: variant.bl,
                        scale: image.scale
                    ) else { continue }
                    guard isAcceptableCardOutput(warped) else { continue }
                    let geom = CGFloat(observation.confidence)
                        * cardAspectScore(for: rect)
                        * areaWeightForCard(areaFrac)
                    let read = fastReadableScore(warped)
                    let score = geom * 0.45 + read * 0.55
                    if score > bestScore {
                        best = warped
                        bestScore = score
                    }
                }
            }
        }
        return best
    }

    nonisolated private static func applyPerspectiveCorrection(
        to ciImage: CIImage,
        tl: CGPoint,
        tr: CGPoint,
        br: CGPoint,
        bl: CGPoint,
        scale: CGFloat
    ) -> UIImage? {
        guard let filter = CIFilter(name: "CIPerspectiveCorrection") else { return nil }
        filter.setValue(ciImage, forKey: kCIInputImageKey)
        filter.setValue(CIVector(cgPoint: tl), forKey: "inputTopLeft")
        filter.setValue(CIVector(cgPoint: tr), forKey: "inputTopRight")
        filter.setValue(CIVector(cgPoint: br), forKey: "inputBottomRight")
        filter.setValue(CIVector(cgPoint: bl), forKey: "inputBottomLeft")

        guard let output = filter.outputImage else { return nil }
        let extent = output.extent.integral
        guard extent.width > 64, extent.height > 64 else { return nil }
        let translated = output.transformed(by: CGAffineTransform(translationX: -extent.origin.x, y: -extent.origin.y))
        let renderRect = CGRect(origin: .zero, size: extent.size)
        guard let outCG = ciContext.createCGImage(translated, from: renderRect) else { return nil }
        return UIImage(cgImage: outCG, scale: scale, orientation: .up)
    }

    private struct CardQuad {
        let tl: CGPoint
        let tr: CGPoint
        let br: CGPoint
        let bl: CGPoint
    }

    nonisolated private static func cornerVariants(
        from observation: VNRectangleObservation,
        imageSize: CGSize
    ) -> [CardQuad] {
        let geometric = geometricCorners(from: observation, imageSize: imageSize)
        let native = nativeCorners(from: observation, imageSize: imageSize)
        return [geometric, swapLeftRight(geometric), native, swapLeftRight(native)]
    }

    nonisolated private static func swapLeftRight(_ quad: CardQuad) -> CardQuad {
        CardQuad(tl: quad.tr, tr: quad.tl, br: quad.bl, bl: quad.br)
    }

    nonisolated private static func nativeCorners(
        from observation: VNRectangleObservation,
        imageSize: CGSize
    ) -> CardQuad {
        CardQuad(
            tl: visionPointToCI(observation.topLeft, imageSize: imageSize),
            tr: visionPointToCI(observation.topRight, imageSize: imageSize),
            br: visionPointToCI(observation.bottomRight, imageSize: imageSize),
            bl: visionPointToCI(observation.bottomLeft, imageSize: imageSize)
        )
    }

    nonisolated private static func geometricCorners(
        from observation: VNRectangleObservation,
        imageSize: CGSize
    ) -> CardQuad {
        let labeled = [
            visionPointToTopLeft(observation.topLeft, imageSize: imageSize),
            visionPointToTopLeft(observation.topRight, imageSize: imageSize),
            visionPointToTopLeft(observation.bottomRight, imageSize: imageSize),
            visionPointToTopLeft(observation.bottomLeft, imageSize: imageSize),
        ]

        let sortedByY = labeled.sorted { $0.y < $1.y }
        let top = Array(sortedByY.prefix(2)).sorted { $0.x < $1.x }
        let bottom = Array(sortedByY.suffix(2)).sorted { $0.x < $1.x }

        return CardQuad(
            tl: topLeftToCI(top[0], imageSize: imageSize),
            tr: topLeftToCI(top[1], imageSize: imageSize),
            br: topLeftToCI(bottom[1], imageSize: imageSize),
            bl: topLeftToCI(bottom[0], imageSize: imageSize)
        )
    }

    nonisolated private static func outsetQuad(_ quad: CardQuad, fraction: CGFloat) -> CardQuad {
        let cx = (quad.tl.x + quad.tr.x + quad.br.x + quad.bl.x) / 4
        let cy = (quad.tl.y + quad.tr.y + quad.br.y + quad.bl.y) / 4
        func push(_ point: CGPoint) -> CGPoint {
            CGPoint(x: point.x + (point.x - cx) * fraction, y: point.y + (point.y - cy) * fraction)
        }
        return CardQuad(tl: push(quad.tl), tr: push(quad.tr), br: push(quad.br), bl: push(quad.bl))
    }

    /// Reject degenerate perspective outputs (narrow strips, wrong aspect).
    nonisolated private static func isAcceptableCardOutput(_ image: UIImage) -> Bool {
        guard let cg = image.cgImage else { return false }
        let width = CGFloat(cg.width)
        let height = CGFloat(cg.height)
        guard min(width, height) > 90 else { return false }
        let ratio = max(width, height) / min(width, height)
        return ratio >= 1.0 && ratio <= 2.2
    }

    nonisolated private static func finalizeReadingOrientation(_ image: UIImage, scale: CGFloat) -> UIImage {
        var candidates = readingOrientationCandidates(for: image)
        if let flipped = flipHorizontally(image, scale: scale) {
            candidates.append(flipped)
        }
        if let flippedHalf = flipHorizontally(rotatedHalfTurn(image), scale: scale) {
            candidates.append(flippedHalf)
        }

        let fastWinner = candidates.max(by: { fastReadableScore($0) < fastReadableScore($1) }) ?? image
        if fastReadableScore(fastWinner) >= fastReadableScore(image) * 1.15 {
            return fastWinner
        }

        if let accurateWinner = accurateBestOrientation(from: candidates) {
            return accurateWinner
        }
        return fastWinner
    }

    nonisolated private static func accurateBestOrientation(from candidates: [UIImage]) -> UIImage? {
        var bestImage: UIImage?
        var bestScore: CGFloat = 0
        for candidate in candidates {
            let score = accurateReadableScore(candidate)
            if score > bestScore {
                bestScore = score
                bestImage = candidate
            }
        }
        return bestImage
    }

    nonisolated private static func accurateReadableScore(_ image: UIImage) -> CGFloat {
        guard let cg = image.cgImage else { return 0 }
        let (analysis, _) = analysisImage(from: image, cgImage: cg)
        guard let analysisCG = analysis.cgImage else { return 0 }

        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true

        let handler = VNImageRequestHandler(cgImage: analysisCG, options: [:])
        try? handler.perform([request])

        guard let observations = request.results, !observations.isEmpty else { return 0 }

        var score: CGFloat = 0
        for observation in observations {
            guard let text = observation.topCandidates(1).first?.string else { continue }
            score += CGFloat(observation.confidence)
            let upper = text.uppercased()
            if upper.contains("DIVER") || upper.contains("TDI") || upper.contains("PADI") { score += 3 }
            if upper.contains("CERT") || upper.contains("ADVANCED") { score += 2 }
        }
        return score
    }

    nonisolated private static func flipHorizontally(_ image: UIImage, scale: CGFloat) -> UIImage? {
        guard let cg = image.cgImage else { return nil }
        let width = CGFloat(cg.width)
        let height = CGFloat(cg.height)
        let format = UIGraphicsImageRendererFormat()
        format.scale = scale
        return UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { ctx in
            let context = ctx.cgContext
            context.translateBy(x: width, y: 0)
            context.scaleBy(x: -1, y: 1)
            context.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        }
    }

    // MARK: - Orientation

    nonisolated private static func bestOrientationForReading(_ image: UIImage) -> UIImage {
        let candidates = [
            image,
            rotatedQuarterTurn(image, clockwise: true),
            rotatedQuarterTurn(image, clockwise: false),
            rotatedHalfTurn(image),
        ]
        return candidates.max(by: { orientationScore(for: $0) < orientationScore(for: $1) }) ?? image
    }

    nonisolated private static func orientationScore(for image: UIImage) -> CGFloat {
        guard let cg = image.cgImage else { return 0 }
        let (analysis, _) = analysisImage(from: image, cgImage: cg)
        guard let analysisCG = analysis.cgImage else { return 0 }
        let size = CGSize(width: analysisCG.width, height: analysisCG.height)

        var score = fastReadableScore(analysis) * 10

        if let observation = rectangleCandidates(in: analysisCG, imageSize: size).first {
            let rect = axisAlignedBounds(of: observation, imageSize: size)
            let areaFrac = (rect.width * rect.height) / max(1, size.width * size.height)
            score += CGFloat(observation.confidence) * cardAspectScore(for: rect) * areaWeightForCard(areaFrac) * 8
        }

        score += cardAspectScore(for: CGRect(origin: .zero, size: size)) * 2
        if size.width >= size.height {
            score += 1
        }
        return score
    }

    nonisolated private static func performFastTextRecognition(cgImage: CGImage) -> [VNRecognizedTextObservation]? {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .fast
        request.usesLanguageCorrection = false
        let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
        try? handler.perform([request])
        return request.results
    }

    nonisolated private static func fastReadableScore(
        from observations: [VNRecognizedTextObservation],
        imageSize: CGSize
    ) -> CGFloat {
        guard !observations.isEmpty else { return 0 }
        var score: CGFloat = 0
        for observation in observations {
            guard let text = observation.topCandidates(1).first?.string else { continue }
            let upper = text.uppercased()
            let conf = CGFloat(observation.confidence)
            let box = observation.boundingBox
            let horizontalBonus: CGFloat = box.width >= box.height ? 1.3 : 0.45
            score += conf * horizontalBonus
            if upper.contains("DIVER") || upper.contains("NITROX") || upper.contains("WATER") { score += 2 }
            if upper.contains("TDI") || upper.contains("PADI") || upper.contains("SDI") { score += 2.5 }
            if upper.contains("ADVANCED") || upper.contains("OPEN") { score += 1.5 }
            if text.range(of: #"\d{4}[-/.]\d{1,2}[-/.]\d{1,2}"#, options: .regularExpression) != nil { score += 2 }
        }
        return score
    }

    nonisolated private static func fastReadableScore(_ image: UIImage) -> CGFloat {
        guard let cg = image.cgImage else { return 0 }
        let (analysis, _) = analysisImage(from: image, cgImage: cg)
        guard let analysisCG = analysis.cgImage else { return 0 }
        let observations = performFastTextRecognition(cgImage: analysisCG) ?? []
        return fastReadableScore(
            from: observations,
            imageSize: CGSize(width: analysisCG.width, height: analysisCG.height)
        )
    }

    nonisolated static func normalizeOrientation(_ image: UIImage) -> UIImage {
        guard image.imageOrientation != .up else { return image }
        let format = UIGraphicsImageRendererFormat()
        format.scale = image.scale
        format.opaque = true
        return UIGraphicsImageRenderer(size: image.size, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: image.size))
        }
    }

    nonisolated private static func analysisImage(from image: UIImage, cgImage: CGImage) -> (UIImage, CGFloat) {
        let width = CGFloat(cgImage.width)
        let height = CGFloat(cgImage.height)
        let maxSide = max(width, height)
        guard maxSide > analysisMaxDimension else { return (image, 1) }

        let scale = analysisMaxDimension / maxSide
        let target = CGSize(width: floor(width * scale), height: floor(height * scale))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let downsampled = UIGraphicsImageRenderer(size: target, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: target))
        }
        return (downsampled, scale)
    }

    nonisolated private static func rotatedQuarterTurn(_ image: UIImage, clockwise: Bool) -> UIImage {
        guard let cg = image.cgImage else { return image }
        let inW = CGFloat(cg.width)
        let inH = CGFloat(cg.height)
        let outSize = CGSize(width: inH, height: inW)

        let format = UIGraphicsImageRendererFormat()
        format.scale = image.scale
        return UIGraphicsImageRenderer(size: outSize, format: format).image { ctx in
            let context = ctx.cgContext
            if clockwise {
                context.translateBy(x: outSize.width, y: 0)
                context.rotate(by: .pi / 2)
            } else {
                context.translateBy(x: 0, y: outSize.height)
                context.rotate(by: -.pi / 2)
            }
            context.draw(cg, in: CGRect(x: 0, y: 0, width: inW, height: inH))
        }
    }

    nonisolated private static func rotatedHalfTurn(_ image: UIImage) -> UIImage {
        guard let cg = image.cgImage else { return image }
        let inW = CGFloat(cg.width)
        let inH = CGFloat(cg.height)

        let format = UIGraphicsImageRendererFormat()
        format.scale = image.scale
        return UIGraphicsImageRenderer(size: CGSize(width: inW, height: inH), format: format).image { ctx in
            let context = ctx.cgContext
            context.translateBy(x: inW, y: inH)
            context.rotate(by: .pi)
            context.draw(cg, in: CGRect(x: 0, y: 0, width: inW, height: inH))
        }
    }

    // MARK: - Detection

    nonisolated private static func axisAlignedCrop(
        from image: UIImage,
        cgImage: CGImage,
        imageSize: CGSize
    ) -> UIImage? {
        guard let observation = rectangleCandidates(in: cgImage, imageSize: imageSize).first else {
            return nil
        }
        let rect = paddedRect(axisAlignedBounds(of: observation, imageSize: imageSize), imageSize: imageSize)
        guard let rect, isAcceptableCropRect(rect, imageSize: imageSize) else { return nil }
        guard let cropped = crop(image, pixelRect: rect) else { return nil }
        return isAcceptableCardOutput(cropped) ? cropped : crop(image, pixelRect: rect)
    }

    /// Crop around clustered certificate text when the card is small in a desk/keyboard photo.
    nonisolated private static func textClusterCrop(
        from image: UIImage,
        imageSize: CGSize,
        cache: inout CardVisionCache
    ) -> UIImage? {
        let observations = cache.fastTextObservations()
        guard !observations.isEmpty else { return nil }

        let analysisSize = cache.analysisSize
        let scale = cache.pixelsPerSourcePoint

        var union: CGRect?
        var hits = 0
        for observation in observations {
            guard let text = observation.topCandidates(1).first?.string else { continue }
            let upper = text.uppercased()
            let certLike = observation.confidence > 0.28
                || upper.contains("TDI")
                || upper.contains("PADI")
                || upper.contains("SDI")
                || upper.contains("DIVER")
                || upper.contains("NITROX")
                || upper.contains("ADVANCED")
                || upper.contains("CERT")
                || upper.contains("INST")
                || upper.contains("MEMBER")
                || upper.contains("RATING")
                || text.range(of: #"\d{4,}"#, options: .regularExpression) != nil
                || text.range(of: #"\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}"#, options: .regularExpression) != nil
            guard certLike else { continue }

            let box = visionBoundingBoxToTopLeftPixels(observation.boundingBox, imageSize: analysisSize)
            hits += 1
            union = union.map { $0.union(box) } ?? box
        }

        if union == nil {
            var looseHits = 0
            for observation in observations where observation.confidence > 0.18 {
                guard observation.topCandidates(1).first?.string != nil else { continue }
                let box = visionBoundingBoxToTopLeftPixels(observation.boundingBox, imageSize: analysisSize)
                looseHits += 1
                union = union.map { $0.union(box) } ?? box
            }
            guard looseHits >= 2, union != nil else { return nil }
        }

        guard var union else { return nil }

        union = CGRect(
            x: union.origin.x * scale,
            y: union.origin.y * scale,
            width: union.width * scale,
            height: union.height * scale
        )

        union = expandRectAsymmetric(union, horizontal: 0.12, vertical: 0.08)
        union = expandToCardAspect(union)
        union = clampRectToMaxAreaFraction(union, imageSize: imageSize, maxFraction: 0.42)
        union = paddedRect(union, imageSize: imageSize) ?? union
        guard isAcceptableCropRect(union, imageSize: imageSize),
              let cropped = crop(image, pixelRect: union),
              isMeaningfulCrop(cropped, relativeTo: imageSize) else { return nil }
        return cropped
    }

    nonisolated private static func rectangleCandidates(in cgImage: CGImage, imageSize: CGSize) -> [VNRectangleObservation] {
        let request = VNDetectRectanglesRequest()
        request.minimumAspectRatio = 0.45
        request.maximumAspectRatio = 2.0
        request.minimumSize = 0.08
        request.maximumObservations = 16
        request.minimumConfidence = 0.2
        request.quadratureTolerance = 35

        let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
        try? handler.perform([request])

        guard let observations = request.results, !observations.isEmpty else { return [] }

        return observations
            .map { observation -> (VNRectangleObservation, CGFloat, CGFloat) in
                let rect = axisAlignedBounds(of: observation, imageSize: imageSize)
                let areaFrac = (rect.width * rect.height) / max(1, imageSize.width * imageSize.height)
                let score = rectangleSelectionScore(observation: observation, imageSize: imageSize)
                    * (areaFrac <= 0.50 ? (1.15 - areaFrac * 0.8) : 0.35)
                return (observation, score, areaFrac)
            }
            .filter {
                $0.1 > 0.18
                    && $0.2 >= 0.06
                    && $0.2 <= 0.55
                    && isReasonableCardSize(axisAlignedBounds(of: $0.0, imageSize: imageSize), imageSize: imageSize)
            }
            .sorted { lhs, rhs in
                if abs(lhs.1 - rhs.1) > 0.05 { return lhs.1 > rhs.1 }
                return lhs.2 < rhs.2
            }
            .map(\.0)
    }

    nonisolated private static func rectangleSelectionScore(
        observation: VNRectangleObservation,
        imageSize: CGSize
    ) -> CGFloat {
        let rect = axisAlignedBounds(of: observation, imageSize: imageSize)
        let areaFrac = (rect.width * rect.height) / max(1, imageSize.width * imageSize.height)
        return CGFloat(observation.confidence) * cardAspectScore(for: rect) * areaWeightForCard(areaFrac)
    }

    /// Prefer card-sized regions; penalize keyboard / full-frame rectangles.
    nonisolated private static func areaWeightForCard(_ areaFrac: CGFloat) -> CGFloat {
        if areaFrac < 0.05 { return 0 }
        if areaFrac <= 0.42 {
            let peak: CGFloat = 0.24
            return max(0.35, 1 - abs(areaFrac - peak) * 2.2)
        }
        if areaFrac <= 0.62 { return max(0.08, 0.55 - (areaFrac - 0.42) * 2.2) }
        return max(0.02, 0.18 - (areaFrac - 0.62) * 1.2)
    }

    nonisolated private static func visionBoundingBoxToTopLeftPixels(_ box: CGRect, imageSize: CGSize) -> CGRect {
        let x = box.minX * imageSize.width
        let y = (1 - box.maxY) * imageSize.height
        let width = box.width * imageSize.width
        let height = box.height * imageSize.height
        return CGRect(x: x, y: y, width: width, height: height)
    }

    nonisolated private static func expandRect(_ rect: CGRect, fraction: CGFloat) -> CGRect {
        expandRectAsymmetric(rect, horizontal: fraction, vertical: fraction)
    }

    nonisolated private static func expandRectAsymmetric(
        _ rect: CGRect,
        horizontal: CGFloat,
        vertical: CGFloat
    ) -> CGRect {
        let padX = rect.width * horizontal
        let padY = rect.height * vertical
        return rect.insetBy(dx: -padX, dy: -padY)
    }

    nonisolated private static func expandToCardAspect(_ rect: CGRect) -> CGRect {
        guard rect.width > 0, rect.height > 0 else { return rect }
        let ratio = rect.width / rect.height
        let target: CGFloat = ratio >= 1 ? 1.586 : 0.631
        var r = rect
        if ratio < target {
            let newWidth = r.height * target
            r.origin.x -= (newWidth - r.width) / 2
            r.size.width = newWidth
        } else if ratio > target {
            let newHeight = r.width / target
            r.origin.y -= (newHeight - r.height) / 2
            r.size.height = newHeight
        }
        return r
    }

    nonisolated private static func isAcceptableCropRect(_ rect: CGRect, imageSize: CGSize) -> Bool {
        guard rect.width > 48, rect.height > 48 else { return false }
        let ratio = rect.width / max(rect.height, 1)
        let areaFrac = (rect.width * rect.height) / max(1, imageSize.width * imageSize.height)
        guard areaFrac >= 0.04, areaFrac <= 0.55 else { return false }
        guard ratio >= 0.55, ratio <= 2.05 else { return false }
        return cardAspectScore(for: rect) >= 0.28
    }

    nonisolated private static func isValidCardQuad(_ quad: CardQuad, imageSize: CGSize, strict: Bool) -> Bool {
        let tl = quad.tl, tr = quad.tr, br = quad.br, bl = quad.bl
        let area = quadArea(tl, tr, br, bl)
        let imageArea = imageSize.width * imageSize.height
        guard imageArea > 0 else { return false }
        let fraction = area / imageArea
        // Use true quad area (not AABB): tilted cards inflate AABB and previously rejected good warps.
        guard fraction >= 0.05, fraction <= 0.85 else { return false }

        let bounds = axisAlignedBoundsFromCIPoints([tl, tr, br, bl], imageSize: imageSize)
        let aabbFrac = (bounds.width * bounds.height) / imageArea
        guard aabbFrac >= 0.05, aabbFrac <= 0.92 else { return false }
        let aabbRatio = bounds.width / max(bounds.height, 1)
        guard aabbRatio >= 0.45, aabbRatio <= 2.4 else { return false }

        let widthTop = hypot(tr.x - tl.x, tr.y - tl.y)
        let widthBottom = hypot(br.x - bl.x, br.y - bl.y)
        let heightLeft = hypot(bl.x - tl.x, bl.y - tl.y)
        let heightRight = hypot(br.x - tr.x, br.y - tr.y)
        let minSide = strict ? 70.0 : 40.0
        guard min(widthTop, widthBottom) > minSide, min(heightLeft, heightRight) > minSide * 0.5 else { return false }

        let widthRatio = min(widthTop, widthBottom) / max(widthTop, widthBottom)
        let heightRatio = min(heightLeft, heightRight) / max(heightLeft, heightRight)
        let minRatio = strict ? 0.55 : 0.40
        return widthRatio > minRatio && heightRatio > minRatio
    }

    /// How much the AABB inflates vs the true quad (0 ≈ axis-aligned, higher ≈ tilted).
    nonisolated private static func rectangleSkew(_ observation: VNRectangleObservation) -> CGFloat {
        let points = [
            observation.topLeft,
            observation.topRight,
            observation.bottomRight,
            observation.bottomLeft,
        ]
        let xs = points.map(\.x)
        let ys = points.map(\.y)
        let aabbW = (xs.max() ?? 0) - (xs.min() ?? 0)
        let aabbH = (ys.max() ?? 0) - (ys.min() ?? 0)
        let aabbArea = max(aabbW * aabbH, 1e-9)
        let quad = abs(
            (points[0].x * points[1].y - points[1].x * points[0].y)
                + (points[1].x * points[2].y - points[2].x * points[1].y)
                + (points[2].x * points[3].y - points[3].x * points[2].y)
                + (points[3].x * points[0].y - points[0].x * points[3].y)
        ) / 2
        guard quad > 1e-9 else { return 0 }
        return max(0, (aabbArea / quad) - 1)
    }

    nonisolated private static func axisAlignedBounds(of observation: VNRectangleObservation, imageSize: CGSize) -> CGRect {
        let points = [observation.topLeft, observation.topRight, observation.bottomRight, observation.bottomLeft]
        let pixels = points.map { visionPointToTopLeft($0, imageSize: imageSize) }
        let xs = pixels.map(\.x)
        let ys = pixels.map(\.y)
        return CGRect(
            x: xs.min() ?? 0,
            y: ys.min() ?? 0,
            width: (xs.max() ?? imageSize.width) - (xs.min() ?? 0),
            height: (ys.max() ?? imageSize.height) - (ys.min() ?? 0)
        )
    }

    nonisolated private static func axisAlignedBoundsFromCIPoints(_ points: [CGPoint], imageSize: CGSize) -> CGRect {
        let topLeftPoints = points.map { CGPoint(x: $0.x, y: imageSize.height - $0.y) }
        let xs = topLeftPoints.map(\.x)
        let ys = topLeftPoints.map(\.y)
        return CGRect(
            x: xs.min() ?? 0,
            y: ys.min() ?? 0,
            width: (xs.max() ?? 0) - (xs.min() ?? 0),
            height: (ys.max() ?? 0) - (ys.min() ?? 0)
        )
    }

    nonisolated private static func quadArea(_ tl: CGPoint, _ tr: CGPoint, _ br: CGPoint, _ bl: CGPoint) -> CGFloat {
        abs((tl.x * tr.y - tr.x * tl.y) + (tr.x * br.y - br.x * tr.y)
            + (br.x * bl.y - bl.x * br.y) + (bl.x * tl.y - tl.x * bl.y)) / 2
    }

    nonisolated private static func cardAspectScore(for rect: CGRect) -> CGFloat {
        guard rect.height > 0 else { return 0 }
        let ratio = rect.width / rect.height
        let targets: [CGFloat] = [1.586, 0.631, 1.4, 0.71]
        let delta = targets.map { abs(ratio - $0) }.min() ?? 2
        return max(0, 1 - delta)
    }

    nonisolated private static func isReasonableCardSize(_ rect: CGRect, imageSize: CGSize) -> Bool {
        let fraction = (rect.width * rect.height) / max(1, imageSize.width * imageSize.height)
        return fraction >= 0.06 && fraction <= 0.55
    }

    // MARK: - Geometry

    nonisolated private static func visionPointToCI(_ point: CGPoint, imageSize: CGSize) -> CGPoint {
        CGPoint(x: point.x * imageSize.width, y: point.y * imageSize.height)
    }

    nonisolated private static func topLeftToCI(_ point: CGPoint, imageSize: CGSize) -> CGPoint {
        CGPoint(x: point.x, y: imageSize.height - point.y)
    }

    nonisolated private static func visionPointToTopLeft(_ point: CGPoint, imageSize: CGSize) -> CGPoint {
        CGPoint(x: point.x * imageSize.width, y: (1 - point.y) * imageSize.height)
    }

    nonisolated private static func paddedRect(_ rect: CGRect?, imageSize: CGSize) -> CGRect? {
        guard var rect else { return nil }
        let padX = rect.width * cropPadding
        let padY = rect.height * cropPadding
        rect = rect.insetBy(dx: -padX, dy: -padY)
        return clamp(rect, to: CGRect(origin: .zero, size: imageSize))
    }

    nonisolated private static func clamp(_ rect: CGRect, to bounds: CGRect) -> CGRect {
        var r = rect
        if r.minX < bounds.minX { r.origin.x = bounds.minX }
        if r.minY < bounds.minY { r.origin.y = bounds.minY }
        if r.maxX > bounds.maxX { r.size.width = bounds.maxX - r.minX }
        if r.maxY > bounds.maxY { r.size.height = bounds.maxY - r.minY }
        return r.integral
    }

    nonisolated private static func crop(_ image: UIImage, pixelRect: CGRect) -> UIImage? {
        guard let cg = image.cgImage else { return nil }
        let bounds = CGRect(x: 0, y: 0, width: cg.width, height: cg.height)
        let rect = clamp(pixelRect, to: bounds)
        guard rect.width > 32, rect.height > 32,
              let cropped = cg.cropping(to: rect) else { return nil }
        return UIImage(cgImage: cropped, scale: image.scale, orientation: .up)
    }
}

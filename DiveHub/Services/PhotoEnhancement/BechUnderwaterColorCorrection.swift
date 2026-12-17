//
//  BechUnderwaterColorCorrection.swift
//  DiveHub
//
//  On-device port of Nikolaj Bech underwater color correction
//  (https://github.com/nikolajbech/underwater-image-color-correction)
//  matching backend/underwater-vision-module process_bgr_uint8.
//

import Accelerate
import CoreGraphics
import ImageIO
import UIKit
import UniformTypeIdentifiers

/// Classical Bech restore: histogram → 4×5 color matrix → optional blend.
nonisolated enum BechUnderwaterColorCorrection {
    /// Server `/v1/process/photo` default when the client omits `strength`.
    static let defaultStrength: Double = 1.0
    /// Matches Python `cv2.IMWRITE_JPEG_QUALITY = 92`.
    static let outputJPEGQuality: CGFloat = 0.92

    static func processJPEG(_ jpeg: Data, strength: Double = defaultStrength) -> Data? {
        guard let image = UIImage(data: jpeg) else { return nil }
        return processUIImage(image, strength: strength)
    }

    static func processUIImage(_ image: UIImage, strength: Double = defaultStrength) -> Data? {
        guard let ui = enhanceImage(image, strength: strength), let cg = ui.cgImage else { return nil }
        return encodeJPEG(cgImage: cg, quality: outputJPEGQuality)
    }

    /// Full Bech on a bitmap (no JPEG). Used for video keyframes.
    static func enhanceImage(_ image: UIImage, strength: Double = defaultStrength) -> UIImage? {
        guard var rgba = RGBABuffer(image: image) else { return nil }
        applyBech(to: &rgba.pixels, width: rgba.width, height: rgba.height, strength: strength)
        guard let cg = rgba.makeCGImage() else { return nil }
        return UIImage(cgImage: cg)
    }

    /// Full Bech on packed BGRA (row-major, 4 bytes/pixel). Same as `process_bgr_uint8`.
    static func enhancePackedBGRA(_ pixels: inout [UInt8], width: Int, height: Int, strength: Double = defaultStrength) {
        let count = width * height
        guard count > 0, pixels.count >= count * 4 else { return }
        var rgba = [UInt8](repeating: 0, count: count * 4)
        for i in 0..<count {
            let o = i * 4
            rgba[o] = pixels[o + 2]
            rgba[o + 1] = pixels[o + 1]
            rgba[o + 2] = pixels[o]
            rgba[o + 3] = pixels[o + 3]
        }
        applyBech(to: &rgba, width: width, height: height, strength: strength)
        for i in 0..<count {
            let o = i * 4
            pixels[o] = rgba[o + 2]
            pixels[o + 1] = rgba[o + 1]
            pixels[o + 2] = rgba[o]
            pixels[o + 3] = rgba[o + 3]
        }
    }

    static func colorFilterMatrix(from images: [UIImage]) -> [Double]? {
        var all: [UInt8] = []
        for image in images {
            guard let buf = RGBABuffer(image: image) else { continue }
            all.append(contentsOf: buf.pixels)
        }
        let n = all.count / 4
        guard n > 0 else { return nil }
        return colorFilterMatrix(pixels: all, width: n, height: 1)
    }

    // MARK: - Algorithm (JS getColorFilterMatrix + README apply loop)

    /// Fast path for video: same matrix + magenta fold as photos, no per-frame histogram.
    static func applyBechMatrix(
        bgra: UnsafeMutableRawPointer,
        width: Int,
        height: Int,
        bytesPerRow: Int,
        matrix: [Double],
        strength: Double
    ) {
        guard width > 0, height > 0, matrix.count >= 15 else { return }
        let f0 = matrix[0], f1 = matrix[1], f2 = matrix[2], f4 = matrix[4]
        let f6 = matrix[6], f9 = matrix[9]
        let f12 = matrix[12], f14 = matrix[14]
        let s = min(1.0, max(0.0, strength))
        let blend = s < 1.0
        DispatchQueue.concurrentPerform(iterations: height) { y in
            let row = bgra.advanced(by: y * bytesPerRow).assumingMemoryBound(to: UInt8.self)
            for x in 0..<width {
                let p = x &* 4
                let b = Double(row[p])
                let g = Double(row[p &+ 1])
                let r = Double(row[p &+ 2])
                var nr = min(255.0, max(0.0, r * f0 + g * f1 + b * f2 + f4 * 255.0))
                var ng = min(255.0, max(0.0, g * f6 + f9 * 255.0))
                var nb = min(255.0, max(0.0, b * f12 + f14 * 255.0))
                let mag = min(nr, nb) - ng
                if mag > 6.0 {
                    let w = min(1.0, max(0.0, (mag - 6.0) / 18.0))
                    let magW = mag * w
                    nr = max(0.0, nr - magW)
                    ng = min(255.0, ng + magW * 0.45)
                }
                if blend {
                    nr = s * nr + (1.0 - s) * r
                    ng = s * ng + (1.0 - s) * g
                    nb = s * nb + (1.0 - s) * b
                }
                row[p] = UInt8(min(255.0, max(0.0, nb.rounded())))
                row[p &+ 1] = UInt8(min(255.0, max(0.0, ng.rounded())))
                row[p &+ 2] = UInt8(min(255.0, max(0.0, nr.rounded())))
            }
        }
    }

    /// Full photo Bech on a BGRA pixel buffer (same 8-bit path as JPEG / OpenCV).
    static func applyBech(
        bgra: UnsafeMutableRawPointer,
        width: Int,
        height: Int,
        bytesPerRow: Int,
        strength: Double
    ) {
        let count = width * height
        guard count > 0, width > 0, height > 0 else { return }
        var rgba = [UInt8](repeating: 0, count: count * 4)
        rgba.withUnsafeMutableBytes { dstRaw in
            guard let dst = dstRaw.baseAddress else { return }
            var srcBuf = vImage_Buffer(
                data: bgra,
                height: vImagePixelCount(height),
                width: vImagePixelCount(width),
                rowBytes: bytesPerRow
            )
            var dstBuf = vImage_Buffer(
                data: dst,
                height: vImagePixelCount(height),
                width: vImagePixelCount(width),
                rowBytes: width * 4
            )
            var map: [UInt8] = [2, 1, 0, 3]
            vImagePermuteChannels_ARGB8888(&srcBuf, &dstBuf, &map, vImage_Flags(kvImageNoFlags))
        }
        applyBech(to: &rgba, width: width, height: height, strength: strength)
        rgba.withUnsafeMutableBytes { srcRaw in
            guard let src = srcRaw.baseAddress else { return }
            var srcBuf = vImage_Buffer(
                data: src,
                height: vImagePixelCount(height),
                width: vImagePixelCount(width),
                rowBytes: width * 4
            )
            var dstBuf = vImage_Buffer(
                data: bgra,
                height: vImagePixelCount(height),
                width: vImagePixelCount(width),
                rowBytes: bytesPerRow
            )
            var map: [UInt8] = [2, 1, 0, 3]
            vImagePermuteChannels_ARGB8888(&srcBuf, &dstBuf, &map, vImage_Flags(kvImageNoFlags))
        }
    }

    static func applyBech(to pixels: inout [UInt8], width: Int, height: Int, strength: Double) {
        let count = width * height
        guard count > 0, pixels.count >= count * 4 else { return }

        let matrix = colorFilterMatrix(pixels: pixels, width: width, height: height)
        let s = min(1.0, max(0.0, strength))
        let f0 = matrix[0], f1 = matrix[1], f2 = matrix[2], f4 = matrix[4]
        let f6 = matrix[6], f9 = matrix[9]
        let f12 = matrix[12], f14 = matrix[14]

        pixels.withUnsafeMutableBufferPointer { buf in
            guard let base = buf.baseAddress else { return }
            for i in 0..<count {
                let o = i * 4
                let r = Double(base[o])
                let g = Double(base[o + 1])
                let b = Double(base[o + 2])
                var nr = min(255.0, max(0.0, r * f0 + g * f1 + b * f2 + f4 * 255.0))
                var ng = min(255.0, max(0.0, g * f6 + f9 * 255.0))
                var nb = min(255.0, max(0.0, b * f12 + f14 * 255.0))
                let mag = min(nr, nb) - ng
                if mag > 6.0 {
                    let w = min(1.0, max(0.0, (mag - 6.0) / 18.0))
                    let magW = mag * w
                    nr = max(0.0, nr - magW)
                    ng = min(255.0, ng + magW * 0.45)
                }
                if s < 1.0 {
                    nr = s * nr + (1.0 - s) * r
                    ng = s * ng + (1.0 - s) * g
                    nb = s * nb + (1.0 - s) * b
                }
                base[o] = UInt8(min(255.0, max(0.0, nr.rounded())))
                base[o + 1] = UInt8(min(255.0, max(0.0, ng.rounded())))
                base[o + 2] = UInt8(min(255.0, max(0.0, nb.rounded())))
            }
        }
    }

    /// One pixel: Bech 4×5 matrix + magenta→teal fold (same as `applyBech`).
    static func applyPixel(r: Double, g: Double, b: Double, matrix: [Double], strength: Double) -> (Double, Double, Double) {
        let s = min(1.0, max(0.0, strength))
        let f0 = matrix[0], f1 = matrix[1], f2 = matrix[2], f4 = matrix[4]
        let f6 = matrix[6], f9 = matrix[9]
        let f12 = matrix[12], f14 = matrix[14]
        var nr = min(255.0, max(0.0, r * f0 + g * f1 + b * f2 + f4 * 255.0))
        var ng = min(255.0, max(0.0, g * f6 + f9 * 255.0))
        var nb = min(255.0, max(0.0, b * f12 + f14 * 255.0))
        let mag = min(nr, nb) - ng
        if mag > 6.0 {
            let w = min(1.0, max(0.0, (mag - 6.0) / 18.0))
            let magW = mag * w
            nr = max(0.0, nr - magW)
            ng = min(255.0, ng + magW * 0.45)
        }
        if s < 1.0 {
            nr = s * nr + (1.0 - s) * r
            ng = s * ng + (1.0 - s) * g
            nb = s * nb + (1.0 - s) * b
        }
        return (nr, ng, nb)
    }

    /// CIColorCube of the Bech matrix so every video frame matches photos.
    static func colorCubeData(matrix: [Double], strength: Double, dimension: Int = 33) -> Data {
        let n = dimension
        var floats = [Float](repeating: 0, count: n * n * n * 4)
        var i = 0
        let denom = Double(n - 1)
        for bi in 0..<n {
            for gi in 0..<n {
                for ri in 0..<n {
                    let r = Double(ri) / denom * 255.0
                    let g = Double(gi) / denom * 255.0
                    let b = Double(bi) / denom * 255.0
                    let out = applyPixel(r: r, g: g, b: b, matrix: matrix, strength: strength)
                    floats[i] = Float(min(255.0, max(0.0, out.0)) / 255.0)
                    floats[i + 1] = Float(min(255.0, max(0.0, out.1)) / 255.0)
                    floats[i + 2] = Float(min(255.0, max(0.0, out.2)) / 255.0)
                    floats[i + 3] = 1
                    i += 4
                }
            }
        }
        return floats.withUnsafeBufferPointer { Data(buffer: $0) }
    }

    /// JS `getColorFilterMatrix` — 20 coefficients (row-major 4×5).
    static func colorFilterMatrix(pixels: [UInt8], width: Int, height: Int) -> [Double] {
        let numOfPixels = width * height
        let thresholdLevel = Double(numOfPixels) / 2000.0
        let minAvgRed = 60.0
        let maxHueShift = 120
        let blueMagicValue = 1.2

        var avgR = 0.0, avgG = 0.0, avgB = 0.0
        pixels.withUnsafeBufferPointer { buf in
            guard let base = buf.baseAddress else { return }
            for i in 0..<numOfPixels {
                let o = i * 4
                avgR += Double(base[o])
                avgG += Double(base[o + 1])
                avgB += Double(base[o + 2])
            }
        }
        let n = Double(numOfPixels)
        avgR /= n
        avgG /= n
        avgB /= n

        var hueShift = 0
        var newAvgRed = avgR
        while newAvgRed < minAvgRed {
            let shifted = hueShiftRed(r: avgR, g: avgG, b: avgB, h: hueShift)
            newAvgRed = shifted.0 + shifted.1 + shifted.2
            hueShift += 1
            if hueShift > maxHueShift {
                newAvgRed = 60.0
                break
            }
        }

        var histR = [Int](repeating: 0, count: 256)
        var histG = [Int](repeating: 0, count: 256)
        var histB = [Int](repeating: 0, count: 256)
        pixels.withUnsafeBufferPointer { buf in
            guard let base = buf.baseAddress else { return }
            for i in 0..<numOfPixels {
                let o = i * 4
                let red = Double(base[o])
                let green = Int(base[o + 1])
                let blue = Int(base[o + 2])
                let shifted = hueShiftRed(r: red, g: Double(green), b: Double(blue), h: hueShift)
                var newRed = shifted.0 + shifted.1 + shifted.2
                newRed = min(255.0, max(0.0, newRed))
                histR[Int(newRed.rounded())] += 1
                histG[green] += 1
                histB[blue] += 1
            }
        }

        var normalizeR: [Int] = [0]
        var normalizeG: [Int] = [0]
        var normalizeB: [Int] = [0]
        for i in 0..<256 {
            if Double(histR[i]) - thresholdLevel < 2 { normalizeR.append(i) }
            if Double(histG[i]) - thresholdLevel < 2 { normalizeG.append(i) }
            if Double(histB[i]) - thresholdLevel < 2 { normalizeB.append(i) }
        }
        normalizeR.append(255)
        normalizeG.append(255)
        normalizeB.append(255)

        let adjustR = normalizingInterval(normalizeR)
        let adjustG = normalizingInterval(normalizeG)
        let adjustB = normalizingInterval(normalizeB)
        let shiftedOne = hueShiftRed(r: 1.0, g: 1.0, b: 1.0, h: hueShift)

        let spanR = max(1, adjustR.high - adjustR.low)
        let spanG = max(1, adjustG.high - adjustG.low)
        let spanB = max(1, adjustB.high - adjustB.low)
        // Peaked blue-water histograms → tiny span → gain 20–32 and neon clip. Cap stretch.
        let maxGain = 2.75
        let redGain = min(256.0 / Double(spanR), maxGain)
        let greenGain = min(256.0 / Double(spanG), maxGain)
        let blueGain = min(256.0 / Double(spanB), maxGain)

        let redOffset = (-Double(adjustR.low) / 256.0) * redGain
        let greenOffset = (-Double(adjustG.low) / 256.0) * greenGain
        let blueOffset = (-Double(adjustB.low) / 256.0) * blueGain

        let adjstRed = shiftedOne.0 * redGain
        let adjstRedGreen = shiftedOne.1 * redGain
        let adjstRedBlue = shiftedOne.2 * redGain * blueMagicValue

        return [
            adjstRed, adjstRedGreen, adjstRedBlue, 0, redOffset,
            0, greenGain, 0, 0, greenOffset,
            0, 0, blueGain, 0, blueOffset,
            0, 0, 0, 1, 0,
        ]
    }

    private static func hueShiftRed(r: Double, g: Double, b: Double, h: Int) -> (Double, Double, Double) {
        let rad = Double(h) * Double.pi / 180.0
        let u = cos(rad)
        let w = sin(rad)
        return (
            (0.299 + 0.701 * u + 0.168 * w) * r,
            (0.587 - 0.587 * u + 0.330 * w) * g,
            (0.114 - 0.114 * u - 0.497 * w) * b
        )
    }

    private static func normalizingInterval(_ normArray: [Int]) -> (low: Int, high: Int) {
        var high = 255
        var low = 0
        var maxDist = 0
        for i in 1..<normArray.count {
            let dist = normArray[i] - normArray[i - 1]
            if dist > maxDist {
                maxDist = dist
                high = normArray[i]
                low = normArray[i - 1]
            }
        }
        return (low, high)
    }

    private static func encodeJPEG(cgImage: CGImage, quality: CGFloat) -> Data? {
        let out = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil) else {
            return nil
        }
        let q = max(0.1, min(1.0, quality))
        CGImageDestinationAddImage(dest, cgImage, [kCGImageDestinationLossyCompressionQuality: q] as CFDictionary)
        guard CGImageDestinationFinalize(dest) else { return nil }
        return out as Data
    }
}

/// sRGB RGBA8888 for Bech — same working space as OpenCV / UVM (not Display P3).
private struct RGBABuffer {
    let width: Int
    let height: Int
    var pixels: [UInt8]

    private static let bitmapInfo: UInt32 =
        CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue

    init?(image: UIImage) {
        guard let src = image.cgImage else { return nil }
        let pixelW = src.width
        let pixelH = src.height
        var pixels = [UInt8](repeating: 0, count: pixelW * pixelH * 4)
        let space = src.colorSpace
            ?? CGColorSpace(name: CGColorSpace.sRGB)
            ?? CGColorSpaceCreateDeviceRGB()
        let ok = pixels.withUnsafeMutableBytes { raw -> Bool in
            guard let ctx = CGContext(
                data: raw.baseAddress,
                width: pixelW,
                height: pixelH,
                bitsPerComponent: 8,
                bytesPerRow: pixelW * 4,
                space: space,
                bitmapInfo: Self.bitmapInfo
            ) else { return false }
            ctx.draw(src, in: CGRect(x: 0, y: 0, width: pixelW, height: pixelH))
            return true
        }
        guard ok else { return nil }
        self.width = pixelW
        self.height = pixelH
        self.pixels = pixels
    }

    func makeCGImage() -> CGImage? {
        var pixels = self.pixels
        let space = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        return pixels.withUnsafeMutableBytes { mut -> CGImage? in
            guard let ctx = CGContext(
                data: mut.baseAddress,
                width: width,
                height: height,
                bitsPerComponent: 8,
                bytesPerRow: width * 4,
                space: space,
                bitmapInfo: Self.bitmapInfo
            ) else { return nil }
            return ctx.makeImage()
        }
    }
}

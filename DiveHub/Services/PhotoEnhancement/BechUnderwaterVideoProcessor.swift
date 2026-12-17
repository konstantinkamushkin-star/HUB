//
//  BechUnderwaterVideoProcessor.swift
//  DiveHub
//
//  Same as UVM video_mode=fast: Bech matrix from keyframes, applied every
//  frame (BGRA). Watermark last. Audio copied from the source.
//

import AVFoundation
import CoreVideo
import UIKit

nonisolated enum BechUnderwaterVideoProcessor {
    /// Match UVM `max_side=1280` — full 4K/60fps offline was multi‑minute and starved progress.
    private static let offlineMaxSide: CGFloat = 1280
    private static let offlineMaxFPS: Float = 30

    static func process(
        sourceURL: URL,
        strength: Double = BechUnderwaterColorCorrection.defaultStrength,
        progress: @escaping @MainActor (VideoUnderwaterProcessingProgress) -> Void
    ) async throws -> URL {
        let asset = AVURLAsset(url: sourceURL)
        let duration = try await asset.load(.duration)
        let seconds = CMTimeGetSeconds(duration)
        guard seconds.isFinite, seconds > 0 else { throw UnderwaterVideoPrep.PrepError.unreadable }
        guard seconds <= UnderwaterVideoPrep.maxDurationSeconds + 0.05 else {
            throw UnderwaterVideoPrep.PrepError.tooLong(seconds)
        }

        await progress(VideoUnderwaterProcessingProgress(fraction01: 0.04, estimatedSecondsRemaining: seconds * 2.5))
        try Task.checkCancellation()

        let matrix = try await Task.detached(priority: .userInitiated) {
            try Self.bechMatrixFromKeyframes(asset: asset, duration: duration)
        }.value

        await progress(VideoUnderwaterProcessingProgress(fraction01: 0.10, estimatedSecondsRemaining: seconds * 2.0))
        try Task.checkCancellation()

        return try await exportPerFrameBech(
            asset: asset,
            matrix: matrix,
            strength: strength,
            duration: duration,
            progress: progress
        )
    }

    private static func bechMatrixFromKeyframes(
        asset: AVAsset,
        duration: CMTime
    ) throws -> [Double] {
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: 1280, height: 1280)
        generator.requestedTimeToleranceBefore = CMTime(seconds: 0.05, preferredTimescale: 600)
        generator.requestedTimeToleranceAfter = CMTime(seconds: 0.05, preferredTimescale: 600)

        var rgbaAll: [UInt8] = []
        let total = CMTimeGetSeconds(duration)
        for i in 0..<12 {
            let t = Double(i) / 11.0
            let time = CMTime(seconds: total * t, preferredTimescale: 600)
            var actual = CMTime.zero
            guard let cg = try? generator.copyCGImage(at: time, actualTime: &actual),
                  let frame = rawBGRA(from: cg, maxSide: 1280) else { continue }
            let count = frame.width * frame.height
            guard frame.pixels.count >= count * 4 else { continue }
            rgbaAll.reserveCapacity(rgbaAll.count + count * 4)
            for p in 0..<count {
                let o = p * 4
                rgbaAll.append(frame.pixels[o + 2]) // R
                rgbaAll.append(frame.pixels[o + 1]) // G
                rgbaAll.append(frame.pixels[o])     // B
                rgbaAll.append(frame.pixels[o + 3]) // A
            }
        }
        let n = rgbaAll.count / 4
        guard n > 0 else { throw UnderwaterVideoPrep.PrepError.exportFailed }
        return BechUnderwaterColorCorrection.colorFilterMatrix(pixels: rgbaAll, width: n, height: 1)
    }

    /// Copy CGImage into packed 32BGRA in the image's own color space (no Display P3 conversion).
    private static func rawBGRA(from image: CGImage, maxSide: Int) -> (pixels: [UInt8], width: Int, height: Int)? {
        var w = image.width
        var h = image.height
        guard w > 0, h > 0 else { return nil }
        let m = max(w, h)
        if m > maxSide {
            let s = CGFloat(maxSide) / CGFloat(m)
            w = max(1, Int((CGFloat(w) * s).rounded()))
            h = max(1, Int((CGFloat(h) * s).rounded()))
        }
        var pixels = [UInt8](repeating: 0, count: w * h * 4)
        let space = image.colorSpace ?? CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        let info = CGBitmapInfo.byteOrder32Little.rawValue | CGImageAlphaInfo.premultipliedFirst.rawValue
        let ok = pixels.withUnsafeMutableBytes { raw -> Bool in
            guard let ctx = CGContext(
                data: raw.baseAddress,
                width: w,
                height: h,
                bitsPerComponent: 8,
                bytesPerRow: w * 4,
                space: space,
                bitmapInfo: info
            ) else { return false }
            ctx.interpolationQuality = .high
            ctx.draw(image, in: CGRect(x: 0, y: 0, width: w, height: h))
            return true
        }
        guard ok else { return nil }
        return (pixels, w, h)
    }

    private static func exportPerFrameBech(
        asset: AVAsset,
        matrix: [Double],
        strength: Double,
        duration: CMTime,
        progress: @escaping @MainActor (VideoUnderwaterProcessingProgress) -> Void
    ) async throws -> URL {
        let durationSeconds = CMTimeGetSeconds(duration)
        let videoTracks = try await asset.loadTracks(withMediaType: .video)
        guard let videoTrack = videoTracks.first else { throw UnderwaterVideoPrep.PrepError.unreadable }

        let composition = AVMutableVideoComposition(propertiesOf: asset)
        var size = composition.renderSize
        if size.width < 2 || size.height < 2 {
            let natural = try await videoTrack.load(.naturalSize)
            let transform = try await videoTrack.load(.preferredTransform)
            let rect = CGRect(origin: .zero, size: natural).applying(transform)
            size = CGSize(width: abs(rect.width), height: abs(rect.height))
        }
        composition.renderSize = CGSize(
            width: evenDimension(size.width),
            height: evenDimension(size.height)
        )
        size = composition.renderSize
        let longEdge = max(size.width, size.height)
        if longEdge > offlineMaxSide {
            let scale = offlineMaxSide / longEdge
            size = CGSize(
                width: evenDimension(size.width * scale),
                height: evenDimension(size.height * scale)
            )
            composition.renderSize = size
        }
        let loadedFpsHint = (try? await videoTrack.load(.nominalFrameRate)) ?? 30
        let targetFps = min(offlineMaxFPS, max(1, loadedFpsHint == 0 ? 30 : loadedFpsHint))
        composition.frameDuration = CMTime(seconds: 1.0 / Double(targetFps), preferredTimescale: 600)

        let overlay = rasterizeOverlay(
            ProcessedMediaBranding.overlayImage(
                width: Int(size.width),
                height: Int(size.height)
            )?.cgImage,
            width: Int(size.width),
            height: Int(size.height)
        )

        let reader = try AVAssetReader(asset: asset)
        let videoOutput = AVAssetReaderVideoCompositionOutput(
            videoTracks: videoTracks,
            videoSettings: [
                kCVPixelBufferPixelFormatTypeKey as String: Int(kCVPixelFormatType_32BGRA),
            ]
        )
        videoOutput.videoComposition = composition
        videoOutput.alwaysCopiesSampleData = true
        guard reader.canAdd(videoOutput) else { throw UnderwaterVideoPrep.PrepError.exportFailed }
        reader.add(videoOutput)

        let audioTracks = (try? await asset.loadTracks(withMediaType: .audio)) ?? []
        var audioOutput: AVAssetReaderTrackOutput?
        if let audioTrack = audioTracks.first {
            let output = AVAssetReaderTrackOutput(
                track: audioTrack,
                outputSettings: [
                    AVFormatIDKey: kAudioFormatLinearPCM,
                    AVLinearPCMIsBigEndianKey: false,
                    AVLinearPCMIsFloatKey: false,
                    AVLinearPCMBitDepthKey: 16,
                ]
            )
            output.alwaysCopiesSampleData = false
            if reader.canAdd(output) {
                reader.add(output)
                audioOutput = output
            }
        }

        let out = FileManager.default.temporaryDirectory
            .appendingPathComponent("bech_video_\(UUID().uuidString).mp4")
        if FileManager.default.fileExists(atPath: out.path) {
            try FileManager.default.removeItem(at: out)
        }

        let writer = try AVAssetWriter(outputURL: out, fileType: .mp4)
        let width = Int(size.width)
        let height = Int(size.height)
        let bitrate = min(16_000_000, max(6_000_000, width * height * 3))
        let fps = targetFps
        let videoInput = AVAssetWriterInput(
            mediaType: .video,
            outputSettings: [
                AVVideoCodecKey: AVVideoCodecType.h264,
                AVVideoWidthKey: width,
                AVVideoHeightKey: height,
                AVVideoCompressionPropertiesKey: [
                    AVVideoAverageBitRateKey: bitrate,
                    AVVideoProfileLevelKey: AVVideoProfileLevelH264HighAutoLevel,
                    AVVideoMaxKeyFrameIntervalKey: Int(max(30 as Float, fps)),
                    AVVideoExpectedSourceFrameRateKey: fps,
                ],
            ]
        )
        videoInput.expectsMediaDataInRealTime = false
        videoInput.transform = .identity
        guard writer.canAdd(videoInput) else { throw UnderwaterVideoPrep.PrepError.exportFailed }
        writer.add(videoInput)

        let adaptor = AVAssetWriterInputPixelBufferAdaptor(
            assetWriterInput: videoInput,
            sourcePixelBufferAttributes: [
                kCVPixelBufferPixelFormatTypeKey as String: Int(kCVPixelFormatType_32BGRA),
                kCVPixelBufferWidthKey as String: width,
                kCVPixelBufferHeightKey as String: height,
            ]
        )

        var audioInput: AVAssetWriterInput?
        if audioOutput != nil {
            let input = AVAssetWriterInput(
                mediaType: .audio,
                outputSettings: [
                    AVFormatIDKey: kAudioFormatMPEG4AAC,
                    AVSampleRateKey: 44_100,
                    AVNumberOfChannelsKey: 2,
                    AVEncoderBitRateKey: 128_000,
                ]
            )
            input.expectsMediaDataInRealTime = false
            if writer.canAdd(input) {
                writer.add(input)
                audioInput = input
            } else {
                audioOutput = nil
            }
        }

        guard writer.startWriting() else {
            throw writer.error ?? UnderwaterVideoPrep.PrepError.exportFailed
        }
        guard reader.startReading() else {
            throw reader.error ?? UnderwaterVideoPrep.PrepError.exportFailed
        }
        writer.startSession(atSourceTime: .zero)

        do {
            try await pump(
                reader: reader,
                videoOutput: videoOutput,
                videoInput: videoInput,
                adaptor: adaptor,
                audioOutput: audioOutput,
                audioInput: audioInput,
                writer: writer,
                matrix: matrix,
                strength: strength,
                overlay: overlay,
                durationSeconds: durationSeconds,
                progress: progress
            )
        } catch {
            reader.cancelReading()
            writer.cancelWriting()
            try? FileManager.default.removeItem(at: out)
            throw error
        }

        await progress(VideoUnderwaterProcessingProgress(fraction01: 1, estimatedSecondsRemaining: 0))
        guard FileManager.default.fileExists(atPath: out.path) else {
            throw UnderwaterVideoPrep.PrepError.exportFailed
        }
        return out
    }

    private static func pump(
        reader: AVAssetReader,
        videoOutput: AVAssetReaderVideoCompositionOutput,
        videoInput: AVAssetWriterInput,
        adaptor: AVAssetWriterInputPixelBufferAdaptor,
        audioOutput: AVAssetReaderTrackOutput?,
        audioInput: AVAssetWriterInput?,
        writer: AVAssetWriter,
        matrix: [Double],
        strength: Double,
        overlay: CVPixelBuffer?,
        durationSeconds: Double,
        progress: @escaping @MainActor (VideoUnderwaterProcessingProgress) -> Void
    ) async throws {
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            let lock = NSLock()
            var finished = false
            var videoDone = false
            var audioDone = audioInput == nil

            func resumeOnce(_ error: Error?) {
                lock.lock()
                let already = finished
                finished = true
                lock.unlock()
                guard !already else { return }
                if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume()
                }
            }

            func maybeFinish() {
                lock.lock()
                let done = videoDone && audioDone
                lock.unlock()
                guard done else { return }
                writer.finishWriting {
                    if writer.status == .completed {
                        resumeOnce(nil)
                    } else {
                        resumeOnce(writer.error ?? UnderwaterVideoPrep.PrepError.exportFailed)
                    }
                }
            }

            let videoQueue = DispatchQueue(label: "divehub.bech.video")
            let encodeStarted = Date()
            var framesWritten = 0
            var lastProgressEmit = Date.distantPast
            videoInput.requestMediaDataWhenReady(on: videoQueue) {
                while videoInput.isReadyForMoreMediaData {
                    if Task.isCancelled {
                        resumeOnce(CancellationError())
                        return
                    }
                    guard let sample = videoOutput.copyNextSampleBuffer() else {
                        videoInput.markAsFinished()
                        lock.lock()
                        videoDone = true
                        lock.unlock()
                        maybeFinish()
                        return
                    }
                    let pts = CMSampleBufferGetPresentationTimeStamp(sample)
                    guard let pb = CMSampleBufferGetImageBuffer(sample) else { continue }
                    CVPixelBufferLockBaseAddress(pb, [])
                    if let base = CVPixelBufferGetBaseAddress(pb) {
                        BechUnderwaterColorCorrection.applyBechMatrix(
                            bgra: base,
                            width: CVPixelBufferGetWidth(pb),
                            height: CVPixelBufferGetHeight(pb),
                            bytesPerRow: CVPixelBufferGetBytesPerRow(pb),
                            matrix: matrix,
                            strength: strength
                        )
                        if let overlay {
                            blendOverlay(overlay, onto: pb)
                        }
                    }
                    CVPixelBufferUnlockBaseAddress(pb, [])
                    if !adaptor.append(pb, withPresentationTime: pts) {
                        resumeOnce(writer.error ?? UnderwaterVideoPrep.PrepError.exportFailed)
                        return
                    }
                    framesWritten += 1
                    let t = CMTimeGetSeconds(pts)
                    let now = Date()
                    // Throttle UI (~8 Hz) but always emit near end.
                    let nearEnd = t.isFinite && durationSeconds > 0 && (t / durationSeconds) > 0.95
                    guard nearEnd || now.timeIntervalSince(lastProgressEmit) >= 0.12 else { continue }
                    lastProgressEmit = now
                    if t.isFinite, durationSeconds > 0 {
                        let frameP = min(1.0, max(0.0, t / durationSeconds))
                        let elapsed = max(0.25, now.timeIntervalSince(encodeStarted))
                        let rate = Double(framesWritten) / elapsed
                        let remainSecVideo = max(0, durationSeconds - t)
                        // Assume ~30fps export target when estimating remaining wall time.
                        let etaFromRate = remainSecVideo * 30.0 / max(1.5, rate)
                        let etaBlend = max(remainSecVideo * 0.4, etaFromRate)
                        Task { @MainActor in
                            progress(
                                VideoUnderwaterProcessingProgress(
                                    fraction01: min(0.98, 0.10 + 0.88 * frameP),
                                    estimatedSecondsRemaining: max(1, etaBlend)
                                )
                            )
                        }
                    }
                }
            }

            if let audioInput, let audioOutput {
                let audioQueue = DispatchQueue(label: "divehub.bech.audio")
                audioInput.requestMediaDataWhenReady(on: audioQueue) {
                    while audioInput.isReadyForMoreMediaData {
                        if Task.isCancelled {
                            resumeOnce(CancellationError())
                            return
                        }
                        guard let sample = audioOutput.copyNextSampleBuffer() else {
                            audioInput.markAsFinished()
                            lock.lock()
                            audioDone = true
                            lock.unlock()
                            maybeFinish()
                            return
                        }
                        if !audioInput.append(sample) {
                            resumeOnce(writer.error ?? UnderwaterVideoPrep.PrepError.exportFailed)
                            return
                        }
                    }
                }
            }
        }
    }

    private static func evenDimension(_ value: CGFloat) -> CGFloat {
        let n = Int(value.rounded())
        return CGFloat(max(2, n - (n % 2)))
    }

    private static func rasterizeOverlay(_ image: CGImage?, width: Int, height: Int) -> CVPixelBuffer? {
        guard let image, width > 1, height > 1 else { return nil }
        var buffer: CVPixelBuffer?
        let attrs: [CFString: Any] = [
            kCVPixelBufferCGImageCompatibilityKey: true,
            kCVPixelBufferCGBitmapContextCompatibilityKey: true,
        ]
        guard CVPixelBufferCreate(
            kCFAllocatorDefault,
            width,
            height,
            kCVPixelFormatType_32BGRA,
            attrs as CFDictionary,
            &buffer
        ) == kCVReturnSuccess, let buffer else { return nil }
        CVPixelBufferLockBaseAddress(buffer, [])
        defer { CVPixelBufferUnlockBaseAddress(buffer, []) }
        guard let base = CVPixelBufferGetBaseAddress(buffer) else { return nil }
        let space = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        let info = CGBitmapInfo.byteOrder32Little.rawValue | CGImageAlphaInfo.premultipliedFirst.rawValue
        guard let ctx = CGContext(
            data: base,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: CVPixelBufferGetBytesPerRow(buffer),
            space: space,
            bitmapInfo: info
        ) else { return nil }
        ctx.clear(CGRect(x: 0, y: 0, width: width, height: height))
        ctx.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
        return buffer
    }

    private static func blendOverlay(_ overlay: CVPixelBuffer, onto dest: CVPixelBuffer) {
        let w = min(CVPixelBufferGetWidth(overlay), CVPixelBufferGetWidth(dest))
        let h = min(CVPixelBufferGetHeight(overlay), CVPixelBufferGetHeight(dest))
        guard w > 0, h > 0 else { return }
        CVPixelBufferLockBaseAddress(overlay, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(overlay, .readOnly) }
        guard let srcBase = CVPixelBufferGetBaseAddress(overlay),
              let dstBase = CVPixelBufferGetBaseAddress(dest) else { return }
        let srcRow = CVPixelBufferGetBytesPerRow(overlay)
        let dstRow = CVPixelBufferGetBytesPerRow(dest)
        for y in 0..<h {
            let s = srcBase.advanced(by: y * srcRow).assumingMemoryBound(to: UInt8.self)
            let d = dstBase.advanced(by: y * dstRow).assumingMemoryBound(to: UInt8.self)
            for x in 0..<w {
                let o = x * 4
                let a = Int(s[o + 3])
                if a == 0 { continue }
                if a == 255 {
                    d[o] = s[o]
                    d[o + 1] = s[o + 1]
                    d[o + 2] = s[o + 2]
                    d[o + 3] = 255
                    continue
                }
                let ia = 255 - a
                d[o] = UInt8((Int(s[o]) * a + Int(d[o]) * ia) / 255)
                d[o + 1] = UInt8((Int(s[o + 1]) * a + Int(d[o + 1]) * ia) / 255)
                d[o + 2] = UInt8((Int(s[o + 2]) * a + Int(d[o + 2]) * ia) / 255)
                d[o + 3] = 255
            }
        }
    }
}

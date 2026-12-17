//
//  UnderwaterVideoPrep.swift
//  DiveHub
//

import AVFoundation
import Foundation
import Network
import Photos
import PhotosUI
import SwiftUI
import UIKit

nonisolated enum UnderwaterVideoPrep {
    static let maxDurationSeconds: TimeInterval = 60
    /// Server OpenCV downscales to max_side=1280. Heavy client recompress (MediumQuality)
    /// wrecks Bech histograms on open water — only recompress true 4K / huge files.
    private static let cloudMaxSidePixels: CGFloat = 1920
    private static let cloudMaxUploadBytes = 70 * 1024 * 1024

    /// Мгновенно из метаданных Photos — без экспорта/копирования файла.
    nonisolated static func durationSeconds(for pickerItem: PhotosPickerItem) -> TimeInterval? {
        guard let id = pickerItem.itemIdentifier else { return nil }
        let assets = PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil)
        guard let asset = assets.firstObject, asset.mediaType == .video else { return nil }
        return asset.duration
    }

    nonisolated static func exceedsMaxDuration(_ seconds: TimeInterval?) -> Bool {
        guard let seconds, seconds.isFinite, seconds > 0 else { return true }
        return seconds > maxDurationSeconds + 0.05
    }

    /// Синхронно по заголовку файла (уже отданному picker'ом) — до полного copy.
    /// Нельзя `semaphore + Task`: PhotosPicker вызывает это на пуле/main и UI зависает.
    nonisolated static func durationSecondsSync(at url: URL) -> TimeInterval? {
        let asset = AVURLAsset(url: url)
        let value = CMTimeGetSeconds(asset.duration)
        if value.isFinite, value > 0 {
            return value
        }
        return nil
    }

    enum PrepError: LocalizedError {
        case unreadable
        case tooLong(TimeInterval)
        case exportFailed

        var errorDescription: String? {
            let ru = Locale.preferredLanguages.first?.hasPrefix("ru") == true
            switch self {
            case .unreadable:
                return ru ? "Неподдерживаемый формат файла" : "Unsupported file format"
            case .tooLong:
                return ru ? "Максимальная длина видео — 60 секунд" : "Video max length is 60 seconds"
            case .exportFailed:
                return ru ? "Ошибка обработки видео" : "Video processing failed"
            }
        }
    }

    struct Prepared: Sendable {
        let uploadData: Data
        let durationSeconds: TimeInterval
        let previewURL: URL
    }

    /// Duration check + H.264 compress for UVM (≤1280 long edge / smaller bitrate).
    static func prepare(from sourceURL: URL) async throws -> Prepared {
        let asset = AVURLAsset(url: sourceURL)
        let duration = try await asset.load(.duration)
        let seconds = CMTimeGetSeconds(duration)
        guard seconds.isFinite, seconds > 0 else { throw PrepError.unreadable }
        guard seconds <= maxDurationSeconds + 0.05 else { throw PrepError.tooLong(seconds) }

        let rawBytes =
            (try? FileManager.default.attributesOfItem(atPath: sourceURL.path)[.size] as? NSNumber)?
            .intValue ?? 0
        let needsCompress = await videoLongEdge(asset: asset) > cloudMaxSidePixels
            || rawBytes > cloudMaxUploadBytes

        if needsCompress {
            for preset in [
                AVAssetExportPreset1920x1080,
                AVAssetExportPreset1280x720,
                AVAssetExportPresetMediumQuality,
            ] {
                guard let exported = try await exportMP4(asset: asset, presetName: preset) else { continue }
                let data = try Data(contentsOf: exported)
                if !data.isEmpty {
                    return Prepared(uploadData: data, durationSeconds: seconds, previewURL: exported)
                }
            }
        }

        let data = try Data(contentsOf: sourceURL)
        return Prepared(uploadData: data, durationSeconds: seconds, previewURL: sourceURL)
    }

    private static func videoLongEdge(asset: AVURLAsset) async -> CGFloat {
        guard let track = try? await asset.loadTracks(withMediaType: .video).first else { return 0 }
        let natural = (try? await track.load(.naturalSize)) ?? .zero
        let transform = (try? await track.load(.preferredTransform)) ?? .identity
        let rect = CGRect(origin: .zero, size: natural).applying(transform)
        return max(abs(rect.width), abs(rect.height))
    }

    /// Soft target under Nest `/api/media/upload` video limit (250MB) with headroom for multipart.
    static let maxFeedUploadBytes = 90 * 1024 * 1024
    static let hardFeedUploadBytes = 240 * 1024 * 1024

    /// H.264 MP4 for feed upload / AVPlayer (UVM output is often MPEG-4 part 2).
    /// Prefer smaller presets and never ship a payload over the hard server cap when a smaller export exists.
    static func dataForFeedUpload(from sourceURL: URL) async throws -> Data {
        let asset = AVURLAsset(url: sourceURL)
        let presets = [
            AVAssetExportPreset1280x720,
            AVAssetExportPresetMediumQuality,
            AVAssetExportPreset960x540,
            AVAssetExportPresetLowQuality,
        ]
        var smallestPassing: Data?
        var smallestOverall: Data?
        for preset in presets {
            guard let exported = try await exportMP4(asset: asset, presetName: preset) else { continue }
            defer { try? FileManager.default.removeItem(at: exported) }
            let data = try Data(contentsOf: exported)
            if data.count <= maxFeedUploadBytes {
                // Prefer first mid-quality encode under the soft cap.
                if preset == AVAssetExportPreset1280x720 || preset == AVAssetExportPresetMediumQuality {
                    return data
                }
                if smallestPassing == nil || data.count < smallestPassing!.count {
                    smallestPassing = data
                }
            }
            if data.count <= hardFeedUploadBytes {
                if smallestOverall == nil || data.count < smallestOverall!.count {
                    smallestOverall = data
                }
            }
        }
        if let smallestPassing { return smallestPassing }
        if let smallestOverall { return smallestOverall }
        let raw = try Data(contentsOf: sourceURL)
        if raw.count > hardFeedUploadBytes {
            throw PrepError.exportFailed
        }
        return raw
    }

    private static func exportMP4(asset: AVURLAsset, presetName: String) async throws -> URL? {
        guard let session = AVAssetExportSession(asset: asset, presetName: presetName) else {
            return nil
        }
        let out = FileManager.default.temporaryDirectory
            .appendingPathComponent("feed_video_\(UUID().uuidString).mp4")
        if FileManager.default.fileExists(atPath: out.path) {
            try FileManager.default.removeItem(at: out)
        }
        session.outputURL = out
        session.outputFileType = .mp4
        session.shouldOptimizeForNetworkUse = true
        await withCheckedContinuation { (cont: CheckedContinuation<Void, Never>) in
            session.exportAsynchronously {
                cont.resume()
            }
        }
        guard session.status == .completed else { return nil }
        return out
    }
}

enum UnderwaterVideoProcessing {
    static func isMP4(_ data: Data) -> Bool {
        guard data.count >= 12 else { return false }
        let tag = data.subdata(in: 4..<8)
        return String(data: tag, encoding: .ascii) == "ftyp"
    }

    static func isDurationLimitError(_ error: Error) -> Bool {
        if error is PickedVideoDurationError { return true }
        if case UnderwaterVideoPrep.PrepError.tooLong = error { return true }
        if let ne = error as? NetworkError,
           case .visionModuleHTTPError(_, let msg) = ne,
           msg.lowercased().contains("video_too_long") {
            return true
        }
        return false
    }

    static func userFacingError(_ error: Error) -> String {
        if isBackgroundInterrupt(error) {
            return LocalizationService.shared.localizedString("videoProcessingKeepAppOpen", table: "imageEditing")
        }
        if NetworkError.isCancellation(error) {
            return LocalizationService.shared.localizedString("videoProcessingKeepAppOpen", table: "imageEditing")
        }
        if let prep = error as? UnderwaterVideoPrep.PrepError {
            return prep.errorDescription ?? NetworkError.userFacingMessage(error)
        }
        if let ne = error as? NetworkError {
            switch ne {
            case .visionModuleHTTPError(let code, let msg):
                let lower = msg.lowercased()
                if lower.contains("video_too_long") {
                    return LocalizationService.shared.localizedString("videoMaxLength60Seconds", table: "imageEditing")
                }
                if code == 502 || lower.contains("cannot reach") || lower.contains("uvm") {
                    return LocalizationService.shared.localizedString("photoProcessingServiceUnavailable", table: "imageEditing")
                }
                if code == 503 || lower.contains("video_busy") {
                    return LocalizationService.shared.localizedString("videoProcessingStallTimeout", table: "imageEditing")
                }
                return ne.errorDescription ?? msg
            case .decodingError:
                return LocalizationService.shared.localizedString("networkDecoding", table: "errors")
            default:
                return NetworkError.userFacingMessage(error)
            }
        }
        if let urlError = error as? URLError, urlError.code == .timedOut {
            return LocalizationService.shared.localizedString("videoProcessingStallTimeout", table: "imageEditing")
        }
        return NetworkError.userFacingMessage(error)
    }

    /// App suspended / AV session torn down while encoding or uploading.
    static func isBackgroundInterrupt(_ error: Error) -> Bool {
        if let av = error as? AVError {
            if av.code == .operationInterrupted {
                return true
            }
        }
        let ns = error as NSError
        if ns.domain == NSCocoaErrorDomain, ns.code == NSUserCancelledError {
            return true
        }
        let desc = (error.localizedDescription + " " + (ns.localizedFailureReason ?? "")).lowercased()
        if desc.contains("прерван") || desc.contains("interrupted") || desc.contains("operation was cancelled") {
            return true
        }
        if ns.domain == NSURLErrorDomain {
            switch ns.code {
            case NSURLErrorCancelled, NSURLErrorNetworkConnectionLost, NSURLErrorTimedOut:
                return true
            default:
                break
            }
        }
        return false
    }

    /// UVM server via background URLSession when possible; on-device Bech when offline.
    static func process(
        sourceURL: URL,
        progress: @escaping @MainActor (VideoUnderwaterProcessingProgress) -> Void
    ) async throws -> URL {
        try await processDetailed(sourceURL: sourceURL, progress: progress).url
    }

    static func processDetailed(
        sourceURL: URL,
        progress: @escaping @MainActor (VideoUnderwaterProcessingProgress) -> Void
    ) async throws -> (url: URL, source: String) {
        try await VideoEnhancementBackgroundService.shared.enqueueAndWait(
            sourceURL: sourceURL,
            progress: progress
        )
    }

    static func saveToPhotoLibrary(url: URL, completion: @escaping (Bool) -> Void) {
        Task {
            let ok = await saveToPhotoLibrary(url: url)
            await MainActor.run { completion(ok) }
        }
    }

    static func saveToPhotoLibrary(url: URL) async -> Bool {
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else { return false }
        guard FileManager.default.fileExists(atPath: url.path) else { return false }

        if await insertIntoPhotos(url: url) { return true }
        if await saveViaUIKit(url: url) { return true }

        guard let transcoded = try? await transcodeForPhotos(url: url) else { return false }
        defer { try? FileManager.default.removeItem(at: transcoded) }
        if await insertIntoPhotos(url: transcoded) { return true }
        return await saveViaUIKit(url: transcoded)
    }

    /// Photos copies the file itself. `shouldMoveFile` often fails for tmp exports.
    private static func insertIntoPhotos(url: URL) async -> Bool {
        let fm = FileManager.default
        let dest = fm.temporaryDirectory.appendingPathComponent("divehub_photos_\(UUID().uuidString).mp4")
        do {
            if fm.fileExists(atPath: dest.path) {
                try fm.removeItem(at: dest)
            }
            try fm.copyItem(at: url, to: dest)
        } catch {
            return false
        }

        do {
            try await PHPhotoLibrary.shared().performChanges {
                PHAssetCreationRequest.forAsset().addResource(with: .video, fileURL: dest, options: nil)
            }
            try? fm.removeItem(at: dest)
            return true
        } catch {
            do {
                try await PHPhotoLibrary.shared().performChanges {
                    PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: dest)
                }
                try? fm.removeItem(at: dest)
                return true
            } catch {
                try? fm.removeItem(at: dest)
                return false
            }
        }
    }

    private static func saveViaUIKit(url: URL) async -> Bool {
        await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in
            let work = {
                let target = PhotoSaveTarget { ok in
                    cont.resume(returning: ok)
                }
                let retained = Unmanaged.passRetained(target)
                UISaveVideoAtPathToSavedPhotosAlbum(
                    url.path,
                    target,
                    #selector(PhotoSaveTarget.video(_:didFinishSavingWithError:contextInfo:)),
                    retained.toOpaque()
                )
            }
            if Thread.isMainThread {
                work()
            } else {
                DispatchQueue.main.async(execute: work)
            }
        }
    }

    /// Server `mp4v` and some HEVC exports are rejected by Photos; remux/re-encode to MP4.
    private static func transcodeForPhotos(url: URL) async throws -> URL {
        let asset = AVURLAsset(url: url)
        let presets = [
            AVAssetExportPresetHighestQuality,
            AVAssetExportPreset1920x1080,
            AVAssetExportPreset1280x720,
        ]
        for preset in presets {
            guard AVAssetExportSession.allExportPresets().contains(preset),
                  let session = AVAssetExportSession(asset: asset, presetName: preset),
                  session.supportedFileTypes.contains(.mp4) else { continue }
            let out = FileManager.default.temporaryDirectory
                .appendingPathComponent("divehub_photos_h264_\(UUID().uuidString).mp4")
            if FileManager.default.fileExists(atPath: out.path) {
                try FileManager.default.removeItem(at: out)
            }
            session.outputURL = out
            session.outputFileType = .mp4
            session.shouldOptimizeForNetworkUse = true
            await withCheckedContinuation { (cont: CheckedContinuation<Void, Never>) in
                session.exportAsynchronously { cont.resume() }
            }
            if session.status == .completed, FileManager.default.fileExists(atPath: out.path) {
                return out
            }
            try? FileManager.default.removeItem(at: out)
        }
        throw UnderwaterVideoPrep.PrepError.exportFailed
    }
}

private final class PhotoSaveTarget: NSObject {
    private let finish: (Bool) -> Void

    init(finish: @escaping (Bool) -> Void) {
        self.finish = finish
    }

    @objc func video(_ videoPath: NSString, didFinishSavingWithError error: NSError?, contextInfo: UnsafeMutableRawPointer?) {
        if let contextInfo {
            Unmanaged<PhotoSaveTarget>.fromOpaque(contextInfo).release()
        }
        finish(error == nil)
    }
}

enum DeviceNetworkProbe {
    struct Snapshot: Sendable {
        var satisfied: Bool
        var expensive: Bool
        var constrained: Bool
    }

    static func isSatisfied() async -> Bool {
        await snapshot().satisfied
    }

    static func snapshot() async -> Snapshot {
        await withCheckedContinuation { continuation in
            let monitor = NWPathMonitor()
            let queue = DispatchQueue(label: "divehub.nwpath")
            let lock = NSLock()
            var finished = false
            func finish(_ value: Snapshot) {
                lock.lock()
                let already = finished
                finished = true
                lock.unlock()
                guard !already else { return }
                monitor.cancel()
                continuation.resume(returning: value)
            }
            func snap(from path: NWPath) -> Snapshot {
                Snapshot(
                    satisfied: path.status == .satisfied,
                    expensive: path.isExpensive,
                    constrained: path.isConstrained
                )
            }
            monitor.pathUpdateHandler = { path in
                finish(snap(from: path))
            }
            monitor.start(queue: queue)
            queue.asyncAfter(deadline: .now() + 0.4) {
                finish(snap(from: monitor.currentPath))
            }
        }
    }
}

/// Prefer on-device only when the cloud path is unavailable or harmful.
/// Cellular / long clips still go to UVM — offline full-res Bech is far slower.
enum VideoProcessingRoute {
    static func preferOffline(durationSeconds: Double, fileBytes: Int64) async -> Bool {
        let net = await DeviceNetworkProbe.snapshot()
        guard net.satisfied else { return true }

        let battery = await MainActor.run { () -> (level: Float, charging: Bool) in
            let device = UIDevice.current
            device.isBatteryMonitoringEnabled = true
            let level = device.batteryLevel
            let charging = device.batteryState == .charging || device.batteryState == .full
            return (level, charging)
        }
        // Critically low battery: avoid upload + wait on a dying phone.
        if battery.level >= 0, battery.level < 0.12, !battery.charging {
            return true
        }
        // Huge upload on metered/constrained: only then skip server.
        let cellularOrConstrained = net.expensive || net.constrained
        if cellularOrConstrained, fileBytes > 80 * 1024 * 1024 {
            return true
        }
        _ = durationSeconds
        return false
    }
}

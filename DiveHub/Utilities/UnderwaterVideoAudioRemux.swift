//
//  UnderwaterVideoAudioRemux.swift
//  DiveHub
//
//  UVM OpenCV VideoWriter is video-only. Server remux may be missing on older
//  deploys — restore AAC from the original clip onto the processed MP4.
//

import AVFoundation
import Foundation

enum UnderwaterVideoAudioRemux {
    /// Returns `processedURL` if it already has audio or source has none.
    /// Otherwise writes a new MP4 with processed video + source audio.
    static func ensureAudio(on processedURL: URL, from sourceURL: URL) async throws -> URL {
        let processed = AVURLAsset(url: processedURL)
        let source = AVURLAsset(url: sourceURL)

        let processedAudio = (try? await processed.loadTracks(withMediaType: .audio)) ?? []
        if !processedAudio.isEmpty {
            return processedURL
        }

        let sourceAudioTracks = (try? await source.loadTracks(withMediaType: .audio)) ?? []
        guard let sourceAudio = sourceAudioTracks.first else {
            return processedURL
        }

        let videoTracks = try await processed.loadTracks(withMediaType: .video)
        guard let videoTrack = videoTracks.first else {
            return processedURL
        }

        let composition = AVMutableComposition()
        guard
            let compVideo = composition.addMutableTrack(
                withMediaType: .video,
                preferredTrackID: kCMPersistentTrackID_Invalid
            ),
            let compAudio = composition.addMutableTrack(
                withMediaType: .audio,
                preferredTrackID: kCMPersistentTrackID_Invalid
            )
        else {
            return processedURL
        }

        let videoDuration = try await processed.load(.duration)
        let audioDuration = try await source.load(.duration)
        let duration = CMTimeMinimum(videoDuration, audioDuration)
        guard duration.isValid, duration.seconds > 0.05 else {
            return processedURL
        }

        let timeRange = CMTimeRange(start: .zero, duration: duration)
        try compVideo.insertTimeRange(timeRange, of: videoTrack, at: .zero)
        try compAudio.insertTimeRange(timeRange, of: sourceAudio, at: .zero)

        if let preferred = try? await videoTrack.load(.preferredTransform) {
            compVideo.preferredTransform = preferred
        }

        let out = FileManager.default.temporaryDirectory
            .appendingPathComponent("divehub_audio_\(UUID().uuidString).mp4")
        if FileManager.default.fileExists(atPath: out.path) {
            try FileManager.default.removeItem(at: out)
        }

        guard let session = AVAssetExportSession(
            asset: composition,
            presetName: AVAssetExportPresetHighestQuality
        ) else {
            return processedURL
        }
        session.outputURL = out
        session.outputFileType = .mp4
        session.shouldOptimizeForNetworkUse = true

        await withCheckedContinuation { (cont: CheckedContinuation<Void, Never>) in
            session.exportAsynchronously { cont.resume() }
        }

        guard session.status == .completed,
              FileManager.default.fileExists(atPath: out.path) else {
            try? FileManager.default.removeItem(at: out)
            return processedURL
        }
        return out
    }
}

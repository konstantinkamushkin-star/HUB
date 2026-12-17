//
//  PickedVideoFile.swift
//  DiveHub
//

import AVFoundation
import SwiftUI
import UniformTypeIdentifiers

enum PickedVideoDurationError: Error {
    case tooLong
}

/// Копия выбранного ролика во временный файл (PhotosPicker / Transferable).
struct PickedVideoFile: Transferable {
    let url: URL

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { video in
            SentTransferredFile(video.url)
        } importing: { received in
            let seconds = UnderwaterVideoPrep.durationSecondsSync(at: received.file)
            if UnderwaterVideoPrep.exceedsMaxDuration(seconds) {
                throw PickedVideoDurationError.tooLong
            }
            let ext = received.file.pathExtension.isEmpty ? "mp4" : received.file.pathExtension
            let dest = FileManager.default.temporaryDirectory
                .appendingPathComponent("picked_video_\(UUID().uuidString).\(ext)")
            if FileManager.default.fileExists(atPath: dest.path) {
                try FileManager.default.removeItem(at: dest)
            }
            try FileManager.default.copyItem(at: received.file, to: dest)
            return PickedVideoFile(url: dest)
        }
    }
}

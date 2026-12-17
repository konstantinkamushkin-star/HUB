//
//  ProcessingGallerySync.swift
//  DiveHub
//

import Foundation
import UIKit

/// Uploads Dive Editor results to `/api/processed-media` (user gallery + admin stats).
enum ProcessingGallerySync {
    static func syncPending() async {
        guard NetworkService.shared.getAuthToken() != nil else { return }
        await refreshFromServer()
        let pending = DiveEditorRecentStore.shared.loadEntries().filter { $0.needsSync || $0.remoteId == nil }
        for entry in pending {
            await sync(entry: entry)
        }
    }

    static func refreshFromServer() async {
        guard NetworkService.shared.getAuthToken() != nil else { return }
        do {
            let items = try await NetworkService.shared.listProcessedMedia()
            DiveEditorRecentStore.shared.mergeRemote(items)
        } catch {
            // Offline or logged out — keep local gallery.
        }
    }

    static func sync(entry: DiveEditorRecentEntry) async {
        guard NetworkService.shared.getAuthToken() != nil else { return }
        var next = entry
        do {
            let mediaPath: String
            var thumbPath: String?
            switch entry.kind {
            case .image:
                let full = DiveEditorRecentStore.shared.fullImageURL(for: entry)
                guard let data = try? Data(contentsOf: full), !data.isEmpty else { return }
                mediaPath = try await NetworkService.shared.uploadMediaImage(data, fileName: "\(entry.id).jpg")
                if let thumb = try? Data(contentsOf: DiveEditorRecentStore.shared.thumbnailURL(for: entry)),
                   !thumb.isEmpty {
                    thumbPath = try await NetworkService.shared.uploadMediaImage(thumb, fileName: "\(entry.id)_thumb.jpg")
                }
            case .video:
                let videoURL = DiveEditorRecentStore.shared.fullVideoURL(for: entry)
                guard let data = try? Data(contentsOf: videoURL), !data.isEmpty else { return }
                mediaPath = try await NetworkService.shared.uploadMediaVideo(data, fileName: "\(entry.id).mp4")
                if let thumb = try? Data(contentsOf: DiveEditorRecentStore.shared.thumbnailURL(for: entry)),
                   !thumb.isEmpty {
                    thumbPath = try await NetworkService.shared.uploadMediaImage(thumb, fileName: "\(entry.id)_thumb.jpg")
                }
            }
            let saved = try await NetworkService.shared.registerProcessedMedia(
                clientId: entry.id,
                kind: entry.kind.rawValue,
                source: entry.processingSource,
                engine: NetworkService.cardLookProfile.engine,
                mediaPath: NetworkService.shared.mediaRelativePath(from: mediaPath),
                thumbnailPath: thumbPath.map { NetworkService.shared.mediaRelativePath(from: $0) }
            )
            next.remoteId = saved.id
            next.remoteMediaPath = saved.mediaPath
            next.remoteThumbnailPath = saved.thumbnailPath
            next.needsSync = false
            DiveEditorRecentStore.shared.update(next)
        } catch {
            next.needsSync = true
            DiveEditorRecentStore.shared.update(next)
        }
    }

    /// Deletes the server copy when present. Throws on remote failure so callers can keep the local entry.
    static func deleteRemote(_ entry: DiveEditorRecentEntry) async throws {
        guard let remoteId = entry.remoteId else { return }
        try await NetworkService.shared.deleteProcessedMedia(id: remoteId)
    }
}

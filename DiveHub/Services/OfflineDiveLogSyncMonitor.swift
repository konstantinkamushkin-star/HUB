//
//  OfflineDiveLogSyncMonitor.swift
//  DiveHub
//
//  Connectivity-aware flush for pending offline dive-log creates.
//

import Foundation
import Network
import Combine

@MainActor
final class OfflineDiveLogSyncMonitor: ObservableObject {
    static let shared = OfflineDiveLogSyncMonitor()

    /// Last flush failure (user-facing). Cleared on a fully successful flush.
    @Published var syncErrorMessage: String?
    /// Set when dive sync succeeded but feed publish (requested offline) failed.
    @Published var feedPublishWarningMessage: String?

    private var pathMonitor: NWPathMonitor?
    private var debounceTask: Task<Void, Never>?
    private var lastSatisfied: Bool?
    private var isFlushing = false

    /// ~750ms — coalesces flapping without feeling sluggish.
    private let debounceNanoseconds: UInt64 = 750_000_000

    private init() {}

    func start() {
        guard pathMonitor == nil else { return }
        let monitor = NWPathMonitor()
        pathMonitor = monitor
        monitor.pathUpdateHandler = { [weak self] path in
            Task { @MainActor in
                self?.handlePathUpdate(path)
            }
        }
        monitor.start(queue: DispatchQueue(label: "divehub.offline.dive.log.sync"))
    }

    func stop() {
        pathMonitor?.cancel()
        pathMonitor = nil
        debounceTask?.cancel()
        debounceTask = nil
        lastSatisfied = nil
    }

    /// Call on foreground / scene active — debounced so it won't spam with path updates.
    func scheduleFlushOnForeground() {
        scheduleDebouncedFlush()
    }

    private func handlePathUpdate(_ path: NWPath) {
        let satisfied = path.status == .satisfied
        let previous = lastSatisfied
        lastSatisfied = satisfied
        guard satisfied else { return }
        // Flush only when becoming online, or on the first satisfied snapshot after start.
        let becameOnline = previous == false
        let firstOnline = previous == nil
        guard becameOnline || firstOnline else { return }
        scheduleDebouncedFlush()
    }

    private func scheduleDebouncedFlush() {
        debounceTask?.cancel()
        debounceTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: self?.debounceNanoseconds ?? 750_000_000)
            guard !Task.isCancelled else { return }
            await self?.flushPendingCreates()
        }
    }

    /// Upload pending offline creates; surface failures; never silently drop entries.
    @discardableResult
    func flushPendingCreates() async -> String? {
        guard AuthenticationService.shared.currentUser?.id != nil else { return nil }
        guard !isFlushing else { return syncErrorMessage }
        isFlushing = true
        defer { isFlushing = false }

        let pending: [DiveLog]
        do {
            pending = try StorageService.shared.loadPendingOfflineDiveLogs() ?? []
        } catch {
            // Corrupt/unreadable queue is not "nothing to sync" — surface and keep trying.
            let msg = NetworkError.userFacingMessage(error)
            syncErrorMessage = msg
            return msg
        }
        guard !pending.isEmpty else {
            syncErrorMessage = nil
            return nil
        }

        let currentUserId = AuthenticationService.shared.currentUser?.id
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        var lastFailure: String?
        var feedPublishFailed = false
        for var log in pending {
            let owner = log.userId.trimmingCharacters(in: .whitespacesAndNewlines)
            // Ownerless / foreign rows must count as failures — never silent skip forever.
            if owner.isEmpty {
                lastFailure = LocalizationService.shared.localizedString(
                    "offlineOwnerless",
                    table: "logbook"
                )
                continue
            }
            if !currentUserId.isEmpty && owner != currentUserId {
                lastFailure = LocalizationService.shared.localizedString(
                    "offlineWrongOwner",
                    table: "logbook"
                )
                continue
            }
            do {
                let serverDiveLogId: String
                if let existing = log.syncedServerDiveLogId?.trimmingCharacters(in: .whitespacesAndNewlines),
                   !existing.isEmpty {
                    // Dive already on server — feed-only retry.
                    serverDiveLogId = existing
                } else {
                    log.photos = try await Self.resolvePhotosForUpload(log.photos)
                    let saved = try await NetworkService.shared.createDiveLog(log)
                    serverDiveLogId = saved.id
                    log.photos = saved.photos
                    try? StorageService.shared.upsertOfflineDiveLog(saved)
                }
                if log.isPublished == true {
                    do {
                        _ = try await NetworkService.shared.createFeedPost(
                            type: .dive,
                            content: log.notes.isEmpty ? nil : log.notes,
                            diveLogId: serverDiveLogId,
                            photos: log.photos
                        )
                    } catch {
                        // Keep a feed-only pending row — do not drop publish forever.
                        feedPublishFailed = true
                        log.syncedServerDiveLogId = serverDiveLogId
                        try StorageService.shared.upsertPendingOfflineDiveLog(log)
                        continue
                    }
                }
                try StorageService.shared.removePendingOfflineDiveLog(id: log.id)
            } catch {
                lastFailure = NetworkError.userFacingMessage(error)
                if case NetworkError.networkUnavailable = error { break }
                if NetworkError.isTransportLikelyNoInternet(error) { break }
                // Non-network: keep entry so user can fix/retry — do not drop.
            }
        }
        syncErrorMessage = lastFailure
        if feedPublishFailed {
            // Dive sync can succeed while feed publish fails — keep a distinct warning
            // so a silent queue clear does not look like "published to feed".
            feedPublishWarningMessage = LocalizationService.shared.localizedString(
                "feedPublishFailed",
                table: "logbook"
            )
        } else if lastFailure == nil {
            // Full success for this flush batch (including no publish requested).
            feedPublishWarningMessage = nil
        }
        return lastFailure
    }

    /// Local `file://` / absolute paths → upload; remote URLs pass through.
    /// Missing local files fail honestly (do not sync without the photos the user attached).
    static func resolvePhotosForUpload(_ photos: [String]) async throws -> [String] {
        guard !photos.isEmpty else { return [] }
        var out: [String] = []
        for path in photos {
            let trimmed = path.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { continue }
            if trimmed.hasPrefix("http://") || trimmed.hasPrefix("https://") || trimmed.hasPrefix("/api/") {
                out.append(trimmed)
                continue
            }
            let fileURL: URL?
            if trimmed.hasPrefix("file://") {
                fileURL = URL(string: trimmed)
            } else if trimmed.hasPrefix("/") {
                fileURL = URL(fileURLWithPath: trimmed)
            } else {
                out.append(trimmed)
                continue
            }
            guard let url = fileURL else {
                throw NetworkError.unknown(
                    NSError(
                        domain: "OfflineDiveLog",
                        code: 404,
                        userInfo: [NSLocalizedDescriptionKey: LocalizationService.shared.localizedString("offlinePhotoMissing", table: "logbook")]
                    )
                )
            }
            guard FileManager.default.fileExists(atPath: url.path),
                  let data = try? Data(contentsOf: url),
                  !data.isEmpty
            else {
                throw NetworkError.unknown(
                    NSError(
                        domain: "OfflineDiveLog",
                        code: 404,
                        userInfo: [NSLocalizedDescriptionKey: LocalizationService.shared.localizedString("offlinePhotoMissing", table: "logbook")]
                    )
                )
            }
            let remote = try await NetworkService.shared.uploadMediaImage(data, fileName: url.lastPathComponent)
            out.append(remote)
        }
        return out
    }
}

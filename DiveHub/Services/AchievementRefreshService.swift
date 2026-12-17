//
//  AchievementRefreshService.swift
//  DiveHub
//
//  Recompute achievements, merge local + server unlocks, queue unlock popups.
//

import Foundation
import Combine

@MainActor
final class AchievementUnlockPresenter: ObservableObject {
    static let shared = AchievementUnlockPresenter()

    @Published var queue: [Achievement] = []

    var current: Achievement? { queue.first }

    private var activeScopeKey: String {
        AchievementPersistence.scopeKey(userId: AuthenticationService.shared.currentUser?.id)
    }

    func enqueue(_ items: [Achievement]) {
        guard !items.isEmpty else { return }
        let existing = Set(queue.map(\.id))
        let fresh = items.filter { !existing.contains($0.id) }
        guard !fresh.isEmpty else { return }
        let scope = activeScopeKey
        // Mark presented immediately so a killed app / skipped dismiss cannot replay popups.
        for item in fresh {
            AchievementPersistence.markPresented(achievementId: item.id, scopeKey: scope)
        }
        queue.append(contentsOf: fresh)
    }

    func dismissCurrent() {
        guard !queue.isEmpty else { return }
        let shown = queue.removeFirst()
        AchievementPersistence.markPresented(achievementId: shown.id, scopeKey: activeScopeKey)
    }

    /// Drop queued popups on logout so User B never sees User A's unlock UI.
    func clearQueue() {
        queue.removeAll()
    }
}

@MainActor
final class AchievementRefreshService: ObservableObject {
    static let shared = AchievementRefreshService()

    @Published private(set) var lastAchievements: [Achievement] = []
    /// Set when POST /achievements sync fails after a local unlock (cloud permanence at risk).
    @Published private(set) var serverSyncError: String?
    /// Soft warning when friends API fails (progress may use last-known count or be unavailable).
    @Published private(set) var friendsLoadError: String?

    private var isRunning = false

    /// Recompute + sync. Returns full list for UI.
    @discardableResult
    func reevaluate(showPopups: Bool = true) async -> [Achievement] {
        guard !isRunning else { return lastAchievements }
        isRunning = true
        defer { isRunning = false }

        guard let user = AuthenticationService.shared.currentUser else {
            lastAchievements = []
            return []
        }
        let scope = AchievementPersistence.scopeKey(userId: user.id)

        let lang = LocalizationService.shared.currentLanguage
        var logs: [DiveLog] = []
        var friendsCount = 0
        var friendsReliable = true
        friendsLoadError = nil

        do {
            logs = try await NetworkService.shared.getDiveLogs(userId: user.id)
        } catch {
            logs = (try? StorageService.shared.loadOfflineDiveLogs()) ?? []
        }
        // Pending offline creates must count toward progress (parity with statistics / logbook).
        let pending = ((try? StorageService.shared.loadPendingOfflineDiveLogs()) ?? [])
            .filter { ($0.syncedServerDiveLogId ?? "").isEmpty }
            .filter { $0.userId.trimmingCharacters(in: .whitespacesAndNewlines) == user.id }
        if !pending.isEmpty {
            var byId: [String: DiveLog] = [:]
            for log in logs { byId[log.id] = log }
            for offline in pending where byId[offline.id] == nil {
                byId[offline.id] = offline
            }
            logs = Array(byId.values)
        }
        do {
            friendsCount = try await NetworkService.shared.getFriends().count
            AchievementPersistence.setLastFriendsCount(friendsCount, scopeKey: scope)
            friendsReliable = true
        } catch {
            if let cached = AchievementPersistence.lastFriendsCount(scopeKey: scope) {
                friendsCount = cached
                friendsReliable = true
                friendsLoadError = LocalizationService.shared.localizedString(
                    "achievementsFriendsStale",
                    table: "common"
                )
            } else {
                friendsCount = 0
                friendsReliable = false
                friendsLoadError = LocalizationService.shared.localizedString(
                    "achievementsFriendsUnavailable",
                    table: "common"
                )
            }
        }

        let context = AchievementContext(
            logs: logs,
            user: user,
            friendsCount: friendsCount,
            friendsCountReliable: friendsReliable
        )
        var computed = AchievementEngine.buildAchievements(context: context, language: lang)

        // Merge server unlocks (earliest wins conceptually via Persistence merge).
        if let server = try? await NetworkService.shared.getMyAchievements() {
            computed = AchievementPersistence.mergeServerUnlocks(computed, serverItems: server.items)
        }

        let previouslyUnlocked = AchievementPersistence.unlockedIds(scopeKey: scope)
        let previouslyPresented = AchievementPersistence.presentedIds(scopeKey: scope)

        let merged = AchievementPersistence.mergeWithSnapshot(computed, scopeKey: scope)
        lastAchievements = merged

        // Empty local snapshot ⇒ first run after install / cleared prefs.
        // Persist quietly; do not treat historical unlocks as brand-new popups.
        let seedingLocalCache = previouslyUnlocked.isEmpty
        let newlyUnlocked: [Achievement]
        if !showPopups || seedingLocalCache {
            newlyUnlocked = []
        } else {
            newlyUnlocked = merged.filter { a in
                guard a.unlockedAt != nil else { return false }
                return !previouslyUnlocked.contains(a.id) && !previouslyPresented.contains(a.id)
            }
        }

        if !newlyUnlocked.isEmpty {
            AchievementUnlockPresenter.shared.enqueue(newlyUnlocked)
        }
        if seedingLocalCache {
            for a in merged where a.unlockedAt != nil {
                AchievementPersistence.markPresented(achievementId: a.id, scopeKey: scope)
            }
        }

        // Push unlocks to server — surface failure (do not swallow).
        let unlockPayload = merged.compactMap { a -> AchievementUnlockDTO? in
            guard let at = a.unlockedAt else { return nil }
            return AchievementUnlockDTO(id: a.id, unlockedAt: at)
        }
        if !unlockPayload.isEmpty {
            do {
                _ = try await NetworkService.shared.syncMyAchievements(unlockPayload)
                serverSyncError = nil
                AchievementPersistence.setServerSyncPending(false, scopeKey: scope)
            } catch {
                serverSyncError = NetworkError.userFacingMessage(error)
                AchievementPersistence.setServerSyncPending(true, scopeKey: scope)
            }
        } else if AchievementPersistence.isServerSyncPending(scopeKey: scope) {
            // Nothing to push but prior failure flag remains until a successful sync with payload.
            serverSyncError = serverSyncError
                ?? LocalizationService.shared.localizedString("achievementsServerSyncFailed", table: "common")
        }

        return merged
    }

    /// Retry cloud sync of current unlock snapshot (e.g. banner Retry).
    func retryServerSync() async {
        let scope = AchievementPersistence.scopeKey(
            userId: AuthenticationService.shared.currentUser?.id
        )
        let unlockPayload = lastAchievements.compactMap { a -> AchievementUnlockDTO? in
            guard let at = a.unlockedAt else { return nil }
            return AchievementUnlockDTO(id: a.id, unlockedAt: at)
        }
        guard !unlockPayload.isEmpty else {
            AchievementPersistence.setServerSyncPending(false, scopeKey: scope)
            serverSyncError = nil
            return
        }
        do {
            _ = try await NetworkService.shared.syncMyAchievements(unlockPayload)
            serverSyncError = nil
            AchievementPersistence.setServerSyncPending(false, scopeKey: scope)
        } catch {
            serverSyncError = NetworkError.userFacingMessage(error)
            AchievementPersistence.setServerSyncPending(true, scopeKey: scope)
        }
    }
}

struct AchievementUnlockDTO: Codable {
    let id: String
    let unlockedAt: Date
}

struct AchievementsSyncResponse: Codable {
    let items: [AchievementUnlockDTO]
}

//
//  AchievementPersistence.swift
//  DiveHub
//
//  Кэш дат разблокировки + какие popup уже показали.
//

import Foundation

enum AchievementPersistence {
    private static let key = "divehub.achievement_unlock_snapshot_v1"
    private static let presentedKey = "divehub.achievement_presented_v1"
    private static let lastFriendsCountKey = "divehub.achievement_last_friends_count_v1"
    private static let serverSyncPendingKey = "divehub.achievement_server_sync_pending_v1"

    /// Scope prefs by account so logout/login cannot bleed unlocks across users.
    static func scopeKey(userId: String?) -> String {
        let id = (userId ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return id.isEmpty ? "anonymous" : "user:\(id)"
    }

    private static func metaKey(_ base: String, scopeKey: String) -> String {
        "\(base).\(scopeKey)"
    }

    /// Last successfully fetched friends count (avoids treating API failure as 0 friends).
    static func lastFriendsCount(scopeKey: String) -> Int? {
        let k = metaKey(lastFriendsCountKey, scopeKey: scopeKey)
        guard UserDefaults.standard.object(forKey: k) != nil else { return nil }
        return UserDefaults.standard.integer(forKey: k)
    }

    static func setLastFriendsCount(_ count: Int, scopeKey: String) {
        UserDefaults.standard.set(count, forKey: metaKey(lastFriendsCountKey, scopeKey: scopeKey))
    }

    static func isServerSyncPending(scopeKey: String) -> Bool {
        UserDefaults.standard.bool(forKey: metaKey(serverSyncPendingKey, scopeKey: scopeKey))
    }

    static func setServerSyncPending(_ pending: Bool, scopeKey: String) {
        UserDefaults.standard.set(pending, forKey: metaKey(serverSyncPendingKey, scopeKey: scopeKey))
    }

    /// `user:{id}` = signed-in account; `me` = legacy unscoped (cleared on logout).
    private static func storageId(scopeKey: String, achievementId: String) -> String {
        "\(scopeKey)|\(achievementId)"
    }

    /// Старый формат хранил только `achId → timestamp` без scope; переносим в target scope.
    private static func migrateLegacySnapshotIfNeeded(
        _ all: inout [String: Double],
        intoScopeKey targetScope: String
    ) {
        let legacyKeys = all.keys.filter { !$0.contains("|") }
        let mePrefix = "me|"
        var changed = false
        for id in legacyKeys {
            let sk = storageId(scopeKey: targetScope, achievementId: id)
            if all[sk] == nil, let ts = all[id] {
                all[sk] = ts
            }
            all.removeValue(forKey: id)
            changed = true
        }
        // Move legacy `me|…` into the signed-in user scope once, then drop `me`.
        if targetScope != "me" {
            let meKeys = all.keys.filter { $0.hasPrefix(mePrefix) }
            for meKey in meKeys {
                let achId = String(meKey.dropFirst(mePrefix.count))
                let sk = storageId(scopeKey: targetScope, achievementId: achId)
                if all[sk] == nil, let ts = all[meKey] {
                    all[sk] = ts
                }
                all.removeValue(forKey: meKey)
                changed = true
            }
        }
        if changed {
            UserDefaults.standard.set(all, forKey: key)
        }
    }

    static func unlockedIds(scopeKey: String) -> Set<String> {
        var all = (UserDefaults.standard.dictionary(forKey: key) as? [String: Double]) ?? [:]
        migrateLegacySnapshotIfNeeded(&all, intoScopeKey: scopeKey)
        let prefix = "\(scopeKey)|"
        return Set(all.keys.compactMap { k in
            guard k.hasPrefix(prefix) else { return nil }
            return String(k.dropFirst(prefix.count))
        })
    }

    static func presentedIds(scopeKey: String) -> Set<String> {
        migrateLegacyPresentedIfNeeded(intoScopeKey: scopeKey)
        let all = (UserDefaults.standard.array(forKey: presentedKey) as? [String]) ?? []
        let prefix = "\(scopeKey)|"
        return Set(all.compactMap { k in
            guard k.hasPrefix(prefix) else { return nil }
            return String(k.dropFirst(prefix.count))
        })
    }

    static func markPresented(achievementId: String, scopeKey: String) {
        migrateLegacyPresentedIfNeeded(intoScopeKey: scopeKey)
        var all = (UserDefaults.standard.array(forKey: presentedKey) as? [String]) ?? []
        let sk = storageId(scopeKey: scopeKey, achievementId: achievementId)
        if !all.contains(sk) {
            all.append(sk)
            UserDefaults.standard.set(all, forKey: presentedKey)
        }
    }

    /// Old format stored bare achievement ids / `me|id`; migrate into target scope.
    private static func migrateLegacyPresentedIfNeeded(intoScopeKey targetScope: String) {
        let all = (UserDefaults.standard.array(forKey: presentedKey) as? [String]) ?? []
        guard !all.isEmpty else { return }
        let needsBare = all.contains(where: { !$0.contains("|") })
        let needsMe = targetScope != "me" && all.contains(where: { $0.hasPrefix("me|") })
        guard needsBare || needsMe else { return }
        var next: [String] = []
        var seen = Set<String>()
        for id in all {
            let sk: String
            if !id.contains("|") {
                sk = storageId(scopeKey: targetScope, achievementId: id)
            } else if id.hasPrefix("me|"), targetScope != "me" {
                sk = storageId(scopeKey: targetScope, achievementId: String(id.dropFirst(3)))
            } else {
                sk = id
            }
            if seen.insert(sk).inserted {
                next.append(sk)
            }
        }
        UserDefaults.standard.set(next, forKey: presentedKey)
    }

    /// Drop local unlock / presented / meta for this account (and legacy `"me"`).
    static func clearForUser(userId: String?) {
        let scopes = Set([scopeKey(userId: userId), "me", "anonymous"])
        var all = (UserDefaults.standard.dictionary(forKey: key) as? [String: Double]) ?? [:]
        if !all.isEmpty {
            all = all.filter { entry in
                !scopes.contains(where: { entry.key.hasPrefix("\($0)|") })
            }
            UserDefaults.standard.set(all, forKey: key)
        }
        var presented = (UserDefaults.standard.array(forKey: presentedKey) as? [String]) ?? []
        if !presented.isEmpty {
            presented = presented.filter { entry in
                !scopes.contains(where: { entry.hasPrefix("\($0)|") })
            }
            UserDefaults.standard.set(presented, forKey: presentedKey)
        }
        for scope in scopes {
            UserDefaults.standard.removeObject(forKey: metaKey(lastFriendsCountKey, scopeKey: scope))
            UserDefaults.standard.removeObject(forKey: metaKey(serverSyncPendingKey, scopeKey: scope))
        }
        // Legacy unscoped meta keys.
        UserDefaults.standard.removeObject(forKey: lastFriendsCountKey)
        UserDefaults.standard.removeObject(forKey: serverSyncPendingKey)
    }

    /// Apply server unlock timestamps (keep earliest if both present).
    static func mergeServerUnlocks(
        _ computed: [Achievement],
        serverItems: [AchievementUnlockDTO]
    ) -> [Achievement] {
        let byId = Dictionary(uniqueKeysWithValues: serverItems.map { ($0.id, $0.unlockedAt) })
        return computed.map { a in
            guard let serverDate = byId[a.id] else { return a }
            let date: Date
            if let local = a.unlockedAt {
                date = min(local, serverDate)
            } else {
                date = serverDate
            }
            return Achievement(
                id: a.id,
                title: a.title,
                description: a.description,
                iconName: a.iconName,
                unlockedAt: date,
                progressFraction: 1.0,
                progressText: a.progressText
            )
        }
    }

    /// Подставляет `unlockedAt` из снапшота, если свежий расчёт дал `nil` (например, нет сети).
    static func mergeWithSnapshot(_ computed: [Achievement], scopeKey: String) -> [Achievement] {
        var all = (UserDefaults.standard.dictionary(forKey: key) as? [String: Double]) ?? [:]
        migrateLegacySnapshotIfNeeded(&all, intoScopeKey: scopeKey)
        let out = computed.map { a -> Achievement in
            let sk = storageId(scopeKey: scopeKey, achievementId: a.id)
            var date = a.unlockedAt
            if date == nil, let ts = all[sk] {
                date = Date(timeIntervalSince1970: ts)
            } else if let local = date, let ts = all[sk] {
                date = min(local, Date(timeIntervalSince1970: ts))
            }
            let fraction: Double? = (date != nil) ? 1.0 : a.progressFraction
            return Achievement(
                id: a.id,
                title: a.title,
                description: a.description,
                iconName: a.iconName,
                unlockedAt: date,
                progressFraction: fraction,
                progressText: a.progressText
            )
        }
        for a in out {
            let sk = storageId(scopeKey: scopeKey, achievementId: a.id)
            if a.unlockedAt != nil {
                all[sk] = a.unlockedAt!.timeIntervalSince1970
            } else {
                all.removeValue(forKey: sk)
            }
        }
        UserDefaults.standard.set(all, forKey: key)
        return out
    }
}

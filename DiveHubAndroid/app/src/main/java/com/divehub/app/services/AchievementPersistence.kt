package com.divehub.app.services

import android.content.Context
import java.time.Instant

object AchievementPersistence {
    private const val PREF = "divehub_achievements_v1"
    private const val PRESENTED_PREF = "divehub_achievements_presented_v1"
    private const val META_PREF = "divehub_achievements_meta_v1"
    private const val KEY_LAST_FRIENDS = "last_friends_count"
    private const val KEY_SERVER_SYNC_PENDING = "server_sync_pending"

    /** Scope prefs by account so logout/login cannot bleed unlocks across users. */
    fun scopeKey(userId: String?): String {
        val id = userId?.trim().orEmpty()
        return if (id.isNotEmpty()) "user:$id" else "anonymous"
    }

    fun lastFriendsCount(context: Context, keyScope: String): Int? {
        val prefs = context.getSharedPreferences(META_PREF, Context.MODE_PRIVATE)
        val key = "$keyScope:$KEY_LAST_FRIENDS"
        if (!prefs.contains(key)) return null
        return prefs.getInt(key, 0)
    }

    fun setLastFriendsCount(context: Context, keyScope: String, count: Int) {
        context.getSharedPreferences(META_PREF, Context.MODE_PRIVATE)
            .edit()
            .putInt("$keyScope:$KEY_LAST_FRIENDS", count)
            .apply()
    }

    fun isServerSyncPending(context: Context, keyScope: String): Boolean =
        context.getSharedPreferences(META_PREF, Context.MODE_PRIVATE)
            .getBoolean("$keyScope:$KEY_SERVER_SYNC_PENDING", false)

    fun setServerSyncPending(context: Context, keyScope: String, pending: Boolean) {
        context.getSharedPreferences(META_PREF, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("$keyScope:$KEY_SERVER_SYNC_PENDING", pending)
            .apply()
    }

    fun unlockedIds(context: Context, keyScope: String): Set<String> {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return prefs.all.keys
            .filter { it.startsWith("$keyScope:") }
            .map { it.removePrefix("$keyScope:") }
            .toSet()
    }

    fun presentedIds(context: Context, keyScope: String): Set<String> {
        val prefs = context.getSharedPreferences(PRESENTED_PREF, Context.MODE_PRIVATE)
        // Copy — SharedPreferences may return its live set; never read it in place.
        return HashSet(prefs.getStringSet(keyScope, emptySet()) ?: emptySet())
    }

    fun markPresented(context: Context, keyScope: String, achievementId: String) {
        markPresented(context, keyScope, setOf(achievementId))
    }

    fun markPresented(context: Context, keyScope: String, achievementIds: Collection<String>) {
        if (achievementIds.isEmpty()) return
        val prefs = context.getSharedPreferences(PRESENTED_PREF, Context.MODE_PRIVATE)
        val cur = HashSet(prefs.getStringSet(keyScope, emptySet()) ?: emptySet())
        val before = cur.size
        cur.addAll(achievementIds)
        if (cur.size == before) return
        // New HashSet instance so putStringSet is not a no-op on some Android versions.
        prefs.edit().putStringSet(keyScope, HashSet(cur)).apply()
    }

    fun mergeServer(
        computed: List<AchievementComputed>,
        server: Map<String, Long>,
    ): List<AchievementComputed> {
        return computed.map { a ->
            val serverTs = server[a.id] ?: return@map a
            val local = a.unlockedAtEpochSec
            val earliest = if (local == null) serverTs else minOf(local, serverTs)
            a.copy(unlockedAtEpochSec = earliest, progressFraction = 1.0)
        }
    }

    fun merge(context: Context, keyScope: String, computed: List<AchievementComputed>): List<AchievementComputed> {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val out = computed.map { a ->
            val key = "$keyScope:${a.id}"
            val saved = prefs.getLong(key, 0L).takeIf { it > 0L }
            when {
                a.unlockedAtEpochSec == null && saved != null ->
                    a.copy(unlockedAtEpochSec = saved, progressFraction = 1.0)
                a.unlockedAtEpochSec != null && saved != null ->
                    a.copy(unlockedAtEpochSec = minOf(a.unlockedAtEpochSec!!, saved), progressFraction = 1.0)
                else -> a
            }
        }
        prefs.edit().apply {
            out.forEach { a ->
                val key = "$keyScope:${a.id}"
                val ts = a.unlockedAtEpochSec
                if (ts != null) putLong(key, ts) else remove(key)
            }
        }.apply()
        return out
    }

    /**
     * Drop all locally cached unlock / presented / meta state for [keyScope]
     * (and legacy unscoped `"me"` keys) so the next account starts clean.
     */
    fun clearForUser(context: Context, userId: String?) {
        val scopes = linkedSetOf(scopeKey(userId), "me")
        val unlockPrefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val unlockEdit = unlockPrefs.edit()
        for (key in unlockPrefs.all.keys) {
            if (scopes.any { key.startsWith("$it:") }) {
                unlockEdit.remove(key)
            }
        }
        unlockEdit.apply()

        val presentedPrefs = context.getSharedPreferences(PRESENTED_PREF, Context.MODE_PRIVATE)
        val presentedEdit = presentedPrefs.edit()
        for (scope in scopes) {
            presentedEdit.remove(scope)
        }
        presentedEdit.apply()

        val metaPrefs = context.getSharedPreferences(META_PREF, Context.MODE_PRIVATE)
        val metaEdit = metaPrefs.edit()
        for (scope in scopes) {
            metaEdit.remove("$scope:$KEY_LAST_FRIENDS")
            metaEdit.remove("$scope:$KEY_SERVER_SYNC_PENDING")
        }
        // Legacy unscoped meta keys from pre-userId prefs.
        metaEdit.remove(KEY_LAST_FRIENDS)
        metaEdit.remove(KEY_SERVER_SYNC_PENDING)
        metaEdit.apply()
    }

    fun parseIsoToEpoch(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        return runCatching { Instant.parse(raw).epochSecond }.getOrNull()
    }
}

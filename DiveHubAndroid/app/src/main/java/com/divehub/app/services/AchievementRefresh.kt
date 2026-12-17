package com.divehub.app.services

import android.content.Context
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.remote.dto.AchievementUnlockDto
import com.divehub.app.data.remote.dto.DiveLogDto
import com.divehub.app.data.remote.dto.SyncAchievementsRequest
import com.divehub.app.localization.AppLocale
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

object AchievementUnlockBus {
    private val _queue = MutableStateFlow<List<AchievementComputed>>(emptyList())
    val queue: StateFlow<List<AchievementComputed>> = _queue.asStateFlow()

    @Volatile
    private var activeScopeKey: String = "anonymous"

    fun setActiveScope(keyScope: String) {
        activeScopeKey = keyScope.ifBlank { "anonymous" }
    }

    fun clearQueue() {
        _queue.value = emptyList()
    }

    fun enqueue(context: Context, keyScope: String, items: List<AchievementComputed>) {
        if (items.isEmpty()) return
        val existing = _queue.value.map { it.id }.toSet()
        val fresh = items.filter { it.id !in existing }
        if (fresh.isEmpty()) return
        // Mark presented immediately so a killed app / skipped dismiss cannot replay popups.
        AchievementPersistence.markPresented(context, keyScope, fresh.map { it.id })
        _queue.value = _queue.value + fresh
    }

    fun dismissCurrent(context: Context) {
        val cur = _queue.value
        if (cur.isEmpty()) return
        val shown = cur.first()
        AchievementPersistence.markPresented(context, activeScopeKey, shown.id)
        _queue.value = cur.drop(1)
    }
}

object AchievementRefresh {
    private val mutex = Mutex()

    private val _serverSyncError = MutableStateFlow<String?>(null)
    val serverSyncError: StateFlow<String?> = _serverSyncError.asStateFlow()

    private val _friendsLoadError = MutableStateFlow<String?>(null)
    val friendsLoadError: StateFlow<String?> = _friendsLoadError.asStateFlow()

    private val _diveLogsLoadError = MutableStateFlow<String?>(null)
    val diveLogsLoadError: StateFlow<String?> = _diveLogsLoadError.asStateFlow()

    private val _serverUnlocksLoadError = MutableStateFlow<String?>(null)
    val serverUnlocksLoadError: StateFlow<String?> = _serverUnlocksLoadError.asStateFlow()

    private val _lastAchievements = MutableStateFlow<List<AchievementComputed>>(emptyList())
    /** Last successful remote dive-log list — avoid treating fetch failure as zero dives. */
    @Volatile
    private var lastRemoteDiveLogs: List<DiveLogDto>? = null

    @Volatile
    private var lastScopeKey: String = "anonymous"

    fun lastScopeKey(): String = lastScopeKey

    suspend fun reevaluate(
        context: Context,
        graph: AppGraph,
        showPopups: Boolean = true,
    ): List<AchievementComputed> = mutex.withLock {
        val app = context.applicationContext
        val authRepo = AuthRepository(graph)
        val user = authRepo.cachedUser()
            ?: runCatching { graph.authApi().me() }.getOrNull()
        val keyScope = AchievementPersistence.scopeKey(user?.id)
        lastScopeKey = keyScope
        AchievementUnlockBus.setActiveScope(keyScope)

        _diveLogsLoadError.value = null
        val remoteResult = runCatching { graph.diveLogsApi().list() }
        val remote: List<DiveLogDto>
        val diveLogsReliable: Boolean
        if (remoteResult.isSuccess) {
            remote = remoteResult.getOrDefault(emptyList())
            lastRemoteDiveLogs = remote
            diveLogsReliable = true
        } else {
            val cached = lastRemoteDiveLogs
            if (cached != null) {
                remote = cached
                diveLogsReliable = true
                _diveLogsLoadError.value = app.getString(R.string.achievements_dive_logs_stale)
            } else {
                remote = emptyList()
                diveLogsReliable = false
                _diveLogsLoadError.value = app.getString(R.string.achievements_dive_logs_unavailable)
            }
        }
        // Pending offline creates must count toward progress (parity with statistics / logbook merge).
        val pending = runCatching {
            graph.offlineDiveLogQueue.loadPendingDiveCreates().map { it.toDiveLogDto() }
        }.getOrDefault(emptyList())
        val logs = com.divehub.app.data.LogbookRepository(graph).mergeWithOffline(remote, pending)

        _friendsLoadError.value = null
        val friendsResult = runCatching { graph.socialApi().friends().size }
        val friendsCount: Int
        val friendsReliable: Boolean
        if (friendsResult.isSuccess) {
            friendsCount = friendsResult.getOrDefault(0)
            AchievementPersistence.setLastFriendsCount(app, keyScope, friendsCount)
            friendsReliable = true
        } else {
            val cached = AchievementPersistence.lastFriendsCount(app, keyScope)
            if (cached != null) {
                friendsCount = cached
                friendsReliable = true
                _friendsLoadError.value = app.getString(R.string.achievements_friends_stale)
            } else {
                friendsCount = 0
                friendsReliable = false
                _friendsLoadError.value = app.getString(R.string.achievements_friends_unavailable)
            }
        }
        // App language (TokenStore / AppLocale), not device Locale — otherwise EN titles on RU UI.
        val lang = runCatching { graph.tokenStore.getAppLanguageTag() }
            .getOrNull()
            ?.trim()
            ?.ifBlank { null }
            ?: AppLocale.languageTag.trim().ifBlank { "ru" }
        val ctx = AchievementContext(
            logs = logs,
            user = user,
            friendsCount = friendsCount,
            languageTag = lang,
            friendsCountReliable = friendsReliable,
            diveLogsReliable = diveLogsReliable,
        )
        var computed = AchievementEngine.build(AchievementCatalog.all, ctx)

        _serverUnlocksLoadError.value = null
        val serverResult = runCatching { graph.usersApi().getMyAchievements().items }
        val serverItems = serverResult.getOrDefault(emptyList())
        if (serverResult.isFailure) {
            // Do not treat fetch failure as "no server unlocks" — keep local merge only and surface stale.
            _serverUnlocksLoadError.value = app.getString(R.string.achievements_server_unlocks_stale)
        }
        val serverMap = serverItems.mapNotNull { dto ->
            val ts = AchievementPersistence.parseIsoToEpoch(dto.unlockedAt) ?: return@mapNotNull null
            dto.id to ts
        }.toMap()
        if (serverResult.isSuccess) {
            computed = AchievementPersistence.mergeServer(computed, serverMap)
        }

        val previouslyUnlocked = AchievementPersistence.unlockedIds(context, keyScope)
        val previouslyPresented = AchievementPersistence.presentedIds(context, keyScope)
        val merged = AchievementPersistence.merge(context, keyScope, computed)
        _lastAchievements.value = merged

        // Empty local snapshot ⇒ first run after install / cleared prefs / package change.
        // Persist quietly; do not treat historical unlocks as brand-new popups.
        val seedingLocalCache = previouslyUnlocked.isEmpty()
        val newly = if (!showPopups || seedingLocalCache) {
            emptyList()
        } else {
            merged.filter {
                it.unlockedAtEpochSec != null &&
                    it.id !in previouslyUnlocked &&
                    it.id !in previouslyPresented
            }
        }
        if (newly.isNotEmpty()) {
            AchievementUnlockBus.enqueue(context, keyScope, newly)
        }
        if (seedingLocalCache) {
            AchievementPersistence.markPresented(
                context,
                keyScope,
                merged.mapNotNull { a -> a.id.takeIf { a.unlockedAtEpochSec != null } },
            )
        }

        val payload = merged.mapNotNull { a ->
            val ts = a.unlockedAtEpochSec ?: return@mapNotNull null
            AchievementUnlockDto(
                id = a.id,
                unlockedAt = Instant.ofEpochSecond(ts).toString(),
            )
        }
        if (payload.isNotEmpty()) {
            runCatching {
                graph.usersApi().syncMyAchievements(SyncAchievementsRequest(payload))
            }.onSuccess {
                _serverSyncError.value = null
                AchievementPersistence.setServerSyncPending(app, keyScope, false)
            }.onFailure { e ->
                _serverSyncError.value = app.userFacingErrorMessage(e)
                AchievementPersistence.setServerSyncPending(app, keyScope, true)
            }
        } else if (AchievementPersistence.isServerSyncPending(app, keyScope)) {
            _serverSyncError.value = _serverSyncError.value
                ?: app.getString(R.string.achievements_server_sync_failed)
        }
        merged
    }

    /** Retry cloud sync of current unlock snapshot. */
    suspend fun retryServerSync(context: Context, graph: AppGraph) {
        val app = context.applicationContext
        val keyScope = lastScopeKey
        val payload = _lastAchievements.value.mapNotNull { a ->
            val ts = a.unlockedAtEpochSec ?: return@mapNotNull null
            AchievementUnlockDto(
                id = a.id,
                unlockedAt = Instant.ofEpochSecond(ts).toString(),
            )
        }
        if (payload.isEmpty()) {
            AchievementPersistence.setServerSyncPending(app, keyScope, false)
            _serverSyncError.value = null
            return
        }
        runCatching {
            graph.usersApi().syncMyAchievements(SyncAchievementsRequest(payload))
        }.onSuccess {
            _serverSyncError.value = null
            AchievementPersistence.setServerSyncPending(app, keyScope, false)
        }.onFailure { e ->
            _serverSyncError.value = app.userFacingErrorMessage(e)
            AchievementPersistence.setServerSyncPending(app, keyScope, true)
        }
    }

    /** Call on logout so the next account cannot inherit unlocks / popup state. */
    fun clearSessionLocal(context: Context, userId: String?) {
        AchievementPersistence.clearForUser(context.applicationContext, userId)
        AchievementUnlockBus.clearQueue()
        AchievementUnlockBus.setActiveScope("anonymous")
        lastScopeKey = "anonymous"
        lastRemoteDiveLogs = null
        _lastAchievements.value = emptyList()
        _serverSyncError.value = null
        _friendsLoadError.value = null
        _diveLogsLoadError.value = null
        _serverUnlocksLoadError.value = null
    }
}

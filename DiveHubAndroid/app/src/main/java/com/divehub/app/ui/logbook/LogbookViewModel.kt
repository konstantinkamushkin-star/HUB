package com.divehub.app.ui.logbook

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.FeedRepository
import com.divehub.app.data.LogbookRepository
import com.divehub.app.data.remote.dto.DiveLogDto
import com.divehub.app.util.DiveLogTitle
import com.divehub.app.util.UserFacingError
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

data class LogbookStats(
    val totalDives: Int = 0,
    val totalBottomTime: Int = 0,
    val deepestDive: Double = 0.0,
)

enum class LogbookSortOption {
    NEWEST_FIRST,
    OLDEST_FIRST,
    DEPTH,
    DURATION,
    ALPHABET,
}

data class LogbookUiState(
    val loading: Boolean = true,
    val error: String? = null,
    /** Flush/sync failure for offline queue — surfaced separately from list load errors. */
    val syncError: String? = null,
    val logs: List<DiveLogDto> = emptyList(),
    val searchText: String = "",
    val sortOption: LogbookSortOption = LogbookSortOption.NEWEST_FIRST,
    val stats: LogbookStats = LogbookStats(),
    val imageApiRoot: String = "",
    val displayedLogs: List<DiveLogDto> = emptyList(),
)

class LogbookViewModel(
    private val graph: AppGraph,
    private val repo: LogbookRepository,
    private val feedRepo: FeedRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(LogbookUiState())
    val state: StateFlow<LogbookUiState> = _state.asStateFlow()

    init { refresh() }

    fun setSearchText(text: String) {
        _state.update { it.copy(searchText = text, displayedLogs = computeDisplayed(it.logs, text, it.sortOption)) }
    }

    fun setSortOption(option: LogbookSortOption) {
        _state.update { it.copy(sortOption = option, displayedLogs = computeDisplayed(it.logs, it.searchText, option)) }
    }

    private fun computeDisplayed(
        logs: List<DiveLogDto>,
        searchText: String,
        sortOption: LogbookSortOption,
    ): List<DiveLogDto> {
        val q = searchText.trim().lowercase(Locale.ROOT)
        val filtered = if (q.isEmpty()) {
            logs
        } else {
            logs.filter { log ->
                val haystack = listOfNotNull(
                    log.locationName,
                    log.notes,
                    log.current,
                    log.diveType,
                    log.fishSpecies?.joinToString(" "),
                ).joinToString(" ").lowercase(Locale.ROOT)
                haystack.contains(q)
            }
        }
        return when (sortOption) {
            LogbookSortOption.NEWEST_FIRST -> filtered.sortedByDescending { it.date }
            LogbookSortOption.OLDEST_FIRST -> filtered.sortedBy { it.date }
            LogbookSortOption.DEPTH -> filtered.sortedByDescending { it.maxDepth }
            LogbookSortOption.DURATION -> filtered.sortedByDescending { it.duration }
            LogbookSortOption.ALPHABET -> filtered.sortedBy { log -> displayTitle(log).lowercase(Locale.ROOT) }
        }
    }

    fun displayTitle(log: DiveLogDto): String {
        val date = runCatching { LocalDate.parse(log.date.take(10)) }.getOrNull() ?: LocalDate.now()
        return DiveLogTitle.resolve(
            customTitle = log.title,
            reefOrSite = log.locationName,
            date = date,
            diveNumber = 1,
            fallbackFormat = graph.application.getString(R.string.logbook_dive_fallback_title),
        )
    }

    private fun applyLogs(
        prev: LogbookUiState,
        logs: List<DiveLogDto>,
        error: String?,
        syncError: String?,
        imageApiRoot: String,
        loading: Boolean = false,
    ): LogbookUiState {
        val sorted = logs.sortedByDescending { it.date }
        return prev.copy(
            loading = loading,
            error = error,
            syncError = syncError,
            logs = sorted,
            displayedLogs = computeDisplayed(sorted, prev.searchText, prev.sortOption),
            stats = LogbookStats(
                totalDives = sorted.size,
                totalBottomTime = sorted.sumOf { it.duration },
                deepestDive = sorted.maxOfOrNull { it.maxDepth } ?: 0.0,
            ),
            imageApiRoot = imageApiRoot,
        )
    }

    fun refresh() {
        viewModelScope.launch {
            val imgRoot = graph.tokenStore.getRootBaseUrl()
            val prev = _state.value
            _state.value = prev.copy(loading = true, error = null, imageApiRoot = imgRoot)

            val flush = runCatching {
                repo.flushOfflineQueue(graph.application)
            }.getOrElse {
                com.divehub.app.data.OfflineFlushResult(
                    failedCount = 1,
                    syncError = graph.application.getString(R.string.logbook_offline_sync_failed),
                )
            }
            val syncMsg = when {
                flush.failedCount > 0 ->
                    flush.syncError?.takeIf { it.isNotBlank() }
                        ?: graph.application.getString(R.string.logbook_offline_sync_failed)
                flush.feedPublishWarning != null -> flush.feedPublishWarning
                else -> null
            }

            val offline = runCatching { repo.loadOfflinePendingDtos() }.getOrDefault(emptyList())

            runCatching { repo.list() }
                .onSuccess { remote ->
                    val merged = repo.mergeWithOffline(remote, offline)
                    _state.value = applyLogs(
                        prev = prev,
                        logs = merged,
                        error = null,
                        syncError = syncMsg,
                        imageApiRoot = imgRoot,
                    )
                }
                .onFailure { e ->
                    // Merge offline into whatever we already have — never replace a full
                    // in-memory list with a tiny offline snapshot (prior wipe bug).
                    val base = if (prev.logs.isEmpty()) emptyList() else prev.logs
                    val merged = repo.mergeWithOffline(base, offline)
                    _state.value = applyLogs(
                        prev = prev,
                        logs = merged,
                        error = AuthRepository(graph).parseErrorMessage(e),
                        syncError = syncMsg,
                        imageApiRoot = imgRoot,
                    )
                }
        }
    }

    fun clearSyncError() {
        _state.update { it.copy(syncError = null) }
    }

    fun deleteLog(
        logId: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        viewModelScope.launch {
            runCatching { repo.delete(logId) }
                .onSuccess {
                    _state.update { s ->
                        val updated = s.logs.filterNot { it.id == logId }
                        s.copy(
                            logs = updated,
                            displayedLogs = computeDisplayed(updated, s.searchText, s.sortOption),
                            stats = LogbookStats(
                                totalDives = updated.size,
                                totalBottomTime = updated.sumOf { it.duration },
                                deepestDive = updated.maxOfOrNull { it.maxDepth } ?: 0.0,
                            ),
                            error = null,
                        )
                    }
                    onSuccess()
                }
                .onFailure { e ->
                    onError(graph.application.userFacingErrorMessage(e))
                }
        }
    }

    fun shareDiveToFeed(
        log: DiveLogDto,
        shareText: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        viewModelScope.launch {
            runCatching {
                feedRepo.create(
                    content = shareText.ifBlank { null },
                    type = "dive",
                    photos = log.photoUrls.orEmpty(),
                    diveLogId = log.id,
                )
            }.onSuccess { onSuccess() }
                .onFailure { e -> onError(graph.application.userFacingErrorMessage(e)) }
        }
    }

    fun addDive(
        context: Context,
        date: LocalDate,
        durationMin: Int,
        maxDepth: Double,
        avgDepth: Double?,
        temp: Double?,
        visibility: Double?,
        current: String?,
        diveType: String?,
        notes: String?,
        photoUris: List<Uri>,
        startTime: String? = null,
        title: String? = null,
        locationName: String? = null,
        diveSiteId: String? = null,
        diveCenterId: String? = null,
        fishSpecies: List<String> = emptyList(),
        publishToFeed: Boolean = false,
        latitude: Double? = null,
        longitude: Double? = null,
        onDone: (warningMessage: String?) -> Unit,
        onError: (String) -> Unit = {},
    ) {
        viewModelScope.launch {
            runCatching {
                repo.create(
                    date = date,
                    durationMin = durationMin,
                    maxDepth = maxDepth,
                    avgDepth = avgDepth?.takeIf { it > 0.0 },
                    temp = temp,
                    visibility = visibility,
                    current = current,
                    diveType = diveType,
                    notes = notes,
                    photoUris = photoUris,
                    context = context,
                    startTime = startTime,
                    title = title,
                    locationName = locationName,
                    diveSiteId = diveSiteId,
                    diveCenterId = diveCenterId,
                    fishSpecies = fishSpecies,
                    isPublished = publishToFeed,
                    latitude = latitude,
                    longitude = longitude,
                )
            }.onSuccess { result ->
                refresh()
                val warning = when {
                    result.savedOffline -> context.getString(R.string.logbook_saved_offline)
                    else -> result.feedPublishWarning
                }
                onDone(warning)
            }.onFailure { e ->
                // Prefer API body so whitelist/validation failures are actionable (not generic).
                val parsed = AuthRepository(graph).parseErrorMessage(e)
                val raw = (e as? retrofit2.HttpException)
                    ?.response()
                    ?.errorBody()
                    ?.string()
                    ?.trim()
                    .orEmpty()
                val detail = raw
                    .takeIf { it.isNotEmpty() }
                    ?.let { body ->
                        runCatching {
                            val el = com.google.gson.JsonParser.parseString(body).asJsonObject
                            when {
                                el.has("message") && el.get("message").isJsonArray ->
                                    el.getAsJsonArray("message").joinToString("; ") { it.asString }
                                el.has("message") && el.get("message").isJsonPrimitive ->
                                    el.get("message").asString
                                else -> null
                            }
                        }.getOrNull()
                    }
                onError(
                    when {
                        detail != null &&
                            (
                                detail.contains("should not exist", ignoreCase = true) ||
                                    detail.contains("must be", ignoreCase = true) ||
                                    detail.contains("bottomTimeMin") ||
                                    detail.contains("maxDepthMin")
                                ) -> detail
                        UserFacingError.isNetworkLike(e) ->
                            // Persist path should have handled network; surface if queue failed.
                            graph.application.userFacingErrorMessage(e)
                        else -> parsed
                    },
                )
            }
        }
    }

    companion object {
        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LogbookViewModel(
                    graph,
                    LogbookRepository(graph),
                    FeedRepository(graph),
                ) as T
            }
        }
    }
}

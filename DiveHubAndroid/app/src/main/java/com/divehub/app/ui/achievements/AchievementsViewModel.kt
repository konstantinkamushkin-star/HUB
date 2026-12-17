package com.divehub.app.ui.achievements

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.services.AchievementComputed
import com.divehub.app.services.AchievementRefresh
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.divehub.app.util.userFacingErrorMessage

data class AchievementUi(
    val id: String,
    val title: String,
    val description: String,
    val iconName: String,
    val unlocked: Boolean,
    val progressFraction: Double?,
    val progressText: String?,
)

data class AchievementsUiState(
    val loading: Boolean = true,
    val achievements: List<AchievementUi> = emptyList(),
    val error: String? = null,
    val serverSyncError: String? = null,
    val friendsLoadError: String? = null,
    val diveLogsLoadError: String? = null,
    val serverUnlocksLoadError: String? = null,
    val serverSyncPending: Boolean = false,
)

class AchievementsViewModel(
    application: Application,
    private val graph: AppGraph,
) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(AchievementsUiState())
    val state: StateFlow<AchievementsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val prev = _state.value
            _state.value = prev.copy(loading = true, error = null)
            runCatching {
                AchievementRefresh.reevaluate(
                    context = getApplication(),
                    graph = graph,
                    showPopups = false,
                )
            }
                .onSuccess { list ->
                    val app = getApplication<Application>()
                    _state.value = AchievementsUiState(
                        loading = false,
                        error = null,
                        achievements = list.map { it.toUi() },
                        serverSyncError = AchievementRefresh.serverSyncError.value,
                        friendsLoadError = AchievementRefresh.friendsLoadError.value,
                        diveLogsLoadError = AchievementRefresh.diveLogsLoadError.value,
                        serverUnlocksLoadError = AchievementRefresh.serverUnlocksLoadError.value,
                        serverSyncPending = com.divehub.app.services.AchievementPersistence
                            .isServerSyncPending(app, AchievementRefresh.lastScopeKey()),
                    )
                }
                .onFailure { e ->
                    _state.value = prev.copy(
                        loading = false,
                        error = graph.application.userFacingErrorMessage(e),
                    )
                }
        }
    }

    fun retryServerSync() {
        viewModelScope.launch {
            AchievementRefresh.retryServerSync(getApplication(), graph)
            val app = getApplication<Application>()
            _state.value = _state.value.copy(
                serverSyncError = AchievementRefresh.serverSyncError.value,
                serverSyncPending = com.divehub.app.services.AchievementPersistence
                    .isServerSyncPending(app, AchievementRefresh.lastScopeKey()),
            )
        }
    }

    companion object {
        fun factory(graph: AppGraph, app: Application) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AchievementsViewModel(app, graph) as T
            }
        }
    }
}

private fun AchievementComputed.toUi() = AchievementUi(
    id = id,
    title = title,
    description = description,
    iconName = iconName,
    unlocked = unlockedAtEpochSec != null,
    progressFraction = progressFraction,
    progressText = progressText,
)

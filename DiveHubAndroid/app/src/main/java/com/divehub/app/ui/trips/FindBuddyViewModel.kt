package com.divehub.app.ui.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.repository.TripsRepository
import com.divehub.app.data.remote.dto.BuddyListingFilters
import com.divehub.app.data.remote.dto.TripBuddyMatchDto
import com.divehub.app.data.remote.dto.UpsertBuddySearchRequestDto
import com.divehub.app.data.remote.dto.toUiMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class FindBuddyUiState(
    val loggedIn: Boolean = false,
    val imageApiRoot: String = "",
    val buddyMine: TripBuddyMatchDto? = null,
    val buddyMatches: List<TripBuddyMatchDto> = emptyList(),
    val filters: BuddyListingFilters = BuddyListingFilters(),
    val listQuery: String = "",
    val buddyLoading: Boolean = false,
    val buddySaving: Boolean = false,
    val buddyError: String? = null,
)

class FindBuddyViewModel(
    private val graph: AppGraph,
    private val repo: TripsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(FindBuddyUiState())
    val state: StateFlow<FindBuddyUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val token = graph.tokenStore.getAccessToken()
            _state.update {
                it.copy(
                    loggedIn = !token.isNullOrBlank(),
                    imageApiRoot = graph.tokenStore.getRootBaseUrl(),
                )
            }
            loadBuddies()
        }
    }

    fun setListQuery(query: String) {
        _state.update { it.copy(listQuery = query) }
    }

    fun applyFilters(filters: BuddyListingFilters) {
        _state.update { it.copy(filters = filters) }
        loadBuddies()
    }

    fun loadBuddies() {
        if (!_state.value.loggedIn) return
        viewModelScope.launch {
            _state.update { it.copy(buddyLoading = true, buddyError = null) }
            val filters = _state.value.filters
            runCatching { repo.listBuddySearchListings(filters) }
                .onSuccess { res ->
                    _state.update {
                        it.copy(
                            buddyLoading = false,
                            buddyMine = res.resolvedMine()?.toUiMatch(),
                            buddyMatches = res.matches.orEmpty().map { match -> match.toUiMatch() },
                            buddyError = null,
                        )
                    }
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    if (e is HttpException && e.code() == 404) {
                        loadListingsFallback()
                        return@onFailure
                    }
                    _state.update {
                        it.copy(
                            buddyLoading = false,
                            buddyError = AuthRepository(graph).parseErrorMessage(e),
                        )
                    }
                }
        }
    }

    private suspend fun loadListingsFallback() {
        runCatching {
            val mine = repo.getMyBuddySearch().search
            val listed = repo.listBuddySearchMatches()
            mine to listed
        }.onSuccess { (mine, listed) ->
            _state.update {
                it.copy(
                    buddyLoading = false,
                    buddyMine = mine?.toUiMatch(),
                    buddyMatches = listed.matches.orEmpty().map { match -> match.toUiMatch() },
                    buddyError = null,
                )
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            if (e is HttpException && e.code() == 404) {
                _state.update {
                    it.copy(
                        buddyLoading = false,
                        buddyMine = null,
                        buddyMatches = emptyList(),
                        buddyError = null,
                    )
                }
                return
            }
            _state.update {
                it.copy(
                    buddyLoading = false,
                    buddyError = AuthRepository(graph).parseErrorMessage(e),
                )
            }
        }
    }

    fun saveBuddy(body: UpsertBuddySearchRequestDto) {
        viewModelScope.launch {
            _state.update { it.copy(buddySaving = true, buddyError = null) }
            runCatching { repo.upsertBuddySearch(body) }
                .onSuccess { res ->
                    _state.update {
                        it.copy(
                            buddySaving = false,
                            buddyMine = res.resolvedMine()?.toUiMatch(),
                            buddyMatches = res.matches.orEmpty().map { match -> match.toUiMatch() },
                        )
                    }
                    loadBuddies()
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    _state.update {
                        it.copy(
                            buddySaving = false,
                            buddyError = AuthRepository(graph).parseErrorMessage(e),
                        )
                    }
                }
        }
    }

    fun removeBuddy() {
        viewModelScope.launch {
            _state.update { it.copy(buddySaving = true, buddyError = null) }
            runCatching { repo.deleteBuddySearch() }
                .onSuccess {
                    _state.update { it.copy(buddySaving = false, buddyMine = null) }
                    loadBuddies()
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    _state.update {
                        it.copy(
                            buddySaving = false,
                            buddyError = AuthRepository(graph).parseErrorMessage(e),
                        )
                    }
                }
        }
    }

    companion object {
        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return FindBuddyViewModel(graph, TripsRepository(graph)) as T
            }
        }
    }
}

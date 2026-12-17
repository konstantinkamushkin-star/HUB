package com.divehub.app.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.ExplorePageResult
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.remote.dto.ExploreDiveSite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

enum class ExploreViewMode { LIST, MAP }
enum class ExploreCategory { DIVE_SITES, DIVE_CENTERS, SHOPS }
enum class ExploreSort { DISTANCE, RATING, NAME, REVIEWS }

data class ExploreUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val allSites: List<ExploreDiveSite> = emptyList(),
    val filteredSites: List<ExploreDiveSite> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: ExploreCategory = ExploreCategory.DIVE_SITES,
    val selectedDiveType: String? = null,
    val selectedDifficulty: String? = null,
    val filterCountry: String? = null,
    val filterRegion: String? = null,
    val minRating: Double? = null,
    val minDepth: Double? = null,
    val maxDepth: Double? = null,
    val nitroxOnly: Boolean = false,
    val certificationAgency: String? = null,
    val shopTypeFilter: String? = null,
    val serviceOnly: Boolean = false,
    val shopCountries: List<String> = emptyList(),
    val catalogCountries: List<String> = emptyList(),
    /** Non-null when country filter catalog failed (empty list is not “no countries”). */
    val catalogCountriesError: String? = null,
    val catalogSiteTypes: List<String> = emptyList(),
    /** Non-null when dive-site type catalog failed (empty/canonical fallback is not “API empty”). */
    val catalogSiteTypesError: String? = null,
    val shopRegions: List<String> = emptyList(),
    /** Non-null when shop region catalog failed (empty list is not “no regions”). */
    val catalogShopRegionsError: String? = null,
    val viewMode: ExploreViewMode = ExploreViewMode.LIST,
    val selectedSort: ExploreSort = ExploreSort.DISTANCE,
    val userLat: Double? = null,
    val userLng: Double? = null,
    val page: Int = 1,
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
) {
    fun hasActiveFilters(): Boolean =
        activeFilterCount() > 0 || searchQuery.isNotBlank()

    fun activeFilterCount(): Int {
        var count = 0
        when (selectedCategory) {
            ExploreCategory.DIVE_SITES -> {
                if (selectedDiveType != null) count++
                if (selectedDifficulty != null) count++
                if (!filterCountry.isNullOrBlank()) count++
                if (minRating != null && minRating > 0) count++
                if (minDepth != null && minDepth > 0) count++
                if (maxDepth != null) count++
            }
            ExploreCategory.DIVE_CENTERS -> {
                if (!filterCountry.isNullOrBlank()) count++
                if (minRating != null && minRating > 0) count++
                if (!certificationAgency.isNullOrBlank()) count++
            }
            ExploreCategory.SHOPS -> {
                if (!filterCountry.isNullOrBlank()) count++
                if (!filterRegion.isNullOrBlank()) count++
                if (!shopTypeFilter.isNullOrBlank()) count++
                if (serviceOnly) count++
            }
        }
        return count
    }
}

class ExploreViewModel(
    private val repo: ExploreRepository,
    private val graph: AppGraph,
) : ViewModel() {
    private val _state = MutableStateFlow(ExploreUiState())
    val state: StateFlow<ExploreUiState> = _state.asStateFlow()

    private var mapLoadJob: Job? = null
    private var listLoadJob: Job? = null
    private var catalogJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var lastMapBounds: MapBounds? = null

    private data class MapBounds(
        val north: Double,
        val south: Double,
        val east: Double,
        val west: Double,
    )

    init {
        refresh()
        refreshCatalogMeta()
    }

    private suspend fun resolvedLanguage(): String =
        graph.tokenStore.getAppLanguageTag().ifBlank { "en" }

    fun refresh() {
        listLoadJob?.cancel()
        listLoadJob = viewModelScope.launch {
            loadList(showLoading = true, page = 1, append = false)
        }
    }

    fun loadMore() {
        val s = _state.value
        if (!s.hasMore || s.loading || s.loadingMore || s.viewMode != ExploreViewMode.LIST) return
        listLoadJob?.cancel()
        listLoadJob = viewModelScope.launch {
            loadList(showLoading = false, page = s.page + 1, append = true)
        }
    }

    private suspend fun fetchExplorePage(snapshot: ExploreUiState, page: Int, limit: Int): ExplorePageResult {
        val lang = resolvedLanguage()
        return when (snapshot.selectedCategory) {
            ExploreCategory.DIVE_SITES -> {
                repo.getDiveSitesExplore(
                    language = lang,
                    page = page,
                    limit = limit,
                    q = snapshot.searchQuery.trim().takeIf { it.isNotEmpty() },
                    sort = exploreSortParam(snapshot),
                    country = snapshot.filterCountry,
                    userLat = snapshot.userLat,
                    userLng = snapshot.userLng,
                    difficultyLevel = difficultyToApiInt(snapshot.selectedDifficulty),
                    diveTypes = snapshot.selectedDiveType,
                    minDepth = snapshot.minDepth?.takeIf { it > 0 },
                    maxDepth = snapshot.maxDepth,
                    minRating = snapshot.minRating?.takeIf { it > 0 },
                )
            }
            ExploreCategory.DIVE_CENTERS -> repo.getDiveCentersExplore(
                page = page,
                limit = limit,
                q = snapshot.searchQuery.trim().takeIf { it.isNotEmpty() },
                sort = exploreSortParam(snapshot),
                country = snapshot.filterCountry,
                userLat = snapshot.userLat,
                userLng = snapshot.userLng,
                minRating = snapshot.minRating?.takeIf { it > 0 },
                certificationAgency = snapshot.certificationAgency,
            )
            ExploreCategory.SHOPS -> repo.getShopsExplore(
                page = page,
                limit = limit,
                q = snapshot.searchQuery.trim().takeIf { it.isNotEmpty() },
                sort = exploreSortParam(snapshot),
                country = snapshot.filterCountry,
                city = snapshot.filterRegion,
                type = snapshot.shopTypeFilter,
                serviceAvailable = if (snapshot.serviceOnly) true else null,
                userLat = snapshot.userLat,
                userLng = snapshot.userLng,
                minRating = snapshot.minRating?.takeIf { it > 0 },
            )
        }
    }

    private fun sameListRequest(current: ExploreUiState, snapshot: ExploreUiState): Boolean =
        current.selectedCategory == snapshot.selectedCategory &&
            current.searchQuery == snapshot.searchQuery &&
            current.selectedDiveType == snapshot.selectedDiveType &&
            current.selectedDifficulty == snapshot.selectedDifficulty &&
            current.filterCountry == snapshot.filterCountry &&
            current.filterRegion == snapshot.filterRegion &&
            current.minRating == snapshot.minRating &&
            current.minDepth == snapshot.minDepth &&
            current.maxDepth == snapshot.maxDepth &&
            current.certificationAgency == snapshot.certificationAgency &&
            current.shopTypeFilter == snapshot.shopTypeFilter &&
            current.serviceOnly == snapshot.serviceOnly &&
            current.selectedSort == snapshot.selectedSort

    private suspend fun loadList(showLoading: Boolean, page: Int, append: Boolean) {
        val snapshot = _state.value
        if (showLoading) {
            _state.value = snapshot.copy(loading = true, error = null, loadingMore = false)
        } else if (append) {
            _state.value = snapshot.copy(loadingMore = true, error = null)
        } else {
            // Replace page-1 (e.g. search) — clear any cancelled loadMore spinner.
            _state.value = snapshot.copy(loadingMore = false, error = null)
        }
        try {
            val result = fetchExplorePage(snapshot, page, EXPLORE_PAGE_SIZE)
            val current = _state.value
            // Drop stale pages when search/category/filters changed while in flight.
            if (!sameListRequest(current, snapshot)) return
            val merged = if (append) {
                (current.allSites + result.items).distinctBy { it.id }
            } else {
                result.items
            }
            _state.value = current.copy(
                loading = false,
                loadingMore = false,
                error = null,
                allSites = merged,
                filteredSites = applyClientSort(merged, current),
                page = page,
                hasMore = result.hasMore,
            )
            if (!append) refreshCatalogMeta()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isCanceledIo(e)) return
            if (!sameListRequest(_state.value, snapshot)) return
            _state.value = _state.value.copy(
                loading = false,
                loadingMore = false,
                error = AuthRepository(graph).parseErrorMessage(e),
            )
        }
    }

    /** Filter pickers (iOS `CountryLocalizationHelper`) — never block the list spinner. */
    private fun refreshCatalogMeta() {
        catalogJob?.cancel()
        catalogJob = viewModelScope.launch {
            val category = _state.value.selectedCategory
            val countriesResult = runCatching {
                when (category) {
                    ExploreCategory.DIVE_SITES -> repo.getDiveSiteCountries()
                    ExploreCategory.DIVE_CENTERS -> repo.getDiveCenterCountries()
                    ExploreCategory.SHOPS -> repo.getShopCountries()
                }
            }
            val countries = countriesResult.getOrElse { emptyList() }
            val countriesError = countriesResult.exceptionOrNull()?.let {
                AuthRepository(graph).parseErrorMessage(it)
            }
            val siteTypesResult = if (category == ExploreCategory.DIVE_SITES) {
                runCatching { repo.getDiveSiteTypes() }
            } else {
                null
            }
            val siteTypes = siteTypesResult?.getOrElse { emptyList() }
                ?.mapNotNull { key ->
                    ExploreFilterKeys.CANONICAL_SITE_TYPES.firstOrNull { it.equals(key, ignoreCase = true) }
                }
                ?.distinct()
                .orEmpty()
            val siteTypesError = siteTypesResult?.exceptionOrNull()?.let {
                AuthRepository(graph).parseErrorMessage(it)
            }
            val shopRegionsResult = if (
                category == ExploreCategory.SHOPS &&
                !_state.value.filterCountry.isNullOrBlank()
            ) {
                runCatching { repo.getShopRegions(_state.value.filterCountry!!) }
            } else {
                null
            }
            val shopRegions = shopRegionsResult?.getOrElse { emptyList() }.orEmpty()
            val shopRegionsError = shopRegionsResult?.exceptionOrNull()?.let {
                AuthRepository(graph).parseErrorMessage(it)
            }
            val current = _state.value
            if (current.selectedCategory != category) return@launch
            _state.value = current.copy(
                catalogCountries = countries,
                catalogCountriesError = countriesError,
                catalogSiteTypes = siteTypes.ifEmpty { current.catalogSiteTypes },
                catalogSiteTypesError = siteTypesError,
                shopCountries = if (category == ExploreCategory.SHOPS) countries else current.shopCountries,
                shopRegions = if (shopRegionsResult != null) shopRegions else current.shopRegions,
                catalogShopRegionsError = shopRegionsError,
            )
        }
    }

    private fun isCanceledIo(error: Throwable): Boolean {
        generateSequence(error) { it.cause }.forEach { t ->
            if (t is CancellationException) return true
            val m = t.message.orEmpty()
            if (t is IOException && (m.contains("Canceled", ignoreCase = true) ||
                    m.contains("Cancelled", ignoreCase = true))
            ) {
                return true
            }
        }
        return false
    }

    fun setCategory(category: ExploreCategory) {
        if (_state.value.selectedCategory == category) return
        searchDebounceJob?.cancel()
        listLoadJob?.cancel()
        val next = _state.value.copy(
            selectedCategory = category,
            selectedDiveType = null,
            selectedDifficulty = null,
            filterCountry = null,
            filterRegion = null,
            minRating = null,
            minDepth = null,
            maxDepth = null,
            nitroxOnly = false,
            certificationAgency = null,
            shopTypeFilter = null,
            serviceOnly = false,
            shopRegions = emptyList(),
            catalogShopRegionsError = null,
            catalogCountries = emptyList(),
            catalogCountriesError = null,
            catalogSiteTypes = emptyList(),
            catalogSiteTypesError = null,
            shopCountries = emptyList(),
            searchQuery = "",
            filteredSites = emptyList(),
            allSites = emptyList(),
            page = 1,
            hasMore = false,
            loadingMore = false,
        )
        _state.value = next
        refreshCatalogMeta()
        if (next.viewMode == ExploreViewMode.MAP) {
            lastMapBounds?.let { loadMapSites(it.north, it.south, it.east, it.west) }
        } else {
            refresh()
        }
    }

    fun setSearch(query: String) {
        _state.value = _state.value.copy(searchQuery = query)
        // Server-side name search — do not filter only the first cached rows.
        searchDebounceJob?.cancel()
        // Cancel in-flight loadMore/list so a stale page cannot append into the new query.
        listLoadJob?.cancel()
        searchDebounceJob = viewModelScope.launch {
            delay(350)
            listLoadJob?.cancel()
            listLoadJob = viewModelScope.launch {
                loadList(
                    showLoading = _state.value.allSites.isEmpty(),
                    page = 1,
                    append = false,
                )
            }
        }
    }

    fun setDiveTypeFilter(value: String?) {
        applyDiveSiteServerFilter(_state.value.copy(selectedDiveType = value))
    }

    fun setDifficultyFilter(value: String?) {
        applyDiveSiteServerFilter(_state.value.copy(selectedDifficulty = value))
    }

    fun setFilterCountry(value: String?) {
        val country = value?.takeIf { it.isNotBlank() }
        applyCatalogOrDiveSiteFilter(
            _state.value.copy(
                filterCountry = country,
                filterRegion = null,
                shopRegions = emptyList(),
                catalogShopRegionsError = null,
            ),
        )
    }

    fun setFilterRegion(value: String?) {
        applyCatalogOrDiveSiteFilter(
            _state.value.copy(filterRegion = value?.takeIf { it.isNotBlank() }),
        )
    }

    fun setMinRating(value: Double?) {
        applyServerListFilter(_state.value.copy(minRating = value?.takeIf { it > 0 }))
    }

    fun setMinDepth(value: Double?) {
        applyDiveSiteServerFilter(_state.value.copy(minDepth = value?.takeIf { it > 0 }))
    }

    fun setMaxDepth(value: Double?) {
        applyDiveSiteServerFilter(_state.value.copy(maxDepth = value))
    }

    fun setNitroxOnly(value: Boolean) {
        updateFilteredSites(_state.value.copy(nitroxOnly = value))
    }

    fun setCertificationAgency(value: String?) {
        applyServerListFilter(_state.value.copy(certificationAgency = value?.takeIf { it.isNotBlank() }))
    }

    fun setShopTypeFilter(value: String?) {
        applyServerListFilter(_state.value.copy(shopTypeFilter = value?.takeIf { it.isNotBlank() }))
    }

    fun setServiceOnly(value: Boolean) {
        applyServerListFilter(_state.value.copy(serviceOnly = value))
    }

    fun setSort(sort: ExploreSort) {
        applyServerListFilter(_state.value.copy(selectedSort = sort))
    }

    fun clearFilters() {
        searchDebounceJob?.cancel()
        applyCatalogOrDiveSiteFilter(
            _state.value.copy(
                selectedDiveType = null,
                selectedDifficulty = null,
                filterCountry = null,
                filterRegion = null,
                minRating = null,
                minDepth = null,
                maxDepth = null,
                nitroxOnly = false,
                certificationAgency = null,
                shopTypeFilter = null,
                serviceOnly = false,
                shopRegions = emptyList(),
                catalogShopRegionsError = null,
                searchQuery = "",
            ),
        )
    }

    private fun applyCatalogOrDiveSiteFilter(next: ExploreUiState) {
        applyServerListFilter(next)
    }

    private fun applyDiveSiteServerFilter(next: ExploreUiState) {
        applyServerListFilter(next)
    }

    private fun applyServerListFilter(next: ExploreUiState) {
        if (next.viewMode == ExploreViewMode.LIST) {
            _state.value = next
            refresh()
            return
        }
        updateFilteredSites(next)
    }

    fun setViewMode(mode: ExploreViewMode) {
        val prev = _state.value.viewMode
        _state.value = _state.value.copy(viewMode = mode)
        if (mode == ExploreViewMode.LIST && prev != ExploreViewMode.LIST) {
            refresh()
        } else if (mode == ExploreViewMode.MAP && prev != ExploreViewMode.MAP) {
            lastMapBounds?.let { loadMapSites(it.north, it.south, it.east, it.west) }
        }
    }

    fun setUserLocation(lat: Double?, lng: Double?) {
        val prev = _state.value
        // iOS only re-sorts locally on first GPS fix — a network reload here cancelled
        // the in-flight explore call and left the tab on a long timeout.
        updateFilteredSites(prev.copy(userLat = lat, userLng = lng))
    }

    /** iOS `GenericExploreViewModel.loadMapSites` — debounced bounds fetch on pan/zoom. */
    fun loadMapSites(north: Double, south: Double, east: Double, west: Double) {
        if (_state.value.viewMode != ExploreViewMode.MAP) return
        lastMapBounds = MapBounds(north, south, east, west)
        mapLoadJob?.cancel()
        mapLoadJob = viewModelScope.launch {
            delay(350)
            val s = _state.value
            if (s.viewMode != ExploreViewMode.MAP) return@launch
            val category = s.selectedCategory
            runCatching {
                when (category) {
                    ExploreCategory.DIVE_SITES -> repo.searchDiveSitesInBounds(
                        north = north,
                        south = south,
                        east = east,
                        west = west,
                        limit = 500,
                        difficulty = difficultyToApiInt(s.selectedDifficulty),
                        siteTypes = s.selectedDiveType,
                        minRating = s.minRating,
                        country = s.filterCountry,
                        minDepth = s.minDepth,
                        maxDepth = s.maxDepth,
                    )
                    ExploreCategory.DIVE_CENTERS -> repo.searchDiveCentersInBounds(
                        north = north,
                        south = south,
                        east = east,
                        west = west,
                        limit = 500,
                        minRating = s.minRating,
                        country = s.filterCountry,
                    )
                    ExploreCategory.SHOPS -> repo.searchShopsInBounds(
                        north = north,
                        south = south,
                        east = east,
                        west = west,
                        limit = 500,
                        type = s.shopTypeFilter,
                        country = s.filterCountry,
                        city = s.filterRegion,
                    )
                }
            }.onSuccess { sites ->
                val current = _state.value
                if (current.selectedCategory != category || current.viewMode != ExploreViewMode.MAP) {
                    return@onSuccess
                }
                _state.value = current.copy(
                    loading = false,
                    error = null,
                    allSites = sites,
                    filteredSites = applyClientSort(sites, current),
                )
            }.onFailure { e ->
                // Keep existing pins; only surface error if map is empty.
                if (_state.value.allSites.isEmpty()) {
                    _state.value = _state.value.copy(
                        loading = false,
                        error = AuthRepository(graph).parseErrorMessage(e),
                    )
                }
            }
        }
    }

    private fun updateFilteredSites(next: ExploreUiState) {
        val prev = _state.value
        _state.value = next.copy(filteredSites = applyClientSort(next.allSites, next))
        val mapFiltersChanged =
            prev.selectedDiveType != next.selectedDiveType ||
                prev.selectedDifficulty != next.selectedDifficulty ||
                prev.filterCountry != next.filterCountry ||
                prev.filterRegion != next.filterRegion ||
                prev.minRating != next.minRating ||
                prev.minDepth != next.minDepth ||
                prev.maxDepth != next.maxDepth ||
                prev.shopTypeFilter != next.shopTypeFilter ||
                prev.certificationAgency != next.certificationAgency
        if (mapFiltersChanged && next.viewMode == ExploreViewMode.MAP) {
            lastMapBounds?.let { loadMapSites(it.north, it.south, it.east, it.west) }
        }
    }

    private fun exploreSortParam(snapshot: ExploreUiState): String {
        return when (snapshot.selectedSort) {
            ExploreSort.DISTANCE -> "distance"
            ExploreSort.RATING -> "rating"
            ExploreSort.NAME -> "name"
            ExploreSort.REVIEWS -> "reviews"
        }
    }

    private fun difficultyToApiInt(value: String?): Int? = when (value?.trim()?.lowercase()) {
        ExploreFilterKeys.DIFF_BEGINNER -> 1
        ExploreFilterKeys.DIFF_INTERMEDIATE -> 2
        ExploreFilterKeys.DIFF_ADVANCED -> 3
        ExploreFilterKeys.DIFF_EXPERT -> 4
        else -> null
    }

    /** Dive-site list rows already match server q/filters — only apply local sort. */
    private fun applyClientSort(
        sites: List<ExploreDiveSite>,
        state: ExploreUiState,
    ): List<ExploreDiveSite> = sortFiltered(sites, state.selectedSort, state.userLat, state.userLng)

    private fun applyFilters(
        sites: List<ExploreDiveSite>,
        state: ExploreUiState,
    ): List<ExploreDiveSite> {
        var out = sites
        if (state.searchQuery.isNotBlank()) {
            val q = state.searchQuery.trim()
            out = out.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.description.contains(q, ignoreCase = true) ||
                    it.country.contains(q, ignoreCase = true) ||
                    it.region.contains(q, ignoreCase = true)
            }
        }
        when (state.selectedCategory) {
            ExploreCategory.DIVE_SITES -> {
                if (!state.selectedDiveType.isNullOrBlank()) {
                    out = out.filter { it.matchesDiveTypeFilter(state.selectedDiveType!!) }
                }
                if (!state.selectedDifficulty.isNullOrBlank()) {
                    out = out.filter { it.matchesDifficultyFilter(state.selectedDifficulty!!) }
                }
                if (!state.filterCountry.isNullOrBlank()) {
                    out = out.filter { it.country.equals(state.filterCountry, ignoreCase = true) }
                }
                state.minDepth?.takeIf { it > 0 }?.let { min ->
                    out = out.filter { it.depthMax >= min }
                }
                state.maxDepth?.let { max ->
                    out = out.filter { it.depthMax <= max }
                }
                state.minRating?.takeIf { it > 0 }?.let { min ->
                    out = out.filter { it.rating >= min }
                }
            }
            ExploreCategory.DIVE_CENTERS -> {
                if (!state.filterCountry.isNullOrBlank()) {
                    out = out.filter { it.country.equals(state.filterCountry, ignoreCase = true) }
                }
                state.minRating?.takeIf { it > 0 }?.let { min ->
                    out = out.filter { it.rating >= min }
                }
                state.certificationAgency?.takeIf { it.isNotBlank() }?.let { agency ->
                    out = out.filter { it.matchesCertificationAgencyFilter(agency) }
                }
            }
            ExploreCategory.SHOPS -> {
                if (!state.filterCountry.isNullOrBlank()) {
                    out = out.filter { it.country.equals(state.filterCountry, ignoreCase = true) }
                }
                if (!state.filterRegion.isNullOrBlank()) {
                    out = out.filter { it.region.equals(state.filterRegion, ignoreCase = true) }
                }
                state.minRating?.takeIf { it > 0 }?.let { min ->
                    out = out.filter { it.rating >= min }
                }
                if (!state.shopTypeFilter.isNullOrBlank()) {
                    out = out.filter { it.matchesShopTypeFilter(state.shopTypeFilter!!) }
                }
                if (state.serviceOnly) {
                    out = out.filter { it.matchesShopServiceFilter() }
                } else if (!state.selectedDifficulty.isNullOrBlank()) {
                    when (normalizeFilterKey(state.selectedDifficulty!!)) {
                        ExploreFilterKeys.SHOP_SERVICE -> out = out.filter { it.matchesShopServiceFilter() }
                        ExploreFilterKeys.SHOP_STORE -> out = out.filter { it.matchesShopStoreFilter() }
                    }
                }
            }
        }
        return sortFiltered(out, state.selectedSort, state.userLat, state.userLng)
    }

    private fun sortFiltered(
        sites: List<ExploreDiveSite>,
        sort: ExploreSort,
        userLat: Double?,
        userLng: Double?,
    ): List<ExploreDiveSite> = when (sort) {
        ExploreSort.RATING -> sites.sortedByDescending { it.rating }
        ExploreSort.NAME -> sites.sortedBy { it.name.lowercase() }
        ExploreSort.REVIEWS -> sites.sortedByDescending { it.reviewCount }
        ExploreSort.DISTANCE -> {
            if (userLat != null && userLng != null) {
                sites.sortedBy { site ->
                    val dLat = Math.toRadians(site.latitude - userLat)
                    val dLon = Math.toRadians(site.longitude - userLng)
                    val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
                        kotlin.math.cos(Math.toRadians(userLat)) * kotlin.math.cos(Math.toRadians(site.latitude)) *
                        kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
                    2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
                }
            } else {
                sites
            }
        }
    }

    companion object {
        private const val EXPLORE_PAGE_SIZE = 20

        private fun normalizeFilterKey(value: String): String =
            value.trim().lowercase().replace('_', ' ').replace('-', ' ')

        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ExploreViewModel(ExploreRepository(graph), graph) as T
            }
        }
    }
}

package com.divehub.app.ui.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.SocialRepository
import com.divehub.app.data.remote.dto.CreateGroupTripBody
import com.divehub.app.data.remote.dto.DiscoverNearbyDto
import com.divehub.app.data.remote.dto.FriendLocationDto
import com.divehub.app.data.remote.dto.FriendRequestDto
import com.divehub.app.data.remote.dto.GroupTripDto
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.ProfilePreferencesRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.divehub.app.util.userFacingErrorMessage

private data class SocialRefreshBundle(
    val friends: List<UserDto>,
    val received: List<FriendRequestDto>,
    val sent: List<FriendRequestDto>,
    val trips: List<GroupTripDto>,
)

data class SocialUiState(
    val loading: Boolean = true,
    val error: String? = null,
    /** API root for resolving `UserDto.avatarUrl` (same as Feed). */
    val imageApiRoot: String = "",
    val friends: List<UserDto> = emptyList(),
    val received: List<FriendRequestDto> = emptyList(),
    val sent: List<FriendRequestDto> = emptyList(),
    val searchQuery: String = "",
    val searching: Boolean = false,
    val searchError: String? = null,
    val searchResults: List<UserDto> = emptyList(),
    val friendLocations: List<FriendLocationDto> = emptyList(),
    val friendLocationsLoading: Boolean = false,
    val friendLocationsError: String? = null,
    /** Local privacy flag (hydrated from /me). */
    val shareLocationEnabled: Boolean = false,
    val discoverNearby: List<DiscoverNearbyDto> = emptyList(),
    /** Non-null when discover/nearby API failed (empty list alone is not “nobody nearby”). */
    val discoverError: String? = null,
    /** User ids with an outgoing friend request (from server + optimistic). */
    val pendingRequestUserIds: Set<String> = emptySet(),
    val groupTrips: List<GroupTripDto> = emptyList(),
    val groupTripsLoading: Boolean = false,
    /** Current user id — used to hide Leave for organizers. */
    val myUserId: String? = null,
    /** Accept/decline (and similar) action failures shown in requests UI. */
    val actionError: String? = null,
)

class SocialViewModel(
    private val graph: AppGraph,
    private val repo: SocialRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(SocialUiState())
    val state: StateFlow<SocialUiState> = _state.asStateFlow()
    private var searchJob: Job? = null
    private var trackingRefreshJob: Job? = null
    private var lastTrackingLat: Double? = null
    private var lastTrackingLng: Double? = null

    init {
        refresh()
        viewModelScope.launch {
            val prefs = ProfilePreferencesRepository(graph).loadPrivacyPrefs()
            _state.value = _state.value.copy(shareLocationEnabled = prefs.shareLocation)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val imgRoot = graph.tokenStore.getRootBaseUrl()
            _state.value = _state.value.copy(loading = true, error = null, imageApiRoot = imgRoot)
            runCatching {
                SocialRefreshBundle(
                    friends = repo.friends(),
                    received = repo.receivedRequests(),
                    sent = repo.sentRequests(),
                    trips = repo.groupTrips(),
                )
            }.onSuccess { bundle ->
                val friends = bundle.friends
                val received = bundle.received
                val sent = bundle.sent
                val trips = bundle.trips
                val pendingFromServer = sent.map { it.user.id }.toSet()
                val meId = runCatching { AuthRepository(graph).cachedUser()?.id }.getOrNull()
                _state.value = _state.value.copy(
                    loading = false,
                    friends = friends,
                    received = received,
                    sent = sent,
                    groupTrips = trips,
                    pendingRequestUserIds = pendingFromServer,
                    myUserId = meId,
                )
            }.onFailure { e ->
                _state.value = _state.value.copy(loading = false, error = graph.application.userFacingErrorMessage(e))
            }
        }
    }

    fun loadFriendLocations(lat: Double?, lng: Double?) {
        lastTrackingLat = lat
        lastTrackingLng = lng
        viewModelScope.launch {
            val prefs = ProfilePreferencesRepository(graph).loadPrivacyPrefs()
            _state.value = _state.value.copy(
                shareLocationEnabled = prefs.shareLocation,
                friendLocationsLoading = true,
                friendLocationsError = null,
            )
            if (lat != null && lng != null) {
                runCatching {
                    graph.locationSharingSync.recordAndSyncIfEnabled(lat, lng, null)
                }
            }
            runCatching { repo.friendLocations(lat, lng) }
                .onSuccess { locs ->
                    _state.value = _state.value.copy(
                        friendLocations = locs,
                        friendLocationsLoading = false,
                        friendLocationsError = null,
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        friendLocationsLoading = false,
                        friendLocationsError = graph.application.userFacingErrorMessage(e),
                    )
                }
        }
    }

    /** Periodic refresh while Tracking tab is visible. */
    fun startTrackingRefresh() {
        if (trackingRefreshJob?.isActive == true) return
        trackingRefreshJob = viewModelScope.launch {
            while (isActive) {
                delay(30_000)
                loadFriendLocations(lastTrackingLat, lastTrackingLng)
            }
        }
    }

    fun stopTrackingRefresh() {
        trackingRefreshJob?.cancel()
        trackingRefreshJob = null
    }

    fun loadDiversNearby(
        lat: Double,
        lng: Double,
        radiusKm: Double = 20_015.0,
        fromLat: Double? = null,
        fromLng: Double? = null,
    ) {
        viewModelScope.launch {
            // Do not upload map-center as the user's GPS — only query discover for the viewport.
            runCatching { repo.discoverNearby(lat, lng, radiusKm, fromLat, fromLng) }
                .onSuccess { users ->
                    val friendIds = _state.value.friends.map { it.id }.toSet()
                    _state.value = _state.value.copy(
                        discoverNearby = users.filter { it.userId !in friendIds },
                        discoverError = null,
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        discoverError = graph.application.userFacingErrorMessage(e),
                    )
                }
        }
    }

    fun syncOwnLocationIfSharing(lat: Double, lng: Double) {
        viewModelScope.launch {
            runCatching {
                graph.locationSharingSync.recordAndSyncIfEnabled(lat, lng, null)
            }
            val prefs = ProfilePreferencesRepository(graph).loadPrivacyPrefs()
            _state.value = _state.value.copy(shareLocationEnabled = prefs.shareLocation)
        }
    }

    /** @deprecated Use [loadFriendLocations] or [loadDiversNearby]. */
    fun loadTrackingData(lat: Double?, lng: Double?) {
        loadFriendLocations(lat, lng)
    }

    fun createGroupTrip(
        name: String,
        description: String?,
        destination: String?,
        startDate: String,
        memberIds: List<String>,
        onSuccess: (GroupTripDto) -> Unit,
        onFailure: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _state.value = _state.value.copy(groupTripsLoading = true)
            runCatching {
                repo.createGroupTrip(
                    CreateGroupTripBody(
                        name = name,
                        description = description,
                        destination = destination,
                        startDate = startDate,
                        // Pending invites only — friends are not force-added to chat.
                        memberUserIds = memberIds,
                    ),
                )
            }.onSuccess { trip ->
                _state.value = _state.value.copy(
                    groupTrips = listOf(trip) + _state.value.groupTrips,
                    groupTripsLoading = false,
                )
                onSuccess(trip)
            }.onFailure { error ->
                _state.value = _state.value.copy(groupTripsLoading = false)
                onFailure?.invoke(error)
            }
        }
    }

    fun acceptGroupTripInvite(
        tripId: String,
        onFailure: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _state.value = _state.value.copy(actionError = null)
            runCatching { repo.acceptGroupTripInvite(tripId) }
                .onSuccess { updated ->
                    _state.value = _state.value.copy(
                        groupTrips = _state.value.groupTrips.map {
                            if (it.id == tripId) updated else it
                        },
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        actionError = graph.application.userFacingErrorMessage(e),
                    )
                    onFailure?.invoke(e)
                }
        }
    }

    fun declineGroupTripInvite(
        tripId: String,
        onFailure: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            _state.value = _state.value.copy(actionError = null)
            runCatching { repo.declineGroupTripInvite(tripId) }
                .onSuccess {
                    _state.value = _state.value.copy(
                        groupTrips = _state.value.groupTrips.filterNot { it.id == tripId },
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        actionError = graph.application.userFacingErrorMessage(e),
                    )
                    onFailure?.invoke(e)
                }
        }
    }

    fun leaveGroupTrip(
        tripId: String,
        onFailure: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            runCatching { repo.leaveGroupTrip(tripId) }
                .onSuccess {
                    _state.value = _state.value.copy(
                        groupTrips = _state.value.groupTrips.filterNot { it.id == tripId },
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        actionError = graph.application.userFacingErrorMessage(e),
                    )
                    onFailure?.invoke(e)
                }
        }
    }

    fun removeGroupTripMember(
        tripId: String,
        userId: String,
        onFailure: ((Throwable) -> Unit)? = null,
    ) {
        viewModelScope.launch {
            runCatching { repo.removeGroupTripMember(tripId, userId) }
                .onSuccess { updated ->
                    _state.value = _state.value.copy(
                        groupTrips = _state.value.groupTrips.map {
                            if (it.id == tripId) updated else it
                        },
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        actionError = graph.application.userFacingErrorMessage(e),
                    )
                    onFailure?.invoke(e)
                }
        }
    }

    fun setSearchQuery(query: String) {
        _state.value = _state.value.copy(searchQuery = query, searchError = null)
        searchJob?.cancel()
        if (query.trim().isEmpty()) {
            _state.value = _state.value.copy(searchResults = emptyList(), searching = false, searchError = null)
            return
        }
        if (query.trim().length < 2) {
            _state.value = _state.value.copy(searchResults = emptyList(), searching = false)
            return
        }
        searchJob = viewModelScope.launch {
            delay(450)
            if (_state.value.searchQuery == query) {
                searchUsers()
            }
        }
    }

    fun searchUsers() {
        val query = _state.value.searchQuery.trim()
        if (query.length < 2) {
            _state.value = _state.value.copy(
                searching = false,
                searchError = ERR_MIN_QUERY,
                searchResults = emptyList(),
            )
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(searching = true, searchError = null)
            runCatching { repo.searchUsers(query) }
                .onSuccess { users ->
                    val friendIds = _state.value.friends.map { it.id }.toSet()
                    _state.value = _state.value.copy(
                        searching = false,
                        searchResults = users.filter { it.id !in friendIds },
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        searching = false,
                        searchError = graph.application.userFacingErrorMessage(e),
                    )
                }
        }
    }

    fun sendRequest(userId: String) {
        // Optimistic: swap Add → pending badge immediately.
        _state.value = _state.value.copy(
            pendingRequestUserIds = _state.value.pendingRequestUserIds + userId,
            searchError = null,
        )
        viewModelScope.launch {
            runCatching { repo.sendRequest(userId) }
                .onSuccess {
                    refresh()
                }
                .onFailure { e ->
                    val msg = e.message.orEmpty()
                    val alreadySent = msg.contains("already", ignoreCase = true) ||
                        msg.contains("exist", ignoreCase = true) ||
                        msg.contains("уже", ignoreCase = true)
                    if (alreadySent) {
                        // Keep pending badge; sync server lists.
                        refresh()
                    } else {
                        _state.value = _state.value.copy(
                            pendingRequestUserIds = _state.value.pendingRequestUserIds - userId,
                            searchError = msg.ifBlank { "Request failed" },
                        )
                    }
                }
        }
    }

    fun clearActionError() {
        _state.value = _state.value.copy(actionError = null)
    }

    fun accept(userId: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(actionError = null)
            runCatching { repo.acceptRequest(userId) }
                .onSuccess { refresh() }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        actionError = graph.application.userFacingErrorMessage(e),
                    )
                }
        }
    }

    fun decline(friendshipId: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(actionError = null)
            runCatching { repo.declineRequest(friendshipId) }
                .onSuccess { refresh() }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        actionError = graph.application.userFacingErrorMessage(e),
                    )
                }
        }
    }

    fun unfriend(userId: String, onSuccess: (() -> Unit)? = null) {
        viewModelScope.launch {
            _state.value = _state.value.copy(actionError = null)
            runCatching { repo.unfriend(userId) }
                .onSuccess {
                    refresh()
                    onSuccess?.invoke()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        actionError = graph.application.userFacingErrorMessage(e),
                    )
                }
        }
    }

    companion object {
        const val ERR_MIN_QUERY = "ERR_MIN_QUERY"

        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SocialViewModel(graph, SocialRepository(graph)) as T
            }
        }
    }
}

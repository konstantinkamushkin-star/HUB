package com.divehub.app.ui.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.repository.TripsRepository
import com.divehub.app.data.remote.dto.TripListItemDto
import com.divehub.app.data.remote.dto.participantRows
import com.divehub.app.data.remote.dto.looksLikeUuid
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.divehub.app.R
import com.divehub.app.util.TripJoinBookErrors
import com.divehub.app.util.userFacingErrorMessage

data class TripsListUiState(
    val loading: Boolean = true,
    val trips: List<TripListItemDto> = emptyList(),
    val error: String? = null,
)

data class TripDetailUiState(
    val loading: Boolean = true,
    val trip: TripListItemDto? = null,
    val error: String? = null,
    val loggedIn: Boolean = false,
    val joinInProgress: Boolean = false,
    val joinSuccessMessage: String? = null,
    /** Non-blocking: seat claimed but trip group chat missing. */
    val joinChatWarning: String? = null,
    val joinError: String? = null,
    /** userId → displayName from `GET users/{id}`; absent key means still unresolved or failed. */
    val participantDisplayNames: Map<String, String> = emptyMap(),
    val participantsNamesLoading: Boolean = false,
    /** Same idea as iOS TripsManagementView: organizer or managed dive center. */
    val canManageTrip: Boolean = false,
    /** Non-null when managed-center lookup failed — do not pretend user cannot manage. */
    val manageResolveError: String? = null,
    /** Current user appears in trip.participants. */
    val isTripParticipant: Boolean = false,
    val openingTripChat: Boolean = false,
    val tripChatError: String? = null,
    /** courseId → title; falls back to id if unknown. */
    val courseLabels: Map<String, String> = emptyMap(),
    val loadingCourseNames: Boolean = false,
    /** Non-null when course name resolution failed (UUID fallback still shown). */
    val courseLabelsError: String? = null,
    /** For resolving `/api/media/...` paths when showing trip photos. */
    val imageApiRoot: String = "",
    /** Organizer display name (user or dive center). */
    val organizerDisplayName: String? = null,
)

class TripsListViewModel(
    private val graph: AppGraph,
    private val repo: TripsRepository,
    private val organizerId: String? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(TripsListUiState())
    val state: StateFlow<TripsListUiState> = _state.asStateFlow()
    private val authRepo = AuthRepository(graph)

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val prev = _state.value
            _state.value = prev.copy(loading = true, error = null)
            runCatching { repo.listTrips(organizerId = organizerId) }
                .onSuccess { trips ->
                    _state.value = TripsListUiState(loading = false, trips = trips, error = null)
                }
                .onFailure { e ->
                    _state.value = prev.copy(loading = false, error = authRepo.parseErrorMessage(e))
                }
        }
    }

    fun deleteTrip(tripId: String, onFinished: (Throwable?) -> Unit) {
        viewModelScope.launch {
            val err = runCatching { repo.deleteTrip(tripId) }.exceptionOrNull()
            if (err == null) {
                refresh()
            }
            onFinished(err)
        }
    }

    companion object {
        fun factory(graph: AppGraph, organizerId: String? = null) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TripsListViewModel(graph, TripsRepository(graph), organizerId) as T
            }
        }
    }
}

class TripDetailViewModel(
    private val graph: AppGraph,
    private val repo: TripsRepository,
    private val tripId: String,
) : ViewModel() {
    private val _state = MutableStateFlow(TripDetailUiState())
    val state: StateFlow<TripDetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val token = graph.tokenStore.getAccessToken()
            _state.value = _state.value.copy(loggedIn = !token.isNullOrBlank())
            load()
        }
    }

    fun load() {
        viewModelScope.launch {
            val imageRoot = graph.tokenStore.getRootBaseUrl()
            _state.update {
                it.copy(
                    loading = true,
                    error = null,
                    participantDisplayNames = emptyMap(),
                    participantsNamesLoading = false,
                    canManageTrip = false,
                    manageResolveError = null,
                    isTripParticipant = false,
                    courseLabels = emptyMap(),
                    loadingCourseNames = false,
                    courseLabelsError = null,
                    imageApiRoot = imageRoot,
                    organizerDisplayName = null,
                )
            }
            runCatching { repo.getTrip(tripId) }
                .onSuccess { trip ->
                    _state.update { it.copy(loading = false, trip = trip) }
                    resolveCanManage(trip)
                    resolveIsParticipant(trip)
                    resolveParticipantDisplayNames(trip)
                    resolveCourseLabels(trip)
                    resolveOrganizerDisplayName(trip)
                }
                .onFailure { e ->
                    _state.update { it.copy(loading = false, error = AuthRepository(graph).parseErrorMessage(e)) }
                }
        }
    }

    private fun resolveCanManage(trip: TripListItemDto) {
        viewModelScope.launch {
            val me = AuthRepository(graph).cachedUser()
            if (me == null) {
                _state.update { it.copy(canManageTrip = false, manageResolveError = null) }
                return@launch
            }
            val oid = trip.organizerId.orEmpty()
            val ot = (trip.organizerType ?: "").lowercase()
            if (ot == "user" && oid.isNotEmpty() && oid == me.id) {
                _state.update { it.copy(canManageTrip = true, manageResolveError = null) }
                return@launch
            }
            if (ot == "dive_center" && oid.isNotEmpty()) {
                val result = runCatching { repo.listManagedDiveCenters() }
                result
                    .onSuccess { managed ->
                        _state.update {
                            it.copy(
                                canManageTrip = managed.any { c -> c.id == oid },
                                manageResolveError = null,
                            )
                        }
                    }
                    .onFailure { e ->
                        // Keep canManageTrip false but surface error so Book is not offered as if OK.
                        _state.update {
                            it.copy(
                                canManageTrip = false,
                                manageResolveError = AuthRepository(graph).parseErrorMessage(e),
                            )
                        }
                    }
                return@launch
            }
            _state.update { it.copy(canManageTrip = false, manageResolveError = null) }
        }
    }

    private fun resolveIsParticipant(trip: TripListItemDto) {
        viewModelScope.launch {
            val me = AuthRepository(graph).cachedUser()
            val uid = me?.id?.trim().orEmpty()
            val isPart = uid.isNotEmpty() && trip.participantRows().any { it.userId == uid }
            _state.update { it.copy(isTripParticipant = isPart) }
        }
    }

    private suspend fun resolveParticipantDisplayNames(trip: TripListItemDto) {
        // Resolve linked accounts so we can tell real profiles from guest booking names.
        val ids = trip.participantRows()
            .mapNotNull { it.userId?.takeIf { id -> id.isNotBlank() } }
            .distinct()
        if (ids.isEmpty()) {
            _state.update { it.copy(participantDisplayNames = emptyMap(), participantsNamesLoading = false) }
            return
        }
        _state.update { it.copy(participantsNamesLoading = true) }
        val map = coroutineScope {
            ids.map { id ->
                async {
                    val name = runCatching { graph.usersApi().getUser(id).displayName() }.getOrNull()
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() && !looksLikeUuid(it) }
                    id to (name ?: "")
                }
            }.awaitAll().toMap().filterValues { it.isNotEmpty() }
        }
        _state.update { it.copy(participantDisplayNames = map, participantsNamesLoading = false) }
    }

    private fun resolveOrganizerDisplayName(trip: TripListItemDto) {
        val oid = trip.organizerId?.trim().orEmpty()
        if (oid.isEmpty()) {
            _state.update { it.copy(organizerDisplayName = null) }
            return
        }
        viewModelScope.launch {
            val ot = trip.organizerType?.lowercase().orEmpty()
            val label = when (ot) {
                "dive_center" -> runCatching {
                    graph.exploreApi().getDiveCenter(oid).data?.name?.trim()
                }.getOrNull()
                else -> runCatching {
                    graph.usersApi().getUser(oid).displayName().trim()
                }.getOrNull()
            }?.takeIf { it.isNotEmpty() && !looksLikeUuid(it) }
            _state.update { it.copy(organizerDisplayName = label) }
        }
    }

    private fun resolveCourseLabels(trip: TripListItemDto) {
        val ids = trip.availableCourses.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (ids.isEmpty()) {
            _state.update {
                it.copy(courseLabels = emptyMap(), loadingCourseNames = false, courseLabelsError = null)
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loadingCourseNames = true, courseLabelsError = null) }
            val ot = trip.organizerType?.lowercase().orEmpty()
            val oid = trip.organizerId?.trim().orEmpty()
            val byId = linkedMapOf<String, String>()
            var labelsError: String? = null
            if (ot == "dive_center" && oid.isNotEmpty()) {
                val result = runCatching { repo.listCoursesForCenter(oid) }
                labelsError = result.exceptionOrNull()?.let { AuthRepository(graph).parseErrorMessage(it) }
                result.getOrElse { emptyList() }.forEach { course ->
                    course.name.trim().takeIf { it.isNotEmpty() }?.let { byId[course.id] = it }
                }
            }
            for (id in ids) {
                if (!byId[id].isNullOrBlank()) continue
                val name = runCatching { repo.getCourse(id).name.trim() }.getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                if (name != null) byId[id] = name
            }
            _state.update {
                it.copy(
                    courseLabels = ids.associateWith { id -> byId[id] ?: id },
                    loadingCourseNames = false,
                    courseLabelsError = labelsError,
                )
            }
        }
    }

    fun joinTrip() {
        viewModelScope.launch {
            if (!graph.tokenStore.getAccessToken().isNullOrBlank()) {
                _state.value = _state.value.copy(loggedIn = true)
            } else {
                _state.value = _state.value.copy(joinError = "login_required")
                return@launch
            }
            if (_state.value.canManageTrip) {
                _state.value = _state.value.copy(joinError = "own_trip")
                return@launch
            }
            val t = _state.value.trip ?: return@launch
            val total = t.totalSpots ?: 0
            val booked = t.bookedSpots ?: 0
            if (total <= 0 || booked >= total) {
                _state.value = _state.value.copy(joinError = "no_spots")
                return@launch
            }
            _state.value = _state.value.copy(
                joinInProgress = true,
                joinError = null,
                joinSuccessMessage = null,
                joinChatWarning = null,
            )
            runCatching { repo.joinTrip(tripId) }
                .onSuccess { res ->
                    val chatWarn =
                        if (res.chatConversationId.isNullOrBlank()) {
                            graph.application.getString(R.string.trip_chat_setup_warning)
                        } else {
                            null
                        }
                    _state.value = _state.value.copy(
                        joinInProgress = false,
                        joinSuccessMessage = "${res.bookedSpots}/${res.totalSpots}",
                        joinChatWarning = chatWarn,
                        isTripParticipant = true,
                    )
                    load()
                }
                .onFailure { e ->
                    if (TripJoinBookErrors.isAlreadyOnTripConflict(e)) {
                        // Prior attempt likely committed the seat (legacy 503 / timeout).
                        finishJoinAsAlreadyOnTrip()
                    } else {
                        _state.value = _state.value.copy(
                            joinInProgress = false,
                            joinError = graph.application.userFacingErrorMessage(e),
                        )
                    }
                }
        }
    }

    private suspend fun finishJoinAsAlreadyOnTrip() {
        val chatWarn = runCatching { repo.getTripChat(tripId).conversationId }
            .fold(
                onSuccess = { null },
                onFailure = { graph.application.getString(R.string.trip_chat_setup_warning) },
            )
        val ratio = runCatching { repo.getTrip(tripId) }.getOrNull()?.let { t ->
            "${t.bookedSpots ?: 0}/${t.totalSpots ?: 0}"
        } ?: _state.value.trip?.let { t ->
            "${t.bookedSpots ?: 0}/${t.totalSpots ?: 0}"
        } ?: "—/—"
        _state.value = _state.value.copy(
            joinInProgress = false,
            joinSuccessMessage = ratio,
            joinChatWarning = chatWarn,
            isTripParticipant = true,
        )
        load()
    }

    fun clearJoinFeedback() {
        _state.value = _state.value.copy(
            joinError = null,
            joinSuccessMessage = null,
            joinChatWarning = null,
        )
    }

    fun clearTripChatError() {
        _state.value = _state.value.copy(tripChatError = null)
    }

    /**
     * Opens marketplace trip group chat via `GET /api/trips/:id/chat`.
     * @return conversationId on success, null on failure (error in state).
     */
    fun openTripGroupChat(onOpened: (String) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(openingTripChat = true, tripChatError = null) }
            runCatching { repo.getTripChat(tripId).conversationId }
                .onSuccess { id ->
                    _state.update { it.copy(openingTripChat = false) }
                    onOpened(id)
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            openingTripChat = false,
                            tripChatError = graph.application.userFacingErrorMessage(e),
                        )
                    }
                }
        }
    }

    companion object {
        fun factory(graph: AppGraph, tripId: String) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TripDetailViewModel(graph, TripsRepository(graph), tripId) as T
            }
        }
    }
}

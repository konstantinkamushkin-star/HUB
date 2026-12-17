package com.divehub.app.ui.trips

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ScubaDiving
import androidx.compose.material.icons.filled.Water
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.BookingRepository
import com.divehub.app.data.remote.dto.humanCourseLabel
import com.divehub.app.data.remote.dto.BookTripParticipantDto
import com.divehub.app.data.remote.dto.BookTripRequestDto
import com.divehub.app.data.remote.dto.RequestedCourseDto
import com.divehub.app.data.remote.dto.BookingGearOption
import com.divehub.app.data.remote.dto.BookingGearRentalDto
import com.divehub.app.data.remote.dto.BookingPaymentDto
import com.divehub.app.data.remote.dto.TripListItemDto
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.remote.dto.availableSpots
import com.divehub.app.data.remote.dto.listTitle
import com.divehub.app.data.remote.dto.toBookingGearOption
import com.divehub.app.data.repository.TripsRepository
import com.divehub.app.ui.components.formatYmd
import com.divehub.app.ui.profile.DiveProfileCatalogLabels
import com.divehub.app.ui.booking.PendingStripeConfirm
import com.divehub.app.ui.booking.StripePaymentSheetHost
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.util.TripJoinBookErrors
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.CountryDisplayNames
import com.divehub.app.util.formatIsoDate
import com.divehub.app.util.userFacingErrorMessage
import com.divehub.app.localization.AppLocale
import com.google.gson.JsonArray
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private enum class ParticipantStatus {
    CERTIFIED,
    DISCOVER_SCUBA,
    WANT_COURSE,
}

private data class BookingParticipantForm(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val certificationLevel: String? = null,
    val numberOfDives: String = "",
    val lastDiveDate: String = "",
    val canSwim: Boolean = false,
    val heightCm: String = "",
    val weightKg: String = "",
    val instructorLanguage: String = "ru",
    val isDiving: Boolean = true,
    /** UI-only: friend used to prefill name/contact — never sent as userId. */
    val prefillFriendId: String? = null,
)

private data class TripBookingUiState(
    val loading: Boolean = true,
    val trip: TripListItemDto? = null,
    val error: String? = null,
    val currentUser: UserDto? = null,
    val status: ParticipantStatus = ParticipantStatus.CERTIFIED,
    val participants: List<BookingParticipantForm> = emptyList(),
    val selectedCourseIds: Set<String> = emptySet(),
    val courseLabels: Map<String, String> = emptyMap(),
    /** Soft warning when course names could not be resolved (ids still bookable). */
    val courseLabelsError: String? = null,
    /** Selected roomPrices / yachtPrices row id when catalog exists. */
    val selectedPriceOptionId: String? = null,
    val needsEquipmentRental: Boolean = false,
    /** Public rental catalog for dive-center trips (`GET …/rental-gear`). */
    val gearCatalog: List<BookingGearOption> = emptyList(),
    val selectedGearIds: Set<String> = emptySet(),
    val gearLoading: Boolean = false,
    val gearError: String? = null,
    val notes: String = "",
    /** `online` | `on_site` | `google_pay` — default on_site; card paths use PaymentSheet. */
    val paymentMethod: String = "on_site",
    val submitting: Boolean = false,
    val submitError: String? = null,
    val success: Boolean = false,
    /** Server payment status after poll — never invent paid locally. */
    val successPaymentStatus: String = "pending",
    /** Non-blocking: seats claimed but trip group chat missing. */
    val successChatWarning: String? = null,
    val pendingStripeConfirm: PendingStripeConfirm? = null,
    val friends: List<UserDto> = emptyList(),
    val friendsLoading: Boolean = false,
)

private class TripBookingViewModel(
    private val graph: AppGraph,
    private val tripId: String,
) : ViewModel() {
    private val repo = TripsRepository(graph)
    private val auth = AuthRepository(graph)
    private val bookingRepo = BookingRepository(graph)
    private val _state = MutableStateFlow(TripBookingUiState())
    val state: StateFlow<TripBookingUiState> = _state.asStateFlow()

    private var stripeDraftBody: BookTripRequestDto? = null
    private var stripePaymentIntentId: String? = null
    /** Stable across retries for the current on-site submit session (Stripe uses draft body). */
    private var onSiteClientRequestId: String? = null

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        _state.update { it.copy(loading = true, error = null) }
        runCatching {
            val trip = repo.getTrip(tripId)
            val user = auth.cachedUser() ?: auth.refreshProfile()
            val seed = seedParticipant(user)
            val courseIds = trip.availableCourses.orEmpty().filter { it.isNotBlank() }
            val labels = linkedMapOf<String, String>()
            val ot = trip.organizerType?.lowercase().orEmpty()
            val oid = trip.organizerId?.trim().orEmpty()
            var courseLabelsError: String? = null
            if (ot == "dive_center" && oid.isNotEmpty() && courseIds.isNotEmpty()) {
                val coursesResult = runCatching { repo.listCoursesForCenter(oid) }
                val courses = coursesResult.getOrElse { emptyList() }
                courseLabelsError = coursesResult.exceptionOrNull()?.let {
                    graph.application.userFacingErrorMessage(it)
                }
                val byId = courses.associateBy { it.id }
                for (id in courseIds) {
                    byId[id]?.name?.trim()?.takeIf { it.isNotEmpty() }?.let { labels[id] = it }
                }
            }
            for (id in courseIds) {
                if (!labels[id].isNullOrBlank()) continue
                val name = runCatching { repo.getCourse(id).name.trim() }.getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                labels[id] = name ?: id
            }
            val pd = trip.priceDetails
            val roomOpts = parseRoomPrices(pd).filter { it.divingPrice > 0.0 || it.nonDivingPrice > 0.0 }
            val cabinOpts = parseCabinPrices(pd).filter { it.divingPrice > 0.0 || it.nonDivingPrice > 0.0 }
            val defaultOptionId = when {
                roomOpts.size == 1 -> roomOpts.first().id
                cabinOpts.size == 1 -> cabinOpts.first().id
                roomOpts.isEmpty() && cabinOpts.size == 1 -> cabinOpts.first().id
                else -> null
            }
            _state.update {
                it.copy(
                    loading = false,
                    trip = trip,
                    currentUser = user,
                    participants = listOf(seed),
                    courseLabels = labels,
                    courseLabelsError = courseLabelsError,
                    selectedPriceOptionId = defaultOptionId,
                    error = null,
                )
            }
            if (
                ot == "dive_center" &&
                oid.isNotEmpty() &&
                trip.equipmentRentalAvailable == true
            ) {
                loadGearForCenter(oid)
            }
        }.onFailure { e ->
            _state.update {
                it.copy(loading = false, error = auth.parseErrorMessage(e))
            }
        }
    }

    private fun loadGearForCenter(centerId: String) {
        viewModelScope.launch {
            _state.update { it.copy(gearLoading = true, gearError = null) }
            runCatching {
                graph.exploreApi().listDiveCenterRentalGear(centerId).map { it.toBookingGearOption() }
            }.fold(
                onSuccess = { list ->
                    _state.update {
                        it.copy(
                            gearCatalog = list,
                            gearLoading = false,
                            gearError = null,
                            selectedGearIds = it.selectedGearIds.filter { id ->
                                list.any { g -> g.id == id }
                            }.toSet(),
                        )
                    }
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            gearCatalog = emptyList(),
                            gearLoading = false,
                            gearError = graph.application.userFacingErrorMessage(e),
                            selectedGearIds = emptySet(),
                        )
                    }
                },
            )
        }
    }

    fun retryLoadGear() {
        val trip = _state.value.trip ?: return
        val oid = trip.organizerId?.trim().orEmpty()
        if (!trip.organizerType.equals("dive_center", true) || oid.isEmpty()) return
        loadGearForCenter(oid)
    }

    fun setStatus(status: ParticipantStatus) {
        _state.update { s ->
            s.copy(
                status = status,
                participants = s.participants.map {
                    it.copy(isDiving = status == ParticipantStatus.CERTIFIED)
                },
            )
        }
    }

    fun updateParticipant(index: Int, transform: (BookingParticipantForm) -> BookingParticipantForm) {
        _state.update { s ->
            if (index !in s.participants.indices) return@update s
            val next = s.participants.toMutableList()
            next[index] = transform(next[index])
            s.copy(participants = next)
        }
    }

    fun removeParticipant(index: Int) {
        _state.update { s ->
            if (s.participants.size <= 1 || index !in s.participants.indices) return@update s
            s.copy(participants = s.participants.filterIndexed { i, _ -> i != index })
        }
    }

    fun addManualParticipant() {
        val trip = _state.value.trip ?: return
        val spots = trip.availableSpots()
        if (_state.value.participants.size >= spots) return
        val status = _state.value.status
        _state.update {
            it.copy(
                participants = it.participants + BookingParticipantForm(
                    isDiving = status == ParticipantStatus.CERTIFIED,
                ),
            )
        }
    }

    fun addFriendParticipant(friend: UserDto) {
        val trip = _state.value.trip ?: return
        val spots = trip.availableSpots()
        val cur = _state.value
        if (cur.participants.size >= spots) return
        // Prefill-only: do not force-link friend onto roster/chat (server refuses).
        if (cur.participants.any { it.prefillFriendId == friend.id }) return
        val status = cur.status
        val email = friend.email.takeUnless { isPrivateRelay(it) }.orEmpty()
        _state.update {
            it.copy(
                participants = it.participants + BookingParticipantForm(
                    name = friend.displayName(),
                    email = email,
                    phone = friend.phone.orEmpty(),
                    certificationLevel = normalizeCert(friend.certificationLevel),
                    isDiving = status == ParticipantStatus.CERTIFIED,
                    prefillFriendId = friend.id,
                ),
            )
        }
    }

    fun toggleCourse(courseId: String) {
        _state.update { s ->
            val next = s.selectedCourseIds.toMutableSet()
            if (!next.add(courseId)) next.remove(courseId)
            s.copy(selectedCourseIds = next)
        }
    }

    fun setEquipment(v: Boolean) = _state.update {
        it.copy(
            needsEquipmentRental = v,
            selectedGearIds = if (v) it.selectedGearIds else emptySet(),
        )
    }

    fun toggleGear(id: String) {
        _state.update {
            val next = it.selectedGearIds.toMutableSet()
            if (!next.add(id)) next.remove(id)
            it.copy(selectedGearIds = next)
        }
    }

    fun setNotes(v: String) = _state.update { it.copy(notes = v) }
    fun setPriceOptionId(id: String?) = _state.update { it.copy(selectedPriceOptionId = id) }
    fun setPaymentMethod(m: String) {
        val normalized = when (m.trim().lowercase()) {
            "online" -> "online"
            "google_pay", "googlepay" -> "google_pay"
            else -> "on_site"
        }
        _state.update { it.copy(paymentMethod = normalized) }
    }
    fun clearSubmitError() = _state.update { it.copy(submitError = null) }
    fun clearSuccess() = _state.update {
        it.copy(success = false, successPaymentStatus = "pending", successChatWarning = null)
    }

    /**
     * Seat-claiming book responses attempt group chat. Card attach before pay
     * intentionally returns null chat — do not warn in that case.
     */
    private fun chatWarningForBookResult(created: TripListItemDto): String? {
        val chatId = created.chatConversationId?.trim().orEmpty()
        if (chatId.isNotEmpty()) return null
        val deferredCardAttach = !created.paymentBookingId.isNullOrBlank()
        if (deferredCardAttach) return null
        return graph.application.getString(R.string.trip_book_success_chat_warning)
    }

    private suspend fun finishBookAsAlreadyOnTrip(payStatus: String = "pending") {
        val chatWarn = runCatching { repo.getTripChat(tripId).conversationId }
            .fold(
                onSuccess = { null },
                onFailure = {
                    graph.application.getString(R.string.trip_book_success_chat_warning)
                },
            )
        clearStripeDraft()
        onSiteClientRequestId = null
        _state.update {
            it.copy(
                submitting = false,
                success = true,
                successPaymentStatus = payStatus,
                successChatWarning = chatWarn,
                submitError = null,
            )
        }
    }

    fun onStripeSheetPresented() {
        _state.update { it.copy(pendingStripeConfirm = null) }
    }

    fun onStripePaymentResult(result: com.stripe.android.paymentsheet.PaymentSheetResult) {
        when (result) {
            is com.stripe.android.paymentsheet.PaymentSheetResult.Completed -> {
                viewModelScope.launch { finishAfterStripeConfirm() }
            }
            is com.stripe.android.paymentsheet.PaymentSheetResult.Canceled -> {
                viewModelScope.launch { handleStripeSheetDismiss(failedDetail = null) }
            }
            is com.stripe.android.paymentsheet.PaymentSheetResult.Failed -> {
                val detail = result.error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: result.error.message
                    ?: "unknown"
                viewModelScope.launch { handleStripeSheetDismiss(failedDetail = detail) }
            }
        }
    }

    /**
     * PaymentSheet dismiss is not a payment outcome. Await unpaid-PI cancel;
     * if the PI is already terminal, finish booking create instead of claiming cancel.
     */
    private suspend fun handleStripeSheetDismiss(failedDetail: String?) {
        val orphanPi = stripePaymentIntentId
        if (orphanPi.isNullOrBlank()) {
            clearStripeDraft()
            _state.update {
                it.copy(
                    submitting = false,
                    submitError = if (failedDetail != null) {
                        graph.application.getString(R.string.booking_error_payment_failed, failedDetail)
                    } else {
                        graph.application.getString(R.string.booking_error_payment_canceled)
                    },
                )
            }
            return
        }
        when (val outcome = bookingRepo.cancelUnpaidPaymentIntent(orphanPi)) {
            is com.divehub.app.data.BookingRepository.UnpaidPiCancelOutcome.AlreadyTerminal -> {
                finishAfterStripeConfirm()
            }
            is com.divehub.app.data.BookingRepository.UnpaidPiCancelOutcome.Failed -> {
                clearStripeDraft()
                val detail = outcome.error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: outcome.error.message
                    ?: "unknown"
                _state.update {
                    it.copy(
                        submitting = false,
                        submitError = graph.application.getString(
                            R.string.booking_error_payment_cancel_release_failed,
                            detail,
                        ),
                    )
                }
            }
            com.divehub.app.data.BookingRepository.UnpaidPiCancelOutcome.Released,
            com.divehub.app.data.BookingRepository.UnpaidPiCancelOutcome.Skipped,
            -> {
                clearStripeDraft()
                _state.update {
                    it.copy(
                        submitting = false,
                        submitError = if (failedDetail != null) {
                            graph.application.getString(R.string.booking_error_payment_failed, failedDetail)
                        } else {
                            graph.application.getString(R.string.booking_error_payment_canceled)
                        },
                    )
                }
            }
        }
    }

    private fun clearStripeDraft() {
        stripeDraftBody = null
        stripePaymentIntentId = null
    }

    private fun nextOnSiteClientRequestId(): String =
        onSiteClientRequestId ?: UUID.randomUUID().toString().also { onSiteClientRequestId = it }

    private suspend fun finishAfterStripeConfirm() {
        val body = stripeDraftBody
        val pi = stripePaymentIntentId
        if (body == null || pi.isNullOrBlank()) {
            clearStripeDraft()
            _state.update {
                it.copy(
                    submitting = false,
                    submitError = graph.application.getString(R.string.booking_error_payment_setup),
                )
            }
            return
        }
        val bookedOrReclaimed = runCatching { repo.bookTrip(tripId, body) }
            .recoverCatching { bookErr ->
                // Paid PI already succeeded — reclaim booking row, then retry book so seats attach.
                val piId = pi.trim()
                if (piId.startsWith("pi_") && !piId.contains("_secret_")) {
                    bookingRepo.reclaimPaymentIntent(piId).getOrElse { throw bookErr }
                    repo.bookTrip(tripId, body)
                } else {
                    throw bookErr
                }
            }
        bookedOrReclaimed
            .onSuccess { created ->
                val payStatus = bookingRepo.pollServerPaymentStatus(
                    bookingId = created.paymentBookingId,
                    paymentIntentId = pi,
                )
                clearStripeDraft()
                onSiteClientRequestId = null
                _state.update {
                    it.copy(
                        submitting = false,
                        success = true,
                        successPaymentStatus = payStatus,
                        // Card attach defers chat until seats claim — no false warning.
                        successChatWarning = chatWarningForBookResult(created),
                    )
                }
            }
            .onFailure { e ->
                if (TripJoinBookErrors.isAlreadyOnTripConflict(e)) {
                    val payStatus = bookingRepo.pollServerPaymentStatus(
                        bookingId = null,
                        paymentIntentId = pi,
                    )
                    finishBookAsAlreadyOnTrip(payStatus)
                    return
                }
                // Keep draft so submit retries book with the same PI (no second charge).
                val detail = auth.parseErrorMessage(e)
                _state.update {
                    it.copy(
                        submitting = false,
                        submitError = graph.application.getString(
                            R.string.booking_error_paid_create_failed,
                            detail,
                        ),
                    )
                }
            }
    }

    fun loadFriends() {
        viewModelScope.launch {
            _state.update { it.copy(friendsLoading = true) }
            runCatching { graph.socialApi().friends() }
                .onSuccess { list ->
                    _state.update { it.copy(friends = list, friendsLoading = false) }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            friends = emptyList(),
                            friendsLoading = false,
                            submitError = auth.parseErrorMessage(e),
                        )
                    }
                }
        }
    }

    fun submit() {
        val s = _state.value
        val trip = s.trip ?: return
        val user = s.currentUser ?: return
        if (trip.organizerType.equals("user", true) && trip.organizerId == user.id) {
            _state.update { it.copy(submitError = "own_trip") }
            return
        }
        if (!isBookingValid(s) && stripeDraftBody == null) return
        // Gate before launch so double-tap cannot start two creates.
        var accepted = false
        _state.update { cur ->
            if (cur.submitting) cur
            else {
                accepted = true
                cur.copy(submitting = true, submitError = null)
            }
        }
        if (!accepted) return
        viewModelScope.launch {
            // Paid PaymentSheet already succeeded — retry book with the same draft/PI.
            if (stripeDraftBody != null) {
                finishAfterStripeConfirm()
                return@launch
            }
            _state.update { it.copy(successPaymentStatus = "pending") }
            val now = Instant.now().toString()
            // Only the booker is account-linked; guests (incl. friend-prefill) stay null.
            val participants = s.participants.mapIndexed { index, p ->
                BookTripParticipantDto(
                    id = p.id,
                    userId = if (index == 0) user.id else null,
                    name = p.name.trim(),
                    email = p.email.trim().takeIf { it.isNotEmpty() },
                    phoneNumber = p.phone.trim().takeIf { it.isNotEmpty() },
                    certificationLevel = p.certificationLevel,
                    instructorLanguage = if (s.status == ParticipantStatus.CERTIFIED) {
                        null
                    } else {
                        p.instructorLanguage.trim().ifBlank { "ru" }
                    },
                    numberOfDives = if (s.status == ParticipantStatus.CERTIFIED) {
                        p.numberOfDives.toIntOrNull()
                    } else {
                        null
                    },
                    lastDiveDate = if (s.status == ParticipantStatus.CERTIFIED) {
                        p.lastDiveDate.trim().takeIf { it.length == 10 }
                    } else {
                        null
                    },
                    canSwim = if (s.status == ParticipantStatus.CERTIFIED) null else p.canSwim,
                    heightCm = if (s.status == ParticipantStatus.CERTIFIED) {
                        null
                    } else {
                        p.heightCm.toDoubleOrNull()?.takeIf { it > 0 }
                    },
                    weightKg = if (s.status == ParticipantStatus.CERTIFIED) {
                        null
                    } else {
                        p.weightKg.toDoubleOrNull()?.takeIf { it > 0 }
                    },
                    isDiving = p.isDiving,
                    bookedAt = now,
                )
            }
            // Missing root / unquotable room-yacht — never invent $0 on-site or card.
            val optionId = s.selectedPriceOptionId?.trim()?.takeIf { it.isNotEmpty() }
            val quoted = quotedTotalPrice(s)
            if (quoted == null || trip.priceDetails.hasUnquotableRoomYachtPrices(optionId)) {
                _state.update {
                    it.copy(
                        submitting = false,
                        submitError = graph.application.getString(R.string.booking_price_on_request),
                    )
                }
                return@launch
            }
            val amount = quoted
            val currency = priceDetailsCurrency(trip.priceDetails).let {
                if (it == "—") "USD" else it
            }
            val selectedGear = s.gearCatalog.filter { s.selectedGearIds.contains(it.id) }
            val gearItemIds = selectedGear.mapNotNull { g ->
                g.price?.takeIf { it > 0.0 }?.let { g.id }
            }
            val gearHasOnRequest = selectedGear.any { it.price == null || it.price <= 0.0 }
            // Card must include priced gear SKUs; refuse when rental is on-request / unscoped.
            val rentalBlocksCard =
                (s.needsEquipmentRental && gearItemIds.isEmpty()) || gearHasOnRequest
            val allowsCard = allowsCardPayment(trip, amount) && !rentalBlocksCard
            val requestedPay = s.paymentMethod.trim().lowercase()
            val wantsCard =
                allowsCard && (requestedPay == "online" || requestedPay == "google_pay")
            val payMethod = when {
                rentalBlocksCard && (requestedPay == "online" || requestedPay == "google_pay") ->
                    "on_site"
                wantsCard && requestedPay == "google_pay" -> "google_pay"
                wantsCard -> "online"
                else -> "on_site"
            }
            val notes = s.notes.trim().takeIf { it.isNotEmpty() }
            val requestedCourses = if (s.status == ParticipantStatus.WANT_COURSE) {
                s.selectedCourseIds.map { id ->
                    RequestedCourseDto(
                        id = id,
                        name = humanCourseLabel(id, s.courseLabels[id]) ?: id,
                    )
                }.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val gearList = buildGearRentalPayload(
                s,
                graph.application.getString(R.string.gear_rental_requested),
            )

            if (wantsCard) {
                if (amount <= 0.0) {
                    _state.update {
                        it.copy(
                            submitting = false,
                            submitError = graph.application.getString(R.string.booking_error_payment_amount),
                        )
                    }
                    return@launch
                }
                val centerId = trip.organizerId?.trim().orEmpty()
                val gearCsvLen = gearItemIds.joinToString(",").length
                if (gearCsvLen > 500) {
                    _state.update {
                        it.copy(
                            submitting = false,
                            submitError = graph.application.getString(R.string.booking_error_gear_metadata_limit),
                            paymentMethod = "on_site",
                        )
                    }
                    return@launch
                }
                val piRes = bookingRepo.createPaymentIntent(
                    diveCenterId = centerId,
                    amount = amount,
                    currency = currency,
                    tripId = trip.id,
                    participantsCount = participants.size,
                    bookingDate = trip.startDate?.takeIf { it.isNotBlank() },
                    bookingDateEnd = trip.endDate?.takeIf { it.isNotBlank() },
                    participantIsDiving = participants.map { it.isDiving != false },
                    priceOptionId = optionId,
                    needsEquipmentRental = s.needsEquipmentRental,
                    gearItemIds = gearItemIds.takeIf { it.isNotEmpty() },
                )
                val pi = piRes.getOrElse { e ->
                    val gearTooLong = e is BookingRepository.GearMetadataTooLongException
                    val divingTooLong =
                        e is BookingRepository.ParticipantDivingMetadataTooLongException
                    val metaTooLong = gearTooLong || divingTooLong
                    val msg =
                        when {
                            gearTooLong ->
                                graph.application.getString(R.string.booking_error_gear_metadata_limit)
                            divingTooLong ->
                                graph.application.getString(R.string.booking_error_diving_metadata_limit)
                            else -> graph.application.userFacingErrorMessage(e)
                        }
                    _state.update {
                        it.copy(
                            submitting = false,
                            submitError = msg,
                            paymentMethod = if (metaTooLong) "on_site" else it.paymentMethod,
                        )
                    }
                    return@launch
                }
                val clientSecret = pi.clientSecret?.takeIf { it.isNotBlank() }
                val publishableKey = pi.publishableKey?.takeIf { it.isNotBlank() }
                val paymentIntentId =
                    pi.paymentIntentId?.takeIf { it.startsWith("pi_") && !it.contains("_secret_") }
                if (clientSecret == null || publishableKey == null || paymentIntentId == null) {
                    _state.update {
                        it.copy(
                            submitting = false,
                            submitError = graph.application.getString(R.string.booking_error_payment_setup),
                        )
                    }
                    return@launch
                }
                val body = BookTripRequestDto(
                    participants = participants,
                    payment = BookingPaymentDto(
                        method = payMethod,
                        amount = amount,
                        currency = currency,
                        status = "pending",
                        transactionId = paymentIntentId,
                        paidAt = null,
                    ),
                    notes = notes,
                    clientRequestId = nextOnSiteClientRequestId(),
                    priceOptionId = optionId,
                    gearRental = gearList,
                    requestedCourses = requestedCourses,
                )
                stripeDraftBody = body
                stripePaymentIntentId = paymentIntentId
                _state.update {
                    it.copy(
                        pendingStripeConfirm = PendingStripeConfirm(
                            clientSecret = clientSecret,
                            publishableKey = publishableKey,
                            paymentIntentId = paymentIntentId,
                            paymentMethod = payMethod,
                        ),
                    )
                }
                return@launch
            }

            val body = BookTripRequestDto(
                participants = participants,
                payment = BookingPaymentDto(
                    method = "on_site",
                    amount = amount,
                    currency = currency,
                    status = "pending",
                    transactionId = null,
                    paidAt = null,
                ),
                notes = notes,
                clientRequestId = nextOnSiteClientRequestId(),
                priceOptionId = optionId,
                gearRental = gearList,
                requestedCourses = requestedCourses,
            )
            runCatching { repo.bookTrip(tripId, body) }
                .onSuccess { created ->
                    onSiteClientRequestId = null
                    _state.update {
                        it.copy(
                            submitting = false,
                            success = true,
                            successChatWarning = chatWarningForBookResult(created),
                        )
                    }
                }
                .onFailure { e ->
                    if (TripJoinBookErrors.isAlreadyOnTripConflict(e)) {
                        finishBookAsAlreadyOnTrip()
                    } else {
                        _state.update {
                            it.copy(submitting = false, submitError = auth.parseErrorMessage(e))
                        }
                    }
                }
        }
    }

    companion object {
        private val knownCerts = listOf(
            "Open Water",
            "Advanced Open Water",
            "Rescue Diver",
            "Divemaster",
        )

        fun normalizeCert(raw: String?): String? {
            val t = raw?.trim().orEmpty()
            if (t.isEmpty()) return null
            if (knownCerts.contains(t)) return t
            val lower = t.lowercase()
            return when {
                lower.contains("divemaster") || lower.contains("dive master") -> "Divemaster"
                lower.contains("rescue") -> "Rescue Diver"
                lower.contains("advanced") -> "Advanced Open Water"
                lower.contains("open water") || lower == "ow" -> "Open Water"
                else -> null
            }
        }

        fun isPrivateRelay(email: String?) =
            (email ?: "").lowercase().contains("privaterelay.appleid.com")

        fun seedParticipant(user: UserDto): BookingParticipantForm {
            val rawName = user.displayName().trim()
            val name = when {
                rawName.isNotEmpty() && !rawName.contains("@") -> rawName
                else -> user.email.substringBefore('@').ifBlank { "User" }
            }
            return BookingParticipantForm(
                name = name,
                email = user.email.takeUnless { isPrivateRelay(it) }.orEmpty(),
                phone = user.phone.orEmpty(),
                certificationLevel = normalizeCert(user.certificationLevel),
                isDiving = true,
                // Booker seat only — not a force-link of another account.
                prefillFriendId = null,
            )
        }

        fun isBookingValid(s: TripBookingUiState): Boolean {
            val trip = s.trip ?: return false
            if (s.participants.isEmpty()) return false
            if (s.participants.size > trip.availableSpots()) return false
            if (s.participants.any { it.name.trim().isEmpty() }) return false
            if (s.status == ParticipantStatus.WANT_COURSE &&
                trip.availableCourses.orEmpty().isNotEmpty() &&
                s.selectedCourseIds.isEmpty()
            ) {
                return false
            }
            s.participants.forEachIndexed { index, p ->
                if (index == 0) return@forEachIndexed
                val email = p.email.trim()
                if (!email.contains("@") || !email.contains(".")) return false
            }
            // On-request / unquotable room-yacht: do not allow on-site without a quote.
            val optionId = s.selectedPriceOptionId?.trim()?.takeIf { it.isNotEmpty() }
            if (trip.priceDetails.hasUnquotableRoomYachtPrices(optionId)) return false
            if (quotedTotalPrice(s) == null) return false
            return true
        }

        /**
         * Positive/zero quoted total when every participant has an explicit unit price
         * (root or selected cabin/room). Includes priced rental SKUs when selected.
         * `null` = on request — never coerce missing → $0.
         */
        fun quotedTotalPrice(s: TripBookingUiState): Double? {
            val pd = s.trip?.priceDetails
            val optionId = s.selectedPriceOptionId?.trim()?.takeIf { it.isNotEmpty() }
            val expenses: JsonArray? = s.trip?.additionalExpenses
            // Expense-only: missing price_details blob still quotes from expenses.
            val hasExpenses = expenses.hasPositiveAdditionalExpenses()
            val units =
                when {
                    pd == null -> {
                        if (!hasExpenses) return null
                        0.0 to 0.0
                    }
                    else -> pd.guestUnitPrices(optionId) ?: return null
                }
            val (dive, non) = units
            // Both-null guestUnitPrices → (0,0); refuse bare $0 (free trips use join).
            if (
                dive == 0.0 && non == 0.0 &&
                pd?.rootDivingPrice() == null &&
                pd?.rootNonDivingPrice() == null &&
                !hasExpenses
            ) {
                return null
            }
            var total = 0.0
            for (p in s.participants) {
                total += if (p.isDiving) dive else non
            }
            // Align with server priceTrip: expenses are per guest unless
            // pricingUnit is per_booking / once / per_trip.
            val guestCount = s.participants.size.coerceAtLeast(1).toDouble()
            if (expenses != null) {
                for (i in 0 until expenses.size()) {
                    val el = expenses.get(i)
                    if (!el.isJsonObject) continue
                    val obj = el.asJsonObject
                    val cost = obj.get("cost") ?: continue
                    val unit = obj.get("pricingUnit")
                        ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                        ?.asString
                        ?.trim()
                        ?.lowercase()
                        ?: "per_person"
                    val qty =
                        if (unit == "per_booking" || unit == "once" || unit == "per_trip") 1.0
                        else guestCount
                    when {
                        cost.isJsonPrimitive && cost.asJsonPrimitive.isNumber ->
                            total += cost.asDouble * qty
                        cost.isJsonPrimitive && cost.asJsonPrimitive.isString -> {
                            val parsed = cost.asString.toDoubleOrNull() ?: return null
                            total += parsed * qty
                        }
                        else -> return null
                    }
                }
            }
            // Priced center_gear_items — same as server bookTrip + sumPricedGearCatalogTotal.
            if (s.needsEquipmentRental || s.selectedGearIds.isNotEmpty()) {
                val selected = s.gearCatalog.filter { s.selectedGearIds.contains(it.id) }
                total += selected.mapNotNull { it.price?.takeIf { p -> p > 0.0 } }.sum()
            }
            return total
        }

        /** Gear lines for bookTrip — concrete SKUs or rental-request placeholder. */
        fun buildGearRentalPayload(s: TripBookingUiState, rentalName: String): List<BookingGearRentalDto>? {
            val selected = s.gearCatalog.filter { s.selectedGearIds.contains(it.id) }
            val gear = selected.map { g ->
                BookingGearRentalDto(
                    id = UUID.randomUUID().toString(),
                    gearItemId = g.id,
                    gearName = g.name,
                    size = g.size,
                    quantity = 1,
                    price = g.price?.takeIf { it > 0.0 } ?: 0.0,
                )
            }
            return if (s.needsEquipmentRental) {
                gear.takeIf { it.isNotEmpty() } ?: listOf(
                    BookingGearRentalDto(
                        id = UUID.randomUUID().toString(),
                        gearItemId = "rental-request",
                        gearName = rentalName,
                        size = "TBD",
                        quantity = s.participants.size.coerceAtLeast(1),
                        price = 0.0,
                    ),
                )
            } else {
                gear.takeIf { it.isNotEmpty() }
            }
        }

        fun allowsCardPayment(trip: TripListItemDto?, amount: Double): Boolean {
            if (trip == null || amount <= 0.0) return false
            return trip.organizerType.equals("dive_center", ignoreCase = true) &&
                !trip.organizerId.isNullOrBlank()
        }

        fun factory(graph: AppGraph, tripId: String) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TripBookingViewModel(graph, tripId) as T
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripBookingRoute(graph: AppGraph, tripId: String, innerNav: NavController) {
    val vm: TripBookingViewModel = viewModel(
        key = "trip_book_$tripId",
        factory = TripBookingViewModel.factory(graph, tripId),
    )
    val state by vm.state.collectAsState()
    var showAddOptions by remember { mutableStateOf(false) }
    var showFriendPicker by remember { mutableStateOf(false) }

    StripePaymentSheetHost(
        pending = state.pendingStripeConfirm,
        onPresented = vm::onStripeSheetPresented,
        onResult = vm::onStripePaymentResult,
    )

    if (state.success) {
        val payLine = when (state.successPaymentStatus.lowercase()) {
            "paid" -> stringResource(R.string.trip_book_payment_paid)
            else -> stringResource(R.string.trip_book_payment_pending)
        }
        val chatWarn = state.successChatWarning
        AlertDialog(
            onDismissRequest = {
                vm.clearSuccess()
                innerNav.previousBackStackEntry
                    ?.savedStateHandle
                    ?.set("trip_booking_done", true)
                innerNav.popBackStack()
            },
            title = { Text(stringResource(R.string.common_success)) },
            text = {
                Text(
                    buildString {
                        append(stringResource(R.string.trip_book_success))
                        append('\n')
                        append(payLine)
                        if (!chatWarn.isNullOrBlank()) {
                            append("\n\n")
                            append(chatWarn)
                        }
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearSuccess()
                    innerNav.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set("trip_booking_done", true)
                    innerNav.popBackStack()
                }) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }

    state.submitError?.let { err ->
        val msg = when (err) {
            "own_trip" -> stringResource(R.string.trip_cannot_book_own)
            else -> err
        }
        AlertDialog(
            onDismissRequest = { vm.clearSubmitError() },
            title = { Text(stringResource(R.string.trip_join_error_title)) },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { vm.clearSubmitError() }) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }

    if (showAddOptions) {
        AlertDialog(
            onDismissRequest = { showAddOptions = false },
            title = { Text(stringResource(R.string.trip_book_add_participant)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showAddOptions = false
                            showFriendPicker = true
                            vm.loadFriends()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.trip_book_add_friend))
                    }
                    TextButton(
                        onClick = {
                            showAddOptions = false
                            vm.addManualParticipant()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.trip_book_add_manual))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddOptions = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showFriendPicker) {
        ModalBottomSheet(
            onDismissRequest = { showFriendPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Text(
                stringResource(R.string.trip_book_add_friend),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            when {
                state.friendsLoading -> Box(
                    Modifier.fillMaxWidth().padding(40.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                state.friends.isEmpty() -> Text(
                    stringResource(R.string.trip_book_no_friends),
                    modifier = Modifier.padding(20.dp),
                    color = iosSecondaryMutedTextColor(),
                )
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    itemsIndexed(state.friends, key = { _, f -> f.id }) { _, friend ->
                        val already = state.participants.any { it.prefillFriendId == friend.id }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !already) {
                                    vm.addFriendParticipant(friend)
                                    showFriendPicker = false
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(friend.displayName(), fontWeight = FontWeight.Medium)
                                if (!TripBookingViewModel.isPrivateRelay(friend.email)) {
                                    Text(
                                        friend.email,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = iosSecondaryMutedTextColor(),
                                    )
                                }
                            }
                            if (already) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = iosAccentLinkColor(),
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (state.trip != null && !state.loading) {
                TripBookingBottomBar(
                    quotedTotal = TripBookingViewModel.quotedTotalPrice(state),
                    currency = priceDetailsCurrency(state.trip?.priceDetails).let {
                        if (it == "—") "USD" else it
                    },
                    enabled = TripBookingViewModel.isBookingValid(state) && !state.submitting,
                    submitting = state.submitting,
                    onConfirm = { vm.submit() },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.trip_book_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_cancel),
            )
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.error != null -> Box(Modifier.fillMaxSize().padding(24.dp)) {
                    Text(state.error!!, color = MaterialTheme.colorScheme.error)
                }
                state.trip != null -> {
                    val trip = state.trip!!
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        TripBookingSummaryCard(trip)
                        TripBookingStatusCard(
                            selected = state.status,
                            onSelect = vm::setStatus,
                        )
                        if (state.status == ParticipantStatus.WANT_COURSE &&
                            trip.availableCourses.orEmpty().isNotEmpty()
                        ) {
                            TripBookingCoursesCard(
                                courseIds = trip.availableCourses.orEmpty(),
                                labels = state.courseLabels,
                                selected = state.selectedCourseIds,
                                onToggle = vm::toggleCourse,
                            )
                            state.courseLabelsError?.takeIf { it.isNotBlank() }?.let { err ->
                                Text(
                                    err,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.trip_book_participant_info),
                            style = MaterialTheme.typography.titleSmall,
                            color = iosSecondaryMutedTextColor(),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        state.participants.forEachIndexed { index, p ->
                            TripBookingParticipantCard(
                                index = index,
                                form = p,
                                status = state.status,
                                canRemove = state.participants.size > 1,
                                onChange = { vm.updateParticipant(index, it) },
                                onRemove = { vm.removeParticipant(index) },
                            )
                        }
                        val canAdd = state.participants.size < trip.availableSpots()
                        TextButton(
                            onClick = { showAddOptions = true },
                            enabled = canAdd,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.trip_book_add_participant))
                        }
                        if (trip.equipmentRentalAvailable == true &&
                            state.status == ParticipantStatus.CERTIFIED
                        ) {
                            BookingCard {
                                Text(
                                    stringResource(R.string.trip_create_equipment),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.trip_book_rent_equipment))
                                    Switch(
                                        checked = state.needsEquipmentRental,
                                        onCheckedChange = vm::setEquipment,
                                    )
                                }
                                if (state.needsEquipmentRental) {
                                    Spacer(Modifier.height(10.dp))
                                    when {
                                        state.gearLoading -> {
                                            Text(
                                                stringResource(R.string.chat_loading),
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                        state.gearError != null -> {
                                            Text(
                                                state.gearError ?: "",
                                                color = MaterialTheme.colorScheme.error,
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                            TextButton(onClick = vm::retryLoadGear) {
                                                Text(stringResource(R.string.common_retry))
                                            }
                                        }
                                        state.gearCatalog.isEmpty() -> {
                                            Text(
                                                stringResource(R.string.booking_gear_none_available),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = iosSecondaryMutedTextColor(),
                                            )
                                        }
                                        else -> {
                                            state.gearCatalog.forEach { g ->
                                                val priceLabel = g.price?.takeIf { it > 0.0 }?.let {
                                                    formatTripMoney(it)
                                                } ?: stringResource(R.string.booking_price_on_request)
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(g.name, fontWeight = FontWeight.SemiBold)
                                                        Text(
                                                            "${g.size} · $priceLabel",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = iosSecondaryMutedTextColor(),
                                                        )
                                                    }
                                                    Switch(
                                                        checked = state.selectedGearIds.contains(g.id),
                                                        onCheckedChange = { vm.toggleGear(g.id) },
                                                    )
                                                }
                                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val roomOpts = remember(trip.priceDetails) {
                            parseRoomPrices(trip.priceDetails)
                                .filter { it.divingPrice > 0.0 || it.nonDivingPrice > 0.0 }
                        }
                        val cabinOpts = remember(trip.priceDetails) {
                            parseCabinPrices(trip.priceDetails)
                                .filter { it.divingPrice > 0.0 || it.nonDivingPrice > 0.0 }
                        }
                        if (roomOpts.isNotEmpty() || cabinOpts.isNotEmpty()) {
                            BookingCard {
                                Text(
                                    stringResource(
                                        if (roomOpts.isNotEmpty()) R.string.trip_create_room_prices
                                        else R.string.trip_create_cabin_prices,
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                                Spacer(Modifier.height(8.dp))
                                roomOpts.forEach { row ->
                                    TripPayMethodRow(
                                        label = "${row.roomType} · diving ${row.divingPrice} · non ${row.nonDivingPrice}",
                                        selected = state.selectedPriceOptionId == row.id,
                                        onClick = { vm.setPriceOptionId(row.id) },
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                                cabinOpts.forEach { row ->
                                    TripPayMethodRow(
                                        label = "${row.cabinType} · diving ${row.divingPrice} · non ${row.nonDivingPrice}",
                                        selected = state.selectedPriceOptionId == row.id,
                                        onClick = { vm.setPriceOptionId(row.id) },
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                            }
                        }
                        val quotedTotal = TripBookingViewModel.quotedTotalPrice(state)
                        val selectedGear = state.gearCatalog.filter { state.selectedGearIds.contains(it.id) }
                        val pricedGearIds = selectedGear.mapNotNull { g ->
                            g.price?.takeIf { it > 0.0 }?.let { g.id }
                        }
                        val rentalBlocksCard =
                            (state.needsEquipmentRental && pricedGearIds.isEmpty()) ||
                                selectedGear.any { it.price == null || it.price <= 0.0 }
                        val cardOk = quotedTotal != null &&
                            TripBookingViewModel.allowsCardPayment(trip, quotedTotal) &&
                            !rentalBlocksCard
                        LaunchedEffect(cardOk, state.paymentMethod) {
                            if (!cardOk && state.paymentMethod != "on_site") {
                                vm.setPaymentMethod("on_site")
                            }
                        }
                        BookingCard {
                            Text(
                                stringResource(R.string.booking_detail_label_payment),
                                style = MaterialTheme.typography.titleSmall,
                                color = iosSecondaryMutedTextColor(),
                            )
                            Spacer(Modifier.height(8.dp))
                            TripPayMethodRow(
                                label = stringResource(R.string.booking_pay_onsite),
                                selected = state.paymentMethod == "on_site",
                                onClick = { vm.setPaymentMethod("on_site") },
                            )
                            if (cardOk) {
                                Spacer(Modifier.height(6.dp))
                                TripPayMethodRow(
                                    label = stringResource(R.string.booking_pay_online),
                                    selected = state.paymentMethod == "online",
                                    onClick = { vm.setPaymentMethod("online") },
                                )
                                Spacer(Modifier.height(6.dp))
                                TripPayMethodRow(
                                    label = stringResource(R.string.booking_pay_google),
                                    selected = state.paymentMethod == "google_pay",
                                    onClick = { vm.setPaymentMethod("google_pay") },
                                )
                            } else {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    stringResource(R.string.trip_book_pay_onsite_only),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                )
                            }
                        }
                        BookingCard {
                            Text(
                                stringResource(R.string.logbook_notes_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = iosSecondaryMutedTextColor(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = state.notes,
                                onValueChange = vm::setNotes,
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = {
                                    Text(stringResource(R.string.trip_book_notes_placeholder))
                                },
                                minLines = 3,
                            )
                        }
                        Spacer(Modifier.height(72.dp))
                    }
                }
            }
        }
        if (state.submitting) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun TripBookingBottomBar(
    quotedTotal: Double?,
    currency: String,
    enabled: Boolean,
    submitting: Boolean,
    onConfirm: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(iosGroupedCardColor())
            .navigationBarsPadding(),
    ) {
        HorizontalDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.trip_book_total),
                    style = MaterialTheme.typography.labelMedium,
                    color = iosSecondaryMutedTextColor(),
                )
                Text(
                    if (quotedTotal == null) {
                        stringResource(R.string.booking_price_on_request)
                    } else {
                        formatTripMoney(quotedTotal).let {
                            if (currency.isNotBlank()) "$it $currency" else it
                        }
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = iosLabelPrimaryColor(),
                )
            }
            Button(onClick = onConfirm, enabled = enabled && !submitting) {
                Text(stringResource(R.string.trip_book_confirm))
            }
        }
    }
}

@Composable
private fun TripBookingSummaryCard(trip: TripListItemDto) {
    val locale = AppLocale.locale()
    val country = trip.country?.let { CountryDisplayNames.localized(it, locale) }.orEmpty()
    val location = listOfNotNull(trip.region?.takeIf { it.isNotBlank() }, country.takeIf { it.isNotBlank() })
        .joinToString(", ")
    val dates = when {
        !trip.startDate.isNullOrBlank() && !trip.endDate.isNullOrBlank() ->
            stringResource(R.string.trip_dates, formatIsoDate(trip.startDate), formatIsoDate(trip.endDate))
        !trip.startDate.isNullOrBlank() -> formatIsoDate(trip.startDate)
        else -> ""
    }
    BookingCard {
        Text(
            trip.listTitle(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
        if (location.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(location, color = iosSecondaryMutedTextColor())
        }
        if (dates.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(dates, style = MaterialTheme.typography.bodySmall, color = iosSecondaryMutedTextColor())
        }
        val spots = trip.availableSpots()
        if (spots > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.trip_book_spots_left, spots),
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
            )
        }
    }
}

@Composable
private fun TripBookingStatusCard(
    selected: ParticipantStatus,
    onSelect: (ParticipantStatus) -> Unit,
) {
    BookingCard {
        Text(
            stringResource(R.string.trip_book_select_status),
            style = MaterialTheme.typography.titleSmall,
            color = iosSecondaryMutedTextColor(),
        )
        Spacer(Modifier.height(10.dp))
        StatusChip(
            selected = selected == ParticipantStatus.CERTIFIED,
            icon = Icons.Default.ScubaDiving,
            label = stringResource(R.string.trip_book_status_certified),
            onClick = { onSelect(ParticipantStatus.CERTIFIED) },
        )
        Spacer(Modifier.height(8.dp))
        StatusChip(
            selected = selected == ParticipantStatus.DISCOVER_SCUBA,
            icon = Icons.Default.Water,
            label = stringResource(R.string.trip_book_status_discover),
            onClick = { onSelect(ParticipantStatus.DISCOVER_SCUBA) },
        )
        Spacer(Modifier.height(8.dp))
        StatusChip(
            selected = selected == ParticipantStatus.WANT_COURSE,
            icon = Icons.Default.School,
            label = stringResource(R.string.trip_book_status_course),
            onClick = { onSelect(ParticipantStatus.WANT_COURSE) },
        )
    }
}

@Composable
private fun StatusChip(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val accent = iosAccentLinkColor()
    val bg = if (selected) accent.copy(alpha = 0.12f) else iosChromePageBackground()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .then(
                if (selected) Modifier.border(1.5.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) accent else iosSecondaryMutedTextColor())
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = iosLabelPrimaryColor(),
        )
        if (selected) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = accent)
        }
    }
}

@Composable
private fun TripBookingCoursesCard(
    courseIds: List<String>,
    labels: Map<String, String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    BookingCard {
        Text(
            stringResource(R.string.trip_book_select_course),
            style = MaterialTheme.typography.titleSmall,
            color = iosSecondaryMutedTextColor(),
        )
        Spacer(Modifier.height(8.dp))
        courseIds.forEach { id ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(humanCourseLabel(id, labels[id]) ?: "—", modifier = Modifier.weight(1f))
                Switch(checked = id in selected, onCheckedChange = { onToggle(id) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripBookingParticipantCard(
    index: Int,
    form: BookingParticipantForm,
    status: ParticipantStatus,
    canRemove: Boolean,
    onChange: ((BookingParticipantForm) -> BookingParticipantForm) -> Unit,
    onRemove: () -> Unit,
) {
    var certExpanded by remember { mutableStateOf(false) }
    var showLastDivePicker by remember { mutableStateOf(false) }
    var langExpanded by remember { mutableStateOf(false) }
    val instructorLanguages = listOf(
        "ru" to stringResource(R.string.onboarding_language_ru),
        "en" to stringResource(R.string.onboarding_language_en),
        "es" to stringResource(R.string.onboarding_language_es),
        "fr" to stringResource(R.string.onboarding_language_fr),
        "de" to stringResource(R.string.onboarding_language_de),
        "zh" to stringResource(R.string.onboarding_language_zh),
        "ar" to stringResource(R.string.onboarding_language_ar),
    )
    val certContext = LocalContext.current
    val certLevels = listOf(
        null to stringResource(R.string.trip_create_group_leader_none),
        "Open Water" to DiveProfileCatalogLabels.tripCertificationLabel(certContext, "Open Water"),
        "Advanced Open Water" to DiveProfileCatalogLabels.tripCertificationLabel(certContext, "Advanced Open Water"),
        "Rescue Diver" to DiveProfileCatalogLabels.tripCertificationLabel(certContext, "Rescue Diver"),
        "Divemaster" to DiveProfileCatalogLabels.tripCertificationLabel(certContext, "Divemaster"),
    )
    BookingCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.trip_book_participant_number, index + 1),
                style = MaterialTheme.typography.labelLarge,
                color = iosSecondaryMutedTextColor(),
                modifier = Modifier.weight(1f),
            )
            if (canRemove) {
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.common_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        OutlinedTextField(
            value = form.name,
            onValueChange = { v -> onChange { it.copy(name = v) } },
            label = { Text(stringResource(R.string.booking_participant_name)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = form.email,
            onValueChange = { v -> onChange { it.copy(email = v) } },
            label = { Text(stringResource(R.string.booking_participant_email)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        if (index > 0) {
            Text(
                stringResource(R.string.trip_book_invite_email_hint),
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = form.phone,
            onValueChange = { v -> onChange { it.copy(phone = v) } },
            label = { Text(stringResource(R.string.trip_book_phone)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        )
        when (status) {
            ParticipantStatus.CERTIFIED -> {
                Spacer(Modifier.height(8.dp))
                ExposedDropdownMenuBox(
                    expanded = certExpanded,
                    onExpandedChange = { certExpanded = it },
                ) {
                    OutlinedTextField(
                        value = form.certificationLevel?.let {
                            DiveProfileCatalogLabels.tripCertificationLabel(certContext, it)
                        } ?: stringResource(R.string.trip_create_group_leader_none),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.trip_create_min_cert)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(certExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = certExpanded,
                        onDismissRequest = { certExpanded = false },
                    ) {
                        certLevels.forEach { (value, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    onChange { it.copy(certificationLevel = value) }
                                    certExpanded = false
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = form.numberOfDives,
                    onValueChange = { v -> onChange { it.copy(numberOfDives = v.filter { ch -> ch.isDigit() }) } },
                    label = { Text(stringResource(R.string.trip_book_dives_count)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showLastDivePicker = true }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.trip_book_last_dive),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        form.lastDiveDate.takeIf { it.isNotBlank() }?.let { formatYmd(it.take(10)) }
                            ?: stringResource(R.string.trip_create_group_leader_none),
                        color = iosSecondaryMutedTextColor(),
                    )
                }
                if (form.lastDiveDate.isNotBlank()) {
                    TextButton(onClick = { onChange { it.copy(lastDiveDate = "") } }) {
                        Text(stringResource(R.string.trip_book_clear_date))
                    }
                }
                if (showLastDivePicker) {
                    val initial = runCatching { LocalDate.parse(form.lastDiveDate) }.getOrNull() ?: LocalDate.now()
                    val pickerState = rememberDatePickerState(
                        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                    )
                    DatePickerDialog(
                        onDismissRequest = { showLastDivePicker = false },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val millis = pickerState.selectedDateMillis
                                    if (millis != null) {
                                        val day = Instant.ofEpochMilli(millis)
                                            .atZone(ZoneOffset.UTC)
                                            .toLocalDate()
                                            .toString()
                                        onChange { it.copy(lastDiveDate = day) }
                                    }
                                    showLastDivePicker = false
                                },
                            ) {
                                Text(stringResource(R.string.common_done))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showLastDivePicker = false }) {
                                Text(stringResource(R.string.common_cancel))
                            }
                        },
                    ) {
                        androidx.compose.material3.DatePicker(state = pickerState)
                    }
                }
            }
            ParticipantStatus.DISCOVER_SCUBA, ParticipantStatus.WANT_COURSE -> {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.trip_book_can_swim))
                    Switch(
                        checked = form.canSwim,
                        onCheckedChange = { v -> onChange { it.copy(canSwim = v) } },
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = form.heightCm,
                    onValueChange = { v -> onChange { it.copy(heightCm = v.filter { ch -> ch.isDigit() || ch == '.' }) } },
                    label = { Text(stringResource(R.string.trip_book_height)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    suffix = { Text(stringResource(R.string.trip_book_unit_cm)) },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = form.weightKg,
                    onValueChange = { v -> onChange { it.copy(weightKg = v.filter { ch -> ch.isDigit() || ch == '.' }) } },
                    label = { Text(stringResource(R.string.trip_book_weight)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    suffix = { Text(stringResource(R.string.trip_book_unit_kg)) },
                )
                Spacer(Modifier.height(8.dp))
                ExposedDropdownMenuBox(
                    expanded = langExpanded,
                    onExpandedChange = { langExpanded = it },
                ) {
                    val langLabel = instructorLanguages.firstOrNull { it.first == form.instructorLanguage }?.second
                        ?: form.instructorLanguage
                    OutlinedTextField(
                        value = langLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.booking_instructor_language)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(langExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = langExpanded,
                        onDismissRequest = { langExpanded = false },
                    ) {
                        instructorLanguages.forEach { (code, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    onChange { it.copy(instructorLanguage = code) }
                                    langExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TripPayMethodRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = iosAccentLinkColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.12f) else iosChromePageBackground())
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = iosLabelPrimaryColor(),
        )
        if (selected) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = accent)
        }
    }
}

@Composable
private fun BookingCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(iosGroupedCardColor())
            .padding(16.dp),
    ) {
        content()
    }
}

private fun formatTripMoney(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else String.format("%.2f", v)

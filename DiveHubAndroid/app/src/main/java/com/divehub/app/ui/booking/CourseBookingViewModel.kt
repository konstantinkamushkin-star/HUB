package com.divehub.app.ui.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.util.userFacingErrorMessage
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.BookingRepository
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.SocialRepository
import com.divehub.app.data.remote.dto.BookingCreateDto
import com.divehub.app.data.remote.dto.BookingParticipantDto
import com.divehub.app.data.remote.dto.BookingPaymentDto
import com.divehub.app.data.remote.dto.CourseListItemDto
import com.divehub.app.data.remote.dto.DiveCenterInstructorDto
import com.divehub.app.data.remote.dto.OpenConversationRequest
import com.divehub.app.data.remote.dto.SendMessageRequest
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.repository.TripsRepository
import com.divehub.app.util.MaterialDatePickerUtc
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class CourseBookingUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val course: CourseListItemDto? = null,
    val centerName: String = "",
    val instructors: List<DiveCenterInstructorDto> = emptyList(),
    val selectedInstructorId: String? = null,
    /** Material DatePicker UTC-midnight millis (see [MaterialDatePickerUtc]). */
    val preferredDateMillis: Long = MaterialDatePickerUtc.todayUtcMidnightMillis(),
    /** App-user participants only (self + selected users). */
    val participants: List<BookingParticipantDto> = emptyList(),
    /** Total seats; must equal [participants].size before confirm. */
    val participantsCount: Int = 1,
    val currentUserId: String? = null,
    val userSearchQuery: String = "",
    val userSearchResults: List<UserDto> = emptyList(),
    val userSearching: Boolean = false,
    val friends: List<UserDto> = emptyList(),
    val friendsLoading: Boolean = false,
    val friendsError: String? = null,
    val instructorsError: String? = null,
    val userSearchError: String? = null,
    /** `online` | `on_site` | `google_pay` — default on_site; card paths use PaymentSheet confirm. */
    val paymentMethod: String = "on_site",
    val notes: String = "",
    val submitting: Boolean = false,
    val submitError: String? = null,
    val submitSuccess: Boolean = false,
    val confirmationSummary: BookingConfirmationSummary? = null,
    val chatConversationId: String? = null,
    val pendingStripeConfirm: PendingStripeConfirm? = null,
)

/**
 * Course enrollment booking — participants must be DiveHub app users.
 */
class CourseBookingViewModel(
    private val graph: AppGraph,
    private val centerId: String,
    private val courseId: String,
) : ViewModel() {

    private val tripsRepo = TripsRepository(graph)
    private val bookingRepo = BookingRepository(graph)
    private val authRepo = AuthRepository(graph)
    private val exploreRepo = ExploreRepository(graph)
    private val socialRepo = SocialRepository(graph)

    private val _state = MutableStateFlow(CourseBookingUiState())
    val state: StateFlow<CourseBookingUiState> = _state.asStateFlow()

    private var stripeDraftBody: BookingCreateDto? = null
    private var stripeDraftCourseName: String? = null
    private var stripeDraftDateStr: String? = null
    private var stripeDraftNotes: String? = null
    /** Stable across retries for the current submit session. */
    private var submitClientRequestId: String? = null

    private var searchJob: Job? = null

    private fun nextSubmitClientRequestId(): String =
        submitClientRequestId ?: UUID.randomUUID().toString().also { submitClientRequestId = it }

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, loadError = null) }
            val app = graph.application
            val coursesResult = runCatching { tripsRepo.listCoursesForCenter(centerId) }
            val courses = coursesResult.getOrElse { e ->
                _state.update {
                    it.copy(
                        loading = false,
                        loadError = authRepo.parseErrorMessage(e),
                    )
                }
                return@launch
            }
            val course = courses.find { it.id == courseId }
            if (course == null) {
                _state.update {
                    it.copy(
                        loading = false,
                        loadError = app.getString(R.string.course_booking_error_load),
                    )
                }
                return@launch
            }
            val centerName = runCatching {
                exploreRepo.getDiveCenterById(centerId)?.name
            }.getOrNull().orEmpty()
            val instructorsResult = runCatching {
                graph.exploreApi().listDiveCenterInstructors(centerId)
            }
            val instructors = instructorsResult.getOrElse { emptyList() }
            val instructorsError = instructorsResult.exceptionOrNull()?.let {
                graph.application.userFacingErrorMessage(it)
            }
            val assigned = course.assignedInstructorUserIds()
            // Only auto-pick when exactly one assigned instructor (ID known from course).
            // Multiple → user must choose; never silent-first on catalog failure.
            val selected = when {
                assigned.size == 1 -> assigned.first()
                else -> null
            }
            val me = authRepo.cachedUser()
            val selfParticipant = me?.let { u ->
                BookingParticipantDto(
                    id = u.id,
                    name = u.displayName(),
                    email = u.email.trim().takeIf { it.isNotEmpty() },
                    phoneNumber = u.phone,
                    certificationLevel = u.certificationLevel,
                    isFriend = false,
                    friendUserId = u.id,
                )
            }
            _state.update {
                it.copy(
                    loading = false,
                    course = course,
                    centerName = centerName.ifBlank { centerId },
                    instructors = instructors,
                    instructorsError = instructorsError,
                    selectedInstructorId = selected,
                    participants = listOfNotNull(selfParticipant),
                    participantsCount = 1.coerceAtMost(course.seatLimit()),
                    currentUserId = me?.id,
                )
            }
            loadFriends()
        }
    }

    fun setPreferredDateMillis(ms: Long) {
        _state.update { it.copy(preferredDateMillis = ms) }
    }

    fun setSelectedInstructor(id: String?) {
        _state.update { it.copy(selectedInstructorId = id) }
    }

    fun setParticipantsCount(count: Int) {
        _state.update { st ->
            val max = st.course?.seatLimit() ?: 8
            val next = count.coerceIn(1, max)
            val named = st.participants
            val trimmed = if (named.size > next) named.take(next) else named
            st.copy(participantsCount = next, participants = trimmed)
        }
    }

    fun setUserSearchQuery(query: String) {
        _state.update { it.copy(userSearchQuery = query) }
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) {
            _state.update { it.copy(userSearchResults = emptyList(), userSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(350)
            _state.update { it.copy(userSearching = true, userSearchError = null) }
            runCatching { socialRepo.searchUsers(q) }
                .onSuccess { list ->
                    val meId = _state.value.currentUserId
                    val taken = _state.value.participants.mapNotNull { it.friendUserId }.toSet()
                    _state.update {
                        it.copy(
                            userSearching = false,
                            userSearchError = null,
                            userSearchResults = list.filter { u ->
                                u.id != meId && u.id !in taken
                            },
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            userSearching = false,
                            userSearchResults = emptyList(),
                            userSearchError = graph.application.userFacingErrorMessage(e),
                        )
                    }
                }
        }
    }

    fun loadFriends() {
        viewModelScope.launch {
            _state.update { it.copy(friendsLoading = true, friendsError = null) }
            runCatching { socialRepo.friends() }
                .onSuccess { list ->
                    _state.update {
                        it.copy(friends = list, friendsLoading = false, friendsError = null)
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            friends = emptyList(),
                            friendsLoading = false,
                            friendsError = graph.application.userFacingErrorMessage(e),
                        )
                    }
                }
        }
    }

    fun addAppUserParticipant(user: UserDto) {
        _state.update { st ->
            val max = st.course?.seatLimit() ?: 8
            if (st.participants.size >= max) return@update st
            if (st.participants.any { it.friendUserId == user.id }) return@update st
            val email = user.email.trim().takeIf { it.isNotEmpty() && !isPrivateRelay(it) }
            val p = BookingParticipantDto(
                id = user.id,
                name = user.displayName(),
                email = email,
                phoneNumber = user.phone,
                certificationLevel = user.certificationLevel,
                isFriend = true,
                friendUserId = user.id,
            )
            val list = st.participants + p
            val nextCount = maxOf(st.participantsCount, list.size).coerceAtMost(max)
            st.copy(
                participants = list,
                participantsCount = nextCount,
                userSearchQuery = "",
                userSearchResults = emptyList(),
            )
        }
    }

    fun removeParticipant(id: String) {
        _state.update { st ->
            val meId = st.currentUserId
            val target = st.participants.find { it.id == id } ?: return@update st
            if (meId != null && target.friendUserId == meId) return@update st
            val list = st.participants.filter { it.id != id }
            if (list.isEmpty()) return@update st
            val max = st.course?.seatLimit() ?: 8
            val nextCount = when {
                st.participantsCount > list.size -> st.participantsCount.coerceIn(list.size, max)
                else -> list.size
            }.coerceIn(1, max)
            st.copy(participants = list, participantsCount = nextCount)
        }
    }

    fun setPaymentMethod(method: String) {
        val m = when (method.lowercase()) {
            "on_site", "onsite" -> "on_site"
            "google_pay", "googlepay" -> "google_pay"
            else -> "online"
        }
        _state.update { it.copy(paymentMethod = m) }
    }

    fun setNotes(text: String) {
        _state.update { it.copy(notes = text) }
    }

    fun clearSubmitError() {
        _state.update { it.copy(submitError = null) }
    }

    fun acknowledgeSubmitSuccess() {
        _state.update {
            it.copy(submitSuccess = false, confirmationSummary = null, chatConversationId = null)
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
        val orphanPi = stripeDraftBody?.payment?.transactionId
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
                // Sheet canceled/failed but PI already charged/processing — complete booking.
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
        stripeDraftCourseName = null
        stripeDraftDateStr = null
        stripeDraftNotes = null
    }

    private suspend fun finishAfterStripeConfirm() {
        val body = stripeDraftBody
        val st = _state.value
        val courseName = stripeDraftCourseName ?: st.course?.name.orEmpty()
        val dateStr = stripeDraftDateStr ?: body?.date.orEmpty()
        val notes = stripeDraftNotes
        if (body == null) {
            _state.update {
                it.copy(
                    submitting = false,
                    submitError = graph.application.getString(R.string.booking_error_payment_setup),
                )
            }
            return
        }
        val createdOrReclaimed = runCatching { bookingRepo.create(body).getOrThrow() }
            .recoverCatching { createErr ->
                // Paid PI already succeeded — reclaim, then retry create so the
                // orphan skeleton upgrades with real participants / instructor.
                val piId = body.payment.transactionId?.trim().orEmpty()
                if (piId.startsWith("pi_") && !piId.contains("_secret_")) {
                    bookingRepo.reclaimPaymentIntent(piId).getOrElse { throw createErr }
                    bookingRepo.create(body).getOrThrow()
                } else {
                    throw createErr
                }
            }
        createdOrReclaimed
            .onSuccess { created ->
                val diveCenterId = body.diveCenterId
                val chatId = runCatching {
                    openCenterChat(
                        centerId = diveCenterId,
                        courseName = courseName,
                        dateStr = dateStr,
                        participantsCount = body.participants.size,
                        paymentMethod = body.payment.method,
                    )
                }.getOrNull()
                val pi = created.payment.transactionId
                val payStatus = bookingRepo.pollServerPaymentStatus(
                    bookingId = created.id,
                    paymentIntentId = pi,
                )
                clearStripeDraft()
                submitClientRequestId = null
                _state.update {
                    it.copy(
                        submitting = false,
                        submitSuccess = true,
                        confirmationSummary = BookingConfirmationSummary(
                            bookingId = created.id.orEmpty(),
                            centerId = diveCenterId,
                            centerName = st.centerName,
                            serviceName = courseName,
                            date = dateStr,
                            time = "09:00",
                            paymentMethod = body.payment.method,
                            paymentStatus = payStatus,
                            paymentIntentId = pi,
                            participantCount = body.participants.size,
                            gearSummary = null,
                            notes = notes,
                        ),
                        chatConversationId = chatId,
                    )
                }
            }
            .onFailure { e ->
                // Keep draft so Confirm retries create with the same PI (no second charge).
                val detail = authRepo.parseErrorMessage(e)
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

    fun instructorPickerOptions(): List<Pair<String, String>> {
        val st = _state.value
        val assigned = st.course?.assignedInstructorUserIds().orEmpty().toSet()
        if (assigned.isEmpty()) return emptyList()
        val fromApi = st.instructors
            .filter { assigned.contains(it.id) }
            .map { it.id to (it.name?.trim()?.takeIf { n -> n.isNotEmpty() } ?: it.id) }
        if (fromApi.isNotEmpty()) return fromApi
        return assigned.map { it to it }
    }

    fun canConfirm(): Boolean {
        val st = _state.value
        if (st.course == null || st.submitting) return false
        if (st.participants.isEmpty()) return false
        // Every seat must be an app user — no anonymous placeholders.
        if (st.participants.size != st.participantsCount) return false
        if (st.participants.any { it.friendUserId.isNullOrBlank() }) return false
        val assigned = st.course.assignedInstructorUserIds()
        // Catalog failure + multiple instructors: picker is hidden — do not confirm a silent pick.
        if (st.instructorsError != null && assigned.size > 1) return false
        if (assigned.size > 1 && st.selectedInstructorId.isNullOrBlank()) return false
        return true
    }

    fun availableFriends(): List<UserDto> {
        val st = _state.value
        val taken = st.participants.mapNotNull { it.friendUserId }.toSet()
        val meId = st.currentUserId
        return st.friends.filter { it.id != meId && it.id !in taken }
    }

    fun confirm() {
        // Atomic gate before launch — double-tap must not open two creates.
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
            // Paid PaymentSheet already succeeded — retry booking create with the same draft/PI.
            if (stripeDraftBody != null) {
                finishAfterStripeConfirm()
                return@launch
            }
            val st = _state.value
            val app = graph.application
            val course = st.course ?: run {
                _state.update { it.copy(submitting = false) }
                return@launch
            }
            val user = authRepo.cachedUser() ?: run {
                _state.update {
                    it.copy(
                        submitting = false,
                        submitError = app.getString(R.string.booking_error_not_signed_in),
                    )
                }
                return@launch
            }
            // Validate payload only — submitting is already gated above.
            val confirmReady = st.participants.isNotEmpty() &&
                st.participants.size == st.participantsCount &&
                st.participants.none { it.friendUserId.isNullOrBlank() } &&
                !(st.instructorsError != null && course.assignedInstructorUserIds().size > 1) &&
                !(course.assignedInstructorUserIds().size > 1 && st.selectedInstructorId.isNullOrBlank())
            if (!confirmReady) {
                _state.update {
                    it.copy(
                        submitting = false,
                        submitError = app.getString(R.string.course_booking_error_participants_app_users),
                    )
                }
                return@launch
            }
            val assigned = course.assignedInstructorUserIds()
            val instructorId = when {
                assigned.size > 1 -> st.selectedInstructorId?.takeIf { assigned.contains(it) }
                assigned.size == 1 -> assigned.first()
                else -> st.selectedInstructorId ?: course.instructorId
            }
            val instructorIdClean = instructorId?.trim()?.takeIf { it.isNotEmpty() }
            if (assigned.size > 1 && instructorIdClean.isNullOrBlank()) {
                _state.update {
                    it.copy(
                        submitting = false,
                        submitError = app.getString(R.string.course_booking_must_select_instructor),
                    )
                }
                return@launch
            }

            val participants = st.participants
            // DatePicker millis are UTC midnight — decode with UTC (not device TZ)
            // or western zones submit bookingDate one day early vs the tapped day.
            val localDate = MaterialDatePickerUtc.toLocalDate(st.preferredDateMillis)
            val dateStr = MaterialDatePickerUtc.formatIso(st.preferredDateMillis)
            // Course.duration is days; PI daySpan uses Android open-water semantics
            // (between start→end). End = start + days so span == days when days > 1.
            val courseDays = (course.duration ?: 1).coerceIn(1, 365)
            val dateEndStr =
                if (courseDays > 1) {
                    localDate.plusDays(courseDays.toLong()).toString()
                } else {
                    null
                }
            val notes = st.notes.trim().takeIf { it.isNotEmpty() }
            val unitQuoted = course.quotedPriceOrNull()
            val payCurrency = if (unitQuoted != null) course.quotedCurrencyOrUsd() else "USD"
            // Server model: courses.price_amount is per person × guest count.
            val guestCount = participants.size.coerceAtLeast(1)
            val payAmount = unitQuoted?.let { it * guestCount } ?: 0.0
            val requestedPay = st.paymentMethod.trim().lowercase()
            val wantsCardConfirm = requestedPay == "online" || requestedPay == "google_pay"
            val payMethod = when (requestedPay) {
                "google_pay" -> "google_pay"
                "online" -> "online"
                "on_site", "onsite" -> "on_site"
                else -> "on_site"
            }
            val priceNote = if (unitQuoted != null) {
                "client_price_estimate=${"%.2f".format(payAmount)} $payCurrency " +
                    "(${"%.2f".format(unitQuoted)} × $guestCount)\n" +
                    "price_verification=manual_by_dive_center"
            } else {
                app.getString(R.string.course_price_on_request)
            }
            val diveCenterId = course.diveCenterId?.takeIf { it.isNotBlank() } ?: centerId
            val mergedNotes = listOfNotNull(notes, priceNote).joinToString("\n")

            if (wantsCardConfirm) {
                if (unitQuoted == null || payAmount <= 0.0) {
                    _state.update {
                        it.copy(
                            submitting = false,
                            submitError = app.getString(R.string.booking_error_payment_amount),
                            paymentMethod = "on_site",
                        )
                    }
                    return@launch
                }
                val piRes = bookingRepo.createPaymentIntent(
                    diveCenterId = diveCenterId,
                    amount = payAmount,
                    currency = payCurrency,
                    courseId = course.id,
                    participantsCount = guestCount,
                    days = courseDays,
                    bookingDate = dateStr,
                    bookingDateEnd = dateEndStr,
                )
                val pi = piRes.getOrElse { e ->
                    val gearTooLong = e is BookingRepository.GearMetadataTooLongException
                    val divingTooLong =
                        e is BookingRepository.ParticipantDivingMetadataTooLongException
                    val metaTooLong = gearTooLong || divingTooLong
                    val msg =
                        when {
                            gearTooLong ->
                                app.getString(R.string.booking_error_gear_metadata_limit)
                            divingTooLong ->
                                app.getString(R.string.booking_error_diving_metadata_limit)
                            else -> authRepo.parseErrorMessage(e)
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
                val paymentIntentId = pi.paymentIntentId?.takeIf { it.startsWith("pi_") && !it.contains("_secret_") }
                if (clientSecret == null || publishableKey == null || paymentIntentId == null) {
                    _state.update {
                        it.copy(
                            submitting = false,
                            submitError = app.getString(R.string.booking_error_payment_setup),
                        )
                    }
                    return@launch
                }
                stripeDraftBody = BookingCreateDto(
                    clientRequestId = nextSubmitClientRequestId(),
                    diveCenterId = diveCenterId,
                    serviceId = course.id,
                    diveSiteId = null,
                    instructorId = instructorIdClean,
                    date = dateStr,
                    dateEnd = dateEndStr,
                    startTime = "09:00",
                    participants = participants,
                    gearRental = null,
                    payment = BookingPaymentDto(
                        method = payMethod,
                        amount = payAmount,
                        currency = payCurrency,
                        status = "pending",
                        transactionId = paymentIntentId,
                    ),
                    status = "pending",
                    notes = mergedNotes,
                    participantsCount = participants.size,
                    requestMode = "manual_approval",
                )
                stripeDraftCourseName = course.name
                stripeDraftDateStr = dateStr
                stripeDraftNotes = notes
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

            // Omit id/userId/createdAt/updatedAt — production ValidationPipe
            // forbidNonWhitelisted rejects them (HTTP 400).
            val body = BookingCreateDto(
                clientRequestId = nextSubmitClientRequestId(),
                diveCenterId = diveCenterId,
                serviceId = course.id,
                diveSiteId = null,
                instructorId = instructorIdClean,
                date = dateStr,
                dateEnd = dateEndStr,
                startTime = "09:00",
                participants = participants,
                gearRental = null,
                payment = BookingPaymentDto(
                    method = "on_site",
                    amount = payAmount,
                    currency = payCurrency,
                    status = "pending",
                ),
                status = "pending",
                notes = mergedNotes,
                participantsCount = participants.size,
                requestMode = "manual_approval",
            )
            runCatching { bookingRepo.create(body).getOrThrow() }
                .onSuccess { created ->
                    submitClientRequestId = null
                    val chatId = runCatching {
                        openCenterChat(
                            centerId = diveCenterId,
                            courseName = course.name,
                            dateStr = dateStr,
                            participantsCount = participants.size,
                            paymentMethod = "on_site",
                        )
                    }.getOrNull()
                    _state.update {
                        it.copy(
                            submitting = false,
                            submitSuccess = true,
                            confirmationSummary = BookingConfirmationSummary(
                                bookingId = created.id.orEmpty(),
                                centerId = diveCenterId,
                                centerName = st.centerName,
                                serviceName = course.name,
                                date = dateStr,
                                time = "09:00",
                                paymentMethod = "on_site",
                                participantCount = participants.size,
                                gearSummary = null,
                                notes = notes,
                            ),
                            chatConversationId = chatId,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            submitting = false,
                            submitError = authRepo.parseErrorMessage(e),
                        )
                    }
                }
        }
    }

    private suspend fun openCenterChat(
        centerId: String,
        courseName: String,
        dateStr: String,
        participantsCount: Int,
        paymentMethod: String,
    ): String? {
        val conv = graph.chatApi().openConversation(
            OpenConversationRequest(peerType = "dive_center", peerId = centerId),
        )
        val intro = graph.application.getString(
            R.string.course_request_chat,
            courseName,
            dateStr,
            participantsCount,
            paymentMethod,
        )
        graph.chatApi().sendMessage(
            SendMessageRequest(conversationId = conv.id, content = intro),
        )
        return conv.id
    }

    companion object {
        fun isPrivateRelay(email: String?): Boolean {
            val e = email?.trim()?.lowercase().orEmpty()
            return e.endsWith("@privaterelay.appleid.com")
        }

        fun factory(
            graph: AppGraph,
            centerId: String,
            courseId: String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CourseBookingViewModel(graph, centerId, courseId) as T
            }
        }
    }
}

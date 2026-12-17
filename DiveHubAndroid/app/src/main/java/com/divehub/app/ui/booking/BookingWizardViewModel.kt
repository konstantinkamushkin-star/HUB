package com.divehub.app.ui.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.util.userFacingErrorMessage
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.BookingRepository
import com.divehub.app.data.repository.TripsRepository
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.remote.dto.BookingCreateDto
import com.divehub.app.data.remote.dto.BookingEquipmentRentalRequestDto
import com.divehub.app.data.remote.dto.BookingInstructorPreferencesDto
import com.divehub.app.data.remote.dto.BookingGearOption
import com.divehub.app.data.remote.dto.BookingGearRentalDto
import com.divehub.app.data.remote.dto.BookingParticipantDto
import com.divehub.app.data.remote.dto.BookingPaymentDto
import com.divehub.app.data.remote.dto.DiveCenterInstructorDto
import com.divehub.app.data.remote.dto.OpenConversationRequest
import com.divehub.app.data.remote.dto.SendMessageRequest
import com.divehub.app.data.remote.dto.BookingServiceOption
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.data.remote.dto.toBookingGearOption
import com.divehub.app.data.remote.dto.toBookingServiceOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.max

enum class BookingWizardType(val apiValue: String) {
    OPEN_WATER("open_water"),
    POOL("pool"),
}

data class BookingConfirmationSummary(
    val bookingId: String,
    val centerId: String,
    val centerName: String,
    val serviceName: String,
    val date: String,
    val time: String,
    /** API values: `online`, `on_site`, `google_pay` (iOS also uses `apple_pay`). */
    val paymentMethod: String,
    /** Server payment status — clients may poll webhook; never invent `paid`. */
    val paymentStatus: String = "pending",
    val paymentIntentId: String? = null,
    val participantCount: Int,
    val gearSummary: String?,
    val notes: String?,
)

data class BookingWizardUiState(
    val bookingType: BookingWizardType = BookingWizardType.OPEN_WATER,
    val step: Int = 0,
    val totalSteps: Int = 5,
    val centers: List<ExploreDiveSite> = emptyList(),
    val sites: List<ExploreDiveSite> = emptyList(),
    val centersLoading: Boolean = false,
    val sitesLoading: Boolean = false,
    val centersError: String? = null,
    val sitesError: String? = null,
    val servicesLoading: Boolean = false,
    val servicesError: String? = null,
    val selectedCenterId: String? = null,
    val selectedServiceId: String? = null,
    val selectedDateMillis: Long? = null,
    val selectedEndDateMillis: Long? = null,
    val selectedTime: String = "09:00",
    val poolTime: String = "10:00",
    val selectedInstructorId: String? = null,
    val selectedDiveSiteId: String? = null,
    val services: List<BookingServiceOption> = emptyList(),
    val gearCatalog: List<BookingGearOption> = emptyList(),
    val gearLoading: Boolean = false,
    val gearError: String? = null,
    val instructors: List<DiveCenterInstructorDto> = emptyList(),
    val instructorsLoading: Boolean = false,
    val instructorsError: String? = null,
    val selectedGearIds: Set<String> = emptySet(),
    val participants: List<BookingParticipantDto> = emptyList(),
    /** `online` | `on_site` | `google_pay` — aligned with backend / iOS `Booking.Payment.method`. */
    val paymentMethod: String = "on_site",
    val submitLoading: Boolean = false,
    val submitError: String? = null,
    val submitSuccess: Boolean = false,
    val confirmationSummary: BookingConfirmationSummary? = null,
    /** Conversation opened after booking — iOS post-booking chat sheet. */
    val chatConversationId: String? = null,
    /** Set when card/wallet flow needs PaymentSheet; cleared after present. */
    val pendingStripeConfirm: PendingStripeConfirm? = null,
    val participantDraftName: String = "",
    val participantDraftEmail: String = "",
    /** Optional message for the dive center (iOS booking / `CourseBookingView` notes). */
    val notes: String = "",
    val participantsCount: Int = 1,
    val preferredInstructorLanguage: String = "",
    val instructorNotes: String = "",
    val poolPreferences: String = "",
    val needsPrivateInstructor: Boolean = false,
    val needsEquipmentRental: Boolean = false,
    /** Set when opening the wizard from a dive center course sheet (iOS `CourseBookingView`). */
    val courseContextSummary: String? = null,
)

class BookingWizardViewModel(
    private val graph: AppGraph,
    centerPref: String?,
    sitePref: String?,
    instructorPref: String?,
    coursePref: String?,
) : ViewModel() {

    private val exploreRepo = ExploreRepository(graph)
    private val bookingRepo = BookingRepository(graph)
    private val authRepo = AuthRepository(graph)
    private val tripsRepo = TripsRepository(graph)

    /** Draft booking body awaiting PaymentSheet Completed (not yet POSTed). */
    private var stripeDraftBody: BookingCreateDto? = null
    private var stripeDraftCenterName: String? = null
    private var stripeDraftServiceName: String? = null
    private var stripeDraftGearSummary: String? = null
    private var stripeDraftNeedsRental: Boolean = false
    private var stripeDraftInstructorLang: String = ""
    /** Stable across retries for the current submit session. */
    private var submitClientRequestId: String? = null

    private fun nextSubmitClientRequestId(): String =
        submitClientRequestId ?: UUID.randomUUID().toString().also { submitClientRequestId = it }

    private val courseIdPref: String? =
        coursePref?.takeIf { it.isNotBlank() && it != "-" }

    private val _state = MutableStateFlow(
        BookingWizardUiState(
            selectedCenterId = centerPref?.takeIf { it.isNotBlank() && it != "-" },
            selectedDiveSiteId = sitePref?.takeIf { it.isNotBlank() && it != "-" },
            selectedInstructorId = instructorPref?.takeIf { it.isNotBlank() && it != "-" },
        ),
    )
    val state: StateFlow<BookingWizardUiState> = _state.asStateFlow()

    init {
        refreshCenters()
        refreshSites()
        val cid = centerPref?.takeIf { it.isNotBlank() && it != "-" }
        if (!cid.isNullOrBlank()) {
            loadServicesForCenter(cid)
            loadGearForCenter(cid)
            loadInstructorsForCenter(cid)
        }
    }

    /** Merge selected dive center course into the service list and pre-select it (runs after catalog load). */
    private fun mergeCourseServiceIfNeeded() {
        val courseId = courseIdPref ?: return
        val centerId = _state.value.selectedCenterId ?: return
        viewModelScope.launch {
            val coursesResult = runCatching { tripsRepo.listCoursesForCenter(centerId) }
            val courses = coursesResult.getOrElse { emptyList() }
            val match = courses.find { it.id == courseId }
            if (match == null) {
                // Prefer-course entry: never look like a successful empty catalog when the fetch failed
                // or the course id is missing from a successful response.
                val fetchErr = coursesResult.exceptionOrNull()?.let {
                    graph.application.userFacingErrorMessage(it)
                }
                _state.update { st ->
                    if (st.selectedServiceId == courseId || st.courseContextSummary != null) st
                    else {
                        st.copy(
                            servicesError = fetchErr
                                ?: st.servicesError
                                ?: graph.application.getString(R.string.course_booking_error_load),
                        )
                    }
                }
                return@launch
            }
            val levelLine = match.level?.trim()?.takeIf { it.isNotBlank() }
            val summary = listOfNotNull(match.name, levelLine).joinToString(" · ")
            val quoted = match.quotedPriceOrNull()
            val daysLine = match.duration?.takeIf { it > 0 }?.let { "$it d" }
            val row = BookingServiceOption(
                id = match.id,
                name = match.name,
                priceAmount = quoted ?: 0.0,
                currency = if (quoted != null) match.quotedCurrencyOrUsd() else "USD",
                durationMin = 0,
                subtitleExtra = listOfNotNull(levelLine, daysLine).joinToString(" · ").ifBlank { null },
            )
            _state.update { st ->
                val merged = st.services.filter { it.id != row.id } + row
                st.copy(
                    services = merged,
                    selectedServiceId = row.id,
                    courseContextSummary = summary,
                    servicesError = null,
                )
            }
        }
    }

    fun retryLoadServices() {
        val id = _state.value.selectedCenterId ?: return
        loadServicesForCenter(id)
    }

    private fun loadServicesForCenter(centerId: String) {
        viewModelScope.launch {
            _state.update { it.copy(servicesLoading = true, servicesError = null) }
            val result = runCatching {
                graph.centerServicesApi().listByCenter(centerId).map { it.toBookingServiceOption() }
            }
            result.fold(
                onSuccess = { list ->
                    _state.update { it.copy(services = list, servicesLoading = false, servicesError = null) }
                    mergeCourseServiceIfNeeded()
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(
                            services = emptyList(),
                            servicesLoading = false,
                            servicesError = graph.application.userFacingErrorMessage(e),
                        )
                    }
                    mergeCourseServiceIfNeeded()
                },
            )
        }
    }

    fun refreshCenters() {
        viewModelScope.launch {
            _state.update { it.copy(centersLoading = true, centersError = null) }
            runCatching { exploreRepo.getDiveCenters(limit = 120) }
                .onSuccess { list ->
                    _state.update { it.copy(centers = list, centersLoading = false, centersError = null) }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            centers = emptyList(),
                            centersLoading = false,
                            centersError = graph.application.userFacingErrorMessage(e),
                        )
                    }
                }
        }
    }

    fun refreshSites() {
        viewModelScope.launch {
            _state.update { it.copy(sitesLoading = true, sitesError = null) }
            val lang = graph.tokenStore.getAppLanguageTag().ifBlank { "en" }
            runCatching { exploreRepo.getDiveSites(language = lang, limit = 200) }
                .onSuccess { list ->
                    _state.update { it.copy(sites = list, sitesLoading = false, sitesError = null) }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            sites = emptyList(),
                            sitesLoading = false,
                            sitesError = graph.application.userFacingErrorMessage(e),
                        )
                    }
                }
        }
    }

    fun setStep(s: Int) {
        _state.update { it.copy(step = s.coerceIn(0, it.totalSteps - 1)) }
    }

    fun next() {
        _state.update { it.copy(step = (it.step + 1).coerceAtMost(it.totalSteps - 1)) }
    }

    fun back() {
        _state.update { it.copy(step = (it.step - 1).coerceAtLeast(0)) }
    }

    fun selectCenter(id: String?) {
        _state.update {
            it.copy(
                selectedCenterId = id,
                selectedServiceId = null,
                selectedGearIds = emptySet(),
                selectedInstructorId = null,
                services = emptyList(),
                servicesError = null,
                gearCatalog = emptyList(),
                gearError = null,
                instructors = emptyList(),
                instructorsError = null,
            )
        }
        id?.takeIf { it.isNotBlank() }?.let {
            loadServicesForCenter(it)
            loadGearForCenter(it)
            loadInstructorsForCenter(it)
        }
    }

    fun retryLoadGear() {
        val id = _state.value.selectedCenterId ?: return
        loadGearForCenter(id)
    }

    fun retryLoadInstructors() {
        val id = _state.value.selectedCenterId ?: return
        loadInstructorsForCenter(id)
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
                            selectedGearIds = it.selectedGearIds.filter { id -> list.any { g -> g.id == id } }.toSet(),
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

    private fun loadInstructorsForCenter(centerId: String) {
        viewModelScope.launch {
            _state.update { it.copy(instructorsLoading = true, instructorsError = null) }
            runCatching { exploreRepo.listDiveCenterInstructors(centerId) }
                .onSuccess { list ->
                    _state.update {
                        it.copy(
                            instructors = list,
                            instructorsLoading = false,
                            instructorsError = null,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            instructors = emptyList(),
                            instructorsLoading = false,
                            instructorsError = graph.application.userFacingErrorMessage(e),
                        )
                    }
                }
        }
    }

    fun selectService(id: String?) {
        _state.update { it.copy(selectedServiceId = id) }
    }

    fun setBookingType(type: BookingWizardType) {
        _state.update { it.copy(bookingType = type) }
    }

    fun setDateMillis(ms: Long?) {
        _state.update {
            val end = it.selectedEndDateMillis ?: ms?.let { start ->
                start + 3L * 24 * 60 * 60 * 1000
            }
            it.copy(selectedDateMillis = ms, selectedEndDateMillis = end)
        }
    }

    fun setEndDateMillis(ms: Long?) {
        _state.update { it.copy(selectedEndDateMillis = ms) }
    }

    fun setTime(t: String) {
        _state.update { it.copy(selectedTime = t) }
    }

    fun setPoolTime(t: String) {
        _state.update { it.copy(poolTime = t) }
    }

    fun selectInstructor(id: String?) {
        _state.update { it.copy(selectedInstructorId = id) }
    }

    fun selectDiveSite(id: String?) {
        _state.update { it.copy(selectedDiveSiteId = id) }
    }

    fun toggleGear(id: String) {
        _state.update {
            val next = it.selectedGearIds.toMutableSet()
            if (!next.add(id)) next.remove(id)
            // Selecting gear SKUs implies rental — keep own-gear discount honest.
            it.copy(
                selectedGearIds = next,
                needsEquipmentRental = if (next.isNotEmpty()) true else it.needsEquipmentRental,
            )
        }
    }

    fun setParticipantDraft(name: String, email: String) {
        _state.update { it.copy(participantDraftName = name, participantDraftEmail = email) }
    }

    fun addParticipant() {
        _state.update { st ->
            val name = st.participantDraftName.trim()
            if (name.isEmpty()) return@update st
            val email = st.participantDraftEmail.trim().takeIf { it.isNotBlank() }
            val p = BookingParticipantDto(
                id = UUID.randomUUID().toString(),
                name = name,
                email = email,
                phoneNumber = null,
                certificationLevel = null,
                isFriend = false,
                friendUserId = null,
            )
            st.copy(
                participants = st.participants + p,
                participantDraftName = "",
                participantDraftEmail = "",
            )
        }
    }

    fun removeParticipant(id: String) {
        _state.update { it.copy(participants = it.participants.filter { p -> p.id != id }) }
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

    fun setParticipantsCount(count: Int) {
        _state.update { it.copy(participantsCount = count.coerceIn(1, 20)) }
    }

    fun setPreferredInstructorLanguage(lang: String) {
        _state.update { it.copy(preferredInstructorLanguage = lang) }
    }

    fun setInstructorNotes(text: String) {
        _state.update { it.copy(instructorNotes = text) }
    }

    fun setNeedsEquipmentRental(needs: Boolean) {
        _state.update { it.copy(needsEquipmentRental = needs) }
    }

    fun setPoolPreferences(text: String) {
        _state.update { it.copy(poolPreferences = text) }
    }

    fun setNeedsPrivateInstructor(needs: Boolean) {
        _state.update { it.copy(needsPrivateInstructor = needs) }
    }

    fun canProceed(): Boolean {
        val s = _state.value
        return when (s.step) {
            0 -> {
                if (s.selectedCenterId.isNullOrBlank()) return false
                if (s.services.isEmpty() && !s.servicesLoading) return true
                !s.selectedServiceId.isNullOrBlank()
            }
            1 -> {
                if (s.participantsCount <= 0) return false
                when (s.bookingType) {
                    BookingWizardType.OPEN_WATER -> {
                        val start = s.selectedDateMillis ?: return false
                        val end = s.selectedEndDateMillis ?: return false
                        end >= start
                    }
                    BookingWizardType.POOL -> s.selectedDateMillis != null && s.poolTime.isNotBlank()
                }
            }
            2, 3, 4 -> true
            else -> true
        }
    }

    /**
     * iOS `BookingWizardViewModel.estimatedTotalAmount` parity — applies pricingUnit,
     * discounts, and surcharges. `null` = on-request (never invent $0 as a real quote).
     */
    fun estimatedServiceAmount(st: BookingWizardUiState = _state.value): Double? {
        val service = st.services.find { it.id == st.selectedServiceId } ?: return null
        val base = service.priceAmount
        if (base <= 0.0) return null
        val unit = service.pricingUnit.trim().lowercase()
        val days = daySpan(st.selectedDateMillis, st.selectedEndDateMillis)
        var total = when (unit) {
            "per_person", "per_dive" -> base * st.participantsCount.toDouble()
            "per_day" -> base * days.toDouble()
            "per_group" -> base
            else -> base
        }
        if (!st.needsEquipmentRental) {
            service.ownGearDiscountPercent?.takeIf { it > 0.0 }?.let { pct ->
                total -= total * (pct / 100.0)
            }
        }
        val threshold = service.groupDiscountThreshold
        val groupPct = service.groupDiscountPercent
        if (threshold != null && groupPct != null &&
            st.participantsCount >= threshold && groupPct > 0.0
        ) {
            total -= total * (groupPct / 100.0)
        }
        val type = service.serviceType?.trim()?.lowercase().orEmpty()
        val perGuestUnit = unit == "per_person" || unit == "per_dive"
        val surchargeMult = if (perGuestUnit) st.participantsCount.toDouble() else 1.0
        if (type == "night_dive" || type == "nightdive" || type.contains("night")) {
            service.nightDiveSurchargeAmount?.takeIf { it > 0.0 }?.let { total += it * surchargeMult }
        }
        if (st.needsPrivateInstructor) {
            service.privateInstructorSurchargeAmount?.takeIf { it > 0.0 }?.let {
                total += it * surchargeMult
            }
        }
        return max(0.0, total)
    }

    private fun daySpan(startMillis: Long?, endMillis: Long?): Int {
        if (startMillis == null) return 1
        val end = endMillis ?: startMillis
        val startDay = Instant.ofEpochMilli(startMillis).atZone(ZoneOffset.UTC).toLocalDate()
        val endDay = Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate()
        return max(1, ChronoUnit.DAYS.between(startDay, endDay).toInt())
    }

    fun clearSubmitError() {
        _state.update { it.copy(submitError = null) }
    }

    fun acknowledgeSubmitSuccess() {
        _state.update { it.copy(submitSuccess = false, confirmationSummary = null, chatConversationId = null) }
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
                    submitLoading = false,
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
                        submitLoading = false,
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
                        submitLoading = false,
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
        stripeDraftCenterName = null
        stripeDraftServiceName = null
        stripeDraftGearSummary = null
        stripeDraftNeedsRental = false
        stripeDraftInstructorLang = ""
    }

    private suspend fun finishAfterStripeConfirm() {
        val body = stripeDraftBody
        val st = _state.value
        if (body == null) {
            _state.update {
                it.copy(
                    submitLoading = false,
                    submitError = graph.application.getString(R.string.booking_error_payment_setup),
                )
            }
            return
        }
        val created = runCatching { bookingRepo.create(body).getOrThrow() }
            .recoverCatching { createErr ->
                // Paid PI already succeeded — reclaim, then retry create so the
                // orphan skeleton upgrades with real participants / gear / instructor.
                val piId = body.payment.transactionId?.trim().orEmpty()
                if (piId.startsWith("pi_") && !piId.contains("_secret_")) {
                    bookingRepo.reclaimPaymentIntent(piId).getOrElse { throw createErr }
                    bookingRepo.create(body).getOrThrow()
                } else {
                    throw createErr
                }
            }
            .getOrElse { err ->
                // Keep stripeDraftBody so Confirm can retry create with the same PI (no second charge).
                val detail = graph.application.userFacingErrorMessage(err)
                _state.update {
                    it.copy(
                        submitLoading = false,
                        submitError = graph.application.getString(
                            R.string.booking_error_paid_create_failed,
                            detail,
                        ),
                    )
                }
                return
            }
        val centerName = stripeDraftCenterName
            ?: st.centers.find { it.id == created.diveCenterId }?.name
            ?: created.diveCenterId
        val serviceName = stripeDraftServiceName
            ?: st.services.find { it.id == created.serviceId }?.name
            ?: created.serviceId
        val payMethod = created.payment.method
        val pi = created.payment.transactionId
        val payStatus = bookingRepo.pollServerPaymentStatus(
            bookingId = created.id,
            paymentIntentId = pi,
        )
        val summary = BookingConfirmationSummary(
            bookingId = created.id.orEmpty(),
            centerId = created.diveCenterId,
            centerName = centerName,
            serviceName = serviceName,
            date = created.date,
            time = created.startTime,
            paymentMethod = payMethod,
            paymentStatus = payStatus,
            paymentIntentId = pi,
            participantCount = created.participantsCount
                ?: created.participants.size,
            gearSummary = stripeDraftGearSummary,
            notes = created.notes?.trim()?.takeIf { it.isNotEmpty() },
        )
        val chatId = openBookingConversation(
            centerId = created.diveCenterId,
            serviceName = serviceName,
            date = created.date,
            time = created.startTime,
            participantCount = created.participantsCount
                ?: created.participants.size,
            paymentMethod = payMethod,
            needsEquipmentRental = stripeDraftNeedsRental,
            instructorLanguage = stripeDraftInstructorLang,
            bookingType = st.bookingType,
            poolComment = st.poolPreferences,
        )
        clearStripeDraft()
        submitClientRequestId = null
        _state.update {
            it.copy(
                submitLoading = false,
                submitSuccess = true,
                confirmationSummary = summary,
                chatConversationId = chatId,
            )
        }
    }

    fun submit() {
        var accepted = false
        _state.update { cur ->
            if (cur.submitLoading) cur
            else {
                accepted = true
                cur.copy(submitLoading = true, submitError = null)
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
            val user = authRepo.cachedUser() ?: run {
                _state.update {
                    it.copy(
                        submitLoading = false,
                        submitError = app.getString(R.string.booking_error_not_signed_in),
                    )
                }
                return@launch
            }
            val centerId = st.selectedCenterId ?: run {
                _state.update {
                    it.copy(
                        submitLoading = false,
                        submitError = app.getString(R.string.booking_error_select_center),
                    )
                }
                return@launch
            }
            val serviceId = st.selectedServiceId?.takeIf { it.isNotBlank() }
                ?: when (st.bookingType) {
                    BookingWizardType.OPEN_WATER -> "open_water_request"
                    BookingWizardType.POOL -> "pool_session_request"
                }
            val dateMs = st.selectedDateMillis ?: run {
                _state.update {
                    it.copy(
                        submitLoading = false,
                        submitError = app.getString(R.string.booking_error_select_date),
                    )
                }
                return@launch
            }
            val zone = ZoneOffset.UTC
            val dateStr = Instant.ofEpochMilli(dateMs).atZone(zone).toLocalDate()
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
            val dateEndStr = st.selectedEndDateMillis?.let { endMs ->
                Instant.ofEpochMilli(endMs).atZone(zone).toLocalDate()
                    .format(DateTimeFormatter.ISO_LOCAL_DATE)
            }
            val startTime = when (st.bookingType) {
                BookingWizardType.OPEN_WATER -> st.selectedTime.ifBlank { "09:00" }
                BookingWizardType.POOL -> st.poolTime.ifBlank { "10:00" }
            }
            val sessionId = if (st.bookingType == BookingWizardType.POOL) {
                "$dateStr-$startTime"
            } else {
                null
            }
            val nowIso = DateTimeFormatter.ISO_INSTANT.format(Instant.now())
            val selectedService = st.services.find { it.id == serviceId }
            val selectedGearOptions = st.gearCatalog.filter { st.selectedGearIds.contains(it.id) }
            val gear = selectedGearOptions.map { g ->
                BookingGearRentalDto(
                    id = UUID.randomUUID().toString(),
                    gearItemId = g.id,
                    gearName = g.name,
                    size = g.size,
                    quantity = 1,
                    // Null/≤0 gear rate is on-request — never invent a positive card line.
                    price = g.price?.takeIf { it > 0.0 } ?: 0.0,
                )
            }
            // Match iOS: multiply by pricingUnit / apply surcharges — never flat unit × ignore guests.
            val serviceQuoted = estimatedServiceAmount(st) ?: 0.0
            val selectedGearPriced = selectedGearOptions.mapNotNull { g ->
                g.price?.takeIf { it > 0.0 }?.let { g.id to it }
            }
            val gearHasOnRequest = selectedGearOptions.any { it.price == null || it.price <= 0.0 }
            val gearTotal = selectedGearPriced.sumOf { it.second }
            val gearItemIds = selectedGearPriced.map { it.first }
            // Card must include priced gear SKUs; refuse when rental is on-request / unscoped.
            val rentalBlocksCard =
                (st.needsEquipmentRental && gearItemIds.isEmpty()) || gearHasOnRequest
            val payAmount = serviceQuoted + gearTotal
            val payCurrency = selectedService?.currency?.trim()?.takeIf { it.isNotEmpty() } ?: "USD"
            val requestedPay = st.paymentMethod.trim().lowercase()
            val wantsCardConfirm =
                (requestedPay == "online" || requestedPay == "google_pay") && !rentalBlocksCard
            val payMethod = when {
                rentalBlocksCard && (requestedPay == "online" || requestedPay == "google_pay") ->
                    "on_site"
                requestedPay == "google_pay" -> "google_pay"
                requestedPay == "online" -> "online"
                requestedPay == "on_site" || requestedPay == "onsite" -> "on_site"
                else -> "on_site"
            }
            var participants = st.participants
            while (participants.size < st.participantsCount) {
                val idx = participants.size + 1
                participants = participants + BookingParticipantDto(
                    id = UUID.randomUUID().toString(),
                    name = graph.application.getString(R.string.booking_participant_number, idx),
                    email = null,
                    phoneNumber = null,
                    certificationLevel = null,
                    isFriend = false,
                    friendUserId = null,
                )
            }
            if (participants.size > st.participantsCount) {
                participants = participants.take(st.participantsCount)
            }
            if (participants.isEmpty()) {
                participants = listOf(
                    BookingParticipantDto(
                        id = UUID.randomUUID().toString(),
                        name = user.displayName(),
                        email = user.email,
                        phoneNumber = user.phone,
                        certificationLevel = user.certificationLevel,
                        isFriend = false,
                        friendUserId = null,
                    ),
                )
            }
            val mergedNotes = buildBookingNotes(st)
            val gearList = if (st.needsEquipmentRental) {
                gear.takeIf { it.isNotEmpty() } ?: listOf(
                    BookingGearRentalDto(
                        id = UUID.randomUUID().toString(),
                        gearItemId = "rental-request",
                        gearName = graph.application.getString(R.string.gear_rental_requested),
                        size = "TBD",
                        quantity = st.participantsCount,
                        price = 0.0,
                    ),
                )
            } else {
                gear.takeIf { it.isNotEmpty() }
            }
            val instructorPrefs = if (st.bookingType == BookingWizardType.OPEN_WATER) {
                BookingInstructorPreferencesDto(
                    language = st.preferredInstructorLanguage.trim().takeIf { it.isNotEmpty() },
                    notes = st.instructorNotes.trim().takeIf { it.isNotEmpty() },
                    privateInstructor = if (st.needsPrivateInstructor) true else null,
                ).takeIf {
                    it.language != null || it.notes != null || it.privateInstructor == true
                }
            } else {
                null
            }
            // Always bind rental required when requested (open water + pool) for server quote honesty.
            val equipmentRental = if (st.needsEquipmentRental) {
                BookingEquipmentRentalRequestDto(required = true)
            } else {
                null
            }
            val gearSummary = st.gearCatalog
                .filter { g -> st.selectedGearIds.contains(g.id) }
                .joinToString(", ") { it.name }
                .takeIf { it.isNotBlank() }
            val centerName = st.centers.find { it.id == centerId }?.name ?: centerId
            val serviceName = st.services.find { it.id == serviceId }?.name ?: serviceId

            if (requestedPay == "online" || requestedPay == "google_pay") {
                if (rentalBlocksCard) {
                    _state.update {
                        it.copy(
                            submitLoading = false,
                            submitError = app.getString(R.string.booking_error_payment_amount),
                            paymentMethod = "on_site",
                        )
                    }
                    return@launch
                }
            }
            if (wantsCardConfirm) {
                // Never charge card when the service itself is on-request.
                // Priced gear SKUs are included in the PI; unpriced rental refuses card.
                if (serviceQuoted <= 0.0 || payAmount <= 0.0) {
                    _state.update {
                        it.copy(
                            submitLoading = false,
                            submitError = app.getString(R.string.booking_error_payment_amount),
                            paymentMethod = "on_site",
                        )
                    }
                    return@launch
                }
                // Stripe metadata values max 500 chars — fail before PI create (server also rejects).
                val gearCsvLen = gearItemIds.joinToString(",").length
                if (gearCsvLen > 500) {
                    _state.update {
                        it.copy(
                            submitLoading = false,
                            submitError = app.getString(R.string.booking_error_gear_metadata_limit),
                            paymentMethod = "on_site",
                        )
                    }
                    return@launch
                }
                val piRes = bookingRepo.createPaymentIntent(
                    diveCenterId = centerId,
                    amount = payAmount,
                    currency = payCurrency,
                    serviceId = serviceId,
                    participantsCount = st.participantsCount,
                    days = daySpan(st.selectedDateMillis, st.selectedEndDateMillis),
                    bookingDate = dateStr,
                    bookingDateEnd = dateEndStr,
                    needsEquipmentRental = st.needsEquipmentRental,
                    needsPrivateInstructor = st.needsPrivateInstructor,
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
                                app.getString(R.string.booking_error_gear_metadata_limit)
                            divingTooLong ->
                                app.getString(R.string.booking_error_diving_metadata_limit)
                            else -> graph.application.userFacingErrorMessage(e)
                        }
                    _state.update {
                        it.copy(
                            submitLoading = false,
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
                            submitLoading = false,
                            submitError = app.getString(R.string.booking_error_payment_setup),
                        )
                    }
                    return@launch
                }
                val body = BookingCreateDto(
                    clientRequestId = nextSubmitClientRequestId(),
                    diveCenterId = centerId,
                    serviceId = serviceId,
                    diveSiteId = if (st.bookingType == BookingWizardType.OPEN_WATER) st.selectedDiveSiteId else null,
                    instructorId = if (st.bookingType == BookingWizardType.OPEN_WATER) {
                        st.selectedInstructorId?.trim()?.takeIf { it.isNotEmpty() }
                    } else {
                        null
                    },
                    date = dateStr,
                    startTime = startTime,
                    participants = participants,
                    gearRental = gearList,
                    payment = BookingPaymentDto(
                        method = payMethod,
                        amount = payAmount,
                        currency = payCurrency,
                        // Paid only via Stripe webhook after confirm — never claim paid here.
                        status = "pending",
                        transactionId = paymentIntentId,
                        paidAt = null,
                    ),
                    status = "pending",
                    notes = mergedNotes,
                    bookingType = st.bookingType.apiValue,
                    requestMode = "manual_approval",
                    dateEnd = if (st.bookingType == BookingWizardType.OPEN_WATER) dateEndStr else null,
                    sessionId = sessionId,
                    participantsCount = st.participantsCount,
                    instructorPreferences = instructorPrefs,
                    equipmentRental = equipmentRental,
                )
                stripeDraftBody = body
                stripeDraftCenterName = centerName
                stripeDraftServiceName = serviceName
                stripeDraftGearSummary = gearSummary
                stripeDraftNeedsRental = st.needsEquipmentRental
                stripeDraftInstructorLang = st.preferredInstructorLanguage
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

            val body = BookingCreateDto(
                clientRequestId = nextSubmitClientRequestId(),
                diveCenterId = centerId,
                serviceId = serviceId,
                diveSiteId = if (st.bookingType == BookingWizardType.OPEN_WATER) st.selectedDiveSiteId else null,
                instructorId = if (st.bookingType == BookingWizardType.OPEN_WATER) {
                    st.selectedInstructorId?.trim()?.takeIf { it.isNotEmpty() }
                } else {
                    null
                },
                date = dateStr,
                startTime = startTime,
                participants = participants,
                gearRental = gearList,
                payment = BookingPaymentDto(
                    method = "on_site",
                    amount = payAmount,
                    currency = payCurrency,
                    status = "pending",
                    transactionId = null,
                    paidAt = null,
                ),
                status = "pending",
                notes = mergedNotes,
                bookingType = st.bookingType.apiValue,
                requestMode = "manual_approval",
                dateEnd = if (st.bookingType == BookingWizardType.OPEN_WATER) dateEndStr else null,
                sessionId = sessionId,
                participantsCount = st.participantsCount,
                instructorPreferences = instructorPrefs,
                equipmentRental = equipmentRental,
            )
            val res = bookingRepo.create(body)
            res.onSuccess { created ->
                submitClientRequestId = null
                val summary = BookingConfirmationSummary(
                    bookingId = created.id.orEmpty(),
                    centerId = created.diveCenterId,
                    centerName = centerName,
                    serviceName = serviceName,
                    date = created.date,
                    time = created.startTime,
                    paymentMethod = "on_site",
                    participantCount = created.participants.size,
                    gearSummary = gearSummary,
                    notes = created.notes?.trim()?.takeIf { it.isNotEmpty() },
                )
                val chatId = openBookingConversation(
                    centerId = centerId,
                    serviceName = serviceName,
                    date = created.date,
                    time = created.startTime,
                    participantCount = created.participants.size,
                    paymentMethod = "on_site",
                    needsEquipmentRental = st.needsEquipmentRental,
                    instructorLanguage = st.preferredInstructorLanguage,
                    bookingType = st.bookingType,
                    poolComment = st.poolPreferences,
                )
                _state.update {
                    it.copy(
                        submitLoading = false,
                        submitSuccess = true,
                        confirmationSummary = summary,
                        chatConversationId = chatId,
                    )
                }
            }.onFailure { e ->
                _state.update {
                    it.copy(
                        submitLoading = false,
                        submitError = graph.application.userFacingErrorMessage(e),
                    )
                }
            }
        }
    }

    private fun buildBookingNotes(st: BookingWizardUiState): String? {
        val lines = mutableListOf<String>()
        st.notes.trim().takeIf { it.isNotEmpty() }?.let { lines += it }
        if (st.bookingType == BookingWizardType.POOL) {
            st.poolPreferences.trim().takeIf { it.isNotEmpty() }?.let {
                lines += graph.application.getString(R.string.booking_note_pool, it)
            }
        }
        return lines.joinToString("\n").takeIf { it.isNotBlank() }
    }

    private suspend fun openBookingConversation(
        centerId: String,
        serviceName: String,
        date: String,
        time: String,
        participantCount: Int,
        paymentMethod: String,
        needsEquipmentRental: Boolean,
        instructorLanguage: String,
        bookingType: BookingWizardType,
        poolComment: String,
    ): String? = runCatching {
        val conv = graph.chatApi().openConversation(
            OpenConversationRequest(peerType = "dive_center", peerId = centerId),
        )
        val app = graph.application
        val rental = app.getString(
            if (needsEquipmentRental) R.string.booking_rental_yes else R.string.booking_rental_no,
        )
        val intro = if (bookingType == BookingWizardType.POOL) {
            app.getString(
                R.string.booking_intro_pool,
                serviceName,
                date,
                time,
                participantCount,
                rental,
                poolComment.trim().ifBlank { app.getString(R.string.booking_lang_unknown) },
                paymentMethod,
            )
        } else {
            val langLine = instructorLanguage.trim().ifBlank { app.getString(R.string.booking_lang_unknown) }
            app.getString(
                R.string.booking_intro_dive,
                serviceName,
                date,
                time,
                participantCount,
                langLine,
                rental,
                paymentMethod,
            )
        }
        graph.chatApi().sendMessage(SendMessageRequest(conversationId = conv.id, content = intro))
        conv.id
    }.getOrNull()

    companion object {
        fun factory(
            graph: AppGraph,
            centerId: String?,
            siteId: String?,
            instructorId: String?,
            courseId: String? = null,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return BookingWizardViewModel(graph, centerId, siteId, instructorId, courseId) as T
            }
        }

    }
}

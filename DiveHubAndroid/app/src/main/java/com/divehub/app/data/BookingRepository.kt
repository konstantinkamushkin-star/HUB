package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.BookingCreateDto
import com.divehub.app.data.remote.dto.guestBookingNotes
import com.divehub.app.data.remote.dto.participantLabel
import com.divehub.app.data.remote.dto.normalizeBookingDateForUi
import com.divehub.app.data.remote.dto.AdminBookingLocal
import com.divehub.app.data.remote.dto.CancelPaymentIntentRequestDto
import com.divehub.app.data.remote.dto.PaymentIntentRequestDto
import com.divehub.app.data.remote.dto.PaymentIntentResponseDto
import com.divehub.app.data.remote.dto.ReclaimPaymentIntentRequestDto
import com.divehub.app.data.remote.dto.UserBookingDto

class BookingRepository(private val graph: AppGraph) {
    suspend fun listMine(): Result<List<UserBookingDto>> =
        runCatching { graph.bookingApi().listBookings() }

    /**
     * Stripe metadata values max 500 chars. Fail before PI create on every card path
     * (wizard / course / trip) — server also rejects.
     */
    class GearMetadataTooLongException :
        IllegalArgumentException("gear metadata exceeds Stripe 500-char limit")

    class ParticipantDivingMetadataTooLongException :
        IllegalArgumentException("participantIsDiving metadata exceeds Stripe 500-char limit")

    suspend fun createPaymentIntent(
        diveCenterId: String,
        amount: Double? = null,
        currency: String? = null,
        serviceId: String? = null,
        courseId: String? = null,
        tripId: String? = null,
        participantsCount: Int? = null,
        days: Int? = null,
        bookingDate: String? = null,
        bookingDateEnd: String? = null,
        needsEquipmentRental: Boolean? = null,
        needsPrivateInstructor: Boolean? = null,
        participantIsDiving: List<Boolean>? = null,
        gearItemIds: List<String>? = null,
        priceOptionId: String? = null,
    ): Result<PaymentIntentResponseDto> =
        runCatching {
            if (!gearItemIds.isNullOrEmpty()) {
                val gearCsvLen = gearItemIds.joinToString(",").length
                if (gearCsvLen > 500) {
                    throw GearMetadataTooLongException()
                }
            }
            // Compact "1,0,1" encoding — same as backend encodeParticipantIsDiving.
            if (!participantIsDiving.isNullOrEmpty()) {
                val divingCsv = participantIsDiving.joinToString(",") { if (it) "1" else "0" }
                if (divingCsv.length > 500) {
                    throw ParticipantDivingMetadataTooLongException()
                }
            }
            graph.bookingApi().createPaymentIntent(
                PaymentIntentRequestDto(
                    diveCenterId = diveCenterId,
                    amount = amount,
                    currency = currency,
                    serviceId = serviceId,
                    courseId = courseId,
                    tripId = tripId,
                    participantsCount = participantsCount,
                    days = days,
                    bookingDate = bookingDate,
                    bookingDateEnd = bookingDateEnd,
                    needsEquipmentRental = needsEquipmentRental,
                    needsPrivateInstructor = needsPrivateInstructor,
                    participantIsDiving = participantIsDiving,
                    gearItemIds = gearItemIds,
                    priceOptionId = priceOptionId,
                ),
            )
        }

    /**
     * Lightweight poll after PaymentSheet — returns `"paid"` only when the server/webhook
     * says so. Never invents paid locally; times out as `"pending"`.
     */
    suspend fun pollServerPaymentStatus(
        bookingId: String? = null,
        paymentIntentId: String? = null,
        attempts: Int = 8,
        intervalMs: Long = 1_500L,
    ): String {
        val bid = bookingId?.trim().orEmpty()
        val pi = paymentIntentId?.trim().orEmpty()
        if (bid.isEmpty() && !(pi.startsWith("pi_") && !pi.contains("_secret_"))) {
            return "pending"
        }
        repeat(attempts.coerceAtLeast(1)) {
            kotlinx.coroutines.delay(intervalMs)
            val list = listMine().getOrNull() ?: return@repeat
            val match = list.firstOrNull { b ->
                (!bid.isEmpty() && b.id == bid) ||
                    (!pi.isEmpty() && b.payment?.transactionId == pi)
            }
            if (match?.payment?.status.equals("paid", ignoreCase = true)) {
                return "paid"
            }
        }
        return "pending"
    }

    suspend fun create(body: BookingCreateDto): Result<BookingCreateDto> =
        runCatching { graph.bookingApi().createBooking(body) }
            .onSuccess { created -> cacheCreatedLocally(created) }

    /**
     * After Stripe confirm, if booking create failed / never ran, reclaim from PI metadata
     * so a succeeded charge is not stranded without a booking row.
     */
    suspend fun reclaimPaymentIntent(paymentIntentId: String): Result<BookingCreateDto> =
        runCatching {
            graph.bookingApi().reclaimPaymentIntent(
                ReclaimPaymentIntentRequestDto(paymentIntentId = paymentIntentId.trim()),
            )
        }.onSuccess { created -> cacheCreatedLocally(created) }

    /**
     * Cancel an unpaid PaymentIntent after PaymentSheet dismiss.
     * Callers must surface [UnpaidPiCancelOutcome] — never treat dismiss as
     * "released" when cancel fails or the PI is already terminal (succeeded /
     * processing / requires_capture), which can happen if the sheet raced ahead
     * of intent status.
     */
    suspend fun cancelUnpaidPaymentIntent(paymentIntentId: String): UnpaidPiCancelOutcome {
        val pi = paymentIntentId.trim()
        if (!pi.startsWith("pi_") || pi.contains("_secret_")) {
            return UnpaidPiCancelOutcome.Skipped
        }
        return try {
            val res = graph.bookingApi().cancelPaymentIntent(
                CancelPaymentIntentRequestDto(paymentIntentId = pi),
            )
            val status = res.status?.trim().orEmpty()
            val statusLc = status.lowercase()
            val canceled = res.canceled == true || statusLc == "canceled" || statusLc == "cancelled"
            if (canceled) {
                UnpaidPiCancelOutcome.Released
            } else if (statusLc in TERMINAL_UNCANCELABLE_PI_STATUSES) {
                UnpaidPiCancelOutcome.AlreadyTerminal(status.ifBlank { statusLc })
            } else {
                UnpaidPiCancelOutcome.Failed(
                    IllegalStateException(
                        "PaymentIntent not canceled (status=${status.ifBlank { "unknown" }})",
                    ),
                )
            }
        } catch (e: Throwable) {
            UnpaidPiCancelOutcome.Failed(e)
        }
    }

    sealed class UnpaidPiCancelOutcome {
        /** Unpaid PI canceled (or already canceled). */
        data object Released : UnpaidPiCancelOutcome()

        /** PI already past safe cancel — treat sheet dismiss as paid path. */
        data class AlreadyTerminal(val status: String) : UnpaidPiCancelOutcome()

        /** Cancel API / network failed — do not claim the hold was released. */
        data class Failed(val error: Throwable) : UnpaidPiCancelOutcome()

        /** Blank / non-pi id — nothing to cancel. */
        data object Skipped : UnpaidPiCancelOutcome()
    }

    companion object {
        private val TERMINAL_UNCANCELABLE_PI_STATUSES = setOf(
            "succeeded",
            "processing",
            "requires_capture",
        )
    }

    private suspend fun cacheCreatedLocally(created: BookingCreateDto) {
        val repo = AdminBookingsRepository(graph)
        val current = repo.loadAll()
        val row = AdminBookingLocal(
            id = created.id.orEmpty(),
            diveCenterId = created.diveCenterId,
            serviceId = created.serviceId,
            date = created.date,
            startTime = created.startTime,
            dateEnd = created.dateEnd?.let { normalizeBookingDateForUi(it) }?.takeIf { end ->
                end.isNotEmpty() && end != normalizeBookingDateForUi(created.date)
            },
            participantsCount = created.participantsCount
                ?: created.participants.size,
            participantNames = created.participants
                .map { participantLabel(it.name, it.certificationLevel) }
                .filter { it.isNotEmpty() }
                .takeIf { it.isNotEmpty() }
                ?.joinToString(", "),
            amount = created.payment.amount,
            currency = created.payment.currency.trim().takeIf { it.isNotEmpty() } ?: "USD",
            status = created.status,
            createdAt = created.createdAt.orEmpty(),
            gearSummary = created.gearRental
                ?.map { item ->
                    val name = item.gearName.trim().ifBlank { item.gearItemId }
                    if (item.quantity > 1) "$name × ${item.quantity}" else name
                }
                ?.filter { it.isNotBlank() }
                ?.takeIf { it.isNotEmpty() }
                ?.joinToString(", "),
            guestNotes = guestBookingNotes(created.notes),
            equipmentRentalRequired = created.equipmentRental?.required,
            instructorLanguage = created.instructorPreferences?.language?.trim()?.takeIf { it.isNotEmpty() },
            instructorPreferenceNotes = created.instructorPreferences?.notes?.trim()?.takeIf { it.isNotEmpty() },
            privateInstructor = created.instructorPreferences?.privateInstructor,
        )
        repo.saveAll(listOf(row) + current.filter { it.id != row.id })
    }
}

package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName
import java.util.Locale

data class BookingParticipantDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("email") val email: String? = null,
    @SerializedName("phoneNumber") val phoneNumber: String? = null,
    @SerializedName("certificationLevel") val certificationLevel: String? = null,
    @SerializedName("isFriend") val isFriend: Boolean = false,
    @SerializedName("friendUserId") val friendUserId: String? = null,
)

data class BookingGearRentalDto(
    @SerializedName("id") val id: String,
    @SerializedName("gearItemId") val gearItemId: String,
    @SerializedName("gearName") val gearName: String,
    @SerializedName("size") val size: String,
    @SerializedName("quantity") val quantity: Int,
    @SerializedName("price") val price: Double,
)

data class BookingPaymentDto(
    @SerializedName("method") val method: String,
    @SerializedName("amount") val amount: Double,
    @SerializedName("currency") val currency: String,
    @SerializedName("status") val status: String,
    @SerializedName("transactionId") val transactionId: String? = null,
    @SerializedName("paidAt") val paidAt: String? = null,
)

/**
 * Flexible payment payload for `GET /api/bookings` (DB allows `{}`).
 */
data class BookingPaymentFlexibleDto(
    @SerializedName("method") val method: String? = null,
    @SerializedName("amount") val amount: Double? = null,
    @SerializedName("currency") val currency: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("transactionId") val transactionId: String? = null,
    @SerializedName("paidAt") val paidAt: String? = null,
)

/** User booking row from `GET /api/bookings` (same core fields as create response; extra JSON fields ignored by Gson). */
data class UserBookingGearLineDto(
    @SerializedName("gearItemId") val gearItemId: String? = null,
    @SerializedName("gearName") val gearName: String? = null,
    @SerializedName("quantity") val quantity: Int? = null,
)

fun participantLabel(name: String, certificationLevel: String?): String {
    val trimmed = name.trim()
    val cert = certificationLevel?.trim()?.takeIf { it.isNotEmpty() } ?: return trimmed
    return if (trimmed.isEmpty()) cert else "$trimmed ($cert)"
}

fun List<UserBookingGearLineDto>?.gearLineSummary(): String? {
    val parts = orEmpty().mapNotNull { item ->
        val name = item.gearName?.trim()?.takeIf { it.isNotEmpty() }
            ?: item.gearItemId?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@mapNotNull null
        val qty = item.quantity ?: 1
        if (qty > 1) "$name × $qty" else name
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

data class UserBookingDto(
    @SerializedName("id") val id: String,
    @SerializedName("userId") val userId: String,
    /** Null for instructor-organized trip holds. */
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    @SerializedName("serviceId") val serviceId: String,
    @SerializedName("serviceName") val serviceName: String? = null,
    @SerializedName("diveCenterName") val diveCenterName: String? = null,
    @SerializedName("diveSiteName") val diveSiteName: String? = null,
    @SerializedName("instructorName") val instructorName: String? = null,
    @SerializedName("diveSiteId") val diveSiteId: String? = null,
    @SerializedName("instructorId") val instructorId: String? = null,
    @SerializedName("date") val date: String,
    @SerializedName("startTime") val startTime: String,
    @SerializedName("participantsCount") val participantsCount: Int? = null,
    @SerializedName("participants") val participants: List<BookingParticipantDto>? = null,
    @SerializedName("payment") val payment: BookingPaymentFlexibleDto? = null,
    @SerializedName("status") val status: String,
    @SerializedName("notes") val notes: String? = null,
    @SerializedName("gearRental") val gearRental: List<UserBookingGearLineDto>? = null,
    @SerializedName("instructorPreferences") val instructorPreferences: BookingInstructorPreferencesDto? = null,
    @SerializedName("dateEnd") val dateEnd: String? = null,
    @SerializedName("equipmentRental") val equipmentRental: BookingEquipmentRentalRequestDto? = null,
    @SerializedName("createdAt") val createdAt: String,
    @SerializedName("updatedAt") val updatedAt: String? = null,
)

/** Same parsing as iOS `Booking.manualVerifiedPriceText` / `manualVerificationNote`. */
fun UserBookingDto.manualVerifiedPriceFromNotes(): String? =
    notes?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.startsWith("manual_verified_price=") }
        ?.substringAfter("manual_verified_price=")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

fun guestBookingNotes(raw: String?): String? = filterGuestNoteLines(raw, dropStructuredEcho = false)

fun guestBookingNotes(booking: UserBookingDto): String? =
    filterGuestNoteLines(
        booking.notes,
        dropStructuredEcho = true,
        dropLanguage = !booking.instructorPreferences?.language.isNullOrBlank(),
        dropInstructorNotes = !booking.instructorPreferences?.notes.isNullOrBlank(),
        dropPrivate = booking.instructorPreferences?.privateInstructor == true,
    )

private val guestNoteLanguagePrefixes = listOf(
    "Instructor language:",
    "Язык инструктора:",
    "Idioma del instructor:",
    "Sprache des Instruktors:",
    "Langue de l’instructeur :",
    "Langue de l'instructeur :",
    "教练语言：",
    "لغة المدرب:",
)

private val guestNoteInstructorPrefixes = listOf(
    "Instructor preferences:",
    "Пожелания к инструктору:",
    "Preferencias del instructor:",
    "Wünsche an den Instruktor:",
    "Préférences pour l’instructeur :",
    "Préférences pour l'instructeur :",
    "教练偏好：",
    "تفضيلات المدرب:",
)

private val guestNoteParticipantPrefixes = listOf(
    "Participants:",
    "Participants :",
    "Участников:",
    "Participantes:",
    "Teilnehmer:",
    "参与者：",
    "المشاركون:",
)

private val guestNoteRentalLines = setOf(
    "Equipment rental: required",
    "Equipment rental: not required",
    "Аренда снаряжения: нужна",
    "Аренда снаряжения: не нужна",
    "Alquiler de equipo: necesario",
    "Alquiler de equipo: no necesario",
    "Ausrüstungsverleih: nötig",
    "Ausrüstungsverleih: nicht nötig",
    "Location de matériel : nécessaire",
    "Location de matériel : pas nécessaire",
    "装备租赁：需要",
    "装备租赁：不需要",
    "تأجير المعدات: مطلوب",
    "تأجير المعدات: غير مطلوب",
)

private val guestNotePrivateLines = setOf(
    "Private instructor: requested",
    "Индивидуальный инструктор: нужен",
    "Instructor privado: solicitado",
    "Privater Instruktor: gewünscht",
    "Instructeur privé : demandé",
    "私人教练：已申请",
    "مدرب خاص: مطلوب",
)

private fun filterGuestNoteLines(
    raw: String?,
    dropStructuredEcho: Boolean,
    dropLanguage: Boolean = false,
    dropInstructorNotes: Boolean = false,
    dropPrivate: Boolean = false,
): String? {
    val text = raw
        ?.lineSequence()
        ?.map { it.trim() }
        ?.filter { line ->
            if (line.isEmpty()) return@filter false
            if (line.startsWith("manual_verified_price=")) return@filter false
            if (line.startsWith("manual_note=")) return@filter false
            if (line.startsWith("client_price_estimate=")) return@filter false
            if (line.startsWith("price_verification=")) return@filter false
            if (!dropStructuredEcho) return@filter true
            if (guestNoteRentalLines.contains(line)) return@filter false
            if (guestNoteParticipantPrefixes.any { line.startsWith(it) }) return@filter false
            if (dropLanguage && guestNoteLanguagePrefixes.any { line.startsWith(it) }) return@filter false
            if (dropInstructorNotes && guestNoteInstructorPrefixes.any { line.startsWith(it) }) return@filter false
            if (dropPrivate && guestNotePrivateLines.contains(line)) return@filter false
            true
        }
        ?.joinToString("\n")
        ?.trim()
    return text?.takeIf { it.isNotEmpty() }
}

fun UserBookingDto.manualCenterNoteFromNotes(): String? =
    notes?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.startsWith("manual_note=") }
        ?.substringAfter("manual_note=")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

/** Backend `UpdateBookingStatusDto` — `PATCH /admin/bookings/:id/status`. */
data class UpdateBookingStatusDto(
    @SerializedName("status") val status: String,
    @SerializedName("finalPriceAmount") val finalPriceAmount: Double? = null,
    @SerializedName("finalPriceCurrency") val finalPriceCurrency: String? = null,
    @SerializedName("manualVerificationNote") val manualVerificationNote: String? = null,
)

/** Optional body for `POST /instructor/bookings/:id/complete`. */
data class CompleteInstructorBookingDto(
    @SerializedName("finalPriceAmount") val finalPriceAmount: Double? = null,
    @SerializedName("finalPriceCurrency") val finalPriceCurrency: String? = null,
    @SerializedName("manualVerificationNote") val manualVerificationNote: String? = null,
)

/** Normalize `date` from DB (ISO date or timestamptz string) for `LocalDate.parse`. */
fun normalizeBookingDateForUi(raw: String): String {
    val t = raw.trim()
    val idx = t.indexOf('T')
    return if (idx in 1 until t.length) t.substring(0, idx.coerceAtMost(10)) else t.take(10)
}

fun UserBookingDto.toAdminBookingLocal(): AdminBookingLocal =
    AdminBookingLocal(
        id = id,
        diveCenterId = diveCenterId?.trim().orEmpty(),
        serviceId = serviceId,
        serviceName = serviceName?.trim()?.takeIf { it.isNotEmpty() },
        diveCenterName = diveCenterName?.trim()?.takeIf { it.isNotEmpty() },
        diveSiteName = diveSiteName?.trim()?.takeIf { it.isNotEmpty() },
        instructorName = instructorName?.trim()?.takeIf { it.isNotEmpty() },
        date = normalizeBookingDateForUi(date),
        startTime = startTime,
        dateEnd = dateEnd?.let { normalizeBookingDateForUi(it) }?.takeIf { it.isNotEmpty() && it != normalizeBookingDateForUi(date) },
        participantsCount = participantsCount ?: participants?.size ?: 0,
        participantNames = participants.orEmpty()
            .map { participantLabel(it.name, it.certificationLevel) }
            .filter { it.isNotEmpty() }
            .takeIf { it.isNotEmpty() }
            ?.joinToString(", "),
        amount = payment?.amount ?: 0.0,
        currency = payment?.currency?.trim()?.takeIf { it.isNotEmpty() } ?: "USD",
        status = status,
        createdAt = createdAt,
        gearSummary = gearRental.gearLineSummary(),
        guestNotes = guestBookingNotes(this),
        equipmentRentalRequired = equipmentRental?.required,
        instructorLanguage = instructorPreferences?.language?.trim()?.takeIf { it.isNotEmpty() },
        instructorPreferenceNotes = instructorPreferences?.notes?.trim()?.takeIf { it.isNotEmpty() },
        privateInstructor = instructorPreferences?.privateInstructor,
    )

/** Display label for instructor schedule when diveCenterId is empty (trip hold). */
fun Iterable<AdminBookingLocal>.completedRevenueLabel(): String {
    val parts = filter { it.status.equals("completed", ignoreCase = true) }
        .groupBy { it.currency.trim().ifBlank { "USD" }.uppercase(Locale.US) }
        .toSortedMap()
        .map { (code, rows) ->
            String.format(Locale.US, "%.2f %s", rows.sumOf { it.amount }, code)
        }
    return parts.joinToString(", ").ifBlank { "0.00 USD" }
}

fun AdminBookingLocal.scheduleCenterLabel(): String =
    diveCenterName?.trim()?.takeIf { it.isNotEmpty() }
        ?: serviceName?.trim()?.takeIf { it.isNotEmpty() }
        ?: "—"

data class BookingInstructorPreferencesDto(
    @SerializedName("language") val language: String? = null,
    @SerializedName("notes") val notes: String? = null,
    /** When true, server applies private-instructor surcharge on catalog quote. */
    @SerializedName("privateInstructor") val privateInstructor: Boolean? = null,
)

data class BookingEquipmentRentalRequestDto(
    @SerializedName("required") val required: Boolean,
    @SerializedName("items") val items: List<Any>? = null,
)

/** Request body aligned with iOS `Booking` + `NetworkService.createBooking`. */
data class BookingCreateDto(
    /** Optional client id — omit on prod when `forbidNonWhitelisted` rejects unknown/extra fields. */
    @SerializedName("id") val id: String? = null,
    /** Client idempotency key (stable across Stripe confirm + create retries). */
    @SerializedName("clientRequestId") val clientRequestId: String? = null,
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("diveCenterId") val diveCenterId: String,
    @SerializedName("serviceId") val serviceId: String,
    @SerializedName("diveSiteId") val diveSiteId: String? = null,
    @SerializedName("instructorId") val instructorId: String? = null,
    @SerializedName("date") val date: String,
    @SerializedName("startTime") val startTime: String,
    @SerializedName("participants") val participants: List<BookingParticipantDto>,
    @SerializedName("gearRental") val gearRental: List<BookingGearRentalDto>? = null,
    @SerializedName("payment") val payment: BookingPaymentDto,
    @SerializedName("status") val status: String = "pending",
    @SerializedName("notes") val notes: String? = null,
    @SerializedName("createdAt") val createdAt: String? = null,
    @SerializedName("updatedAt") val updatedAt: String? = null,
    @SerializedName("bookingType") val bookingType: String? = null,
    @SerializedName("requestMode") val requestMode: String? = null,
    @SerializedName("dateEnd") val dateEnd: String? = null,
    @SerializedName("sessionId") val sessionId: String? = null,
    @SerializedName("participantsCount") val participantsCount: Int? = null,
    @SerializedName("instructorPreferences") val instructorPreferences: BookingInstructorPreferencesDto? = null,
    @SerializedName("equipmentRental") val equipmentRental: BookingEquipmentRentalRequestDto? = null,
)

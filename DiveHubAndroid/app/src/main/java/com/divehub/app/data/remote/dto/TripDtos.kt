package com.divehub.app.data.remote.dto

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName

/** Subset of GET /trips response (Gson ignores extra fields). */
data class TripListItemDto(
    @SerializedName("id") val id: String,
    @SerializedName("organizerId") val organizerId: String? = null,
    @SerializedName("organizerType") val organizerType: String? = null,
    @SerializedName("tripType") val tripType: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("region") val region: String? = null,
    @SerializedName("startDate") val startDate: String? = null,
    @SerializedName("endDate") val endDate: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("totalSpots") val totalSpots: Int? = 0,
    @SerializedName("bookedSpots") val bookedSpots: Int? = 0,
    @SerializedName("nitroxAvailable") val nitroxAvailable: Boolean? = false,
    @SerializedName("equipmentRentalAvailable") val equipmentRentalAvailable: Boolean? = false,
    @SerializedName("minimumCertificationLevel") val minimumCertificationLevel: String? = null,
    @SerializedName("minimumDives") val minimumDives: Int? = null,
    @SerializedName("hotelId") val hotelId: String? = null,
    @SerializedName("yachtId") val yachtId: String? = null,
    @SerializedName("hotelLabel") val hotelLabel: String? = null,
    @SerializedName("yachtLabel") val yachtLabel: String? = null,
    @SerializedName("groupLeaderId") val groupLeaderId: String? = null,
    @SerializedName("programDays") val programDays: JsonArray? = null,
    @SerializedName("additionalExpenses") val additionalExpenses: JsonArray? = null,
    @SerializedName("priceDetails") val priceDetails: JsonObject? = null,
    @SerializedName("availableCourses") val availableCourses: List<String>? = null,
    @SerializedName("photos") val photos: List<String>? = emptyList(),
    /** JSON array of `{ userId, name, joinedAt/bookedAt }` or legacy string user ids. */
    @SerializedName("participants") val participants: JsonArray? = null,
    /** Present on `POST /trips/:id/book` when card payment created a pending booking. */
    @SerializedName("paymentBookingId") val paymentBookingId: String? = null,
    @SerializedName("payment") val payment: BookingPaymentFlexibleDto? = null,
    @SerializedName("chatConversationId") val chatConversationId: String? = null,
)

/** One booked spot on a trip (guest name may differ from linked app user). */
data class TripParticipantRow(
    val entryId: String?,
    val userId: String?,
    val name: String?,
    val joinedAt: String?,
    val certificationLevel: String? = null,
    val instructorLanguage: String? = null,
    val numberOfDives: Int? = null,
    val canSwim: Boolean? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val lastDiveDate: String? = null,
    val requestedCourseNames: List<String>? = null,
    val email: String? = null,
    val phoneNumber: String? = null,
    val isDiving: Boolean = true,
)

/**
 * Booked spots from `participants` JSON.
 * Prefer booking `name` for display — do not show raw user UUIDs.
 */
fun TripListItemDto.participantRows(): List<TripParticipantRow> {
    val raw = participants ?: return emptyList()
    val out = ArrayList<TripParticipantRow>(raw.size())
    for (i in 0 until raw.size()) {
        val el = raw.get(i)
        when {
            el.isJsonPrimitive && el.asJsonPrimitive.isString -> {
                val s = el.asString.trim()
                if (s.isNotEmpty()) {
                    out.add(
                        TripParticipantRow(
                            entryId = null,
                            userId = s,
                            name = null,
                            joinedAt = null,
                        ),
                    )
                }
            }
            el.isJsonObject -> {
                val o = el.asJsonObject
                fun opt(key: String): String? =
                    o.get(key)?.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() }
                val userId = opt("userId")
                val name = opt("name")
                val joined = opt("joinedAt") ?: opt("bookedAt")
                val entryId = opt("id")
                val cert = opt("certificationLevel")
                val instructorLanguage = opt("instructorLanguage")
                val numberOfDives = o.get("numberOfDives")?.takeIf { !it.isJsonNull }?.asInt
                val canSwim = o.get("canSwim")?.takeIf { !it.isJsonNull && it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
                val heightCm = o.get("heightCm")?.takeIf { !it.isJsonNull && it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble
                val weightKg = o.get("weightKg")?.takeIf { !it.isJsonNull && it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble
                val lastDiveDate = opt("lastDiveDate")
                val requestedCourseNames = o.get("requestedCourses")
                    ?.takeIf { it.isJsonArray }
                    ?.asJsonArray
                    ?.mapNotNull { el ->
                        if (!el.isJsonObject) return@mapNotNull null
                        val course = el.asJsonObject
                        val name = course.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        val courseId = course.get("id")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        humanCourseLabel(courseId, name)
                    }
                    ?.takeIf { it.isNotEmpty() }
                val email = opt("email")
                val phone = opt("phoneNumber")
                val isDiving = o.get("isDiving")?.takeIf { !it.isJsonNull }?.let { el ->
                    when {
                        el.isJsonPrimitive && el.asJsonPrimitive.isBoolean -> el.asBoolean
                        el.isJsonPrimitive && el.asJsonPrimitive.isString ->
                            el.asString.equals("true", ignoreCase = true)
                        else -> true
                    }
                } ?: true
                if (userId != null || name != null || entryId != null) {
                    out.add(
                        TripParticipantRow(
                            entryId = entryId,
                            userId = userId,
                            name = name,
                            joinedAt = joined,
                            certificationLevel = cert,
                            instructorLanguage = instructorLanguage,
                            numberOfDives = numberOfDives,
                            canSwim = canSwim,
                            heightCm = heightCm,
                            weightKg = weightKg,
                            lastDiveDate = lastDiveDate,
                            requestedCourseNames = requestedCourseNames,
                            email = email,
                            phoneNumber = phone,
                            isDiving = isDiving,
                        ),
                    )
                }
            }
        }
    }
    return out
}

/** Kept for call sites that only need user ids. */
fun TripListItemDto.participantUserRows(): List<Pair<String, String?>> =
    participantRows().mapNotNull { row ->
        val id = row.userId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        id to row.joinedAt
    }

/** Title for lists/cards — matches iOS `Trip.displayName` (name → region → country). */
fun TripListItemDto.listTitle(): String {
    val trimmed = name?.trim().orEmpty()
    if (trimmed.isNotEmpty()) return trimmed
    val regionTrimmed = region?.trim().orEmpty()
    if (regionTrimmed.isNotEmpty()) return regionTrimmed
    return country?.trim()?.takeIf { it.isNotEmpty() } ?: tripType ?: id
}

fun TripListItemDto.availableSpots(): Int {
    val total = totalSpots ?: 0
    val booked = bookedSpots ?: 0
    return (total - booked).coerceAtLeast(0)
}

fun TripListItemDto.isFullyBooked(): Boolean {
    val total = totalSpots ?: 0
    if (total <= 0) return false
    return (bookedSpots ?: 0) >= total
}

fun TripParticipantRow.displayLabel(resolvedUserName: String? = null): String {
    name?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    resolvedUserName?.trim()?.takeIf { it.isNotEmpty() && !looksLikeUuid(it) }?.let { return it }
    return ""
}

/**
 * Guest spots from multi-person booking often reuse the booker's [userId] with a custom [name].
 * Offer “open profile” when the linked account is this person (or a uniquely linked registered guest).
 */
fun TripParticipantRow.hasLinkedAppProfile(
    allRows: List<TripParticipantRow>,
    resolvedUserName: String?,
): Boolean {
    val uid = userId?.trim().orEmpty()
    if (uid.isEmpty()) return false
    val resolved = resolvedUserName?.trim().orEmpty()
    // Could not load an app user for this id → no profile
    if (resolved.isEmpty()) return false

    val bookingName = name?.trim().orEmpty()
    val sameIdCount = allRows.count { it.userId == uid }

    // Several spots share one account: only the row that matches that account is a real profile link
    if (sameIdCount > 1) {
        if (bookingName.isEmpty()) return true
        return namesLikelySamePerson(bookingName, resolved)
    }

    // Unique userId + known account:
    // - join-trip membership (no booking name), or
    // - registered guest booked under their own userId (name may be a nickname)
    return true
}

fun namesLikelySamePerson(a: String, b: String): Boolean {
    fun norm(s: String) =
        s.trim()
            .lowercase()
            .replace('—', '-')
            .replace('–', '-')
            .replace(Regex("\\s+"), " ")
    val na = norm(a)
    val nb = norm(b)
    if (na.isEmpty() || nb.isEmpty()) return false
    if (na == nb) return true
    // "John Smith" vs "John" / reverse
    if (na.startsWith("$nb ") || nb.startsWith("$na ")) return true
    return false
}

fun looksLikeUuid(value: String): Boolean =
    value.matches(
        Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
        ),
    )

/** Course title safe to show. Raw ids are not titles. */
fun humanCourseLabel(id: String, resolved: String?): String? {
    val name = resolved?.trim().orEmpty()
    if (name.isEmpty() || name == id.trim() || looksLikeUuid(name)) return null
    return name
}

data class TripJoinResponseDto(
    @SerializedName("ok") val ok: Boolean = true,
    @SerializedName("bookedSpots") val bookedSpots: Int = 0,
    @SerializedName("totalSpots") val totalSpots: Int = 0,
    @SerializedName("chatConversationId") val chatConversationId: String? = null,
)

data class TripChatResponseDto(
    @SerializedName("conversationId") val conversationId: String,
)

/** `POST /trips/:id/book` body (iOS TripBookingView). */
data class BookTripRequestDto(
    @SerializedName("participants") val participants: List<BookTripParticipantDto>,
    @SerializedName("payment") val payment: BookingPaymentDto? = null,
    @SerializedName("notes") val notes: String? = null,
    /** Client idempotency key forwarded to booking create. */
    @SerializedName("clientRequestId") val clientRequestId: String? = null,
    /** Selected roomPrices / yachtPrices row id when the trip has a cabin/room catalog. */
    @SerializedName("priceOptionId") val priceOptionId: String? = null,
    /** Concrete center_gear_items rental SKUs; payment.amount must include priced gear. */
    @SerializedName("gearRental") val gearRental: List<BookingGearRentalDto>? = null,
    @SerializedName("requestedCourses") val requestedCourses: List<RequestedCourseDto>? = null,
)

data class RequestedCourseDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
)

data class BookTripParticipantDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("userId") val userId: String? = null,
    @SerializedName("name") val name: String,
    @SerializedName("email") val email: String? = null,
    @SerializedName("phoneNumber") val phoneNumber: String? = null,
    @SerializedName("certificationLevel") val certificationLevel: String? = null,
    @SerializedName("instructorLanguage") val instructorLanguage: String? = null,
    @SerializedName("numberOfDives") val numberOfDives: Int? = null,
    @SerializedName("canSwim") val canSwim: Boolean? = null,
    @SerializedName("heightCm") val heightCm: Double? = null,
    @SerializedName("weightKg") val weightKg: Double? = null,
    @SerializedName("lastDiveDate") val lastDiveDate: String? = null,
    @SerializedName("isDiving") val isDiving: Boolean? = true,
    @SerializedName("bookedAt") val bookedAt: String? = null,
)

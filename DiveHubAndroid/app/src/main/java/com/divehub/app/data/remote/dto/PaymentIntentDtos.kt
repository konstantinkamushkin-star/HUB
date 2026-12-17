package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * Booking context for `POST /bookings/payment-intent`.
 * Server prices from DB; optional [amount] is mismatch-check only.
 */
data class PaymentIntentRequestDto(
    @SerializedName("diveCenterId") val diveCenterId: String,
    /** Optional client estimate — server rejects on mismatch; never charged as-is. */
    @SerializedName("amount") val amount: Double? = null,
    @SerializedName("currency") val currency: String? = null,
    @SerializedName("serviceId") val serviceId: String? = null,
    @SerializedName("courseId") val courseId: String? = null,
    @SerializedName("tripId") val tripId: String? = null,
    @SerializedName("participantsCount") val participantsCount: Int? = null,
    @SerializedName("days") val days: Int? = null,
    /** ISO date/datetime for orphan reclaim (avoids provisional server dates). */
    @SerializedName("bookingDate") val bookingDate: String? = null,
    @SerializedName("bookingDateEnd") val bookingDateEnd: String? = null,
    @SerializedName("needsEquipmentRental") val needsEquipmentRental: Boolean? = null,
    @SerializedName("needsPrivateInstructor") val needsPrivateInstructor: Boolean? = null,
    @SerializedName("participantIsDiving") val participantIsDiving: List<Boolean>? = null,
    /** Concrete center_gear_items ids priced into the PaymentIntent. */
    @SerializedName("gearItemIds") val gearItemIds: List<String>? = null,
    /** Selected roomPrices / yachtPrices row id for structured trip catalogs. */
    @SerializedName("priceOptionId") val priceOptionId: String? = null,
)

data class PaymentIntentResponseDto(
    @SerializedName("clientSecret") val clientSecret: String?,
    /** Stripe PaymentIntent id (`pi_…`) — store as booking.transactionId for webhooks. */
    @SerializedName("paymentIntentId") val paymentIntentId: String? = null,
    @SerializedName("publishableKey") val publishableKey: String?,
    /** Server-computed charge amount (major units). */
    @SerializedName("amount") val amount: Double? = null,
    @SerializedName("currency") val currency: String? = null,
)

/** Body for `POST /bookings/reclaim-payment-intent` after paid PI with no booking row. */
data class ReclaimPaymentIntentRequestDto(
    @SerializedName("paymentIntentId") val paymentIntentId: String,
)

/** Body for `POST /bookings/cancel-payment-intent` after PaymentSheet dismiss. */
data class CancelPaymentIntentRequestDto(
    @SerializedName("paymentIntentId") val paymentIntentId: String,
)

data class CancelPaymentIntentResponseDto(
    @SerializedName("canceled") val canceled: Boolean? = null,
    @SerializedName("status") val status: String? = null,
)

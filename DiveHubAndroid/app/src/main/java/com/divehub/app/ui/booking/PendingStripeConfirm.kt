package com.divehub.app.ui.booking

/**
 * One-shot PaymentSheet present payload after [POST /bookings/payment-intent].
 * Booking is created only after [com.stripe.android.paymentsheet.PaymentSheetResult.Completed].
 */
data class PendingStripeConfirm(
    val clientSecret: String,
    val publishableKey: String,
    val paymentIntentId: String,
    /** API method to store on the booking after confirm: online | google_pay */
    val paymentMethod: String,
)

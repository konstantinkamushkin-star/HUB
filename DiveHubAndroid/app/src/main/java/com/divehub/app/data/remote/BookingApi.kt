package com.divehub.app.data.remote

import com.divehub.app.data.remote.dto.BookingCreateDto
import com.divehub.app.data.remote.dto.CompleteInstructorBookingDto
import com.divehub.app.data.remote.dto.CancelPaymentIntentRequestDto
import com.divehub.app.data.remote.dto.CancelPaymentIntentResponseDto
import com.divehub.app.data.remote.dto.PaymentIntentRequestDto
import com.divehub.app.data.remote.dto.PaymentIntentResponseDto
import com.divehub.app.data.remote.dto.ReclaimPaymentIntentRequestDto
import com.divehub.app.data.remote.dto.UpdateBookingStatusDto
import com.divehub.app.data.remote.dto.UserBookingDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface BookingApi {
    @GET("bookings")
    suspend fun listBookings(): List<UserBookingDto>

    @POST("bookings")
    suspend fun createBooking(@Body body: BookingCreateDto): BookingCreateDto

    @POST("bookings/payment-intent")
    suspend fun createPaymentIntent(@Body body: PaymentIntentRequestDto): PaymentIntentResponseDto

    /** Create booking from a succeeded orphan PaymentIntent (same user as PI metadata). */
    @POST("bookings/reclaim-payment-intent")
    suspend fun reclaimPaymentIntent(@Body body: ReclaimPaymentIntentRequestDto): BookingCreateDto

    /** Best-effort cancel unpaid PI after PaymentSheet dismiss (same user as PI metadata). */
    @POST("bookings/cancel-payment-intent")
    suspend fun cancelPaymentIntent(
        @Body body: CancelPaymentIntentRequestDto,
    ): CancelPaymentIntentResponseDto

    @GET("admin/bookings")
    suspend fun listAdminBookings(@Query("centerId") centerId: String? = null): List<UserBookingDto>

    @PATCH("admin/bookings/{bookingId}/status")
    suspend fun updateAdminBookingStatus(
        @Path("bookingId") bookingId: String,
        @Body body: UpdateBookingStatusDto,
    ): UserBookingDto

    @GET("instructor/bookings")
    suspend fun listInstructorBookings(): List<UserBookingDto>

    /** Same as iOS `POST /api/instructor/bookings/{bookingId}/complete`. */
    @POST("instructor/bookings/{bookingId}/complete")
    suspend fun completeInstructorBooking(
        @Path("bookingId") bookingId: String,
        @Body body: CompleteInstructorBookingDto = CompleteInstructorBookingDto(),
    ): UserBookingDto
}

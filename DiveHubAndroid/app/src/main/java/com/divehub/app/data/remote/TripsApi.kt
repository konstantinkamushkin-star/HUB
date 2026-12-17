package com.divehub.app.data.remote

import com.divehub.app.data.remote.dto.BookTripRequestDto
import com.divehub.app.data.remote.dto.CreateTripRequestDto
import com.divehub.app.data.remote.dto.ImportTripUrlRequestDto
import com.divehub.app.data.remote.dto.ImportTripUrlResponseDto
import com.divehub.app.data.remote.dto.TripChatResponseDto
import com.divehub.app.data.remote.dto.TripCreatedResponseDto
import com.divehub.app.data.remote.dto.TripJoinResponseDto
import com.divehub.app.data.remote.dto.TripListItemDto
import com.divehub.app.data.remote.dto.BuddySearchListResponseDto
import com.divehub.app.data.remote.dto.BuddySearchMeResponseDto
import com.divehub.app.data.remote.dto.TripBuddyListResponseDto
import com.divehub.app.data.remote.dto.UpdateTripRequestDto
import com.divehub.app.data.remote.dto.UpsertBuddySearchRequestDto
import com.divehub.app.data.remote.dto.UpsertTripBuddyRequestDto
import com.divehub.app.data.remote.dto.EmptyOkResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface TripsApi {
    @POST("trips/import/url")
    suspend fun importTripFromUrl(@Body body: ImportTripUrlRequestDto): ImportTripUrlResponseDto

    @POST("trips")
    suspend fun createTrip(@Body body: CreateTripRequestDto): TripCreatedResponseDto

    @PATCH("trips/{id}")
    suspend fun updateTrip(
        @Path("id") id: String,
        @Body body: UpdateTripRequestDto,
    ): TripCreatedResponseDto

    @DELETE("trips/{id}")
    suspend fun deleteTrip(@Path("id") id: String)

    @GET("trips")
    suspend fun listTrips(
        @Query("tripType") tripType: String? = null,
        @Query("country") country: String? = null,
        @Query("availableSpots") availableSpots: String? = null,
        @Query("organizerId") organizerId: String? = null,
    ): List<TripListItemDto>

    /** iOS `getMyBookedTrips` → `GET /api/trips/mine`. */
    @GET("trips/mine")
    suspend fun listMyBookedTrips(): List<TripListItemDto>

    @GET("trips/{id}")
    suspend fun getTrip(@Path("id") id: String): TripListItemDto

    @GET("trips/{id}/chat")
    suspend fun getTripChat(@Path("id") id: String): TripChatResponseDto

    @GET("buddy-search/me")
    suspend fun getMyBuddySearch(): BuddySearchMeResponseDto

    @GET("buddy-search/listings")
    suspend fun listBuddySearchListings(
        @Query("place") place: String? = null,
        @Query("dateFrom") dateFrom: String? = null,
        @Query("dateTo") dateTo: String? = null,
        @Query("certificationLevel") certificationLevel: String? = null,
        @Query("languages") languages: String? = null,
        @Query("interests") interests: String? = null,
    ): BuddySearchListResponseDto

    @GET("buddy-search/matches")
    suspend fun listBuddySearchMatches(): BuddySearchListResponseDto

    @PUT("buddy-search")
    suspend fun upsertBuddySearch(@Body body: UpsertBuddySearchRequestDto): BuddySearchListResponseDto

    @DELETE("buddy-search")
    suspend fun deleteBuddySearch(): EmptyOkResponse

    @GET("trips/{id}/buddies")
    suspend fun listTripBuddies(@Path("id") id: String): TripBuddyListResponseDto

    @PUT("trips/{id}/buddy")
    suspend fun upsertTripBuddy(
        @Path("id") id: String,
        @Body body: UpsertTripBuddyRequestDto,
    ): TripBuddyListResponseDto

    @DELETE("trips/{id}/buddy")
    suspend fun deleteTripBuddy(@Path("id") id: String): EmptyOkResponse

    @POST("trips/{id}/join")
    suspend fun joinTrip(@Path("id") id: String): TripJoinResponseDto

    /** iOS `TripBookingView` → `POST /api/trips/:id/book`. */
    @POST("trips/{id}/book")
    suspend fun bookTrip(
        @Path("id") id: String,
        @Body body: BookTripRequestDto,
    ): TripListItemDto
}

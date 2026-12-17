package com.divehub.app.data.remote

import com.divehub.app.data.remote.dto.CountriesEnvelopeDto
import com.divehub.app.data.remote.dto.RegionsEnvelopeDto
import com.divehub.app.data.remote.dto.DiveSiteDto
import com.divehub.app.data.remote.dto.DiveSitesExploreEnvelopeDto
import com.divehub.app.data.remote.dto.DiveCentersExploreEnvelopeDto
import com.divehub.app.data.remote.dto.ShopsExploreEnvelopeDto
import com.divehub.app.data.remote.dto.DiveCenterInstructorDto
import com.divehub.app.data.remote.dto.DiveCenterPublicEnvelopeDto
import com.divehub.app.data.remote.dto.DiveCenterSearchResultDto
import com.divehub.app.data.remote.dto.ShopSearchResultDto
import com.google.gson.JsonObject
import com.divehub.app.data.remote.dto.AddDiveCenterInstructorRequestDto
import com.divehub.app.data.remote.dto.CenterRentalGearDto
import com.divehub.app.data.remote.dto.DiveSiteContributionsMineEnvelopeDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ExploreApi {
    @GET("v1/dive-sites/countries")
    suspend fun countries(): CountriesEnvelopeDto

    /** Same as iOS `GET /api/v1/dive-sites/site-types`. */
    @GET("v1/dive-sites/site-types")
    suspend fun siteTypes(): CountriesEnvelopeDto

    @GET("v1/dive-sites/regions")
    suspend fun regions(@Query("country") country: String): RegionsEnvelopeDto

    @GET("v1/dive-centers/countries")
    suspend fun diveCenterCountries(): CountriesEnvelopeDto

    @GET("dive-sites")
    suspend fun diveSites(
        @Query("language") language: String = "en",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 80,
    ): List<DiveSiteDto>

    /** Same as iOS `GET /api/v1/dive-sites/explore`. */
    @GET("v1/dive-sites/explore")
    suspend fun diveSitesExplore(
        @Query("language") language: String = "en",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 80,
        @Query("q") q: String? = null,
        @Query("sort") sort: String? = null,
        @Query("country") country: String? = null,
        @Query("userLat") userLat: Double? = null,
        @Query("userLng") userLng: Double? = null,
        @Query("difficultyLevel") difficultyLevel: Int? = null,
        @Query("diveTypes") diveTypes: String? = null,
        @Query("minDepth") minDepth: Double? = null,
        @Query("maxDepth") maxDepth: Double? = null,
        @Query("minRating") minRating: Double? = null,
    ): DiveSitesExploreEnvelopeDto

    /** Same as iOS `GET /api/v1/dive-sites/map` — reload pins when the map viewport changes. */
    @GET("v1/dive-sites/map")
    suspend fun diveSitesMap(
        @Query("north") north: Double,
        @Query("south") south: Double,
        @Query("east") east: Double,
        @Query("west") west: Double,
        @Query("limit") limit: Int = 500,
        @Query("difficulty") difficulty: Int? = null,
        @Query("site_types") siteTypes: String? = null,
        @Query("min_rating") minRating: Double? = null,
        @Query("country") country: String? = null,
        @Query("min_depth") minDepth: Double? = null,
        @Query("max_depth") maxDepth: Double? = null,
    ): DiveSitesExploreEnvelopeDto

    @GET("v1/dive-sites/search")
    suspend fun diveSitesSearch(
        @Query("lat") lat: Double,
        @Query("lng") lng: Double,
        @Query("limit") limit: Int = 20,
    ): List<DiveSiteDto>

    /** Full dive-site detail including photoUrls. Body is the site or `{ success, data }`. */
    @GET("v1/dive-sites/{id}")
    suspend fun getDiveSite(
        @Path("id") id: String,
        @Query("language") language: String = "en",
    ): JsonObject

    /** Legacy detail path (already on prod) — same payload as iOS. */
    @GET("dive-sites/{id}")
    suspend fun getDiveSiteLegacy(
        @Path("id") id: String,
        @Query("language") language: String = "en",
    ): JsonObject

    /** Same as iOS `GET /v1/dive-centers/explore`. */
    @GET("v1/dive-centers/explore")
    suspend fun diveCentersExplore(
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 80,
        @Query("q") q: String? = null,
        @Query("sort") sort: String? = null,
        @Query("country") country: String? = null,
        @Query("city") city: String? = null,
        @Query("userLat") userLat: Double? = null,
        @Query("userLng") userLng: Double? = null,
        @Query("minRating") minRating: Double? = null,
        @Query("certificationAgency") certificationAgency: String? = null,
    ): DiveCentersExploreEnvelopeDto

    @GET("v1/dive-centers/map")
    suspend fun diveCentersMap(
        @Query("north") north: Double,
        @Query("south") south: Double,
        @Query("east") east: Double,
        @Query("west") west: Double,
        @Query("limit") limit: Int = 500,
        @Query("min_rating") minRating: Double? = null,
        @Query("country") country: String? = null,
    ): DiveCenterSearchResultDto

    /** Same as iOS: list without user location uses popular, not /search (which requires lat/lng). */
    @GET("v1/dive-centers/popular")
    suspend fun diveCenters(
        @Query("limit") limit: Int = 80,
        @Query("country") country: String? = null,
    ): DiveCenterSearchResultDto

    @GET("v1/dive-centers/{id}")
    suspend fun getDiveCenter(@Path("id") id: String): DiveCenterPublicEnvelopeDto

    @GET("v1/dive-centers/{id}/instructors")
    suspend fun listDiveCenterInstructors(@Path("id") id: String): List<DiveCenterInstructorDto>

    /** Public available rental gear for booking (empty = none; errors must not be treated as empty). */
    @GET("v1/dive-centers/{id}/rental-gear")
    suspend fun listDiveCenterRentalGear(@Path("id") id: String): List<CenterRentalGearDto>

    /** Same as iOS `POST /api/v1/dive-centers/{id}/instructors`. */
    @POST("v1/dive-centers/{id}/instructors")
    suspend fun addDiveCenterInstructor(
        @Path("id") id: String,
        @Body body: AddDiveCenterInstructorRequestDto,
    ): JsonObject

    /** Same as iOS `DELETE /api/v1/dive-centers/{id}/instructors/{instructorId}`. */
    @DELETE("v1/dive-centers/{id}/instructors/{instructorId}")
    suspend fun removeDiveCenterInstructor(
        @Path("id") id: String,
        @Path("instructorId") instructorId: String,
    ): JsonObject

    @GET("v1/shops/countries")
    suspend fun shopCountries(): CountriesEnvelopeDto

    @GET("v1/shops/regions")
    suspend fun shopRegions(@Query("country") country: String): RegionsEnvelopeDto

    /** Same as iOS `GET /v1/shops/explore`. */
    @GET("v1/shops/explore")
    suspend fun shopsExplore(
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 80,
        @Query("q") q: String? = null,
        @Query("sort") sort: String? = null,
        @Query("country") country: String? = null,
        @Query("city") city: String? = null,
        @Query("region") region: String? = null,
        @Query("type") type: String? = null,
        @Query("serviceAvailable") serviceAvailable: Boolean? = null,
        @Query("userLat") userLat: Double? = null,
        @Query("userLng") userLng: Double? = null,
        @Query("minRating") minRating: Double? = null,
    ): ShopsExploreEnvelopeDto

    @GET("v1/shops/map")
    suspend fun shopsMap(
        @Query("north") north: Double,
        @Query("south") south: Double,
        @Query("east") east: Double,
        @Query("west") west: Double,
        @Query("limit") limit: Int = 500,
        @Query("type") type: String? = null,
        @Query("country") country: String? = null,
        @Query("city") city: String? = null,
        @Query("region") region: String? = null,
    ): ShopSearchResultDto

    @GET("v1/shops/popular")
    suspend fun shops(
        @Query("limit") limit: Int = 80,
        @Query("country") country: String? = null,
        @Query("city") city: String? = null,
    ): ShopSearchResultDto

    /** User-submitted dive site correction or new site (moderated by admins). */
    @POST("v1/dive-sites/contributions")
    suspend fun submitDiveSiteContribution(@Body body: JsonObject): JsonObject

    @GET("v1/dive-sites/contributions/mine")
    suspend fun listMyDiveSiteContributions(
        @Query("limit") limit: Int = 30,
    ): DiveSiteContributionsMineEnvelopeDto
}

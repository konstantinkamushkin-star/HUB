package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/** Maps to backend `ReviewableType` when creating/listing reviews. */
enum class ExploreItemKind {
    DIVE_SITE,
    DIVE_CENTER,
    SHOP,
    ;

    fun toApiReviewType(): String = when (this) {
        DIVE_SITE -> "dive_site"
        DIVE_CENTER -> "dive_center"
        SHOP -> "shop"
    }
}

data class DiveSiteDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("description") val description: String? = null,
    @SerializedName("latitude") val latitude: Double,
    @SerializedName("longitude") val longitude: Double,
    @SerializedName("country") val country: String? = null,
    @SerializedName("region") val region: String? = null,
    @SerializedName("diveTypes") val diveTypes: List<String>? = null,
    @SerializedName("difficultyLevel") val difficultyLevel: Int? = null,
    @SerializedName("depthMin") val depthMin: Double? = null,
    @SerializedName("depthMax") val depthMax: Double? = null,
    @SerializedName("averageRating") val averageRating: Double? = null,
    @SerializedName("reviewCount") val reviewCount: Int? = null,
    @SerializedName(value = "photoUrls", alternate = ["photo_urls"])
    val photoUrls: List<String>? = null,
    @SerializedName("photos") val photos: List<String>? = null,
    @SerializedName(value = "thumbnailUrl", alternate = ["thumbnail_url"])
    val thumbnailUrl: String? = null,
    @SerializedName(value = "videoUrls", alternate = ["videos"])
    val videoUrls: List<String>? = null,
    @SerializedName(value = "diveMapUrl", alternate = ["dive_map_url"])
    val diveMapUrl: String? = null,
) {
    fun resolvedPhotoUrls(): List<String> {
        val fromArrays = (photoUrls.orEmpty() + photos.orEmpty())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (fromArrays.isNotEmpty()) return fromArrays.distinct()
        val thumb = thumbnailUrl?.trim().orEmpty()
        return if (thumb.isNotEmpty()) listOf(thumb) else emptyList()
    }
}

/** GET `/dive-sites/:id` and `/v1/dive-sites/:id` — wrapped like dive-center public. */
data class DiveSiteDetailEnvelopeDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: DiveSiteDto? = null,
)

/** GET `v1/dive-sites/explore` — same envelope as iOS `DiveSitesExploreEnvelope`. */
data class DiveSitesExploreEnvelopeDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: List<DiveSiteDto> = emptyList(),
    @SerializedName("total") val total: Int = 0,
    @SerializedName("page") val page: Int = 1,
    @SerializedName("limit") val limit: Int = 20,
)

data class DiveCentersExploreEnvelopeDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: List<DiveCenterItemDto> = emptyList(),
    @SerializedName("total") val total: Int = 0,
    @SerializedName("page") val page: Int = 1,
    @SerializedName("limit") val limit: Int = 20,
)

data class ShopsExploreEnvelopeDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: List<ShopItemDto> = emptyList(),
    @SerializedName("total") val total: Int = 0,
    @SerializedName("page") val page: Int = 1,
    @SerializedName("limit") val limit: Int = 20,
)

data class DiveCenterSearchResultDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: List<DiveCenterItemDto> = emptyList(),
)

data class DiveCenterLocationDto(
    @SerializedName("city") val city: String? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("address") val address: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("website") val website: String? = null,
    @SerializedName("latitude") val latitude: Double? = null,
    @SerializedName("longitude") val longitude: Double? = null,
)

data class DiveCenterItemDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("latitude") val latitude: Double,
    @SerializedName("longitude") val longitude: Double,
    @SerializedName("country") val country: String? = null,
    @SerializedName("city") val city: String? = null,
    @SerializedName("address") val address: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("website") val website: String? = null,
    @SerializedName("average_rating") val averageRating: Double? = null,
    @SerializedName("review_count") val reviewCount: Int? = null,
    @SerializedName("nitrox_available") val nitroxAvailable: Boolean? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("services") val services: List<String>? = null,
    @SerializedName("certification_agency") val certificationAgency: String? = null,
    @SerializedName("price_from") val priceFrom: Double? = null,
    @SerializedName(value = "photos", alternate = ["photoUrls", "photo_urls"])
    val photos: List<String>? = null,
    @SerializedName(value = "thumbnail_url", alternate = ["thumbnailUrl"])
    val thumbnailUrl: String? = null,
    @SerializedName("locations") val locations: List<DiveCenterLocationDto>? = null,
    @SerializedName("listing_only") val listingOnly: Boolean? = null,
    @SerializedName("is_partner") val isPartner: Boolean? = null,
    @SerializedName("data_source") val dataSource: String? = null,
)

data class DiveCenterPublicEnvelopeDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: DiveCenterItemDto? = null,
)

/** POST `v1/dive-centers/{id}/instructors` — same body as iOS `AddInstructorBody`. */
data class AddDiveCenterInstructorRequestDto(
    @SerializedName("userId") val userId: String,
)

/** GET `v1/dive-centers/{id}/instructors` (public list). */
data class DiveCenterInstructorDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String? = null,
    @SerializedName("avatarURL") val avatarURL: String? = null,
    @SerializedName("photoURL") val photoURL: String? = null,
    @SerializedName("bio") val bio: String? = null,
)

data class ShopSearchResultDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: List<ShopItemDto> = emptyList(),
)

data class ShopItemDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("description") val description: String? = null,
    @SerializedName("type") val type: String? = null,
    @SerializedName("latitude") val latitude: Double? = null,
    @SerializedName("longitude") val longitude: Double? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("city") val city: String? = null,
    @SerializedName("averageRating") val averageRating: Double? = null,
    @SerializedName("reviewCount") val reviewCount: Int? = null,
    @SerializedName("serviceAvailable") val serviceAvailable: Boolean? = null,
    @SerializedName(value = "photos", alternate = ["photoUrls", "photo_urls"])
    val photos: List<String>? = null,
    @SerializedName("website") val website: String? = null,
    @SerializedName(value = "thumbnail_url", alternate = ["thumbnailUrl"])
    val thumbnailUrl: String? = null,
)

data class ExploreDiveSite(
    val id: String,
    val name: String,
    val description: String,
    val country: String,
    val region: String,
    val latitude: Double,
    val longitude: Double,
    val diveType: String,
    val difficulty: String,
    val depthMax: Double,
    /** iOS `averageDepth` — midpoint of depthMin/depthMax when both known. */
    val depthAvg: Double,
    val rating: Double,
    val reviewCount: Int,
    val kind: ExploreItemKind = ExploreItemKind.DIVE_SITE,
    val certificationAgency: String? = null,
    val phone: String? = null,
    val listingOnly: Boolean = false,
    val nitroxAvailable: Boolean = false,
    val photos: List<String> = emptyList(),
    val diveMapUrl: String? = null,
)

fun DiveSiteDto.toExploreDiveSite(): ExploreDiveSite {
    val difficultyKey = when (difficultyLevel ?: 1) {
        1 -> "beginner"
        2 -> "intermediate"
        3 -> "advanced"
        else -> "expert"
    }
    val max = depthMax ?: 0.0
    val min = depthMin ?: 0.0
    val avg = when {
        min > 0.0 && max > 0.0 -> (min + max) / 2.0
        max > 0.0 -> max * 0.5
        else -> 0.0
    }
    return ExploreDiveSite(
        id = id,
        name = name,
        description = description.orEmpty(),
        country = country.orEmpty(),
        region = region.orEmpty(),
        latitude = latitude,
        longitude = longitude,
        diveType = diveTypes?.firstOrNull()?.trim()?.lowercase() ?: "other",
        difficulty = difficultyKey,
        depthMax = max,
        depthAvg = avg,
        rating = averageRating ?: 0.0,
        reviewCount = reviewCount ?: 0,
        kind = ExploreItemKind.DIVE_SITE,
        photos = resolvedPhotoUrls(),
        diveMapUrl = diveMapUrl?.trim()?.takeIf { it.isNotEmpty() },
    )
}

fun DiveCenterItemDto.toExploreDiveSite(): ExploreDiveSite = ExploreDiveSite(
    id = id,
    name = name,
    description = "",
    country = country.orEmpty(),
    region = city.orEmpty(),
    latitude = latitude,
    longitude = longitude,
    diveType = "dive_center",
    difficulty = if (nitroxAvailable == true) "nitrox" else "standard",
    depthMax = 0.0,
    depthAvg = 0.0,
    rating = averageRating ?: 0.0,
    reviewCount = reviewCount ?: 0,
    kind = ExploreItemKind.DIVE_CENTER,
    certificationAgency = certificationAgency,
    phone = phone,
    listingOnly = listingOnly == true,
    nitroxAvailable = nitroxAvailable == true,
    photos = (photos.orEmpty() + listOfNotNull(thumbnailUrl))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct(),
)

fun ShopItemDto.toExploreDiveSite(): ExploreDiveSite = ExploreDiveSite(
    id = id,
    name = name,
    description = description.orEmpty(),
    country = country.orEmpty(),
    region = city.orEmpty(),
    latitude = latitude ?: 0.0,
    longitude = longitude ?: 0.0,
    diveType = (type ?: "shop").trim().lowercase(),
    difficulty = if (serviceAvailable == true) "service" else "store",
    depthMax = 0.0,
    depthAvg = 0.0,
    rating = averageRating ?: 0.0,
    reviewCount = reviewCount ?: 0,
    kind = ExploreItemKind.SHOP,
    photos = (photos.orEmpty() + listOfNotNull(thumbnailUrl))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct(),
)

fun AdminShopDraftLocal.toExploreDraftShop(): ExploreDiveSite = ExploreDiveSite(
    id = id,
    name = name,
    description = "",
    country = country,
    region = region,
    latitude = 0.0,
    longitude = 0.0,
    diveType = "Shop",
    difficulty = "Draft",
    depthMax = 0.0,
    depthAvg = 0.0,
    rating = 0.0,
    reviewCount = 0,
    kind = ExploreItemKind.SHOP,
)

/** `GET v1/dive-sites/contributions/mine` */
data class DiveSiteContributionsMineEnvelopeDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: List<DiveSiteContributionMineDto> = emptyList(),
)

data class DiveSiteContributionMineDto(
    @SerializedName("id") val id: String,
    @SerializedName("contribution_type") val contributionType: String,
    @SerializedName("dive_site_id") val diveSiteId: String? = null,
    @SerializedName("diveSiteName") val diveSiteName: String? = null,
    @SerializedName("message") val message: String? = null,
    @SerializedName("status") val status: String,
    @SerializedName("rejection_reason") val rejectionReason: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    /** Present when support thread exists; null → show retry. */
    @SerializedName("chatConversationId") val chatConversationId: String? = null,
)

package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/** `GET|POST|PUT v1/shops[/:id]` — обёртка ответа бэкенда */
data class ShopDetailResponseDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: ShopV1DetailDto? = null,
)

/** `GET v1/shops` — admin list (same as iOS ShopsAdminViewModel.loadShops). */
data class ShopListResponseDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("data") val data: List<ShopV1DetailDto> = emptyList(),
)

/** Soft-delete response: `{ success, message }`. */
data class ShopDeleteResponseDto(
    @SerializedName("success") val success: Boolean = false,
    @SerializedName("message") val message: String? = null,
)

/**
 * Body for `POST /api/v1/shops` — matches iOS `CreateShopRequest` / backend `CreateShopDto`.
 * `type` is required (`offline` | `online`).
 */
data class CreateShopRequestDto(
    @SerializedName("name") val name: String,
    @SerializedName("description") val description: String = "",
    @SerializedName("type") val type: String = "offline",
    @SerializedName("brands") val brands: List<String> = emptyList(),
    @SerializedName("serviceAvailable") val serviceAvailable: Boolean = false,
    @SerializedName("latitude") val latitude: Double? = null,
    @SerializedName("longitude") val longitude: Double? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("city") val city: String? = null,
    @SerializedName("address") val address: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("website") val website: String? = null,
    @SerializedName("photoUrls") val photoUrls: List<String> = emptyList(),
)

/** Body for `PUT /api/v1/shops/:id` — matches iOS `UpdateShopRequest` / backend `UpdateShopDto`. */
data class UpdateShopRequestDto(
    @SerializedName("name") val name: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("type") val type: String? = null,
    @SerializedName("brands") val brands: List<String>? = null,
    @SerializedName("serviceAvailable") val serviceAvailable: Boolean? = null,
    @SerializedName("latitude") val latitude: Double? = null,
    @SerializedName("longitude") val longitude: Double? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("city") val city: String? = null,
    @SerializedName("address") val address: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("website") val website: String? = null,
    @SerializedName("photoUrls") val photoUrls: List<String>? = null,
    @SerializedName("isActive") val isActive: Boolean? = null,
)

data class ShopV1DetailDto(
    @SerializedName("id") val id: String = "",
    @SerializedName("name") val name: String = "",
    @SerializedName("description") val description: String? = null,
    @SerializedName("type") val type: String? = null,
    @SerializedName("city") val city: String? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("address") val address: String? = null,
    @SerializedName("phone") val phone: String? = null,
    @SerializedName("email") val email: String? = null,
    @SerializedName("website") val website: String? = null,
    @SerializedName("averageRating") val averageRating: Double? = null,
    @SerializedName("reviewCount") val reviewCount: Int? = null,
    @SerializedName("serviceAvailable") val serviceAvailable: Boolean? = null,
    @SerializedName("listingOnly") val listingOnly: Boolean? = null,
    @SerializedName("dataSource") val dataSource: String? = null,
    @SerializedName(value = "photoUrls", alternate = ["photo_urls", "photos"])
    val photoUrls: List<String>? = null,
)

fun ShopV1DetailDto.isCatalogListing(): Boolean {
    val openSources = dataSource?.equals("open_sources", ignoreCase = true) == true
    if (openSources || listingOnly == true) return true
    if (listingOnly == false) return false
    // Flags missing → treat as catalog so claim CTA stays visible.
    return true
}

/** Catalog import used to paste dive-center booking copy into shop descriptions. */
fun ShopV1DetailDto.displayDescriptionForUi(): String? {
    val raw = description?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val cleaned = raw
        .replace(Regex("(?i)\\s*Бронирование недоступно\\.?"), "")
        .replace(Regex("(?i)\\s*Booking (is )?unavailable\\.?"), "")
        .replace(Regex("(?i)Данные взяты из открытых источников\\.?\\s*"), "")
        .replace(Regex("(?i)Data from open sources\\.?\\s*"), "")
        .trim()
    return cleaned.takeIf { it.isNotEmpty() }
}

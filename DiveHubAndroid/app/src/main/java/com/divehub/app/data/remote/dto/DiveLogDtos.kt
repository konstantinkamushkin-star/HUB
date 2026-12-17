package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

data class DiveLogDto(
    @SerializedName("id") val id: String,
    @SerializedName("date") val date: String,
    @SerializedName("duration") val duration: Int,
    @SerializedName("maxDepth") val maxDepth: Double,
    @SerializedName("averageDepth") val averageDepth: Double? = null,
    @SerializedName("waterTemperature") val waterTemperature: Double? = null,
    @SerializedName("visibility") val visibility: Double? = null,
    @SerializedName("current") val current: String? = null,
    @SerializedName("diveType") val diveType: String? = null,
    @SerializedName("notes") val notes: String? = null,
    /** Backend JSONB may be null; Gson would fail if this were non-null with default. */
    @SerializedName("photoUrls") val photoUrls: List<String>? = null,
    @SerializedName("videoUrls") val videoUrls: List<String>? = null,
    @SerializedName("fishSpecies") val fishSpecies: List<String>? = null,
    @SerializedName("diveSiteId") val diveSiteId: String? = null,
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    @SerializedName("buddy") val buddy: String? = null,
    @SerializedName("startTime") val startTime: String? = null,
    @SerializedName("conditions") val conditions: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("locationName") val locationName: String? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("latitude") val latitude: Double? = null,
    @SerializedName("longitude") val longitude: Double? = null,
    @SerializedName("isPublished") val isPublished: Boolean? = null,
    @SerializedName("createdAt") val createdAt: String? = null,
)

data class CreateDiveLogRequest(
    @SerializedName("date") val date: String,
    @SerializedName("duration") val duration: Int,
    @SerializedName("maxDepth") val maxDepth: Double,
    @SerializedName("averageDepth") val averageDepth: Double? = null,
    @SerializedName("waterTemperature") val waterTemperature: Double? = null,
    @SerializedName("visibility") val visibility: Double? = null,
    @SerializedName("current") val current: String? = null,
    @SerializedName("diveType") val diveType: String? = null,
    @SerializedName("notes") val notes: String? = null,
    @SerializedName("photoUrls") val photoUrls: List<String>? = null,
    @SerializedName("videoUrls") val videoUrls: List<String>? = null,
    @SerializedName("fishSpecies") val fishSpecies: List<String>? = null,
    @SerializedName("diveSiteId") val diveSiteId: String? = null,
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    @SerializedName("buddy") val buddy: String? = null,
    @SerializedName("startTime") val startTime: String? = null,
    @SerializedName("endTime") val endTime: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("locationName") val locationName: String? = null,
    @SerializedName("country") val country: String? = null,
    /** Map-picked or dive-site coordinates (iOS manualLatitude/manualLongitude). */
    @SerializedName("latitude") val latitude: Double? = null,
    @SerializedName("longitude") val longitude: Double? = null,
    @SerializedName("isPublished") val isPublished: Boolean = false,
    /** Client UUID for idempotent create (offline flush / timeout retries). */
    @SerializedName("clientRequestId") val clientRequestId: String? = null,
)

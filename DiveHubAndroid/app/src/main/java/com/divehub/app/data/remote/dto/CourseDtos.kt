package com.divehub.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/** GET /courses */
data class CourseListItemDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("level") val level: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    /** Total duration (days on iOS `Course.duration`; backend may store minutes). */
    @SerializedName("duration") val duration: Int? = null,
    @SerializedName("maxParticipants") val maxParticipants: Int? = null,
    @SerializedName("trainingSystems") val trainingSystems: List<String>? = null,
    @SerializedName("prerequisites") val prerequisites: List<String>? = null,
    @SerializedName("modules") val modules: List<CourseModuleDto>? = null,
    @SerializedName("instructorIds") val instructorIds: List<String>? = null,
    @SerializedName("instructorId") val instructorId: String? = null,
    @SerializedName(value = "photos", alternate = ["photoUrls", "photo_urls"])
    val photos: List<String>? = null,
    /** Quoted price; null/≤0 = on request (never treat missing as $0 USD). */
    @SerializedName("priceAmount") val priceAmount: Double? = null,
    @SerializedName("currency") val currency: String? = null,
) {
    /** Same as iOS `Course.assignedInstructorUserIds`. */
    fun assignedInstructorUserIds(): List<String> {
        val multi = instructorIds.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
        if (multi.isNotEmpty()) return multi.distinct()
        return listOfNotNull(instructorId?.trim()?.takeIf { it.isNotEmpty() })
    }

    /** Seat limit for enrollment (+/−); default 8 if API omits field (pre-migration). */
    fun seatLimit(): Int = (maxParticipants ?: 8).coerceIn(1, 100)

    /** Positive quoted amount, or null when the center must confirm price. */
    fun quotedPriceOrNull(): Double? =
        priceAmount?.takeIf { it > 0.0 }

    fun quotedCurrencyOrUsd(): String =
        currency?.trim()?.takeIf { it.isNotEmpty() } ?: "USD"
}

/**
 * POST/PATCH `/courses` — matches `CoursesService.createCourse` / `updateCourse` body
 * (camelCase JSON).
 */
data class CourseWriteRequestDto(
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    @SerializedName("name") val name: String,
    @SerializedName("level") val level: String,
    @SerializedName("description") val description: String = "",
    @SerializedName("duration") val duration: Int,
    @SerializedName("maxParticipants") val maxParticipants: Int = 8,
    @SerializedName("trainingSystems") val trainingSystems: List<String> = emptyList(),
    @SerializedName("modules") val modules: List<CourseModuleWriteDto> = emptyList(),
    @SerializedName("prerequisites") val prerequisites: List<String> = emptyList(),
    @SerializedName("photos") val photos: List<String> = emptyList(),
    @SerializedName("instructorIds") val instructorIds: List<String> = emptyList(),
    /** null / omit → price on request */
    @SerializedName("priceAmount") val priceAmount: Double? = null,
    @SerializedName("currency") val currency: String? = null,
)

/** Response row from POST/PATCH/GET course (subset used by the partner UI). */
data class CourseModuleDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("title") val title: String = "",
    @SerializedName("description") val description: String? = null,
    @SerializedName("duration") val duration: Int? = null,
    @SerializedName("moduleType") val moduleType: String = "theory",
    @SerializedName("order") val order: Int? = null,
)

data class CourseModuleWriteDto(
    val id: String? = null,
    val title: String,
    val description: String? = null,
    val duration: Int = 1,
    val moduleType: String = "theory",
    val order: Int = 0,
)

data class CourseRemoteDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("level") val level: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    @SerializedName("duration") val duration: Int? = null,
    @SerializedName("maxParticipants") val maxParticipants: Int? = null,
    @SerializedName("trainingSystems") val trainingSystems: List<String>? = null,
    @SerializedName("modules") val modules: List<CourseModuleDto>? = null,
    @SerializedName("prerequisites") val prerequisites: List<String>? = null,
    @SerializedName("instructorIds") val instructorIds: List<String>? = null,
    @SerializedName("priceAmount") val priceAmount: Double? = null,
    @SerializedName("currency") val currency: String? = null,
    @SerializedName("updatedAt") val updatedAt: String? = null,
)

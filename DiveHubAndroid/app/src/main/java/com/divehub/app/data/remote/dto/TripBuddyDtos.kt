package com.divehub.app.data.remote.dto

import com.divehub.app.localization.diverFallbackLabel
import com.google.gson.annotations.SerializedName

data class TripBuddyMatchDto(
    @SerializedName("userId") val userId: String,
    @SerializedName("displayName") val displayName: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("username") val username: String? = null,
    @SerializedName("destination") val destination: String? = null,
    @SerializedName("dateFrom") val dateFrom: String? = null,
    @SerializedName("dateTo") val dateTo: String? = null,
    @SerializedName("certificationLevel") val certificationLevel: String? = null,
    @SerializedName("totalDivesRange") val totalDivesRange: String? = null,
    @SerializedName("diveCount") val diveCount: Int? = null,
    @SerializedName("languages") val languages: List<String>? = null,
    @SerializedName("interests") val interests: List<String>? = null,
    @SerializedName("about") val about: String? = null,
    @SerializedName("shareRoom") val shareRoom: Boolean? = null,
    @SerializedName("matchPercent") val matchPercent: Int? = null,
    @SerializedName("overlappingLanguages") val overlappingLanguages: List<String>? = null,
    @SerializedName("overlappingInterests") val overlappingInterests: List<String>? = null,
)

data class TripBuddyListResponseDto(
    @SerializedName("mine") val mine: TripBuddyMatchDto? = null,
    @SerializedName("matches") val matches: List<TripBuddyMatchDto>? = null,
)

data class UpsertTripBuddyRequestDto(
    @SerializedName("destination") val destination: String? = null,
    @SerializedName("dateFrom") val dateFrom: String? = null,
    @SerializedName("dateTo") val dateTo: String? = null,
    @SerializedName("certificationLevel") val certificationLevel: String? = null,
    @SerializedName("totalDivesRange") val totalDivesRange: String? = null,
    @SerializedName("languages") val languages: List<String> = emptyList(),
    @SerializedName("interests") val interests: List<String> = emptyList(),
    @SerializedName("about") val about: String? = null,
    @SerializedName("shareRoom") val shareRoom: Boolean = false,
)

/** iOS `BuddySearchIntent` — place + dates, not tied to commercial trips. */
data class BuddySearchIntentDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("userId") val userId: String,
    @SerializedName("place") val place: String? = null,
    @SerializedName("dateFrom") val dateFrom: String? = null,
    @SerializedName("dateTo") val dateTo: String? = null,
    @SerializedName("certificationLevel") val certificationLevel: String? = null,
    @SerializedName("diveCount") val diveCount: Int? = null,
    @SerializedName("languages") val languages: List<String>? = null,
    @SerializedName("interests") val interests: List<String>? = null,
    @SerializedName("status") val status: String? = null,
)

data class BuddySearchUserDto(
    @SerializedName("id") val id: String,
    @SerializedName("email") val email: String? = null,
    @SerializedName("username") val username: String? = null,
    @SerializedName("firstName") val firstName: String? = null,
    @SerializedName("lastName") val lastName: String? = null,
    @SerializedName("avatarUrl") val avatarUrl: String? = null,
    @SerializedName("certificationLevel") val certificationLevel: String? = null,
    @SerializedName("totalDives") val totalDives: Int? = null,
    @SerializedName("language") val language: String? = null,
    @SerializedName("countryCode") val countryCode: String? = null,
) {
    fun displayName(): String {
        val fn = firstName?.trim().orEmpty()
        val ln = lastName?.trim().orEmpty()
        return when {
            fn.isNotEmpty() && ln.isNotEmpty() -> "$fn $ln"
            fn.isNotEmpty() -> fn
            ln.isNotEmpty() -> ln
            !username.isNullOrBlank() -> username.trim()
            else -> diverFallbackLabel()
        }
    }
}

data class BuddySearchMatchNestedDto(
    @SerializedName("score") val score: Int? = null,
    @SerializedName("search") val search: BuddySearchIntentDto,
    @SerializedName("user") val user: BuddySearchUserDto? = null,
)

data class BuddySearchMeResponseDto(
    @SerializedName("search") val search: BuddySearchIntentDto? = null,
)

data class BuddySearchListResponseDto(
    @SerializedName("mine") val mine: BuddySearchIntentDto? = null,
    @SerializedName("search") val search: BuddySearchIntentDto? = null,
    @SerializedName("matchCount") val matchCount: Int? = null,
    @SerializedName("matches") val matches: List<BuddySearchMatchNestedDto>? = null,
) {
    fun resolvedMine(): BuddySearchIntentDto? = mine ?: search
}

data class UpsertBuddySearchRequestDto(
    @SerializedName("place") val place: String,
    @SerializedName("dateFrom") val dateFrom: String,
    @SerializedName("dateTo") val dateTo: String,
    @SerializedName("certificationLevel") val certificationLevel: String? = null,
    @SerializedName("diveCount") val diveCount: Int? = null,
    @SerializedName("languages") val languages: List<String> = emptyList(),
    @SerializedName("interests") val interests: List<String> = emptyList(),
)

data class BuddyListingFilters(
    val country: String = "",
    val region: String = "",
    val filterByDates: Boolean = false,
    val dateFrom: String? = null,
    val dateTo: String? = null,
    val certificationLevel: String = "",
    val languages: Set<String> = emptySet(),
    val interests: Set<String> = emptySet(),
) {
    fun composedPlace(): String =
        TripBuddyCatalog.formatDestination(country, region).orEmpty()

    fun isActive(): Boolean =
        composedPlace().isNotEmpty() ||
            filterByDates ||
            certificationLevel.isNotEmpty() ||
            languages.isNotEmpty() ||
            interests.isNotEmpty()

    fun activeCount(): Int {
        var n = 0
        if (composedPlace().isNotEmpty()) n++
        if (filterByDates) n++
        if (certificationLevel.isNotEmpty()) n++
        if (languages.isNotEmpty()) n++
        if (interests.isNotEmpty()) n++
        return n
    }
}

fun BuddySearchIntentDto.toUiMatch(): TripBuddyMatchDto = TripBuddyMatchDto(
    userId = userId,
    destination = place,
    dateFrom = dateFrom,
    dateTo = dateTo,
    certificationLevel = certificationLevel,
    totalDivesRange = TripBuddyCatalog.rangeCode(diveCount),
    diveCount = diveCount,
    languages = languages,
    interests = interests,
)

fun BuddySearchMatchNestedDto.toUiMatch(): TripBuddyMatchDto = TripBuddyMatchDto(
    userId = user?.id ?: search.userId,
    displayName = user?.displayName(),
    avatarUrl = user?.avatarUrl,
    username = user?.username,
    destination = search.place,
    dateFrom = search.dateFrom,
    dateTo = search.dateTo,
    certificationLevel = search.certificationLevel ?: user?.certificationLevel,
    totalDivesRange = TripBuddyCatalog.rangeCode(search.diveCount),
    diveCount = search.diveCount ?: user?.totalDives,
    languages = search.languages,
    interests = search.interests,
    matchPercent = score?.takeIf { it > 0 },
)

object TripBuddyCatalog {
    val languageCodes = listOf("en", "ru", "es", "fr", "de", "zh", "ar", "it", "th", "id")

    fun formatDestination(country: String, region: String): String? {
        val countryName = country.trim()
        val regionName = region.trim()
        val value = when {
            regionName.isNotEmpty() && countryName.isNotEmpty() -> "$regionName, $countryName"
            countryName.isNotEmpty() -> countryName
            else -> regionName
        }.take(120).trim()
        return value.takeIf { it.isNotEmpty() }
    }

    fun parseDestination(
        raw: String?,
        countries: List<String>,
        displayLocale: java.util.Locale,
    ): Pair<String, String> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return "" to ""
        com.divehub.app.util.CountryDisplayNames.resolveCountry(trimmed, countries, displayLocale)?.let {
            return it to ""
        }
        val parts = trimmed.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size >= 2) {
            com.divehub.app.util.CountryDisplayNames.resolveCountry(parts.last(), countries, displayLocale)?.let {
                return it to parts.dropLast(1).joinToString(", ")
            }
            com.divehub.app.util.CountryDisplayNames.resolveCountry(parts.first(), countries, displayLocale)?.let {
                return it to parts.drop(1).joinToString(", ")
            }
        }
        return "" to trimmed
    }

    fun displayDestination(
        raw: String?,
        countries: List<String>,
        displayLocale: java.util.Locale,
    ): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val pool = countries.ifEmpty { com.divehub.app.util.CountryDisplayNames.fallbackEnglishNames() }
        val (country, region) = parseDestination(trimmed, pool, displayLocale)
        if (country.isEmpty()) return trimmed
        val countryLabel = com.divehub.app.util.CountryDisplayNames.localized(country, displayLocale)
        return if (region.isEmpty()) countryLabel else "$region, $countryLabel"
    }

    fun diveCount(fromRange: String): Int? = when (fromRange) {
        "0" -> 0
        "1_10" -> 10
        "11_25" -> 25
        "26_50" -> 50
        "51_100" -> 100
        "100_PLUS" -> 120
        else -> null
    }

    fun rangeCode(count: Int?): String? {
        if (count == null) return null
        return when (count) {
            0 -> "0"
            in 1..10 -> "1_10"
            in 11..25 -> "11_25"
            in 26..50 -> "26_50"
            in 51..100 -> "51_100"
            else -> if (count > 100) "100_PLUS" else null
        }
    }
}

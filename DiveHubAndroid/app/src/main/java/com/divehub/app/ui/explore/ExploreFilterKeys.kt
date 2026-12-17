package com.divehub.app.ui.explore

import com.divehub.app.data.remote.dto.ExploreDiveSite

/** Canonical filter keys (match iOS `DiveSiteType` / `DifficultyLevel` raw values). */
object ExploreFilterKeys {
    const val TYPE_REEF = "reef"
    const val TYPE_WRECK = "wreck"
    const val TYPE_WALL = "wall"
    const val TYPE_CAVE = "cave"
    const val TYPE_DRIFT = "drift"
    const val TYPE_SHORE = "shore"
    const val TYPE_BOAT = "boat"
    const val TYPE_OTHER = "other"

    /** iOS `DiveSiteType.allCases` sorted by rawValue. */
    val CANONICAL_SITE_TYPES = listOf(
        TYPE_BOAT, TYPE_CAVE, TYPE_DRIFT, TYPE_OTHER,
        TYPE_REEF, TYPE_SHORE, TYPE_WALL, TYPE_WRECK,
    )

    const val DIFF_BEGINNER = "beginner"
    const val DIFF_INTERMEDIATE = "intermediate"
    const val DIFF_ADVANCED = "advanced"
    const val DIFF_EXPERT = "expert"

    const val CENTER_NITROX = "nitrox"
    const val CENTER_STANDARD = "standard"
    const val CENTER_PADI = "PADI"
    const val CENTER_SSI = "SSI"
    const val CENTER_CMAS = "CMAS"
    const val CENTER_SDI = "SDI"
    const val CENTER_TDI = "TDI"

    /** Same catalog as iOS `CatalogContactFormatting.knownTrainingSystems`. */
    val KNOWN_TRAINING_SYSTEMS = listOf(
        "PADI", "SSI", "NAUI", "CMAS", "BSAC", "SDI", "TDI",
        "RAID", "GUE", "IANTD", "ANDI", "NDL", "ISO", "WRSTC", "PSA",
    )

    /** Splits `"ISO PADI"` / `"PADI/SSI"` the same way as iOS `trainingSystemTokens`. */
    fun trainingSystemTokens(raw: String?): List<String> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return emptyList()
        val knownMap = KNOWN_TRAINING_SYSTEMS.associateBy { it.lowercase() }
        val chunks = trimmed.split(',', ';', '/', '|').map { it.trim() }.filter { it.isNotEmpty() }
        val tokens = mutableListOf<String>()
        for (chunk in chunks) {
            val exact = knownMap[chunk.lowercase()]
            if (exact != null) {
                tokens += exact
                continue
            }
            val words = chunk.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.size > 1 && words.all { knownMap.containsKey(it.lowercase()) }) {
                tokens += words.mapNotNull { knownMap[it.lowercase()] }
            } else {
                tokens += chunk
            }
        }
        return tokens
    }

    const val SHOP_GEAR = "gear"
    const val SHOP_RENTAL = "rental"
    const val SHOP_SERVICE = "service"
    const val SHOP_STORE = "store"
}

private fun normalizeFilterToken(value: String): String =
    value.trim().lowercase().replace('_', ' ').replace('-', ' ')

/** Match dive-site type filter against API / model values (Reef, reef, etc.). */
fun ExploreDiveSite.matchesDiveTypeFilter(filterKey: String): Boolean {
    val key = normalizeFilterToken(filterKey)
    val siteType = normalizeFilterToken(diveType)
    return siteType == key || siteType.startsWith(key)
}

/** Match difficulty filter against model values (Beginner, beginner, etc.). */
fun ExploreDiveSite.matchesDifficultyFilter(filterKey: String): Boolean {
    return normalizeFilterToken(difficulty) == normalizeFilterToken(filterKey)
}

fun ExploreDiveSite.matchesCenterNitroxFilter(): Boolean {
    return normalizeFilterToken(difficulty).contains(ExploreFilterKeys.CENTER_NITROX)
}

fun ExploreDiveSite.matchesCenterStandardFilter(): Boolean {
    val d = normalizeFilterToken(difficulty)
    return d.contains(ExploreFilterKeys.CENTER_STANDARD) || !d.contains(ExploreFilterKeys.CENTER_NITROX)
}

fun ExploreDiveSite.matchesCertificationAgencyFilter(agency: String): Boolean {
    val needle = agency.trim()
    if (needle.isEmpty()) return true
    val hay = certificationAgency?.trim().orEmpty()
    if (hay.isEmpty()) return false
    if (hay.contains(needle, ignoreCase = true)) return true
    return ExploreFilterKeys.trainingSystemTokens(hay).any { it.equals(needle, ignoreCase = true) }
}

fun ExploreDiveSite.matchesShopTypeFilter(filterKey: String): Boolean {
    return normalizeFilterToken(diveType).contains(normalizeFilterToken(filterKey))
}

fun ExploreDiveSite.matchesShopServiceFilter(): Boolean {
    return normalizeFilterToken(difficulty).contains(ExploreFilterKeys.SHOP_SERVICE)
}

fun ExploreDiveSite.matchesShopStoreFilter(): Boolean {
    val d = normalizeFilterToken(difficulty)
    return d.contains(ExploreFilterKeys.SHOP_STORE) || !d.contains(ExploreFilterKeys.SHOP_SERVICE)
}

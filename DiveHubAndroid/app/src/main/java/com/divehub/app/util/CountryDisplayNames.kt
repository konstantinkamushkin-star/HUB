package com.divehub.app.util

import android.icu.text.Transliterator
import java.text.Normalizer
import java.util.Locale

/**
 * Maps backend English country names to localized display labels (same idea as iOS `CountryLocalizationHelper`).
 */
object CountryDisplayNames {
    /** BCP-47 tag → [Locale] without [Locale.forLanguageTag] (API 21+). */
    fun localeForLanguageTag(tag: String): Locale {
        val normalized = tag.trim().ifBlank { "ru" }.replace('_', '-')
        val parts = normalized.split('-')
        return when {
            parts.size >= 2 -> Locale(parts[0], parts[1].substringBefore('#'))
            parts.isNotEmpty() -> Locale(parts[0])
            else -> Locale.getDefault()
        }
    }

    private val englishNameToIso: Map<String, String> by lazy {
        val map = mutableMapOf<String, String>()
        for (iso in Locale.getISOCountries()) {
            val english = Locale("", iso).getDisplayCountry(Locale.ENGLISH)
            if (english.isNotBlank()) {
                registerAlias(map, english, iso)
            }
        }
        overrides.forEach { (name, iso) -> registerAlias(map, name, iso) }
        map
    }

    /**
     * Backend / Google Places spellings that differ from [Locale.ENGLISH] display names
     * (e.g. `Antigua & Barbuda`, `St. Lucia`, `Caribbean Netherlands`).
     */
    private val overrides = mapOf(
        // Ireland
        "éire / ireland" to "IE",
        "éire/ireland" to "IE",
        "eire / ireland" to "IE",
        "éire" to "IE",
        "eire" to "IE",
        // Native / alternate country names
        "españa" to "ES",
        "espana" to "ES",
        "hrvatska" to "HR",
        "italia" to "IT",
        "new zealand / aotearoa" to "NZ",
        "new zealand/aotearoa" to "NZ",
        "aotearoa" to "NZ",
        "norge" to "NO",
        "österreich" to "AT",
        "osterreich" to "AT",
        "papua niugini" to "PG",
        "russian federation" to "RU",
        "россия" to "RU",
        "russia" to "RU",
        "schweiz/suisse/svizzera/svizra" to "CH",
        "schweiz" to "CH",
        "suisse" to "CH",
        "svizzera" to "CH",
        "viti" to "FJ",
        "türkiye" to "TR",
        "turkiye" to "TR",
        "turkey" to "TR",
        // Common English aliases
        "south korea" to "KR",
        "north korea" to "KP",
        "iran" to "IR",
        "syria" to "SY",
        "taiwan" to "TW",
        "hong kong" to "HK",
        "macau" to "MO",
        "macao" to "MO",
        "vietnam" to "VN",
        "viet nam" to "VN",
        "laos" to "LA",
        "moldova" to "MD",
        "czech republic" to "CZ",
        "czechia" to "CZ",
        "ivory coast" to "CI",
        "côte d'ivoire" to "CI",
        "cote d'ivoire" to "CI",
        "cape verde" to "CV",
        "cabo verde" to "CV",
        "eswatini" to "SZ",
        "swaziland" to "SZ",
        "north macedonia" to "MK",
        "myanmar" to "MM",
        "burma" to "MM",
        "timor-leste" to "TL",
        "east timor" to "TL",
        "micronesia" to "FM",
        "united states" to "US",
        "usa" to "US",
        "united kingdom" to "GB",
        "uk" to "GB",
        "uae" to "AE",
        "united arab emirates" to "AE",
        // Catalog variants: & / St. / abbreviated forms from dive-site imports
        "antigua & barbuda" to "AG",
        "st. kitts & nevis" to "KN",
        "st kitts & nevis" to "KN",
        "st. lucia" to "LC",
        "st lucia" to "LC",
        "st. vincent & grenadines" to "VC",
        "st vincent & grenadines" to "VC",
        "trinidad & tobago" to "TT",
        "são tomé & príncipe" to "ST",
        "sao tome & principe" to "ST",
        // Territories / regions in API that are not plain ISO English names
        "bonaire" to "BQ",
        "caribbean netherlands" to "BQ",
        "sint maarten" to "SX",
        "st. maarten" to "SX",
        "british virgin islands" to "VG",
        "u.s. virgin islands" to "VI",
        "us virgin islands" to "VI",
        "puerto rico" to "PR",
        "french polynesia" to "PF",
        "new caledonia" to "NC",
        "réunion" to "RE",
        "reunion" to "RE",
        "guadeloupe" to "GP",
        "martinique" to "MQ",
        "bermuda" to "BM",
        "cayman islands" to "KY",
        "cook islands" to "CK",
        "aruba" to "AW",
        "curaçao" to "CW",
        "curacao" to "CW",
        "saint martin" to "MF",
        "saint lucia" to "LC",
        "saint kitts and nevis" to "KN",
    )

    private fun normalize(name: String): String =
        name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    /** Fold `&` → `and`, `St.` → `Saint`, strip accents — matches catalog import spellings. */
    private fun canonicalCountryKey(name: String): String {
        val folded = normalize(name)
            .replace("&", "and")
            .replace(Regex("""\bst\.?\b"""), "saint")
            .replace(Regex("""[^\p{L}\p{N} ]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return stripDiacritics(folded)
    }

    private fun stripDiacritics(value: String): String {
        val nfd = Normalizer.normalize(value, Normalizer.Form.NFD)
        return nfd.replace(Regex("\\p{Mn}+"), "")
    }

    private fun registerAlias(map: MutableMap<String, String>, alias: String, iso: String) {
        if (alias.isBlank()) return
        map[normalize(alias)] = iso
        map[canonicalCountryKey(alias)] = iso
    }

    private fun isoForStoredName(storedName: String): String? {
        val trimmed = storedName.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length == 2) {
            return trimmed.uppercase(Locale.ROOT)
        }
        val keys = listOf(normalize(trimmed), canonicalCountryKey(trimmed))
        for (key in keys) {
            englishNameToIso[key]?.let { return it }
        }
        return null
    }

    fun localized(storedName: String, displayLocale: Locale = Locale.getDefault()): String {
        val trimmed = storedName.trim()
        if (trimmed.isEmpty()) return trimmed

        isoForStoredName(trimmed)?.let { iso ->
            Locale("", iso).getDisplayCountry(displayLocale).takeIf { it.isNotBlank() }?.let { return it }
        }

        val storedKeys = setOf(normalize(trimmed), canonicalCountryKey(trimmed))
        for (iso in Locale.getISOCountries()) {
            val localized = Locale("", iso).getDisplayCountry(displayLocale)
            if (normalize(localized) in storedKeys || canonicalCountryKey(localized) in storedKeys) {
                return localized
            }
        }

        return trimmed
    }

    fun fallbackEnglishNames(): List<String> =
        Locale.getISOCountries().mapNotNull { iso ->
            Locale("", iso).getDisplayCountry(Locale.ENGLISH).takeIf { it.isNotBlank() }
        }.distinct().sorted()

    /** Search match for country/region pickers: "ин" → Indonesia, "Ба" → Bali. */
    fun matchesQuery(
        storedName: String,
        query: String,
        displayLocale: Locale = Locale.getDefault(),
        displayName: String? = null,
    ): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        val display = displayName ?: localized(storedName, displayLocale)
        if (display.contains(q, ignoreCase = true) || storedName.contains(q, ignoreCase = true)) {
            return true
        }
        val latinQ = toLatin(q)
        if (latinQ.isEmpty()) return false
        return toLatin(display).contains(latinQ) || toLatin(storedName).contains(latinQ)
    }

    fun resolveCountry(
        input: String,
        knownCountries: List<String>,
        displayLocale: Locale = Locale.getDefault(),
    ): String? {
        val query = input.trim()
        if (query.isEmpty()) return null
        val queryKeys = setOf(normalize(query), canonicalCountryKey(query))
        if (query.length == 2) {
            val english = Locale("", query.uppercase(Locale.ROOT)).getDisplayCountry(Locale.ENGLISH)
            knownCountries.firstOrNull { it.equals(english, ignoreCase = true) }?.let { return it }
        }
        return knownCountries.firstOrNull { stored ->
            stored.equals(query, ignoreCase = true) ||
                localized(stored, displayLocale).equals(query, ignoreCase = true) ||
                normalize(stored) in queryKeys ||
                canonicalCountryKey(stored) in queryKeys
        }
    }

    private fun toLatin(value: String): String {
        val transformed = try {
            latinTransliterator.transliterate(value)
        } catch (_: Throwable) {
            value
        }
        return transformed.lowercase(Locale.ROOT)
    }

    private val latinTransliterator: Transliterator by lazy {
        try {
            Transliterator.getInstance("Any-Latin; NFD; [:Nonspacing Mark:] Remove; NFC")
        } catch (_: Throwable) {
            Transliterator.getInstance("Any-Latin")
        }
    }
}

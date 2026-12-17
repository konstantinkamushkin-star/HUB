package com.divehub.app.util

import com.divehub.app.localization.AppLocale
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Formats Nest/Postgres ISO timestamps for UI (matches iOS abbreviated date + short time).
 * Uses [AppLocale] so dates follow the in-app language (not the device en-US default).
 */
fun formatIsoDateTime(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val zone = ZoneId.systemDefault()
    val locale = AppLocale.locale()
    val formatter = DateTimeFormatter
        .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale)
    return runCatching {
        Instant.parse(raw).atZone(zone).format(formatter)
    }.recoverCatching {
        // "2026-06-30 14:36:59.713" / without Z
        val normalized = raw.trim().replace(' ', 'T')
        val instant = runCatching { Instant.parse(normalized) }.getOrElse {
            LocalDateTime.parse(normalized.substringBefore('.').take(19))
                .atZone(zone)
                .toInstant()
        }
        instant.atZone(zone).format(formatter)
    }.getOrElse { raw }
}

/**
 * Date-only display for API fields that may be `yyyy-MM-dd` or full ISO (`…T00:00:00.000Z`).
 * Never show raw ISO in the UI.
 */
fun formatIsoDate(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val locale = AppLocale.locale()
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val date = parseIsoLocalDate(raw) ?: return raw.trim()
    return date.format(formatter)
}

/** Parse `yyyy-MM-dd` or ISO instant/datetime into a calendar date (local zone for instants). */
fun parseIsoLocalDate(raw: String?): LocalDate? {
    if (raw.isNullOrBlank()) return null
    val s = raw.trim()
    return runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
        ?: runCatching { Instant.parse(s).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrNull()
        ?: runCatching {
            val normalized = s.replace(' ', 'T')
            Instant.parse(normalized).atZone(ZoneId.systemDefault()).toLocalDate()
        }.getOrNull()
}

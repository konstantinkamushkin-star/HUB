package com.divehub.app.util

import java.time.Instant
import java.time.format.DateTimeParseException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Coarse “last updated” labels for friend / discover map pins
 * (just now → ~30 min → hours → days → weeks → months).
 */
object RelativeLocationAge {
    fun phrase(
        sinceIso: String?,
        nowMs: Long = System.currentTimeMillis(),
        justNow: String,
        about30Min: String,
        about1Hour: String,
        aboutHours: (Int) -> String,
        about1Day: String,
        aboutDays: (Int) -> String,
        aboutWeeks: (Int) -> String,
        aboutMonths: (Int) -> String,
    ): String? {
        val sinceMs = parseIsoMs(sinceIso) ?: return null
        val seconds = max(0L, (nowMs - sinceMs) / 1000L)
        val minutes = (seconds / 60.0).roundToInt()

        if (minutes < 20) return justNow
        if (minutes < 45) return about30Min

        val hours = (seconds / 3600.0).roundToInt()
        if (hours < 2) return about1Hour
        if (hours < 20) return aboutHours(hours)

        val days = (seconds / 86_400.0).roundToInt()
        if (days < 2) return about1Day
        if (days < 11) return aboutDays(days)

        val weeks = max(1, (days / 7.0).roundToInt())
        if (weeks < 5) return aboutWeeks(weeks)

        val months = max(1, (days / 30.0).roundToInt())
        return aboutMonths(months)
    }

    fun subtitle(
        distanceKm: Double?,
        updatedAtIso: String?,
        updatedPrefix: String,
        justNow: String,
        about30Min: String,
        about1Hour: String,
        aboutHours: (Int) -> String,
        about1Day: String,
        aboutDays: (Int) -> String,
        aboutWeeks: (Int) -> String,
        aboutMonths: (Int) -> String,
    ): String {
        val parts = mutableListOf<String>()
        if (distanceKm != null) {
            parts += "%.1f km".format(distanceKm)
        }
        phrase(
            sinceIso = updatedAtIso,
            justNow = justNow,
            about30Min = about30Min,
            about1Hour = about1Hour,
            aboutHours = aboutHours,
            about1Day = about1Day,
            aboutDays = aboutDays,
            aboutWeeks = aboutWeeks,
            aboutMonths = aboutMonths,
        )?.let { age ->
            parts += "$updatedPrefix $age"
        }
        return parts.joinToString(" · ")
    }

    private fun parseIsoMs(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        return try {
            Instant.parse(value).toEpochMilli()
        } catch (_: DateTimeParseException) {
            // Some backends omit Z / use offset formats Instant.parse may reject.
            runCatching {
                Instant.parse(value.replace(" ", "T").let {
                    if (it.endsWith("Z") || it.contains('+') || Regex("[+-]\\d{2}:\\d{2}$").containsMatchIn(it)) {
                        it
                    } else {
                        "${it}Z"
                    }
                }).toEpochMilli()
            }.getOrNull()
        }
    }
}

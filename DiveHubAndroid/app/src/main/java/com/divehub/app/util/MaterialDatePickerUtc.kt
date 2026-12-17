package com.divehub.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Material3 [androidx.compose.material3.DatePicker] stores selected days as
 * UTC-midnight epoch millis. Decode/format with [ZoneOffset.UTC] so western
 * timezones do not shift the calendar day relative to what the user tapped
 * (and relative to PaymentIntent `bookingDate` metadata).
 */
object MaterialDatePickerUtc {
    fun toLocalDate(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

    fun formatIso(millis: Long): String =
        toLocalDate(millis).format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun format(millis: Long, pattern: String): String =
        toLocalDate(millis).format(DateTimeFormatter.ofPattern(pattern))

    /** UTC midnight for "today" — same representation DatePicker uses. */
    fun todayUtcMidnightMillis(): Long =
        LocalDate.now(ZoneOffset.UTC)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
}

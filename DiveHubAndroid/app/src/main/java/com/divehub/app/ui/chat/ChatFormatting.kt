package com.divehub.app.ui.chat

import com.divehub.app.localization.AppLocale
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

fun formatMessageTime(createdAt: String?): String {
    if (createdAt.isNullOrBlank()) return ""
    return runCatching {
        val instant = java.time.Instant.parse(createdAt)
        val zoned = instant.atZone(java.time.ZoneId.systemDefault())
        DateTimeFormatter.ofPattern("HH:mm").format(zoned)
    }.getOrElse {
        if (createdAt.length >= 16) createdAt.substring(11, 16) else ""
    }
}

fun formatMessageDateLabel(
    createdAt: String,
    todayLabel: String,
    yesterdayLabel: String,
): String {
    return runCatching {
        val instant = java.time.Instant.parse(createdAt)
        val date = instant.atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val today = java.time.LocalDate.now()
        when (date) {
            today -> todayLabel
            today.minusDays(1) -> yesterdayLabel
            else -> date.format(
                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(AppLocale.locale()),
            )
        }
    }.getOrElse { "" }
}

package com.divehub.app.util

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object DiveLogTitle {
    fun resolve(
        customTitle: String?,
        reefOrSite: String?,
        date: LocalDate,
        diveNumber: Int = 1,
        fallbackFormat: String = "Dive %d",
        locale: Locale = Locale.getDefault(),
    ): String {
        val custom = customTitle?.trim().orEmpty()
        if (custom.isNotEmpty()) return custom

        val reef = reefOrSite?.trim().orEmpty()
        val dateText = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        if (reef.isNotEmpty()) return "$reef · $dateText"

        return fallbackFormat.format(diveNumber.coerceAtLeast(1))
    }
}

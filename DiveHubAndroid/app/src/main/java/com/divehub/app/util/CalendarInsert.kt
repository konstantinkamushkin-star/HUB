package com.divehub.app.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.CalendarContract
import androidx.core.content.FileProvider
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.TimeZone

/**
 * Opens the system calendar insert UI for a timed event.
 * Avoids [Intent.createChooser] with [Intent.ACTION_INSERT] — that often makes Google Calendar
 * show a generic "Sync error" on emulators / accounts without a writable calendar.
 * Falls back to a shared `.ics` file when no calendar activity handles insert.
 */
fun openCalendarEventInsert(
    context: Context,
    title: String,
    description: String,
    beginMillis: Long,
    endMillis: Long,
): CalendarInsertResult {
    if (endMillis <= beginMillis) {
        return CalendarInsertResult.Failed("Invalid event time range")
    }
    val insert = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, title)
        putExtra(CalendarContract.Events.DESCRIPTION, description)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMillis)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        putExtra(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        putExtra(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
    }
    val starter = context.findActivityOrSelf()
    if (starter !is Activity) {
        insert.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        starter.startActivity(insert)
        CalendarInsertResult.OpenedEditor
    } catch (_: ActivityNotFoundException) {
        shareIcsFallback(starter, title, description, beginMillis, endMillis)
    } catch (_: SecurityException) {
        shareIcsFallback(starter, title, description, beginMillis, endMillis)
    } catch (e: Exception) {
        val ics = shareIcsFallback(starter, title, description, beginMillis, endMillis)
        if (ics is CalendarInsertResult.SharedIcs) ics
        else CalendarInsertResult.Failed(e.message ?: "Calendar error")
    }
}

sealed class CalendarInsertResult {
    data object OpenedEditor : CalendarInsertResult()
    data object SharedIcs : CalendarInsertResult()
    data class Failed(val message: String) : CalendarInsertResult()
}

private fun shareIcsFallback(
    context: Context,
    title: String,
    description: String,
    beginMillis: Long,
    endMillis: Long,
): CalendarInsertResult {
    return runCatching {
        val ics = buildIcs(title, description, beginMillis, endMillis)
        val dir = File(context.cacheDir, "calendar").apply { mkdirs() }
        val file = File(dir, "divehub-booking.ics")
        file.writeText(ics, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "text/calendar")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/calendar"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(send, title).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
        CalendarInsertResult.SharedIcs
    }.getOrElse { e ->
        CalendarInsertResult.Failed(e.message ?: "Calendar error")
    }
}

private fun buildIcs(
    title: String,
    description: String,
    beginMillis: Long,
    endMillis: Long,
): String {
    val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    val stamp = fmt.format(Instant.now())
    val start = fmt.format(Instant.ofEpochMilli(beginMillis))
    val end = fmt.format(Instant.ofEpochMilli(endMillis))
    fun esc(s: String) = s
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\n", "\\n")
    return buildString {
        appendLine("BEGIN:VCALENDAR")
        appendLine("VERSION:2.0")
        appendLine("PRODID:-//DiveHub//Booking//EN")
        appendLine("CALSCALE:GREGORIAN")
        appendLine("METHOD:PUBLISH")
        appendLine("BEGIN:VEVENT")
        appendLine("UID:divehub-${beginMillis}@dive-hub.ru")
        appendLine("DTSTAMP:$stamp")
        appendLine("DTSTART:$start")
        appendLine("DTEND:$end")
        appendLine("SUMMARY:${esc(title)}")
        appendLine("DESCRIPTION:${esc(description)}")
        appendLine("END:VEVENT")
        appendLine("END:VCALENDAR")
    }
}

private fun Context.findActivityOrSelf(): Context {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return this
}

/** Parse booking date + startTime into epoch millis (device zone). */
fun bookingEventStartMillis(dateRaw: String, startTimeRaw: String?): Long? {
    val date = runCatching {
        when {
            dateRaw.contains("T") -> java.time.OffsetDateTime.parse(dateRaw).toLocalDate()
            else -> java.time.LocalDate.parse(dateRaw.take(10))
        }
    }.getOrNull() ?: return null
    val raw = startTimeRaw?.trim().orEmpty()
    val (h, m) = parseClockHm(raw)
    val ldt = java.time.LocalDateTime.of(date, java.time.LocalTime.of(h, m))
    return ldt.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
}

/** End of a multi-day booking, otherwise three hours after the start. */
fun bookingEventEndMillis(dateRaw: String, startTimeRaw: String?, dateEndRaw: String?): Long? {
    val start = bookingEventStartMillis(dateRaw, startTimeRaw) ?: return null
    val endDate = dateEndRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
        runCatching {
            when {
                raw.contains("T") -> java.time.OffsetDateTime.parse(raw).toLocalDate()
                else -> java.time.LocalDate.parse(raw.take(10))
            }
        }.getOrNull()
    }
    if (endDate != null) {
        val end = endDate.atTime(23, 59)
            .atZone(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        if (end > start) return end
    }
    return start + 3 * 60 * 60 * 1000L
}

private fun parseClockHm(raw: String): Pair<Int, Int> {
    if (raw.isEmpty()) return 9 to 0
    // "09:00", "9:00:00", "09.00"
    val norm = raw.replace('.', ':')
    val parts = norm.split(':')
    val h = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull()?.coerceIn(0, 23) ?: 9
    val m = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    return h to m
}

package com.divehub.app.ui.profile

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ShareCompat
import com.divehub.app.R
import com.divehub.app.data.remote.dto.UserBookingDto
import com.divehub.app.data.remote.dto.gearLineSummary
import com.divehub.app.data.remote.dto.participantLabel
import com.divehub.app.data.remote.dto.guestBookingNotes
import com.divehub.app.ui.trips.instructorLanguageLabel
import com.divehub.app.data.remote.dto.manualCenterNoteFromNotes
import com.divehub.app.data.remote.dto.manualVerifiedPriceFromNotes
import com.divehub.app.ui.components.DetailLabelValueRow
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.util.CalendarInsertResult
import com.divehub.app.util.bookingEventEndMillis
import com.divehub.app.util.bookingEventStartMillis
import com.divehub.app.util.openCalendarEventInsert
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyBookingDetailBottomSheet(
    booking: UserBookingDto,
    onDismiss: () -> Unit,
    onOpenChat: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        BookingDetailSheetContent(
            booking = booking,
            onDismiss = onDismiss,
            onOpenChat = onOpenChat,
        )
    }
}

@Composable
private fun BookingDetailSheetContent(
    booking: UserBookingDto,
    onDismiss: () -> Unit,
    onOpenChat: () -> Unit,
) {
    val ctx = LocalContext.current
    val verifiedPrice = booking.manualVerifiedPriceFromNotes()
    val centerNote = booking.manualCenterNoteFromNotes()
    val isPending = booking.status.equals("pending", ignoreCase = true)
    val scroll = rememberScrollState()

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
    ) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = Color(0xFF2E7D32),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            if (isPending) {
                stringResource(R.string.my_bookings_sheet_sent_title)
            } else {
                stringResource(R.string.my_bookings_sheet_done_title)
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (isPending) {
                stringResource(R.string.my_bookings_sheet_sent_message)
            } else {
                stringResource(R.string.my_bookings_sheet_done_message)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(20.dp))

        IosSectionHeader(title = stringResource(R.string.my_bookings_sheet_details_section))

        if (verifiedPrice != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF2E7D32),
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    stringResource(R.string.my_bookings_sheet_verified),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF2E7D32),
                )
            }
        }

        val shortId = booking.id.take(8).uppercase(Locale.ROOT)
        val amount = booking.payment?.amount
        val currency = booking.payment?.currency?.takeIf { it.isNotBlank() } ?: "USD"
        val amountStr = if (amount != null) {
            String.format(Locale.US, "%.2f %s", amount, currency)
        } else {
            stringResource(R.string.my_bookings_amount_unknown)
        }

        IosGroupedSection {
            BookingDetailRow(stringResource(R.string.my_bookings_sheet_row_id), shortId)
            IosGroupedDivider()
            BookingDetailRow(stringResource(R.string.my_bookings_sheet_row_date), formatBookingDateLong(booking.date))
            booking.dateEnd?.takeIf { it.isNotBlank() }?.let { endRaw ->
                val end = formatBookingDateLong(endRaw)
                val start = formatBookingDateLong(booking.date)
                if (end != start) {
                    IosGroupedDivider()
                    Text(
                        stringResource(R.string.booking_end_date, end),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            IosGroupedDivider()
            BookingDetailRow(stringResource(R.string.my_bookings_sheet_row_time), booking.startTime)
            booking.diveSiteName?.trim()?.takeIf { it.isNotEmpty() }?.let { site ->
                IosGroupedDivider()
                BookingDetailRow(stringResource(R.string.booking_step_site), site)
            }
            booking.instructorName?.trim()?.takeIf { it.isNotEmpty() }?.let { instructor ->
                IosGroupedDivider()
                BookingDetailRow(stringResource(R.string.booking_step_instructor), instructor)
            }
            booking.serviceName?.trim()?.takeIf { it.isNotEmpty() }?.let { title ->
                IosGroupedDivider()
                Text(
                    stringResource(R.string.admin_bookings_detail_service, title),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            IosGroupedDivider()
            BookingDetailRow(
                stringResource(R.string.my_bookings_sheet_row_participants),
                booking.participants?.map { participantLabel(it.name, it.certificationLevel) }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
                    ?.joinToString(", ")
                    ?: booking.participantsCount?.toString()
                    ?: stringResource(R.string.my_bookings_detail_unknown),
            )
            booking.instructorPreferences?.language?.trim()?.takeIf { it.isNotEmpty() }?.let { language ->
                IosGroupedDivider()
                BookingDetailRow(
                    stringResource(R.string.booking_instructor_language),
                    instructorLanguageLabel(language) ?: language,
                )
            }
            if (booking.instructorPreferences?.privateInstructor == true) {
                IosGroupedDivider()
                Text(
                    stringResource(R.string.booking_needs_private_instructor),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            booking.instructorPreferences?.notes?.trim()?.takeIf { it.isNotEmpty() }?.let { notes ->
                IosGroupedDivider()
                BookingDetailRow(stringResource(R.string.booking_instructor_notes), notes)
            }
            guestBookingNotes(booking)?.let { notes ->
                IosGroupedDivider()
                BookingDetailRow(stringResource(R.string.booking_detail_label_notes), notes)
            }
            if (booking.equipmentRental?.required == true && booking.gearRental.gearLineSummary() == null) {
                IosGroupedDivider()
                Text(
                    stringResource(R.string.gear_rental_requested),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            booking.gearRental.gearLineSummary()?.let { gear ->
                IosGroupedDivider()
                BookingDetailRow(stringResource(R.string.gear_rental_requested), gear)
            }
            IosGroupedDivider()
            BookingDetailRow(stringResource(R.string.my_bookings_sheet_row_status), localizedBookingStatus(booking.status))
            IosGroupedDivider()
            if (verifiedPrice != null) {
                BookingDetailRow(stringResource(R.string.my_bookings_sheet_row_verified_price), verifiedPrice)
                IosGroupedDivider()
            }
            BookingDetailRow(stringResource(R.string.my_bookings_sheet_row_amount), amountStr)
            IosGroupedDivider()
            BookingDetailRow(
                stringResource(R.string.my_bookings_sheet_row_payment_method),
                localizedPaymentMethod(booking.payment?.method),
            )
            if (centerNote != null) {
                IosGroupedDivider()
                BookingDetailRow(stringResource(R.string.my_bookings_sheet_row_center_note), centerNote)
            }
        }

        Spacer(Modifier.height(20.dp))

        IosBorderedButton(
            onClick = {
                onDismiss()
                onOpenChat()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.my_bookings_sheet_open_chat))
        }
        Spacer(Modifier.height(8.dp))
        IosProminentButton(
            text = stringResource(R.string.my_bookings_sheet_add_calendar),
            onClick = { launchCalendarIntent(ctx, booking) },
        )
        Spacer(Modifier.height(8.dp))
        IosBorderedButton(
            onClick = {
                ShareCompat.IntentBuilder(ctx)
                    .setType("text/plain")
                    .setText(buildBookingShareText(ctx, booking))
                    .startChooser()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.my_bookings_sheet_share))
        }
        Spacer(Modifier.height(8.dp))
        IosBorderedButton(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.common_done))
        }
    }
}

@Composable
private fun BookingDetailRow(label: String, value: String) {
    DetailLabelValueRow(label = label, value = value)
}

@Composable
private fun localizedBookingStatus(status: String): String = when (status.lowercase(Locale.ROOT)) {
    "pending" -> stringResource(R.string.admin_bookings_status_pending)
    "quoted" -> stringResource(R.string.my_bookings_status_quoted)
    "confirmed" -> stringResource(R.string.admin_bookings_status_confirmed)
    "completed" -> stringResource(R.string.admin_bookings_status_completed)
    "cancelled" -> stringResource(R.string.admin_bookings_status_cancelled)
    "refunded" -> stringResource(R.string.my_bookings_status_refunded)
    "needs_review" -> stringResource(R.string.my_bookings_status_needs_review)
    else -> status.replaceFirstChar { c ->
        if (c.isLowerCase()) c.titlecase(Locale.getDefault()) else c.toString()
    }
}

@Composable
private fun localizedPaymentMethod(method: String?): String = when (method?.lowercase(Locale.ROOT)) {
    "online" -> stringResource(R.string.my_bookings_sheet_pay_online)
    "on_site" -> stringResource(R.string.my_bookings_sheet_pay_onsite)
    "apple_pay" -> stringResource(R.string.my_bookings_sheet_pay_apple)
    "google_pay" -> stringResource(R.string.my_bookings_sheet_pay_google)
    null, "" -> stringResource(R.string.my_bookings_detail_unknown)
    else -> method
}

private fun formatBookingDateLong(raw: String): String =
    runCatching {
        val ld: LocalDate = when {
            raw.contains("T") -> OffsetDateTime.parse(raw).toLocalDate()
            else -> LocalDate.parse(raw.take(10))
        }
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.getDefault()).format(ld)
    }.getOrElse { raw }

private fun localizedBookingStatusPlain(ctx: Context, status: String): String =
    when (status.lowercase(Locale.ROOT)) {
        "pending" -> ctx.getString(R.string.admin_bookings_status_pending)
        "quoted" -> ctx.getString(R.string.my_bookings_status_quoted)
        "confirmed" -> ctx.getString(R.string.admin_bookings_status_confirmed)
        "completed" -> ctx.getString(R.string.admin_bookings_status_completed)
        "cancelled" -> ctx.getString(R.string.admin_bookings_status_cancelled)
        "refunded" -> ctx.getString(R.string.my_bookings_status_refunded)
        "needs_review" -> ctx.getString(R.string.my_bookings_status_needs_review)
        else -> status.replaceFirstChar { c ->
            if (c.isLowerCase()) c.titlecase(Locale.getDefault()) else c.toString()
        }
    }

private fun localizedPaymentMethodPlain(ctx: Context, method: String?): String =
    when (method?.lowercase(Locale.ROOT)) {
        "online" -> ctx.getString(R.string.my_bookings_sheet_pay_online)
        "on_site" -> ctx.getString(R.string.my_bookings_sheet_pay_onsite)
        "apple_pay" -> ctx.getString(R.string.my_bookings_sheet_pay_apple)
        "google_pay" -> ctx.getString(R.string.my_bookings_sheet_pay_google)
        null, "" -> ctx.getString(R.string.my_bookings_detail_unknown)
        else -> method
    }

private fun buildBookingShareText(ctx: Context, booking: UserBookingDto): String {
    val verified = booking.manualVerifiedPriceFromNotes()
    val note = booking.manualCenterNoteFromNotes()
    val amount = booking.payment?.amount
    val currency = booking.payment?.currency?.takeIf { it.isNotBlank() } ?: "USD"
    val amountStr = if (amount != null) {
        String.format(Locale.US, "%.2f %s", amount, currency)
    } else {
        ctx.getString(R.string.my_bookings_amount_unknown)
    }
    val participantsStr = booking.participantsCount?.toString()
        ?: ctx.getString(R.string.my_bookings_detail_unknown)
    return buildString {
        appendLine(ctx.getString(R.string.my_bookings_share_doc_title))
        appendLine()
        appendLine(
            ctx.getString(
                R.string.my_bookings_share_line_full_id,
                booking.id.take(8).uppercase(Locale.US),
            ),
        )
        appendLine(
            ctx.getString(
                R.string.my_bookings_share_line_status,
                localizedBookingStatusPlain(ctx, booking.status),
            ),
        )
        appendLine(ctx.getString(R.string.my_bookings_share_line_date, formatBookingDateLong(booking.date)))
        appendLine(ctx.getString(R.string.my_bookings_share_line_time, booking.startTime))
        appendLine(ctx.getString(R.string.my_bookings_share_line_participants, participantsStr))
        booking.diveCenterName?.trim()?.takeIf { it.isNotEmpty() }?.let { center ->
            appendLine(ctx.getString(R.string.my_bookings_share_line_center, center))
        }
        booking.serviceName?.trim()?.takeIf { it.isNotEmpty() }?.let { title ->
            appendLine(ctx.getString(R.string.admin_bookings_detail_service, title))
        }
        appendLine(ctx.getString(R.string.my_bookings_share_line_amount, amountStr))
        appendLine(
            ctx.getString(
                R.string.my_bookings_share_line_payment,
                localizedPaymentMethodPlain(ctx, booking.payment?.method),
            ),
        )
        if (verified != null) {
            appendLine(ctx.getString(R.string.my_bookings_share_line_verified_price, verified))
        }
        if (note != null) {
            appendLine(ctx.getString(R.string.my_bookings_share_line_center_note, note))
        }
    }.trimEnd()
}

private fun launchCalendarIntent(ctx: Context, booking: UserBookingDto) {
    val start = bookingEventStartMillis(booking.date, booking.startTime)
    if (start == null) {
        Toast.makeText(ctx, ctx.getString(R.string.my_bookings_calendar_bad_date), Toast.LENGTH_LONG).show()
        return
    }
    val end = bookingEventEndMillis(booking.date, booking.startTime, booking.dateEnd) ?: (start + 3 * 60 * 60 * 1000L)
    val title = booking.serviceName?.trim()?.takeIf { it.isNotEmpty() }
        ?: booking.diveCenterName?.trim()?.takeIf { it.isNotEmpty() }
        ?: ctx.getString(R.string.my_bookings_calendar_event_title)
    when (
        openCalendarEventInsert(
            context = ctx,
            title = title,
            description = buildBookingShareText(ctx, booking),
            beginMillis = start,
            endMillis = end,
        )
    ) {
        CalendarInsertResult.OpenedEditor -> Unit
        CalendarInsertResult.SharedIcs ->
            Toast.makeText(ctx, ctx.getString(R.string.my_bookings_calendar_ics_shared), Toast.LENGTH_LONG).show()
        is CalendarInsertResult.Failed ->
            Toast.makeText(ctx, ctx.getString(R.string.my_bookings_calendar_failed), Toast.LENGTH_LONG).show()
    }
}

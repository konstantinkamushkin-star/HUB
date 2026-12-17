package com.divehub.app.ui.booking

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.BookingRepository
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.localization.stringForLanguageTag
import com.divehub.app.ui.main.DiverTabLargeTitleHeader
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.formatIsoDate
import java.util.Locale

@Composable
fun BookingConfirmationRoute(
    graph: AppGraph,
    innerNav: NavController,
) {
    val context = LocalContext.current
    val pending = remember { graph.consumePendingBookingConfirmation() }

    LaunchedEffect(pending) {
        if (pending == null) innerNav.popBackStack()
    }

    val summary = pending?.summary ?: return

    var paymentStatus by remember(summary.bookingId) {
        mutableStateOf(summary.paymentStatus.ifBlank { "pending" })
    }
    LaunchedEffect(summary.bookingId, summary.paymentMethod, summary.paymentIntentId) {
        val method = summary.paymentMethod.lowercase()
        val pi = summary.paymentIntentId?.trim().orEmpty()
        val wantsPoll =
            paymentStatus != "paid" &&
                (method == "online" || method == "google_pay" || method == "apple_pay") &&
                pi.startsWith("pi_") &&
                !pi.contains("_secret_")
        if (!wantsPoll) return@LaunchedEffect
        // Extra refresh if confirmation opened before prior poll finished, or webhook lagged.
        val status = BookingRepository(graph).pollServerPaymentStatus(
            bookingId = summary.bookingId,
            paymentIntentId = pi,
            attempts = 4,
            intervalMs = 1_200L,
        )
        paymentStatus = status
    }

    val shortId = remember(summary.bookingId) { shortBookingId(summary.bookingId) }
    val dateDisplay = remember(summary.date) {
        formatIsoDate(summary.date).ifBlank { summary.date }
    }
    val whenDisplay = if (summary.time.isNotBlank()) {
        "$dateDisplay · ${summary.time}"
    } else {
        dateDisplay
    }

    val shareTitle = stringResource(R.string.booking_confirmed_title)
    val shareBookingId = stringResource(R.string.booking_confirmed_booking_id, shortId)
    val shareCenter = stringResource(R.string.booking_confirmed_center, summary.centerName)
    val shareWhen = stringResource(R.string.booking_confirmed_when, dateDisplay, summary.time)
    val shareChooserTitle = stringResource(R.string.booking_share)

    Column(
        Modifier
            .fillMaxSize()
            .background(iosChromePageBackground()),
    ) {
        DiverTabLargeTitleHeader(title = stringResource(R.string.booking_confirmation_title))
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = IosDesign.ScreenPadding)
                .padding(top = 8.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = Color(0xFF34C759),
                modifier = Modifier.size(80.dp),
            )
            Text(
                stringResource(R.string.booking_confirmed_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = iosLabelPrimaryColor(),
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.booking_confirmed_body),
                style = MaterialTheme.typography.bodyMedium,
                color = iosSecondaryMutedTextColor(),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            )

            if (pending?.chatIntroFailed == true) {
                Text(
                    stringResource(R.string.booking_chat_intro_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFC93400),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .background(Color(0xFFFFE8D6), shape = MaterialTheme.shapes.medium)
                        .padding(12.dp),
                )
            }

            IosGroupedSection {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        stringResource(R.string.booking_confirmation_details),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = iosLabelPrimaryColor(),
                    )
                    HorizontalDivider(color = Color(0xFFE5E5EA))
                    ConfirmationRow(
                        label = stringResource(R.string.booking_detail_label_id),
                        value = shortId,
                    )
                    ConfirmationRow(
                        label = stringResource(R.string.booking_detail_label_center),
                        value = summary.centerName,
                    )
                    ConfirmationRow(
                        label = stringResource(R.string.booking_detail_label_service),
                        value = summary.serviceName,
                    )
                    ConfirmationRow(
                        label = stringResource(R.string.booking_detail_label_when),
                        value = whenDisplay,
                    )
                    val paymentLabel = stringResource(
                        when (summary.paymentMethod) {
                            "on_site" -> R.string.booking_pay_onsite
                            "google_pay" -> R.string.booking_pay_google
                            else -> R.string.booking_pay_online
                        },
                    )
                    ConfirmationRow(
                        label = stringResource(R.string.booking_detail_label_payment),
                        value = paymentLabel,
                    )
                    ConfirmationRow(
                        label = stringResource(R.string.booking_payment_status),
                        value = stringResource(
                            if (paymentStatus.equals("paid", ignoreCase = true)) {
                                R.string.booking_payment_status_paid
                            } else {
                                R.string.booking_payment_status_pending
                            },
                        ),
                    )
                    ConfirmationRow(
                        label = stringResource(R.string.booking_detail_label_participants),
                        value = summary.participantCount.toString(),
                    )
                    summary.gearSummary?.takeIf { it.isNotBlank() }?.let { gear ->
                        ConfirmationRow(
                            label = stringResource(R.string.booking_detail_label_gear),
                            value = gear,
                        )
                    }
                    summary.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                        ConfirmationRow(
                            label = stringResource(R.string.booking_detail_label_notes),
                            value = notes,
                        )
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val openChatLabel = stringForLanguageTag(
                    context,
                    AppLocale.languageTag,
                    R.string.booking_open_chat,
                )
                IosBorderedButton(
                    onClick = {
                        // Open center chat via dedicated route (opens/creates conversation,
                        // then switches to Messages). Do not mix SharedFlow + popBackStack —
                        // that pops the chat route right after navigating to it.
                        innerNav.navigate(
                            InnerRoutes.businessChatOpen("dive_center", summary.centerId),
                        ) {
                            popUpTo(InnerRoutes.BookingConfirmation) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        openChatLabel,
                        color = iosLabelPrimaryColor(),
                    )
                }

                IosBorderedButton(
                    onClick = {
                        val shareText = buildString {
                            append(shareTitle)
                            append("\n")
                            append(shareBookingId)
                            append("\n")
                            append(shareCenter)
                            append("\n")
                            append(shareWhen)
                        }
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                },
                                shareChooserTitle,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = null,
                            tint = iosLabelPrimaryColor(),
                        )
                        Text(
                            stringForLanguageTag(
                                context,
                                AppLocale.languageTag,
                                R.string.booking_share,
                            ),
                            color = iosLabelPrimaryColor(),
                        )
                    }
                }

                IosProminentButton(
                    text = stringForLanguageTag(
                        context,
                        AppLocale.languageTag,
                        R.string.common_done,
                    ),
                    onClick = { innerNav.popBackStack() },
                )
            }
        }
    }
}

/** iOS `booking.id.prefix(8).uppercased()`. */
private fun shortBookingId(id: String): String =
    id.trim().take(8).uppercase(Locale.US)

@Composable
private fun ConfirmationRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = iosSecondaryMutedTextColor(),
            modifier = Modifier.widthIn(min = 96.dp, max = 132.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
            overflow = TextOverflow.Ellipsis,
        )
    }
}

package com.divehub.app.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.formatYmd
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.BookingRepository
import com.divehub.app.data.repository.TripsRepository
import com.divehub.app.data.remote.dto.TripListItemDto
import com.divehub.app.data.remote.dto.gearLineSummary
import com.divehub.app.data.remote.dto.participantLabel
import com.divehub.app.data.remote.dto.guestBookingNotes
import com.divehub.app.ui.trips.instructorLanguageLabel
import com.divehub.app.data.remote.dto.UserBookingDto
import com.divehub.app.data.remote.dto.listTitle
import com.divehub.app.data.remote.dto.manualVerifiedPriceFromNotes
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.iosChromePageBackground
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.util.Locale
import com.divehub.app.util.userFacingErrorMessage

private const val FILTER_ALL = "all"

private val STATUS_FILTERS = listOf(
    FILTER_ALL,
    "pending",
    "quoted",
    "confirmed",
    "completed",
    "cancelled",
    "refunded",
    "needs_review",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyBookingsRoute(graph: AppGraph, innerNav: NavController) {
    val scope = rememberCoroutineScope()
    val bookingRepo = remember { BookingRepository(graph) }
    val tripsRepo = remember { TripsRepository(graph) }
    var rows by remember { mutableStateOf<List<UserBookingDto>>(emptyList()) }
    var tripRows by remember { mutableStateOf<List<TripListItemDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var partialError by remember { mutableStateOf(false) }
    var statusFilter by remember { mutableStateOf(FILTER_ALL) }
    var selectedBooking by remember { mutableStateOf<UserBookingDto?>(null) }
    val snack = remember { SnackbarHostState() }
    val missingCenterMsg = stringResource(R.string.my_bookings_chat_missing_center)
    val partialErrorMsg = stringResource(R.string.my_bookings_partial_error)

    fun openCenterChat(centerIdRaw: String) {
        val centerId = centerIdRaw.trim()
        if (centerId.isEmpty()) {
            scope.launch { snack.showSnackbar(missingCenterMsg) }
            return
        }
        selectedBooking = null
        innerNav.navigate(InnerRoutes.businessChatOpen("dive_center", centerId))
    }

    fun load() {
        scope.launch {
            if (rows.isEmpty() && tripRows.isEmpty()) loading = true else refreshing = true
            error = null
            partialError = false
            coroutineScope {
                val servicesDeferred = async { bookingRepo.listMine() }
                val tripsDeferred = async { runCatching { tripsRepo.listMyBookedTrips() } }
                val services = servicesDeferred.await()
                val trips = tripsDeferred.await()
                val serviceOk = services.isSuccess
                val tripsOk = trips.isSuccess
                if (serviceOk) {
                    rows = services.getOrDefault(emptyList()).sortedByDescending { b -> b.createdAt }
                }
                if (tripsOk) {
                    tripRows = trips.getOrDefault(emptyList())
                }
                when {
                    !serviceOk && !tripsOk -> {
                        rows = emptyList()
                        tripRows = emptyList()
                        error = graph.application.userFacingErrorMessage(
                            services.exceptionOrNull() ?: trips.exceptionOrNull()!!,
                        )
                    }
                    !serviceOk -> {
                        rows = emptyList()
                        partialError = true
                        scope.launch { snack.showSnackbar(partialErrorMsg) }
                    }
                    !tripsOk -> {
                        tripRows = emptyList()
                        partialError = true
                        scope.launch { snack.showSnackbar(partialErrorMsg) }
                    }
                }
            }
            loading = false
            refreshing = false
            val focusId = graph.peekPendingDeepLinkBookingId()
            if (!focusId.isNullOrBlank()) {
                val match = rows.firstOrNull { it.id == focusId }
                if (match != null) {
                    selectedBooking = match
                    graph.clearPendingDeepLinkBookingId()
                }
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    val showTripSection = statusFilter == FILTER_ALL || statusFilter == "confirmed"
    val filtered = remember(rows, statusFilter) {
        if (statusFilter == FILTER_ALL) rows
        else rows.filter { it.status.equals(statusFilter, ignoreCase = true) }
    }
    val isEmpty = filtered.isEmpty() && (!showTripSection || tripRows.isEmpty())

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = iosChromePageBackground(),
            snackbarHost = { SnackbarHost(snack) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                IosPushRouteHeader(
                    title = stringResource(R.string.screen_my_bookings),
                    onBack = { innerNav.popBackStack() },
                    backContentDescription = stringResource(R.string.common_back),
                    toolbarTrailing = {
                        IconButton(onClick = { load() }) {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.common_refresh))
                        }
                    },
                )
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = { load() },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                when {
                    loading && rows.isEmpty() && tripRows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    error != null && rows.isEmpty() && tripRows.isEmpty() -> Column(
                        Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(error ?: "", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { load() }) { Text(stringResource(R.string.common_retry)) }
                    }
                    else -> LazyColumn(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(16.dp),
                    ) {
                        item {
                            Text(
                                stringResource(R.string.my_bookings_filter_by_status),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                STATUS_FILTERS.forEach { key ->
                                    IosCapsuleChip(
                                        text = statusFilterLabel(key),
                                        selected = statusFilter == key,
                                        onClick = { statusFilter = key },
                                    )
                                }
                            }
                        }
                        if (partialError) {
                            item {
                                Text(
                                    partialErrorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        if (isEmpty) {
                            item {
                                Text(
                                    if (rows.isEmpty() && tripRows.isEmpty()) {
                                        stringResource(R.string.my_bookings_empty_all)
                                    } else {
                                        stringResource(R.string.my_bookings_empty_filter)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            if (showTripSection && tripRows.isNotEmpty()) {
                                item {
                                    Text(
                                        stringResource(R.string.my_bookings_section_trips),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                items(tripRows, key = { "trip-${it.id}" }) { trip ->
                                    TripBookingCard(
                                        trip = trip,
                                        onOpenDetail = {
                                            innerNav.navigate(InnerRoutes.tripDetail(trip.id))
                                        },
                                    )
                                }
                            }
                            if (filtered.isNotEmpty()) {
                                item {
                                    Text(
                                        stringResource(R.string.my_bookings_section_services),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                items(filtered, key = { it.id }) { booking ->
                                    BookingCard(
                                        booking = booking,
                                        onOpenDetail = { selectedBooking = booking },
                                        onOpenChat = { openCenterChat(booking.diveCenterId.orEmpty()) },
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }
        selectedBooking?.let { sel ->
            MyBookingDetailBottomSheet(
                booking = sel,
                onDismiss = { selectedBooking = null },
                onOpenChat = { openCenterChat(sel.diveCenterId.orEmpty()) },
            )
        }
    }
}

@Composable
private fun statusFilterLabel(key: String): String = when (key) {
    FILTER_ALL -> stringResource(R.string.admin_bookings_status_all)
    "pending" -> stringResource(R.string.admin_bookings_status_pending)
    "quoted" -> stringResource(R.string.my_bookings_status_quoted)
    "confirmed" -> stringResource(R.string.admin_bookings_status_confirmed)
    "completed" -> stringResource(R.string.admin_bookings_status_completed)
    "cancelled" -> stringResource(R.string.admin_bookings_status_cancelled)
    "refunded" -> stringResource(R.string.my_bookings_status_refunded)
    "needs_review" -> stringResource(R.string.my_bookings_status_needs_review)
    else -> key.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
}

@Composable
private fun TripBookingCard(
    trip: TripListItemDto,
    onOpenDetail: () -> Unit,
) {
    val start = trip.startDate?.take(10).orEmpty()
    val end = trip.endDate?.take(10).orEmpty()
    val startLabel = start.takeIf { it.isNotEmpty() }?.let { formatYmd(it) }.orEmpty()
    val endLabel = end.takeIf { it.isNotEmpty() }?.let { formatYmd(it) }.orEmpty()
    val dates = when {
        startLabel.isNotEmpty() && endLabel.isNotEmpty() && start != end ->
            stringResource(R.string.my_bookings_trip_dates, startLabel, endLabel)
        startLabel.isNotEmpty() -> startLabel
        endLabel.isNotEmpty() -> endLabel
        else -> stringResource(R.string.my_bookings_detail_unknown)
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    trip.listTitle(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.my_bookings_trip_confirmed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(dates, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BookingCard(
    booking: UserBookingDto,
    onOpenDetail: () -> Unit,
    onOpenChat: () -> Unit,
) {
    val statusColor = when (booking.status.lowercase(Locale.ROOT)) {
        "pending" -> MaterialTheme.colorScheme.tertiary
        "quoted" -> MaterialTheme.colorScheme.secondary
        "confirmed" -> MaterialTheme.colorScheme.primary
        "completed" -> MaterialTheme.colorScheme.primaryContainer
        "cancelled", "refunded" -> MaterialTheme.colorScheme.error
        "needs_review" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val amount = booking.payment?.amount
    val currency = booking.payment?.currency?.takeIf { it.isNotBlank() } ?: "USD"
    val amountLine = if (amount != null) {
        stringResource(R.string.my_bookings_amount_line, amount, currency)
    } else {
        stringResource(R.string.my_bookings_amount_unknown)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenDetail),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        bookingDateLabel(booking),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        statusFilterLabel(booking.status.lowercase(Locale.ROOT)),
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(amountLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                booking.participants.orEmpty().map { participantLabel(it.name, it.certificationLevel) }.filter { it.isNotEmpty() }
                    .takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { names ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            names,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                booking.instructorPreferences?.language?.trim()?.takeIf { it.isNotEmpty() }?.let { language ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.booking_instructor_language) + ": " +
                            (instructorLanguageLabel(language) ?: language),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (booking.instructorPreferences?.privateInstructor == true) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.booking_needs_private_instructor),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                booking.instructorPreferences?.notes?.trim()?.takeIf { it.isNotEmpty() }?.let { notes ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.booking_instructor_notes) + ": " + notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                guestBookingNotes(booking)?.let { notes ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.booking_detail_label_notes) + ": " + notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (booking.equipmentRental?.required == true && booking.gearRental.gearLineSummary() == null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.gear_rental_requested),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                booking.gearRental.gearLineSummary()?.let { gear ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.gear_rental_requested) + ": " + gear,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (booking.manualVerifiedPriceFromNotes() != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.my_bookings_sheet_verified),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                booking.diveSiteName?.trim()?.takeIf { it.isNotEmpty() }?.let { site ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.booking_step_site) + ": " + site,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                booking.instructorName?.trim()?.takeIf { it.isNotEmpty() }?.let { instructor ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.booking_step_instructor) + ": " + instructor,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                booking.serviceName?.trim()?.takeIf { it.isNotEmpty() }?.let { title ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.admin_bookings_detail_service, title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            IosBorderedButton(onClick = onOpenChat, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.my_bookings_open_chat))
            }
        }
    }
}

@Composable
private fun bookingDateLabel(booking: UserBookingDto): String {
    val start = formatBookingDate(booking.date)
    val end = booking.dateEnd?.let { formatBookingDate(it) }?.takeIf { it.isNotBlank() && it != start }
    return if (end == null) start else "$start – $end"
}

private fun formatBookingDate(raw: String): String =
    runCatching {
        OffsetDateTime.parse(raw).toLocalDate().toString()
    }.getOrElse {
        raw.take(16).ifBlank { raw }
    }

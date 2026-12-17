package com.divehub.app.ui.admin

import androidx.compose.foundation.background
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AdminBookingsRepository
import com.divehub.app.data.remote.dto.AdminBookingLocal
import com.divehub.app.data.remote.dto.completedRevenueLabel
import com.divehub.app.data.remote.dto.scheduleCenterLabel
import com.divehub.app.ui.components.CurrencyCodeChips
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.trips.instructorLanguageLabel
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.iosChromePageBackground
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.util.userFacingErrorMessage

private const val BOOKING_FILTER_ALL = "all"

data class AdminBookingsUiState(
    val loading: Boolean = true,
    val bookings: List<AdminBookingLocal> = emptyList(),
    val error: String? = null,
    /** True when last remote sync failed — cache must not look like live bookings. */
    val remoteStale: Boolean = false,
)

class AdminBookingsViewModel(
    private val graph: AppGraph,
    private val repo: AdminBookingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AdminBookingsUiState())
    val state: StateFlow<AdminBookingsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val prev = _state.value
            _state.value = prev.copy(loading = true, error = null)
            runCatching { repo.syncFromRemoteWithFallback(null) }
                .onSuccess { (list, err) ->
                    _state.value = _state.value.copy(
                        loading = false,
                        error = err,
                        bookings = list.sortedByDescending { it.createdAt },
                        remoteStale = err != null,
                    )
                }
                .onFailure { e ->
                    _state.value = prev.copy(
                        loading = false,
                        error = graph.application.userFacingErrorMessage(e),
                        remoteStale = true,
                    )
                }
        }
    }

    private fun blockIfRemoteStale(): Boolean {
        if (!_state.value.remoteStale) return false
        _state.update {
            it.copy(error = graph.application.getString(R.string.admin_bookings_mutations_blocked))
        }
        return true
    }

    fun setStatus(
        id: String,
        status: String,
        finalPriceAmount: Double? = null,
        finalPriceCurrency: String? = null,
        manualVerificationNote: String? = null,
    ) {
        viewModelScope.launch {
            if (blockIfRemoteStale()) return@launch
            val prev = _state.value
            _state.value = prev.copy(loading = true, error = null)
            runCatching {
                repo.updateBookingStatusRemote(
                    id,
                    status,
                    finalPriceAmount = finalPriceAmount,
                    finalPriceCurrency = finalPriceCurrency,
                    manualVerificationNote = manualVerificationNote,
                )
            }
                .onFailure { e ->
                    _state.value = prev.copy(loading = false, error = graph.application.userFacingErrorMessage(e))
                }
                .onSuccess {
                    refresh()
                }
        }
    }

    companion object {
        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AdminBookingsViewModel(graph, AdminBookingsRepository(graph)) as T
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminBookingManagementRoute(graph: AppGraph, innerNav: NavController) {
    val vm: AdminBookingsViewModel = viewModel(factory = AdminBookingsViewModel.factory(graph))
    val state by vm.state.collectAsState()
    var selected by remember { mutableStateOf<AdminBookingLocal?>(null) }
    var statusFilter by remember { mutableStateOf(BOOKING_FILTER_ALL) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(state.bookings) {
        if (selected != null || state.bookings.isEmpty()) return@LaunchedEffect
        val focusId = graph.peekPendingDeepLinkBookingId() ?: return@LaunchedEffect
        val match = state.bookings.firstOrNull { it.id == focusId } ?: return@LaunchedEffect
        selected = match
        graph.clearPendingDeepLinkBookingId()
    }
    val visible = remember(state.bookings, statusFilter, query) {
        val q = query.trim().lowercase()
        state.bookings.filter { b ->
            val passStatus = statusFilter == BOOKING_FILTER_ALL || b.status.equals(statusFilter, ignoreCase = true)
            val passQuery = q.isBlank() || listOf(
                b.id,
                b.diveCenterId,
                b.serviceId,
                b.date,
            ).joinToString(" ").lowercase().contains(q)
            passStatus && passQuery
        }
    }
    val total = visible.size
    val pending = visible.count { it.status.equals("pending", ignoreCase = true) }
    val confirmed = visible.count { it.status.equals("confirmed", ignoreCase = true) }

    Scaffold(containerColor = iosChromePageBackground()) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.admin_bookings_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                toolbarTrailing = {
                    IconButton(onClick = { vm.refresh() }, enabled = !state.loading) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.common_refresh_list))
                    }
                },
            )
            when {
            state.loading && state.bookings.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            state.error != null && state.bookings.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(state.error ?: stringResource(R.string.common_error), color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { vm.refresh() }) { Text(stringResource(R.string.common_retry)) }
            }
            else -> PullToRefreshBox(
                isRefreshing = state.loading && state.bookings.isNotEmpty(),
                onRefresh = { vm.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.remoteStale) {
                        item {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFFFEBEE), RoundedCornerShape(10.dp))
                                    .padding(12.dp),
                            ) {
                                Text(
                                    stringResource(R.string.admin_bookings_stale_banner),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                state.error?.takeIf { it.isNotBlank() }?.let { detail ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        detail,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                TextButton(onClick = { vm.refresh() }) {
                                    Text(stringResource(R.string.common_retry))
                                }
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.admin_bookings_search_label)) },
                            singleLine = true,
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                BOOKING_FILTER_ALL,
                                "pending",
                                "quoted",
                                "confirmed",
                                "completed",
                                "cancelled",
                                "refunded",
                                "needs_review",
                            ).forEach { key ->
                                val label = adminBookingStatusLabel(key)
                                IosCapsuleChip(
                                    text = label,
                                    selected = statusFilter == key,
                                    onClick = { statusFilter = key },
                                )
                            }
                        }
                    }
                    item {
                        Text(
                            stringResource(
                                R.string.admin_bookings_kpi_line,
                                total,
                                pending,
                                confirmed,
                                visible.completedRevenueLabel(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.error != null && !state.remoteStale) {
                        item {
                            Text(
                                state.error ?: "",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (visible.isEmpty()) {
                        item { Text(stringResource(R.string.admin_bookings_empty)) }
                    } else {
                        items(visible, key = { it.id }) { booking ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation),
                                onClick = { selected = booking },
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(booking.date, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${booking.startTime} • ${booking.participantsCount}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        booking.scheduleCenterLabel().takeIf { it != "—" }?.let { center ->
                                            Text(
                                                stringResource(R.string.admin_bookings_center_line, center),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Text(
                                        adminBookingStatusLabel(booking.status),
                                        color = bookingStatusColor(booking.status),
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier
                                            .padding(start = 8.dp)
                                            .align(Alignment.CenterVertically),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    selected?.let { booking ->
        var finalPriceInput by remember(booking.id) {
            mutableStateOf(
                if (booking.amount > 0.0) String.format(Locale.US, "%.2f", booking.amount) else "",
            )
        }
        var finalCurrencyInput by remember(booking.id) { mutableStateOf("USD") }
        var manualNoteInput by remember(booking.id) { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(stringResource(R.string.admin_bookings_detail_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(
                        R.string.admin_bookings_detail_id,
                        booking.id.take(8).uppercase(Locale.US),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                booking.diveSiteName?.trim()?.takeIf { it.isNotEmpty() }?.let { site ->
                    Text(
                        stringResource(R.string.booking_step_site) + ": " + site,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                booking.instructorName?.trim()?.takeIf { it.isNotEmpty() }?.let { instructor ->
                    Text(
                        stringResource(R.string.booking_step_instructor) + ": " + instructor,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                booking.serviceName?.trim()?.takeIf { it.isNotEmpty() }?.let { title ->
                    Text(
                        stringResource(R.string.admin_bookings_detail_service, title),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    stringResource(R.string.admin_bookings_detail_date_time, booking.date, booking.startTime),
                    style = MaterialTheme.typography.bodySmall,
                )
                booking.dateEnd?.takeIf { it.isNotBlank() }?.let { end ->
                    Text(
                        stringResource(R.string.booking_end_date, end),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (booking.equipmentRentalRequired == true && booking.gearSummary.isNullOrBlank()) {
                    Text(
                        stringResource(R.string.gear_rental_requested),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    stringResource(R.string.admin_bookings_detail_participants, booking.participantsCount),
                    style = MaterialTheme.typography.bodySmall,
                )
                booking.participantNames?.takeIf { it.isNotBlank() }?.let { names ->
                    Text(names, style = MaterialTheme.typography.bodySmall)
                }
                booking.instructorLanguage?.takeIf { it.isNotBlank() }?.let { language ->
                    Text(
                        stringResource(R.string.booking_instructor_language) + ": " +
                            (instructorLanguageLabel(language) ?: language),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (booking.privateInstructor == true) {
                    Text(
                        stringResource(R.string.booking_needs_private_instructor),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                booking.instructorPreferenceNotes?.takeIf { it.isNotBlank() }?.let { notes ->
                    Text(
                        stringResource(R.string.booking_instructor_notes) + ": " + notes,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                booking.guestNotes?.takeIf { it.isNotBlank() }?.let { notes ->
                    Text(
                        stringResource(R.string.booking_detail_label_notes) + ": " + notes,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                booking.gearSummary?.takeIf { it.isNotBlank() }?.let { gear ->
                    Text(
                        stringResource(R.string.gear_rental_requested) + ": " + gear,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    stringResource(
                        R.string.admin_bookings_detail_amount,
                        String.format(
                            Locale.US,
                            "%.2f %s",
                            booking.amount,
                            booking.currency.trim().ifBlank { "USD" },
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.admin_bookings_manual_verify_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = finalPriceInput,
                    onValueChange = { finalPriceInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.admin_bookings_final_amount)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.admin_bookings_currency), style = MaterialTheme.typography.labelLarge)
                CurrencyCodeChips(
                    value = finalCurrencyInput,
                    onChange = { finalCurrencyInput = it },
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = manualNoteInput,
                    onValueChange = { manualNoteInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.admin_bookings_verify_note)) },
                    minLines = 2,
                )
                Text(
                    stringResource(R.string.admin_bookings_manual_verify_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                val mutationsEnabled = !state.remoteStale
                if (state.remoteStale) {
                    Text(
                        stringResource(R.string.admin_bookings_mutations_blocked),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                fun parseOverrideAmount(): Double? {
                    val normalized = finalPriceInput.replace(',', '.').trim()
                    if (normalized.isEmpty()) return null
                    return normalized.toDoubleOrNull()
                }
                fun statusOverride(status: String): Triple<Double?, String?, String?> {
                    if (status.equals("cancelled", ignoreCase = true)) {
                        return Triple(null, null, null)
                    }
                    val amount = parseOverrideAmount()
                    val currency = finalCurrencyInput.trim().uppercase(Locale.US).takeIf { it.isNotEmpty() }
                    val note = manualNoteInput.trim().takeIf { it.isNotEmpty() }
                    return Triple(amount, currency, note)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { vm.setStatus(booking.id, "pending") },
                        enabled = mutationsEnabled,
                    ) {
                        Text(stringResource(R.string.admin_bookings_action_pending))
                    }
                    TextButton(
                        onClick = {
                            val (amount, currency, note) = statusOverride("confirmed")
                            vm.setStatus(
                                booking.id,
                                "confirmed",
                                finalPriceAmount = amount,
                                finalPriceCurrency = currency,
                                manualVerificationNote = note,
                            )
                        },
                        enabled = mutationsEnabled,
                    ) {
                        Text(stringResource(R.string.admin_bookings_action_confirm))
                    }
                    TextButton(
                        onClick = {
                            val (amount, currency, note) = statusOverride("completed")
                            vm.setStatus(
                                booking.id,
                                "completed",
                                finalPriceAmount = amount,
                                finalPriceCurrency = currency,
                                manualVerificationNote = note,
                            )
                        },
                        enabled = mutationsEnabled,
                    ) {
                        Text(stringResource(R.string.admin_bookings_action_complete))
                    }
                    TextButton(
                        onClick = { vm.setStatus(booking.id, "cancelled") },
                        enabled = mutationsEnabled,
                    ) {
                        Text(stringResource(R.string.admin_bookings_action_cancel))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { innerNav.navigate(InnerRoutes.centerTrips(booking.diveCenterId)) },
                    ) {
                        Text(stringResource(R.string.admin_bookings_open_center_trips))
                    }
                    TextButton(onClick = { selected = null }) {
                        Text(stringResource(R.string.common_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun bookingStatusColor(status: String): Color = when {
    status.equals("pending", ignoreCase = true) -> MaterialTheme.colorScheme.tertiary
    status.equals("confirmed", ignoreCase = true) -> MaterialTheme.colorScheme.primary
    status.equals("completed", ignoreCase = true) -> Color(0xFF2E7D32)
    status.equals("cancelled", ignoreCase = true) -> MaterialTheme.colorScheme.error
    status.equals("refunded", ignoreCase = true) -> MaterialTheme.colorScheme.error
    status.equals("needs_review", ignoreCase = true) -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
internal fun adminBookingStatusLabel(status: String): String = when (status.lowercase(Locale.ROOT)) {
    "all" -> stringResource(R.string.admin_bookings_status_all)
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


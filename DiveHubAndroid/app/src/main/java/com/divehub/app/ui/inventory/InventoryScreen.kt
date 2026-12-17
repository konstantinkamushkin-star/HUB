package com.divehub.app.ui.inventory

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.divehub.app.ui.components.IosBorderedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.InventoryRepository
import com.divehub.app.data.SocialRepository
import com.divehub.app.data.repository.TripsRepository
import com.divehub.app.data.remote.dto.InventoryItemLocal
import com.divehub.app.data.remote.dto.UserDto
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.components.IosLargeTitle
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSegmentedControl
import com.divehub.app.ui.components.SignaturePadSheet
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.data.remote.dto.MaintenanceTicketEventLocal
import com.divehub.app.data.remote.dto.MaintenanceTicketLocal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.util.userFacingErrorMessage

/**
 * Profile diveCenterId, else first managed center (iOS InventoryViewModel parity).
 * Managed-list network/auth failures must surface — never look like "no center".
 */
private suspend fun resolveInventoryCenterId(graph: AppGraph): String {
    val fromUser = AuthRepository(graph).cachedUser()?.diveCenterId?.trim().orEmpty()
    if (fromUser.isNotEmpty()) return fromUser
    val managed = TripsRepository(graph).listManagedDiveCenters()
    return managed.firstOrNull()?.id?.trim().orEmpty()
}

private enum class InventoryTab { DASHBOARD, LIST, MAINTENANCE, REPORTS }
private data class ItemDraft(
    val id: String? = null,
    val name: String = "",
    val category: String = "other",
    val size: String = "",
    val location: String = "",
    val condition: String = "good",
    val notes: String = "",
)
private data class CheckoutDraft(
    val itemId: String,
    val itemName: String,
    val issuedToName: String = "",
    val issuedToType: String = "client",
    val dueAt: String = "",
    val notes: String = "",
    val depositAmount: String = "",
    val handedOffBy: String = "",
    val signatureBase64: String = "",
)

private data class InspectionDraft(
    val itemId: String,
    val itemName: String,
    val title: String = "",
    val description: String = "",
    val priority: String = "medium",
    val checkVisual: Boolean = false,
    val checkPressure: Boolean = false,
    val checkSanitized: Boolean = false,
    val signedBy: String = "",
)

data class InventoryUiState(
    val loading: Boolean = true,
    val items: List<InventoryItemLocal> = emptyList(),
    val tickets: List<MaintenanceTicketLocal> = emptyList(),
    val error: String? = null,
    /** True when center-linked remote sync failed — cache must not look like live stock. */
    val remoteStale: Boolean = false,
)

class InventoryViewModel(
    private val graph: AppGraph,
    private val repo: InventoryRepository,
    private val auth: AuthRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(InventoryUiState())
    val state: StateFlow<InventoryUiState> = _state.asStateFlow()
    private val socialRepo = SocialRepository(graph)
    @Volatile private var resolvedCenterId: String? = null

    init {
        refresh()
    }

    suspend fun searchUsers(query: String): List<UserDto> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return socialRepo.searchUsers(q)
    }

    /**
     * Match iOS `resolveCenterId`: profile center, else first managed center.
     * Failures of the managed-centers API propagate (do not treat as empty center).
     */
    private suspend fun centerId(): String {
        resolvedCenterId?.takeIf { it.isNotBlank() }?.let { return it }
        val fromUser = auth.cachedUser()?.diveCenterId?.trim().orEmpty()
        if (fromUser.isNotEmpty()) {
            resolvedCenterId = fromUser
            return fromUser
        }
        val managed = TripsRepository(graph).listManagedDiveCenters()
        val first = managed.firstOrNull()?.id?.trim().orEmpty()
        if (first.isNotEmpty()) {
            resolvedCenterId = first
            return first
        }
        return ""
    }

    private fun missingCenterError(): String =
        graph.application.getString(R.string.inventory_missing_center)

    fun refresh() {
        viewModelScope.launch {
            val prev = _state.value
            _state.value = prev.copy(loading = true, error = null)
            val c = centerId()
            val expectsRemote = c.isNotBlank()
            runCatching {
                if (expectsRemote) {
                    repo.syncFromRemoteWithFallback(c)
                } else {
                    Triple(repo.loadItems(), repo.loadTickets(), null as String?)
                }
            }.onSuccess { (items, tickets, syncErr) ->
                _state.value = _state.value.copy(
                    loading = false,
                    error = syncErr,
                    items = items,
                    tickets = tickets,
                    remoteStale = expectsRemote && syncErr != null,
                )
            }.onFailure { e ->
                _state.value = prev.copy(
                    loading = false,
                    error = graph.application.userFacingErrorMessage(e),
                    remoteStale = expectsRemote,
                )
            }
        }
    }

    private fun blockIfRemoteStale(): Boolean {
        if (!_state.value.remoteStale) return false
        _state.update {
            it.copy(error = graph.application.getString(R.string.inventory_mutations_blocked))
        }
        return true
    }

    fun addItem(
        name: String,
        category: String,
        size: String?,
        location: String?,
        condition: String,
        notes: String?,
    ) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val cond = condition.trim().lowercase().ifBlank { "good" }.let { c ->
            if (c == "needs_service") "needs_service" else "good"
        }
        viewModelScope.launch {
            if (blockIfRemoteStale()) return@launch
            val c = centerId()
            if (c.isBlank()) {
                _state.update { it.copy(error = missingCenterError()) }
                return@launch
            }
            val next = InventoryItemLocal(
                id = "",
                name = clean,
                category = category.trim().ifBlank { "other" },
                status = "available",
                condition = cond,
                size = size?.trim()?.takeIf { it.isNotEmpty() },
                location = location?.trim()?.takeIf { it.isNotEmpty() },
                notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                createdAt = Instant.now().toString(),
            )
            runCatching { repo.upsertItemRemote(c, next) }
                .onSuccess { refresh() }
                .onFailure { e -> _state.update { it.copy(error = graph.application.userFacingErrorMessage(e)) } }
        }
    }

    fun updateItem(
        itemId: String,
        name: String,
        category: String,
        size: String?,
        location: String?,
        condition: String,
        notes: String?,
    ) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val cond = condition.trim().lowercase().ifBlank { "good" }.let { c ->
            if (c == "needs_service") "needs_service" else "good"
        }
        viewModelScope.launch {
            if (blockIfRemoteStale()) return@launch
            val c = centerId()
            if (c.isBlank()) {
                _state.update { it.copy(error = missingCenterError()) }
                return@launch
            }
            val cur = _state.value.items.firstOrNull { it.id == itemId } ?: return@launch
            val updated = cur.copy(
                name = clean,
                category = category.trim().ifBlank { "other" },
                size = size?.trim()?.takeIf { it.isNotEmpty() },
                location = location?.trim()?.takeIf { it.isNotEmpty() },
                condition = cond,
                notes = notes?.trim()?.takeIf { it.isNotEmpty() },
            )
            runCatching { repo.upsertItemRemote(c, updated) }
                .onSuccess { refresh() }
                .onFailure { e -> _state.update { it.copy(error = graph.application.userFacingErrorMessage(e)) } }
        }
    }

    fun checkout(
        itemId: String,
        issuedToName: String,
        dueAt: String?,
        notes: String?,
        handedOffBy: String,
        signatureBase64: String?,
    ) {
        val assignee = issuedToName.trim()
        val staff = handedOffBy.trim()
        if (assignee.isEmpty() || staff.isEmpty()) return
        val now = Instant.now().toString()
        viewModelScope.launch {
            if (blockIfRemoteStale()) return@launch
            val c = centerId()
            if (c.isBlank()) {
                _state.update { it.copy(error = missingCenterError()) }
                return@launch
            }
            val cur = _state.value.items.firstOrNull { it.id == itemId } ?: return@launch
            val updated = cur.copy(
                status = "issued",
                issuedToName = assignee,
                dueAt = dueAt?.trim()?.takeIf { v -> v.isNotEmpty() },
                checkoutNotes = notes?.trim()?.takeIf { v -> v.isNotEmpty() },
                checkoutHandedOffBy = staff,
                checkoutHandedOffAt = now,
                checkoutSignatureBase64 = signatureBase64?.trim()?.takeIf { it.isNotEmpty() },
            )
            runCatching { repo.upsertItemRemote(c, updated) }
                .onSuccess { refresh() }
                .onFailure { e ->
                    // 409 = concurrent checkout; refetch so UI shows current assignee.
                    if (e is retrofit2.HttpException && e.code() == 409) {
                        refresh()
                    }
                    _state.update { it.copy(error = graph.application.userFacingErrorMessage(e)) }
                }
        }
    }

    fun checkIn(itemId: String) {
        viewModelScope.launch {
            if (blockIfRemoteStale()) return@launch
            val c = centerId()
            if (c.isBlank()) {
                _state.update { it.copy(error = missingCenterError()) }
                return@launch
            }
            runCatching { repo.checkInItemRemote(c, itemId) }
                .onSuccess { refresh() }
                .onFailure { e ->
                    if (e is retrofit2.HttpException && e.code() == 409) {
                        refresh()
                    }
                    _state.update { it.copy(error = graph.application.userFacingErrorMessage(e)) }
                }
        }
    }

    fun markMaintenance(
        itemId: String,
        title: String,
        description: String?,
        priority: String,
        checklist: List<String>,
        signedBy: String?,
    ) {
        viewModelScope.launch {
            if (blockIfRemoteStale()) return@launch
            val item = _state.value.items.firstOrNull { it.id == itemId } ?: return@launch
            val normalizedPriority = when (priority.trim().lowercase()) {
                "low" -> "low"
                "high" -> "high"
                else -> "medium"
            }
            val now = Instant.now().toString()
            val c = centerId()
            if (c.isBlank()) {
                _state.update { it.copy(error = missingCenterError()) }
                return@launch
            }
            // Ticket first, then item status — avoids maintenance without a ticket if the
            // second write fails. Item update failure still leaves an open ticket to follow up.
            runCatching {
                val ticket = MaintenanceTicketLocal(
                    id = "",
                    itemId = item.id,
                    itemName = item.name,
                    title = title.ifBlank { graph.application.getString(R.string.inventory_ticket_default_title) },
                    status = "open",
                    priority = normalizedPriority,
                    description = description?.trim()?.takeIf { d -> d.isNotEmpty() },
                    checklist = checklist,
                    signedBy = signedBy?.trim()?.takeIf { it.isNotEmpty() },
                    signedAt = signedBy?.trim()?.takeIf { it.isNotEmpty() }?.let { now },
                    createdAt = now,
                    events = listOf(
                        MaintenanceTicketEventLocal(
                            type = "opened",
                            at = now,
                            note = listOfNotNull(
                                description?.trim()?.takeIf { d -> d.isNotEmpty() },
                                checklist.takeIf { it.isNotEmpty() }?.joinToString(", "),
                            ).joinToString(" | ").takeIf { it.isNotBlank() },
                        ),
                    ),
                )
                repo.upsertTicketRemote(c, ticket)
                val itemUpdated = item.copy(status = "maintenance", condition = "needs_service")
                repo.upsertItemRemote(c, itemUpdated)
            }.onSuccess { refresh() }
                .onFailure { e -> _state.update { it.copy(error = graph.application.userFacingErrorMessage(e)) } }
        }
    }

    fun updateTicketStatus(ticketId: String, status: String) {
        viewModelScope.launch {
            if (blockIfRemoteStale()) return@launch
            val ticket = _state.value.tickets.firstOrNull { it.id == ticketId } ?: return@launch
            val now = Instant.now().toString()
            val c = centerId()
            if (c.isBlank()) {
                _state.update { it.copy(error = missingCenterError()) }
                return@launch
            }
            val nextTicket = ticket.copy(
                status = status,
                startedAt = if (status == "in_progress" && ticket.startedAt == null) now else ticket.startedAt,
                completedAt = if (status == "completed") now else ticket.completedAt,
                events = ticket.events + MaintenanceTicketEventLocal(
                    type = when (status) {
                        "in_progress" -> "started"
                        "completed" -> "completed"
                        else -> "status_changed"
                    },
                    at = now,
                    note = status,
                ),
            )
            val restoreItem = status == "completed" || status == "closed"
            val nextItems = if (!restoreItem) {
                _state.value.items
            } else {
                _state.value.items.map { item ->
                    if (item.id == ticket.itemId) item.copy(status = "available", condition = "good") else item
                }
            }
            runCatching {
                // Ticket first, then restore item — avoids "available" stock with an open ticket
                // when the ticket write fails after a premature item upsert.
                repo.upsertTicketRemote(c, nextTicket)
                if (restoreItem) {
                    val it = nextItems.firstOrNull { it.id == ticket.itemId }
                    if (it != null) {
                        try {
                            repo.upsertItemRemote(c, it)
                        } catch (itemErr: Exception) {
                            // Roll ticket back so we don't leave "completed" while the item
                            // is still out of service (opposite partial-write lie).
                            runCatching { repo.upsertTicketRemote(c, ticket) }
                            throw itemErr
                        }
                    }
                }
            }.onSuccess { refresh() }
                .onFailure { e -> _state.update { it.copy(error = graph.application.userFacingErrorMessage(e)) } }
        }
    }

    companion object {
        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return InventoryViewModel(graph, InventoryRepository(graph), AuthRepository(graph)) as T
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryRoute(graph: AppGraph, innerNav: NavController) {
    val vm: InventoryViewModel = viewModel(factory = InventoryViewModel.factory(graph))
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    var staffName by remember { mutableStateOf("") }
    LaunchedEffect(graph) {
        staffName = AuthRepository(graph).cachedUser()?.displayName()?.trim().orEmpty()
    }
    var tab by remember { mutableStateOf(InventoryTab.DASHBOARD) }
    var editorDraft by remember { mutableStateOf<ItemDraft?>(null) }
    var checkoutDraft by remember { mutableStateOf<CheckoutDraft?>(null) }
    var inspectionDraft by remember { mutableStateOf<InspectionDraft?>(null) }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.inventory_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                toolbarTrailing = {
                    IconButton(onClick = { vm.refresh() }, enabled = !state.loading) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.common_refresh_list))
                    }
                    if (tab == InventoryTab.REPORTS && (state.items.isNotEmpty() || state.tickets.isNotEmpty())) {
                        IconButton(
                            onClick = {
                                shareInventoryReport(
                                    context = context,
                                    subject = context.getString(R.string.inventory_reports_export_subject),
                                    body = buildInventoryReportText(context, state),
                                )
                            },
                        ) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.inventory_reports_export_share))
                        }
                    }
                    IconButton(
                        onClick = { editorDraft = ItemDraft() },
                        enabled = !state.remoteStale,
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.inventory_add_item))
                    }
                },
            )
            IosSegmentedControl(
                segments = listOf(
                    stringResource(R.string.inventory_tab_dashboard),
                    stringResource(R.string.inventory_tab_list),
                    stringResource(R.string.inventory_tab_maintenance),
                    stringResource(R.string.inventory_tab_reports),
                ),
                selectedIndex = tab.ordinal,
                onSelect = { tab = InventoryTab.entries[it] },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (state.remoteStale) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .background(Color(0xFFFFEBEE), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    Text(
                        stringResource(R.string.inventory_stale_banner),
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

            when {
                state.loading && state.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.error != null && state.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.error ?: stringResource(R.string.common_error), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { vm.refresh() }) { Text(stringResource(R.string.common_retry)) }
                    }
                }
                else -> PullToRefreshBox(
                    isRefreshing = state.loading && state.items.isNotEmpty(),
                    onRefresh = { vm.refresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (tab) {
                        InventoryTab.DASHBOARD -> InventoryDashboardTab(state)
                        InventoryTab.LIST -> InventoryListTab(
                            state = state,
                            onCheckout = { item ->
                                val stored = parseCheckoutNoteMeta(item.checkoutNotes)
                                checkoutDraft = CheckoutDraft(
                                    itemId = item.id,
                                    itemName = item.name,
                                    issuedToName = item.issuedToName.orEmpty(),
                                    issuedToType = stored.issuedType ?: "client",
                                    dueAt = item.dueAt.orEmpty(),
                                    notes = stored.text,
                                    depositAmount = stored.deposit.orEmpty(),
                                    handedOffBy = item.checkoutHandedOffBy?.trim().orEmpty().ifBlank { staffName },
                                )
                            },
                            onCheckIn = vm::checkIn,
                            onMaintenance = { item ->
                                inspectionDraft = InspectionDraft(
                                    itemId = item.id,
                                    itemName = item.name,
                                    title = context.getString(R.string.inventory_ticket_service_required),
                                )
                            },
                            onEdit = { item ->
                                editorDraft = ItemDraft(
                                    id = item.id,
                                    name = item.name,
                                    category = item.category,
                                    size = item.size.orEmpty(),
                                    location = item.location.orEmpty(),
                                    condition = item.condition.ifBlank { "good" },
                                    notes = item.notes.orEmpty(),
                                )
                            },
                            onOpenDetails = { item ->
                                innerNav.navigate(com.divehub.app.ui.navigation.InnerRoutes.inventoryItemDetail(item.id))
                            },
                        )
                        InventoryTab.MAINTENANCE -> InventoryMaintenanceTab(
                            state = state,
                            onSetInProgress = { vm.updateTicketStatus(it, "in_progress") },
                            onSetCompleted = { vm.updateTicketStatus(it, "completed") },
                            onOpenItem = { itemId ->
                                innerNav.navigate(com.divehub.app.ui.navigation.InnerRoutes.inventoryItemDetail(itemId))
                            },
                            onOpenTicket = { ticketId ->
                                innerNav.navigate(com.divehub.app.ui.navigation.InnerRoutes.inventoryTicketDetail(ticketId))
                            },
                        )
                        InventoryTab.REPORTS -> InventoryReportsTab(state)
                    }
                }
            }
        }
    }

    val activeDraft = editorDraft
    if (activeDraft != null) {
        ItemEditorSheet(
            initial = activeDraft,
            onDismiss = { editorDraft = null },
            onSubmit = { draft ->
                if (draft.id == null) {
                    vm.addItem(
                        draft.name,
                        draft.category,
                        draft.size,
                        draft.location,
                        draft.condition,
                        draft.notes,
                    )
                } else {
                    vm.updateItem(
                        draft.id,
                        draft.name,
                        draft.category,
                        draft.size,
                        draft.location,
                        draft.condition,
                        draft.notes,
                    )
                }
                editorDraft = null
            },
        )
    }

    val activeCheckout = checkoutDraft
    if (activeCheckout != null) {
        CheckoutSheet(
            initial = activeCheckout,
            onDismiss = { checkoutDraft = null },
            onSearchUsers = { q -> vm.searchUsers(q) },
            onSubmit = { d ->
                val meta = buildList {
                    if (d.issuedToType.isNotBlank()) add("type=${d.issuedToType}")
                    if (d.depositAmount.trim().isNotEmpty()) {
                        add("deposit=${d.depositAmount.trim()}")
                    }
                }.joinToString("; ")
                val mergedNotes = listOf(d.notes.trim(), meta)
                    .filter { it.isNotEmpty() }
                    .joinToString(" | ")
                    .ifBlank { null }
                vm.checkout(
                    itemId = d.itemId,
                    issuedToName = d.issuedToName,
                    dueAt = d.dueAt,
                    notes = mergedNotes,
                    handedOffBy = d.handedOffBy,
                    signatureBase64 = d.signatureBase64.ifBlank { null },
                )
                checkoutDraft = null
            },
        )
    }

    val activeInspection = inspectionDraft
    if (activeInspection != null) {
        InspectionSheet(
            initial = activeInspection,
            onDismiss = { inspectionDraft = null },
            onSubmit = { d ->
                vm.markMaintenance(
                    itemId = d.itemId,
                    title = d.title,
                    description = d.description,
                    priority = d.priority,
                    checklist = listOfNotNull(
                        if (d.checkVisual) context.getString(R.string.inventory_check_visual) else null,
                        if (d.checkPressure) context.getString(R.string.inventory_check_pressure) else null,
                        if (d.checkSanitized) context.getString(R.string.inventory_check_sanitized) else null,
                    ),
                    signedBy = d.signedBy,
                )
                inspectionDraft = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryItemDetailRoute(
    graph: AppGraph,
    innerNav: NavController,
    itemId: String,
) {
    val scope = rememberCoroutineScope()
    var loading by remember(itemId) { mutableStateOf(true) }
    var error by remember(itemId) { mutableStateOf<String?>(null) }
    /** True when center-linked remote sync failed — cache must not look like live stock. */
    var remoteStale by remember(itemId) { mutableStateOf(false) }
    var item by remember(itemId) { mutableStateOf<InventoryItemLocal?>(null) }
    var tickets by remember(itemId) { mutableStateOf<List<MaintenanceTicketLocal>>(emptyList()) }
    var showDeleteDialog by remember(itemId) { mutableStateOf(false) }
    val mutationsEnabled = !remoteStale

    suspend fun loadData() {
        loading = true
        error = null
        val repo = InventoryRepository(graph)
        runCatching {
            val centerId = resolveInventoryCenterId(graph)
            val expectsRemote = centerId.isNotBlank()
            val syncErr = if (expectsRemote) {
                repo.syncFromRemoteWithFallback(centerId).third
            } else {
                null
            }
            val items = repo.loadItems()
            val related = repo.loadTickets().filter { it.itemId == itemId }
            Triple(items.firstOrNull { it.id == itemId }, related, syncErr to expectsRemote)
        }.onSuccess { (found, related, syncMeta) ->
            val (syncErr, expectsRemote) = syncMeta
            item = found
            tickets = related
            loading = false
            error = syncErr
            remoteStale = expectsRemote && syncErr != null
        }.onFailure { e ->
            // Keep prior cache visible; mark stale so mutations stay blocked.
            loading = false
            error = graph.application.userFacingErrorMessage(e)
            remoteStale = true
        }
    }

    LaunchedEffect(itemId) { loadData() }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { innerNav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { scope.launch { loadData() } }) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.common_refresh))
                    }
                    val i = item
                    if (!loading && i != null) {
                        if (i.status == "issued") {
                            TextButton(
                                enabled = mutationsEnabled,
                                onClick = {
                                    if (!mutationsEnabled) {
                                        error = graph.application.getString(R.string.inventory_mutations_blocked)
                                        return@TextButton
                                    }
                                    scope.launch {
                                        val repo = InventoryRepository(graph)
                                        val c = resolveInventoryCenterId(graph)
                                        if (c.isBlank()) {
                                            error = graph.application.getString(R.string.inventory_missing_center)
                                            return@launch
                                        }
                                        runCatching {
                                            repo.checkInItemRemote(c, itemId)
                                        }.onSuccess {
                                            loadData()
                                        }.onFailure { e ->
                                            error = graph.application.userFacingErrorMessage(e)
                                        }
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.inventory_action_checkin))
                            }
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            enabled = mutationsEnabled,
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.inventory_item_delete_cd),
                            )
                        }
                    }
                }
                IosLargeTitle(title = stringResource(R.string.inventory_item_detail_title))
                if (remoteStale) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .background(Color(0xFFFFEBEE), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            stringResource(R.string.inventory_stale_banner),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        error?.takeIf { it.isNotBlank() }?.let { detail ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                detail,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                when {
                loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                item == null -> Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (error != null && !remoteStale) {
                            error ?: stringResource(R.string.common_error)
                        } else {
                            stringResource(R.string.inventory_item_not_found)
                        },
                        color = if (error != null && !remoteStale) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                else -> {
                    val current = item ?: return@Column
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(current.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${inventoryCategoryLabel(current.category)} • ${inventoryStatusLabel(current.status)} • ${inventoryConditionLabel(current.condition)}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    current.size?.takeIf { it.isNotBlank() }?.let {
                                        Text("${stringResource(R.string.inventory_field_size)}: $it", style = MaterialTheme.typography.bodySmall)
                                    }
                                    current.location?.takeIf { it.isNotBlank() }?.let {
                                        Text("${stringResource(R.string.inventory_field_location)}: $it", style = MaterialTheme.typography.bodySmall)
                                    }
                                    current.notes?.takeIf { it.isNotBlank() }?.let { n ->
                                        Text(
                                            stringResource(R.string.inventory_field_notes),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(n, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    current.issuedToName?.takeIf { it.isNotBlank() }?.let {
                                        Text(stringResource(R.string.inventory_issued_to_line, it), style = MaterialTheme.typography.bodySmall)
                                    }
                                    val checkoutMeta = parseCheckoutNoteMeta(current.checkoutNotes)
                                    checkoutMeta.issuedType?.let { type ->
                                        Text(
                                            stringResource(inventoryIssuedTypeRes(type)),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    checkoutMeta.deposit?.let { deposit ->
                                        Text(
                                            stringResource(R.string.inventory_checkout_deposit_line, deposit),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    current.dueAt?.takeIf { it.isNotBlank() }?.let {
                                        Text(stringResource(R.string.inventory_due_at_line, formatInventoryDue(it)), style = MaterialTheme.typography.bodySmall)
                                    }
                                    checkoutMeta.text.takeIf { it.isNotBlank() }?.let {
                                        Text(
                                            stringResource(R.string.inventory_checkout_notes_line, it),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    current.checkoutHandedOffBy?.takeIf { it.isNotBlank() }?.let { staff ->
                                        Text(
                                            stringResource(R.string.inventory_checkout_handed_off_line, staff),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    current.checkoutHandedOffAt?.takeIf { it.isNotBlank() }?.let { at ->
                                        Text(
                                            stringResource(R.string.inventory_checkout_handed_off_at_line, formatInventoryStamp(at)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        stringResource(R.string.inventory_created_at_line, formatInventoryStamp(current.createdAt)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        item {
                            Text(
                                stringResource(R.string.inventory_item_tickets_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (tickets.isEmpty()) {
                            item {
                                Text(
                                    stringResource(R.string.inventory_empty_tickets),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            items(tickets, key = { it.id }) { ticket ->
                                Card(
                                    modifier = Modifier.clickable {
                                        innerNav.navigate(com.divehub.app.ui.navigation.InnerRoutes.inventoryTicketDetail(ticket.id))
                                    },
                                    elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(ticket.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${ticketPriorityLabel(ticket.priority)} • ${ticketStatusLabel(ticket.status)}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text(
                                            stringResource(R.string.inventory_created_at_line, formatInventoryStamp(ticket.createdAt)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        ticket.description?.takeIf { it.isNotBlank() }?.let {
                                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (ticket.events.isNotEmpty()) {
                                            Text(
                                                stringResource(R.string.inventory_ticket_timeline_preview_count, ticket.events.size),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            ticket.events.sortedByDescending { it.at }.take(2).forEach { ev ->
                                                Text(
                                                    "• ${ticketEventLabel(ev.type)} — ${ev.at}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                ev.note?.takeIf { n -> n.isNotBlank() }?.let { note ->
                                                    Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        val deleteTarget = item
        if (showDeleteDialog && deleteTarget != null) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = false },
                title = { Text(stringResource(R.string.inventory_item_delete_title)) },
                text = { Text(stringResource(R.string.inventory_item_delete_message, deleteTarget.name)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (!mutationsEnabled) {
                                showDeleteDialog = false
                                error = graph.application.getString(R.string.inventory_mutations_blocked)
                                return@TextButton
                            }
                            scope.launch {
                                val repo = InventoryRepository(graph)
                                val c = resolveInventoryCenterId(graph)
                                if (c.isBlank()) {
                                    showDeleteDialog = false
                                    error = graph.application.getString(R.string.inventory_missing_center)
                                    return@launch
                                }
                                runCatching {
                                    repo.deleteItemRemote(c, itemId)
                                }.onSuccess {
                                    showDeleteDialog = false
                                    innerNav.popBackStack()
                                }.onFailure { e ->
                                    showDeleteDialog = false
                                    error = graph.application.userFacingErrorMessage(e)
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.common_delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = false }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                },
            )
        }
    }
}

private suspend fun updateTicketStatusRemote(
    graph: AppGraph,
    ticketId: String,
    status: String,
    onError: (String) -> Unit,
    onDone: suspend () -> Unit,
) {
    val repo = InventoryRepository(graph)
    val ticket = repo.loadTickets().firstOrNull { it.id == ticketId } ?: return
    val now = Instant.now().toString()
    val nextTicket = ticket.copy(
        status = status,
        startedAt = if (status == "in_progress" && ticket.startedAt == null) now else ticket.startedAt,
        completedAt = if (status == "completed") now else ticket.completedAt,
        events = ticket.events + MaintenanceTicketEventLocal(
            type = when (status) {
                "in_progress" -> "started"
                "completed" -> "completed"
                else -> "status_changed"
            },
            at = now,
            note = status,
        ),
    )
    val restoreItem = status == "completed" || status == "closed"
    val items = repo.loadItems()
    val nextItems = if (!restoreItem) {
        items
    } else {
        items.map { item ->
            if (item.id == ticket.itemId) item.copy(status = "available", condition = "good") else item
        }
    }
    val centerId = resolveInventoryCenterId(graph)
    if (centerId.isBlank()) {
        onError(graph.application.getString(R.string.inventory_missing_center))
        return
    }
    runCatching {
        // Ticket first, then restore item — same ordering as InventoryViewModel.updateTicketStatus.
        repo.upsertTicketRemote(centerId, nextTicket)
        if (restoreItem) {
            val it = nextItems.firstOrNull { it.id == ticket.itemId }
            if (it != null) {
                try {
                    repo.upsertItemRemote(centerId, it)
                } catch (itemErr: Exception) {
                    // Roll ticket back so we don't leave "completed" while the item
                    // is still out of service (opposite partial-write lie).
                    runCatching { repo.upsertTicketRemote(centerId, ticket) }
                    throw itemErr
                }
            }
        }
    }.onSuccess {
        onDone()
    }.onFailure { e ->
        onError(graph.application.userFacingErrorMessage(e))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryTicketDetailRoute(
    graph: AppGraph,
    innerNav: NavController,
    ticketId: String,
) {
    val scope = rememberCoroutineScope()
    var loading by remember(ticketId) { mutableStateOf(true) }
    var error by remember(ticketId) { mutableStateOf<String?>(null) }
    var remoteStale by remember(ticketId) { mutableStateOf(false) }
    var ticket by remember(ticketId) { mutableStateOf<MaintenanceTicketLocal?>(null) }
    var item by remember(ticketId) { mutableStateOf<InventoryItemLocal?>(null) }
    val mutationsEnabled = !remoteStale

    suspend fun reload() {
        val repo = InventoryRepository(graph)
        runCatching {
            val centerId = resolveInventoryCenterId(graph)
            val expectsRemote = centerId.isNotBlank()
            val syncErr = if (expectsRemote) {
                repo.syncFromRemoteWithFallback(centerId).third
            } else {
                null
            }
            val tickets = repo.loadTickets()
            val items = repo.loadItems()
            val foundTicket = tickets.firstOrNull { it.id == ticketId }
            val foundItem = foundTicket?.let { t -> items.firstOrNull { it.id == t.itemId } }
            Triple(foundTicket, foundItem, syncErr to expectsRemote)
        }.onSuccess { (t, i, syncMeta) ->
            val (syncErr, expectsRemote) = syncMeta
            ticket = t
            item = i
            loading = false
            error = syncErr
            remoteStale = expectsRemote && syncErr != null
        }.onFailure { e ->
            loading = false
            error = graph.application.userFacingErrorMessage(e)
            remoteStale = true
        }
    }

    LaunchedEffect(ticketId) { reload() }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { innerNav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { scope.launch { reload() } }) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.common_refresh))
                }
            }
            IosLargeTitle(title = stringResource(R.string.inventory_ticket_detail_title))
            if (remoteStale) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .background(Color(0xFFFFEBEE), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    Text(
                        stringResource(R.string.inventory_stale_banner),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    error?.takeIf { it.isNotBlank() }?.let { detail ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            detail,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            when {
            loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            ticket == null -> Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (error != null && !remoteStale) {
                        error ?: stringResource(R.string.common_error)
                    } else {
                        stringResource(R.string.inventory_ticket_not_found)
                    },
                    color = if (error != null && !remoteStale) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            else -> {
                val current = ticket ?: return@Column
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(current.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${ticketStatusLabel(current.status)} • ${ticketPriorityLabel(current.priority)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    stringResource(R.string.inventory_created_at_line, formatInventoryStamp(current.createdAt)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                current.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                }
                                if (current.checklist.isNotEmpty()) {
                                    Text(
                                        stringResource(R.string.inventory_ticket_checklist_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    current.checklist.forEach { entry ->
                                        Text("• $entry", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                current.signedBy?.takeIf { it.isNotBlank() }?.let { signer ->
                                    Text(
                                        stringResource(R.string.inventory_ticket_signed_by_line, signer),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    stringResource(R.string.inventory_ticket_item_section),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (item == null) {
                                    Text(
                                        stringResource(R.string.inventory_item_not_found),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    item?.let { i ->
                                        Text(i.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${inventoryCategoryLabel(i.category)} • ${inventoryStatusLabel(i.status)}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        TextButton(onClick = {
                                            innerNav.navigate(com.divehub.app.ui.navigation.InnerRoutes.inventoryItemDetail(i.id))
                                        }) {
                                            Text(stringResource(R.string.inventory_open_item))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    stringResource(R.string.inventory_ticket_timeline_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                current.startedAt?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        stringResource(R.string.inventory_ticket_started_at_line, it),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                current.completedAt?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        stringResource(R.string.inventory_ticket_completed_at_line, it),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (current.events.isEmpty()) {
                                    Text(
                                        stringResource(R.string.inventory_ticket_timeline_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    current.events.sortedByDescending { it.at }.forEach { ev ->
                                        Text(
                                            "• ${ticketEventLabel(ev.type)} — ${ev.at}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        ev.note?.takeIf { n -> n.isNotBlank() }?.let { note ->
                                            Text(
                                                note,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (current.status == "open") {
                                TextButton(
                                    enabled = mutationsEnabled,
                                    onClick = {
                                    if (!mutationsEnabled) {
                                        error = graph.application.getString(R.string.inventory_mutations_blocked)
                                        return@TextButton
                                    }
                                    scope.launch {
                                        updateTicketStatusRemote(
                                            graph = graph,
                                            ticketId = ticketId,
                                            status = "in_progress",
                                            onError = { error = it },
                                            onDone = { reload() },
                                        )
                                    }
                                }) { Text(stringResource(R.string.inventory_ticket_start)) }
                            }
                            if (current.status == "open" || current.status == "in_progress") {
                                TextButton(
                                    enabled = mutationsEnabled,
                                    onClick = {
                                    if (!mutationsEnabled) {
                                        error = graph.application.getString(R.string.inventory_mutations_blocked)
                                        return@TextButton
                                    }
                                    scope.launch {
                                        updateTicketStatusRemote(
                                            graph = graph,
                                            ticketId = ticketId,
                                            status = "completed",
                                            onError = { error = it },
                                            onDone = { reload() },
                                        )
                                    }
                                }) { Text(stringResource(R.string.inventory_ticket_complete)) }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun InventoryDashboardTab(state: InventoryUiState) {
    val total = state.items.size
    val available = state.items.count { it.status == "available" }
    val issued = state.items.count { it.status == "issued" }
    val maintenance = state.items.count { it.status == "maintenance" }
    val openTickets = state.tickets.count { it.status == "open" }
    val inProgressTickets = state.tickets.count { it.status == "in_progress" }
    val completedTickets = state.tickets.count { it.status == "completed" }
    val highOpenTickets = state.tickets.count {
        it.status == "open" && it.priority.equals("high", ignoreCase = true)
    }
    val issuedWithoutDue = state.items.count {
        it.status == "issued" && it.dueAt.isNullOrBlank()
    }
    val lowPriorityTickets = state.tickets.count { it.priority.equals("low", ignoreCase = true) }
    val mediumPriorityTickets = state.tickets.count { it.priority.equals("medium", ignoreCase = true) }
    val highPriorityTickets = state.tickets.count { it.priority.equals("high", ignoreCase = true) }
    val itemsTrend7d = remember(state.items) {
        buildDailyTrend7d(state.items.mapNotNull { parseIsoInstantOrNull(it.createdAt) })
    }
    val ticketsTrend7d = remember(state.tickets) {
        buildDailyTrend7d(state.tickets.mapNotNull { parseIsoInstantOrNull(it.createdAt) })
    }
    val trendMax = remember(itemsTrend7d, ticketsTrend7d) {
        maxOf(
            itemsTrend7d.maxOfOrNull { it.count } ?: 0,
            ticketsTrend7d.maxOfOrNull { it.count } ?: 0,
            1,
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { KpiCard(stringResource(R.string.inventory_kpi_total), total.toString()) }
        item { KpiCard(stringResource(R.string.inventory_kpi_available), available.toString()) }
        item { KpiCard(stringResource(R.string.inventory_kpi_issued), issued.toString()) }
        item { KpiCard(stringResource(R.string.inventory_kpi_maintenance), maintenance.toString()) }
        item { KpiCard(stringResource(R.string.inventory_kpi_tickets_open), openTickets.toString()) }
        item {
            Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.inventory_dashboard_status_breakdown),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.inventory_dashboard_status_line, available, issued, maintenance),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        stringResource(R.string.inventory_dashboard_tickets_line, openTickets, inProgressTickets, completedTickets),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (total > 0) {
            item {
                Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.inventory_dashboard_items_chart_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        DashboardProgressRow(
                            label = stringResource(R.string.inventory_filter_status_available),
                            value = available,
                            total = total,
                        )
                        DashboardProgressRow(
                            label = stringResource(R.string.inventory_filter_status_issued),
                            value = issued,
                            total = total,
                        )
                        DashboardProgressRow(
                            label = stringResource(R.string.inventory_filter_status_maintenance),
                            value = maintenance,
                            total = total,
                        )
                    }
                }
            }
        }
        if (state.tickets.isNotEmpty()) {
            val ticketTotal = state.tickets.size
            item {
                Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.inventory_dashboard_ticket_priority_chart_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        DashboardProgressRow(
                            label = stringResource(R.string.inventory_ticket_priority_low),
                            value = lowPriorityTickets,
                            total = ticketTotal,
                        )
                        DashboardProgressRow(
                            label = stringResource(R.string.inventory_ticket_priority_medium),
                            value = mediumPriorityTickets,
                            total = ticketTotal,
                        )
                        DashboardProgressRow(
                            label = stringResource(R.string.inventory_ticket_priority_high),
                            value = highPriorityTickets,
                            total = ticketTotal,
                        )
                    }
                }
            }
        }
        item {
            Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.inventory_reports_trend_7d),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.inventory_reports_trend_items_7d),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    itemsTrend7d.forEach { entry ->
                        DashboardProgressRow(
                            label = entry.date.toString(),
                            value = entry.count,
                            total = trendMax,
                        )
                    }
                    Text(
                        stringResource(R.string.inventory_reports_trend_tickets_7d),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    ticketsTrend7d.forEach { entry ->
                        DashboardProgressRow(
                            label = entry.date.toString(),
                            value = entry.count,
                            total = trendMax,
                        )
                    }
                }
            }
        }
        if (highOpenTickets > 0 || issuedWithoutDue > 0) {
            item {
                Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            stringResource(R.string.inventory_dashboard_alerts_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (highOpenTickets > 0) {
                            Text(
                                stringResource(R.string.inventory_dashboard_alert_high_tickets, highOpenTickets),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (issuedWithoutDue > 0) {
                            Text(
                                stringResource(R.string.inventory_dashboard_alert_no_due, issuedWithoutDue),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardProgressRow(label: String, value: Int, total: Int) {
    val fraction = if (total <= 0) 0f else (value.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text("$value/$total", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun InventoryListTab(
    state: InventoryUiState,
    onCheckout: (InventoryItemLocal) -> Unit,
    onCheckIn: (String) -> Unit,
    onMaintenance: (InventoryItemLocal) -> Unit,
    onEdit: (InventoryItemLocal) -> Unit,
    onOpenDetails: (InventoryItemLocal) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }
    var categoryFilter by remember { mutableStateOf("all") }
    var conditionFilter by remember { mutableStateOf("all") }
    var dueFilter by remember { mutableStateOf("all") }
    var sortFilter by remember { mutableStateOf("recent") }
    val categories = remember(state.items) {
        state.items
            .map { it.category.trim().ifBlank { "other" } }
            .distinct()
            .sorted()
    }
    val normalizedQuery = searchQuery.trim().lowercase()
    val filteredItems = state.items.filter { item ->
        val normalizedStatus = item.status.trim().lowercase()
        val statusMatches = statusFilter == "all" || normalizedStatus == statusFilter
        val normalizedCategory = item.category.trim().ifBlank { "other" }
        val categoryMatches = categoryFilter == "all" || normalizedCategory == categoryFilter
        val normalizedCondition = item.condition.trim().lowercase()
        val conditionMatches = conditionFilter == "all" || normalizedCondition == conditionFilter
        val dueDate = parseIsoInstantOrNull(item.dueAt)
        val dueMatches = when (dueFilter) {
            "all" -> true
            "with_due" -> !item.dueAt.isNullOrBlank()
            "no_due" -> item.dueAt.isNullOrBlank()
            "overdue" -> item.status == "issued" && dueDate != null && dueDate.isBefore(Instant.now())
            else -> true
        }
        val searchableFields = listOf(
            item.name,
            normalizedCategory,
            normalizedStatus,
            normalizedCondition,
            item.size.orEmpty(),
            item.location.orEmpty(),
            item.issuedToName.orEmpty(),
            item.checkoutHandedOffBy.orEmpty(),
            item.notes.orEmpty(),
        )
        val searchMatches = normalizedQuery.isEmpty() || searchableFields.any { field ->
            field.lowercase().contains(normalizedQuery)
        }
        statusMatches && categoryMatches && conditionMatches && dueMatches && searchMatches
    }.let { items ->
        when (sortFilter) {
            "oldest" -> items.sortedBy { parseIsoInstantOrNull(it.createdAt) ?: Instant.EPOCH }
            "name_az" -> items.sortedBy { it.name.lowercase() }
            "name_za" -> items.sortedByDescending { it.name.lowercase() }
            else -> items.sortedByDescending { parseIsoInstantOrNull(it.createdAt) ?: Instant.EPOCH }
        }
    }
    val issuedCount = filteredItems.count { it.status == "issued" }
    val maintenanceCount = filteredItems.count { it.status == "maintenance" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text(stringResource(R.string.inventory_search_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            val filtersActive = searchQuery.isNotBlank() ||
                statusFilter != "all" ||
                categoryFilter != "all" ||
                conditionFilter != "all" ||
                dueFilter != "all" ||
                sortFilter != "recent"
            if (filtersActive) {
                TextButton(
                    onClick = {
                        searchQuery = ""
                        statusFilter = "all"
                        categoryFilter = "all"
                        conditionFilter = "all"
                        dueFilter = "all"
                        sortFilter = "recent"
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.inventory_reset_filters))
                }
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_status_all),
                    selected = statusFilter == "all",
                    onClick = { statusFilter = "all" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_status_available),
                    selected = statusFilter == "available",
                    onClick = { statusFilter = "available" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_status_issued),
                    selected = statusFilter == "issued",
                    onClick = { statusFilter = "issued" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_status_maintenance),
                    selected = statusFilter == "maintenance",
                    onClick = { statusFilter = "maintenance" },
                )
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_category_all),
                    selected = categoryFilter == "all",
                    onClick = { categoryFilter = "all" },
                )
                categories.forEach { category ->
                    IosCapsuleChip(
                    text = inventoryCategoryLabel(category),
                    selected = categoryFilter == category,
                    onClick = { categoryFilter = category },
                )
                }
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_condition_all),
                    selected = conditionFilter == "all",
                    onClick = { conditionFilter = "all" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_condition_good),
                    selected = conditionFilter == "good",
                    onClick = { conditionFilter = "good" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_condition_needs_service),
                    selected = conditionFilter == "needs_service",
                    onClick = { conditionFilter = "needs_service" },
                )
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_due_all),
                    selected = dueFilter == "all",
                    onClick = { dueFilter = "all" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_due_with_due),
                    selected = dueFilter == "with_due",
                    onClick = { dueFilter = "with_due" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_due_no_due),
                    selected = dueFilter == "no_due",
                    onClick = { dueFilter = "no_due" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_due_overdue),
                    selected = dueFilter == "overdue",
                    onClick = { dueFilter = "overdue" },
                )
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_sort_recent),
                    selected = sortFilter == "recent",
                    onClick = { sortFilter = "recent" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_sort_oldest),
                    selected = sortFilter == "oldest",
                    onClick = { sortFilter = "oldest" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_sort_name_az),
                    selected = sortFilter == "name_az",
                    onClick = { sortFilter = "name_az" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_sort_name_za),
                    selected = sortFilter == "name_za",
                    onClick = { sortFilter = "name_za" },
                )
            }
        }
        item {
            Text(
                text = stringResource(
                    R.string.inventory_list_kpi,
                    filteredItems.size,
                    issuedCount,
                    maintenanceCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.items.isEmpty()) {
            item { Text(stringResource(R.string.inventory_empty_items)) }
        } else if (filteredItems.isEmpty()) {
            item { Text(stringResource(R.string.inventory_empty_filter)) }
        } else {
            items(filteredItems, key = { it.id }) { item ->
                Card(
                    modifier = Modifier.clickable { onOpenDetails(item) },
                    elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${inventoryCategoryLabel(item.category)} • ${inventoryStatusLabel(item.status)} • ${inventoryConditionLabel(item.condition)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        item.size?.takeIf { it.isNotBlank() }?.let {
                            Text("${stringResource(R.string.inventory_field_size)}: $it", style = MaterialTheme.typography.bodySmall)
                        }
                        item.location?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (item.status == "issued") {
                            item.issuedToName?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    stringResource(R.string.inventory_issued_to_line, it),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            item.dueAt?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    stringResource(R.string.inventory_due_at_line, formatInventoryDue(it)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            item.checkoutHandedOffBy?.takeIf { it.isNotBlank() }?.let { staff ->
                                Text(
                                    stringResource(R.string.inventory_checkout_handed_off_line, staff),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onEdit(item) }) {
                                Icon(Icons.Default.Edit, contentDescription = null)
                                Text(stringResource(R.string.inventory_action_edit))
                            }
                            if (item.status == "issued") {
                                TextButton(onClick = { onCheckIn(item.id) }) {
                                    Text(stringResource(R.string.inventory_action_checkin))
                                }
                            } else {
                                TextButton(onClick = { onCheckout(item) }) {
                                    Text(stringResource(R.string.inventory_action_checkout))
                                }
                            }
                            TextButton(onClick = { onMaintenance(item) }) {
                                Text(stringResource(R.string.inventory_action_inspect))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val inventoryCategoryCodes = listOf(
    "wetsuit",
    "bcd",
    "regulator",
    "fins",
    "mask",
    "snorkel",
    "boot",
    "glove",
    "weight",
    "tank",
    "computer",
    "camera",
    "flashlight",
    "compensator",
    "other",
)

private fun inventoryCategoryLabel(context: Context, category: String): String {
    val code = category.trim().lowercase()
    val res = when (code) {
        "wetsuit" -> R.string.ui_gear_category_wetsuit
        "bcd" -> R.string.ui_gear_category_bcd
        "regulator" -> R.string.ui_gear_category_regulator
        "fins" -> R.string.ui_gear_category_fins
        "mask" -> R.string.ui_gear_category_mask
        "snorkel" -> R.string.ui_gear_category_snorkel
        "boot" -> R.string.ui_gear_category_boot
        "glove" -> R.string.ui_gear_category_glove
        "weight" -> R.string.ui_gear_category_weight
        "tank" -> R.string.ui_gear_category_tank
        "computer" -> R.string.ui_gear_category_computer
        "camera" -> R.string.ui_gear_category_camera
        "flashlight" -> R.string.ui_gear_category_flashlight
        "compensator" -> R.string.ui_gear_category_compensator
        "other" -> R.string.ui_gear_category_other
        else -> null
    }
    return if (res != null) {
        context.getString(res)
    } else {
        category.trim().ifBlank { context.getString(R.string.ui_gear_category_other) }
    }
}

@Composable
private fun inventoryCategoryLabel(category: String): String =
    inventoryCategoryLabel(LocalContext.current, category)

private fun inventoryStatusLabel(context: Context, status: String): String {
    val key = status.trim().lowercase()
    val res = when (key) {
        "available" -> R.string.inventory_filter_status_available
        "issued" -> R.string.inventory_filter_status_issued
        "maintenance" -> R.string.inventory_filter_status_maintenance
        "", "unknown" -> R.string.inventory_status_unknown
        else -> null
    }
    return if (res != null) context.getString(res) else status
}

@Composable
private fun inventoryStatusLabel(status: String): String =
    inventoryStatusLabel(LocalContext.current, status)

@Composable
private fun inventoryConditionLabel(condition: String): String = when (condition.trim().lowercase()) {
    "good" -> stringResource(R.string.inventory_filter_condition_good)
    "needs_service" -> stringResource(R.string.inventory_filter_condition_needs_service)
    else -> condition
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemEditorSheet(
    initial: ItemDraft,
    onDismiss: () -> Unit,
    onSubmit: (ItemDraft) -> Unit,
) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var category by remember(initial.id) { mutableStateOf(initial.category.ifBlank { "other" }) }
    val categoryOptions = remember(initial.category) {
        val current = initial.category.trim()
        if (current.isNotEmpty() && inventoryCategoryCodes.none { it.equals(current, ignoreCase = true) }) {
            inventoryCategoryCodes + current
        } else {
            inventoryCategoryCodes
        }
    }
    var size by remember(initial.id) { mutableStateOf(initial.size) }
    var location by remember(initial.id) { mutableStateOf(initial.location) }
    var condition by remember(initial.id) { mutableStateOf(initial.condition.ifBlank { "good" }) }
    var notes by remember(initial.id) { mutableStateOf(initial.notes) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (initial.id == null) stringResource(R.string.inventory_add_item) else stringResource(R.string.inventory_edit_item),
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.inventory_field_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.inventory_field_category),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                categoryOptions.forEach { code ->
                    IosCapsuleChip(
                        text = inventoryCategoryLabel(code),
                        selected = category.equals(code, ignoreCase = true),
                        onClick = { category = code },
                    )
                }
            }
            OutlinedTextField(
                value = size,
                onValueChange = { size = it },
                label = { Text(stringResource(R.string.inventory_field_size)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = location,
                onValueChange = { location = it },
                label = { Text(stringResource(R.string.inventory_field_location)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.inventory_field_condition),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_condition_good),
                    selected = condition.equals("good", ignoreCase = true),
                    onClick = { condition = "good" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_filter_condition_needs_service),
                    selected = condition.equals("needs_service", ignoreCase = true),
                    onClick = { condition = "needs_service" },
                )
            }
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.inventory_field_notes)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
                TextButton(
                    onClick = {
                        onSubmit(
                            ItemDraft(
                                id = initial.id,
                                name = name,
                                category = category,
                                size = size,
                                location = location,
                                condition = condition,
                                notes = notes,
                            ),
                        )
                    },
                    enabled = name.trim().isNotEmpty(),
                ) {
                    Text(stringResource(R.string.common_save))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckoutSheet(
    initial: CheckoutDraft,
    onDismiss: () -> Unit,
    onSearchUsers: suspend (String) -> List<UserDto>,
    onSubmit: (CheckoutDraft) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var issuedTo by remember(initial.itemId) { mutableStateOf(initial.issuedToName) }
    var issuedToType by remember(initial.itemId) { mutableStateOf(initial.issuedToType) }
    var dueAt by remember(initial.itemId) { mutableStateOf(initial.dueAt) }
    var notes by remember(initial.itemId) { mutableStateOf(initial.notes) }
    var depositAmount by remember(initial.itemId) { mutableStateOf(initial.depositAmount) }
    var handedOffBy by remember(initial.itemId) { mutableStateOf(initial.handedOffBy) }
    var signatureBase64 by remember(initial.itemId) { mutableStateOf(initial.signatureBase64) }
    var showSignaturePad by remember { mutableStateOf(false) }
    var showDuePicker by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<UserDto>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var staffCandidates by remember { mutableStateOf<List<UserDto>>(emptyList()) }
    var staffSearching by remember { mutableStateOf(false) }
    var staffSearchJob by remember { mutableStateOf<Job?>(null) }

    SignaturePadSheet(
        visible = showSignaturePad,
        onDismiss = { showSignaturePad = false },
        onConfirm = { signatureBase64 = it },
    )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.inventory_checkout_title, initial.itemName),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.inventory_checkout_issued_to),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("client", "instructor", "employee").forEach { type ->
                    IosCapsuleChip(
                        text = stringResource(inventoryIssuedTypeRes(type)),
                        selected = issuedToType.equals(type, ignoreCase = true),
                        onClick = { issuedToType = type },
                    )
                }
            }
            OutlinedTextField(
                value = issuedTo,
                onValueChange = { value ->
                    issuedTo = value
                    searchJob?.cancel()
                    searchJob = scope.launch {
                        delay(350)
                        val q = value.trim()
                        if (q.length < 2) {
                            candidates = emptyList()
                            searching = false
                            return@launch
                        }
                        searching = true
                        candidates = runCatching { onSearchUsers(q) }.getOrDefault(emptyList())
                        searching = false
                    }
                },
                label = { Text(stringResource(R.string.inventory_checkout_issued_to)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (searching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            candidates.take(8).forEach { user ->
                TextButton(
                    onClick = {
                        issuedTo = user.displayName()
                        candidates = emptyList()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        buildString {
                            append(user.displayName())
                            if (user.email.isNotBlank()) append(" · ").append(user.email)
                        },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { showDuePicker = true }) {
                    Text(
                        if (dueAt.isBlank()) {
                            stringResource(R.string.inventory_checkout_due_at)
                        } else {
                            stringResource(R.string.inventory_due_at_line, formatInventoryDue(dueAt))
                        },
                    )
                }
                if (dueAt.isNotBlank()) {
                    TextButton(onClick = { dueAt = "" }) {
                        Text(stringResource(R.string.trip_book_clear_date))
                    }
                }
            }
            if (showDuePicker) {
                val pickerState = rememberDatePickerState()
                DatePickerDialog(
                    onDismissRequest = { showDuePicker = false },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val millis = pickerState.selectedDateMillis
                                if (millis != null) {
                                    dueAt = Instant.ofEpochMilli(millis)
                                        .atZone(ZoneOffset.UTC)
                                        .toLocalDate()
                                        .toString()
                                }
                                showDuePicker = false
                            },
                        ) { Text(stringResource(R.string.common_done)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDuePicker = false }) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    },
                ) { DatePicker(state = pickerState) }
            }
            OutlinedTextField(
                value = depositAmount,
                onValueChange = { raw ->
                    val cleaned = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
                    val dot = cleaned.indexOf('.')
                    depositAmount = if (dot < 0) {
                        cleaned
                    } else {
                        cleaned.substring(0, dot + 1) + cleaned.substring(dot + 1).replace(".", "")
                    }
                },
                label = { Text(stringResource(R.string.inventory_checkout_deposit_optional)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.inventory_checkout_notes)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = handedOffBy,
                onValueChange = { value ->
                    handedOffBy = value
                    staffSearchJob?.cancel()
                    staffSearchJob = scope.launch {
                        delay(350)
                        val q = value.trim()
                        if (q.length < 2) {
                            staffCandidates = emptyList()
                            staffSearching = false
                            return@launch
                        }
                        staffSearching = true
                        staffCandidates = runCatching { onSearchUsers(q) }.getOrDefault(emptyList())
                        staffSearching = false
                    }
                },
                label = { Text(stringResource(R.string.inventory_checkout_handed_off_by)) },
                supportingText = { Text(stringResource(R.string.inventory_checkout_handed_off_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (staffSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            staffCandidates.take(8).forEach { user ->
                TextButton(
                    onClick = {
                        handedOffBy = user.displayName()
                        staffCandidates = emptyList()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        buildString {
                            append(user.displayName())
                            if (user.email.isNotBlank()) append(" · ").append(user.email)
                        },
                    )
                }
            }
            IosBorderedButton(
                onClick = { showSignaturePad = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (signatureBase64.isNotBlank()) {
                        stringResource(R.string.inventory_signature_added)
                    } else {
                        stringResource(R.string.inventory_signature_add)
                    },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
                TextButton(
                    onClick = {
                        onSubmit(
                            initial.copy(
                                issuedToName = issuedTo,
                                issuedToType = issuedToType,
                                dueAt = dueAt,
                                notes = notes,
                                depositAmount = depositAmount,
                                handedOffBy = handedOffBy,
                                signatureBase64 = signatureBase64,
                            ),
                        )
                    },
                    enabled = issuedTo.trim().isNotEmpty() &&
                        handedOffBy.trim().isNotEmpty() &&
                        signatureBase64.isNotBlank(),
                ) {
                    Text(stringResource(R.string.inventory_action_checkout))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InspectionSheet(
    initial: InspectionDraft,
    onDismiss: () -> Unit,
    onSubmit: (InspectionDraft) -> Unit,
) {
    var title by remember(initial.itemId) { mutableStateOf(initial.title) }
    var description by remember(initial.itemId) { mutableStateOf(initial.description) }
    var priority by remember(initial.itemId) {
        mutableStateOf(
            when (initial.priority.trim().lowercase()) {
                "low" -> "low"
                "high" -> "high"
                else -> "medium"
            },
        )
    }
    var checkVisual by remember(initial.itemId) { mutableStateOf(initial.checkVisual) }
    var checkPressure by remember(initial.itemId) { mutableStateOf(initial.checkPressure) }
    var checkSanitized by remember(initial.itemId) { mutableStateOf(initial.checkSanitized) }
    var signedBy by remember(initial.itemId) { mutableStateOf(initial.signedBy) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.inventory_inspection_title, initial.itemName),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.inventory_inspection_ticket_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.inventory_inspection_ticket_description)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.inventory_inspection_priority),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_ticket_priority_low),
                    selected = priority == "low",
                    onClick = { priority = "low" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_ticket_priority_medium),
                    selected = priority == "medium",
                    onClick = { priority = "medium" },
                )
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_ticket_priority_high),
                    selected = priority == "high",
                    onClick = { priority = "high" },
                )
            }
            Text(
                stringResource(R.string.inventory_inspection_checklist_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checkVisual, onCheckedChange = { checkVisual = it })
                Text(stringResource(R.string.inventory_check_visual))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checkPressure, onCheckedChange = { checkPressure = it })
                Text(stringResource(R.string.inventory_check_pressure))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checkSanitized, onCheckedChange = { checkSanitized = it })
                Text(stringResource(R.string.inventory_check_sanitized))
            }
            OutlinedTextField(
                value = signedBy,
                onValueChange = { signedBy = it },
                label = { Text(stringResource(R.string.inventory_inspection_signed_by)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
                TextButton(
                    onClick = {
                        onSubmit(
                            initial.copy(
                                title = title,
                                description = description,
                                priority = priority,
                                checkVisual = checkVisual,
                                checkPressure = checkPressure,
                                checkSanitized = checkSanitized,
                                signedBy = signedBy,
                            ),
                        )
                    },
                    enabled = title.trim().isNotEmpty(),
                ) {
                    Text(stringResource(R.string.inventory_action_inspect))
                }
            }
        }
    }
}

@Composable
private fun InventoryMaintenanceTab(
    state: InventoryUiState,
    onSetInProgress: (String) -> Unit,
    onSetCompleted: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenTicket: (String) -> Unit,
) {
    var statusFilter by remember { mutableStateOf("all") }
    var priorityFilter by remember { mutableStateOf("all") }
    val filteredTickets = remember(state.tickets, statusFilter, priorityFilter) {
        state.tickets.filter { ticket ->
            val statusOk = statusFilter == "all" || ticket.status.equals(statusFilter, ignoreCase = true)
            val normalizedPriority = ticket.priority.trim().lowercase().ifBlank { "medium" }
            val priorityOk = priorityFilter == "all" || normalizedPriority == priorityFilter
            statusOk && priorityOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("all", "open", "in_progress", "completed").forEach { status ->
                    IosCapsuleChip(
                    text = ticketStatusLabel(status),
                    selected = statusFilter == status,
                    onClick = { statusFilter = status },
                )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IosCapsuleChip(
                    text = stringResource(R.string.inventory_maintenance_filter_priority_all),
                    selected = priorityFilter == "all",
                    onClick = { priorityFilter = "all" },
                )
                listOf("low", "medium", "high").forEach { pr ->
                    IosCapsuleChip(
                    text = ticketPriorityLabel(pr),
                    selected = priorityFilter == pr,
                    onClick = { priorityFilter = pr },
                )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (statusFilter != "all" || priorityFilter != "all") {
                TextButton(
                    onClick = {
                        statusFilter = "all"
                        priorityFilter = "all"
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.inventory_reset_filters))
                }
            }
            Text(
                stringResource(
                    R.string.inventory_maintenance_kpi,
                    filteredTickets.size,
                    filteredTickets.count { it.status == "open" },
                    filteredTickets.count { it.status == "in_progress" },
                    filteredTickets.count { it.status == "completed" },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.tickets.isEmpty()) {
            item { Text(stringResource(R.string.inventory_empty_tickets)) }
        } else if (filteredTickets.isEmpty()) {
            item { Text(stringResource(R.string.inventory_empty_filter)) }
        } else {
            items(filteredTickets, key = { it.id }) { ticket ->
                Card(
                    modifier = Modifier.clickable { onOpenTicket(ticket.id) },
                    elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(ticket.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(ticket.itemName, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "${ticketPriorityLabel(ticket.priority)} • ${ticketStatusLabel(ticket.status)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            stringResource(R.string.inventory_created_at_line, formatInventoryStamp(ticket.createdAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ticket.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onOpenItem(ticket.itemId) }) {
                                Text(stringResource(R.string.inventory_open_item))
                            }
                            if (ticket.status == "open") {
                                TextButton(onClick = { onSetInProgress(ticket.id) }) {
                                    Text(stringResource(R.string.inventory_ticket_start))
                                }
                            }
                            if (ticket.status == "open" || ticket.status == "in_progress") {
                                TextButton(onClick = { onSetCompleted(ticket.id) }) {
                                    Text(stringResource(R.string.inventory_ticket_complete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun ticketStatusLabel(context: Context, status: String): String {
    val res = when (status.trim().lowercase()) {
        "all" -> R.string.inventory_ticket_filter_all
        "open" -> R.string.inventory_ticket_status_open
        "in_progress" -> R.string.inventory_ticket_status_in_progress
        "completed" -> R.string.inventory_ticket_status_completed
        "", "unknown" -> R.string.inventory_status_unknown
        else -> null
    }
    return if (res != null) context.getString(res) else status
}

@Composable
private fun ticketStatusLabel(status: String): String =
    ticketStatusLabel(LocalContext.current, status)

@Composable
private fun ticketEventLabel(type: String): String = when (type.lowercase()) {
    "opened" -> stringResource(R.string.inventory_ticket_event_opened)
    "started" -> stringResource(R.string.inventory_ticket_event_started)
    "completed" -> stringResource(R.string.inventory_ticket_event_completed)
    else -> type
}

private fun ticketPriorityLabel(context: Context, priority: String): String {
    val res = when (priority.trim().lowercase()) {
        "low" -> R.string.inventory_ticket_priority_low
        "high" -> R.string.inventory_ticket_priority_high
        "medium", "" -> R.string.inventory_ticket_priority_medium
        else -> null
    }
    return if (res != null) context.getString(res) else priority
}

@Composable
private fun ticketPriorityLabel(priority: String): String =
    ticketPriorityLabel(LocalContext.current, priority)

@Composable
private fun InventoryReportsTab(state: InventoryUiState) {
    val context = LocalContext.current
    val now = remember { Instant.now() }
    val itemsLast7d = state.items.count { item ->
        parseIsoInstantOrNull(item.createdAt)?.isAfter(now.minusSeconds(7L * 24L * 3600L)) == true
    }
    val ticketsLast7d = state.tickets.count { ticket ->
        parseIsoInstantOrNull(ticket.createdAt)?.isAfter(now.minusSeconds(7L * 24L * 3600L)) == true
    }
    val itemsLast30d = state.items.count { item ->
        parseIsoInstantOrNull(item.createdAt)?.isAfter(now.minusSeconds(30L * 24L * 3600L)) == true
    }
    val ticketsLast30d = state.tickets.count { ticket ->
        parseIsoInstantOrNull(ticket.createdAt)?.isAfter(now.minusSeconds(30L * 24L * 3600L)) == true
    }
    val issuedWithPastDue = state.items.count { item ->
        item.status == "issued" && parseIsoInstantOrNull(item.dueAt).let { due -> due != null && due.isBefore(now) }
    }
    val byCategory = state.items.groupBy { it.category }.mapValues { it.value.size }.toList().sortedByDescending { it.second }
    val byItemStatus = state.items
        .groupBy { it.status.trim().lowercase() }
        .mapValues { it.value.size }
        .toList()
        .sortedByDescending { it.second }
    val ticketByStatus = state.tickets
        .groupBy { it.status.trim().lowercase() }
        .mapValues { it.value.size }
        .toList()
        .sortedByDescending { it.second }
    val ticketByPriority = state.tickets
        .groupBy { it.priority.trim().lowercase().ifBlank { "medium" } }
        .mapValues { it.value.size }
        .toList()
        .sortedByDescending { it.second }
    val itemsTrend7d = remember(state.items) {
        buildDailyTrend7d(state.items.mapNotNull { parseIsoInstantOrNull(it.createdAt) })
    }
    val ticketsTrend7d = remember(state.tickets) {
        buildDailyTrend7d(state.tickets.mapNotNull { parseIsoInstantOrNull(it.createdAt) })
    }
    val trendMax = remember(itemsTrend7d, ticketsTrend7d) {
        maxOf(
            itemsTrend7d.maxOfOrNull { it.count } ?: 0,
            ticketsTrend7d.maxOfOrNull { it.count } ?: 0,
            1,
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { KpiCard(stringResource(R.string.inventory_reports_total_items), state.items.size.toString()) }
        item { KpiCard(stringResource(R.string.inventory_reports_total_tickets), state.tickets.size.toString()) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        val reportText = buildInventoryReportText(context, state)
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.inventory_reports_export_subject))
                            putExtra(Intent.EXTRA_TEXT, reportText)
                        }
                        context.startActivity(
                            Intent.createChooser(
                                sendIntent,
                                context.getString(R.string.inventory_reports_export_share),
                            ),
                        )
                    },
                ) {
                    Text(stringResource(R.string.inventory_reports_export_share))
                }
                TextButton(
                    onClick = {
                        val reportCsv = buildInventoryReportCsv(state)
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.inventory_reports_export_subject))
                            putExtra(Intent.EXTRA_TEXT, reportCsv)
                        }
                        context.startActivity(
                            Intent.createChooser(
                                sendIntent,
                                context.getString(R.string.inventory_reports_export_share_csv),
                            ),
                        )
                    },
                ) {
                    Text(stringResource(R.string.inventory_reports_export_share_csv))
                }
            }
        }
        item {
            Text(
                stringResource(R.string.inventory_reports_recent_activity),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.inventory_reports_recent_items_7d))
                Text(itemsLast7d.toString(), fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.inventory_reports_recent_tickets_7d))
                Text(ticketsLast7d.toString(), fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.inventory_reports_recent_items_30d))
                Text(itemsLast30d.toString(), fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.inventory_reports_recent_tickets_30d))
                Text(ticketsLast30d.toString(), fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.inventory_reports_overdue_issued))
                Text(
                    issuedWithPastDue.toString(),
                    fontWeight = FontWeight.SemiBold,
                    color = if (issuedWithPastDue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        item {
            Text(
                stringResource(R.string.inventory_reports_trend_7d),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        item {
            Text(
                stringResource(R.string.inventory_reports_trend_items_7d),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        items(itemsTrend7d, key = { "items_${it.date}" }) { entry ->
            DashboardProgressRow(
                label = entry.date.toString(),
                value = entry.count,
                total = trendMax,
            )
        }
        item {
            Text(
                stringResource(R.string.inventory_reports_trend_tickets_7d),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        items(ticketsTrend7d, key = { "tickets_${it.date}" }) { entry ->
            DashboardProgressRow(
                label = entry.date.toString(),
                value = entry.count,
                total = trendMax,
            )
        }
        item { Text(stringResource(R.string.inventory_reports_by_category), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
        if (byCategory.isEmpty()) {
            item { Text(stringResource(R.string.inventory_empty_items)) }
        } else {
            items(byCategory, key = { it.first }) { (category, count) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(inventoryCategoryLabel(category))
                    Text(count.toString(), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            Text(
                stringResource(R.string.inventory_reports_by_item_status),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (byItemStatus.isEmpty()) {
            item { Text(stringResource(R.string.inventory_empty_items)) }
        } else {
            items(byItemStatus, key = { it.first }) { (status, count) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(inventoryStatusLabel(status))
                    Text(count.toString(), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            Text(
                stringResource(R.string.inventory_reports_tickets_by_status),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (ticketByStatus.isEmpty()) {
            item { Text(stringResource(R.string.inventory_empty_tickets)) }
        } else {
            items(ticketByStatus, key = { it.first }) { (status, count) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(ticketStatusLabel(status))
                    Text(count.toString(), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            Text(
                stringResource(R.string.inventory_reports_tickets_by_priority),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (ticketByPriority.isEmpty()) {
            item { Text(stringResource(R.string.inventory_empty_tickets)) }
        } else {
            items(ticketByPriority, key = { it.first }) { (priority, count) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(ticketPriorityLabel(priority))
                    Text(count.toString(), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun parseIsoInstantOrNull(value: String?): Instant? {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return null
    runCatching { Instant.parse(raw) }.getOrNull()?.let { return it }
    return runCatching {
        LocalDate.parse(raw).atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant()
    }.getOrNull()
}

private data class CheckoutNoteMeta(
    val text: String,
    val issuedType: String?,
    val deposit: String?,
)

private fun parseCheckoutNoteMeta(raw: String?): CheckoutNoteMeta {
    val source = raw?.trim().orEmpty()
    if (source.isEmpty()) return CheckoutNoteMeta("", null, null)
    val chunks = source.split(" | ")
    val metaBits = chunks.last().split(";").map { it.trim() }
    val issuedType = metaBits.firstOrNull { it.startsWith("type=") }
        ?.substringAfter("type=")
        ?.trim()
        ?.takeIf { it == "client" || it == "instructor" || it == "employee" }
    val deposit = metaBits.firstOrNull { it.startsWith("deposit=") }
        ?.substringAfter("deposit=")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    val text = if (issuedType != null || deposit != null) {
        chunks.dropLast(1).joinToString(" | ").trim()
    } else {
        source
    }
    return CheckoutNoteMeta(text, issuedType, deposit)
}

private fun formatInventoryStamp(raw: String): String {
    val instant = parseIsoInstantOrNull(raw) ?: return raw.trim()
    return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
        .withZone(ZoneId.systemDefault())
        .format(instant)
}

private fun formatInventoryDue(raw: String): String {
    val trimmed = raw.trim()
    runCatching { LocalDate.parse(trimmed) }.getOrNull()?.let { day ->
        return day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
    parseIsoInstantOrNull(trimmed)?.let { instant ->
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withZone(ZoneId.systemDefault())
            .format(instant)
    }
    return trimmed
}

private fun inventoryIssuedTypeRes(type: String): Int = when (type.trim().lowercase()) {
    "instructor" -> R.string.inventory_issued_type_instructor
    "employee" -> R.string.inventory_issued_type_employee
    else -> R.string.inventory_issued_type_client
}

private fun shareInventoryReport(context: Context, subject: String, body: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(intent, subject))
}

private fun buildInventoryReportText(context: Context, state: InventoryUiState): String {
    val byCategory = state.items.groupBy { it.category.trim().ifBlank { "other" } }
    val byItemStatus = state.items.groupBy { it.status.trim().ifBlank { "unknown" } }
    val byTicketStatus = state.tickets.groupBy { it.status.trim().ifBlank { "unknown" } }
    val byTicketPriority = state.tickets.groupBy { it.priority.trim().ifBlank { "medium" } }
    val overdueIssued = state.items.count { item ->
        item.status == "issued" && parseIsoInstantOrNull(item.dueAt)?.isBefore(Instant.now()) == true
    }
    val itemTrend7d = buildDailyTrend7d(state.items.mapNotNull { parseIsoInstantOrNull(it.createdAt) })
    val ticketTrend7d = buildDailyTrend7d(state.tickets.mapNotNull { parseIsoInstantOrNull(it.createdAt) })

    fun section(title: String, rows: List<Pair<String, Int>>): String {
        if (rows.isEmpty()) return context.getString(R.string.inventory_report_na, title)
        return buildString {
            appendLine("$title:")
            rows.forEach { (name, count) -> appendLine("- $name: $count") }
        }.trimEnd()
    }

    return buildString {
        appendLine(context.getString(R.string.inventory_report_share_title))
        appendLine(
            context.getString(
                R.string.inventory_report_generated,
                DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                    .withZone(ZoneId.systemDefault())
                    .format(Instant.now()),
            ),
        )
        appendLine()
        appendLine(context.getString(R.string.inventory_report_totals))
        appendLine("- " + context.getString(R.string.inventory_report_items, state.items.size))
        appendLine("- " + context.getString(R.string.inventory_report_tickets, state.tickets.size))
        appendLine("- " + context.getString(R.string.inventory_report_overdue, overdueIssued))
        appendLine()
        appendLine(context.getString(R.string.inventory_report_trend))
        val trendDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        itemTrend7d.forEach {
            appendLine(
                "- " + context.getString(
                    R.string.inventory_report_trend_items,
                    it.date.format(trendDate),
                    it.count,
                ),
            )
        }
        ticketTrend7d.forEach {
            appendLine(
                "- " + context.getString(
                    R.string.inventory_report_trend_tickets,
                    it.date.format(trendDate),
                    it.count,
                ),
            )
        }
        appendLine()
        appendLine(
            section(
                title = context.getString(R.string.inventory_report_by_status),
                rows = byItemStatus
                    .map { (key, items) -> inventoryStatusLabel(context, key) to items.size }
                    .sortedByDescending { it.second },
            ),
        )
        appendLine()
        appendLine(
            section(
                title = context.getString(R.string.inventory_report_by_category),
                rows = byCategory
                    .map { (key, items) -> inventoryCategoryLabel(context, key) to items.size }
                    .sortedByDescending { it.second },
            ),
        )
        appendLine()
        appendLine(
            section(
                title = context.getString(R.string.inventory_report_tickets_status),
                rows = byTicketStatus
                    .map { (key, tickets) -> ticketStatusLabel(context, key) to tickets.size }
                    .sortedByDescending { it.second },
            ),
        )
        appendLine()
        append(
            section(
                title = context.getString(R.string.inventory_report_tickets_priority),
                rows = byTicketPriority
                    .map { (key, tickets) -> ticketPriorityLabel(context, key) to tickets.size }
                    .sortedByDescending { it.second },
            ),
        )
    }.trim()
}

private fun buildInventoryReportCsv(state: InventoryUiState): String {
    val header = "section,key,value"
    val rows = mutableListOf<String>()
    rows += "totals,items,${state.items.size}"
    rows += "totals,tickets,${state.tickets.size}"
    val overdueIssued = state.items.count { item ->
        item.status == "issued" && parseIsoInstantOrNull(item.dueAt)?.isBefore(Instant.now()) == true
    }
    rows += "totals,overdue_issued,$overdueIssued"
    buildDailyTrend7d(state.items.mapNotNull { parseIsoInstantOrNull(it.createdAt) })
        .forEach { rows += "trend_items_7d,${it.date},${it.count}" }
    buildDailyTrend7d(state.tickets.mapNotNull { parseIsoInstantOrNull(it.createdAt) })
        .forEach { rows += "trend_tickets_7d,${it.date},${it.count}" }
    state.items
        .groupBy { it.category.trim().ifBlank { "other" } }
        .mapValues { it.value.size }
        .toList()
        .sortedByDescending { it.second }
        .forEach { (k, v) -> rows += "by_category,${k.csvEscape()},$v" }
    state.items
        .groupBy { it.status.trim().ifBlank { "unknown" } }
        .mapValues { it.value.size }
        .toList()
        .sortedByDescending { it.second }
        .forEach { (k, v) -> rows += "by_item_status,${k.csvEscape()},$v" }
    state.tickets
        .groupBy { it.status.trim().ifBlank { "unknown" } }
        .mapValues { it.value.size }
        .toList()
        .sortedByDescending { it.second }
        .forEach { (k, v) -> rows += "tickets_by_status,${k.csvEscape()},$v" }
    state.tickets
        .groupBy { it.priority.trim().ifBlank { "medium" } }
        .mapValues { it.value.size }
        .toList()
        .sortedByDescending { it.second }
        .forEach { (k, v) -> rows += "tickets_by_priority,${k.csvEscape()},$v" }
    return buildString {
        appendLine(header)
        rows.forEach { appendLine(it) }
    }.trim()
}

private data class DailyTrendEntry(
    val date: LocalDate,
    val count: Int,
)

private fun buildDailyTrend7d(instants: List<Instant>, now: Instant = Instant.now()): List<DailyTrendEntry> {
    val today = now.atZone(ZoneOffset.UTC).toLocalDate()
    val countsByDate = instants
        .map { it.atZone(ZoneOffset.UTC).toLocalDate() }
        .groupingBy { it }
        .eachCount()
    return (6 downTo 0).map { daysAgo ->
        val day = today.minusDays(daysAgo.toLong())
        DailyTrendEntry(date = day, count = countsByDate[day] ?: 0)
    }
}

private fun String.csvEscape(): String = buildString {
    append('"')
    append(this@csvEscape.replace("\"", "\"\""))
    append('"')
}

@Composable
private fun KpiCard(title: String, value: String) {
    Card(elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}


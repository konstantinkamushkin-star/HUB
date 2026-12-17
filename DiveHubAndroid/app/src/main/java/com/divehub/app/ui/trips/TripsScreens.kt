package com.divehub.app.ui.trips

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.google.gson.GsonBuilder
import com.divehub.app.AppGraph
import com.divehub.app.DiveHubApp
import com.divehub.app.R
import com.divehub.app.ui.profile.DiveProfileCatalogLabels
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.repository.TripsRepository
import com.divehub.app.data.remote.dto.TripListItemDto
import com.divehub.app.util.userFacingErrorMessage
import com.divehub.app.data.remote.dto.availableSpots
import com.divehub.app.data.remote.dto.displayLabel
import com.divehub.app.data.remote.dto.hasLinkedAppProfile
import com.divehub.app.data.remote.dto.isFullyBooked
import com.divehub.app.data.remote.dto.listTitle
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.data.remote.dto.canCreateCatalogTrip
import com.divehub.app.data.remote.dto.participantRows
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.main.diveHubIosScrollTabBarBottomInset
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.components.IosErrorState
import com.divehub.app.ui.components.IosFormSheetScaffold
import com.divehub.app.ui.components.IosFormToggleRow
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosInlineNavBar
import com.divehub.app.ui.components.IosLargeTitle
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSearchField
import com.divehub.app.ui.components.IosSegmentedControl
import com.divehub.app.ui.components.IosToolbarAddButton
import com.divehub.app.ui.components.IosToolbarFilterButton
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.social.GroupTripsTabContent
import com.divehub.app.ui.social.SocialViewModel
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosHairlineStrokeColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.CountryDisplayNames
import com.divehub.app.util.absoluteMediaUrl
import com.divehub.app.util.formatIsoDate
import com.divehub.app.util.formatIsoDateTime
import com.divehub.app.util.parseIsoLocalDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private enum class TripsListFilter { ALL, UPCOMING, FULL, DAILY, SAFARI }

/** Client-side catalog filters — same fields as iOS `TripViewModel.TripFilters`. */
private data class CatalogTripFilters(
    val tripType: String? = null,
    val country: String? = null,
    val minCertificationLevel: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val nitroxAvailable: Boolean = false,
    val equipmentRental: Boolean = false,
    val availableOnly: Boolean = false,
)

private fun TripListItemDto.isoStartDay(): String? =
    startDate?.trim()?.take(10)?.takeIf { it.length == 10 }

private fun TripListItemDto.matchesCatalogFilters(filters: CatalogTripFilters): Boolean {
    val typeOk = filters.tripType.isNullOrBlank() ||
        tripType.equals(filters.tripType, ignoreCase = true)
    val countryOk = filters.country.isNullOrBlank() ||
        country.equals(filters.country, ignoreCase = true)
    val certOk = filters.minCertificationLevel.isNullOrBlank() ||
        minimumCertificationLevel.equals(filters.minCertificationLevel, ignoreCase = true)
    val startDay = isoStartDay()
    val startOk = filters.startDate.isNullOrBlank() ||
        (startDay?.let { it >= filters.startDate!! } ?: true)
    val endOk = filters.endDate.isNullOrBlank() ||
        (startDay?.let { it <= filters.endDate!! } ?: true)
    val nitroxOk = !filters.nitroxAvailable || nitroxAvailable == true
    val gearOk = !filters.equipmentRental || equipmentRentalAvailable == true
    val spotsOk = !filters.availableOnly || availableSpots() > 0
    return typeOk && countryOk && certOk && startOk && endOk && nitroxOk && gearOk && spotsOk
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsTabRoute(
    graph: AppGraph,
    innerNav: NavController,
    currentUser: UserDto? = null,
) {
    TripsHubRoute(
        graph = graph,
        innerNav = innerNav,
        showBackNavigation = false,
        currentUser = currentUser,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsRoute(graph: AppGraph, innerNav: NavController) {
    TripsHubRoute(graph = graph, innerNav = innerNav, showBackNavigation = true)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripsHubRoute(
    graph: AppGraph,
    innerNav: NavController,
    showBackNavigation: Boolean,
    currentUser: UserDto? = null,
) {
    var hubTab by rememberSaveable { mutableIntStateOf(0) }
    var focusGroupTripId by remember { mutableStateOf<String?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var filterTripType by rememberSaveable { mutableStateOf<String?>(null) }
    var filterCountry by rememberSaveable { mutableStateOf<String?>(null) }
    var filterMinCert by rememberSaveable { mutableStateOf<String?>(null) }
    var filterStartDate by rememberSaveable { mutableStateOf<String?>(null) }
    var filterEndDate by rememberSaveable { mutableStateOf<String?>(null) }
    var filterNitrox by rememberSaveable { mutableStateOf(false) }
    var filterEquipment by rememberSaveable { mutableStateOf(false) }
    var filterAvailableOnly by rememberSaveable { mutableStateOf(false) }
    val catalogFilters = CatalogTripFilters(
        tripType = filterTripType,
        country = filterCountry,
        minCertificationLevel = filterMinCert,
        startDate = filterStartDate,
        endDate = filterEndDate,
        nitroxAvailable = filterNitrox,
        equipmentRental = filterEquipment,
        availableOnly = filterAvailableOnly,
    )
    var catalogCountries by remember { mutableStateOf(listOf<String>()) }
    var catalogCountriesError by remember { mutableStateOf<String?>(null) }
    val tripsVm: TripsListViewModel = viewModel(factory = TripsListViewModel.factory(graph))
    val tripsState by tripsVm.state.collectAsState()
    val socialVm: SocialViewModel = viewModel(factory = SocialViewModel.factory(graph))
    val socialState by socialVm.state.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        socialVm.refresh()
        val result = runCatching { ExploreRepository(graph).getDiveSiteCountries() }
        catalogCountries = result.getOrElse { emptyList() }
        catalogCountriesError = result.exceptionOrNull()?.let { context.userFacingErrorMessage(it) }
    }

    // `divehub://social?groupTripId=` / `divehub://trips?groupTripId=` → Group Trips segment.
    val app = LocalContext.current.applicationContext as? DiveHubApp
    LaunchedEffect(Unit) {
        graph.consumePendingDeepLinkGroupTripId()?.let { pending ->
            hubTab = 1
            focusGroupTripId = pending
            socialVm.refresh()
        }
        app?.groupTripFocusRequests?.collect { id ->
            graph.consumePendingDeepLinkGroupTripId()
            hubTab = 1
            focusGroupTripId = id
            socialVm.refresh()
        }
    }

    val showCreateFab = currentUser?.canCreateCatalogTrip() == true

    if (showFilters) {
        TripCatalogFiltersSheet(
            draft = catalogFilters,
            trips = tripsState.trips,
            catalogCountries = catalogCountries,
            catalogCountriesError = catalogCountriesError,
            onDismiss = { showFilters = false },
            onApply = { next ->
                filterTripType = next.tripType
                filterCountry = next.country
                filterMinCert = next.minCertificationLevel
                filterStartDate = next.startDate
                filterEndDate = next.endDate
                filterNitrox = next.nitroxAvailable
                filterEquipment = next.equipmentRental
                filterAvailableOnly = next.availableOnly
            },
        )
    }

    Scaffold(containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (showBackNavigation) {
                IosPushRouteHeader(
                    title = stringResource(R.string.nav_trips),
                    onBack = { innerNav.popBackStack() },
                    backContentDescription = stringResource(R.string.common_back),
                    titleTrailing = {
                        if (hubTab == 0) {
                            IosToolbarFilterButton(
                                onClick = { showFilters = true },
                                contentDescription = stringResource(R.string.trip_filters_cd),
                            )
                        }
                        if (showCreateFab && hubTab == 0) {
                            IosToolbarAddButton(
                                onClick = { innerNav.navigate(InnerRoutes.TripCreate) },
                                contentDescription = stringResource(R.string.trip_create_cd_fab),
                            )
                        }
                    },
                )
            } else {
                IosInlineNavBar(
                    title = stringResource(R.string.nav_trips),
                    leading = {
                        if (hubTab == 0) {
                            IosToolbarFilterButton(
                                onClick = { showFilters = true },
                                contentDescription = stringResource(R.string.trip_filters_cd),
                            )
                        }
                    },
                    trailing = {
                        if (showCreateFab && hubTab == 0) {
                            IosToolbarAddButton(
                                onClick = { innerNav.navigate(InnerRoutes.TripCreate) },
                                contentDescription = stringResource(R.string.trip_create_cd_fab),
                            )
                        }
                    },
                )
            }
            IosSegmentedControl(
                segments = listOf(
                    stringResource(R.string.trips_catalog),
                    stringResource(R.string.social_tab_group_trips),
                ),
                selectedIndex = hubTab,
                onSelect = { hubTab = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
            )
            when (hubTab) {
                0 -> TripsCatalogContent(
                    state = tripsState,
                    filters = catalogFilters,
                    onRefresh = { tripsVm.refresh() },
                    onTripClick = { tripId -> innerNav.navigate(InnerRoutes.tripDetail(tripId)) },
                )
                1 -> GroupTripsTabContent(
                    state = socialState,
                    vm = socialVm,
                    innerNav = innerNav,
                    onOpenChat = {},
                    focusGroupTripId = focusGroupTripId,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripsCatalogContent(
    state: TripsListUiState,
    filters: CatalogTripFilters,
    onRefresh: () -> Unit,
    onTripClick: (String) -> Unit,
) {
    val filteredTrips = remember(state.trips, filters) {
        state.trips.filter { it.matchesCatalogFilters(filters) }
    }
    when {
        state.loading && state.trips.isEmpty() -> Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        state.error != null && state.trips.isEmpty() -> IosErrorState(
            error = state.error,
            onRetry = onRefresh,
        )
        else -> PullToRefreshBox(
            isRefreshing = state.loading && state.trips.isNotEmpty(),
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            if (filteredTrips.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.trip_list_empty_state_title),
                        color = iosSecondaryMutedTextColor(),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = IosDesign.ScreenPadding,
                        end = IosDesign.ScreenPadding,
                        top = 4.dp,
                        bottom = diveHubIosScrollTabBarBottomInset() + 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filteredTrips, key = { it.id }) { trip ->
                        TripListCard(trip = trip, onClick = { onTripClick(trip.id) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripCatalogFiltersSheet(
    draft: CatalogTripFilters,
    trips: List<TripListItemDto>,
    catalogCountries: List<String>,
    catalogCountriesError: String? = null,
    onDismiss: () -> Unit,
    onApply: (CatalogTripFilters) -> Unit,
) {
    var tripType by remember(draft) { mutableStateOf(draft.tripType) }
    var country by remember(draft) { mutableStateOf(draft.country) }
    var minCert by remember(draft) { mutableStateOf(draft.minCertificationLevel) }
    var startDate by remember(draft) { mutableStateOf(draft.startDate) }
    var endDate by remember(draft) { mutableStateOf(draft.endDate) }
    var nitrox by remember(draft) { mutableStateOf(draft.nitroxAvailable) }
    var equipment by remember(draft) { mutableStateOf(draft.equipmentRental) }
    var availableOnly by remember(draft) { mutableStateOf(draft.availableOnly) }
    val locale = AppLocale.locale()
    val countries = remember(catalogCountries, trips) {
        catalogCountries.ifEmpty {
            trips.mapNotNull { it.country?.trim()?.takeIf { c -> c.isNotEmpty() } }.distinct().sorted()
        }
    }
    val certifications = remember(trips) {
        trips.mapNotNull { it.minimumCertificationLevel?.trim()?.takeIf { c -> c.isNotEmpty() } }
            .distinct()
            .sorted()
    }
    val showNitrox = trips.any { it.nitroxAvailable == true }
    val showEquipment = trips.any { it.equipmentRentalAvailable == true }
    val showAvailable = trips.any { it.availableSpots() > 0 }
    val allLabel = stringResource(R.string.explore_filter_all)
    fun currentFilters() = CatalogTripFilters(
        tripType = tripType,
        country = country,
        minCertificationLevel = minCert,
        startDate = startDate,
        endDate = endDate,
        nitroxAvailable = nitrox,
        equipmentRental = equipment,
        availableOnly = availableOnly,
    )
    IosFormSheetScaffold(
        title = stringResource(R.string.trip_filters_title),
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.map_filter_reset),
        onCancel = {
            tripType = null
            country = null
            minCert = null
            startDate = null
            endDate = null
            nitrox = false
            equipment = false
            availableOnly = false
            onApply(CatalogTripFilters())
        },
        doneLabel = stringResource(R.string.trip_filters_apply),
        onDone = {
            onApply(currentFilters())
            onDismiss()
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TripFilterDropdown(
                title = stringResource(R.string.trip_filters_type),
                selectedValue = tripType,
                options = listOf(
                    null to allLabel,
                    "daily" to stringResource(R.string.trip_create_type_daily),
                    "safari" to stringResource(R.string.trip_create_type_safari),
                ),
                onSelect = { tripType = it },
            )
            TripFilterDropdown(
                title = stringResource(R.string.trip_create_country),
                selectedValue = country,
                options = listOf(null to allLabel) + countries.map {
                    it to CountryDisplayNames.localized(it, locale)
                },
                onSelect = { country = it },
                emptyHint = stringResource(R.string.explore_filter_no_options),
            )
            catalogCountriesError?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            TripFilterDropdown(
                title = stringResource(R.string.trip_filters_min_cert),
                selectedValue = minCert,
                options = listOf(null to allLabel) + certifications.map {
                    it to DiveProfileCatalogLabels.tripCertificationLabel(LocalContext.current, it)
                },
                onSelect = { minCert = it },
                emptyHint = stringResource(R.string.explore_filter_no_options),
            )
            Text(
                stringResource(R.string.trip_filters_dates),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = iosLabelPrimaryColor(),
            )
            TripFilterDayField(
                label = stringResource(R.string.trip_buddy_date_from),
                value = startDate,
                onValue = { startDate = it },
            )
            TripFilterDayField(
                label = stringResource(R.string.trip_buddy_date_to),
                value = endDate,
                onValue = { endDate = it },
            )
            if (showNitrox || showEquipment || showAvailable) {
                Text(
                    stringResource(R.string.trip_filters_options),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                )
                if (showNitrox) {
                    IosFormToggleRow(
                        label = stringResource(R.string.trip_create_nitrox_available),
                        checked = nitrox,
                        onCheckedChange = { nitrox = it },
                    )
                }
                if (showEquipment) {
                    IosFormToggleRow(
                        label = stringResource(R.string.trip_create_equipment_available),
                        checked = equipment,
                        onCheckedChange = { equipment = it },
                    )
                }
                if (showAvailable) {
                    IosFormToggleRow(
                        label = stringResource(R.string.trip_filters_available_only),
                        checked = availableOnly,
                        onCheckedChange = { availableOnly = it },
                        showDivider = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun TripFilterDropdown(
    title: String,
    selectedValue: String?,
    options: List<Pair<String?, String>>,
    onSelect: (String?) -> Unit,
    emptyHint: String? = null,
) {
    val selectable = options.drop(1)
    if (selectable.isEmpty() && emptyHint != null) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = iosLabelPrimaryColor())
        Spacer(Modifier.height(8.dp))
        Text(emptyHint, style = MaterialTheme.typography.bodyMedium, color = iosSecondaryMutedTextColor())
        return
    }
    val selectedLabel = options.firstOrNull { (value, _) ->
        value?.equals(selectedValue, ignoreCase = true) == true || (value == null && selectedValue == null)
    }?.second ?: options.firstOrNull()?.second.orEmpty()
    var expanded by remember { mutableStateOf(false) }
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = iosLabelPrimaryColor())
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, iosHairlineStrokeColor(0.35f), RoundedCornerShape(10.dp))
                .clickable { expanded = true }
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                selectedLabel,
                style = MaterialTheme.typography.bodyLarge,
                color = iosLabelPrimaryColor(),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label)
                            val selected = value?.equals(selectedValue, ignoreCase = true) == true ||
                                (value == null && selectedValue == null)
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null)
                            }
                        }
                    },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripFilterDayField(
    label: String,
    value: String?,
    onValue: (String?) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    val display = formatIsoDate(value).ifBlank { stringResource(R.string.trip_buddy_anytime) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showPicker = true }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), color = iosLabelPrimaryColor())
        Text(display, style = MaterialTheme.typography.bodyMedium, color = iosSecondaryMutedTextColor())
    }
    if (value != null) {
        TextButton(onClick = { onValue(null) }) {
            Text(stringResource(R.string.trip_buddy_anytime))
        }
    }
    if (showPicker) {
        val initial = parseIsoLocalDate(value) ?: LocalDate.now()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = pickerState.selectedDateMillis
                        if (millis != null) {
                            onValue(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString())
                        }
                        showPicker = false
                    },
                ) {
                    Text(stringResource(R.string.common_done))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/** Trips where `organizer_id` matches a managed dive center (admin). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CenterManagedTripsRoute(
    graph: AppGraph,
    centerId: String,
    innerNav: NavController,
) {
    val context = LocalContext.current
    var centerName by remember { mutableStateOf<String?>(null) }
    var tripPendingDelete by remember { mutableStateOf<TripListItemDto?>(null) }
    var deleteInProgress by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(centerId) {
        runCatching { TripsRepository(graph).listManagedDiveCenters() }
            .onSuccess { list -> centerName = list.find { it.id == centerId }?.name }
    }
    val vm: TripsListViewModel = viewModel(
        key = "center_trips_$centerId",
        factory = TripsListViewModel.factory(graph, organizerId = centerId),
    )
    val state by vm.state.collectAsState()

    tripPendingDelete?.let { t ->
        val booked = t.bookedSpots ?: 0
        AlertDialog(
            onDismissRequest = { if (!deleteInProgress) tripPendingDelete = null },
            title = { Text(stringResource(R.string.trip_delete_confirm_title)) },
            text = {
                Column {
                    if (booked > 0) {
                        Text(stringResource(R.string.trip_delete_blocked_bookings))
                    } else {
                        Text(stringResource(R.string.trip_delete_confirm_body))
                    }
                    deleteError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteError = null
                        deleteInProgress = true
                        vm.deleteTrip(t.id) { err ->
                            deleteInProgress = false
                            if (err == null) {
                                tripPendingDelete = null
                            } else {
                                deleteError = context.userFacingErrorMessage(err)
                            }
                        }
                    },
                    enabled = !deleteInProgress && booked == 0,
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { tripPendingDelete = null },
                    enabled = !deleteInProgress,
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    Scaffold(containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.admin_center_trips_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                toolbarTrailing = {
                    IconButton(
                        onClick = { vm.refresh() },
                        enabled = !state.loading,
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.common_refresh_list),
                        )
                    }
                },
            )
            centerName?.let { n ->
                Text(
                    n,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 4.dp),
                )
            }
            when {
            state.loading && state.trips.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            state.error != null && state.trips.isEmpty() -> IosErrorState(
                error = state.error,
                onRetry = { vm.refresh() },
            )
            else -> PullToRefreshBox(
                isRefreshing = state.loading && state.trips.isNotEmpty(),
                onRefresh = { vm.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.trips, key = { it.id }) { trip ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) {
                                TripListCard(trip = trip, onClick = {
                                    innerNav.navigate(InnerRoutes.tripDetail(trip.id))
                                })
                            }
                            IconButton(
                                onClick = { tripPendingDelete = trip },
                                enabled = !deleteInProgress,
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.trip_delete_cd),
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

/** Embedded list for partner shell tab (no back arrow). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsListTabContent(
    graph: AppGraph,
    innerNav: NavController,
    showCreateFab: Boolean = false,
    onCreateTrip: () -> Unit = {},
) {
    val vm: TripsListViewModel = viewModel(
        key = "partner_trips_tab",
        factory = TripsListViewModel.factory(graph),
    )
    val state by vm.state.collectAsState()
    var q by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(TripsListFilter.ALL) }

    val today = remember { runCatching { LocalDate.now() }.getOrNull() }
    val filteredTrips = remember(state.trips, q, filter, today) {
        val query = q.trim().lowercase()
        state.trips.filter { t ->
            val passQuery = query.isBlank() || listOfNotNull(
                t.country,
                t.region,
                t.tripType,
                t.description,
                t.id,
            ).joinToString(" ").lowercase().contains(query)

            val total = t.totalSpots ?: 0
            val booked = t.bookedSpots ?: 0
            val tripDate = parseIsoLocalDate(t.startDate)
            val passFilter = when (filter) {
                TripsListFilter.ALL -> true
                TripsListFilter.UPCOMING -> today == null || tripDate == null || !tripDate.isBefore(today)
                TripsListFilter.FULL -> total > 0 && booked >= total
                TripsListFilter.DAILY -> t.tripType.equals("daily", ignoreCase = true)
                TripsListFilter.SAFARI -> t.tripType.equals("safari", ignoreCase = true)
            }
            passQuery && passFilter
        }
    }
    val totalTrips = filteredTrips.size
    val fullTrips = filteredTrips.count { (it.totalSpots ?: 0) > 0 && (it.bookedSpots ?: 0) >= (it.totalSpots ?: 0) }
    val openTrips = totalTrips - fullTrips

    Scaffold(containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosLargeTitle(
                title = stringResource(R.string.nav_trips),
                trailing = {
                    IconButton(
                        onClick = { vm.refresh() },
                        enabled = !state.loading,
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.common_refresh_list),
                        )
                    }
                    if (showCreateFab) {
                        IosToolbarAddButton(
                            onClick = onCreateTrip,
                            contentDescription = stringResource(R.string.trip_create_cd_fab),
                        )
                    }
                },
            )
            when {
                state.loading && state.trips.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                state.error != null && state.trips.isEmpty() -> IosErrorState(
                    error = state.error,
                    onRetry = { vm.refresh() },
                )
                else -> PullToRefreshBox(
                    isRefreshing = state.loading && state.trips.isNotEmpty(),
                    onRefresh = { vm.refresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = IosDesign.ScreenPadding,
                            end = IosDesign.ScreenPadding,
                            top = 8.dp,
                            bottom = diveHubIosScrollTabBarBottomInset() + 8.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item("search_filters") {
                            IosSearchField(
                                query = q,
                                onQueryChange = { q = it },
                                placeholder = stringResource(R.string.trip_list_search_label),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                IosCapsuleChip(
                                    text = stringResource(R.string.trip_list_filter_all),
                                    selected = filter == TripsListFilter.ALL,
                                    onClick = { filter = TripsListFilter.ALL },
                                )
                                IosCapsuleChip(
                                    text = stringResource(R.string.trip_list_filter_upcoming),
                                    selected = filter == TripsListFilter.UPCOMING,
                                    onClick = { filter = TripsListFilter.UPCOMING },
                                )
                                IosCapsuleChip(
                                    text = stringResource(R.string.trip_list_filter_full),
                                    selected = filter == TripsListFilter.FULL,
                                    onClick = { filter = TripsListFilter.FULL },
                                )
                                IosCapsuleChip(
                                    text = stringResource(R.string.trip_create_type_daily),
                                    selected = filter == TripsListFilter.DAILY,
                                    onClick = { filter = TripsListFilter.DAILY },
                                )
                                IosCapsuleChip(
                                    text = stringResource(R.string.trip_create_type_safari),
                                    selected = filter == TripsListFilter.SAFARI,
                                    onClick = { filter = TripsListFilter.SAFARI },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.trip_list_kpi_line, totalTrips, openTrips, fullTrips),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        item("trip_list") {
                            if (filteredTrips.isNotEmpty()) {
                                IosGroupedSection {
                                    filteredTrips.forEachIndexed { index, trip ->
                                        if (index > 0) IosGroupedDivider()
                                        TripListCard(trip = trip, onClick = {
                                            innerNav.navigate(InnerRoutes.tripDetail(trip.id))
                                        })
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

@Composable
fun TripListCard(trip: TripListItemDto, onClick: () -> Unit) {
    val accent = iosAccentLinkColor()
    val secondary = iosSecondaryMutedTextColor()
    val countryLocale = AppLocale.locale()
    val title = trip.listTitle()
    val countryLabel = trip.country?.trim()?.takeIf { it.isNotEmpty() }?.let {
        CountryDisplayNames.localized(it, countryLocale)
    }
    val regionLabel = trip.region?.trim()?.takeIf { it.isNotEmpty() }
    val typeBadge = trip.tripType?.trim()?.takeIf { it.isNotEmpty() }?.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.ENGLISH) else it.toString()
    }
    val dateLine = when {
        !trip.startDate.isNullOrBlank() && !trip.endDate.isNullOrBlank() &&
            trip.startDate != trip.endDate ->
            stringResource(
                R.string.trip_dates,
                formatIsoDate(trip.startDate),
                formatIsoDate(trip.endDate),
            )
        !trip.startDate.isNullOrBlank() -> formatIsoDate(trip.startDate)
        else -> null
    }
    val available = trip.availableSpots()
    val fullyBooked = trip.isFullyBooked()
    val spotsColor = if (fullyBooked) Color(0xFFFF3B30) else Color(0xFF34C759)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = iosGroupedCardColor()),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (typeBadge != null) {
                    Text(
                        typeBadge,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .background(accent.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        fontSize = 12.sp,
                        color = accent,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            countryLabel?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = secondary)
            }
            regionLabel?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = secondary)
            }
            trip.description?.trim()?.takeIf { it.isNotEmpty() }?.let { desc ->
                Text(
                    desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (dateLine != null || (trip.totalSpots ?: 0) > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (dateLine != null) {
                        Icon(
                            Icons.Default.DateRange,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            dateLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.Default.People,
                        contentDescription = null,
                        tint = spotsColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.trip_available_spots, available),
                        style = MaterialTheme.typography.labelMedium,
                        color = spotsColor,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            if (trip.nitroxAvailable == true) {
                Text(
                    stringResource(R.string.trip_create_nitrox_available),
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripDetailRoute(
    graph: AppGraph,
    tripId: String,
    innerNav: NavController,
    onSignIn: () -> Unit,
) {
    val vm: TripDetailViewModel = viewModel(key = tripId, factory = TripDetailViewModel.factory(graph, tripId))
    val state by vm.state.collectAsState()
    var showJoinConfirm by remember { mutableStateOf(false) }
    val bookingDone = innerNav.currentBackStackEntry
        ?.savedStateHandle
        ?.getStateFlow("trip_booking_done", false)
        ?.collectAsState()
    LaunchedEffect(bookingDone?.value) {
        if (bookingDone?.value == true) {
            innerNav.currentBackStackEntry?.savedStateHandle?.set("trip_booking_done", false)
            vm.load()
        }
    }

    if (showJoinConfirm) {
        AlertDialog(
            onDismissRequest = { showJoinConfirm = false },
            title = { Text(stringResource(R.string.trip_join_confirm_title)) },
            text = { Text(stringResource(R.string.trip_join_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showJoinConfirm = false
                        vm.joinTrip()
                    },
                ) {
                    Text(stringResource(R.string.trip_join_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    state.joinSuccessMessage?.let { ratio ->
        val chatWarn = state.joinChatWarning
        AlertDialog(
            onDismissRequest = { vm.clearJoinFeedback() },
            title = { Text(stringResource(R.string.trip_join_success_title)) },
            text = {
                Text(
                    buildString {
                        append(stringResource(R.string.trip_join_success_body, ratio))
                        if (!chatWarn.isNullOrBlank()) {
                            append("\n\n")
                            append(chatWarn)
                        }
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.clearJoinFeedback() }) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }

    state.joinError?.let { err ->
        val msg = when (err) {
            "login_required" -> stringResource(R.string.trip_join_need_login)
            "no_spots" -> stringResource(R.string.trip_join_no_spots)
            "own_trip" -> stringResource(R.string.trip_cannot_book_own)
            else -> err
        }
        AlertDialog(
            onDismissRequest = { vm.clearJoinFeedback() },
            title = { Text(stringResource(R.string.trip_join_error_title)) },
            text = { Text(msg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.clearJoinFeedback()
                        if (err == "login_required") onSignIn()
                    },
                ) {
                    Text(
                        stringResource(
                            if (err == "login_required") R.string.auth_sign_in else R.string.common_ok,
                        ),
                    )
                }
            },
        )
    }

    state.tripChatError?.let { err ->
        AlertDialog(
            onDismissRequest = { vm.clearTripChatError() },
            title = { Text(stringResource(R.string.trip_join_error_title)) },
            text = { Text(err) },
            confirmButton = {
                TextButton(onClick = { vm.clearTripChatError() }) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }

    Scaffold(containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.trip_detail_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                toolbarTrailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.canManageTrip || state.isTripParticipant) {
                            TextButton(
                                onClick = {
                                    vm.openTripGroupChat { conversationId ->
                                        innerNav.navigate(InnerRoutes.tripGroupChatOpen(conversationId))
                                    }
                                },
                                enabled = !state.openingTripChat,
                            ) {
                                if (state.openingTripChat) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Text(stringResource(R.string.trip_group_chat))
                                }
                            }
                        }
                        if (state.canManageTrip) {
                            TextButton(
                                onClick = { innerNav.navigate(InnerRoutes.tripEdit(tripId)) },
                            ) {
                                Text(stringResource(R.string.trip_manage_edit))
                            }
                        } else if (
                            state.loggedIn &&
                            !state.canManageTrip &&
                            !state.isTripParticipant &&
                            state.manageResolveError.isNullOrBlank()
                        ) {
                            val t = state.trip
                            val spotsOpen = t != null &&
                                (t.totalSpots ?: 0) > 0 &&
                                (t.bookedSpots ?: 0) < (t.totalSpots ?: 0)
                            val freeJoin = t != null &&
                                !tripRequiresPayment(t.priceDetails, t.additionalExpenses)
                            if (freeJoin) {
                                TextButton(
                                    onClick = { showJoinConfirm = true },
                                    enabled = spotsOpen && !state.joinInProgress,
                                ) {
                                    if (state.joinInProgress) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Text(stringResource(R.string.trip_join_confirm))
                                    }
                                }
                            } else {
                                TextButton(
                                    onClick = { innerNav.navigate(InnerRoutes.tripBook(tripId)) },
                                    enabled = spotsOpen && !state.joinInProgress,
                                ) {
                                    Text(stringResource(R.string.explore_book))
                                }
                            }
                        }
                    }
                },
            )
            when {
                state.loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                state.error != null -> IosErrorState(
                    error = state.error,
                    onRetry = { vm.load() },
                )
                state.trip != null -> TripDetailContent(
                    trip = state.trip!!,
                    state = state,
                    innerNav = innerNav,
                    onSignIn = onSignIn,
                )
            }
        }
    }
}

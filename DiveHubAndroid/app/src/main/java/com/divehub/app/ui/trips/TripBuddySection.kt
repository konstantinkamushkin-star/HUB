package com.divehub.app.ui.trips

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.remote.dto.BuddyListingFilters
import com.divehub.app.data.remote.dto.TripBuddyCatalog
import com.divehub.app.data.remote.dto.TripBuddyMatchDto
import com.divehub.app.data.remote.dto.UpsertBuddySearchRequestDto
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.IosSearchField
import com.divehub.app.data.remote.dto.diverProfileString
import com.divehub.app.data.remote.dto.diverProfileStringList
import com.divehub.app.ui.components.DiveHubUserAvatar
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.components.IosFormSheetScaffold
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosSettingsRow
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.profile.DiveProfileCatalog
import com.divehub.app.ui.profile.DiveProfileCatalogLabels
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import androidx.compose.ui.platform.LocalContext
import com.divehub.app.ui.components.IosInlineErrorText
import com.divehub.app.util.CountryDisplayNames
import com.divehub.app.util.formatIsoDate
import com.divehub.app.util.parseIsoLocalDate
import com.divehub.app.util.userFacingErrorMessage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@Composable
fun TripBuddySection(
    graph: AppGraph,
    loggedIn: Boolean,
    imageApiRoot: String,
    mine: TripBuddyMatchDto?,
    matches: List<TripBuddyMatchDto>,
    filters: BuddyListingFilters,
    listQuery: String,
    loading: Boolean,
    saving: Boolean,
    error: String?,
    onSave: (UpsertBuddySearchRequestDto) -> Unit,
    onRemove: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onMessage: (String) -> Unit,
    onListQuery: (String) -> Unit,
    onApplyFilters: (BuddyListingFilters) -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showForm by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    val langTag by graph.tokenStore.appLanguageTagFlow.collectAsStateWithLifecycle(initialValue = "ru")
    val displayLocale = remember(langTag) { CountryDisplayNames.localeForLanguageTag(langTag) }
    val visibleMatches = remember(matches, listQuery, displayLocale) {
        val q = listQuery.trim()
        if (q.isEmpty()) matches
        else matches.filter { match ->
            val name = match.displayName.orEmpty()
            val place = match.destination.orEmpty()
            val localized = TripBuddyCatalog.displayDestination(place, emptyList(), displayLocale).orEmpty()
            name.contains(q, ignoreCase = true) ||
                place.contains(q, ignoreCase = true) ||
                localized.contains(q, ignoreCase = true)
        }
    }

    Column(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.trip_buddy_section),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.trip_buddy_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = iosSecondaryMutedTextColor(),
        )
        if (!loggedIn) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.trip_buddy_login_hint),
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
            )
            TextButton(onClick = onSignIn) {
                Text(stringResource(R.string.auth_sign_in))
            }
        } else {
            if (mine != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.trip_buddy_published),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                )
            }
            Spacer(Modifier.height(10.dp))
            IosProminentButton(
                text = stringResource(
                    if (mine == null) R.string.trip_buddy_fill_form else R.string.trip_buddy_edit_form,
                ),
                onClick = { showForm = true },
            )
            Spacer(Modifier.height(8.dp))
            IosBorderedButton(
                onClick = { showFilters = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (filters.isActive()) {
                        stringResource(R.string.trip_buddy_filters_count, filters.activeCount())
                    } else {
                        stringResource(R.string.trip_buddy_filters)
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            IosSearchField(
                query = listQuery,
                onQueryChange = onListQuery,
                placeholder = stringResource(R.string.social_search),
            )
            if (loading && matches.isEmpty() && mine == null) {
                Spacer(Modifier.height(12.dp))
                CircularProgressIndicator(Modifier.padding(vertical = 8.dp))
            } else if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            } else if (matches.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(
                        if (filters.isActive()) R.string.trip_buddy_no_filter_matches
                        else R.string.trip_buddy_no_matches,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                )
            } else if (visibleMatches.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.trip_buddy_no_filter_matches),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                )
            } else {
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.trip_buddy_matches),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                )
                Spacer(Modifier.height(8.dp))
                IosGroupedSection {
                    visibleMatches.forEachIndexed { index, match ->
                        TripBuddyMatchRow(
                            match = match,
                            imageApiRoot = imageApiRoot,
                            displayLocale = displayLocale,
                            onOpenProfile = { onOpenProfile(match.userId) },
                            onMessage = { onMessage(match.userId) },
                        )
                        if (index < visibleMatches.lastIndex) IosGroupedDivider()
                    }
                }
            }
        }
    }

    if (showForm) {
        TripBuddyFormSheet(
            graph = graph,
            existing = mine,
            displayLocale = displayLocale,
            saving = saving,
            onDismiss = { showForm = false },
            onSave = { body ->
                onSave(body)
                showForm = false
            },
            onRemove = if (mine != null) {
                {
                    onRemove()
                    showForm = false
                }
            } else {
                null
            },
        )
    }
    if (showFilters) {
        BuddyListingFilterSheet(
            graph = graph,
            initial = filters,
            displayLocale = displayLocale,
            onDismiss = { showFilters = false },
            onApply = {
                onApplyFilters(it)
                showFilters = false
            },
        )
    }
}

@Composable
private fun TripBuddyMatchRow(
    match: TripBuddyMatchDto,
    imageApiRoot: String,
    displayLocale: Locale,
    onOpenProfile: () -> Unit,
    onMessage: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            DiveHubUserAvatar(avatarUrl = match.avatarUrl, apiRoot = imageApiRoot, size = 48.dp)
            Spacer(Modifier.padding(start = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    match.displayName?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.feed_user_fallback),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                )
                TripBuddyCatalog.displayDestination(match.destination, emptyList(), displayLocale)?.let { place ->
                    Text(
                        place,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = iosAccentLinkColor(),
                    )
                }
                buddyDateRangeLabel(match.dateFrom, match.dateTo)?.let { range ->
                    Text(range, style = MaterialTheme.typography.bodySmall, color = iosSecondaryMutedTextColor())
                }
            }
            IosBorderedButton(onClick = onMessage) {
                Text(stringResource(R.string.chat_message_label), style = MaterialTheme.typography.labelLarge)
            }
        }
        val chips = listOfNotNull(
            match.certificationLevel?.takeIf { it.isNotBlank() }?.let {
                DiveProfileCatalogLabels.localizedCatalogLabel(context, it)
            },
            match.diveCount?.let { "$it+" } ?: match.totalDivesRange?.takeIf { it.isNotBlank() }?.let {
                DiveProfileCatalogLabels.localizedCatalogLabel(context, it)
            },
        )
        if (chips.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chips.forEach { label ->
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(iosSecondaryMutedTextColor().copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        match.languages.orEmpty().takeIf { it.isNotEmpty() }?.let { langs ->
            Spacer(Modifier.height(4.dp))
            Text(
                langs.joinToString(" · ") { languageLabel(it) },
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
            )
        }
        match.interests.orEmpty().takeIf { it.isNotEmpty() }?.let { items ->
            Spacer(Modifier.height(2.dp))
            Text(
                items.joinToString(" · ") { DiveProfileCatalogLabels.localizedCatalogLabel(context, it) },
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.trip_participant_profile_cta),
            style = MaterialTheme.typography.labelLarge,
            color = iosAccentLinkColor(),
            modifier = Modifier.clickable(onClick = onOpenProfile),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TripBuddyFormSheet(
    graph: AppGraph,
    existing: TripBuddyMatchDto?,
    displayLocale: Locale,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (UpsertBuddySearchRequestDto) -> Unit,
    onRemove: (() -> Unit)?,
) {
    var country by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("") }
    var countries by remember { mutableStateOf(listOf<String>()) }
    var regions by remember { mutableStateOf(listOf<String>()) }
    var loadingCountries by remember { mutableStateOf(true) }
    var loadingRegions by remember { mutableStateOf(false) }
    var countriesLoadError by remember { mutableStateOf<String?>(null) }
    var regionsLoadError by remember { mutableStateOf<String?>(null) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var showRegionPicker by remember { mutableStateOf(false) }
    var locationApplied by remember { mutableStateOf(false) }
    var dateFrom by remember { mutableStateOf(existing?.dateFrom ?: LocalDate.now().toString()) }
    var dateTo by remember {
        mutableStateOf(existing?.dateTo ?: LocalDate.now().plusDays(7).toString())
    }
    var cert by remember { mutableStateOf(existing?.certificationLevel.orEmpty()) }
    var dives by remember { mutableStateOf(existing?.totalDivesRange.orEmpty()) }
    var languages by remember { mutableStateOf(existing?.languages.orEmpty().toSet()) }
    var interests by remember { mutableStateOf(existing?.interests.orEmpty().toSet()) }
    var about by remember { mutableStateOf(existing?.about.orEmpty()) }
    var shareRoom by remember { mutableStateOf(existing?.shareRoom == true) }
    var prefilled by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        loadingCountries = true
        countriesLoadError = null
        val result = runCatching { ExploreRepository(graph).getCountries() }
        countriesLoadError = result.exceptionOrNull()?.let { context.userFacingErrorMessage(it) }
        val list = result.getOrElse { emptyList() }
            .plus(CountryDisplayNames.fallbackEnglishNames())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        countries = list
        loadingCountries = false
    }

    LaunchedEffect(existing?.userId) {
        if (prefilled) return@LaunchedEffect
        val me = AuthRepository(graph).cachedUser()
        val profileCert = me?.diverProfileString("certificationLevel")
            ?.takeIf { it.isNotBlank() }
            ?: me?.certificationLevel.orEmpty()
        val profileDives = me?.diverProfileString("totalDivesRange").orEmpty()
        val catalogInterests = DiveProfileCatalog.diveInterests.toSet()
        val profileInterests = (
            me?.diverProfileStringList("diveInterests").orEmpty() +
                me?.diverProfileStringList("preferredDiveTypes").orEmpty()
            ).filter { it in catalogInterests }.toSet()
        val profileAbout = me?.bio?.trim().orEmpty()
        val spoken = me?.diverProfileStringList("languagesSpoken").orEmpty()
        val mappedLangs = spoken.mapNotNull { raw ->
            val lower = raw.lowercase(Locale.ROOT)
            TripBuddyCatalog.languageCodes.firstOrNull { it == lower }
                ?: TripBuddyCatalog.languageCodes.firstOrNull {
                    languageLabel(it).equals(raw, ignoreCase = true)
                }
        }.toSet().ifEmpty {
            me?.language?.lowercase(Locale.ROOT)?.take(2)
                ?.takeIf { it in TripBuddyCatalog.languageCodes }
                ?.let { setOf(it) }
                ?: emptySet()
        }
        if (cert.isBlank()) cert = profileCert
        if (dives.isBlank()) dives = profileDives
        if (interests.isEmpty()) interests = profileInterests
        if (languages.isEmpty()) languages = mappedLangs
        if (about.isBlank()) about = profileAbout
        prefilled = true
    }

    LaunchedEffect(countries, displayLocale, existing?.destination) {
        if (locationApplied || countries.isEmpty()) return@LaunchedEffect
        val me = AuthRepository(graph).cachedUser()
        val profileWhere = me?.diverProfileString("city")
            ?.takeIf { it.isNotBlank() }
            ?: me?.countryCode.orEmpty()
        val raw = existing?.destination?.takeIf { it.isNotBlank() } ?: profileWhere
        val parsed = TripBuddyCatalog.parseDestination(raw, countries, displayLocale)
        country = parsed.first
        region = parsed.second
        locationApplied = true
    }

    LaunchedEffect(country) {
        if (country.isBlank()) {
            regions = emptyList()
            regionsLoadError = null
            loadingRegions = false
            return@LaunchedEffect
        }
        loadingRegions = true
        regionsLoadError = null
        val result = runCatching { ExploreRepository(graph).getRegions(country) }
        regionsLoadError = result.exceptionOrNull()?.let { context.userFacingErrorMessage(it) }
        regions = result.getOrElse { emptyList() }
        loadingRegions = false
    }

    IosFormSheetScaffold(
        title = stringResource(R.string.trip_buddy_fill_form),
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.common_cancel),
        onCancel = onDismiss,
        doneLabel = stringResource(R.string.common_done),
        onDone = onDismiss,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
        ) {
            TripBuddyFormFields(
                loadingCountries = loadingCountries,
                loadingRegions = loadingRegions,
                countriesLoadError = countriesLoadError,
                regionsLoadError = regionsLoadError,
                countryLabel = if (country.isBlank()) "—" else CountryDisplayNames.localized(country, displayLocale),
                regionLabel = region.ifBlank { "—" },
                onOpenCountry = { showCountryPicker = true },
                onOpenRegion = { showRegionPicker = true },
                regionEnabled = country.isNotBlank() || regions.isNotEmpty(),
                dateFrom = dateFrom,
                onDateFrom = { dateFrom = it ?: dateFrom },
                dateTo = dateTo,
                onDateTo = { dateTo = it ?: dateTo },
                cert = cert,
                onCert = { cert = it },
                dives = dives,
                onDives = { dives = it },
                languages = languages,
                onLanguages = { languages = it },
                interests = interests,
                onInterests = { interests = it },
                about = about,
                onAbout = { about = it },
                shareRoom = shareRoom,
                onShareRoom = { shareRoom = it },
                saving = saving,
                onSave = {
                    val place = TripBuddyCatalog.formatDestination(country, region).orEmpty()
                    val from = dateFrom ?: LocalDate.now().toString()
                    val to = dateTo ?: LocalDate.now().plusDays(7).toString()
                    val start = minOf(from, to)
                    val end = maxOf(from, to)
                    if (place.length >= 2) {
                        onSave(
                            UpsertBuddySearchRequestDto(
                                place = place,
                                dateFrom = start,
                                dateTo = end,
                                certificationLevel = cert.trim().takeIf { it.isNotEmpty() },
                                diveCount = TripBuddyCatalog.diveCount(dives.trim()),
                                languages = languages.sorted(),
                                interests = interests.sorted(),
                            ),
                        )
                    }
                },
                onRemove = onRemove,
            )
        }
    }

    val regionItems = remember(regions, region) {
        if (region.isNotBlank() && regions.none { it.equals(region, ignoreCase = true) }) {
            listOf(region) + regions
        } else {
            regions
        }.sorted()
    }

    if (showCountryPicker) {
        BuddySearchablePickerSheet(
            title = stringResource(R.string.trip_create_country),
            allItems = countries.sortedBy { CountryDisplayNames.localized(it, displayLocale) },
            selected = country,
            display = { CountryDisplayNames.localized(it, displayLocale) },
            matches = { stored, query ->
                CountryDisplayNames.matchesQuery(stored, query, displayLocale)
            },
            onSelect = { name ->
                if (country != name) {
                    country = name
                    region = ""
                }
                showCountryPicker = false
            },
            onClear = {
                country = ""
                region = ""
                showCountryPicker = false
            },
            onDismiss = { showCountryPicker = false },
        )
    }

    if (showRegionPicker) {
        BuddySearchablePickerSheet(
            title = stringResource(R.string.trip_create_region),
            allItems = regionItems,
            selected = region,
            display = { it },
            matches = { stored, query ->
                CountryDisplayNames.matchesQuery(stored, query, displayLocale, stored)
            },
            onSelect = { name ->
                region = name
                showRegionPicker = false
            },
            onClear = {
                region = ""
                showRegionPicker = false
            },
            onDismiss = { showRegionPicker = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TripBuddyFormFields(
    loadingCountries: Boolean,
    loadingRegions: Boolean,
    countriesLoadError: String? = null,
    regionsLoadError: String? = null,
    countryLabel: String,
    regionLabel: String,
    onOpenCountry: () -> Unit,
    onOpenRegion: () -> Unit,
    regionEnabled: Boolean,
    dateFrom: String?,
    onDateFrom: (String?) -> Unit,
    dateTo: String?,
    onDateTo: (String?) -> Unit,
    cert: String,
    onCert: (String) -> Unit,
    dives: String,
    onDives: (String) -> Unit,
    languages: Set<String>,
    onLanguages: (Set<String>) -> Unit,
    interests: Set<String>,
    onInterests: (Set<String>) -> Unit,
    about: String,
    onAbout: (String) -> Unit,
    shareRoom: Boolean,
    onShareRoom: (Boolean) -> Unit,
    saving: Boolean,
    onSave: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val context = LocalContext.current
    Text(stringResource(R.string.trip_buddy_where), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(IosDesign.CardCorner)
            .background(iosGroupedCardColor()),
    ) {
        IosSettingsRow(
            title = stringResource(R.string.trip_create_country),
            onClick = onOpenCountry,
            trailingValue = if (loadingCountries) null else countryLabel,
        )
        IosGroupedDivider()
        IosSettingsRow(
            title = stringResource(R.string.trip_create_region),
            onClick = { if (regionEnabled) onOpenRegion() },
            trailingValue = if (loadingRegions) null else regionLabel,
        )
    }
    countriesLoadError?.takeIf { it.isNotBlank() }?.let { err ->
        Spacer(Modifier.height(8.dp))
        IosInlineErrorText(error = err)
    }
    regionsLoadError?.takeIf { it.isNotBlank() }?.let { err ->
        Spacer(Modifier.height(8.dp))
        IosInlineErrorText(error = err)
    }
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.trip_buddy_when), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    BuddyDayField(
        label = stringResource(R.string.trip_buddy_date_from),
        value = dateFrom,
        onValue = onDateFrom,
    )
    Spacer(Modifier.height(8.dp))
    BuddyDayField(
        label = stringResource(R.string.trip_buddy_date_to),
        value = dateTo,
        onValue = onDateTo,
    )
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.trip_buddy_interests), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DiveProfileCatalog.diveInterests.forEach { code ->
            IosCapsuleChip(
                text = DiveProfileCatalogLabels.localizedCatalogLabel(context, code),
                selected = interests.contains(code),
                onClick = {
                    onInterests(if (interests.contains(code)) interests - code else interests + code)
                },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.trip_buddy_languages), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TripBuddyCatalog.languageCodes.forEach { code ->
            IosCapsuleChip(
                text = languageLabel(code),
                selected = languages.contains(code),
                onClick = {
                    onLanguages(if (languages.contains(code)) languages - code else languages + code)
                },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.trip_book_status_certified), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DiveProfileCatalog.certificationLevelsForPicker(cert).forEach { code ->
            IosCapsuleChip(
                text = DiveProfileCatalogLabels.localizedCatalogLabel(context, code),
                selected = cert == code,
                onClick = { onCert(if (cert == code) "" else code) },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.trip_book_dives_count), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DiveProfileCatalog.diveCountRanges.forEach { code ->
            IosCapsuleChip(
                text = DiveProfileCatalogLabels.localizedCatalogLabel(context, code),
                selected = dives == code,
                onClick = { onDives(if (dives == code) "" else code) },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    OutlinedTextField(
        value = about,
        onValueChange = { onAbout(it.take(280)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.trip_buddy_about)) },
        placeholder = { Text(stringResource(R.string.trip_buddy_about_placeholder)) },
        minLines = 3,
    )
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.trip_buddy_share_room),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Switch(checked = shareRoom, onCheckedChange = onShareRoom)
    }
    Spacer(Modifier.height(16.dp))
    Button(
        onClick = onSave,
        enabled = !saving,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (saving) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(R.string.trip_buddy_save))
        }
    }
    if (onRemove != null) {
        TextButton(onClick = onRemove, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.trip_buddy_remove))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BuddySearchablePickerSheet(
    title: String,
    allItems: List<String>,
    selected: String,
    display: (String) -> String,
    matches: (String, String) -> Boolean,
    onSelect: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, allItems) {
        allItems.filter { matches(it, query) }
    }
    IosFormSheetScaffold(
        title = title,
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.common_cancel),
        onCancel = onDismiss,
        doneLabel = stringResource(R.string.common_done),
        onDone = onDismiss,
        searchQuery = query,
        onSearchQueryChange = { query = it },
        searchPlaceholder = stringResource(R.string.search_screen_title),
    ) {
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            item {
                BuddyPickerRow(
                    label = "—",
                    selected = selected.isBlank(),
                    muted = true,
                    onClick = onClear,
                )
            }
            items(filtered, key = { it }) { item ->
                BuddyPickerRow(
                    label = display(item),
                    selected = selected.equals(item, ignoreCase = true),
                    muted = false,
                    onClick = { onSelect(item) },
                )
            }
            if (filtered.isEmpty() && query.isNotBlank()) {
                item {
                    Text(
                        stringResource(R.string.search_no_results),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        color = iosSecondaryMutedTextColor(),
                    )
                }
            }
        }
    }
}

@Composable
private fun BuddyPickerRow(
    label: String,
    selected: Boolean,
    muted: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = if (muted) iosSecondaryMutedTextColor() else iosLabelPrimaryColor(),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (selected) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = iosAccentLinkColor(),
            )
        }
    }
}

private fun languageLabel(code: String): String {
    val loc = Locale.forLanguageTag(code)
    return loc.getDisplayLanguage(Locale.getDefault()).replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
    }.ifBlank { code.uppercase(Locale.ROOT) }
}

private fun buddyDateRangeLabel(from: String?, to: String?): String? {
    val start = formatIsoDate(from).ifBlank { null }
    val end = formatIsoDate(to).ifBlank { null }
    return when {
        start != null && end != null && start == end -> start
        start != null && end != null -> "$start – $end"
        start != null -> start
        end != null -> end
        else -> null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BuddyDayField(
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
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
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
                            val day = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            onValue(day.toString())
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BuddyListingFilterSheet(
    graph: AppGraph,
    initial: BuddyListingFilters,
    displayLocale: Locale,
    onDismiss: () -> Unit,
    onApply: (BuddyListingFilters) -> Unit,
) {
    val context = LocalContext.current
    var country by remember { mutableStateOf(initial.country) }
    var region by remember { mutableStateOf(initial.region) }
    var countries by remember { mutableStateOf(listOf<String>()) }
    var regions by remember { mutableStateOf(listOf<String>()) }
    var loadingCountries by remember { mutableStateOf(true) }
    var loadingRegions by remember { mutableStateOf(false) }
    var countriesLoadError by remember { mutableStateOf<String?>(null) }
    var regionsLoadError by remember { mutableStateOf<String?>(null) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var showRegionPicker by remember { mutableStateOf(false) }
    var filterByDates by remember { mutableStateOf(initial.filterByDates) }
    var dateFrom by remember {
        mutableStateOf(initial.dateFrom ?: LocalDate.now().toString())
    }
    var dateTo by remember {
        mutableStateOf(initial.dateTo ?: LocalDate.now().plusDays(7).toString())
    }
    var cert by remember { mutableStateOf(initial.certificationLevel) }
    var languages by remember { mutableStateOf(initial.languages) }
    var interests by remember { mutableStateOf(initial.interests) }

    LaunchedEffect(Unit) {
        loadingCountries = true
        countriesLoadError = null
        val result = runCatching { ExploreRepository(graph).getCountries() }
        countriesLoadError = result.exceptionOrNull()?.let { context.userFacingErrorMessage(it) }
        countries = result.getOrElse { emptyList() }
            .plus(CountryDisplayNames.fallbackEnglishNames())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
        loadingCountries = false
    }
    LaunchedEffect(country) {
        if (country.isBlank()) {
            regions = emptyList()
            regionsLoadError = null
            return@LaunchedEffect
        }
        loadingRegions = true
        regionsLoadError = null
        val result = runCatching { ExploreRepository(graph).getRegions(country) }
        regionsLoadError = result.exceptionOrNull()?.let { context.userFacingErrorMessage(it) }
        regions = result.getOrElse { emptyList() }
        loadingRegions = false
    }

    IosFormSheetScaffold(
        title = stringResource(R.string.trip_buddy_filters),
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.common_cancel),
        onCancel = onDismiss,
        doneLabel = stringResource(R.string.trip_buddy_apply),
        onDone = {
            val from = minOf(dateFrom, dateTo)
            val to = maxOf(dateFrom, dateTo)
            onApply(
                BuddyListingFilters(
                    country = country,
                    region = region,
                    filterByDates = filterByDates,
                    dateFrom = from,
                    dateTo = to,
                    certificationLevel = cert,
                    languages = languages,
                    interests = interests,
                ),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(stringResource(R.string.trip_buddy_where), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            IosSettingsRow(
                title = stringResource(R.string.trip_create_country),
                onClick = { showCountryPicker = true },
                trailingValue = if (loadingCountries) "…" else {
                    if (country.isBlank()) "—" else CountryDisplayNames.localized(country, displayLocale)
                },
            )
            IosSettingsRow(
                title = stringResource(R.string.trip_create_region),
                onClick = { if (country.isNotBlank() || regions.isNotEmpty()) showRegionPicker = true },
                trailingValue = if (loadingRegions) "…" else region.ifBlank { "—" },
            )
            countriesLoadError?.takeIf { it.isNotBlank() }?.let { err ->
                Spacer(Modifier.height(8.dp))
                IosInlineErrorText(error = err)
            }
            regionsLoadError?.takeIf { it.isNotBlank() }?.let { err ->
                Spacer(Modifier.height(8.dp))
                IosInlineErrorText(error = err)
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.trip_buddy_when), style = MaterialTheme.typography.titleSmall)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.trip_buddy_filter_by_dates),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Switch(checked = filterByDates, onCheckedChange = { filterByDates = it })
            }
            if (filterByDates) {
                BuddyDayField(
                    label = stringResource(R.string.trip_buddy_date_from),
                    value = dateFrom,
                    onValue = { dateFrom = it ?: dateFrom },
                )
                BuddyDayField(
                    label = stringResource(R.string.trip_buddy_date_to),
                    value = dateTo,
                    onValue = { dateTo = it ?: dateTo },
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.onboarding_certification_level), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IosCapsuleChip(
                    text = "—",
                    selected = cert.isBlank(),
                    onClick = { cert = "" },
                )
                DiveProfileCatalog.certificationLevelsForPicker(cert).forEach { code ->
                    IosCapsuleChip(
                        text = DiveProfileCatalogLabels.localizedCatalogLabel(context, code),
                        selected = cert == code,
                        onClick = { cert = if (cert == code) "" else code },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.trip_buddy_languages), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TripBuddyCatalog.languageCodes.forEach { code ->
                    IosCapsuleChip(
                        text = languageLabel(code),
                        selected = code in languages,
                        onClick = {
                            languages = if (code in languages) languages - code else languages + code
                        },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.trip_buddy_interests), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiveProfileCatalog.diveInterests.forEach { key ->
                    IosCapsuleChip(
                        text = DiveProfileCatalogLabels.localizedCatalogLabel(context, key),
                        selected = key in interests,
                        onClick = {
                            interests = if (key in interests) interests - key else interests + key
                        },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            IosBorderedButton(
                onClick = {
                    country = ""
                    region = ""
                    regions = emptyList()
                    filterByDates = false
                    cert = ""
                    languages = emptySet()
                    interests = emptySet()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.trip_buddy_reset))
            }
        }
    }

    if (showCountryPicker) {
        BuddySearchablePickerSheet(
            title = stringResource(R.string.trip_create_country),
            allItems = countries.sortedBy { CountryDisplayNames.localized(it, displayLocale) },
            selected = country,
            display = { CountryDisplayNames.localized(it, displayLocale) },
            matches = { stored, query ->
                CountryDisplayNames.matchesQuery(stored, query, displayLocale)
            },
            onSelect = { name ->
                if (country != name) {
                    country = name
                    region = ""
                }
                showCountryPicker = false
            },
            onClear = {
                country = ""
                region = ""
                showCountryPicker = false
            },
            onDismiss = { showCountryPicker = false },
        )
    }
    if (showRegionPicker) {
        val regionItems = remember(regions, region) {
            if (region.isNotBlank() && regions.none { it.equals(region, ignoreCase = true) }) {
                listOf(region) + regions
            } else {
                regions
            }.sorted()
        }
        BuddySearchablePickerSheet(
            title = stringResource(R.string.trip_create_region),
            allItems = regionItems,
            selected = region,
            display = { it },
            matches = { stored, query ->
                CountryDisplayNames.matchesQuery(stored, query, displayLocale, stored)
            },
            onSelect = { name ->
                region = name
                showRegionPicker = false
            },
            onClear = {
                region = ""
                showRegionPicker = false
            },
            onDismiss = { showRegionPicker = false },
        )
    }
}

@Composable
fun TripBuddyMatchBlock(
    graph: AppGraph,
    innerNav: NavController,
    onOpenChat: (String) -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: FindBuddyViewModel = viewModel(factory = FindBuddyViewModel.factory(graph))
    val state by vm.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.loadBuddies()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    TripBuddySection(
        graph = graph,
        loggedIn = state.loggedIn,
        imageApiRoot = state.imageApiRoot,
        mine = state.buddyMine,
        matches = state.buddyMatches,
        filters = state.filters,
        listQuery = state.listQuery,
        loading = state.buddyLoading,
        saving = state.buddySaving,
        error = state.buddyError,
        onSave = { vm.saveBuddy(it) },
        onRemove = { vm.removeBuddy() },
        onOpenProfile = { uid -> innerNav.navigate(InnerRoutes.userProfile(uid)) },
        onMessage = onOpenChat,
        onListQuery = vm::setListQuery,
        onApplyFilters = vm::applyFilters,
        onSignIn = onSignIn,
        modifier = modifier,
    )
}

package com.divehub.app.ui.logbook

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.local.AddDiveLogDraft
import com.divehub.app.data.local.AddDiveLogDraftStore
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.data.remote.dto.ExploreItemKind
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.components.FishSpeciesPickerSheet
import com.divehub.app.ui.components.localizedFishSpeciesList
import com.divehub.app.ui.components.IosCheckmarkRow
import com.divehub.app.ui.components.IosFormActionRow
import com.divehub.app.ui.components.IosFormRouteHeader
import com.divehub.app.ui.components.IosFormSheetScaffold
import com.divehub.app.ui.components.IosFormTextFieldRow
import com.divehub.app.ui.components.IosFormToggleRow
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSearchField
import com.divehub.app.ui.components.IosSectionFooter
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.components.IosSettingsRow
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.ui.util.fileProviderImageUri
import com.divehub.app.util.DiveLogLocationHelper
import com.divehub.app.util.haversineKm
import com.divehub.app.util.userFacingErrorMessage
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private suspend fun loadDiveSitesForLogbookPicker(
    repo: ExploreRepository,
    lang: String,
    search: String,
): List<ExploreDiveSite> = withContext(Dispatchers.IO) {
    if (search.isNotBlank()) {
        // Propagate search failures — never fall through to an unfiltered list as "search OK".
        val fromSearch = repo.getDiveSitesExplore(
            language = lang,
            page = 1,
            limit = 100,
            q = search,
            sort = "relevance",
        )
        return@withContext fromSearch.items.filter { it.kind == ExploreItemKind.DIVE_SITE }
    }
    val merged = (1..3).flatMap { page ->
        repo.getDiveSitesExplore(
            language = lang,
            page = page,
            limit = 100,
        ).items
    }
    merged.distinctBy { it.id }.filter { it.kind == ExploreItemKind.DIVE_SITE }
}

private suspend fun loadDiveCentersForLogbookPicker(
    repo: ExploreRepository,
): List<ExploreDiveSite> = withContext(Dispatchers.IO) {
    repo.getDiveCenters(limit = 100).filter { it.kind == ExploreItemKind.DIVE_CENTER }
}

private fun sortExploreSitesByDistance(
    sites: List<ExploreDiveSite>,
    origin: Pair<Double, Double>?,
): List<ExploreDiveSite> {
    val (olat, olng) = origin ?: return sites
    return sites.sortedBy { site ->
        if (site.latitude == 0.0 && site.longitude == 0.0) Double.POSITIVE_INFINITY
        else haversineKm(olat, olng, site.latitude, site.longitude)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddDiveLogScreen(
    graph: AppGraph,
    vm: LogbookViewModel,
    onDismiss: () -> Unit,
    /** Honest non-error notice after dismiss (e.g. saved offline). */
    onNotice: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exploreRepo = remember(graph) { ExploreRepository(graph) }
    val draftStore = remember(graph) { AddDiveLogDraftStore(graph) }
    val appLanguage = remember(context) {
        if (Build.VERSION.SDK_INT >= 24) {
            context.resources.configuration.locales[0]?.language?.ifBlank { "en" } ?: "en"
        } else {
            @Suppress("DEPRECATION")
            context.resources.configuration.locale.language
        }
    }
    val zone = remember { ZoneId.systemDefault() }
    var addSection by remember { mutableStateOf("form") }
    var siteSearch by remember { mutableStateOf("") }
    var debouncedSearch by remember { mutableStateOf("") }
    var centerSearch by remember { mutableStateOf("") }
    var pickerSites by remember { mutableStateOf<List<ExploreDiveSite>>(emptyList()) }
    var pickerLoading by remember { mutableStateOf(false) }
    var pickerError by remember { mutableStateOf<String?>(null) }
    var allCenters by remember { mutableStateOf<List<ExploreDiveSite>>(emptyList()) }
    var centersLoading by remember { mutableStateOf(false) }
    var centersLoadError by remember { mutableStateOf<String?>(null) }
    var userLatLng by remember {
        mutableStateOf(DiveLogLocationHelper.getLastKnownLatLngOrNull(context))
    }
    var draftHydrated by remember { mutableStateOf(false) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            userLatLng = DiveLogLocationHelper.getLastKnownLatLngOrNull(context)
        }
    }

    LaunchedEffect(addSection) {
        if (addSection != "sites" && addSection != "centers") return@LaunchedEffect
        if (!DiveLogLocationHelper.hasLocationPermission(context)) {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            userLatLng = DiveLogLocationHelper.getLastKnownLatLngOrNull(context)
        }
    }

    LaunchedEffect(siteSearch) {
        delay(350)
        debouncedSearch = siteSearch
    }
    LaunchedEffect(debouncedSearch, addSection) {
        if (addSection != "sites") return@LaunchedEffect
        pickerLoading = true
        pickerError = null
        val result = runCatching { loadDiveSitesForLogbookPicker(exploreRepo, appLanguage, debouncedSearch) }
        pickerLoading = false
        result
            .onSuccess { pickerSites = it }
            .onFailure { e ->
                pickerError = context.userFacingErrorMessage(e)
                pickerSites = emptyList()
            }
    }
    LaunchedEffect(addSection) {
        if (addSection != "centers" || allCenters.isNotEmpty()) return@LaunchedEffect
        centersLoading = true
        centersLoadError = null
        runCatching { loadDiveCentersForLogbookPicker(exploreRepo) }
            .onSuccess { allCenters = it }
            .onFailure { e ->
                centersLoadError = context.userFacingErrorMessage(e)
                allCenters = emptyList()
            }
        centersLoading = false
    }

    var date by remember { mutableStateOf(LocalDate.now()) }
    var timeText by remember { mutableStateOf("") }
    var customTitle by remember { mutableStateOf("") }
    var locationFree by remember { mutableStateOf("") }
    var selectedDiveSite by remember { mutableStateOf<ExploreDiveSite?>(null) }
    var selectedDiveCenter by remember { mutableStateOf<ExploreDiveSite?>(null) }
    /** Manual map pin (iOS manualLatitude / manualLongitude). */
    var manualLatitude by remember { mutableStateOf<Double?>(null) }
    var manualLongitude by remember { mutableStateOf<Double?>(null) }
    var duration by remember { mutableStateOf("0") }
    var maxDepth by remember { mutableStateOf("0") }
    var avgDepth by remember { mutableStateOf("0") }
    var temp by remember { mutableStateOf("") }
    var visibility by remember { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedSpecies by remember { mutableStateOf<List<String>>(emptyList()) }
    var publishToFeed by remember { mutableStateOf(false) }
    var showSpeciesPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var photos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val draft = draftStore.load()
        if (draft != null && draft.hasMeaningfulInput()) {
            date = runCatching { LocalDate.parse(draft.date.take(10)) }.getOrDefault(LocalDate.now())
            timeText = draft.timeText
            customTitle = draft.customTitle
            locationFree = draft.locationFree
            duration = draft.duration
            maxDepth = draft.maxDepth
            avgDepth = draft.avgDepth
            temp = draft.temp
            visibility = draft.visibility
            current = draft.current
            notes = draft.notes
            selectedSpecies = draft.selectedSpecies
            publishToFeed = draft.publishToFeed
            manualLatitude = draft.manualLatitude
            manualLongitude = draft.manualLongitude
            selectedDiveSite = draft.toDiveSiteStub()
            selectedDiveCenter = draft.toDiveCenterStub()
            photos = draft.photoUris()
        }
        draftHydrated = true
    }

    LaunchedEffect(
        draftHydrated,
        date,
        timeText,
        customTitle,
        locationFree,
        duration,
        maxDepth,
        avgDepth,
        temp,
        visibility,
        current,
        notes,
        selectedSpecies,
        publishToFeed,
        manualLatitude,
        manualLongitude,
        selectedDiveSite?.id,
        selectedDiveCenter?.id,
        photos,
    ) {
        if (!draftHydrated || saving) return@LaunchedEffect
        delay(400)
        // Surface photo-copy / draft persist failures — never wipe photos silently.
        runCatching {
            draftStore.save(
                AddDiveLogDraft(
                    date = date.toString(),
                    timeText = timeText,
                    customTitle = customTitle,
                    locationFree = locationFree,
                    duration = duration,
                    maxDepth = maxDepth,
                    avgDepth = avgDepth,
                    temp = temp,
                    visibility = visibility,
                    current = current,
                    notes = notes,
                    selectedSpecies = selectedSpecies,
                    publishToFeed = publishToFeed,
                    manualLatitude = manualLatitude,
                    manualLongitude = manualLongitude,
                    diveSiteId = selectedDiveSite?.id,
                    diveSiteName = selectedDiveSite?.name,
                    diveSiteLat = selectedDiveSite?.latitude,
                    diveSiteLng = selectedDiveSite?.longitude,
                    diveCenterId = selectedDiveCenter?.id,
                    diveCenterName = selectedDiveCenter?.name,
                ),
                photoUris = photos,
            )
        }.onFailure { e ->
            saveError = e.message?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.logbook_offline_photo_copy_failed)
        }
    }

    val appLocale = remember(AppLocale.languageTag) { AppLocale.locale() }
    val dateFormatter = remember(appLocale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(appLocale)
    }
    val dateDisplay = remember(date, dateFormatter) { date.format(dateFormatter) }

    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm") }

    val currentOptions = listOf(
        "" to R.string.logbook_current_none,
        "Mild" to R.string.logbook_current_mild,
        "Moderate" to R.string.logbook_current_moderate,
        "Strong" to R.string.logbook_current_strong,
        "Very strong" to R.string.logbook_current_very_strong,
    )
    var currentMenuExpanded by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
    ) { uris -> photos = uris }
    var logCameraTarget: Uri? by remember { mutableStateOf(null) }
    val takeDivePhoto = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { ok ->
        if (ok) {
            val u = logCameraTarget
            if (u != null && photos.size < 10) {
                photos = photos + u
            }
        }
    }

    val canSave =
        !saving &&
            (maxDepth.toDoubleOrNull() ?: 0.0) > 0.0 &&
            (duration.toIntOrNull() ?: 0) > 0
    val reefForTitle = locationFree.trim().ifBlank { selectedDiveSite?.name.orEmpty() }
    val diveFallbackFormat = stringResource(R.string.logbook_dive_fallback_title)
    val titlePreview = remember(customTitle, reefForTitle, date, diveFallbackFormat) {
        com.divehub.app.util.DiveLogTitle.resolve(
            customTitle = customTitle,
            reefOrSite = reefForTitle,
            date = date,
            fallbackFormat = diveFallbackFormat,
        )
    }

    val centerRows = remember(allCenters, centerSearch, userLatLng) {
        val q = centerSearch.trim()
        val filtered = if (q.isEmpty()) {
            allCenters
        } else {
            allCenters.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.region.contains(q, ignoreCase = true) ||
                    it.country.contains(q, ignoreCase = true)
            }
        }
        sortExploreSitesByDistance(filtered, userLatLng)
    }
    val siteRows = remember(pickerSites, userLatLng) {
        sortExploreSitesByDistance(pickerSites, userLatLng)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            color = iosChromePageBackground(),
        ) {
            when (addSection) {
                "sites" -> {
                    Column(Modifier.fillMaxSize()) {
                        IosPushRouteHeader(
                            title = stringResource(R.string.logbook_dive_site_picker_title),
                            onBack = { addSection = "form"; siteSearch = "" },
                            backContentDescription = stringResource(R.string.common_back),
                        )
                        IosSearchField(
                            query = siteSearch,
                            onQueryChange = { siteSearch = it },
                            placeholder = stringResource(R.string.logbook_dive_site_picker_search),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        if (pickerLoading) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            pickerError?.let { err ->
                                Text(
                                    err,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            ) {
                                item {
                                    IosGroupedSection {
                                        siteRows.forEachIndexed { index, site ->
                                            val place = listOfNotNull(
                                                site.region.takeIf { it.isNotBlank() },
                                                site.country.takeIf { it.isNotBlank() },
                                            ).joinToString(", ")
                                            val distance = distanceSubtitle(site, userLatLng)
                                            val subtitle = listOfNotNull(
                                                place.takeIf { it.isNotBlank() },
                                                distance,
                                            ).joinToString(" · ")
                                            LogbookPickerRow(
                                                title = site.name,
                                                subtitle = subtitle,
                                                onClick = {
                                                    selectedDiveSite = site
                                                    applyDiveSiteCoordinates(site) { lat, lng ->
                                                        manualLatitude = lat
                                                        manualLongitude = lng
                                                    }
                                                    addSection = "form"
                                                    siteSearch = ""
                                                },
                                                showDivider = index < siteRows.lastIndex,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "centers" -> {
                    Column(Modifier.fillMaxSize()) {
                        IosPushRouteHeader(
                            title = stringResource(R.string.logbook_dive_center_picker_title),
                            onBack = { addSection = "form" },
                            backContentDescription = stringResource(R.string.common_back),
                        )
                        IosSearchField(
                            query = centerSearch,
                            onQueryChange = { centerSearch = it },
                            placeholder = stringResource(R.string.logbook_dive_center_picker_search),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        if (centersLoading) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            centersLoadError?.let { err ->
                                Text(
                                    err,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            ) {
                                item {
                                    IosGroupedSection {
                                        centerRows.forEachIndexed { index, c ->
                                            val place = c.region.ifBlank { c.country }
                                            val distance = distanceSubtitle(c, userLatLng)
                                            val subtitle = listOfNotNull(
                                                place.takeIf { it.isNotBlank() },
                                                distance,
                                            ).joinToString(" · ")
                                            LogbookPickerRow(
                                                title = c.name,
                                                subtitle = subtitle,
                                                onClick = {
                                                    selectedDiveCenter = c
                                                    addSection = "form"
                                                },
                                                showDivider = index < centerRows.lastIndex,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(Modifier.fillMaxSize()) {
                        IosFormRouteHeader(
                            title = stringResource(R.string.logbook_add_title_short),
                            cancelLabel = stringResource(R.string.common_cancel),
                            onCancel = onDismiss,
                            doneLabel = stringResource(R.string.common_save),
                            onDone = {
                                if (!canSave) return@IosFormRouteHeader
                                val durationMin = duration.toIntOrNull() ?: 0
                                val maxDepthVal = maxDepth.toDoubleOrNull() ?: 0.0
                                if (durationMin < 1) {
                                    saveError = context.getString(R.string.logbook_err_bottom_time_min)
                                    return@IosFormRouteHeader
                                }
                                if (maxDepthVal <= 0.0) {
                                    saveError = context.getString(R.string.logbook_err_max_depth_min)
                                    return@IosFormRouteHeader
                                }
                                val timeTrim = timeText.trim()
                                if (timeTrim.isNotEmpty()) {
                                    val (startIso, _) = com.divehub.app.data.LogbookRepository.resolveStartEndIso(
                                        date = date,
                                        startTime = timeTrim,
                                        durationMin = durationMin,
                                    )
                                    if (startIso == null) {
                                        saveError = context.getString(R.string.logbook_err_start_time_invalid)
                                        return@IosFormRouteHeader
                                    }
                                }
                                saving = true
                                saveError = null
                                val resolvedCoords = resolveDiveLogCoordinates(
                                    selectedDiveSite = selectedDiveSite,
                                    manualLatitude = manualLatitude,
                                    manualLongitude = manualLongitude,
                                )
                                vm.addDive(
                                    context = context,
                                    date = date,
                                    durationMin = durationMin,
                                    maxDepth = maxDepthVal,
                                    avgDepth = avgDepth.toDoubleOrNull()?.takeIf { it > 0.0 },
                                    temp = temp.toDoubleOrNull()?.takeIf { it != 0.0 },
                                    visibility = visibility.toDoubleOrNull()?.takeIf { it > 0.0 },
                                    current = current.takeIf { it.isNotEmpty() },
                                    diveType = null,
                                    notes = notes.trim().takeIf { it.isNotEmpty() },
                                    photoUris = photos,
                                    startTime = timeTrim.takeIf { it.isNotEmpty() },
                                    title = customTitle.trim().takeIf { it.isNotEmpty() },
                                    locationName = locationFree.trim().takeIf { it.isNotEmpty() }
                                        ?: selectedDiveSite?.name,
                                    diveSiteId = selectedDiveSite?.id,
                                    diveCenterId = selectedDiveCenter?.id,
                                    fishSpecies = selectedSpecies,
                                    publishToFeed = publishToFeed,
                                    latitude = resolvedCoords?.first,
                                    longitude = resolvedCoords?.second,
                                    onDone = { warning ->
                                        saving = false
                                        scope.launch { draftStore.clear() }
                                        val offlineMsg = context.getString(R.string.logbook_saved_offline)
                                        when {
                                            warning == null -> onDismiss()
                                            warning == offlineMsg -> {
                                                // Honest success — dismiss and surface offline notice via snackbar.
                                                onNotice(warning)
                                                onDismiss()
                                            }
                                            else -> {
                                                // Dive saved; keep form open so the publish warning is visible.
                                                saveError = warning
                                            }
                                        }
                                    },
                                    onError = { msg ->
                                        saving = false
                                        saveError = msg
                                    },
                                )
                            },
                            doneEnabled = canSave,
                        )
                        saveError?.let { err ->
                            Text(
                                err,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        if (saving) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .imePadding()
                                .navigationBarsPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 72.dp),
                        ) {
                            IosSectionHeader(stringResource(R.string.logbook_section_basic))
                            IosGroupedSection {
                                LogbookDateRow(
                                    label = stringResource(R.string.logbook_date_label),
                                    value = dateDisplay,
                                    onClick = { showDatePicker = true },
                                )
                                IosGroupedDivider()
                                TextButton(
                                    onClick = { date = LocalDate.now() },
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                ) {
                                    Text(stringResource(R.string.logbook_today), color = iosAccentLinkColor())
                                }
                                IosGroupedDivider()
                                IosFormTextFieldRow(
                                    placeholder = stringResource(R.string.logbook_time_label),
                                    value = timeText,
                                    onValueChange = { timeText = it },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                                )
                                TextButton(
                                    onClick = { timeText = timeFormatter.format(LocalTime.now()) },
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                ) {
                                    Text(stringResource(R.string.logbook_use_current_time), color = iosAccentLinkColor())
                                }
                                IosGroupedDivider()
                                IosFormTextFieldRow(
                                    placeholder = stringResource(R.string.logbook_dive_title_optional),
                                    value = customTitle,
                                    onValueChange = { customTitle = it },
                                )
                                Text(
                                    text = stringResource(R.string.logbook_dive_title_will_be, titlePreview),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = iosSecondaryMutedTextColor(),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                                IosGroupedDivider()
                                IosFormTextFieldRow(
                                    placeholder = stringResource(R.string.logbook_location_free_label),
                                    value = locationFree,
                                    onValueChange = { locationFree = it },
                                )
                                IosSettingsRow(
                                    title = stringResource(R.string.logbook_dive_center_label),
                                    onClick = { addSection = "centers" },
                                    trailingValue = selectedDiveCenter?.name
                                        ?: stringResource(R.string.logbook_select_action),
                                )
                                IosGroupedDivider()
                                IosSettingsRow(
                                    title = stringResource(R.string.logbook_dive_site_row_label),
                                    onClick = { addSection = "sites" },
                                    trailingValue = selectedDiveSite?.name
                                        ?: stringResource(R.string.logbook_select_action),
                                )
                                if (selectedDiveSite != null) {
                                    IosGroupedDivider()
                                    TextButton(
                                        onClick = { selectedDiveSite = null },
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    ) {
                                        Text(stringResource(R.string.logbook_dive_site_clear), color = iosAccentLinkColor())
                                    }
                                }
                            }

                            IosSectionHeader(stringResource(R.string.logbook_map_pick_section))
                            IosGroupedSection {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    val picked = when {
                                        manualLatitude != null && manualLongitude != null ->
                                            manualLatitude!! to manualLongitude!!
                                        else -> null
                                    }
                                    CoordinatePickerMapOsm(
                                        pickedLatLng = picked,
                                        onPick = { lat, lng ->
                                            manualLatitude = lat
                                            manualLongitude = lng
                                        },
                                        initialCenter = userLatLng ?: (25.0 to 55.0),
                                    )
                                }
                                if (manualLatitude != null && manualLongitude != null) {
                                    Text(
                                        text = stringResource(R.string.logbook_map_location_selected),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = iosSecondaryMutedTextColor(),
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            }
                            IosSectionFooter(stringResource(R.string.logbook_map_pick_hint))

                            IosSectionHeader(stringResource(R.string.logbook_section_dive_details))
                            IosGroupedSection {
                                LogbookNumericRow(
                                    label = stringResource(R.string.logbook_max_depth_label),
                                    value = maxDepth,
                                    onValueChange = { maxDepth = it },
                                    unit = stringResource(R.string.logbook_unit_meters),
                                    decimal = true,
                                )
                                LogbookNumericRow(
                                    label = stringResource(R.string.logbook_avg_depth_label),
                                    value = avgDepth,
                                    onValueChange = { avgDepth = it },
                                    unit = stringResource(R.string.logbook_unit_meters),
                                    decimal = true,
                                )
                                LogbookNumericRow(
                                    label = stringResource(R.string.logbook_duration_label),
                                    value = duration,
                                    onValueChange = { duration = it.filter(Char::isDigit) },
                                    unit = stringResource(R.string.logbook_unit_min),
                                    decimal = false,
                                    showDivider = false,
                                )
                            }

                            IosSectionHeader(stringResource(R.string.logbook_section_conditions))
                            IosGroupedSection {
                                val currentValueLabel = currentOptions.find { it.first == current }?.second
                                    ?.let { stringResource(it) }
                                    ?: stringResource(R.string.logbook_current_none)
                                LogbookNumericRow(
                                    label = stringResource(R.string.logbook_water_temp_label),
                                    value = temp,
                                    onValueChange = { temp = it },
                                    unit = stringResource(R.string.logbook_unit_celsius),
                                    decimal = true,
                                )
                                LogbookNumericRow(
                                    label = stringResource(R.string.logbook_visibility_label),
                                    value = visibility,
                                    onValueChange = { visibility = it },
                                    unit = stringResource(R.string.logbook_unit_meters),
                                    decimal = true,
                                )
                                IosSettingsRow(
                                    title = stringResource(R.string.logbook_current_label),
                                    onClick = { currentMenuExpanded = true },
                                    trailingValue = currentValueLabel,
                                    showChevron = true,
                                )
                            }

                            IosSectionHeader(stringResource(R.string.logbook_section_photos))
                            IosGroupedSection {
                                IosFormActionRow(
                                    title = if (photos.isEmpty()) {
                                        stringResource(R.string.logbook_add_photos_action)
                                    } else {
                                        "${stringResource(R.string.logbook_add_photos_action)} (${photos.size})"
                                    },
                                    leadingIcon = Icons.Filled.PhotoLibrary,
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                )
                                IosFormActionRow(
                                    title = stringResource(R.string.photo_choose_camera),
                                    leadingIcon = Icons.Filled.PhotoCamera,
                                    onClick = {
                                        if (photos.size >= 10) return@IosFormActionRow
                                        val f = File(context.cacheDir, "log_dive_${System.currentTimeMillis()}.jpg")
                                        f.parentFile?.mkdirs()
                                        val u = fileProviderImageUri(context, f)
                                        logCameraTarget = u
                                        runCatching { takeDivePhoto.launch(u) }
                                    },
                                    showDivider = false,
                                )
                            }

                            IosSectionHeader(stringResource(R.string.logbook_section_marine))
                            IosGroupedSection {
                                IosSettingsRow(
                                    title = stringResource(R.string.logbook_select_fish_species),
                                    onClick = { showSpeciesPicker = true },
                                    trailingValue = if (selectedSpecies.isEmpty()) {
                                        null
                                    } else {
                                        stringResource(R.string.logbook_selected_fish_species_count, selectedSpecies.size)
                                    },
                                )
                                if (selectedSpecies.isNotEmpty()) {
                                    IosGroupedDivider()
                                    Text(
                                        localizedFishSpeciesList(selectedSpecies),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = iosSecondaryMutedTextColor(),
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }
                            }

                            IosSectionHeader(stringResource(R.string.logbook_section_notes))
                            IosGroupedSection {
                                IosFormTextFieldRow(
                                    placeholder = stringResource(R.string.logbook_notes_label),
                                    value = notes,
                                    onValueChange = { notes = it },
                                    singleLine = false,
                                    minLines = 4,
                                    showDivider = false,
                                )
                            }

                            IosSectionHeader(stringResource(R.string.logbook_section_publish))
                            IosGroupedSection {
                                IosFormToggleRow(
                                    label = stringResource(R.string.logbook_publish_to_feed),
                                    checked = publishToFeed,
                                    onCheckedChange = { publishToFeed = it },
                                    showDivider = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = date
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            date = Instant.ofEpochMilli(millis)
                                .atZone(zone)
                                .toLocalDate()
                        }
                        showDatePicker = false
                    },
                ) { Text(stringResource(R.string.common_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        ) { DatePicker(state = datePickerState) }
    }

    if (currentMenuExpanded) {
        IosFormSheetScaffold(
            title = stringResource(R.string.logbook_current_label),
            onDismiss = { currentMenuExpanded = false },
            cancelLabel = stringResource(R.string.common_close),
        ) {
            IosGroupedSection {
                currentOptions.forEachIndexed { index, (value, resId) ->
                    IosCheckmarkRow(
                        title = stringResource(resId),
                        selected = current == value,
                        onClick = {
                            current = value
                            currentMenuExpanded = false
                        },
                        showDivider = index < currentOptions.lastIndex,
                    )
                }
            }
        }
    }

    if (showSpeciesPicker) {
        FishSpeciesPickerSheet(
            selected = selectedSpecies,
            onSelectedChange = { selectedSpecies = it },
            onDismiss = { showSpeciesPicker = false },
        )
    }
}

@Composable
private fun LogbookPickerRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    showDivider: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = iosLabelPrimaryColor(),
        )
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
            )
        }
    }
    if (showDivider) IosGroupedDivider()
}

@Composable
private fun distanceSubtitle(site: ExploreDiveSite, origin: Pair<Double, Double>?): String? {
    val (olat, olng) = origin ?: return null
    if (site.latitude == 0.0 && site.longitude == 0.0) return null
    val km = haversineKm(olat, olng, site.latitude, site.longitude)
    return stringResource(R.string.logbook_distance_km, km)
}

/** iOS: selecting a dive site with non-zero coords updates the map pin. */
private fun applyDiveSiteCoordinates(
    site: ExploreDiveSite,
    onCoords: (latitude: Double, longitude: Double) -> Unit,
) {
    val lat = site.latitude
    val lng = site.longitude
    if (!lat.isFinite() || !lng.isFinite()) return
    if (lat == 0.0 && lng == 0.0) return
    onCoords(lat, lng)
}

/**
 * iOS `resolvedCoordinates`: prefer dive-site lat/lng when valid, else manual map pin.
 */
private fun resolveDiveLogCoordinates(
    selectedDiveSite: ExploreDiveSite?,
    manualLatitude: Double?,
    manualLongitude: Double?,
): Pair<Double, Double>? {
    selectedDiveSite?.let { site ->
        val lat = site.latitude
        val lng = site.longitude
        if (lat.isFinite() && lng.isFinite() && (lat != 0.0 || lng != 0.0)) {
            return lat to lng
        }
    }
    val lat = manualLatitude ?: return null
    val lng = manualLongitude ?: return null
    if (!lat.isFinite() || !lng.isFinite()) return null
    if (lat == 0.0 && lng == 0.0) return null
    return lat to lng
}

@Composable
private fun LogbookDateRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = iosLabelPrimaryColor())
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            color = iosAccentLinkColor(),
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun LogbookNumericRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    unit: String,
    decimal: Boolean,
    showDivider: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = iosLabelPrimaryColor(),
            modifier = Modifier.weight(1f),
        )
        BasicTextField(
            value = value,
            onValueChange = { raw ->
                val filtered = if (decimal) {
                    raw.filter { it.isDigit() || it == '.' || it == ',' }
                } else {
                    raw.filter(Char::isDigit)
                }
                onValueChange(normalizeNumericInput(filtered, decimal))
            },
            modifier = Modifier
                .width(88.dp)
                .padding(vertical = 10.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = iosLabelPrimaryColor(),
                textAlign = TextAlign.End,
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
            ),
            cursorBrush = SolidColor(iosAccentLinkColor()),
        )
        Text(
            unit,
            style = MaterialTheme.typography.bodyLarge,
            color = iosSecondaryMutedTextColor(),
            modifier = Modifier.padding(start = 6.dp),
        )
    }
    if (showDivider) IosGroupedDivider()
}

private fun normalizeNumericInput(raw: String, decimal: Boolean): String {
    if (raw.isEmpty()) return raw
    val normalized = raw.replace(',', '.')
    if (!decimal) {
        return normalized.trimStart('0').ifEmpty { "0" }
    }
    if (normalized == ".") return "0."
    val parts = normalized.split('.', limit = 2)
    val intPart = parts[0].trimStart('0').ifEmpty { "0" }
    return if (parts.size == 1) intPart else "$intPart.${parts[1]}"
}

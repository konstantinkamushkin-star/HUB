package com.divehub.app.ui.map

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.divehub.app.ui.components.IosBorderedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.ui.text.font.FontWeight
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.CountryDisplayNames
import com.divehub.app.util.formatDepthMeters
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.diveHubApp
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.data.remote.dto.ExploreItemKind
import com.divehub.app.ui.explore.DiveSiteContributionMode
import com.divehub.app.ui.explore.DiveSiteContributionSheetContent
import com.divehub.app.ui.explore.openExploreSiteFromExplore
import com.divehub.app.ui.explore.ExploreFilterKeys
import com.divehub.app.ui.explore.matchesDifficultyFilter
import com.divehub.app.ui.explore.matchesDiveTypeFilter
import com.divehub.app.ui.explore.ExploreMapActions
import com.divehub.app.ui.explore.ExploreMapOsm
import com.divehub.app.ui.explore.rememberUserLatLngForMap
import com.divehub.app.ui.components.DetailPhotoHero
import com.divehub.app.ui.components.DetailStatChip
import com.divehub.app.ui.components.DetailStatInfoRow
import com.divehub.app.ui.components.DiveCenterPromoCard
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosBlurSurface
import com.divehub.app.ui.components.IosMapChromeLocateButton
import com.divehub.app.ui.components.IosMapChromeZoomCluster
import com.divehub.app.ui.components.IosMaterialVariant
import com.divehub.app.ui.main.DiverTabIndices
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.IosDesign
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import com.divehub.app.util.userFacingErrorMessage

private fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

private fun getLastKnownLocation(context: Context): Pair<Double, Double>? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
    val best = providers.mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
        .maxByOrNull { it.accuracy }
    return best?.let { it.latitude to it.longitude }
}

private suspend fun AppGraph.loadDiveSitesForMapTab(): List<ExploreDiveSite> {
    val lang = tokenStore.getAppLanguageTag().ifBlank { "en" }
    return ExploreRepository(this).getDiveSites(language = lang, page = 1, limit = 200)
}

private fun applyFilters(
    sites: List<ExploreDiveSite>,
    selectedDiveType: String?,
    selectedDifficulty: String?,
): List<ExploreDiveSite> = sites.filter { site ->
    val typeOk = selectedDiveType?.let { site.matchesDiveTypeFilter(it) } ?: true
    val difficultyOk = selectedDifficulty?.let { site.matchesDifficultyFilter(it) } ?: true
    typeOk && difficultyOk
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapTabRoute(graph: AppGraph, innerNav: NavController, onSignIn: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var allSites by remember { mutableStateOf<List<ExploreDiveSite>>(emptyList()) }
    var filteredSites by remember { mutableStateOf<List<ExploreDiveSite>>(emptyList()) }
    var selectedDiveType by remember { mutableStateOf<String?>(null) }
    var selectedDifficulty by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var showFilters by remember { mutableStateOf(false) }
    var mapActions by remember { mutableStateOf<ExploreMapActions?>(null) }
    var pendingCenterOnUser by remember { mutableStateOf(false) }
    val liveUserLatLng = rememberUserLatLngForMap()
    val hasLocPermission = hasLocationPermission(context)
    var contributionMode by remember { mutableStateOf<DiveSiteContributionMode?>(null) }
    val mapLoggedIn by produceState(initialValue = false) {
        graph.tokenStore.accessToken.collect { value = !it.isNullOrBlank() }
    }

    fun applyCurrentFilters() {
        filteredSites = applyFilters(allSites, selectedDiveType = selectedDiveType, selectedDifficulty = selectedDifficulty)
    }

    suspend fun reloadData() {
        loading = true
        loadError = null
        runCatching { graph.loadDiveSitesForMapTab() }
            .onSuccess {
                allSites = it
                applyCurrentFilters()
                loading = false
            }
            .onFailure { e ->
                loadError = context.userFacingErrorMessage(e)
                loading = false
            }
    }

    LaunchedEffect(Unit) { reloadData() }

    LaunchedEffect(selectedDiveType, selectedDifficulty) {
        applyCurrentFilters()
    }

    LaunchedEffect(Unit) {
        graph.tokenStore.appLanguageTagFlow
            .drop(1)
            .distinctUntilChanged()
            .collect { reloadData() }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted && pendingCenterOnUser) {
            pendingCenterOnUser = false
            getLastKnownLocation(context)?.let { (lat, lng) ->
                mapActions?.centerOn?.invoke(lat, lng)
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(IosDesign.Explore.listBackground),
    ) {
        when {
            loading && allSites.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            loadError != null && allSites.isEmpty() -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(loadError ?: "", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { scope.launch { reloadData() } }) {
                    Text(stringResource(R.string.common_retry))
                }
            }
            else -> {
                ExploreMapOsm(
                    sites = filteredSites,
                    onSiteTap = { openExploreSiteFromExplore(it, graph, innerNav) },
                    onActionsReady = { mapActions = it },
                    showUserLocation = hasLocPermission,
                    userLatLng = liveUserLatLng,
                )
                MapTabControls(
                    onOpenFilters = { showFilters = true },
                    onZoomIn = { mapActions?.zoomIn?.invoke() },
                    onZoomOut = { mapActions?.zoomOut?.invoke() },
                    onCenterOnUser = {
                        if (hasLocationPermission(context)) {
                            getLastKnownLocation(context)?.let { (lat, lng) ->
                                mapActions?.centerOn?.invoke(lat, lng)
                            }
                        } else {
                            pendingCenterOnUser = true
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        }
                    },
                    onAddDiveLog = { context.diveHubApp().emitDiverTab(DiverTabIndices.LOGBOOK) },
                )
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            MapFilterSheet(
                selectedDiveType = selectedDiveType,
                selectedDifficulty = selectedDifficulty,
                onSelectDiveType = { selectedDiveType = it },
                onSelectDifficulty = { selectedDifficulty = it },
                onReset = {
                    selectedDiveType = null
                    selectedDifficulty = null
                },
                onClose = { showFilters = false },
            )
        }
    }

    if (contributionMode != null) {
        ModalBottomSheet(onDismissRequest = { contributionMode = null }) {
            DiveSiteContributionSheetContent(
                mode = contributionMode!!,
                graph = graph,
                onDismiss = { contributionMode = null },
                onSignIn = onSignIn,
            )
        }
    }
}

@Composable
private fun MapTabControls(
    onOpenFilters: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onCenterOnUser: () -> Unit,
    onAddDiveLog: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.End,
    ) {
        IosBlurSurface(
            modifier = Modifier
                .size(44.dp)
                .clickable(onClick = onOpenFilters),
            shape = CircleShape,
            strokeAlpha = 0.10f,
            variant = IosMaterialVariant.SystemChrome,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.FilterList, contentDescription = stringResource(R.string.map_filter_title), tint = IosDesign.Explore.mapAccent)
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            IosMapChromeZoomCluster(onZoomIn = onZoomIn, onZoomOut = onZoomOut)
            IosMapChromeLocateButton(onClick = onCenterOnUser)
            IosBlurSurface(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(onClick = onAddDiveLog),
                shape = CircleShape,
                strokeAlpha = 0.10f,
                variant = IosMaterialVariant.SystemChrome,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.map_add_log), tint = IosDesign.Explore.mapAccent)
                }
            }
        }
    }
}

@Composable
fun MapSiteDetailSheet(
    site: ExploreDiveSite,
    imageApiRoot: String = "",
    measurementMetric: Boolean = true,
    onBook: (() -> Unit)?,
    onOpenProfile: (() -> Unit)?,
    onOpenFullDetail: (() -> Unit)? = null,
    onMessage: (() -> Unit)?,
    onReportInaccuracy: (() -> Unit)?,
    onClose: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
    ) {
        if (site.photos.isNotEmpty()) {
            DetailPhotoHero(
                photoUrls = site.photos,
                imageApiRoot = imageApiRoot,
                contentDescription = site.name,
                height = 180.dp,
            )
            Spacer(Modifier.size(8.dp))
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                site.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = iosLabelPrimaryColor(),
            )
            val localizedCountry = site.country.takeIf { it.isNotBlank() }?.let {
                CountryDisplayNames.localized(it, AppLocale.locale())
            }
            val location = listOfNotNull(
                site.region.takeIf { it.isNotBlank() },
                localizedCountry ?: site.country.takeIf { it.isNotBlank() },
            ).joinToString(", ")
            if (location.isNotBlank()) {
                Spacer(Modifier.size(4.dp))
                Text(location, color = iosSecondaryMutedTextColor())
            }
            if (site.reviewCount > 0) {
                Spacer(Modifier.size(8.dp))
                DetailStatInfoRow(
                    icon = Icons.Default.Star,
                    label = stringResource(R.string.explore_reviews),
                    value = String.format("%.1f (%d)", site.rating, site.reviewCount),
                    iconTint = Color(0xFFF2C94C),
                )
            }
            Spacer(Modifier.size(8.dp))
            DetailStatInfoRow(
                icon = Icons.Default.Terrain,
                label = stringResource(R.string.explore_difficulty),
                value = site.difficulty.replaceFirstChar { c -> c.uppercase() },
            )
            DetailStatInfoRow(
                icon = Icons.Default.Straighten,
                label = stringResource(R.string.explore_max_depth),
                value = formatDepthMeters(site.depthMax, measurementMetric),
            )
            if (site.diveType.isNotBlank()) {
                Spacer(Modifier.size(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailStatChip(text = site.diveType)
                }
            }
            Spacer(Modifier.size(10.dp))
            Text(
                site.description.ifBlank { stringResource(R.string.explore_no_description) },
                color = iosSecondaryMutedTextColor(),
            )
            Spacer(Modifier.size(12.dp))
            if (site.kind == ExploreItemKind.DIVE_CENTER) {
                DiveCenterPromoCard()
                Spacer(Modifier.size(10.dp))
            }
            onOpenFullDetail?.let { open ->
                IosProminentButton(
                    text = stringResource(R.string.map_sheet_open_full_detail),
                    onClick = open,
                )
                Spacer(Modifier.size(8.dp))
            }
            if (onReportInaccuracy != null) {
                IosBorderedButton(onClick = onReportInaccuracy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.dive_site_report_inaccuracy), color = IosDesign.Profile.linkBlue)
                }
                Spacer(Modifier.size(8.dp))
            }
            if (onOpenProfile != null || onMessage != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onOpenProfile != null) {
                        TextButton(onClick = onOpenProfile, modifier = Modifier.weight(1f)) {
                            Text(
                                when (site.kind) {
                                    ExploreItemKind.DIVE_CENTER -> stringResource(R.string.dive_center_public_open_profile)
                                    ExploreItemKind.SHOP -> stringResource(R.string.shop_public_open_profile)
                                    else -> stringResource(R.string.map_sheet_open_full_detail)
                                },
                            )
                        }
                    }
                    if (onMessage != null) {
                        TextButton(onClick = onMessage, modifier = Modifier.weight(1f)) {
                            Text(
                                when (site.kind) {
                                    ExploreItemKind.SHOP -> stringResource(R.string.explore_message_shop)
                                    else -> stringResource(R.string.explore_message_center)
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.size(6.dp))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.align(Alignment.End),
            ) {
                TextButton(onClick = onClose) { Text(stringResource(R.string.common_close)) }
                if (onBook != null) {
                    Surface(
                        color = IosDesign.Explore.mapAccent,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable(onClick = onBook),
                    ) {
                        Text(
                            text = stringResource(R.string.explore_book),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapFilterSheet(
    selectedDiveType: String?,
    selectedDifficulty: String?,
    onSelectDiveType: (String?) -> Unit,
    onSelectDifficulty: (String?) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
) {
    val typeOptions = listOf(
        ExploreFilterKeys.TYPE_REEF to R.string.explore_reef,
        ExploreFilterKeys.TYPE_WRECK to R.string.explore_wreck,
        ExploreFilterKeys.TYPE_CAVE to R.string.explore_cave,
    )
    val levelOptions = listOf(
        ExploreFilterKeys.DIFF_BEGINNER to R.string.explore_beginner,
        ExploreFilterKeys.DIFF_INTERMEDIATE to R.string.explore_intermediate,
        ExploreFilterKeys.DIFF_ADVANCED to R.string.explore_advanced,
        ExploreFilterKeys.DIFF_EXPERT to R.string.explore_expert,
    )
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.map_filter_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.map_filter_types), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        Row(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IosCapsuleChip(
                text = stringResource(R.string.explore_all_types),
                selected = selectedDiveType == null,
                onClick = { onSelectDiveType(null) },
            )
            typeOptions.forEach { (key, labelRes) ->
                IosCapsuleChip(
                    text = stringResource(labelRes),
                    selected = selectedDiveType == key,
                    onClick = { onSelectDiveType(if (selectedDiveType == key) null else key) },
                )
            }
        }
        Text(stringResource(R.string.map_filter_levels), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        Row(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IosCapsuleChip(
                text = stringResource(R.string.explore_all_levels),
                selected = selectedDifficulty == null,
                onClick = { onSelectDifficulty(null) },
            )
            levelOptions.forEach { (key, labelRes) ->
                IosCapsuleChip(
                    text = stringResource(labelRes),
                    selected = selectedDifficulty == key,
                    onClick = { onSelectDifficulty(if (selectedDifficulty == key) null else key) },
                )
            }
        }
        Row(
            Modifier
                .padding(top = 16.dp)
                .align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onReset) { Text(stringResource(R.string.map_filter_reset)) }
            TextButton(onClick = onClose) { Text(stringResource(R.string.common_close)) }
        }
    }
}

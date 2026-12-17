package com.divehub.app.ui.logbook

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Water
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.remote.dto.DiveLogDto
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.components.localizedFishSpeciesList
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.absoluteMediaUrl
import com.divehub.app.util.formatDepthMeters
import com.divehub.app.util.formatTemperatureCelsius
import com.divehub.app.util.rememberMeasurementMetric
import com.divehub.app.util.localizedDiveCurrentLabel
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiveLogDetailRoute(
    graph: AppGraph,
    innerNav: NavController,
    logId: String,
) {
    val vm: LogbookViewModel = viewModel(factory = LogbookViewModel.factory(graph))
    val state by vm.state.collectAsState()
    val log = state.logs.find { it.id == logId }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showShare by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var diveSiteName by remember { mutableStateOf<String?>(null) }
    var diveCenterName by remember { mutableStateOf<String?>(null) }
    val exploreRepo = remember(graph) { ExploreRepository(graph) }
    val measurementMetric = rememberMeasurementMetric(graph)

    LaunchedEffect(log?.diveSiteId, log?.diveCenterId) {
        val siteId = log?.diveSiteId
        val centerId = log?.diveCenterId
        diveSiteName = null
        diveCenterName = null
        if (siteId != null) {
            diveSiteName = runCatching { exploreRepo.getDiveSiteById(siteId).name }.getOrNull()
        }
        if (centerId != null) {
            diveCenterName = runCatching { exploreRepo.getDiveCenterById(centerId)?.name }.getOrNull()
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { innerNav.popBackStack() }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                        tint = iosAccentLinkColor(),
                    )
                }
                Text(
                    text = stringResource(R.string.logbook_dive_log_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = iosLabelPrimaryColor(),
                    modifier = Modifier.weight(1f),
                )
                if (log != null) {
                    IconButton(onClick = { showShare = true }) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = stringResource(R.string.logbook_share_dive),
                            tint = iosAccentLinkColor(),
                        )
                    }
                    IconButton(onClick = { showDelete = true }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.logbook_delete_dive),
                            tint = iosAccentLinkColor(),
                        )
                    }
                }
            }
            if (log == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.common_error), color = iosSecondaryMutedTextColor())
                }
            } else {
                DiveLogDetailContent(
                    log = log,
                    displayTitle = vm.displayTitle(log),
                    imageApiRoot = state.imageApiRoot,
                    diveSiteName = diveSiteName,
                    diveCenterName = diveCenterName,
                    measurementMetric = measurementMetric,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    if (showShare && log != null) {
        ShareDiveDialog(
            log = log,
            displayTitle = vm.displayTitle(log),
            measurementMetric = measurementMetric,
            onDismiss = { showShare = false },
            onShare = { text ->
                vm.shareDiveToFeed(
                    log = log,
                    shareText = text,
                    onSuccess = { showShare = false },
                    onError = { msg ->
                        scope.launch { snack.showSnackbar(msg) }
                    },
                )
            },
        )
    }

    if (showDelete && log != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text(stringResource(R.string.logbook_delete_dive)) },
            text = { Text(stringResource(R.string.logbook_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    val id = log.id
                    showDelete = false
                    vm.deleteLog(
                        logId = id,
                        onSuccess = { innerNav.popBackStack() },
                        onError = { msg -> scope.launch { snack.showSnackbar(msg) } },
                    )
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
internal fun DiveLogDetailContent(
    log: DiveLogDto,
    displayTitle: String,
    imageApiRoot: String,
    diveSiteName: String? = null,
    diveCenterName: String? = null,
    measurementMetric: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val unitMin = stringResource(R.string.logbook_unit_min)
    val dateLabel = remember(log.date, log.startTime) { formatDiveLogDateTime(log) }
    val currentLabel = localizedCurrentLabel(log.current)
    val photos = log.photoUrls.orEmpty()
    val fish = log.fishSpecies.orEmpty().filter { it.isNotBlank() }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = iosLabelPrimaryColor(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = iosSecondaryMutedTextColor(),
            )
        }

        IosSectionHeader(stringResource(R.string.logbook_section_dive_details))
        IosGroupedSection {
            val rows = buildList {
                val site = diveSiteName?.takeIf { it.isNotBlank() }
                    ?: log.locationName?.takeIf { it.isNotBlank() }
                if (site != null) {
                    add(DetailRow(Icons.Default.Place, R.string.logbook_dive_site_row_label, site))
                }
                if (!diveCenterName.isNullOrBlank()) {
                    add(DetailRow(Icons.Default.Business, R.string.logbook_dive_center_label, diveCenterName))
                }
                add(
                    DetailRow(
                        Icons.Default.Speed,
                        R.string.logbook_max_depth_label,
                        formatDepthMeters(log.maxDepth, measurementMetric),
                    ),
                )
                log.averageDepth?.takeIf { it > 0 }?.let { avg ->
                    add(
                        DetailRow(
                            Icons.Default.BarChart,
                            R.string.logbook_avg_depth_label,
                            formatDepthMeters(avg, measurementMetric),
                        ),
                    )
                }
                add(
                    DetailRow(
                        Icons.Default.Schedule,
                        R.string.logbook_duration_label,
                        "${log.duration} $unitMin",
                    ),
                )
                log.waterTemperature?.let { temp ->
                    add(
                        DetailRow(
                            Icons.Default.Thermostat,
                            R.string.logbook_water_temp_label,
                            formatTemperatureCelsius(temp, measurementMetric),
                        ),
                    )
                }
                log.visibility?.takeIf { it > 0 }?.let { vis ->
                    add(
                        DetailRow(
                            Icons.Default.Visibility,
                            R.string.logbook_visibility_label,
                            formatDepthMeters(vis, measurementMetric),
                        ),
                    )
                }
                if (currentLabel != null) {
                    add(DetailRow(Icons.Default.Air, R.string.logbook_current_label, currentLabel))
                }
                log.diveType?.takeIf { it.isNotBlank() }?.let { type ->
                    add(DetailRow(Icons.Default.Water, R.string.logbook_dive_type_label, type))
                }
            }
            rows.forEachIndexed { index, row ->
                DiveLogInfoRow(
                    icon = row.icon,
                    title = stringResource(row.titleRes),
                    value = row.value,
                )
                if (index < rows.lastIndex) IosGroupedDivider()
            }
        }

        if (fish.isNotEmpty()) {
            IosSectionHeader(stringResource(R.string.logbook_section_marine))
            IosGroupedSection {
                DiveLogInfoRow(
                    icon = Icons.Default.Water,
                    title = stringResource(R.string.logbook_select_fish_species),
                    value = localizedFishSpeciesList(fish),
                )
            }
        }

        if (!log.notes.isNullOrBlank()) {
            IosSectionHeader(stringResource(R.string.logbook_section_notes))
            IosGroupedSection {
                Text(
                    text = log.notes.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = iosLabelPrimaryColor(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }

        if (photos.isNotEmpty()) {
            IosSectionHeader(stringResource(R.string.logbook_section_photos))
            val pagerState = rememberPagerState(pageCount = { photos.size })
            Column(Modifier.padding(horizontal = 16.dp)) {
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = 0.dp),
                    pageSpacing = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(12.dp)),
                ) { page ->
                    AsyncImage(
                        model = absoluteMediaUrl(imageApiRoot, photos[page]),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(iosSecondaryMutedTextColor().copy(alpha = 0.12f)),
                    )
                }
                if (photos.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        repeat(photos.size) { i ->
                            Box(
                                Modifier
                                    .padding(horizontal = 3.dp)
                                    .size(if (i == pagerState.currentPage) 7.dp else 6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (i == pagerState.currentPage) {
                                            iosAccentLinkColor()
                                        } else {
                                            iosSecondaryMutedTextColor().copy(alpha = 0.35f)
                                        },
                                    ),
                            )
                        }
                    }
                }
            }
            if (photos.size > 1) {
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(photos) { p ->
                        AsyncImage(
                            model = absoluteMediaUrl(imageApiRoot, p),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                }
            }
        }
    }
}

private data class DetailRow(
    val icon: ImageVector,
    val titleRes: Int,
    val value: String,
)

@Composable
private fun DiveLogInfoRow(
    icon: ImageVector,
    title: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iosAccentLinkColor(),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = iosLabelPrimaryColor(),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
    }
}

@Composable
private fun localizedCurrentLabel(raw: String?): String? = localizedDiveCurrentLabel(raw)

private fun formatDiveLogDateTime(log: DiveLogDto): String {
    val locale = AppLocale.locale()
    val date = runCatching { LocalDate.parse(log.date.take(10)) }.getOrNull() ?: return log.date
    val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
    val timeRaw = log.startTime?.trim().orEmpty()
    if (timeRaw.isEmpty()) return date.format(dateFmt)
    val time = runCatching {
        when {
            timeRaw.contains('T') -> {
                val instantPart = timeRaw.replace("Z", "").substringBefore('+').substringBefore('.')
                LocalDateTime.parse(instantPart.take(19)).toLocalTime()
            }
            else -> LocalTime.parse(timeRaw.take(5))
        }
    }.getOrNull()
    return if (time != null) {
        val timeFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
        "${date.format(dateFmt)}, ${time.format(timeFmt)}"
    } else {
        date.format(dateFmt)
    }
}

@Composable
private fun ShareDiveDialog(
    log: DiveLogDto,
    displayTitle: String,
    measurementMetric: Boolean,
    onDismiss: () -> Unit,
    onShare: (String) -> Unit,
) {
    var text by remember(log.id) {
        mutableStateOf(
            "$displayTitle - ${formatDepthMeters(log.maxDepth, measurementMetric)}, ${log.duration} min",
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.logbook_share_dive)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
            )
        },
        confirmButton = {
            Button(onClick = { onShare(text) }, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.common_share))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

package com.divehub.app.ui.logbook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.remote.dto.DiveLogDto
import com.divehub.app.ui.main.diveHubTabBarContentPadding
import com.divehub.app.ui.components.IosEmptyState
import com.divehub.app.ui.components.IosErrorState
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedListRow
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosInlineErrorText
import com.divehub.app.ui.components.IosLargeTitle
import com.divehub.app.ui.components.IosSearchField
import com.divehub.app.ui.components.IosToolbarAddButton
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.util.formatDepthMeters
import com.divehub.app.util.rememberMeasurementMetric
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogbookRoute(
    graph: AppGraph,
    innerNav: androidx.navigation.NavController? = null,
    onSignIn: () -> Unit = {},
) {
    val vm: LogbookViewModel = viewModel(factory = LogbookViewModel.factory(graph))
    val state by vm.state.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var shareLog by remember { mutableStateOf<DiveLogDto?>(null) }
    var deleteLog by remember { mutableStateOf<DiveLogDto?>(null) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val measurementMetric = rememberMeasurementMetric(graph)

    Scaffold(
        containerColor = iosChromePageBackground(),
        snackbarHost = { SnackbarHost(snack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosLargeTitle(
                title = stringResource(R.string.nav_logbook),
                trailing = {
                    if (innerNav != null) {
                        IconButton(onClick = { innerNav.navigate(com.divehub.app.ui.navigation.InnerRoutes.Statistics) }) {
                            Icon(
                                Icons.Default.BarChart,
                                contentDescription = stringResource(R.string.screen_statistics),
                                tint = iosAccentLinkColor(),
                            )
                        }
                    }
                    IconButton(onClick = { sortMenuExpanded = true }) {
                        Icon(
                            Icons.Default.Sort,
                            contentDescription = stringResource(R.string.logbook_sort_menu),
                            tint = iosAccentLinkColor(),
                        )
                    }
                    IosToolbarAddButton(
                        onClick = { showAdd = true },
                        contentDescription = stringResource(R.string.logbook_add_dive_log),
                    )
                },
            )
            DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                LogbookSortOption.entries.forEach { opt ->
                    DropdownMenuItem(
                        text = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    logbookSortLabel(opt),
                                    modifier = Modifier.weight(1f),
                                )
                                if (state.sortOption == opt) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = IosDesign.Explore.filterActiveBlue,
                                    )
                                }
                            }
                        },
                        onClick = {
                            vm.setSortOption(opt)
                            sortMenuExpanded = false
                        },
                    )
                }
            }
            IosSearchField(
                query = state.searchText,
                onQueryChange = vm::setSearchText,
                placeholder = stringResource(R.string.logbook_search_placeholder),
                modifier = Modifier.padding(horizontal = IosDesign.ScreenPadding, vertical = 8.dp),
            )
            when {
                state.loading && state.logs.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.error != null && state.logs.isEmpty() && !state.loading -> IosErrorState(
                    error = state.error,
                    onRetry = { vm.refresh() },
                )
                state.displayedLogs.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    IosEmptyState(
                        title = stringResource(R.string.logbook_no_dives_title),
                        body = stringResource(R.string.logbook_no_dives_subtitle),
                        actionLabel = stringResource(R.string.logbook_add_dive_log),
                        onAction = { showAdd = true },
                    )
                }
                else -> PullToRefreshBox(
                    isRefreshing = state.loading && state.logs.isNotEmpty(),
                    onRefresh = { vm.refresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = diveHubTabBarContentPadding(extra = 6.dp),
                    ) {
                        if (state.error != null) {
                            item {
                                IosInlineErrorText(
                                    error = state.error,
                                    modifier = Modifier.padding(
                                        horizontal = IosDesign.ScreenPadding,
                                        vertical = 8.dp,
                                    ),
                                )
                            }
                        }
                        item {
                            StatsCard(
                                stats = state.stats,
                                measurementMetric = measurementMetric,
                                onClick = innerNav?.let { nav ->
                                    { nav.navigate(com.divehub.app.ui.navigation.InnerRoutes.Statistics) }
                                },
                            )
                        }
                        items(state.displayedLogs, key = { it.id }) { log ->
                            IosGroupedSection {
                                val dismissState = rememberSwipeToDismissBoxState(
                                    confirmValueChange = { value ->
                                        when (value) {
                                            SwipeToDismissBoxValue.EndToStart -> {
                                                deleteLog = log
                                                false
                                            }
                                            SwipeToDismissBoxValue.StartToEnd -> {
                                                shareLog = log
                                                false
                                            }
                                            else -> false
                                        }
                                    },
                                )
                                SwipeToDismissBox(
                                    state = dismissState,
                                    backgroundContent = {
                                        val direction = dismissState.dismissDirection
                                        val color = when (direction) {
                                            SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primary
                                            SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.surface
                                        }
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .background(color)
                                                .padding(horizontal = 20.dp),
                                            contentAlignment = when (direction) {
                                                SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                                SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
                                                else -> Alignment.Center
                                            },
                                        ) {
                                            Icon(
                                                imageVector = when (direction) {
                                                    SwipeToDismissBoxValue.StartToEnd -> Icons.Default.Share
                                                    SwipeToDismissBoxValue.EndToStart -> Icons.Default.Delete
                                                    else -> Icons.Default.Share
                                                },
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                            )
                                        }
                                    },
                                    enableDismissFromStartToEnd = true,
                                    enableDismissFromEndToStart = true,
                                ) {
                                    LogRow(
                                        log = log,
                                        title = vm.displayTitle(log),
                                        measurementMetric = measurementMetric,
                                        onTap = {
                                            innerNav?.navigate(
                                                com.divehub.app.ui.navigation.InnerRoutes.diveLogDetail(log.id),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddDiveLogScreen(
            graph = graph,
            vm = vm,
            onDismiss = { showAdd = false },
            onNotice = { msg -> scope.launch { snack.showSnackbar(msg) } },
        )
    }

    val signInLabel = stringResource(R.string.auth_sign_in)
    val ownerlessDive = stringResource(R.string.logbook_offline_ownerless)
    val wrongOwnerDive = stringResource(R.string.logbook_offline_wrong_owner)
    LaunchedEffect(state.syncError) {
        val err = state.syncError ?: return@LaunchedEffect
        val needsSignIn = err == ownerlessDive || err == wrongOwnerDive ||
            err.startsWith(ownerlessDive) || err.startsWith(wrongOwnerDive)
        val result = if (needsSignIn) {
            snack.showSnackbar(err, actionLabel = signInLabel)
        } else {
            snack.showSnackbar(err)
        }
        vm.clearSyncError()
        if (result == SnackbarResult.ActionPerformed) onSignIn()
    }

    shareLog?.let { log ->
        ShareDiveDialog(
            log = log,
            displayTitle = vm.displayTitle(log),
            measurementMetric = measurementMetric,
            onDismiss = { shareLog = null },
            onShare = { text ->
                vm.shareDiveToFeed(
                    log = log,
                    shareText = text,
                    onSuccess = { shareLog = null },
                    onError = { msg -> scope.launch { snack.showSnackbar(msg) } },
                )
            },
        )
    }

    deleteLog?.let { log ->
        AlertDialog(
            onDismissRequest = { deleteLog = null },
            title = { Text(stringResource(R.string.logbook_delete_dive)) },
            text = { Text(stringResource(R.string.logbook_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    val id = log.id
                    deleteLog = null
                    vm.deleteLog(
                        logId = id,
                        onError = { msg -> scope.launch { snack.showSnackbar(msg) } },
                    )
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteLog = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
}

@Composable
private fun logbookSortLabel(option: LogbookSortOption): String = when (option) {
    LogbookSortOption.NEWEST_FIRST -> stringResource(R.string.logbook_sort_newest_first)
    LogbookSortOption.OLDEST_FIRST -> stringResource(R.string.logbook_sort_oldest_first)
    LogbookSortOption.DEPTH -> stringResource(R.string.logbook_sort_by_depth)
    LogbookSortOption.DURATION -> stringResource(R.string.logbook_sort_by_duration)
    LogbookSortOption.ALPHABET -> stringResource(R.string.logbook_sort_alphabetical)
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

@Composable
private fun StatsCard(stats: LogbookStats, measurementMetric: Boolean, onClick: (() -> Unit)? = null) {
    IosGroupedSection {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(IosDesign.ScreenPadding),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StatCell(stringResource(R.string.logbook_total_dives), "${stats.totalDives}")
            StatCell(stringResource(R.string.logbook_total_time), "${stats.totalBottomTime} min")
            StatCell(
                stringResource(R.string.logbook_max_depth),
                formatDepthMeters(stats.deepestDive, measurementMetric),
            )
        }
    }
}

@Composable
private fun StatCell(title: String, value: String) {
    Column {
        Text(value, fontWeight = FontWeight.Bold)
        Text(title, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LogRow(log: DiveLogDto, title: String, measurementMetric: Boolean, onTap: () -> Unit) {
    IosGroupedListRow(
        title = title,
        subtitle = "${formatDepthMeters(log.maxDepth, measurementMetric)} · ${log.duration} min",
        onClick = onTap,
        showChevron = true,
    )
}

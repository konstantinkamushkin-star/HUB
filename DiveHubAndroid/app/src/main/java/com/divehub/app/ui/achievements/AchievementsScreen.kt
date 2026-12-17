package com.divehub.app.ui.achievements

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.ui.components.DiveHubLogoMark
import com.divehub.app.ui.components.IosErrorState
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground

private val UnlockedTint = Color(0xFF007AFF)
private val LockedTint = Color(0xFF8E8E93)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AchievementsRoute(graph: AppGraph, innerNav: NavController) {
    val app = LocalContext.current.applicationContext as Application
    val vm: AchievementsViewModel = viewModel(factory = AchievementsViewModel.factory(graph, app))
    val state by vm.state.collectAsState()
    val unlocked = state.achievements.count { it.unlocked }
    val total = state.achievements.size.coerceAtLeast(1)
    var selected by remember { mutableStateOf<AchievementUi?>(null) }

    Scaffold(containerColor = iosChromePageBackground()) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.screen_achievements),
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
            when {
                state.loading && state.achievements.isEmpty() -> Box(
                    Modifier.fillMaxSize().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                state.error != null && state.achievements.isEmpty() && !state.loading -> IosErrorState(
                    error = state.error,
                    onRetry = { vm.refresh() },
                    modifier = Modifier.weight(1f),
                )
                else -> PullToRefreshBox(
                    isRefreshing = state.loading && state.achievements.isNotEmpty(),
                    onRefresh = { vm.refresh() },
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                ) {
                    Column(Modifier.fillMaxSize()) {
                        if (state.error != null) {
                            Text(
                                state.error ?: "",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        state.friendsLoadError?.takeIf { it.isNotBlank() }?.let { msg ->
                            Text(
                                msg,
                                color = Color(0xFFCC7A00),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        state.diveLogsLoadError?.takeIf { it.isNotBlank() }?.let { msg ->
                            Text(
                                msg,
                                color = Color(0xFFCC7A00),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        state.serverUnlocksLoadError?.takeIf { it.isNotBlank() }?.let { msg ->
                            Text(
                                msg,
                                color = Color(0xFFCC7A00),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        if (state.serverSyncError != null || state.serverSyncPending) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .background(
                                        Color(0xFFFFF3E0),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .padding(12.dp),
                            ) {
                                Text(
                                    state.serverSyncError
                                        ?: stringResource(R.string.achievements_server_sync_failed),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                TextButton(onClick = { vm.retryServerSync() }) {
                                    Text(stringResource(R.string.achievements_server_sync_retry))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            colors = CardDefaults.cardColors(containerColor = IosDesign.Profile.groupedCard),
                            shape = IosDesign.CardCorner,
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    stringResource(R.string.achievements_progress_format, unlocked, total),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { unlocked.toFloat() / total },
                                    modifier = Modifier.fillMaxWidth().height(8.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                        ) {
                            items(state.achievements, key = { it.id }) { a ->
                                AchievementCell(a) { selected = a }
                            }
                        }
                    }
                }
            }
        }
    }

    selected?.let { a ->
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AchievementIcon(a.iconName, if (a.unlocked) UnlockedTint else LockedTint, 56.dp)
                Spacer(Modifier.height(12.dp))
                Text(a.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(a.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                if (!a.unlocked) {
                    a.progressFraction?.let { frac ->
                        LinearProgressIndicator(
                            progress = { frac.toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    a.progressText?.let {
                        Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                    }
                } else {
                    Text(
                        stringResource(R.string.achievement_status_unlocked),
                        style = MaterialTheme.typography.labelLarge,
                        color = UnlockedTint,
                    )
                }
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = { selected = null }) {
                    Text(stringResource(R.string.common_ok))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun AchievementCell(a: AchievementUi, onClick: () -> Unit) {
    val tint = if (a.unlocked) UnlockedTint else LockedTint
    val bg = if (a.unlocked) {
        UnlockedTint.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.75f)
            .then(
                if (a.unlocked) {
                    Modifier.border(2.dp, UnlockedTint, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AchievementIcon(a.iconName, tint, 28.dp)
            Spacer(Modifier.height(6.dp))
            Text(
                a.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            if (!a.unlocked && !a.progressText.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    a.progressText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
            if (!a.unlocked && a.progressFraction != null) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { a.progressFraction.toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                )
            }
        }
    }
}

@Composable
private fun AchievementIcon(sf: String, tint: Color, size: androidx.compose.ui.unit.Dp) {
    if (achievementUsesBrandMark(sf)) {
        DiveHubLogoMark(
            modifier = Modifier
                .height(size)
                .aspectRatio(1.3f),
            color = tint,
        )
    } else {
        Icon(
            achievementImageVectorForSfName(sf),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.height(size),
        )
    }
}

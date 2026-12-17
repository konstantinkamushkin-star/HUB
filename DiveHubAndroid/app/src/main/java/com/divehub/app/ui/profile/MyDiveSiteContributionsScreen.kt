package com.divehub.app.ui.profile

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ChatRepository
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.remote.dto.DiveSiteContributionMineDto
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyDiveSiteContributionsRoute(graph: AppGraph, innerNav: NavController) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<DiveSiteContributionMineDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var chatBusyId by remember { mutableStateOf<String?>(null) }
    var chatError by remember { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            if (rows.isEmpty()) loading = true else refreshing = true
            error = null
            runCatching { ExploreRepository(graph).listMyDiveSiteContributions() }
                .onSuccess { rows = it }
                .onFailure { error = graph.application.userFacingErrorMessage(it) }
            loading = false
            refreshing = false
        }
    }

    fun openOrRetryChat(row: DiveSiteContributionMineDto) {
        if (chatBusyId != null) return
        scope.launch {
            chatBusyId = row.id
            chatError = null
            runCatching { ChatRepository(graph).openContributionSupport(row.id) }
                .onSuccess { conv ->
                    rows = rows.map {
                        if (it.id == row.id) it.copy(chatConversationId = conv.id) else it
                    }
                    innerNav.navigate(InnerRoutes.conversationDeepLinkOpen(conv.id))
                }
                .onFailure { e ->
                    chatError = context.userFacingErrorMessage(e)
                }
            chatBusyId = null
        }
    }

    LaunchedEffect(Unit) { load() }

    Scaffold(
        containerColor = iosChromePageBackground(),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = stringResource(R.string.screen_my_dive_site_contributions),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                toolbarTrailing = {
                    IconButton(onClick = { load() }) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.common_refresh))
                    }
                },
            )
            chatError?.let { err ->
                Text(
                    err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { load() },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
            when {
                loading && rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                error != null && rows.isEmpty() -> Column(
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    items(rows, key = { it.id }) { row ->
                        ContributionCard(
                            row = row,
                            chatBusy = chatBusyId == row.id,
                            onOpenChat = { openOrRetryChat(row) },
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun ContributionCard(
    row: DiveSiteContributionMineDto,
    chatBusy: Boolean,
    onOpenChat: () -> Unit,
) {
    val missingChat = row.chatConversationId.isNullOrBlank()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = IosDesign.Profile.groupedCard),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = IosDesign.CardCorner,
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    contributionTypeLabel(row.contributionType),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    contributionStatusLabel(row.status),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            row.diveSiteName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.feed_dive_site_name, name),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            row.message?.takeIf { it.isNotBlank() }?.let { msg ->
                Spacer(Modifier.height(4.dp))
                Text(msg, style = MaterialTheme.typography.bodyMedium)
            }
            row.rejectionReason?.takeIf { it.isNotBlank() }?.let { r ->
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.contribution_row_rejection, r),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            row.createdAt?.takeIf { it.isNotBlank() }?.let { t ->
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text(t, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (missingChat) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.contribution_chat_missing_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = onOpenChat,
                enabled = !chatBusy,
                contentPadding = PaddingValues(0.dp),
            ) {
                if (chatBusy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    stringResource(
                        if (missingChat) {
                            R.string.contribution_retry_support_chat
                        } else {
                            R.string.contribution_open_support_chat
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun contributionTypeLabel(raw: String): String = when (raw.lowercase(Locale.ROOT)) {
    "correction" -> stringResource(R.string.contribution_type_correction)
    "new_site" -> stringResource(R.string.contribution_type_new_site)
    else -> raw
}

@Composable
private fun contributionStatusLabel(raw: String): String = when (raw.lowercase(Locale.ROOT)) {
    "pending" -> stringResource(R.string.contribution_status_pending)
    "approved" -> stringResource(R.string.contribution_status_approved)
    "rejected" -> stringResource(R.string.contribution_status_rejected)
    else -> raw
}

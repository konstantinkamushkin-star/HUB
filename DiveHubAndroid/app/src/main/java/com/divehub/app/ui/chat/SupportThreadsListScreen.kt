package com.divehub.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ChatRepository
import com.divehub.app.data.remote.dto.ChatConversationDto
import com.divehub.app.ui.components.IosErrorState
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.userFacingErrorMessage

/**
 * iOS `SupportThreadsListView` — list of `APP_SUPPORT_TOPIC` threads opened from the chat hub row.
 */
@Composable
fun SupportThreadsListRoute(
    graph: AppGraph,
    innerNav: NavController,
) {
    val ctx = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var threads by remember { mutableStateOf<List<ChatConversationDto>>(emptyList()) }
    var selected by remember { mutableStateOf<ChatConversationDto?>(null) }
    var reloadToken by remember { mutableStateOf(0) }

    LaunchedEffect(reloadToken) {
        loading = true
        error = null
        runCatching { ChatRepository(graph).conversations() }
            .onSuccess { all ->
                threads = all
                    .filter { isAppSupportThread(it) }
                    .sortedByDescending { it.updatedAt.orEmpty() }
                loading = false
            }
            .onFailure { e ->
                error = ctx.userFacingErrorMessage(e)
                loading = false
            }
    }

    val open = selected
    if (open != null) {
        OpenedConversationScreen(
            graph = graph,
            conversation = open,
            onBack = {
                selected = null
                reloadToken += 1
            },
        )
        return
    }

    Scaffold(containerColor = iosChromePageBackground()) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            IosPushRouteHeader(
                title = stringResource(R.string.support_topics_nav_title),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )
            when {
                loading -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                error != null -> IosErrorState(
                    error = error,
                    onRetry = { reloadToken += 1 },
                    modifier = Modifier.fillMaxSize(),
                )
                threads.isEmpty() -> Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.chat_no_chats_yet),
                        style = MaterialTheme.typography.titleMedium,
                        color = iosSecondaryMutedTextColor(),
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = IosDesign.ScreenPadding,
                        vertical = 8.dp,
                    ),
                ) {
                    item {
                        IosGroupedSection {
                            threads.forEachIndexed { index, conv ->
                                if (index > 0) IosGroupedDivider()
                                SupportTopicRow(
                                    conversation = conv,
                                    onClick = { selected = conv },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportTopicRow(
    conversation: ChatConversationDto,
    onClick: () -> Unit,
) {
    val emptyPreview = stringResource(R.string.support_topic_empty_preview)
    val title = supportTopicPreviewTitle(conversation, emptyPreview)
    val lastTime = formatMessageTime(conversation.lastMessage?.createdAt)
    val subtitle = conversation.lastMessage?.content.orEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(IosDesign.Explore.filterActiveFill.copy(alpha = 0.3f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.Chat,
                contentDescription = null,
                tint = IosDesign.Explore.filterActiveBlue,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (lastTime.isNotBlank()) {
                Text(
                    lastTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = iosSecondaryMutedTextColor(),
                )
            }
            if (conversation.unreadCount > 0) {
                Spacer(Modifier.height(4.dp))
                UnreadBadge(count = conversation.unreadCount)
            }
        }
    }
}

@Composable
internal fun SupportHubRow(
    threads: List<ChatConversationDto>,
    onClick: () -> Unit,
) {
    val latest = supportHubLatest(threads)
    val totalUnread = supportHubTotalUnread(threads)
    val lastTime = formatMessageTime(latest?.lastMessage?.createdAt)
    val subtitle = latest?.lastMessage?.content.orEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(IosDesign.Explore.filterActiveFill.copy(alpha = 0.3f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Headset,
                contentDescription = null,
                tint = IosDesign.Explore.filterActiveBlue,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.support_inbox_hub_title),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = iosSecondaryMutedTextColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (lastTime.isNotBlank()) {
                Text(
                    lastTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = iosSecondaryMutedTextColor(),
                )
            }
            if (totalUnread > 0) {
                Spacer(Modifier.height(4.dp))
                UnreadBadge(count = totalUnread)
            }
        }
    }
}

@Composable
private fun UnreadBadge(count: Int) {
    val label = if (count > 99) "99+" else "$count"
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(IosDesign.Explore.filterActiveFill)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

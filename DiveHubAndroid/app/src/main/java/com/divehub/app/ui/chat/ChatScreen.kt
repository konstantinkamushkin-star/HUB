package com.divehub.app.ui.chat

import java.io.File
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.AddPhotoAlternate
import com.divehub.app.ui.util.fileProviderImageUri
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
import android.content.pm.PackageManager
import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.remote.dto.ChatConversationDto
import com.divehub.app.data.remote.dto.ChatMessageDto
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.ui.components.DiveHubUserAvatar
import com.divehub.app.ui.components.IosErrorState
import com.divehub.app.ui.components.IosGroupedDivider
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosInlineErrorText
import com.divehub.app.ui.components.IosLargeTitle
import com.divehub.app.ui.components.IosSegmentedControl
import com.divehub.app.ui.main.diveHubIosScrollTabBarBottomInset
import com.divehub.app.ui.main.diveHubTabBarContentPadding
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.notifications.NotificationsTabEmbed
import com.divehub.app.ui.social.SocialUiState
import com.divehub.app.ui.social.SocialViewModel
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.LocalDiveHubDarkTheme
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import kotlinx.coroutines.launch


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoute(
    graph: AppGraph,
    innerNav: NavController? = null,
    openFriendId: String? = null,
    onOpenFriendConsumed: () -> Unit = {},
    onHideTabBarChange: (Boolean) -> Unit = {},
) {
    val vm: ChatViewModel = viewModel(factory = ChatViewModel.factory(graph))
    val state by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    var showNewChat by remember { mutableStateOf(false) }
    var chatSubTab by remember { mutableIntStateOf(0) }
    val socialVm: SocialViewModel = viewModel(factory = SocialViewModel.factory(graph))
    val socialState by socialVm.state.collectAsState()
    var apiRoot by remember { mutableStateOf("") }

    // iOS push: conversation detail covers the tab bar.
    LaunchedEffect(state.selectedConversation?.id) {
        onHideTabBarChange(state.selectedConversation != null)
    }
    DisposableEffect(Unit) {
        onDispose { onHideTabBarChange(false) }
    }

    LaunchedEffect(Unit) {
        apiRoot = graph.tokenStore.getRootBaseUrl()
    }

    // Re-enter list after SupportThreads / other InnerRoutes — refresh hub unread counts.
    LaunchedEffect(state.selectedConversation?.id) {
        if (state.selectedConversation == null) {
            vm.refreshConversations()
        }
    }

    LaunchedEffect(showNewChat) {
        if (showNewChat) socialVm.refresh()
    }

    LaunchedEffect(state.openConversationError) {
        val msg = state.openConversationError ?: return@LaunchedEffect
        snack.showSnackbar(msg)
        vm.clearOpenConversationError()
    }

    LaunchedEffect(Unit) {
        fun applyPending() {
            val json = graph.consumePendingChatConversationJson() ?: return
            runCatching { graph.gson.fromJson(json, ChatConversationDto::class.java) }
                .getOrNull()
                ?.let { vm.selectConversation(it) }
        }
        applyPending()
        graph.pendingChatReady.collect { applyPending() }
    }

    if (!openFriendId.isNullOrBlank()) {
        androidx.compose.runtime.LaunchedEffect(openFriendId) {
            vm.openOrCreateConversation(openFriendId)
            onOpenFriendConsumed()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(iosChromePageBackground()),
    ) {
        if (showNewChat) {
            ModalBottomSheet(onDismissRequest = { showNewChat = false }) {
                NewChatWithFriendsSheet(
                    state = socialState,
                    onFriendClick = { friend ->
                        vm.openOrCreateConversation(friend.id)
                        showNewChat = false
                    },
                )
            }
        }

        val selected = state.selectedConversation
        if (selected == null) {
            Column(Modifier.fillMaxSize()) {
                IosLargeTitle(
                    title = stringResource(R.string.nav_chat),
                    trailing = {
                        IconButton(onClick = { showNewChat = true }) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = stringResource(R.string.chat_new_message),
                                tint = IosDesign.Explore.filterActiveBlue,
                            )
                        }
                    },
                )
                IosSegmentedControl(
                    segments = listOf(
                        stringResource(R.string.nav_chat),
                        stringResource(R.string.chat_subtab_notifications),
                    ),
                    selectedIndex = chatSubTab,
                    onSelect = { chatSubTab = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = IosDesign.ScreenPadding)
                        .padding(vertical = 8.dp),
                )
                when (chatSubTab) {
                    0 -> when {
                        state.loading -> Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }
                        state.error != null -> IosErrorState(
                            error = state.error,
                            onRetry = vm::refreshConversations,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                        else -> ChatList(
                            conversations = state.conversations,
                            apiRoot = apiRoot,
                            onOpen = vm::selectConversation,
                            onOpenSupportHub = {
                                innerNav?.navigate(InnerRoutes.SupportThreads)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                    1 -> NotificationsTabEmbed(
                        graph = graph,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
            }
        } else {
            // Full-screen detail — tab bar already hidden via onHideTabBarChange.
            // Avoid Dialog: separate window breaks IME insets (black gap / missing composer).
            key(selected.id) {
                ChatDetail(
                    title = selected.peerDisplayName ?: stringResource(R.string.chat_title_fallback),
                    meId = state.meId,
                    apiRoot = apiRoot,
                    peerAvatarUrl = selected.peerAvatarUrl,
                    messages = state.messages,
                    loadingMessages = state.loadingMessages,
                    loadingOlder = state.loadingOlder,
                    hasMore = state.hasMore,
                    detailError = state.detailError,
                    sendingMedia = state.sendingMedia,
                    canSendMessages = selected.canSendMessages,
                    onBack = vm::backToList,
                    onSend = vm::send,
                    onPickedImageOrVideo = { uri, caption -> vm.sendImageOrVideo(uri, caption) },
                    onPickedVoiceFile = vm::sendVoiceFile,
                    onLoadOlder = vm::loadOlder,
                    onRetry = vm::retryFailedMessage,
                    onReloadMessages = { vm.loadMessages(selected.id, reset = true) },
                )
            }
        }

        SnackbarHost(
            snack,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = diveHubIosScrollTabBarBottomInset() + 8.dp),
        )
    }
}

@Composable
private fun ChatList(
    conversations: List<ChatConversationDto>,
    apiRoot: String,
    onOpen: (ChatConversationDto) -> Unit,
    onOpenSupportHub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(conversations) { buildChatListRows(conversations) }
    if (rows.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(R.string.chat_no_chats_yet), style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = diveHubTabBarContentPadding(extra = 6.dp),
    ) {
        item {
            IosGroupedSection {
                rows.forEachIndexed { index, row ->
                    if (index > 0) IosGroupedDivider()
                    when (row) {
                        is ChatListRow.SupportHub -> SupportHubRow(
                            threads = row.threads,
                            onClick = onOpenSupportHub,
                        )
                        is ChatListRow.Direct -> {
                            val conv = row.conversation
                            val lastTime = formatMessageTime(conv.lastMessage?.createdAt)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpen(conv) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DiveHubUserAvatar(
                                    avatarUrl = conv.peerAvatarUrl,
                                    apiRoot = apiRoot,
                                    size = 48.dp,
                                )
                                Spacer(Modifier.size(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        conv.peerDisplayName
                                            ?: stringResource(R.string.chat_conversation_fallback),
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val subtitle = conv.lastMessage?.content.orEmpty()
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
                                    if (conv.unreadCount > 0) {
                                        Spacer(Modifier.height(4.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(IosDesign.Explore.filterActiveFill)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                "${conv.unreadCount}",
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatDetail(
    title: String,
    meId: String?,
    apiRoot: String,
    peerAvatarUrl: String?,
    messages: List<ChatMessageDto>,
    loadingMessages: Boolean,
    loadingOlder: Boolean,
    hasMore: Boolean,
    detailError: String?,
    sendingMedia: Boolean,
    canSendMessages: Boolean = true,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onPickedImageOrVideo: (Uri, caption: String) -> Unit,
    onPickedVoiceFile: (Uri) -> Unit,
    onLoadOlder: () -> Unit,
    onRetry: (String) -> Unit,
    onReloadMessages: () -> Unit,
) {
    val composerEnabled = canSendMessages && !sendingMedia
    var input by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val dark = LocalDiveHubDarkTheme.current
    val listState = rememberLazyListState()
    var showJumpToLatest by remember { mutableStateOf(false) }
    var didInitialScroll by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    val voice = remember { ChatVoiceRecorder(ctx) }
    DisposableEffect(Unit) { onDispose { voice.cancel() } }
    var audioGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val requestAudio = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { g -> audioGranted = g }
    val pickVisual = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { u: Uri? ->
        u?.let {
            val caption = input.trim()
            input = ""
            onPickedImageOrVideo(it, caption)
        }
    }
    var chatCameraTarget: Uri? by remember { mutableStateOf(null) }
    val takeChatPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        if (success) {
            chatCameraTarget?.let {
                val caption = input.trim()
                input = ""
                onPickedImageOrVideo(it, caption)
            }
        }
    }
    val lastMessageId = messages.lastOrNull()?.id

    val incomingBubbleBg = if (dark) IosDesign.DarkChrome.groupedSurface else IosDesign.Chat.bubbleIncoming
    val incomingText = if (dark) Color.White else IosDesign.Explore.labelPrimary
    val secondaryLabel = if (dark) IosDesign.DarkChrome.secondaryLabel else IosDesign.Profile.secondaryLabel
    val pageBg = iosChromePageBackground()
    val composerBg = if (dark) IosDesign.DarkChrome.pageBackground else MaterialTheme.colorScheme.surface
    val inputBg = if (dark) Color(0xFF3A3A3C) else IosDesign.Explore.searchFill
    val inputText = if (dark) Color.White else IosDesign.Explore.labelPrimary
    val placeholderColor = if (dark) Color(0xFF8E8E93) else secondaryLabel
    val actionTint = if (dark) IosDesign.DarkChrome.systemBlue else IosDesign.Profile.linkBlue
    val placeholder = stringResource(R.string.chat_message_label)

    LaunchedEffect(loadingMessages, messages.size) {
        if (!didInitialScroll && !loadingMessages && messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
            didInitialScroll = true
            showJumpToLatest = false
        }
    }

    LaunchedEffect(lastMessageId, loadingOlder) {
        if (!didInitialScroll) return@LaunchedEffect
        if (!loadingOlder && messages.isNotEmpty()) {
            val nearBottom = (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= (messages.lastIndex - 2)
            if (nearBottom) {
                listState.animateScrollToItem(messages.lastIndex)
                showJumpToLatest = false
            } else {
                showJumpToLatest = true
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(pageBg)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.chat_back),
                    tint = iosLabelPrimaryColor(),
                )
            }
            DiveHubUserAvatar(
                avatarUrl = peerAvatarUrl,
                apiRoot = apiRoot,
                size = 32.dp,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = iosLabelPrimaryColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                loadingMessages && messages.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                !detailError.isNullOrBlank() && messages.isEmpty() -> {
                    IosErrorState(
                        error = detailError,
                        onRetry = onReloadMessages,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                messages.isEmpty() -> {
                    Box(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(R.string.chat_no_messages_yet),
                            style = MaterialTheme.typography.bodyMedium,
                            color = iosSecondaryMutedTextColor(),
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = IosDesign.ScreenPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
                    ) {
                        if (!detailError.isNullOrBlank()) {
                            item {
                                IosInlineErrorText(
                                    error = detailError,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            }
                        }
                        if (hasMore) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    TextButton(onClick = onLoadOlder, enabled = !loadingOlder) {
                                        Text(
                                            if (loadingOlder) stringResource(R.string.chat_loading)
                                            else stringResource(R.string.chat_load_older),
                                        )
                                    }
                                }
                            }
                        }
                        itemsIndexed(messages, key = { _, it -> it.id }) { index, msg ->
                            val isMine = msg.senderId == meId
                            val prev = messages.getOrNull(index - 1)
                            val showName = prev?.senderId != msg.senderId
                            val prevDateLabel = prev?.createdAt?.let {
                                formatMessageDateLabel(
                                    createdAt = it,
                                    todayLabel = stringResource(R.string.chat_today),
                                    yesterdayLabel = stringResource(R.string.chat_yesterday),
                                )
                            }
                            val currentDateLabel = msg.createdAt?.let {
                                formatMessageDateLabel(
                                    createdAt = it,
                                    todayLabel = stringResource(R.string.chat_today),
                                    yesterdayLabel = stringResource(R.string.chat_yesterday),
                                )
                            }
                            if (!currentDateLabel.isNullOrBlank() && currentDateLabel != prevDateLabel) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        currentDateLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                if (!isMine) {
                                    DiveHubUserAvatar(
                                        avatarUrl = msg.senderAvatarUrl ?: peerAvatarUrl,
                                        apiRoot = apiRoot,
                                        size = 32.dp,
                                    )
                                    Spacer(Modifier.size(6.dp))
                                }
                                Column(
                                    modifier = Modifier
                                        .widthIn(max = IosDesign.BubbleMaxWidth)
                                        .clip(IosDesign.BubbleCorner)
                                        .background(
                                            if (isMine) IosDesign.Chat.bubbleOutgoing else incomingBubbleBg,
                                        )
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    if (showName && !isMine) {
                                        Text(
                                            msg.senderName ?: stringResource(R.string.chat_user_fallback),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = secondaryLabel,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                    }
                                    ChatMessageBody(
                                        msg = msg,
                                        isMine = isMine,
                                        apiRoot = apiRoot,
                                        incomingTextColor = incomingText,
                                    )
                                    val timeText = formatMessageTime(msg.createdAt)
                                    if (timeText.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            timeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isMine) Color.White.copy(alpha = 0.7f) else secondaryLabel,
                                        )
                                    }
                                    if (msg.localSending || msg.localFailed) {
                                        if (msg.localSending) {
                                            Text(
                                                stringResource(R.string.chat_sending),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isMine) Color.White.copy(alpha = 0.7f) else secondaryLabel,
                                            )
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    stringResource(R.string.chat_failed),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                                TextButton(onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onRetry(msg.id)
                                                }) {
                                                    Text(stringResource(R.string.chat_retry))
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

            if (showJumpToLatest && messages.isNotEmpty()) {
                IconButton(
                    onClick = {
                        showJumpToLatest = false
                        scope.launch { listState.animateScrollToItem(messages.lastIndex) }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(IosDesign.Explore.filterActiveFill),
                ) {
                    Icon(
                        Icons.Default.ArrowDownward,
                        contentDescription = stringResource(R.string.chat_scroll_to_latest),
                        tint = Color.White,
                    )
                }
            }
            if (sendingMedia || (loadingMessages && messages.isNotEmpty())) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(),
                )
            }
        }

        if (showAttachSheet) {
            ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = {
                            showAttachSheet = false
                            pickVisual.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !sendingMedia,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, tint = actionTint)
                        Spacer(Modifier.size(10.dp))
                        Text(
                            stringResource(R.string.photo_choose_gallery),
                            color = actionTint,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(
                        onClick = {
                            showAttachSheet = false
                            val f = File(ctx.cacheDir, "chat_cap_${System.currentTimeMillis()}.jpg")
                            f.parentFile?.mkdirs()
                            val u = fileProviderImageUri(ctx, f)
                            chatCameraTarget = u
                            runCatching { takeChatPhoto.launch(u) }
                        },
                        enabled = !sendingMedia,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = actionTint)
                        Spacer(Modifier.size(10.dp))
                        Text(
                            stringResource(R.string.photo_choose_camera),
                            color = actionTint,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (!canSendMessages) {
            Text(
                stringResource(R.string.chat_buddy_closed_readonly),
                style = MaterialTheme.typography.bodySmall,
                color = iosSecondaryMutedTextColor(),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(composerBg)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        } else {
            // Pinned composer: [attach] [field] [mic|send] — icons vertically centered.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(composerBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        onClick = { if (composerEnabled) showAttachSheet = true },
                        enabled = composerEnabled,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Filled.PhotoCamera,
                            contentDescription = stringResource(R.string.chat_attach_media),
                            tint = actionTint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp, max = 120.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(inputBg)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = composerEnabled,
                        textStyle = TextStyle(
                            color = inputText,
                            fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                        ),
                        cursorBrush = SolidColor(actionTint),
                        maxLines = 4,
                        decorationBox = { inner ->
                            if (input.isEmpty()) {
                                Text(
                                    if (isRecording) "Recording…" else placeholder,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = placeholderColor,
                                )
                            }
                            inner()
                        },
                    )
                }
                Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (input.isBlank()) {
                        IconButton(
                            onClick = {
                                if (isRecording) {
                                    isRecording = false
                                    val uri = voice.stopAndReset()
                                    if (uri != null) onPickedVoiceFile(uri)
                                } else if (audioGranted) {
                                    isRecording = voice.start()
                                } else {
                                    requestAudio.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = composerEnabled,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                if (isRecording) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = stringResource(R.string.chat_record_voice),
                                tint = if (isRecording) IosDesign.destructiveRed else actionTint,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(actionTint)
                                .clickable(enabled = composerEnabled && input.isNotBlank()) {
                                    onSend(input)
                                    input = ""
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.chat_send),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }

}


@Composable
private fun NewChatWithFriendsSheet(
    state: SocialUiState,
    onFriendClick: (UserDto) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            stringResource(R.string.chat_new_message_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        when {
            state.loading -> Box(
                Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            state.error != null -> IosInlineErrorText(
                error = state.error,
                modifier = Modifier.padding(vertical = 16.dp),
            )
            state.friends.isEmpty() -> Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.chat_new_message_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(R.string.chat_new_message_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(state.friends, key = { it.id }) { friend ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onFriendClick(friend) }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                friend.displayName().take(1).uppercase(),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(friend.displayName(), style = MaterialTheme.typography.titleMedium)
                            friend.role?.let { r ->
                                Text(r, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

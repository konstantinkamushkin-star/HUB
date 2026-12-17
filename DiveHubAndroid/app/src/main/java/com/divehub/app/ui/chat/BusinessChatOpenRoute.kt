package com.divehub.app.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.ChatRepository
import com.divehub.app.data.remote.dto.ChatConversationDto
import com.divehub.app.util.userFacingErrorMessage

/**
 * iOS `BusinessChatLaunchView`: open or create chat with dive center / shop, then show
 * conversation detail **in place** (do not hand off to the Messages tab — that race left
 * My bookings / confirmation covering the shell).
 */
@Composable
fun BusinessChatOpenRoute(
    graph: AppGraph,
    innerNav: NavController,
    peerType: String,
    peerId: String,
) {
    val ctx = LocalContext.current
    var conversation by remember { mutableStateOf<ChatConversationDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(peerType, peerId) {
        if (conversation != null) return@LaunchedEffect
        val type = peerType.trim()
        val id = peerId.trim()
        if (type.isEmpty() || id.isEmpty()) {
            error = ctx.getString(R.string.chat_error_generic)
            return@LaunchedEffect
        }
        runCatching {
            ChatRepository(graph).openConversation(peerId = id, peerType = type)
        }.onSuccess { conversation = it }
            .onFailure { e ->
                error = AuthRepository(graph).parseErrorMessage(e)
                    .ifBlank { ctx.userFacingErrorMessage(e) }
            }
    }

    when {
        conversation != null -> OpenedConversationScreen(
            graph = graph,
            conversation = conversation!!,
            onBack = { innerNav.popBackStack() },
        )
        error != null -> Box(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    error!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { innerNav.popBackStack() }) {
                    Text(stringResource(R.string.common_close))
                }
            }
        }
        else -> Box(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.business_chat_opening),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Shared host: trip group chat open + business chat open. */
@Composable
internal fun OpenedConversationScreen(
    graph: AppGraph,
    conversation: ChatConversationDto,
    onBack: () -> Unit,
) {
    val vm: ChatViewModel = viewModel(
        key = "opened_chat_${conversation.id}",
        factory = ChatViewModel.factory(graph),
    )
    val state by vm.state.collectAsState()
    var apiRoot by remember { mutableStateOf("") }

    LaunchedEffect(conversation.id) {
        apiRoot = graph.tokenStore.getRootBaseUrl()
        vm.selectConversation(conversation)
    }

    ChatDetailPanel(
        title = conversation.peerDisplayName
            ?: conversation.title
            ?: stringResource(R.string.chat_title_fallback),
        meId = state.meId,
        meAvatarUrl = null,
        apiRoot = apiRoot,
        messages = state.messages,
        loadingMessages = state.loadingMessages,
        loadingOlder = state.loadingOlder,
        hasMore = state.hasMore,
        detailError = state.detailError,
        sendingMedia = state.sendingMedia,
        canSendMessages = conversation.canSendMessages,
        onBack = onBack,
        onSend = vm::send,
        onPickedImageOrVideo = { uri -> vm.sendImageOrVideo(uri, "") },
        onPickedVoiceFile = vm::sendVoiceFile,
        onLoadOlder = vm::loadOlder,
        onRetry = vm::retryFailedMessage,
        onReloadMessages = { vm.loadMessages(conversation.id, reset = true) },
    )
}

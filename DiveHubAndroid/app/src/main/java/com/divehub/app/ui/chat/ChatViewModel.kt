package com.divehub.app.ui.chat

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ChatRepository
import com.divehub.app.data.remote.dto.ChatAttachmentDto
import com.divehub.app.data.remote.dto.ChatConversationDto
import com.divehub.app.data.remote.dto.ChatMessageDto
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

data class ChatUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val openConversationError: String? = null,
    val conversations: List<ChatConversationDto> = emptyList(),
    val selectedConversation: ChatConversationDto? = null,
    val messages: List<ChatMessageDto> = emptyList(),
    val loadingMessages: Boolean = false,
    val loadingOlder: Boolean = false,
    val hasMore: Boolean = false,
    val nextBefore: String? = null,
    val detailError: String? = null,
    val meId: String? = null,
    val sendingMedia: Boolean = false,
)

class ChatViewModel(
    private val repo: ChatRepository,
    private val appContext: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()
    private var pollJob: Job? = null
    private var messagesLoadJob: Job? = null

    private fun face(e: Throwable): String = appContext.userFacingErrorMessage(e)

    private fun stillSelected(conversationId: String): Boolean =
        _state.value.selectedConversation?.id == conversationId

    init {
        refreshConversations()
        viewModelScope.launch {
            _state.value = _state.value.copy(meId = repo.currentUser()?.id)
        }
    }

    fun refreshConversations() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching { repo.conversations() }
                .onSuccess { _state.value = _state.value.copy(loading = false, conversations = it) }
                .onFailure { e -> _state.value = _state.value.copy(loading = false, error = face(e)) }
        }
    }

    fun clearOpenConversationError() {
        _state.value = _state.value.copy(openConversationError = null)
    }

    fun openOrCreateConversation(friendId: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(openConversationError = null)
            runCatching { repo.openConversation(friendId, peerType = "user") }
                .onSuccess { conv ->
                    _state.value = _state.value.copy(selectedConversation = conv, openConversationError = null)
                    loadMessages(conv.id, reset = true)
                    startPolling(conv.id)
                    refreshConversations()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(openConversationError = face(e))
                }
        }
    }

    fun selectConversation(conversation: ChatConversationDto) {
        messagesLoadJob?.cancel()
        _state.value = _state.value.copy(
            selectedConversation = conversation,
            messages = emptyList(),
            detailError = null,
            hasMore = false,
            nextBefore = null,
        )
        loadMessages(conversation.id, reset = true)
        startPolling(conversation.id)
    }

    fun backToList() {
        stopPolling()
        messagesLoadJob?.cancel()
        _state.value = _state.value.copy(
            selectedConversation = null,
            messages = emptyList(),
            detailError = null,
            hasMore = false,
            nextBefore = null,
        )
        refreshConversations()
    }

    fun loadMessages(conversationId: String, reset: Boolean = false) {
        messagesLoadJob?.cancel()
        messagesLoadJob = viewModelScope.launch {
            if (reset) {
                _state.value = _state.value.copy(loadingMessages = true, detailError = null)
            }
            runCatching { repo.messagesPage(conversationId = conversationId) }
                .onSuccess { page ->
                    if (!stillSelected(conversationId)) return@onSuccess
                    val pendingLocal = if (reset) {
                        _state.value.messages.filter {
                            it.id.startsWith("local-") && (it.localSending || it.localFailed)
                        }
                    } else {
                        emptyList()
                    }
                    _state.value = _state.value.copy(
                        loadingMessages = false,
                        messages = (page.messages + pendingLocal)
                            .distinctBy { it.id }
                            .sortedBy { it.createdAt ?: "" },
                        hasMore = page.hasMore,
                        nextBefore = page.nextBefore,
                        detailError = null,
                    )
                }
                .onFailure { e ->
                    if (!stillSelected(conversationId)) return@onFailure
                    _state.value = _state.value.copy(
                        loadingMessages = false,
                        detailError = face(e),
                    )
                }
        }
    }

    fun loadOlder() {
        val conv = _state.value.selectedConversation ?: return
        val before = _state.value.nextBefore ?: return
        if (_state.value.loadingOlder) return
        val conversationId = conv.id
        viewModelScope.launch {
            _state.value = _state.value.copy(loadingOlder = true)
            runCatching { repo.messagesPage(conversationId = conversationId, before = before) }
                .onSuccess { page ->
                    if (!stillSelected(conversationId)) return@onSuccess
                    val merged = (page.messages + _state.value.messages).distinctBy { it.id }
                    _state.value = _state.value.copy(
                        loadingOlder = false,
                        messages = merged,
                        hasMore = page.hasMore,
                        nextBefore = page.nextBefore,
                    )
                }
                .onFailure { e ->
                    if (!stillSelected(conversationId)) return@onFailure
                    _state.value = _state.value.copy(
                        loadingOlder = false,
                        detailError = face(e),
                    )
                }
        }
    }

    fun send(text: String) {
        val conv = _state.value.selectedConversation ?: return
        val msg = text.trim()
        if (msg.isEmpty()) return
        val localId = "local-${System.currentTimeMillis()}"
        val optimistic = ChatMessageDto(
            id = localId,
            conversationId = conv.id,
            senderType = "user",
            senderId = _state.value.meId,
            senderName = appContext.getString(R.string.chat_sender_you),
            content = msg,
            messageType = "text",
            createdAt = Instant.now().toString(),
            localSending = true,
            localFailed = false,
        )
        _state.value = _state.value.copy(messages = _state.value.messages + optimistic)
        viewModelScope.launch {
            runCatching { repo.sendText(conv.id, msg) }
                .onSuccess { serverMsg ->
                    _state.value = _state.value.copy(
                        messages = _state.value.messages
                            .filterNot { it.id == localId }
                            .plus(serverMsg)
                            .distinctBy { it.id }
                            .sortedBy { it.createdAt ?: "" },
                    )
                    loadMessages(conv.id, reset = true)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        messages = _state.value.messages.map {
                            if (it.id == localId) it.copy(localSending = false, localFailed = true) else it
                        },
                        detailError = face(e),
                    )
                }
        }
    }

    fun sendImageOrVideo(uri: Uri, caption: String = "") {
        val conv = _state.value.selectedConversation ?: return
        if (_state.value.sendingMedia) return
        val mime = appContext.contentResolver.getType(uri)?.lowercase().orEmpty()
        if (mime.startsWith("video/")) {
            _state.value = _state.value.copy(detailError = appContext.getString(R.string.chat_video_unsupported))
            return
        }
        val captionText = caption.trim()
        val localId = "local-photo-${System.currentTimeMillis()}"
        val optimistic = ChatMessageDto(
            id = localId,
            conversationId = conv.id,
            senderType = "user",
            senderId = _state.value.meId,
            senderName = appContext.getString(R.string.chat_sender_you),
            content = captionText.ifEmpty { " " },
            messageType = "photo",
            attachments = listOf(ChatAttachmentDto(url = uri.toString(), type = "photo")),
            createdAt = Instant.now().toString(),
            localSending = true,
            localFailed = false,
        )
        _state.value = _state.value.copy(
            sendingMedia = true,
            messages = _state.value.messages + optimistic,
            detailError = null,
        )
        viewModelScope.launch {
            runCatching {
                val uploaded = repo.uploadMedia(appContext, uri, conversationId = conv.id)
                repo.sendPhoto(conv.id, uploaded, caption = captionText)
            }.onSuccess { serverMsg ->
                _state.value = _state.value.copy(
                    sendingMedia = false,
                    messages = _state.value.messages
                        .filterNot { it.id == localId }
                        .plus(serverMsg)
                        .distinctBy { it.id }
                        .sortedBy { it.createdAt ?: "" },
                )
                loadMessages(conv.id, reset = true)
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    sendingMedia = false,
                    messages = _state.value.messages.map {
                        if (it.id == localId) it.copy(localSending = false, localFailed = true) else it
                    },
                    detailError = face(e),
                )
            }
        }
    }

    fun sendVoiceFile(uri: Uri) {
        val conv = _state.value.selectedConversation ?: return
        if (_state.value.sendingMedia) return
        val localId = "local-voice-${System.currentTimeMillis()}"
        val optimistic = ChatMessageDto(
            id = localId,
            conversationId = conv.id,
            senderType = "user",
            senderId = _state.value.meId,
            senderName = appContext.getString(R.string.chat_sender_you),
            content = " ",
            messageType = "voice",
            attachments = listOf(ChatAttachmentDto(url = uri.toString(), type = "voice")),
            createdAt = Instant.now().toString(),
            localSending = true,
            localFailed = false,
        )
        _state.value = _state.value.copy(
            sendingMedia = true,
            messages = _state.value.messages + optimistic,
            detailError = null,
        )
        viewModelScope.launch {
            runCatching {
                val uploaded = repo.uploadMedia(appContext, uri, conversationId = conv.id)
                repo.sendVoice(conv.id, uploaded)
            }.onSuccess { serverMsg ->
                _state.value = _state.value.copy(
                    sendingMedia = false,
                    messages = _state.value.messages
                        .filterNot { it.id == localId }
                        .plus(serverMsg)
                        .distinctBy { it.id }
                        .sortedBy { it.createdAt ?: "" },
                )
                loadMessages(conv.id, reset = true)
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    sendingMedia = false,
                    messages = _state.value.messages.map {
                        if (it.id == localId) it.copy(localSending = false, localFailed = true) else it
                    },
                    detailError = face(e),
                )
            }
        }
    }

    fun retryFailedMessage(messageId: String) {
        val conv = _state.value.selectedConversation ?: return
        val failed = _state.value.messages.firstOrNull { it.id == messageId && it.localFailed } ?: return
        val type = failed.messageType?.trim()?.lowercase().orEmpty()
        val localUri = failed.attachments
            ?.firstOrNull()
            ?.url
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
        when {
            type == "photo" || type == "image" -> {
                if (localUri == null) {
                    _state.value = _state.value.copy(detailError = appContext.getString(R.string.chat_retry_photo_unavailable))
                    return
                }
                // Drop failed optimistic row; sendImageOrVideo recreates it.
                _state.value = _state.value.copy(
                    messages = _state.value.messages.filterNot { it.id == messageId },
                    detailError = null,
                )
                sendImageOrVideo(localUri, caption = failed.content?.trim().orEmpty())
            }
            type == "voice" || type == "audio" -> {
                if (localUri == null) {
                    _state.value = _state.value.copy(detailError = appContext.getString(R.string.chat_retry_voice_unavailable))
                    return
                }
                _state.value = _state.value.copy(
                    messages = _state.value.messages.filterNot { it.id == messageId },
                    detailError = null,
                )
                sendVoiceFile(localUri)
            }
            else -> {
                val text = failed.content?.trim().orEmpty()
                if (text.isEmpty()) return
                _state.value = _state.value.copy(
                    messages = _state.value.messages.map {
                        if (it.id == messageId) it.copy(localFailed = false, localSending = true) else it
                    },
                    detailError = null,
                )
                viewModelScope.launch {
                    runCatching { repo.sendText(conv.id, text) }
                        .onSuccess { serverMsg ->
                            if (!stillSelected(conv.id)) return@onSuccess
                            _state.value = _state.value.copy(
                                messages = _state.value.messages
                                    .filterNot { it.id == messageId }
                                    .plus(serverMsg)
                                    .distinctBy { it.id }
                                    .sortedBy { it.createdAt ?: "" },
                            )
                            loadMessages(conv.id, reset = true)
                        }
                        .onFailure { e ->
                            if (!stillSelected(conv.id)) return@onFailure
                            _state.value = _state.value.copy(
                                messages = _state.value.messages.map {
                                    if (it.id == messageId) it.copy(localFailed = true, localSending = false) else it
                                },
                                detailError = face(e),
                            )
                        }
                }
            }
        }
    }

    private fun startPolling(conversationId: String) {
        stopPolling()
        pollJob = viewModelScope.launch {
            while (true) {
                delay(4000)
                val selectedId = _state.value.selectedConversation?.id ?: break
                if (selectedId != conversationId) break
                runCatching { repo.messagesPage(conversationId = conversationId, limit = 25) }
                    .onSuccess { page ->
                        if (!stillSelected(conversationId)) return@onSuccess
                        val current = _state.value.messages
                        // Keep in-flight / failed optimistic rows; drop completed local-* ghosts.
                        val pendingLocal = current.filter {
                            it.id.startsWith("local-") && (it.localSending || it.localFailed)
                        }
                        // Poll returns only the latest page — union with already-loaded older
                        // history so loadOlder() results are not wiped every 4s.
                        val serverExisting = current.filter { !it.id.startsWith("local-") }
                        val merged = (page.messages + serverExisting + pendingLocal)
                            .distinctBy { it.id }
                            .sortedBy { it.createdAt ?: "" }
                        _state.value = _state.value.copy(messages = merged)
                    }
                runCatching { repo.conversations() }
                    .onSuccess { _state.value = _state.value.copy(conversations = it) }
            }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }

    companion object {
        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(ChatRepository(graph), graph.application) as T
            }
        }
    }
}

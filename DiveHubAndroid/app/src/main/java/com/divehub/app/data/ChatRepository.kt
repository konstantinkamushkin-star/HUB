package com.divehub.app.data

import android.content.Context
import android.net.Uri
import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.ChatAttachmentDto
import com.divehub.app.data.remote.dto.ChatConversationDto
import com.divehub.app.data.remote.dto.ChatMessageDto
import com.divehub.app.data.remote.dto.ChatMessagesPageDto
import com.divehub.app.data.remote.dto.OpenAppSupportTopicRequest
import com.divehub.app.data.remote.dto.OpenContributionSupportChatRequest
import com.divehub.app.data.remote.dto.OpenConversationRequest
import com.divehub.app.data.remote.dto.SendMessageRequest
import com.divehub.app.data.remote.dto.UserDto
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

class ChatRepository(private val graph: AppGraph) {
    suspend fun conversations(): List<ChatConversationDto> = graph.chatApi().conversations()

    suspend fun openConversation(peerId: String, peerType: String = "user"): ChatConversationDto =
        graph.chatApi().openConversation(OpenConversationRequest(peerType = peerType, peerId = peerId))

    suspend fun openUserConversation(userId: String): ChatConversationDto =
        openConversation(peerId = userId, peerType = "user")

    suspend fun openAppSupportTopic(title: String?) =
        graph.chatApi().openAppSupportTopic(
            OpenAppSupportTopicRequest(
                title = title?.takeIf { it.isNotBlank() },
                topicId = null,
            ),
        )

    /** Ensure + open contribution support thread (retry when create-time chat failed). */
    suspend fun openContributionSupport(contributionId: String): ChatConversationDto =
        graph.chatApi().openContributionSupport(
            OpenContributionSupportChatRequest(contributionId = contributionId),
        )

    suspend fun messagesPage(
        conversationId: String,
        before: String? = null,
        limit: Int = 40,
    ): ChatMessagesPageDto = graph.chatApi().messages(conversationId = conversationId, before = before, limit = limit)

    suspend fun sendText(conversationId: String, content: String): ChatMessageDto =
        graph.chatApi().sendMessage(
            SendMessageRequest(
                conversationId = conversationId,
                content = content,
                messageType = "text",
            ),
        )

    suspend fun sendPhoto(conversationId: String, mediaUrl: String, caption: String? = null): ChatMessageDto {
        val text = caption?.trim().orEmpty().ifEmpty { " " }
        return graph.chatApi().sendMessage(
            SendMessageRequest(
                conversationId = conversationId,
                content = text,
                messageType = "photo",
                attachments = listOf(ChatAttachmentDto(url = mediaUrl, type = "photo")),
            ),
        )
    }

    suspend fun sendVoice(conversationId: String, mediaUrl: String): ChatMessageDto =
        graph.chatApi().sendMessage(
            SendMessageRequest(
                conversationId = conversationId,
                content = " ",
                messageType = "voice",
                attachments = listOf(ChatAttachmentDto(url = mediaUrl, type = "voice")),
            ),
        )

    /**
     * Upload chat image/audio/video via `POST media/upload` with
     * `purpose=chat` + `conversationId` so bytes land under `user-media/chat/`
     * immediately (cid+JWT), not flat HMAC-only until sendMessage.
     */
    suspend fun uploadMedia(context: Context, uri: Uri, conversationId: String): String {
        val resolver = context.contentResolver
        val mimeFromResolver = resolver.getType(uri)?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        val extFromUri = path.substringAfterLast('.', missingDelimiterValue = "").lowercase()

        val isAudio = mimeFromResolver.startsWith("audio/") ||
            extFromUri in setOf("m4a", "aac", "mp3", "wav", "ogg") ||
            uri.scheme == "file" && path.endsWith(".m4a", ignoreCase = true)
        val isVideo = mimeFromResolver.startsWith("video/") ||
            extFromUri in setOf("mp4", "mov", "m4v", "3gp")

        val mime = when {
            mimeFromResolver.isNotBlank() -> mimeFromResolver
            isAudio -> "audio/mp4"
            isVideo -> "video/mp4"
            extFromUri == "png" -> "image/png"
            else -> "image/jpeg"
        }
        val ext = when {
            isAudio -> ".m4a"
            isVideo && mime.contains("quicktime") -> ".mov"
            isVideo -> ".mp4"
            mime.contains("png") -> ".png"
            else -> ".jpg"
        }

        // Prefer ContentResolver for all schemes; file:// may have a null path on some Uris.
        val input = resolver.openInputStream(uri)
            ?: uri.path?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).inputStream() }.getOrNull() }
            ?: error("Unable to read file")

        val temp = File.createTempFile("chat_upload_", ext, context.cacheDir)
        try {
            temp.outputStream().use { out -> input.use { it.copyTo(out) } }
            val body = temp.asRequestBody(mime.toMediaType())
            val part = MultipartBody.Part.createFormData("file", temp.name, body)
            val plain = "text/plain".toMediaType()
            val visibility = "private".toRequestBody(plain)
            val purpose = "chat".toRequestBody(plain)
            val cid = conversationId.toRequestBody(plain)
            val res = graph.feedApi().uploadMedia(part, visibility, purpose, cid)
            return res.path ?: res.url ?: error("Upload failed")
        } finally {
            temp.delete()
        }
    }

    suspend fun currentUser(): UserDto? {
        val json = graph.tokenStore.getUserJson() ?: return null
        return try {
            graph.gson.fromJson(json, UserDto::class.java)
        } catch (_: Exception) {
            null
        }
    }
}

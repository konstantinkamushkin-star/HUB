package com.divehub.app.ui.chat

import com.divehub.app.data.remote.dto.ChatConversationDto

/** One row in the main chat list — matches iOS `ChatListRow`. */
sealed class ChatListRow {
    /** All `APP_SUPPORT_TOPIC` threads collapsed into one hub entry. */
    data class SupportHub(val threads: List<ChatConversationDto>) : ChatListRow()

    data class Direct(val conversation: ChatConversationDto) : ChatListRow()
}

fun isAppSupportThread(conversation: ChatConversationDto): Boolean {
    if (conversation.kind == "APP_SUPPORT_TOPIC") return true
    if (!conversation.topicId.isNullOrBlank()) return true
    val normalized = conversation.peerDisplayName
        ?.trim()
        ?.lowercase()
        .orEmpty()
    return normalized == "divehub support"
}

fun buildChatListRows(all: List<ChatConversationDto>): List<ChatListRow> {
    val supportThreads = all
        .filter { isAppSupportThread(it) }
        .sortedByDescending { it.updatedAt.orEmpty() }
    val rest = all.filter { !isAppSupportThread(it) }
    return buildList {
        if (supportThreads.isNotEmpty()) {
            add(ChatListRow.SupportHub(supportThreads))
        }
        rest.forEach { add(ChatListRow.Direct(it)) }
    }
}

/** Preview title for a support topic row (iOS `SupportTopicRow.topicTitle`). */
fun supportTopicPreviewTitle(conversation: ChatConversationDto, emptyFallback: String): String {
    val raw = conversation.lastMessage?.content?.trim().orEmpty()
    if (raw.isNotEmpty()) {
        val first = raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
        if (!first.isNullOrEmpty()) {
            return first.take(120)
        }
    }
    val titled = conversation.title?.trim().orEmpty()
    if (titled.isNotEmpty()) return titled.take(120)
    return emptyFallback
}

fun supportHubLatest(threads: List<ChatConversationDto>): ChatConversationDto? =
    threads.maxByOrNull { it.updatedAt.orEmpty() }

fun supportHubTotalUnread(threads: List<ChatConversationDto>): Int =
    threads.sumOf { it.unreadCount.coerceAtLeast(0) }

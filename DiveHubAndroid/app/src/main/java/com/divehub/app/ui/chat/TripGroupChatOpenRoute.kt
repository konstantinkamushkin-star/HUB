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
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ChatRepository
import com.divehub.app.data.remote.dto.ChatConversationDto
import com.divehub.app.util.userFacingErrorMessage

/** Opens an existing trip group chat and shows it in place (iOS parity). */
@Composable
fun TripGroupChatOpenRoute(
    graph: AppGraph,
    innerNav: NavController,
    conversationId: String,
) {
    val ctx = LocalContext.current
    var conversation by remember { mutableStateOf<ChatConversationDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(conversationId) {
        if (conversation != null) return@LaunchedEffect
        val id = conversationId.trim()
        if (id.isEmpty()) {
            error = ctx.getString(R.string.chat_error_generic)
            return@LaunchedEffect
        }
        runCatching {
            val list = ChatRepository(graph).conversations()
            // Do not fabricate a stub conversation — messages would silent-fail / 404.
            list.find { it.id == id }
                ?: error("trip_group_chat_not_found")
        }.onSuccess { conversation = it }
            .onFailure { e ->
                error = when (e.message) {
                    "trip_group_chat_not_found" -> ctx.getString(R.string.chat_error_generic)
                    else -> ctx.userFacingErrorMessage(e)
                }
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

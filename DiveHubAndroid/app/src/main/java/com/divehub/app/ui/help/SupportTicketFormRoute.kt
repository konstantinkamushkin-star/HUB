package com.divehub.app.ui.help

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.SupportTicketsRepository
import com.divehub.app.ui.components.IosFormTextFieldRow
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.ui.theme.iosChromePageBackground
import kotlinx.coroutines.launch
import com.divehub.app.util.userFacingErrorMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportTicketFormRoute(
    graph: AppGraph,
    innerNav: NavController,
    category: String,
) {
    val ctx = LocalContext.current
    val normalized = category.lowercase().trim()
    val allowed = setOf("feedback", "bug", "other")
    val effectiveCategory = if (normalized in allowed) normalized else "other"

    val screenTitle = when (effectiveCategory) {
        "feedback" -> stringResource(R.string.support_form_feedback_title)
        "bug" -> stringResource(R.string.support_form_bug_title)
        else -> stringResource(R.string.support_form_other_title)
    }

    var subject by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val tickets = remember(graph) { SupportTicketsRepository(graph) }

    if (sent) {
        AlertDialog(
            onDismissRequest = { innerNav.popBackStack() },
            title = { Text(stringResource(R.string.support_ticket_sent)) },
            confirmButton = {
                TextButton(onClick = { innerNav.popBackStack() }) {
                    Text(stringResource(R.string.common_ok))
                }
            },
        )
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = screenTitle,
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
            )
            Box(Modifier.fillMaxSize().weight(1f)) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp),
                ) {
                    IosSectionHeader(stringResource(R.string.support_ticket_message_section))
                    IosGroupedSection {
                        IosFormTextFieldRow(
                            placeholder = stringResource(R.string.support_ticket_subject),
                            value = subject,
                            onValueChange = { subject = it },
                            showDivider = true,
                        )
                        IosFormTextFieldRow(
                            placeholder = stringResource(R.string.support_ticket_body),
                            value = body,
                            onValueChange = { body = it },
                            singleLine = false,
                            minLines = 5,
                            showDivider = false,
                        )
                    }
                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    IosProminentButton(
                        text = stringResource(R.string.support_ticket_send),
                        onClick = {
                            if (loading) return@IosProminentButton
                            if (subject.isBlank() || body.isBlank()) {
                                error = ctx.getString(R.string.support_ticket_fill_required)
                                return@IosProminentButton
                            }
                            scope.launch {
                                loading = true
                                error = null
                                runCatching {
                                    tickets.submit(
                                        subject = subject,
                                        body = body,
                                        category = effectiveCategory,
                                    )
                                }.onSuccess {
                                    sent = true
                                }.onFailure { e ->
                                    error = ctx.userFacingErrorMessage(e)
                                }
                                loading = false
                            }
                        },
                        enabled = !loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                    )
                }
                if (loading) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

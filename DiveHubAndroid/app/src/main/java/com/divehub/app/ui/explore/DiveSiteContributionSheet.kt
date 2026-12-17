package com.divehub.app.ui.explore

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.ExploreRepository
import com.divehub.app.data.FeedRepository
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.IosFormActionRow
import com.divehub.app.ui.components.IosGroupedSection
import com.divehub.app.ui.components.IosSectionHeader
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.launch

sealed class DiveSiteContributionMode {
    data class Correction(val site: ExploreDiveSite) : DiveSiteContributionMode()
    data object NewSite : DiveSiteContributionMode()
}

private const val MAX_CONTRIBUTION_PHOTOS = 10

@Composable
fun DiveSiteContributionSheetContent(
    mode: DiveSiteContributionMode,
    graph: AppGraph,
    onDismiss: () -> Unit,
    onSignIn: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var messageText by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newLat by remember { mutableStateOf("") }
    var newLng by remember { mutableStateOf("") }
    var newDescription by remember { mutableStateOf("") }
    var photoUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var sending by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_CONTRIBUTION_PHOTOS),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val room = (MAX_CONTRIBUTION_PHOTOS - photoUris.size).coerceAtLeast(0)
        if (room == 0) return@rememberLauncherForActivityResult
        photoUris = photoUris + uris.take(room)
    }

    fun parseCoord(raw: String): Double? =
        raw.trim().replace(',', '.').toDoubleOrNull()

    val canSend = when (mode) {
        is DiveSiteContributionMode.Correction ->
            messageText.trim().isNotEmpty() || photoUris.isNotEmpty()
        DiveSiteContributionMode.NewSite -> {
            val lat = parseCoord(newLat)
            val lng = parseCoord(newLng)
            newName.trim().isNotEmpty() && lat != null && lng != null
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            when (mode) {
                is DiveSiteContributionMode.Correction ->
                    stringResource(R.string.dive_site_contribution_report_title)
                DiveSiteContributionMode.NewSite ->
                    stringResource(R.string.dive_site_contribution_suggest_new_title)
            },
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(12.dp))

        when (mode) {
            is DiveSiteContributionMode.Correction -> {
                Text(mode.site.name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = messageText,
                    onValueChange = { messageText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.dive_site_contribution_message_label)) },
                    minLines = 4,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.dive_site_contribution_correction_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DiveSiteContributionMode.NewSite -> {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.dive_site_contribution_site_name)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newLat,
                    onValueChange = { newLat = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.dive_site_contribution_latitude)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newLng,
                    onValueChange = { newLng = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.dive_site_contribution_longitude)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newDescription,
                    onValueChange = { newDescription = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.dive_site_contribution_description)) },
                    minLines = 2,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = messageText,
                    onValueChange = { messageText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.dive_site_contribution_notes_optional)) },
                    minLines = 3,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        IosSectionHeader(stringResource(R.string.dive_site_contribution_photos_section))
        IosGroupedSection {
            IosFormActionRow(
                title = if (photoUris.isEmpty()) {
                    stringResource(R.string.dive_site_contribution_add_photos)
                } else {
                    stringResource(R.string.logbook_add_photos_count, photoUris.size)
                },
                leadingIcon = Icons.Default.Image,
                onClick = {
                    if (photoUris.size >= MAX_CONTRIBUTION_PHOTOS) return@IosFormActionRow
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                showDivider = false,
            )
        }
        Text(
            stringResource(R.string.dive_site_contribution_photos_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )

        errorText?.let { err ->
            Spacer(Modifier.height(8.dp))
            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(16.dp))
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    if (!canSend || sending) return@Button
                    scope.launch {
                        val token = graph.tokenStore.getAccessToken()
                        if (token.isNullOrBlank()) {
                            onSignIn()
                            return@launch
                        }
                        sending = true
                        errorText = null
                        runCatching {
                            val feed = FeedRepository(graph)
                            // Match iOS: contribution drafts are private until admin approve.
                            val uploaded = photoUris.map { uri ->
                                feed.uploadMedia(context, uri, visibility = "private")
                            }
                            val repo = ExploreRepository(graph)
                            when (mode) {
                                is DiveSiteContributionMode.Correction ->
                                    repo.submitDiveSiteCorrection(
                                        diveSiteId = mode.site.id,
                                        message = messageText.trim(),
                                        photoUrls = uploaded,
                                    )
                                DiveSiteContributionMode.NewSite -> {
                                    val lat = parseCoord(newLat)
                                        ?: error(context.getString(R.string.dive_site_contribution_latitude))
                                    val lng = parseCoord(newLng)
                                        ?: error(context.getString(R.string.dive_site_contribution_longitude))
                                    repo.submitNewDiveSite(
                                        name = newName.trim(),
                                        latitude = lat,
                                        longitude = lng,
                                        description = newDescription.trim().takeIf { it.isNotEmpty() },
                                        message = messageText.trim().takeIf { it.isNotEmpty() },
                                        photoUrls = uploaded,
                                    )
                                }
                            }
                        }.onSuccess { result ->
                            val warn = result.chatWarning?.trim().orEmpty().ifEmpty {
                                if (result.chatConversationId.isNullOrBlank()) {
                                    context.getString(R.string.dive_site_contribution_chat_warning)
                                } else {
                                    ""
                                }
                            }
                            val toast = if (warn.isNotEmpty()) {
                                "${context.getString(R.string.dive_site_contribution_sent)}\n$warn"
                            } else {
                                context.getString(R.string.dive_site_contribution_sent)
                            }
                            Toast.makeText(context, toast, Toast.LENGTH_LONG).show()
                            onDismiss()
                        }.onFailure { e ->
                            errorText = context.userFacingErrorMessage(e)
                        }
                        sending = false
                    }
                },
                enabled = canSend && !sending,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (sending) {
                    CircularProgressIndicator(
                        Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(R.string.dive_site_contribution_send))
                }
            }
            IosBorderedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.common_cancel))
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

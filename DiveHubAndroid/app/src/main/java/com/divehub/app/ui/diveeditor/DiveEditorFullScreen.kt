package com.divehub.app.ui.diveeditor

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.services.PhotoEnhancementJob
import com.divehub.app.services.PhotoEnhancementQueue
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosSegmentedControl
import com.divehub.app.ui.localization.localizedString
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import kotlinx.coroutines.launch

/** Full-screen editor — iOS `DiveEditorEditorView`. */
@Composable
fun DiveEditorFullScreen(
    graph: AppGraph,
    jobId: String,
    sourceUri: Uri,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val jobs by graph.photoEnhancementJobStore.jobs.collectAsState(initial = emptyList())
    // Retry enqueues a new job — track the active id locally (iOS DiveEditorEditorView.currentJobId).
    var activeJobId by remember(jobId) { mutableStateOf(jobId) }
    val job = jobs.find { it.id == activeJobId }
    var compareMode by remember { mutableIntStateOf(0) }
    var splitRatio by remember { mutableFloatStateOf(0.5f) }

    val isRunning = job?.state == PhotoEnhancementJob.State.PENDING ||
        job?.state == PhotoEnhancementJob.State.RUNNING
    val resultUri = job?.resultUri?.let(Uri::parse)
    val hasResult = job?.state == PhotoEnhancementJob.State.COMPLETED && resultUri != null

    val compareAfter = localizedString("imageEditing", "diveEditorCompareAfter", R.string.dive_editor_compare_after)
    val compareBefore = localizedString("imageEditing", "diveEditorCompareBefore", R.string.dive_editor_compare_before)
    val compareSplit = localizedString("imageEditing", "diveEditorCompareSplit", R.string.dive_editor_compare_split)
    val bgHint = localizedString(
        "imageEditing",
        "photoEnhancementBackgroundHint",
        R.string.dive_editor_active_banner,
    )
    val retryLabel = localizedString("common", "retry", R.string.common_retry)
    val doneLabel = localizedString("common", "done", R.string.common_ok)
    val saveLabel = stringResource(R.string.dive_editor_save_to_gallery)
    val savedLabel = stringResource(R.string.dive_editor_saved_to_gallery)
    val shareToFeedLabel = localizedString(
        "logbook",
        "shareToFeed",
        R.string.dive_editor_share_to_feed,
    )
    val shareLabel = localizedString("imageEditing", "shareProcessed", R.string.common_share)
    var saving by remember { mutableStateOf(false) }
    var savedOk by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var showShareToFeed by remember { mutableStateOf(false) }

    if (showShareToFeed && resultUri != null) {
        ShareToFeedCaptionDialog(
            graph = graph,
            uri = resultUri,
            isVideo = false,
            onDismiss = { showShareToFeed = false },
            onPosted = {
                scope.launch {
                    graph.diveEditorRecentStore.prepend(resultUri.toString())
                }
                onDismiss()
            },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(iosChromePageBackground())
            .navigationBarsPadding(),
    ) {
        IosPushRouteHeader(
            title = stringResource(R.string.dive_editor_title),
            onBack = onDismiss,
            backContentDescription = stringResource(R.string.common_back),
        )
        Column(
            Modifier
                .fillMaxSize()
                .weight(1f)
                .padding(horizontal = 16.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(IosDesign.Explore.listBackground),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isRunning -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                bgHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = IosDesign.Profile.secondaryLabel,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                    hasResult && compareMode == 2 && resultUri != null -> {
                        DiveEditorSplitCompare(
                            beforeUri = sourceUri,
                            afterUri = resultUri,
                            splitRatio = splitRatio,
                            onSplitRatioChange = { splitRatio = it },
                        )
                    }
                    hasResult && compareMode == 1 -> {
                        AsyncImage(
                            model = sourceUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    hasResult -> {
                        AsyncImage(
                            model = resultUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    else -> {
                        AsyncImage(
                            model = sourceUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            if (isRunning) {
                Text(
                    bgHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = IosDesign.Profile.secondaryLabel,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }

            if (job?.state == PhotoEnhancementJob.State.FAILED) {
                Spacer(Modifier.height(8.dp))
                Text(
                    job.errorMessage ?: stringResource(R.string.common_error),
                    color = Color(0xFFFF9500),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                IosProminentButton(
                    text = retryLabel,
                    onClick = {
                        scope.launch {
                            val newId = PhotoEnhancementQueue.enqueue(
                                context,
                                sourceUri,
                                graph.photoEnhancementJobStore,
                            )
                            activeJobId = newId
                        }
                    },
                )
            }

            if (hasResult) {
                Spacer(Modifier.height(8.dp))
                IosSegmentedControl(
                    segments = listOf(compareAfter, compareBefore, compareSplit),
                    selectedIndex = compareMode,
                    onSelect = { compareMode = it },
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    IosProminentButton(
                        text = shareToFeedLabel,
                        onClick = {
                            if (busy || resultUri == null) return@IosProminentButton
                            showShareToFeed = true
                        },
                        enabled = !busy,
                    )
                    Spacer(Modifier.height(10.dp))
                    IosBorderedButton(
                        onClick = {
                            if (busy || saving || savedOk) return@IosBorderedButton
                            val uri = resultUri ?: return@IosBorderedButton
                            saving = true
                            scope.launch {
                                val ok = runCatching {
                                    saveRecentToGallery(context, uri, isVideo = false)
                                }.getOrDefault(false)
                                if (ok) {
                                    graph.diveEditorRecentStore.prepend(uri.toString())
                                    savedOk = true
                                    Toast.makeText(context, savedLabel, Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.common_error),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                                saving = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy && !saving && !savedOk,
                    ) {
                        Text(
                            if (savedOk) savedLabel else saveLabel,
                            color = if (savedOk) {
                                iosSecondaryMutedTextColor()
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    IosBorderedButton(
                        onClick = {
                            resultUri?.let { shareProcessedMedia(context, it) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    ) {
                        Text(
                            shareLabel,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    // iOS: plain secondary “Done”, not another bordered control.
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            doneLabel,
                            color = iosSecondaryMutedTextColor(),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            } else if (!isRunning) {
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                ) {
                    Text(
                        doneLabel,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiveEditorSplitCompare(
    beforeUri: Uri,
    afterUri: Uri,
    splitRatio: Float,
    onSplitRatioChange: (Float) -> Unit,
) {
    val leftWeight = (splitRatio * 100f).coerceIn(15f, 85f)
    val rightWeight = 100f - leftWeight
    Row(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    onSplitRatioChange((change.position.x / w).coerceIn(0.15f, 0.85f))
                }
            },
    ) {
        Box(
            Modifier
                .weight(leftWeight)
                .fillMaxHeight()
                .clip(RoundedCornerShape(0.dp)),
        ) {
            AsyncImage(
                model = beforeUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(Color.White),
        )
        Box(
            Modifier
                .weight(rightWeight)
                .fillMaxHeight(),
        ) {
            AsyncImage(
                model = afterUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

package com.divehub.app.ui.diveeditor

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.components.IosProminentButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.divehub.app.R
import com.divehub.app.data.FeedRepository
import com.divehub.app.data.LogbookRepository
import com.divehub.app.data.diveeditor.DiveEditorPhotoRepository
import android.os.Handler
import android.os.Looper
import com.divehub.app.DiveHubApp
import com.divehub.app.diveHubApp
import com.divehub.app.services.PhotoEnhancementJob
import com.divehub.app.services.PhotoEnhancementProcessor
import com.divehub.app.services.PhotoEnhancementQueue
import com.divehub.app.services.ProcessingGallerySync
import com.divehub.app.services.ProcessingLocalNotifications
import com.divehub.app.services.VideoEnhancementProcessor
import com.divehub.app.ui.components.VideoProcessProgressUi
import com.divehub.app.ui.components.VideoUnderwaterProgressBanner
import com.divehub.app.ui.feed.FeedVideoPlayer
import com.divehub.app.ui.localization.localizedString
import com.divehub.app.ui.main.diveHubIosScrollTabBarBottomInset
import com.divehub.app.ui.util.fileProviderImageUri
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.util.AppMarketing
import com.divehub.app.util.absoluteMediaUrl
import com.divehub.app.util.userFacingErrorMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URL
import com.divehub.app.ui.theme.exploreChromeColors
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor

@Composable
fun DiveEditorRoute() {
    val context = LocalContext.current
    val graph = context.diveHubApp().graph
    val scope = rememberCoroutineScope()
    val enhancementJobs by graph.photoEnhancementJobStore.jobs.collectAsState(initial = emptyList())
    val recentEntries by graph.diveEditorRecentStore.recentEntries.collectAsState(initial = emptyList())
    val pendingCloudCount = recentEntries.count { it.needsSync || it.remoteId.isNullOrBlank() }
    val activeJobCount = enhancementJobs.count {
        it.state == PhotoEnhancementJob.State.PENDING || it.state == PhotoEnhancementJob.State.RUNNING
    }

    LaunchedEffect(Unit) {
        ProcessingGallerySync(graph).syncPending()
    }
    var showAppGallery by remember { mutableStateOf(false) }
    var fullEditorJobId by remember { mutableStateOf<String?>(null) }
    var fullEditorSourceUri by remember { mutableStateOf<Uri?>(null) }
    var recentPreviewUri by remember { mutableStateOf<Uri?>(null) }
    var isLoadingPick by remember { mutableStateOf(false) }
    var isLoadingVideoPick by remember { mutableStateOf(false) }
    var videoProcessing by remember { mutableStateOf(false) }
    var videoProgress by remember { mutableFloatStateOf(0f) }
    var videoEtaSec by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var isRetryingCloudSync by remember { mutableStateOf(false) }

    val divePrimary = MaterialTheme.colorScheme.primary
    val pageBg = iosChromePageBackground()
    val cardBg = iosGroupedCardColor()
    val secondaryLabel = iosSecondaryMutedTextColor()
    val tabBarInset = diveHubIosScrollTabBarBottomInset()

    fun openPhotoEditor(uri: Uri) {
        // Suspend enqueue — never runBlocking DataStore on the UI thread.
        scope.launch {
            val id = PhotoEnhancementQueue.enqueue(context, uri, graph.photoEnhancementJobStore)
            fullEditorJobId = id
            fullEditorSourceUri = uri
        }
    }

    fun startVideoEnhance(uri: Uri) {
        val app = context.applicationContext as DiveHubApp
        val mainHandler = Handler(Looper.getMainLooper())
        app.applicationWorkScope.launch {
            mainHandler.post {
                isLoadingVideoPick = false
                videoProcessing = true
                videoProgress = 0.05f
                videoEtaSec = 120
                status = null
            }
            runCatching {
                runCloudVideoEnhance(context, graph, uri) { p, eta ->
                    mainHandler.post {
                        videoProgress = p
                        videoEtaSec = eta
                    }
                }
            }.onSuccess { (outUri, source) ->
                val entry = graph.diveEditorRecentStore.prepend(
                    uri = outUri.toString(),
                    kind = "video",
                    source = source,
                )
                ProcessingGallerySync(graph).sync(entry)
                ProcessingLocalNotifications.notifyVideoReady(context.applicationContext)
                mainHandler.post { recentPreviewUri = outUri }
            }.onFailure { e ->
                ProcessingLocalNotifications.notifyVideoFailed(context.applicationContext)
                mainHandler.post {
                    status = context.userFacingErrorMessage(e)
                }
            }
            mainHandler.post { videoProcessing = false }
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) {
            isLoadingPick = false
            return@rememberLauncherForActivityResult
        }
        isLoadingPick = false
        openPhotoEditor(uri)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) {
            isLoadingVideoPick = false
            return@rememberLauncherForActivityResult
        }
        startVideoEnhance(uri)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = IosDesign.ScreenPadding)
                .padding(top = IosDesign.LargeTitleTopPadding, bottom = tabBarInset + 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.dive_editor_headline),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = iosLabelPrimaryColor(),
                )
                Text(
                    text = stringResource(R.string.dive_editor_simple_hero_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryLabel,
                )
            }

            if (activeJobCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(divePrimary.copy(alpha = 0.1f))
                        .clickable {
                            enhancementJobs.firstOrNull {
                                it.state == PhotoEnhancementJob.State.PENDING ||
                                    it.state == PhotoEnhancementJob.State.RUNNING ||
                                    it.state == PhotoEnhancementJob.State.COMPLETED
                            }?.let { job ->
                                fullEditorJobId = job.id
                                fullEditorSourceUri = Uri.parse(job.sourceUri)
                            }
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = divePrimary,
                    )
                    Text(
                        text = stringResource(R.string.dive_editor_active_banner),
                        style = MaterialTheme.typography.bodyMedium,
                        color = iosLabelPrimaryColor(),
                    )
                }
            }

            if (pendingCloudCount > 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFFF3E0))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.dive_editor_cloud_sync_pending),
                        style = MaterialTheme.typography.bodyMedium,
                        color = iosLabelPrimaryColor(),
                    )
                    TextButton(
                        onClick = {
                            scope.launch {
                                isRetryingCloudSync = true
                                ProcessingGallerySync(graph).syncPending()
                                isRetryingCloudSync = false
                            }
                        },
                        enabled = !isRetryingCloudSync,
                    ) {
                        if (isRetryingCloudSync) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(stringResource(R.string.dive_editor_cloud_sync_retry))
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DiveEditorHubPrimaryButton(
                    text = stringResource(R.string.dive_editor_choose_photo),
                    icon = Icons.Default.PhotoLibrary,
                    enabled = !isLoadingPick && !videoProcessing,
                    onClick = {
                        isLoadingPick = true
                        picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                )
                DiveEditorHubSecondaryButton(
                    text = stringResource(R.string.dive_editor_choose_video),
                    icon = Icons.Default.Videocam,
                    enabled = !isLoadingVideoPick && !videoProcessing,
                    corner = 14.dp,
                    verticalPadding = 16.dp,
                    onClick = {
                        isLoadingVideoPick = true
                        videoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                        )
                    },
                )
                DiveEditorHubSecondaryButton(
                    text = stringResource(R.string.dive_editor_open_app_gallery),
                    icon = Icons.Default.GridView,
                    enabled = !videoProcessing,
                    corner = 12.dp,
                    verticalPadding = 12.dp,
                    compact = true,
                    onClick = { showAppGallery = true },
                )
            }

            if (videoProcessing) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cardBg)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.dive_editor_video_coming_soon_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    VideoUnderwaterProgressBanner(
                        progress = VideoProcessProgressUi(
                            fraction01 = videoProgress,
                            estimatedSecondsRemaining = videoEtaSec,
                        ),
                    )
                }
            }

            status?.takeIf { it.isNotBlank() }?.let { msg ->
                Text(msg, color = IosDesign.destructiveRed, style = MaterialTheme.typography.bodySmall)
            }

            DiveEditorSampleBlock()

            if (recentEntries.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.dive_editor_recent_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = iosLabelPrimaryColor(),
                    )
                    // Adaptive-ish grid: wrap in rows of ~3–4
                    val chunked = recentEntries.chunked(3)
                    chunked.forEach { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { entry ->
                                val uri = Uri.parse(entry.uri)
                                val isVideo = entry.kind == "video" || isVideoUri(context, uri)
                                val pending = entry.needsSync || entry.remoteId.isNullOrBlank()
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(96.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(cardBg)
                                        .clickable { recentPreviewUri = uri },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isVideo) {
                                        Icon(
                                            Icons.Default.Videocam,
                                            contentDescription = null,
                                            tint = secondaryLabel,
                                        )
                                    } else {
                                        AsyncImage(
                                            model = uri,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    if (pending) {
                                        Text(
                                            text = stringResource(R.string.dive_editor_pending_badge),
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .background(
                                                    Color(0xFFF57C00),
                                                    RoundedCornerShape(6.dp),
                                                )
                                                .padding(horizontal = 5.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            repeat(3 - row.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        if (isLoadingPick || isLoadingVideoPick) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = divePrimary)
            }
        }
    }

    if (showAppGallery) {
        DiveEditorAppGallerySheet(
            graph = graph,
            onPick = { uri ->
                showAppGallery = false
                openPhotoEditor(uri)
            },
            onDismiss = { showAppGallery = false },
        )
    }

    recentPreviewUri?.let { uri ->
        DiveEditorRecentPreviewDialog(
            context = context,
            graph = graph,
            uri = uri,
            onDismiss = { recentPreviewUri = null },
            onEditPhoto = {
                recentPreviewUri = null
                openPhotoEditor(uri)
            },
        )
    }

    val editorJobId = fullEditorJobId
    val editorSource = fullEditorSourceUri
    if (editorJobId != null && editorSource != null) {
        // Dialog draws above the tab bar (in-tab composable overlay does not).
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {
                fullEditorJobId = null
                fullEditorSourceUri = null
            },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            DiveEditorFullScreen(
                graph = graph,
                jobId = editorJobId,
                sourceUri = editorSource,
                onDismiss = {
                    fullEditorJobId = null
                    fullEditorSourceUri = null
                },
            )
        }
    }
}

@Composable
private fun DiveEditorHubPrimaryButton(
    text: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val divePrimary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) divePrimary else divePrimary.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White)
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DiveEditorHubSecondaryButton(
    text: String,
    icon: ImageVector,
    enabled: Boolean,
    corner: Dp,
    verticalPadding: Dp,
    onClick: () -> Unit,
    compact: Boolean = false,
) {
    val cardBg = iosGroupedCardColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .background(cardBg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = verticalPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iosLabelPrimaryColor())
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            color = iosLabelPrimaryColor(),
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DiveEditorSampleBlock() {
    val cardBg = iosGroupedCardColor()
    val secondaryFill = exploreChromeColors().listBackground
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.dive_editor_sample_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DiveEditorSampleCard(
                title = stringResource(R.string.dive_editor_sample_before),
                icon = Icons.Default.Photo,
                modifier = Modifier.weight(1f),
                fill = secondaryFill,
            )
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = iosSecondaryMutedTextColor(),
            )
            DiveEditorSampleCard(
                title = stringResource(R.string.dive_editor_sample_after),
                icon = Icons.Default.AutoFixHigh,
                modifier = Modifier.weight(1f),
                fill = secondaryFill,
            )
        }
    }
}

@Composable
private fun DiveEditorSampleCard(
    title: String,
    icon: ImageVector,
    fill: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(fill)
            .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = iosSecondaryMutedTextColor(),
        )
    }
}

private suspend fun runCloudVideoEnhance(
    context: android.content.Context,
    graph: com.divehub.app.AppGraph,
    source: Uri,
    onProgress: (Float, Int) -> Unit,
): Pair<Uri, String> = withContext(Dispatchers.IO) {
    val outDir = File(context.cacheDir, "dive_editor_video").apply { mkdirs() }
    val outFile = File(outDir, "enhanced_${System.currentTimeMillis()}.mp4")
    onProgress(0.05f, 90)
    val repo = DiveEditorPhotoRepository(
        okHttpClient = graph.httpClient,
        tokenStore = graph.tokenStore,
        gson = graph.gson,
    )
    val processingSource = VideoEnhancementProcessor.process(context, source, outFile, repo, onProgress)
    onProgress(1f, 0)
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        outFile,
    )
    uri to processingSource
}

private suspend fun runCloudEnhance(
    context: android.content.Context,
    graph: com.divehub.app.AppGraph,
    source: Uri,
): Uri = withContext(Dispatchers.IO) {
    val input: InputStream = when (source.scheme?.lowercase()) {
        "http", "https" -> runCatching { URL(source.toString()).openStream() }.getOrNull()
        else -> context.contentResolver.openInputStream(source)
    } ?: error("cannot open image")
    val bytes = input.use { it.readBytes() }
    val jpeg = PhotoEnhancementProcessor.jpegData(bytes) ?: error("decode failed")
    val repo = DiveEditorPhotoRepository(
        okHttpClient = graph.httpClient,
        tokenStore = graph.tokenStore,
        gson = graph.gson,
    )
    val enhanced = PhotoEnhancementProcessor.process(jpeg, repo, context)
    val outDir = File(context.cacheDir, "dive_editor_cloud").apply { mkdirs() }
    val outFile = File(outDir, "enhanced_${System.currentTimeMillis()}.jpg")
    FileOutputStream(outFile).use { fos -> fos.write(enhanced) }
    FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        outFile,
    )
}

private suspend fun saveEditedImage(
    context: android.content.Context,
    source: Uri,
    matrix: ColorMatrix,
    openImageError: String,
    decodeImageError: String,
    createFileError: String,
    writeFileError: String,
    savedToGallery: String,
): String {
    return withContext(Dispatchers.IO) {
        val input: InputStream = when (source.scheme?.lowercase()) {
            "http", "https" -> runCatching { URL(source.toString()).openStream() }.getOrNull()
            else -> context.contentResolver.openInputStream(source)
        } ?: return@withContext openImageError
        val src = BitmapFactory.decodeStream(input) ?: return@withContext decodeImageError
        input.close()

        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val androidMatrix = android.graphics.ColorMatrix(
            floatArrayOf(
                matrix.values[0], matrix.values[1], matrix.values[2], matrix.values[3], matrix.values[4],
                matrix.values[5], matrix.values[6], matrix.values[7], matrix.values[8], matrix.values[9],
                matrix.values[10], matrix.values[11], matrix.values[12], matrix.values[13], matrix.values[14],
                matrix.values[15], matrix.values[16], matrix.values[17], matrix.values[18], matrix.values[19],
            ),
        )
        paint.colorFilter = android.graphics.ColorMatrixColorFilter(androidMatrix)
        canvas.drawBitmap(src, 0f, 0f, paint)

        val fileName = "dive_editor_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DiveHub")
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext createFileError
        context.contentResolver.openOutputStream(uri)?.use { os ->
            out.compress(Bitmap.CompressFormat.JPEG, 95, os)
        } ?: return@withContext writeFileError
        savedToGallery
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiveEditorAppGallerySheet(
    graph: com.divehub.app.AppGraph,
    onPick: (Uri) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<String>>(emptyList()) }
    var imageRoot by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        loadError = null
        imageRoot = runCatching { graph.tokenStore.getRootBaseUrl() }.getOrElse { "" }
        runCatching { LogbookRepository(graph).list() }
            .onSuccess { logs ->
                photos = logs.flatMap { it.photoUrls ?: emptyList() }.distinct()
                loading = false
            }
            .onFailure { e ->
                loadError = graph.application.userFacingErrorMessage(e)
                loading = false
            }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.dive_editor_app_gallery_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
                loadError != null -> Column {
                    Text(loadError ?: stringResource(R.string.common_error), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = {
                        scope.launch {
                            loading = true
                            loadError = null
                            imageRoot = runCatching { graph.tokenStore.getRootBaseUrl() }.getOrElse { "" }
                            runCatching { LogbookRepository(graph).list() }
                                .onSuccess { logs ->
                                    photos = logs.flatMap { it.photoUrls ?: emptyList() }.distinct()
                                    loading = false
                                }
                                .onFailure { e ->
                                    loadError = graph.application.userFacingErrorMessage(e)
                                    loading = false
                                }
                        }
                    }) { Text(stringResource(R.string.common_retry)) }
                }
                photos.isEmpty() -> Text(
                    stringResource(R.string.dive_editor_app_gallery_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(300.dp)) {
                        items(items = photos, key = { it }) { stored ->
                            val full = absoluteMediaUrl(imageRoot, stored)
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                elevation = CardDefaults.cardElevation(defaultElevation = IosDesign.CardElevation),
                                onClick = { onPick(Uri.parse(full)) },
                            ) {
                                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    AsyncImage(
                                        model = full,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(56.dp)
                                            .height(56.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = stored.substringAfterLast('/'),
                                        maxLines = 1,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.common_close))
            }
        }
    }
}

private fun isVideoUri(context: android.content.Context, uri: Uri): Boolean {
    val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
    if (mime.startsWith("video/")) return true
    val ext = uri.path?.substringAfterLast('.', missingDelimiterValue = "")?.lowercase().orEmpty()
    return ext in setOf("mp4", "mov", "m4v", "3gp", "avi")
}

@Composable
private fun DiveEditorRecentPreviewDialog(
    context: android.content.Context,
    graph: com.divehub.app.AppGraph,
    uri: Uri,
    onDismiss: () -> Unit,
    onEditPhoto: () -> Unit,
) {
    val isVideo = isVideoUri(context, uri)
    val scope = rememberCoroutineScope()
    val recentLabel = stringResource(R.string.dive_editor_recent_title)
    val shareToFeedLabel = localizedString(
        "logbook",
        "shareToFeed",
        R.string.dive_editor_share_to_feed,
    )

    var busy by remember { mutableStateOf(false) }
    var showShareToFeed by remember { mutableStateOf(false) }
    var cloudPending by remember { mutableStateOf(false) }
    var isRetryingCloudSync by remember { mutableStateOf(false) }
    val recentEntries by graph.diveEditorRecentStore.recentEntries.collectAsState(initial = emptyList())

    LaunchedEffect(uri, recentEntries) {
        val entry = recentEntries.find {
            it.uri == uri.toString() || it.remoteMediaPath == uri.toString()
        }
        cloudPending = entry?.let { it.needsSync || it.remoteId.isNullOrBlank() } ?: false
    }

    if (showShareToFeed) {
        ShareToFeedCaptionDialog(
            graph = graph,
            uri = uri,
            isVideo = isVideo,
            onDismiss = { showShareToFeed = false },
            onPosted = onDismiss,
        )
        return
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = IosDesign.ScreenPadding, vertical = IosDesign.SectionSpacing),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        recentLabel,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.common_close))
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (cloudPending) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFFFF3E0))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            stringResource(R.string.dive_editor_cloud_sync_pending),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(
                            onClick = {
                                scope.launch {
                                    isRetryingCloudSync = true
                                    val entry = graph.diveEditorRecentStore.findByUri(uri.toString())
                                    if (entry != null) {
                                        ProcessingGallerySync(graph).sync(entry)
                                    } else {
                                        ProcessingGallerySync(graph).syncPending()
                                    }
                                    isRetryingCloudSync = false
                                }
                            },
                            enabled = !isRetryingCloudSync && !busy,
                        ) {
                            Text(stringResource(R.string.dive_editor_cloud_sync_retry))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (isVideo) {
                    FeedVideoPlayer(
                        videoUrl = uri.toString(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                    )
                } else {
                    AsyncImage(
                        model = uri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }

                Spacer(Modifier.height(16.dp))

                if (!isVideo) {
                    IosBorderedButton(
                        onClick = {
                            onEditPhoto()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    ) {
                        Text(stringResource(R.string.common_edit))
                    }
                    Spacer(Modifier.height(8.dp))
                }

                IosProminentButton(
                    text = shareToFeedLabel,
                    onClick = {
                        if (busy) return@IosProminentButton
                        showShareToFeed = true
                    },
                    enabled = !busy,
                )

                Spacer(Modifier.height(8.dp))

                IosBorderedButton(
                    onClick = {
                        if (busy) return@IosBorderedButton
                        busy = true
                        scope.launch {
                            val ok = runCatching { saveRecentToGallery(context, uri, isVideo) }.getOrDefault(false)
                            if (ok) {
                                Toast.makeText(context, context.getString(R.string.dive_editor_saved_to_gallery), Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, context.getString(R.string.common_error), Toast.LENGTH_SHORT).show()
                            }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                ) {
                    Text(stringResource(R.string.dive_editor_save_to_gallery))
                }

                Spacer(Modifier.height(8.dp))

                IosBorderedButton(
                    onClick = {
                        if (busy) return@IosBorderedButton
                        busy = true
                        scope.launch {
                            val entry = graph.diveEditorRecentStore.findByUri(uri.toString())
                            if (entry != null) {
                                val remoteOk = runCatching {
                                    ProcessingGallerySync(graph).deleteRemote(entry)
                                }
                                if (remoteOk.isFailure) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.dive_editor_delete_remote_failed),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                    busy = false
                                    return@launch
                                }
                                graph.diveEditorRecentStore.delete(uri.toString())
                            }
                            busy = false
                            onDismiss()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                ) {
                    Text(
                        stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

internal suspend fun saveRecentToGallery(
    context: android.content.Context,
    uri: Uri,
    isVideo: Boolean,
): Boolean = withContext(Dispatchers.IO) {
    if (isVideo) {
        saveVideoToGallery(context, uri)
    } else {
        saveImageToGallery(context, uri)
    }
}

internal suspend fun saveImageToGallery(
    context: android.content.Context,
    uri: Uri,
): Boolean = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val bitmap = resolver.openInputStream(uri)?.use { input ->
        BitmapFactory.decodeStream(input)
    } ?: return@withContext false

    val fileName = "dive_editor_${System.currentTimeMillis()}.jpg"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DiveHub")
        }
    }

    val outUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: return@withContext false

    resolver.openOutputStream(outUri)?.use { os ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, os)
        os.flush()
    } ?: return@withContext false

    true
}

internal suspend fun saveVideoToGallery(
    context: android.content.Context,
    uri: Uri,
): Boolean = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri)?.lowercase().orEmpty()
    val ext = uri.path?.substringAfterLast('.', missingDelimiterValue = "")?.lowercase().orEmpty()

    val videoMime = when {
        mime.contains("quicktime") || ext == "mov" -> "video/quicktime"
        else -> "video/mp4"
    }
    val fileExt = when {
        videoMime == "video/quicktime" -> "mov"
        else -> "mp4"
    }

    val fileName = "dive_editor_${System.currentTimeMillis()}.$fileExt"
    val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Video.Media.MIME_TYPE, videoMime)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/DiveHub")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
    }

    val outUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        ?: return@withContext false

    val copied = runCatching {
        val input = resolver.openInputStream(uri)
            ?: uri.takeIf { it.scheme == "file" }?.path?.let { java.io.File(it).inputStream() }
            ?: return@runCatching false
        resolver.openOutputStream(outUri)?.use { os ->
            input.use { it.copyTo(os) }
            os.flush()
        } ?: return@runCatching false
        true
    }.getOrDefault(false)

    if (!copied) {
        runCatching { resolver.delete(outUri, null, null) }
        return@withContext false
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
        resolver.update(outUri, done, null, null)
    }
    true
}

internal suspend fun shareRecentToFeed(
    context: android.content.Context,
    graph: com.divehub.app.AppGraph,
    uri: Uri,
    isVideo: Boolean,
    caption: String? = null,
): Boolean = withContext(Dispatchers.IO) {
    val repo = FeedRepository(graph)
    val content = caption?.trim()?.takeIf { it.isNotEmpty() }
    return@withContext runCatching {
        val uploaded = repo.uploadMedia(context, uri)
        if (isVideo) {
            repo.create(
                content = content,
                type = "video",
                videos = listOf(uploaded),
                photos = emptyList(),
                diveLogId = null,
            )
        } else {
            repo.create(
                content = content,
                type = "photo",
                photos = listOf(uploaded),
                videos = emptyList(),
                diveLogId = null,
            )
        }
        true
    }.getOrElse { false }
}

@Composable
internal fun ShareToFeedCaptionDialog(
    graph: com.divehub.app.AppGraph,
    uri: Uri,
    isVideo: Boolean,
    onDismiss: () -> Unit,
    onPosted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var caption by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val title = localizedString(
        "logbook",
        "shareToFeed",
        R.string.dive_editor_share_to_feed,
    )
    val placeholder = localizedString(
        "imageEditing",
        "postProcessedCaptionPlaceholder",
        R.string.dive_editor_caption_placeholder,
    )
    val postedLabel = stringResource(R.string.dive_editor_posted_to_feed)

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = iosChromePageBackground(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = IosDesign.ScreenPadding, vertical = IosDesign.SectionSpacing),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (!busy) onDismiss() }, enabled = !busy) {
                        Text(stringResource(R.string.common_cancel))
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                    TextButton(
                        onClick = {
                            if (busy) return@TextButton
                            busy = true
                            scope.launch {
                                val ok = runCatching {
                                    shareRecentToFeed(context, graph, uri, isVideo, caption)
                                }.getOrDefault(false)
                                if (ok) {
                                    Toast.makeText(context, postedLabel, Toast.LENGTH_SHORT).show()
                                    onPosted()
                                } else {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.common_error),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy,
                    ) {
                        Text(
                            stringResource(R.string.feed_post),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (isVideo) {
                        FeedVideoPlayer(
                            videoUrl = uri.toString(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                        )
                    } else {
                        AsyncImage(
                            model = uri,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it },
                        label = { Text(placeholder) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 6,
                        enabled = !busy,
                    )
                }

                if (busy) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
}


internal fun shareProcessedMedia(context: android.content.Context, uri: Uri) {
    runCatching {
        val shareUri = resolveShareableUri(context, uri)
            ?: error("cannot share this file")
        val mime = context.contentResolver.getType(shareUri)?.takeIf { it.isNotBlank() }
            ?: guessMime(uri)
        val isVideo = mime.startsWith("video/") ||
            uri.path?.lowercase()?.let { p ->
                p.endsWith(".mp4") || p.endsWith(".mov") || p.endsWith(".m4v")
            } == true
        val storeUrl = AppMarketing.playStoreUrl(context.packageName)
        val promo = context.getString(
            if (isVideo) R.string.dive_editor_share_video_promo
            else R.string.dive_editor_share_photo_promo,
            storeUrl,
        )
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = mime
            putExtra(android.content.Intent.EXTRA_STREAM, shareUri)
            putExtra(android.content.Intent.EXTRA_TEXT, promo)
            putExtra(android.content.Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newUri(context.contentResolver, "DiveHub", shareUri)
        }
        val chooser = android.content.Intent.createChooser(
            send,
            context.getString(R.string.common_share),
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }.onFailure {
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.common_error),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
}

private fun guessMime(uri: Uri): String {
    val path = uri.path?.lowercase().orEmpty()
    return when {
        path.endsWith(".mp4") || path.endsWith(".mov") -> "video/*"
        path.endsWith(".png") -> "image/png"
        else -> "image/jpeg"
    }
}

private fun resolveShareableUri(context: android.content.Context, uri: Uri): Uri? {
    when (uri.scheme?.lowercase()) {
        "content" -> return uri
        "file" -> {
            val path = uri.path ?: return null
            val file = java.io.File(path)
            if (!file.exists()) return null
            return fileProviderImageUri(context, file)
        }
        else -> {
            // Absolute path without scheme, or unexpected form — try as file.
            val asFile = java.io.File(uri.toString())
            if (asFile.exists()) {
                return fileProviderImageUri(context, asFile)
            }
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = java.io.File(path)
                if (f.exists()) return fileProviderImageUri(context, f)
            }
            return null
        }
    }
}


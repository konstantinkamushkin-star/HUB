package com.divehub.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.CertificationsRepository
import com.divehub.app.data.remote.dto.CertificationDto
import com.divehub.app.ui.components.FullscreenImageViewer
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.main.SessionViewModel
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.absoluteMediaUrl
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun CertificationDetailRoute(
    graph: AppGraph,
    sessionVm: SessionViewModel,
    innerNav: NavController,
    certificationId: String,
) {
    val user by sessionVm.user.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { CertificationsRepository(graph) }
    val authRepo = remember { AuthRepository(graph) }
    val snack = remember { SnackbarHostState() }
    var cert by remember { mutableStateOf<CertificationDto?>(null) }
    var loading by remember { mutableStateOf(true) }
    var uploading by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var apiRoot by remember { mutableStateOf("") }
    val languageTag by graph.tokenStore.appLanguageTagFlow.collectAsState(initial = "")

    LaunchedEffect(Unit) {
        apiRoot = graph.tokenStore.getRootBaseUrl()
    }

    fun reload() {
        val uid = user?.id ?: return
        scope.launch {
            loading = true
            runCatching { repo.list(uid) }
                .onSuccess { list ->
                    cert = list.firstOrNull { it.id == certificationId }
                    if (cert == null) {
                        snack.showSnackbar(ctx.getString(R.string.api_error_not_found))
                        innerNav.popBackStack()
                    }
                }
                .onFailure { e ->
                    snack.showSnackbar(authRepo.parseErrorMessage(e))
                }
            loading = false
        }
    }

    LaunchedEffect(user?.id, certificationId) {
        reload()
    }

    val pickPhoto = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val current = cert ?: return@rememberLauncherForActivityResult
        scope.launch {
            uploading = true
            runCatching {
                val processed = withContext(Dispatchers.Default) {
                    CertificateCardProcessor.process(ctx, uri)
                }
                repo.update(
                    certificationId = current.id,
                    cardImagePathOrUrl = processed.displayUri.toString(),
                    context = ctx,
                )
            }.onSuccess {
                cert = it
            }.onFailure { e ->
                snack.showSnackbar(authRepo.parseErrorMessage(e))
            }
            uploading = false
        }
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        snackbarHost = { SnackbarHost(snack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = cert?.level ?: stringResource(R.string.screen_certifications),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
                toolbarTrailing = {
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        enabled = cert != null && !uploading,
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.certifications_delete_title),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )

            when {
                loading && cert == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> {
                    val c = cert ?: return@Column
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(top = 12.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        CertificationWalletPassFull(
                            certification = c,
                            apiRoot = apiRoot,
                            languageTag = languageTag,
                        )
                        OutlinedButton(
                            onClick = {
                                pickPhoto.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !uploading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (uploading) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                            } else {
                                Icon(
                                    if (c.cardImageUrl.isNullOrBlank()) Icons.Outlined.PhotoLibrary else Icons.Outlined.Photo,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                if (c.cardImageUrl.isNullOrBlank()) {
                                    stringResource(R.string.certifications_add_card_photo)
                                } else {
                                    stringResource(R.string.certifications_change_photo)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = iosGroupedCardColor(),
            title = { Text(stringResource(R.string.certifications_delete_title)) },
            text = { Text(stringResource(R.string.certifications_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        val id = cert?.id ?: return@TextButton
                        scope.launch {
                            runCatching { repo.delete(id) }
                                .onSuccess { innerNav.popBackStack() }
                                .onFailure { e ->
                                    if (e is HttpException && e.code() == 404) {
                                        innerNav.popBackStack()
                                    } else {
                                        snack.showSnackbar(authRepo.parseErrorMessage(e))
                                    }
                                }
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/** Full wallet-pass — Android port of iOS [CertificationWalletPassView] `.full`. */
@Composable
fun CertificationWalletPassFull(
    certification: CertificationDto,
    apiRoot: String,
    languageTag: String,
) {
    val accent = iosAccentLinkColor()
    val cardBg = iosGroupedCardColor()
    val secondary = iosSecondaryMutedTextColor()
    val shape = RoundedCornerShape(22.dp)
    val imageUrl = certification.cardImageUrl
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { absoluteMediaUrl(apiRoot, it) }
        ?.ifBlank { null }
    var showFullscreen by remember(imageUrl) { mutableStateOf(false) }
    if (showFullscreen && !imageUrl.isNullOrBlank()) {
        FullscreenImageViewer(
            urls = listOf(imageUrl),
            onDismiss = { showFullscreen = false },
        )
    }

    Column(
        Modifier
            .fillMaxWidth()
            .shadow(12.dp, shape, ambientColor = accent.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.25f))
            .clip(shape)
            .background(cardBg)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(accent, MaterialTheme.colorScheme.secondary, accent.copy(alpha = 0.88f)),
                    ),
                )
                .padding(horizontal = 20.dp, vertical = 22.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    certification.agency.uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                    ),
                    color = Color.White.copy(alpha = 0.9f),
                )
                Text(
                    certification.level,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        ),
                    ),
                )
                .padding(horizontal = 16.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 240.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .shadow(8.dp, RoundedCornerShape(12.dp))
                        .clickable { showFullscreen = true },
                    contentScale = ContentScale.Fit,
                )
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Default.Badge,
                        contentDescription = null,
                        tint = secondary.copy(alpha = 0.5f),
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        stringResource(R.string.certifications_section_photo),
                        style = MaterialTheme.typography.labelMedium,
                        color = secondary,
                    )
                }
            }
        }

        val dateLabel = formatCertificationIssueDate(
            certification.issueDate,
            languageTag,
            FormatStyle.LONG,
        )
        val instructor = certification.instructorNumber?.trim()?.takeIf { it.isNotEmpty() }
        val certNo = certification.certificateNumber?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { if (it.startsWith("#")) it else "#$it" }

        if (dateLabel != null || instructor != null || certNo != null) {
            Column(Modifier.fillMaxWidth().background(cardBg)) {
                var first = true
                if (dateLabel != null) {
                    PassMetadataLine(
                        icon = Icons.Default.CalendarMonth,
                        label = stringResource(R.string.certifications_issue_date),
                        value = dateLabel,
                        accent = accent,
                        secondary = secondary,
                    )
                    first = false
                }
                if (instructor != null) {
                    if (!first) HorizontalDivider(Modifier.padding(start = 48.dp))
                    PassMetadataLine(
                        icon = Icons.Default.Person,
                        label = stringResource(R.string.certifications_instructor_number),
                        value = instructor,
                        accent = accent,
                        secondary = secondary,
                    )
                    first = false
                }
                if (certNo != null) {
                    if (!first) HorizontalDivider(Modifier.padding(start = 48.dp))
                    PassMetadataLine(
                        icon = Icons.Default.Numbers,
                        label = stringResource(R.string.certifications_number),
                        value = certNo,
                        accent = accent,
                        secondary = secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PassMetadataLine(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    secondary: Color,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = secondary)
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun formatCertificationIssueDate(
    raw: String?,
    languageTag: String,
    style: FormatStyle = FormatStyle.MEDIUM,
): String? {
    if (raw.isNullOrBlank()) return null
    val locale = languageTag.trim().takeIf { it.isNotEmpty() && it != "system" }
        ?.let { Locale.forLanguageTag(it.replace('_', '-')) }
        ?: Locale.getDefault()
    val formatter = DateTimeFormatter.ofLocalizedDate(style).withLocale(locale)
    val zone = ZoneId.systemDefault()
    return runCatching {
        formatter.format(Instant.parse(raw).atZone(zone).toLocalDate())
    }.recoverCatching {
        formatter.format(LocalDate.parse(raw.take(10)))
    }.getOrNull()
}

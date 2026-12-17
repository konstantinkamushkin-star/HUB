package com.divehub.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.graphics.Brush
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
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.components.IosToolbarAddButton
import com.divehub.app.ui.main.SessionViewModel
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.theme.iosAccentLinkColor
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor
import com.divehub.app.util.absoluteMediaUrl
import java.time.Instant
import kotlinx.coroutines.launch
import retrofit2.HttpException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CertificationsRoute(
    graph: AppGraph,
    sessionVm: SessionViewModel,
    innerNav: NavController,
) {
    val user by sessionVm.user.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { CertificationsRepository(graph) }
    val authRepo = remember { AuthRepository(graph) }
    val snack = remember { SnackbarHostState() }
    var items by remember { mutableStateOf<List<CertificationDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var showAdd by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var apiRoot by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<CertificationDto?>(null) }
    val languageTag by graph.tokenStore.appLanguageTagFlow.collectAsState(initial = "")

    LaunchedEffect(Unit) {
        apiRoot = graph.tokenStore.getRootBaseUrl()
    }

    fun reload() {
        val uid = user?.id ?: return
        scope.launch {
            loading = true
            runCatching { repo.list(uid) }
                .onSuccess { items = it }
                .onFailure { e ->
                    // Empty list / missing endpoint → quiet empty state, not a scary snackbar.
                    if (e is HttpException && e.code() == 404) {
                        items = emptyList()
                    } else {
                        snack.showSnackbar(authRepo.parseErrorMessage(e))
                    }
                }
            loading = false
        }
    }

    LaunchedEffect(user?.id) {
        reload()
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        snackbarHost = { SnackbarHost(snack) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // iOS CertificationsView uses `.inline` nav title + trailing +.
            IosPushRouteHeader(
                title = stringResource(R.string.screen_certifications),
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
                useLargeTitle = false,
                toolbarTrailing = {
                    if (user != null) {
                        IosToolbarAddButton(
                            onClick = { showAdd = true },
                            contentDescription = stringResource(R.string.certifications_add),
                        )
                    }
                },
            )
            when {
                loading -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
                items.isEmpty() -> Column(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                ) {
                    Text(stringResource(R.string.certifications_empty), style = MaterialTheme.typography.bodyLarge)
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { cert ->
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value == SwipeToDismissBoxValue.EndToStart) {
                                    pendingDelete = cert
                                }
                                false
                            },
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.error)
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.common_delete),
                                        tint = MaterialTheme.colorScheme.onError,
                                    )
                                }
                            },
                            enableDismissFromStartToEnd = false,
                        ) {
                            CertificationWalletPassRow(
                                certification = cert,
                                apiRoot = apiRoot,
                                languageTag = languageTag,
                                onClick = {
                                    innerNav.navigate(InnerRoutes.certificationDetail(cert.id))
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { cert ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = iosGroupedCardColor(),
            title = { Text(stringResource(R.string.certifications_delete_title)) },
            text = { Text(stringResource(R.string.certifications_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        scope.launch {
                            runCatching { repo.delete(cert.id) }
                                .onSuccess { reload() }
                                .onFailure { e ->
                                    if (e !is HttpException || e.code() != 404) {
                                        snack.showSnackbar(authRepo.parseErrorMessage(e))
                                    } else {
                                        reload()
                                    }
                                }
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showAdd) {
        AddCertificationScreen(
            onDismiss = { if (!saving) showAdd = false },
            saving = saving,
            onSave = { form ->
                val uid = user?.id ?: return@AddCertificationScreen
                saving = true
                scope.launch {
                    val issueIso = Instant.ofEpochMilli(form.issueDateMillis).toString()
                    runCatching {
                        repo.create(
                            userId = uid,
                            agency = form.agency,
                            level = form.level,
                            instructorNumber = form.instructorNumber.ifBlank { null },
                            certificateNumber = form.certificateNumber.ifBlank { null },
                            issueDateIso = issueIso,
                            cardImagePathOrUrl = form.cardImageUri,
                            context = ctx,
                        )
                    }.onSuccess {
                        showAdd = false
                        reload()
                    }.onFailure { e ->
                        snack.showSnackbar(authRepo.parseErrorMessage(e))
                    }
                    saving = false
                }
            },
        )
    }
}

/** Compact wallet-pass row — Android port of iOS [CertificationWalletPassView] `.compact`. */
@Composable
private fun CertificationWalletPassRow(
    certification: CertificationDto,
    apiRoot: String,
    languageTag: String,
    onClick: () -> Unit,
) {
    val accent = iosAccentLinkColor()
    val cardBg = iosGroupedCardColor()
    val secondary = iosSecondaryMutedTextColor()
    val shape = RoundedCornerShape(16.dp)
    val thumbUrl = certification.cardImageUrl
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { absoluteMediaUrl(apiRoot, it) }
        ?.ifBlank { null }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(cardBg)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f), shape)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(5.dp)
                .fillMaxHeight()
                .background(
                    Brush.verticalGradient(
                        listOf(accent, MaterialTheme.colorScheme.secondary),
                    ),
                ),
        )
        Row(
            Modifier
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(width = 56.dp, height = 36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbUrl != null) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        Icons.Default.Badge,
                        contentDescription = null,
                        tint = secondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    certification.level,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    certification.agency,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                formatCertificationIssueDate(certification.issueDate, languageTag)?.let { dateLabel ->
                    Text(
                        dateLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = secondary,
                        maxLines = 1,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = secondary.copy(alpha = 0.55f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

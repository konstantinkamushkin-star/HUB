package com.divehub.app.ui.feed

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ScubaDiving
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.divehub.app.AppGraph
import com.divehub.app.diveHubApp
import com.divehub.app.R
import com.divehub.app.util.absoluteMediaUrl
import com.divehub.app.util.formatIsoDateTime
import com.divehub.app.util.localizedDiveCurrentLabel
import com.divehub.app.data.remote.dto.DiveLogLiteDto
import com.divehub.app.data.remote.dto.FeedPostDto
import com.divehub.app.ui.components.DiveHubUserAvatar
import com.divehub.app.ui.components.FullscreenImageViewer
import com.divehub.app.ui.components.IosBorderedButton
import com.divehub.app.ui.main.diveHubTabBarContentPadding
import com.divehub.app.ui.components.IosCapsuleChip
import com.divehub.app.ui.components.IosErrorState
import com.divehub.app.ui.components.IosFormSheetScaffold
import com.divehub.app.ui.components.IosInlineErrorText
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.components.IosLargeTitle
import com.divehub.app.ui.main.DiverTabIndices
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import coil.compose.AsyncImage
import com.divehub.app.ui.theme.exploreChromeColors
import com.divehub.app.ui.theme.iosGroupedCardColor
import com.divehub.app.ui.theme.iosHairlineStrokeColor
import com.divehub.app.ui.theme.iosLabelPrimaryColor
import com.divehub.app.ui.theme.iosLabelSecondaryColor
import com.divehub.app.ui.theme.iosSearchFillColor
import com.divehub.app.ui.theme.iosSecondaryMutedTextColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedRoute(graph: AppGraph, innerNav: androidx.navigation.NavController? = null) {
    val context = LocalContext.current
    val vm: FeedViewModel = viewModel(factory = FeedViewModel.factory(graph))
    val state by vm.state.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var commentsFor by remember { mutableStateOf<FeedPostDto?>(null) }
    var diveDetail by remember { mutableStateOf<DiveLogLiteDto?>(null) }
    val recommendationsTitle = stringResource(R.string.feed_recommendations)
    val showRecommendations = recommendationsTitle.isNotBlank()

    LaunchedEffect(showCreate) {
        if (showCreate) vm.loadDiveLogs()
    }

    Scaffold(
        containerColor = iosChromePageBackground(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosLargeTitle(
                title = stringResource(R.string.nav_feed),
                trailing = {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(IosDesign.Explore.filterActiveFill)
                            .clickable { showCreate = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = stringResource(R.string.feed_create_post),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.loading && state.posts.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    state.error != null && state.posts.isEmpty() && !state.loading -> IosErrorState(
                        error = state.error,
                        onRetry = { vm.refresh() },
                    )
                    else -> PullToRefreshBox(
                        isRefreshing = state.loading && state.posts.isNotEmpty(),
                        onRefresh = { vm.refresh() },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(exploreChromeColors().listBackground),
                            contentPadding = diveHubTabBarContentPadding(),
                        ) {
                            if (showRecommendations) {
                                item {
                                    FeedRecommendationsSection(
                                        sectionTitle = recommendationsTitle,
                                        onNearbySites = { context.diveHubApp().emitDiverTab(0) },
                                        onDivers = { context.diveHubApp().emitDiverTab(4) },
                                        modifier = Modifier.padding(IosDesign.ScreenPadding),
                                    )
                                }
                            }
                            if (state.posts.isEmpty()) {
                                item { EmptyFeedContent(onCreatePost = { showCreate = true }) }
                            } else {
                                if (state.error != null) {
                                    item {
                                        IosInlineErrorText(
                                            error = state.error,
                                            modifier = Modifier.padding(
                                                horizontal = IosDesign.ScreenPadding,
                                                vertical = 8.dp,
                                            ),
                                        )
                                    }
                                }
                                itemsIndexed(state.posts, key = { _, it -> it.id }) { idx, post ->
                                    FeedCard(
                                        post = post,
                                        imageApiRoot = state.imageApiRoot,
                                        isOwnPost = state.meId != null && post.userId == state.meId,
                                        onLike = { vm.toggleLike(post.id) },
                                        onComments = { commentsFor = post },
                                        onDelete = { vm.deletePost(post.id) },
                                        onOpenDiveLog = { diveDetail = it },
                                        onHashtagClick = { tag ->
                                            innerNav?.navigate(com.divehub.app.ui.navigation.InnerRoutes.hashtagFeed(tag))
                                        },
                                        onAuthorClick = post.userId.takeIf { it.isNotBlank() }?.let { authorId ->
                                            { innerNav?.navigate(com.divehub.app.ui.navigation.InnerRoutes.userProfile(authorId)) }
                                        },
                                    )
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = Color(0x33000000),
                                    )
                                    if (idx >= state.posts.size - 2) vm.loadMore()
                                }
                                if (state.loadingMore) {
                                    item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        Dialog(
            onDismissRequest = { showCreate = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
            ),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                CreatePostFullscreen(
                    vm = vm,
                    onClose = { showCreate = false },
                    onPost = { context, text, photos, videos, diveLogId ->
                        vm.createPost(context, text, photos, videos, diveLogId) { showCreate = false }
                    },
                )
            }
        }
    }
    if (commentsFor != null) {
        CommentsSheet(
            post = commentsFor!!,
            vm = vm,
            onDismiss = { commentsFor = null },
        )
    }
    diveDetail?.let { dive ->
        ModalBottomSheet(onDismissRequest = { diveDetail = null }) {
            FeedDiveLogDetailSheet(
                dive = dive,
                imageApiRoot = state.imageApiRoot,
                onClose = { diveDetail = null },
            )
        }
    }
}

/** Full width, natural aspect ratio (capped height) — avoids hard crop in a fixed square. */
@Composable
private fun FeedPostPhoto(model: String) {
    var showFullscreen by remember { mutableStateOf(false) }
    if (showFullscreen) {
        FullscreenImageViewer(
            urls = listOf(model),
            onDismiss = { showFullscreen = false },
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .clickable { showFullscreen = true },
    ) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .heightIn(min = 96.dp, max = 520.dp)
                .align(Alignment.Center),
        )
    }
}

@Composable
internal fun FeedCard(
    post: FeedPostDto,
    imageApiRoot: String,
    onLike: () -> Unit,
    onComments: () -> Unit,
    onOpenDiveLog: (DiveLogLiteDto) -> Unit,
    onHashtagClick: ((String) -> Unit)? = null,
    onAuthorClick: (() -> Unit)? = null,
    isOwnPost: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(iosGroupedCardColor())
            .padding(IosDesign.ScreenPadding),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (onAuthorClick != null) Modifier.clickable(onClick = onAuthorClick) else Modifier,
                    ),
            ) {
                FeedPostAvatar(
                    displayName = post.user?.displayName() ?: stringResource(R.string.feed_user_fallback),
                    avatarUrl = post.user?.avatarUrl,
                    imageApiRoot = imageApiRoot,
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        post.user?.displayName() ?: stringResource(R.string.feed_user_fallback),
                        fontWeight = FontWeight.SemiBold,
                        color = iosLabelPrimaryColor(),
                    )
                    Text(
                        formatIsoDateTime(post.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = iosSecondaryMutedTextColor(),
                    )
                }
            }
            if (isOwnPost && onDelete != null) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.feed_delete_post),
                            tint = iosLabelSecondaryColor(),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.feed_delete_post),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                confirmDelete = true
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
            if (!post.content.isNullOrBlank()) {
                if (onHashtagClick != null) {
                    FeedHashtagText(content = post.content!!, onHashtagClick = onHashtagClick)
                } else {
                    Text(post.content!!, color = iosLabelPrimaryColor())
                }
            }
            if (post.photos.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    post.photos.forEach { raw ->
                        val url = raw.trim()
                        if (url.isEmpty()) return@forEach
                        val model = absoluteMediaUrl(imageApiRoot, url)
                        if (model.isBlank()) return@forEach
                        FeedPostPhoto(model = model)
                    }
                }
            }
            if (post.videos.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    post.videos.forEach { raw ->
                        val url = raw.trim()
                        if (url.isEmpty()) return@forEach
                        val model = absoluteMediaUrl(imageApiRoot, url)
                        if (model.isBlank()) return@forEach
                        FeedVideoPlayer(videoUrl = model)
                    }
                }
            }
            val attachedDive = post.diveLog
            if (attachedDive != null) {
                Spacer(Modifier.height(8.dp))
                DiveLogPreview(
                    dive = attachedDive,
                    onOpen = { onOpenDiveLog(attachedDive) },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                val muted = iosLabelSecondaryColor()
                FeedInlineAction(
                    icon = if (post.isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    count = post.likes,
                    tint = if (post.isLiked) Color(0xFFFF3B30) else muted,
                    onClick = onLike,
                )
                FeedInlineAction(
                    icon = Icons.Default.ChatBubbleOutline,
                    count = post.comments,
                    tint = muted,
                    onClick = onComments,
                )
            }
    }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.feed_delete_post)) },
            text = { Text(stringResource(R.string.feed_delete_post_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text(
                        stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun FeedPostAvatar(
    displayName: String,
    avatarUrl: String?,
    imageApiRoot: String,
) {
    DiveHubUserAvatar(
        avatarUrl = avatarUrl,
        apiRoot = imageApiRoot,
        size = IosDesign.AvatarSizeSmall,
    )
}

@Composable
private fun FeedInlineAction(
    icon: ImageVector,
    count: Int,
    tint: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = tint)
        Text("$count", style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}

@Composable
private fun DiveLogPreview(dive: DiveLogLiteDto, onOpen: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(iosSearchFillColor())
            .clickable(onClick = onOpen)
            .padding(10.dp),
    ) {
            Text(
                stringResource(R.string.feed_dive_log),
                fontWeight = FontWeight.SemiBold,
                color = iosLabelPrimaryColor(),
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.feed_depth_format, dive.maxDepth?.toInt() ?: 0),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosLabelSecondaryColor(),
                )
                Text(
                    stringResource(R.string.feed_time_format, dive.duration ?: 0),
                    style = MaterialTheme.typography.bodySmall,
                    color = iosLabelSecondaryColor(),
                )
            }
            if (!dive.notes.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    dive.notes ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = iosLabelPrimaryColor(),
                    maxLines = 2,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.feed_dive_tap_detail),
                style = MaterialTheme.typography.labelMedium,
                color = IosDesign.Profile.linkBlue,
            )
    }
}

@Composable
internal fun FeedDiveLogDetailSheet(dive: DiveLogLiteDto, imageApiRoot: String, onClose: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(stringResource(R.string.logbook_dive_log_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        dive.date?.let { Text(stringResource(R.string.logbook_date, it)) }
        Text(stringResource(R.string.logbook_max_depth_value, dive.maxDepth?.toInt() ?: 0))
        Text(stringResource(R.string.logbook_avg_depth_value, dive.averageDepth?.toInt() ?: 0))
        Text(stringResource(R.string.logbook_duration_value, dive.duration ?: 0))
        dive.waterTemperature?.let { Text(stringResource(R.string.logbook_water_temp_value, it.toInt())) }
        dive.visibility?.let { Text(stringResource(R.string.logbook_visibility_value, it.toInt())) }
        dive.current?.takeIf { it.isNotBlank() }?.let { raw ->
            val value = localizedDiveCurrentLabel(raw) ?: raw
            Text(stringResource(R.string.logbook_current_label) + ": $value")
        }
        dive.diveType?.takeIf { it.isNotBlank() }?.let {
            Text(stringResource(R.string.logbook_dive_type_label) + ": $it")
        }
        when {
            !dive.diveSiteName.isNullOrBlank() ->
                Text(
                    stringResource(R.string.feed_dive_site_name, dive.diveSiteName!!),
                    style = MaterialTheme.typography.bodySmall,
                )
        }
        if (!dive.notes.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.logbook_notes_label), fontWeight = FontWeight.SemiBold)
            Text(dive.notes ?: "", style = MaterialTheme.typography.bodyMedium)
        }
        val divePhotos = dive.photoUrls.orEmpty()
        if (divePhotos.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(divePhotos.size) { idx ->
                    val p = divePhotos[idx].trim()
                    if (p.isEmpty()) return@items
                    val model = absoluteMediaUrl(imageApiRoot, p)
                    if (model.isBlank()) return@items
                    AsyncImage(
                        model = model,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(160.dp, 120.dp).clip(RoundedCornerShape(10.dp)),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.common_close))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EmptyFeedContent(onCreatePost: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.feed_no_posts_title),
            style = MaterialTheme.typography.titleLarge,
            color = iosLabelPrimaryColor(),
        )
        Text(
            stringResource(R.string.feed_no_posts_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = iosSecondaryMutedTextColor(),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        IosProminentButton(
            text = stringResource(R.string.feed_create_post),
            onClick = onCreatePost,
        )
    }
}

@Composable
private fun FeedRecommendationsSection(
    sectionTitle: String,
    onNearbySites: () -> Unit,
    onDivers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Text(
            sectionTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = iosLabelPrimaryColor(),
            modifier = Modifier.padding(bottom = 12.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FeedRecommendationCard(
                    title = stringResource(R.string.feed_rec_nearby_title),
                    subtitle = stringResource(R.string.feed_rec_nearby_subtitle),
                    icon = Icons.Default.LocationOn,
                    onClick = onNearbySites,
                )
            }
            item {
                FeedRecommendationCard(
                    title = stringResource(R.string.feed_rec_divers_title),
                    subtitle = stringResource(R.string.feed_rec_divers_subtitle),
                    icon = Icons.Default.People,
                    onClick = onDivers,
                )
            }
        }
    }
}

@Composable
private fun FeedRecommendationCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(220.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(iosGroupedCardColor())
            .border(0.5.dp, iosHairlineStrokeColor(), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium,
                color = iosLabelPrimaryColor(),
                maxLines = 2,
            )
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = iosSecondaryMutedTextColor(), maxLines = 3)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreatePostFullscreen(
    vm: FeedViewModel,
    onClose: () -> Unit,
    onPost: (android.content.Context, String, List<Uri>, List<Uri>, String?) -> Unit,
) {
    val context = LocalContext.current
    val diveLogs by vm.diveLogs.collectAsState()
    val diveLogsLoading by vm.diveLogsLoading.collectAsState()
    val diveLogsLoadError by vm.diveLogsLoadError.collectAsState()
    val creatingPost by vm.creatingPost.collectAsState()
    val createPostError by vm.createPostError.collectAsState()
    var showDivePicker by remember { mutableStateOf(false) }
    var showEmptyDivesDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var selectedPhotos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var selectedVideos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var selectedDiveLogId by remember { mutableStateOf<String?>(null) }
    val quickTags = listOf("#wreck", "#reef", "#nightdive", "#deep")
    val canSubmitPost =
        text.isNotBlank() || selectedPhotos.isNotEmpty() || selectedVideos.isNotEmpty() || selectedDiveLogId != null

    LaunchedEffect(createPostError) {
        val msg = createPostError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearCreatePostError()
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10),
    ) { uris -> selectedPhotos = uris }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) selectedVideos = listOf(uri) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Column(
            Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .background(iosChromePageBackground()),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
                }
                Text(
                    stringResource(R.string.feed_create_post),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(48.dp))
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = IosDesign.ScreenPadding)
                    .padding(bottom = 24.dp),
            ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.feed_share_experience)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickTags.forEach { tag ->
                    IosCapsuleChip(
                        text = tag,
                        selected = text.contains(tag),
                        onClick = {
                            if (!text.contains(tag)) text = (text + " " + tag).trim() + " "
                        },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IosBorderedButton(onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Default.PhotoLibrary, null, tint = IosDesign.Profile.linkBlue)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.feed_add_photo), color = IosDesign.Profile.linkBlue)
                }
                IosBorderedButton(onClick = {
                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                }) {
                    Icon(Icons.Default.Videocam, null, tint = IosDesign.Profile.linkBlue)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.feed_add_video), color = IosDesign.Profile.linkBlue)
                }
                IosBorderedButton(
                    onClick = {
                        when {
                            diveLogsLoading -> Unit
                            diveLogs.isEmpty() -> {
                                if (diveLogsLoadError != null) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.feed_no_dives_for_post),
                                        )
                                    }
                                } else {
                                    showEmptyDivesDialog = true
                                }
                            }
                            else -> showDivePicker = true
                        }
                    },
                    enabled = !diveLogsLoading,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (diveLogsLoading) {
                            CircularProgressIndicator(
                                Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Default.ScubaDiving, contentDescription = null, tint = IosDesign.Profile.linkBlue)
                        }
                        Text(stringResource(R.string.feed_add_dive), color = IosDesign.Profile.linkBlue)
                    }
                }
            }
            diveLogsLoadError?.let { err ->
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.feed_dive_logs_load_error, err),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = { vm.loadDiveLogs() }) {
                    Text(stringResource(R.string.common_retry))
                }
            }
            if (!diveLogsLoading && diveLogs.isEmpty() && diveLogsLoadError == null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.feed_no_dives_for_post),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selectedPhotos.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(selectedPhotos.size) { idx ->
                        AsyncImage(
                            model = selectedPhotos[idx],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(90.dp, 90.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                }
            }
            if (selectedVideos.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.feed_video_attached),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { selectedVideos = emptyList() }) {
                    Text(stringResource(R.string.feed_remove))
                }
            }
            if (!selectedDiveLogId.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                val dive = diveLogs.firstOrNull { it.id == selectedDiveLogId }
                Text(
                    stringResource(
                        R.string.feed_dive_attached,
                        dive?.date ?: selectedDiveLogId.orEmpty(),
                        dive?.maxDepth?.toInt() ?: 0,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        if (diveLogs.isNotEmpty()) {
                            val currentIdx = diveLogs.indexOfFirst { it.id == selectedDiveLogId }
                            val next = diveLogs[(currentIdx + 1).coerceAtLeast(0) % diveLogs.size]
                            selectedDiveLogId = next.id
                        }
                    }) { Text(stringResource(R.string.feed_edit)) }
                    TextButton(onClick = { selectedDiveLogId = null }) { Text(stringResource(R.string.feed_remove)) }
                }
            }
            Spacer(Modifier.height(16.dp))
            if (creatingPost) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                }
                Spacer(Modifier.height(12.dp))
            }
            IosProminentButton(
                text = stringResource(R.string.feed_post),
                onClick = {
                    if (!creatingPost) {
                        onPost(context, text, selectedPhotos, selectedVideos, selectedDiveLogId)
                    }
                },
                enabled = canSubmitPost && !creatingPost,
            )
            }
        }
    }

    if (showEmptyDivesDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyDivesDialog = false },
            title = { Text(stringResource(R.string.feed_empty_dives_dialog_title)) },
            text = { Text(stringResource(R.string.feed_empty_dives_dialog_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEmptyDivesDialog = false
                        context.diveHubApp().emitDiverTab(DiverTabIndices.LOGBOOK)
                        onClose()
                    },
                ) { Text(stringResource(R.string.feed_go_to_logbook)) }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyDivesDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showDivePicker && diveLogs.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showDivePicker = false },
            title = { Text(stringResource(R.string.feed_pick_dive_title)) },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    diveLogs.forEach { log ->
                        TextButton(
                            onClick = {
                                selectedDiveLogId = log.id
                                showDivePicker = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "${log.date} · ${log.maxDepth.toInt()} m · ${log.duration} min",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDivePicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedCommentsSheet(
    post: FeedPostDto,
    comments: List<com.divehub.app.data.remote.dto.FeedCommentDto>,
    commentError: String? = null,
    onLoad: (String) -> Unit,
    onAdd: (postId: String, text: String, onSuccess: () -> Unit) -> Unit,
    onClearError: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(post.id) { onLoad(post.id) }

    IosFormSheetScaffold(
        title = stringResource(R.string.feed_comments),
        onDismiss = onDismiss,
        cancelLabel = stringResource(R.string.common_close),
        doneLabel = stringResource(R.string.feed_post),
        onDone = {
            if (text.isNotBlank()) {
                onClearError()
                onAdd(post.id, text) { text = "" }
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            items(comments.size) { idx ->
                val c = comments[idx]
                Text("${c.user?.displayName() ?: stringResource(R.string.feed_user_fallback)}: ${c.content}")
                Spacer(Modifier.height(6.dp))
            }
        }
        IosInlineErrorText(
            error = commentError,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                if (commentError != null) onClearError()
            },
            placeholder = { Text(stringResource(R.string.feed_add_comment)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            singleLine = true,
            shape = IosDesign.SearchFieldCorner,
        )
    }
}

@Composable
private fun CommentsSheet(post: FeedPostDto, vm: FeedViewModel, onDismiss: () -> Unit) {
    val comments by vm.comments.collectAsState()
    val commentError by vm.commentError.collectAsState()
    FeedCommentsSheet(
        post = post,
        comments = comments,
        commentError = commentError,
        onLoad = { vm.loadComments(it) },
        onAdd = { id, text, onSuccess -> vm.addComment(id, text, onSuccess) },
        onClearError = { vm.clearCommentError() },
        onDismiss = onDismiss,
    )
}

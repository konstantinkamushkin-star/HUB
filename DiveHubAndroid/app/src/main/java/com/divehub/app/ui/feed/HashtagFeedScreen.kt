package com.divehub.app.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.remote.dto.DiveLogLiteDto
import com.divehub.app.data.remote.dto.FeedPostDto
import com.divehub.app.ui.navigation.InnerRoutes
import com.divehub.app.ui.components.IosErrorState
import com.divehub.app.ui.components.IosInlineErrorText
import com.divehub.app.ui.components.IosPushRouteHeader
import com.divehub.app.ui.theme.IosDesign
import com.divehub.app.ui.theme.iosChromePageBackground
import com.divehub.app.util.FeedHashtagParser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HashtagFeedRoute(
    graph: AppGraph,
    innerNav: NavController,
    tag: String,
) {
    val vm: HashtagFeedViewModel = viewModel(
        factory = HashtagFeedViewModel.factory(graph, tag),
    )
    val state by vm.state.collectAsState()
    val comments by vm.comments.collectAsState()
    val displayTag = rememberDisplayTag(tag)
    var commentsFor by remember { mutableStateOf<FeedPostDto?>(null) }
    var diveDetail by remember { mutableStateOf<DiveLogLiteDto?>(null) }

    LaunchedEffect(tag) { vm.load() }

    Scaffold(
        containerColor = iosChromePageBackground(),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            IosPushRouteHeader(
                title = displayTag,
                onBack = { innerNav.popBackStack() },
                backContentDescription = stringResource(R.string.common_back),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                state.loading && state.posts.isEmpty() -> {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
                state.error != null && state.posts.isEmpty() && !state.loading -> {
                    IosErrorState(
                        error = state.error,
                        onRetry = { vm.load() },
                    )
                }
                state.posts.isEmpty() && !state.loading -> {
                    Column(
                        Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.feed_no_posts_for_hashtag),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> PullToRefreshBox(
                    isRefreshing = state.loading && state.posts.isNotEmpty(),
                    onRefresh = { vm.load() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(IosDesign.ScreenPadding),
                        verticalArrangement = Arrangement.spacedBy(IosDesign.ScreenPadding),
                    ) {
                        if (state.error != null) {
                            item {
                                IosInlineErrorText(
                                    error = state.error,
                                    modifier = Modifier.padding(vertical = 8.dp),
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
                                onHashtagClick = { t ->
                                    innerNav.navigate(InnerRoutes.hashtagFeed(t)) { launchSingleTop = true }
                                },
                            )
                            if (idx >= state.posts.size - 2) vm.loadMore()
                        }
                        if (state.loadingMore) {
                            item {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    commentsFor?.let { post ->
        val commentError by vm.commentError.collectAsState()
        FeedCommentsSheet(
            post = post,
            comments = comments,
            commentError = commentError,
            onLoad = { vm.loadComments(it) },
            onAdd = { id, text, onSuccess -> vm.addComment(id, text, onSuccess) },
            onClearError = { vm.clearCommentError() },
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

@Composable
private fun rememberDisplayTag(tag: String): String {
    val normalized = FeedHashtagParser.normalize(tag)
    return if (normalized.startsWith("#")) normalized else "#$normalized"
}

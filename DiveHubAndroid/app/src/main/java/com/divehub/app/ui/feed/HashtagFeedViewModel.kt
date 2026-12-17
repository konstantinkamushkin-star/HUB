package com.divehub.app.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.FeedRepository
import com.divehub.app.data.remote.dto.FeedCommentDto
import com.divehub.app.data.remote.dto.FeedPostDto
import com.divehub.app.util.FeedHashtagParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HashtagFeedUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val posts: List<FeedPostDto> = emptyList(),
    val hasMore: Boolean = false,
    val cursor: String? = null,
    val imageApiRoot: String = "",
    val meId: String? = null,
    val error: String? = null,
)

class HashtagFeedViewModel(
    private val graph: AppGraph,
    private val repo: FeedRepository,
    private val hashtag: String,
) : ViewModel() {
    private val _state = MutableStateFlow(HashtagFeedUiState())
    val state: StateFlow<HashtagFeedUiState> = _state.asStateFlow()

    private val _comments = MutableStateFlow<List<FeedCommentDto>>(emptyList())
    val comments: StateFlow<List<FeedCommentDto>> = _comments.asStateFlow()
    private val _commentError = MutableStateFlow<String?>(null)
    val commentError: StateFlow<String?> = _commentError.asStateFlow()
    private val likeJobs = mutableMapOf<String, Job>()

    private val normalizedTag = FeedHashtagParser.normalize(hashtag)

    fun clearCommentError() {
        _commentError.value = null
    }

    private suspend fun resolveMeId(): String? = runCatching {
        graph.tokenStore.getUserJson()?.let {
            graph.gson.fromJson(it, com.divehub.app.data.remote.dto.UserDto::class.java).id
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    fun load() {
        viewModelScope.launch {
            val imgRoot = graph.tokenStore.getRootBaseUrl()
            val meId = resolveMeId()
            _state.value = HashtagFeedUiState(loading = true, imageApiRoot = imgRoot, meId = meId)
            runCatching { repo.list(cursor = null, hashtag = normalizedTag) }
                .onSuccess { res ->
                    _state.value = HashtagFeedUiState(
                        loading = false,
                        posts = res.items,
                        hasMore = res.hasMore,
                        cursor = res.nextCursor,
                        imageApiRoot = imgRoot,
                        meId = meId,
                        error = null,
                    )
                }
                .onFailure { e ->
                    _state.value = HashtagFeedUiState(
                        loading = false,
                        imageApiRoot = imgRoot,
                        meId = meId,
                        error = AuthRepository(graph).parseErrorMessage(e),
                    )
                }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (!s.hasMore || s.loadingMore || s.cursor.isNullOrBlank()) return
        viewModelScope.launch {
            _state.value = s.copy(loadingMore = true)
            runCatching { repo.list(cursor = s.cursor, hashtag = normalizedTag) }
                .onSuccess { res ->
                    _state.value = s.copy(
                        loadingMore = false,
                        posts = s.posts + res.items,
                        hasMore = res.hasMore,
                        cursor = res.nextCursor,
                        error = null,
                    )
                }
                .onFailure { e ->
                    _state.value = s.copy(
                        loadingMore = false,
                        error = AuthRepository(graph).parseErrorMessage(e),
                    )
                }
        }
    }

    fun toggleLike(postId: String) {
        if (likeJobs[postId]?.isActive == true) return
        val previous = _state.value.posts.firstOrNull { it.id == postId } ?: return
        _state.value = _state.value.copy(
            posts = _state.value.posts.map {
                if (it.id == postId) {
                    if (it.isLiked) it.copy(isLiked = false, likes = (it.likes - 1).coerceAtLeast(0))
                    else it.copy(isLiked = true, likes = it.likes + 1)
                } else it
            },
        )
        likeJobs[postId] = viewModelScope.launch {
            runCatching { repo.toggleLike(postId) }
                .onSuccess { updated ->
                    _state.value = _state.value.copy(
                        posts = _state.value.posts.map { if (it.id == postId) updated else it },
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        posts = _state.value.posts.map { if (it.id == postId) previous else it },
                        error = AuthRepository(graph).parseErrorMessage(e),
                    )
                }
        }
    }

    fun deletePost(postId: String) {
        val old = _state.value.posts
        _state.value = _state.value.copy(posts = old.filterNot { it.id == postId })
        viewModelScope.launch {
            runCatching { repo.deletePost(postId) }.onFailure { e ->
                _state.value = _state.value.copy(
                    posts = old,
                    error = AuthRepository(graph).parseErrorMessage(e),
                )
            }
        }
    }

    fun loadComments(postId: String) {
        viewModelScope.launch {
            _commentError.value = null
            runCatching { repo.comments(postId) }
                .onSuccess { _comments.value = it }
                .onFailure { e ->
                    _comments.value = emptyList()
                    _commentError.value = AuthRepository(graph).parseErrorMessage(e)
                }
        }
    }

    fun addComment(postId: String, text: String, onSuccess: () -> Unit = {}) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _commentError.value = null
            runCatching { repo.addComment(postId, text.trim()) }
                .onSuccess {
                    loadComments(postId)
                    onSuccess()
                }
                .onFailure { e ->
                    _commentError.value = AuthRepository(graph).parseErrorMessage(e)
                }
        }
    }

    companion object {
        fun factory(graph: AppGraph, hashtag: String) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return HashtagFeedViewModel(graph, FeedRepository(graph), hashtag) as T
            }
        }
    }
}

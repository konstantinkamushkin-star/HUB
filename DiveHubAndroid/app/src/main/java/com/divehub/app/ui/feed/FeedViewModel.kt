package com.divehub.app.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import android.content.Context
import android.net.Uri
import com.divehub.app.AppGraph
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.FeedRepository
import com.divehub.app.data.remote.dto.DiveLogDto
import com.divehub.app.data.remote.dto.FeedCommentDto
import com.divehub.app.data.remote.dto.FeedPostDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FeedUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val posts: List<FeedPostDto> = emptyList(),
    val hasMore: Boolean = false,
    val cursor: String? = null,
    val error: String? = null,
    /** Resolves relative `/api/media/…` paths for Coil (matches TokenStore base URL). */
    val imageApiRoot: String = "",
    /** Current user id for showing delete on own posts. */
    val meId: String? = null,
)

class FeedViewModel(
    private val graph: AppGraph,
    private val repo: FeedRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(FeedUiState())
    val state: StateFlow<FeedUiState> = _state.asStateFlow()

    private val _comments = MutableStateFlow<List<FeedCommentDto>>(emptyList())
    val comments: StateFlow<List<FeedCommentDto>> = _comments.asStateFlow()
    private val _diveLogs = MutableStateFlow<List<DiveLogDto>>(emptyList())
    val diveLogs: StateFlow<List<DiveLogDto>> = _diveLogs.asStateFlow()
    private val _diveLogsLoading = MutableStateFlow(false)
    val diveLogsLoading: StateFlow<Boolean> = _diveLogsLoading.asStateFlow()
    private val _diveLogsLoadError = MutableStateFlow<String?>(null)
    val diveLogsLoadError: StateFlow<String?> = _diveLogsLoadError.asStateFlow()
    private val _creatingPost = MutableStateFlow(false)
    val creatingPost: StateFlow<Boolean> = _creatingPost.asStateFlow()
    private val _createPostError = MutableStateFlow<String?>(null)
    val createPostError: StateFlow<String?> = _createPostError.asStateFlow()
    private val likeJobs = mutableMapOf<String, Job>()
    private val _commentError = MutableStateFlow<String?>(null)
    val commentError: StateFlow<String?> = _commentError.asStateFlow()

    init { refresh() }

    fun clearCreatePostError() {
        _createPostError.value = null
    }

    fun clearCommentError() {
        _commentError.value = null
    }

    fun refresh() {
        viewModelScope.launch {
            val imgRoot = graph.tokenStore.getRootBaseUrl()
            val meId = runCatching {
                graph.tokenStore.getUserJson()?.let {
                    graph.gson.fromJson(it, com.divehub.app.data.remote.dto.UserDto::class.java).id
                }
            }.getOrNull()?.takeIf { it.isNotBlank() }
            val prev = _state.value
            _state.value = prev.copy(loading = true, error = null, imageApiRoot = imgRoot, meId = meId ?: prev.meId)
            runCatching { repo.list(cursor = null) }
                .onSuccess { res ->
                    _state.value = _state.value.copy(
                        loading = false,
                        error = null,
                        posts = res.items,
                        hasMore = res.hasMore,
                        cursor = res.nextCursor,
                        imageApiRoot = imgRoot,
                        meId = meId ?: _state.value.meId,
                    )
                }
                .onFailure { e ->
                    _state.value = prev.copy(
                        loading = false,
                        error = AuthRepository(graph).parseErrorMessage(e),
                        imageApiRoot = imgRoot,
                        meId = meId ?: prev.meId,
                    )
                }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (!s.hasMore || s.loadingMore || s.cursor.isNullOrBlank()) return
        viewModelScope.launch {
            _state.value = s.copy(loadingMore = true)
            runCatching { repo.list(cursor = s.cursor) }
                .onSuccess { res ->
                    _state.value = _state.value.copy(
                        loadingMore = false,
                        posts = _state.value.posts + res.items,
                        hasMore = res.hasMore,
                        cursor = res.nextCursor,
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        loadingMore = false,
                        error = AuthRepository(graph).parseErrorMessage(e),
                    )
                }
        }
    }

    fun createPost(
        context: Context,
        text: String,
        photoUris: List<Uri>,
        videoUris: List<Uri> = emptyList(),
        diveLogId: String?,
        onDone: () -> Unit,
    ) {
        if (text.isBlank() && photoUris.isEmpty() && videoUris.isEmpty() && diveLogId.isNullOrBlank()) return
        if (_creatingPost.value) return
        viewModelScope.launch {
            _creatingPost.value = true
            _createPostError.value = null
            runCatching {
                val uploadedPhotos = photoUris.map { repo.uploadMedia(context, it) }
                val uploadedVideos = videoUris.map { repo.uploadMedia(context, it) }
                val type = when {
                    diveLogId != null -> "dive"
                    uploadedVideos.isNotEmpty() -> "video"
                    uploadedPhotos.isNotEmpty() -> "photo"
                    else -> "text"
                }
                repo.create(
                    content = text.trim().ifBlank { null },
                    type = type,
                    photos = uploadedPhotos,
                    videos = uploadedVideos,
                    diveLogId = diveLogId,
                )
            }
                .onSuccess {
                    _creatingPost.value = false
                    refresh()
                    onDone()
                }
                .onFailure { e ->
                    _creatingPost.value = false
                    _createPostError.value = AuthRepository(graph).parseErrorMessage(e)
                }
        }
    }

    fun loadDiveLogs() {
        viewModelScope.launch {
            _diveLogsLoading.value = true
            _diveLogsLoadError.value = null
            runCatching { repo.diveLogs() }
                .onSuccess { list ->
                    _diveLogs.value = list.sortedByDescending { it.date }
                }
                .onFailure { e ->
                    _diveLogs.value = emptyList()
                    _diveLogsLoadError.value = AuthRepository(graph).parseErrorMessage(e)
                }
            _diveLogsLoading.value = false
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
        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return FeedViewModel(graph, FeedRepository(graph)) as T
            }
        }
    }
}

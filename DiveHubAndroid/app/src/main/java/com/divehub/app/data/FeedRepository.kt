package com.divehub.app.data

import android.content.Context
import android.net.Uri
import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.CreateFeedPostRequest
import com.divehub.app.data.remote.dto.DiveLogDto
import com.divehub.app.data.remote.dto.FeedCommentDto
import com.divehub.app.data.remote.dto.FeedCommentRequest
import com.divehub.app.data.remote.dto.FeedListResponse
import com.divehub.app.data.remote.dto.FeedPostDto
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import com.divehub.app.services.FeedVideoPrep
import java.io.File

class FeedRepository(private val graph: AppGraph) {
    suspend fun list(cursor: String?, hashtag: String? = null): FeedListResponse {
        val tag = hashtag?.trim()?.removePrefix("#")?.lowercase()?.takeIf { it.isNotEmpty() }
        return graph.feedApi().listPosts(limit = 20, cursor = cursor, hashtag = tag)
    }

    suspend fun listProfilePosts(userId: String, cursor: String? = null): FeedListResponse {
        return graph.feedApi().listProfilePosts(userId = userId, limit = 20, cursor = cursor)
    }

    suspend fun create(
        content: String?,
        type: String,
        photos: List<String> = emptyList(),
        videos: List<String> = emptyList(),
        diveLogId: String? = null,
    ): FeedPostDto {
        return graph.feedApi().createPost(
            CreateFeedPostRequest(
                type = type,
                content = content,
                photos = photos.takeIf { it.isNotEmpty() },
                videos = videos.takeIf { it.isNotEmpty() },
                diveLogId = diveLogId,
            ),
        )
    }

    suspend fun deletePost(postId: String) {
        graph.feedApi().deletePost(postId)
    }

    suspend fun toggleLike(postId: String): FeedPostDto {
        return graph.feedApi().toggleLike(postId)
    }

    suspend fun comments(postId: String): List<FeedCommentDto> {
        return graph.feedApi().comments(postId)
    }

    suspend fun addComment(postId: String, text: String): FeedCommentDto {
        return graph.feedApi().addComment(postId, FeedCommentRequest(content = text))
    }

    /** Same endpoint as logbook — use DiveLogsApi so parsing matches working logbook list. */
    suspend fun diveLogs(): List<DiveLogDto> = graph.diveLogsApi().list()

    suspend fun uploadMedia(
        context: Context,
        uri: Uri,
        visibility: String? = null,
    ): String {
        val resolver = context.contentResolver
        val mimeFromResolver = resolver.getType(uri)?.lowercase().orEmpty()
        val extFromUri = uri.path?.substringAfterLast('.', missingDelimiterValue = "")?.lowercase().orEmpty()
        val videoExts = setOf("mp4", "mov", "m4v", "3gp", "avi")
        val imageExts = setOf("png", "jpg", "jpeg", "webp")

        val isVideo = mimeFromResolver.startsWith("video/") || extFromUri in videoExts
        val mime = when {
            mimeFromResolver.isNotBlank() -> mimeFromResolver
            isVideo -> if (extFromUri == "mov") "video/quicktime" else "video/mp4"
            extFromUri == "png" -> "image/png"
            extFromUri in imageExts && extFromUri.isNotBlank() -> "image/jpeg"
            else -> "image/jpeg"
        }

        val ext = when {
            isVideo && mime.contains("mp4") -> ".mp4"
            isVideo && mime.contains("quicktime") -> ".mov"
            isVideo -> ".mp4"
            mime.contains("png") -> ".png"
            else -> ".jpg"
        }
        val mediaType = if (isVideo) {
            "video/mp4".toMediaType()
        } else {
            mime.toMediaType()
        }
        val temp: File
        if (isVideo) {
            temp = FeedVideoPrep.prepareForFeedUpload(context, uri)
        } else {
            val input = resolver.openInputStream(uri) ?: error("Unable to read file")
            temp = File.createTempFile("feed_upload_", ext, context.cacheDir)
            temp.outputStream().use { out -> input.use { it.copyTo(out) } }
        }
        val body = temp.asRequestBody(mediaType)
        val part = MultipartBody.Part.createFormData("file", temp.name, body)
        val visibilityPart = visibility
            ?.takeIf { it.isNotBlank() }
            ?.toRequestBody("text/plain".toMediaType())
        try {
            val res = graph.feedApi().uploadMedia(part, visibilityPart)
            // Private drafts (certs / contributions) must keep ?exp=&sig=&uid= so the
            // API can prove ownership; public feed stores unsigned canonical path.
            return if (visibility?.equals("private", ignoreCase = true) == true) {
                res.url ?: res.path ?: error("Upload failed")
            } else {
                res.path ?: res.url ?: error("Upload failed")
            }
        } finally {
            temp.delete()
        }
    }
}

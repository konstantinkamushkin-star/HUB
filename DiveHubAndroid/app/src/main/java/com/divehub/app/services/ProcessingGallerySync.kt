package com.divehub.app.services

import android.net.Uri
import com.divehub.app.AppGraph
import com.divehub.app.data.FeedRepository
import com.divehub.app.data.diveeditor.CardLookProfile
import com.divehub.app.data.local.DiveEditorRecentEntry
import com.divehub.app.data.remote.dto.RegisterProcessedMediaRequest
import com.divehub.app.util.absoluteMediaUrl
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Uploads Dive Editor results to `/api/processed-media` (user gallery + admin stats). */
class ProcessingGallerySync(private val graph: AppGraph) {

    suspend fun syncPending() {
        val token = graph.tokenStore.getAccessToken()
        if (token.isNullOrBlank()) return
        refreshFromServer()
        val pending = graph.diveEditorRecentStore.recentEntries.first()
            .filter { it.needsSync || it.remoteId.isNullOrBlank() }
        for (entry in pending) {
            sync(entry)
        }
    }

    suspend fun refreshFromServer() {
        val token = graph.tokenStore.getAccessToken()
        if (token.isNullOrBlank()) return
        runCatching {
            val items = graph.processedMediaApi().list()
            val root = graph.tokenStore.getRootBaseUrl()
            val mapped = items.map { dto ->
                val media = absoluteMediaUrl(root, dto.mediaPath)
                DiveEditorRecentEntry(
                    id = dto.clientId,
                    uri = media,
                    kind = if (dto.kind == "video") "video" else "image",
                    remoteId = dto.id,
                    remoteMediaPath = dto.mediaPath,
                    remoteThumbnailPath = dto.thumbnailPath,
                    source = dto.source,
                    needsSync = false,
                    createdAtEpochMs = parseIso(dto.createdAt),
                )
            }
            graph.diveEditorRecentStore.mergeRemote(mapped)
        }
    }

    /**
     * @return true when the entry is registered remotely (or skipped because unauthenticated);
     * false when upload/register failed and [DiveEditorRecentEntry.needsSync] was set.
     */
    suspend fun sync(entry: DiveEditorRecentEntry): Boolean {
        val token = graph.tokenStore.getAccessToken()
        if (token.isNullOrBlank()) return true
        val uri = Uri.parse(entry.uri)
        return runCatching {
            val feed = FeedRepository(graph)
            val mediaPath = feed.uploadMedia(graph.application, uri)
            val saved = graph.processedMediaApi().register(
                RegisterProcessedMediaRequest(
                    clientId = entry.id,
                    kind = entry.kind,
                    source = entry.source.ifBlank { "offline" },
                    engine = CardLookProfile.default.engine,
                    mediaPath = mediaPath,
                    thumbnailPath = if (entry.kind == "image") mediaPath else null,
                ),
            )
            graph.diveEditorRecentStore.update(
                entry.copy(
                    remoteId = saved.id,
                    remoteMediaPath = saved.mediaPath,
                    remoteThumbnailPath = saved.thumbnailPath,
                    needsSync = false,
                ),
            )
            true
        }.getOrElse {
            graph.diveEditorRecentStore.update(entry.copy(needsSync = true))
            false
        }
    }

    /**
     * Deletes the server copy when present. Throws on remote failure so callers can keep the local entry.
     */
    suspend fun deleteRemote(entry: DiveEditorRecentEntry) {
        val id = entry.remoteId ?: return
        graph.processedMediaApi().delete(id)
    }

    private fun parseIso(raw: String?): Long {
        if (raw.isNullOrBlank()) return System.currentTimeMillis()
        val formats = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
        )
        for (p in formats) {
            val df = SimpleDateFormat(p, Locale.US)
            df.timeZone = TimeZone.getTimeZone("UTC")
            runCatching { df.parse(raw)?.time }.getOrNull()?.let { return it }
        }
        return System.currentTimeMillis()
    }
}

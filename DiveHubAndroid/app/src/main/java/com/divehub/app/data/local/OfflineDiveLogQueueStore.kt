package com.divehub.app.data.local

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.divehub.app.data.remote.dto.DiveLogDto
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID

private val Context.offlineDiveLogQueueDataStore by preferencesDataStore("offline_dive_log_queue")

/**
 * Pending dive-log creates that failed due to network (parity with iOS `offline_dive_logs`).
 * Upsert by id — never replace the whole queue with a single entry. Remove on successful
 * flush or local/remote delete so deleted logs cannot resurrect on merge.
 *
 * Corrupt queue JSON must never be treated as empty before a write (that would wipe
 * every pending offline dive). Logout clears via [clearAll].
 */
data class OfflinePendingDiveLog(
    val id: String,
    val date: String,
    val duration: Int,
    val maxDepth: Double,
    val averageDepth: Double? = null,
    val waterTemperature: Double? = null,
    val visibility: Double? = null,
    val current: String? = null,
    val diveType: String? = null,
    val notes: String? = null,
    val title: String? = null,
    val locationName: String? = null,
    val diveSiteId: String? = null,
    val diveCenterId: String? = null,
    val buddy: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val fishSpecies: List<String>? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val isPublished: Boolean = false,
    /** Absolute paths under app filesDir (copied from picker URIs). */
    val localPhotoPaths: List<String> = emptyList(),
    val needsSync: Boolean = true,
    val lastSyncError: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    /** Session user who enqueued — flush must not upload under another account. */
    val ownerUserId: String? = null,
    /**
     * When set, the dive log already exists on the server (idempotent create succeeded)
     * and this queue row exists only to retry feed publish. Excluded from logbook merge.
     */
    val syncedDiveLogId: String? = null,
) {
    fun toDiveLogDto(): DiveLogDto = DiveLogDto(
        id = id,
        date = date,
        duration = duration,
        maxDepth = maxDepth,
        averageDepth = averageDepth,
        waterTemperature = waterTemperature,
        visibility = visibility,
        current = current,
        diveType = diveType,
        notes = notes,
        photoUrls = localPhotoPaths.takeIf { it.isNotEmpty() },
        fishSpecies = fishSpecies,
        diveSiteId = diveSiteId,
        diveCenterId = diveCenterId,
        buddy = buddy,
        startTime = startTime,
        title = title,
        locationName = locationName,
        latitude = latitude,
        longitude = longitude,
        isPublished = isPublished,
        createdAt = null,
    )
}

class OfflineDiveLogQueueStore(
    context: Context,
    private val gson: Gson = Gson(),
) {
    private val appContext = context.applicationContext
    private val store = appContext.offlineDiveLogQueueDataStore
    private val listType = object : TypeToken<List<OfflinePendingDiveLog>>() {}.type

    private object Keys {
        val QUEUE_JSON = stringPreferencesKey("offline_dive_logs_json")
    }

    suspend fun loadAll(): List<OfflinePendingDiveLog> {
        val raw = store.data.map { it[Keys.QUEUE_JSON] }.first()
        return parseOrThrow(raw)
    }

    suspend fun loadPending(): List<OfflinePendingDiveLog> =
        loadAll().filter { it.needsSync }

    /** Pending creates that still need a dive-log upload (not feed-only retries). */
    suspend fun loadPendingDiveCreates(): List<OfflinePendingDiveLog> =
        loadPending().filter { it.syncedDiveLogId.isNullOrBlank() }

    /** Upsert one entry — never wipe the queue with a single-element write. */
    suspend fun upsert(entry: OfflinePendingDiveLog) {
        store.edit { prefs ->
            val current = parseOrThrow(prefs[Keys.QUEUE_JSON])
            val next = if (current.any { it.id == entry.id }) {
                current.map { if (it.id == entry.id) entry else it }
            } else {
                listOf(entry) + current
            }
            prefs[Keys.QUEUE_JSON] = gson.toJson(next)
        }
    }

    /** Purge so a successful remote delete cannot resurrect on merge. */
    suspend fun remove(id: String) {
        var removedIds = emptyList<String>()
        store.edit { prefs ->
            val current = parseOrThrow(prefs[Keys.QUEUE_JSON])
            removedIds = current.filter { it.id == id }.map { it.id }
            prefs[Keys.QUEUE_JSON] = gson.toJson(current.filterNot { it.id == id })
        }
        removedIds.forEach { deletePhotoDir(it) }
    }

    /** Logout / account switch — drop every pending create and local photo dirs. */
    suspend fun clearAll() {
        store.edit { prefs -> prefs.remove(Keys.QUEUE_JSON) }
        runCatching {
            File(appContext.filesDir, "offline_dive_logs").deleteRecursively()
        }
    }

    /**
     * Copy picker URIs into app storage. If any URI fails and [uris] was non-empty,
     * delete the partial dir and throw — never claim offline success without photos.
     */
    fun copyPhotosForPending(localId: String, uris: List<Uri>): List<String> {
        if (uris.isEmpty()) return emptyList()
        val dir = photoDir(localId)
        dir.mkdirs()
        val out = mutableListOf<String>()
        try {
            uris.forEachIndexed { index, uri ->
                val dest = File(dir, "photo_$index.jpg")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Cannot read photo URI")
                if (dest.length() <= 0L) error("Empty photo copy")
                out.add(dest.absolutePath)
            }
        } catch (e: Throwable) {
            deletePhotoDir(localId)
            throw e
        }
        if (out.size != uris.size) {
            deletePhotoDir(localId)
            error("Failed to copy all dive photos for offline save")
        }
        return out
    }

    private fun photoDir(localId: String): File =
        File(appContext.filesDir, "offline_dive_logs/$localId")

    private fun deletePhotoDir(localId: String) {
        runCatching { photoDir(localId).deleteRecursively() }
    }

    /**
     * Missing / blank → empty list. Corrupt JSON → throw so callers cannot
     * read-modify-write an empty list over a full queue.
     */
    private fun parseOrThrow(raw: String?): List<OfflinePendingDiveLog> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson<List<OfflinePendingDiveLog>>(raw, listType) ?: emptyList()
        } catch (e: JsonSyntaxException) {
            throw IllegalStateException("Corrupt offline dive log queue", e)
        } catch (e: Exception) {
            throw IllegalStateException("Corrupt offline dive log queue", e)
        }
    }

    companion object {
        fun newLocalId(): String = UUID.randomUUID().toString()
    }
}

package com.divehub.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID

private val Context.diveEditorRecentDataStore by preferencesDataStore("dive_editor_recent")

data class DiveEditorRecentEntry(
    val id: String,
    val uri: String,
    val kind: String = "image",
    val remoteId: String? = null,
    val remoteMediaPath: String? = null,
    val remoteThumbnailPath: String? = null,
    val source: String = "offline",
    val needsSync: Boolean = true,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

/** Processing gallery — iOS `DiveEditorRecentStore`. */
class DiveEditorRecentStore(
    context: Context,
    private val gson: Gson = Gson(),
) {
    private val appContext = context.applicationContext
    private val store = appContext.diveEditorRecentDataStore
    private val listType = object : TypeToken<List<DiveEditorRecentEntry>>() {}.type

    /**
     * Display-only: corrupt JSON appears as empty. Write paths use [parseOrThrow]
     * so a failed decode cannot be rewritten as `[]` and wipe the gallery.
     */
    val recentEntries: Flow<List<DiveEditorRecentEntry>> = store.data.map { prefs ->
        try {
            parseOrThrow(prefs[Keys.RECENT_JSON])
        } catch (_: Exception) {
            emptyList()
        }
    }

    val recentUris: Flow<List<String>> = recentEntries.map { list -> list.map { it.uri } }

    suspend fun prepend(uri: String, max: Int = 60) {
        prepend(uri = uri, kind = inferKind(uri), source = "offline", max = max)
    }

    suspend fun prepend(
        uri: String,
        kind: String,
        source: String,
        id: String = UUID.randomUUID().toString(),
        max: Int = 60,
    ): DiveEditorRecentEntry {
        val trimmed = uri.trim()
        var saved = DiveEditorRecentEntry(
            id = id,
            uri = trimmed,
            kind = kind,
            source = source,
            needsSync = true,
        )
        if (trimmed.isEmpty()) return saved
        store.edit { prefs ->
            val current = parseOrThrow(prefs[Keys.RECENT_JSON])
            val existing = current.find { it.uri == trimmed || it.id == id }
            saved = if (existing != null) {
                existing.copy(
                    uri = trimmed,
                    kind = kind,
                    source = existing.source.ifBlank { source },
                    needsSync = existing.remoteId.isNullOrBlank(),
                )
            } else {
                saved
            }
            val next = (listOf(saved) + current.filter { it.uri != trimmed && it.id != saved.id }).take(max)
            prefs[Keys.RECENT_JSON] = gson.toJson(next)
        }
        return saved
    }

    suspend fun update(entry: DiveEditorRecentEntry) {
        store.edit { prefs ->
            val current = parseOrThrow(prefs[Keys.RECENT_JSON])
            val next = current.map { if (it.id == entry.id) entry else it }
            val with = if (next.any { it.id == entry.id }) next else listOf(entry) + next
            prefs[Keys.RECENT_JSON] = gson.toJson(with)
        }
    }

    suspend fun mergeRemote(items: List<DiveEditorRecentEntry>) {
        store.edit { prefs ->
            val current = parseOrThrow(prefs[Keys.RECENT_JSON])
            val byId = current.associateBy { it.id }.toMutableMap()
            for (item in items) {
                val existing = byId[item.id]
                byId[item.id] = (existing ?: item).copy(
                    remoteId = item.remoteId ?: existing?.remoteId,
                    remoteMediaPath = item.remoteMediaPath ?: existing?.remoteMediaPath,
                    remoteThumbnailPath = item.remoteThumbnailPath ?: existing?.remoteThumbnailPath,
                    source = item.source.ifBlank { existing?.source ?: "offline" },
                    needsSync = false,
                    uri = existing?.uri?.takeIf { it.isNotBlank() } ?: item.uri,
                    kind = if (existing != null) existing.kind else item.kind,
                    createdAtEpochMs = existing?.createdAtEpochMs ?: item.createdAtEpochMs,
                )
            }
            val next = byId.values.sortedByDescending { it.createdAtEpochMs }.take(60)
            prefs[Keys.RECENT_JSON] = gson.toJson(next)
        }
    }

    suspend fun delete(uri: String): DiveEditorRecentEntry? {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return null
        var removed: DiveEditorRecentEntry? = null
        store.edit { prefs ->
            val current = parseOrThrow(prefs[Keys.RECENT_JSON])
            removed = current.find { it.uri == trimmed || it.remoteMediaPath == trimmed }
            val next = current.filter { it.uri != trimmed && it.remoteMediaPath != trimmed }
            prefs[Keys.RECENT_JSON] = gson.toJson(next)
        }
        runCatching {
            val parsed = Uri.parse(trimmed)
            if (parsed.scheme == "file") {
                val f = File(parsed.path ?: return@runCatching)
                if (f.exists()) f.delete()
            }
        }
        return removed
    }

    /**
     * Wipe gallery index + local file:// exports so the next account cannot see
     * or re-upload prior processing media (logout / account-switch hygiene).
     */
    suspend fun clearAll() {
        val entries = runCatching { recentEntries.first() }.getOrElse { emptyList() }
        store.edit { prefs ->
            prefs.remove(Keys.RECENT_JSON)
        }
        for (entry in entries) {
            runCatching {
                val parsed = Uri.parse(entry.uri)
                if (parsed.scheme == "file") {
                    val f = File(parsed.path ?: return@runCatching)
                    if (f.exists()) f.delete()
                }
            }
        }
    }

    suspend fun findByUri(uri: String): DiveEditorRecentEntry? {
        val trimmed = uri.trim()
        return recentEntries.first().find {
            it.uri == trimmed || it.remoteMediaPath == trimmed || it.remoteId == trimmed
        }
    }

    /**
     * Missing / blank → empty. Corrupt JSON → throw so callers cannot
     * read-modify-write `[]` over a full processing gallery.
     */
    private fun parseOrThrow(raw: String?): List<DiveEditorRecentEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val el = JsonParser.parseString(raw)
            if (!el.isJsonArray) {
                throw IllegalStateException("Corrupt dive editor recent cache")
            }
            val arr: JsonArray = el.asJsonArray
            if (arr.size() == 0) return emptyList()
            if (arr[0].isJsonPrimitive) {
                arr.mapNotNull { item ->
                    val uri = item.asString?.trim().orEmpty()
                    if (uri.isEmpty()) null
                    else DiveEditorRecentEntry(
                        id = UUID.nameUUIDFromBytes(uri.toByteArray()).toString(),
                        uri = uri,
                        kind = inferKind(uri),
                        needsSync = true,
                    )
                }
            } else {
                gson.fromJson<List<DiveEditorRecentEntry>>(raw, listType) ?: emptyList()
            }
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("Corrupt dive editor recent cache", e)
        }
    }

    private fun inferKind(uri: String): String {
        val ext = uri.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return if (ext in setOf("mp4", "mov", "m4v", "3gp", "avi")) "video" else "image"
    }

    private object Keys {
        val RECENT_JSON = stringPreferencesKey("recent_uris_json")
    }
}

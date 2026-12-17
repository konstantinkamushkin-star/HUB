package com.divehub.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.divehub.app.services.PhotoEnhancementJob
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.photoEnhancementJobDataStore by preferencesDataStore("photo_enhancement_jobs")

class PhotoEnhancementJobStore(
    context: Context,
    private val gson: Gson = Gson(),
) {
    private val store = context.applicationContext.photoEnhancementJobDataStore
    private val listType = object : TypeToken<List<PhotoEnhancementJob>>() {}.type

    /**
     * Display-only: corrupt JSON appears as empty. Write paths use [parseOrThrow]
     * so a failed decode cannot be rewritten as `[]` and wipe the queue.
     */
    val jobs: Flow<List<PhotoEnhancementJob>> = store.data.map { prefs ->
        try {
            parseOrThrow(prefs[Keys.JOBS_JSON])
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveAll(jobs: List<PhotoEnhancementJob>) {
        // Refuse to overwrite a corrupt blob with a fresh list (would look like a wipe).
        store.edit { prefs ->
            parseOrThrow(prefs[Keys.JOBS_JSON])
            prefs[Keys.JOBS_JSON] = gson.toJson(jobs)
        }
    }

    suspend fun upsert(job: PhotoEnhancementJob) {
        store.edit { prefs ->
            val current = parseOrThrow(prefs[Keys.JOBS_JSON])
            val next = listOf(job) + current.filter { it.id != job.id }
            prefs[Keys.JOBS_JSON] = gson.toJson(next)
        }
    }

    suspend fun update(jobId: String, transform: (PhotoEnhancementJob) -> PhotoEnhancementJob) {
        store.edit { prefs ->
            val current = parseOrThrow(prefs[Keys.JOBS_JSON])
            val next = current.map { if (it.id == jobId) transform(it) else it }
            prefs[Keys.JOBS_JSON] = gson.toJson(next)
        }
    }

    suspend fun find(jobId: String): PhotoEnhancementJob? {
        val json = store.data.map { it[Keys.JOBS_JSON] }.first()
        return parseOrThrow(json).find { it.id == jobId }
    }

    /**
     * Missing / blank → empty. Corrupt JSON → throw so callers cannot
     * read-modify-write `[]` over a full job queue.
     */
    private fun parseOrThrow(raw: String?): List<PhotoEnhancementJob> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            gson.fromJson<List<PhotoEnhancementJob>>(raw, listType) ?: emptyList()
        } catch (e: JsonSyntaxException) {
            throw IllegalStateException("Corrupt photo enhancement job queue", e)
        } catch (e: Exception) {
            throw IllegalStateException("Corrupt photo enhancement job queue", e)
        }
    }

    private object Keys {
        val JOBS_JSON = stringPreferencesKey("jobs_json")
    }
}

package com.divehub.app.data.local

import android.net.Uri
import androidx.core.net.toUri
import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.data.remote.dto.ExploreItemKind
import com.google.gson.annotations.SerializedName
import java.io.File
import java.time.LocalDate

/**
 * Form draft for Add Dive Log (parity slice with iOS `DiveLogDraft`).
 * Photos are copied under app files so process death does not drop them.
 * Offline create/queue (after Save) lives in [OfflineDiveLogQueueStore].
 */
data class AddDiveLogDraft(
    @SerializedName("date") val date: String = LocalDate.now().toString(),
    @SerializedName("timeText") val timeText: String = "",
    @SerializedName("customTitle") val customTitle: String = "",
    @SerializedName("locationFree") val locationFree: String = "",
    @SerializedName("duration") val duration: String = "0",
    @SerializedName("maxDepth") val maxDepth: String = "0",
    @SerializedName("avgDepth") val avgDepth: String = "0",
    @SerializedName("temp") val temp: String = "",
    @SerializedName("visibility") val visibility: String = "",
    @SerializedName("current") val current: String = "",
    @SerializedName("notes") val notes: String = "",
    @SerializedName("selectedSpecies") val selectedSpecies: List<String> = emptyList(),
    @SerializedName("publishToFeed") val publishToFeed: Boolean = false,
    @SerializedName("manualLatitude") val manualLatitude: Double? = null,
    @SerializedName("manualLongitude") val manualLongitude: Double? = null,
    @SerializedName("diveSiteId") val diveSiteId: String? = null,
    @SerializedName("diveSiteName") val diveSiteName: String? = null,
    @SerializedName("diveSiteLat") val diveSiteLat: Double? = null,
    @SerializedName("diveSiteLng") val diveSiteLng: Double? = null,
    @SerializedName("diveCenterId") val diveCenterId: String? = null,
    @SerializedName("diveCenterName") val diveCenterName: String? = null,
    /** Absolute local file paths for draft JPEGs (survives process death). */
    @SerializedName("localPhotoPaths") val localPhotoPaths: List<String> = emptyList(),
) {
    fun hasMeaningfulInput(): Boolean {
        return customTitle.isNotBlank() ||
            locationFree.isNotBlank() ||
            !diveSiteId.isNullOrBlank() ||
            (maxDepth.toDoubleOrNull() ?: 0.0) > 0.0 ||
            (avgDepth.toDoubleOrNull() ?: 0.0) > 0.0 ||
            (duration.toIntOrNull() ?: 0) > 0 ||
            temp.isNotBlank() ||
            visibility.isNotBlank() ||
            current.isNotBlank() ||
            notes.isNotBlank() ||
            selectedSpecies.isNotEmpty() ||
            manualLatitude != null ||
            manualLongitude != null ||
            localPhotoPaths.isNotEmpty()
    }

    fun photoUris(): List<Uri> =
        localPhotoPaths.mapNotNull { path ->
            val f = File(path)
            if (f.isFile && f.length() > 0L) f.toUri() else null
        }

    fun toDiveSiteStub(): ExploreDiveSite? {
        val id = diveSiteId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val name = diveSiteName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return ExploreDiveSite(
            id = id,
            name = name,
            description = "",
            country = "",
            region = "",
            latitude = diveSiteLat ?: 0.0,
            longitude = diveSiteLng ?: 0.0,
            diveType = "",
            difficulty = "",
            depthMax = 0.0,
            depthAvg = 0.0,
            rating = 0.0,
            reviewCount = 0,
            kind = ExploreItemKind.DIVE_SITE,
        )
    }

    fun toDiveCenterStub(): ExploreDiveSite? {
        val id = diveCenterId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val name = diveCenterName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return ExploreDiveSite(
            id = id,
            name = name,
            description = "",
            country = "",
            region = "",
            latitude = 0.0,
            longitude = 0.0,
            diveType = "",
            difficulty = "",
            depthMax = 0.0,
            depthAvg = 0.0,
            rating = 0.0,
            reviewCount = 0,
            kind = ExploreItemKind.DIVE_CENTER,
        )
    }
}

class AddDiveLogDraftStore(private val graph: AppGraph) {
    private val gson get() = graph.gson
    private val appContext get() = graph.application

    suspend fun load(): AddDiveLogDraft? {
        val raw = graph.tokenStore.getAddDiveLogDraftJson() ?: return null
        return runCatching { gson.fromJson(raw, AddDiveLogDraft::class.java) }.getOrNull()
    }

    /**
     * Persist form fields + copy photo bytes into a stable draft directory.
     * Replaces any previous draft photo dir.
     */
    suspend fun save(draft: AddDiveLogDraft, photoUris: List<Uri> = emptyList()) {
        val paths = persistPhotos(photoUris)
        val withPhotos = draft.copy(localPhotoPaths = paths)
        if (!withPhotos.hasMeaningfulInput()) {
            clear()
            return
        }
        graph.tokenStore.setAddDiveLogDraftJson(gson.toJson(withPhotos))
    }

    suspend fun clear() {
        graph.tokenStore.setAddDiveLogDraftJson(null)
        runCatching { draftPhotoDir().deleteRecursively() }
    }

    private fun persistPhotos(uris: List<Uri>): List<String> {
        if (uris.isEmpty()) {
            runCatching { draftPhotoDir().deleteRecursively() }
            return emptyList()
        }
        // Stage into a temp dir then swap — never wipe [finalDir] until staging succeeded.
        val staging = File(appContext.filesDir, "add_dive_log_draft/${DRAFT_DIR_ID}_staging")
        runCatching { staging.deleteRecursively() }
        if (!staging.mkdirs() && !staging.isDirectory) {
            error(
                appContext.getString(
                    com.divehub.app.R.string.logbook_offline_photo_copy_failed,
                ),
            )
        }
        val wanted = uris.take(10)
        val out = mutableListOf<String>()
        var copyFailed = false
        wanted.forEachIndexed { index, uri ->
            val ok = runCatching {
                val dest = File(staging, "photo_$index.jpg")
                val srcPath = uri.path
                if (uri.scheme == "file" && !srcPath.isNullOrBlank()) {
                    val src = File(srcPath)
                    if (src.isFile && src.length() > 0L) {
                        src.copyTo(dest, overwrite = true)
                        if (dest.length() > 0L) {
                            out.add(dest.absolutePath)
                            return@runCatching true
                        }
                    }
                }
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: return@runCatching false
                if (dest.length() > 0L) {
                    out.add(dest.absolutePath)
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
            if (!ok) copyFailed = true
        }
        if (copyFailed || out.size != wanted.size) {
            runCatching { staging.deleteRecursively() }
            // Keep any previously persisted draft photos; do not return empty.
            error(
                appContext.getString(
                    com.divehub.app.R.string.logbook_offline_photo_copy_failed,
                ),
            )
        }
        val finalDir = draftPhotoDir()
        if (!staging.renameTo(finalDir)) {
            // Cross-filesystem rename can fail — copy files then drop staging.
            runCatching { finalDir.deleteRecursively() }
            if (!finalDir.mkdirs() && !finalDir.isDirectory) {
                runCatching { staging.deleteRecursively() }
                error(
                    appContext.getString(
                        com.divehub.app.R.string.logbook_offline_photo_copy_failed,
                    ),
                )
            }
            staging.listFiles()?.forEach { f ->
                f.copyTo(File(finalDir, f.name), overwrite = true)
            }
            runCatching { staging.deleteRecursively() }
        }
        return (finalDir.listFiles() ?: emptyArray())
            .filter { it.isFile && it.length() > 0L }
            .sortedBy { it.name }
            .map { it.absolutePath }
    }

    private fun draftPhotoDir(): File =
        File(appContext.filesDir, "add_dive_log_draft/${DRAFT_DIR_ID}")

    companion object {
        /** Single active form draft slot (not a queue entry). */
        private const val DRAFT_DIR_ID = "current"
    }
}

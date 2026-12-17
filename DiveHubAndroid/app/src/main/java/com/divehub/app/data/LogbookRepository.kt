package com.divehub.app.data

import android.content.Context
import android.net.Uri
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.local.OfflineDiveLogQueueStore
import com.divehub.app.data.local.OfflinePendingDiveLog
import com.divehub.app.data.remote.dto.CreateDiveLogRequest
import com.divehub.app.data.remote.dto.DiveLogDto
import com.divehub.app.util.DiveLogTitle
import com.divehub.app.util.UserFacingError
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

data class CreateDiveResult(
    val log: DiveLogDto,
    /** Non-null when the dive saved but feed publish failed. */
    val feedPublishWarning: String? = null,
    /** True when create failed on network and was queued locally. */
    val savedOffline: Boolean = false,
)

data class OfflineFlushResult(
    val syncedCount: Int = 0,
    val failedCount: Int = 0,
    /** User-facing message when at least one pending create failed to sync. */
    val syncError: String? = null,
    /** Non-null when at least one synced dive requested feed publish and it failed. */
    val feedPublishWarning: String? = null,
)

private data class FlushOneOutcome(
    val log: DiveLogDto,
    val feedPublishFailed: Boolean = false,
    /** Server dive id when dive create succeeded but feed publish still needs retry. */
    val syncedDiveLogIdForFeedRetry: String? = null,
)

class LogbookRepository(private val graph: AppGraph) {
    private val queue get() = graph.offlineDiveLogQueue

    suspend fun list(): List<DiveLogDto> = graph.diveLogsApi().list()

    /**
     * Pending offline creates merged for UI (never replace remote list with queue alone).
     * Only current-user owned rows — ownerless/foreign must not appear as syncable pending.
     */
    suspend fun loadOfflinePendingDtos(): List<DiveLogDto> {
        val currentUserId = AuthRepository(graph).cachedUser()?.id?.trim()?.takeIf { it.isNotEmpty() }
        return queue.loadPendingDiveCreates()
            .filter { entry ->
                val owner = entry.ownerUserId?.trim()?.takeIf { it.isNotEmpty() }
                currentUserId != null && owner == currentUserId
            }
            .map { it.toDiveLogDto() }
    }

    /**
     * Merge remote + pending offline by id. Pending fills gaps only — never wipe a full
     * remote list with a tiny offline snapshot (iOS LogbookViewModel merge rule).
     */
    fun mergeWithOffline(remote: List<DiveLogDto>, offline: List<DiveLogDto>): List<DiveLogDto> {
        if (offline.isEmpty()) return remote
        if (remote.isEmpty()) return offline
        val byId = LinkedHashMap<String, DiveLogDto>()
        for (log in remote) byId[log.id] = log
        for (pending in offline) {
            if (!byId.containsKey(pending.id)) byId[pending.id] = pending
        }
        return byId.values.sortedByDescending { it.date }
    }

    suspend fun delete(logId: String) {
        val pending = queue.loadPending()
        val pendingOnly = pending.any { it.id == logId && it.syncedDiveLogId.isNullOrBlank() }
        if (pendingOnly) {
            queue.remove(logId)
            return
        }
        graph.diveLogsApi().delete(logId)
        // Explicit purge — silent rewrite failures used to resurrect deleted logs on merge.
        // Also drop feed-only retry rows keyed by client id but pointing at this server dive.
        runCatching { queue.remove(logId) }
        pending.filter { it.syncedDiveLogId == logId || it.id == logId }
            .forEach { runCatching { queue.remove(it.id) } }
    }

    /**
     * Upload pending offline creates. Surfaces failures; does not silently drop entries.
     */
    suspend fun flushOfflineQueue(context: Context): OfflineFlushResult {
        val pending = try {
            queue.loadPending()
        } catch (e: IllegalStateException) {
            // Corrupt queue — never treat as empty success.
            return OfflineFlushResult(
                failedCount = 1,
                syncError = context.applicationContext.let { UserFacingError.message(it, e) },
            )
        }
        if (pending.isEmpty()) return OfflineFlushResult()
        val currentUserId = AuthRepository(graph).cachedUser()?.id
        var synced = 0
        var failed = 0
        var lastError: String? = null
        var feedPublishFailed = false
        for (entry in pending) {
            // Never upload another account's queue or ownerless legacy rows —
            // count/fail/surface so flush cannot look clean while UI still merges them.
            val owner = entry.ownerUserId?.trim()?.takeIf { it.isNotEmpty() }
            if (currentUserId == null) {
                failed++
                lastError = context.getString(R.string.logbook_offline_sync_failed)
                break
            }
            if (owner == null) {
                failed++
                val msg = context.getString(R.string.logbook_offline_ownerless)
                lastError = msg
                queue.upsert(entry.copy(lastSyncError = msg, needsSync = true))
                continue
            }
            if (owner != currentUserId) {
                failed++
                val msg = context.getString(R.string.logbook_offline_wrong_owner)
                lastError = msg
                queue.upsert(entry.copy(lastSyncError = msg, needsSync = true))
                continue
            }
            val result = runCatching { flushOne(context, entry) }
            if (result.isSuccess) {
                val outcome = result.getOrThrow()
                if (outcome.feedPublishFailed) {
                    // Dive is on the server — keep a feed-only retry row; do not drop publish forever.
                    feedPublishFailed = true
                    val feedWarn = context.getString(R.string.logbook_feed_publish_failed)
                    queue.upsert(
                        entry.copy(
                            syncedDiveLogId = outcome.syncedDiveLogIdForFeedRetry
                                ?: outcome.log.id,
                            lastSyncError = feedWarn,
                            needsSync = true,
                            localPhotoPaths = emptyList(),
                        ),
                    )
                } else {
                    queue.remove(entry.id)
                    synced++
                }
            } else {
                failed++
                val err = result.exceptionOrNull()
                val msg = context.applicationContext.let { UserFacingError.message(it, err) }
                lastError = msg
                queue.upsert(entry.copy(lastSyncError = msg, needsSync = true))
                // Stop early on network — remaining will retry later.
                if (UserFacingError.isNetworkLike(err)) break
            }
        }
        return OfflineFlushResult(
            syncedCount = synced,
            failedCount = failed,
            syncError = lastError?.takeIf { failed > 0 },
            feedPublishWarning = context.getString(R.string.logbook_feed_publish_failed)
                .takeIf { feedPublishFailed },
        )
    }

    private suspend fun flushOne(context: Context, entry: OfflinePendingDiveLog): FlushOneOutcome {
        val existingServerId = entry.syncedDiveLogId?.trim()?.takeIf { it.isNotEmpty() }
        val created: DiveLogDto
        val photos: List<String>
        if (existingServerId != null) {
            // Dive already synced — feed-only retry (no re-upload / no duplicate create).
            created = DiveLogDto(id = existingServerId, date = entry.date, duration = entry.duration, maxDepth = entry.maxDepth)
            photos = emptyList()
        } else {
            // Missing local files must fail honestly — never create without the photos the user attached.
            photos = entry.localPhotoPaths.map { path ->
                val file = File(path)
                if (!file.exists() || file.length() == 0L) {
                    error(context.getString(R.string.logbook_offline_photo_missing))
                }
                uploadMediaFile(file)
            }
            created = graph.diveLogsApi().create(
                CreateDiveLogRequest(
                    date = entry.date,
                    duration = entry.duration,
                    maxDepth = entry.maxDepth,
                    averageDepth = entry.averageDepth,
                    waterTemperature = entry.waterTemperature,
                    visibility = entry.visibility,
                    current = entry.current,
                    diveType = entry.diveType,
                    notes = entry.notes,
                    photoUrls = photos.takeIf { it.isNotEmpty() },
                    startTime = entry.startTime,
                    endTime = entry.endTime,
                    title = entry.title,
                    locationName = entry.locationName,
                    diveSiteId = asUuidOrNull(entry.diveSiteId),
                    diveCenterId = asUuidOrNull(entry.diveCenterId),
                    buddy = entry.buddy,
                    fishSpecies = entry.fishSpecies,
                    latitude = entry.latitude,
                    longitude = entry.longitude,
                    isPublished = entry.isPublished,
                    clientRequestId = entry.id,
                ),
            )
        }
        var feedPublishFailed = false
        if (entry.isPublished) {
            val feedResult = runCatching {
                graph.feedApi().createPost(
                    com.divehub.app.data.remote.dto.CreateFeedPostRequest(
                        type = "dive",
                        content = entry.notes?.trim()?.takeIf { it.isNotBlank() }
                            ?: entry.title?.takeIf { it.isNotBlank() },
                        photos = photos.takeIf { it.isNotEmpty() },
                        diveLogId = created.id,
                    ),
                )
            }
            feedPublishFailed = feedResult.isFailure
        }
        runCatching {
            com.divehub.app.services.AchievementRefresh.reevaluate(
                context = context.applicationContext,
                graph = graph,
                showPopups = true,
            )
        }
        return FlushOneOutcome(
            log = created,
            feedPublishFailed = feedPublishFailed,
            syncedDiveLogIdForFeedRetry = created.id.takeIf { feedPublishFailed },
        )
    }

    suspend fun create(
        date: LocalDate,
        durationMin: Int,
        maxDepth: Double,
        avgDepth: Double?,
        temp: Double?,
        visibility: Double?,
        current: String?,
        diveType: String?,
        notes: String?,
        photoUris: List<Uri>,
        context: Context,
        startTime: String? = null,
        title: String? = null,
        locationName: String? = null,
        diveSiteId: String? = null,
        diveCenterId: String? = null,
        buddy: String? = null,
        fishSpecies: List<String>? = null,
        isPublished: Boolean = false,
        latitude: Double? = null,
        longitude: Double? = null,
    ): CreateDiveResult {
        val place = locationName?.trim()?.takeIf { it.isNotBlank() }
        val resolvedTitle = DiveLogTitle.resolve(
            customTitle = title,
            reefOrSite = place,
            date = date,
        )
        val (startTimeIso, endTimeIso) = resolveStartEndIso(date, startTime, durationMin)
        val coords = sanitizeCoords(latitude, longitude)
        val dateStr = date.format(DateTimeFormatter.ISO_DATE)
        val species = fishSpecies?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
        // Stable idempotency key: online create + offline queue share the same UUID so a
        // timeout after server success cannot duplicate on flush.
        val clientRequestId = OfflineDiveLogQueueStore.newLocalId()

        try {
            val photos = photoUris.map { uploadMedia(context, it) }
            val created = graph.diveLogsApi().create(
                CreateDiveLogRequest(
                    date = dateStr,
                    duration = durationMin,
                    maxDepth = maxDepth,
                    averageDepth = avgDepth,
                    waterTemperature = temp,
                    visibility = visibility,
                    current = current?.takeIf { it.isNotBlank() },
                    diveType = diveType?.takeIf { it.isNotBlank() },
                    notes = notes?.takeIf { it.isNotBlank() },
                    photoUrls = photos.takeIf { it.isNotEmpty() },
                    startTime = startTimeIso,
                    endTime = endTimeIso,
                    title = resolvedTitle,
                    locationName = place,
                    diveSiteId = asUuidOrNull(diveSiteId),
                    diveCenterId = asUuidOrNull(diveCenterId),
                    buddy = buddy?.trim()?.takeIf { it.isNotBlank() },
                    fishSpecies = species,
                    latitude = coords?.first,
                    longitude = coords?.second,
                    isPublished = isPublished,
                    clientRequestId = clientRequestId,
                ),
            )
            var feedPublishWarning: String? = null
            if (isPublished) {
                runCatching {
                    graph.feedApi().createPost(
                        com.divehub.app.data.remote.dto.CreateFeedPostRequest(
                            type = "dive",
                            content = notes?.trim()?.takeIf { it.isNotBlank() }
                                ?: resolvedTitle.takeIf { it.isNotBlank() },
                            photos = photos.takeIf { it.isNotEmpty() },
                            diveLogId = created.id,
                        ),
                    )
                }.onFailure {
                    feedPublishWarning = context.getString(R.string.logbook_feed_publish_failed)
                    // Enqueue feed-only retry so a failed publish is not permanently dropped.
                    val ownerUserId = AuthRepository(graph).cachedUser()?.id
                    runCatching {
                        queue.upsert(
                            OfflinePendingDiveLog(
                                id = clientRequestId,
                                date = dateStr,
                                duration = durationMin,
                                maxDepth = maxDepth,
                                averageDepth = avgDepth,
                                waterTemperature = temp,
                                visibility = visibility,
                                current = current?.takeIf { it.isNotBlank() },
                                diveType = diveType?.takeIf { it.isNotBlank() },
                                notes = notes?.takeIf { it.isNotBlank() },
                                title = resolvedTitle,
                                locationName = place,
                                diveSiteId = asUuidOrNull(diveSiteId),
                                diveCenterId = asUuidOrNull(diveCenterId),
                                buddy = buddy?.trim()?.takeIf { it.isNotBlank() },
                                startTime = startTimeIso,
                                endTime = endTimeIso,
                                fishSpecies = species,
                                latitude = coords?.first,
                                longitude = coords?.second,
                                isPublished = true,
                                localPhotoPaths = emptyList(),
                                needsSync = true,
                                lastSyncError = feedPublishWarning,
                                ownerUserId = ownerUserId,
                                syncedDiveLogId = created.id,
                            ),
                        )
                    }
                }
            }
            runCatching {
                com.divehub.app.services.AchievementRefresh.reevaluate(
                    context = context.applicationContext,
                    graph = graph,
                    showPopups = true,
                )
            }
            return CreateDiveResult(log = created, feedPublishWarning = feedPublishWarning)
        } catch (e: Throwable) {
            if (!UserFacingError.isNetworkLike(e)) throw e
            // Network failed — offline persist must succeed or we report failure honestly.
            val localId = clientRequestId
            val localPhotos = try {
                queue.copyPhotosForPending(localId, photoUris)
            } catch (photoErr: Throwable) {
                throw IllegalStateException(
                    context.getString(R.string.logbook_offline_photo_copy_failed),
                    photoErr,
                )
            }
            val ownerUserId = AuthRepository(graph).cachedUser()?.id?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalStateException(context.getString(R.string.logbook_offline_ownerless))
            val pending = OfflinePendingDiveLog(
                id = localId,
                date = dateStr,
                duration = durationMin,
                maxDepth = maxDepth,
                averageDepth = avgDepth,
                waterTemperature = temp,
                visibility = visibility,
                current = current?.takeIf { it.isNotBlank() },
                diveType = diveType?.takeIf { it.isNotBlank() },
                notes = notes?.takeIf { it.isNotBlank() },
                title = resolvedTitle,
                locationName = place,
                diveSiteId = asUuidOrNull(diveSiteId),
                diveCenterId = asUuidOrNull(diveCenterId),
                buddy = buddy?.trim()?.takeIf { it.isNotBlank() },
                startTime = startTimeIso,
                endTime = endTimeIso,
                fishSpecies = species,
                latitude = coords?.first,
                longitude = coords?.second,
                isPublished = isPublished,
                localPhotoPaths = localPhotos,
                needsSync = true,
                ownerUserId = ownerUserId,
            )
            try {
                queue.upsert(pending)
            } catch (persistError: Throwable) {
                throw persistError
            }
            return CreateDiveResult(
                log = pending.toDiveLogDto(),
                savedOffline = true,
            )
        }
    }

    private suspend fun uploadMedia(context: Context, uri: Uri): String {
        val resolver = context.contentResolver
        val input = resolver.openInputStream(uri) ?: error("Cannot read image")
        val temp = File.createTempFile("dive_log_", ".jpg", context.cacheDir)
        temp.outputStream().use { out -> input.use { it.copyTo(out) } }
        return try {
            uploadMediaFile(temp)
        } finally {
            temp.delete()
        }
    }

    private suspend fun uploadMediaFile(file: File): String {
        val body = file.asRequestBody("image/*".toMediaType())
        val part = MultipartBody.Part.createFormData("file", file.name, body)
        val res = graph.diveLogsApi().uploadMedia(part)
        return res.path ?: res.url ?: error("Upload failed")
    }

    companion object {
        private val hhmmRegex =
            Regex("""^([01]?\d|2[0-3]):([0-5]\d)(?::([0-5]\d))?$""")

        /** Convert UI time (`HH:mm`) + dive date → UTC ISO instant; skip invalid values. */
        fun resolveStartEndIso(
            date: LocalDate,
            startTime: String?,
            durationMin: Int,
            zone: ZoneId = ZoneId.systemDefault(),
        ): Pair<String?, String?> {
            val raw = startTime?.trim()?.takeIf { it.isNotEmpty() } ?: return null to null
            if (raw.contains('T')) {
                return raw to null
            }
            val match = hhmmRegex.matchEntire(raw) ?: return null to null
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].toInt()
            val second = match.groupValues[3].takeIf { it.isNotEmpty() }?.toInt() ?: 0
            val startLocal = LocalDateTime.of(date, LocalTime.of(hour, minute, second))
            val startInstant = startLocal.atZone(zone).toInstant()
            val startIso = DateTimeFormatter.ISO_INSTANT.format(startInstant)
            val endIso = if (durationMin > 0) {
                DateTimeFormatter.ISO_INSTANT.format(startInstant.plusSeconds(durationMin * 60L))
            } else {
                null
            }
            return startIso to endIso
        }

        fun asUuidOrNull(raw: String?): String? {
            val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return try {
                UUID.fromString(value).toString()
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        /** Drop invalid / zero placeholders so we never persist 0,0 as a real pin. */
        fun sanitizeCoords(latitude: Double?, longitude: Double?): Pair<Double, Double>? {
            val lat = latitude ?: return null
            val lng = longitude ?: return null
            if (!lat.isFinite() || !lng.isFinite()) return null
            if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) return null
            if (lat == 0.0 && lng == 0.0) return null
            return lat to lng
        }
    }
}

package com.divehub.app.data

import com.divehub.app.AppGraph
import com.divehub.app.data.local.UserLastLocationStore
import com.divehub.app.ui.explore.getLastKnownLocationForExplore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Records and uploads last-known coordinates when location sharing is enabled. */
class LocationSharingSync(private val graph: AppGraph) {
    private val store = UserLastLocationStore(graph.application)
    private val prefsRepo = ProfilePreferencesRepository(graph)
    private val socialRepo = SocialRepository(graph)

    @Volatile
    private var lastUploadAtMs: Long = 0

    @Volatile
    private var lastUploadedLat: Double = Double.NaN

    @Volatile
    private var lastUploadedLng: Double = Double.NaN

    @Volatile
    private var consecutiveUploadFailures: Int = 0

    @Volatile
    private var lastFailureToastAtMs: Long = 0

    private val _uploadErrors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Surfaced after repeated background GPS upload failures (not every transient blip). */
    val uploadErrors: SharedFlow<String> = _uploadErrors.asSharedFlow()

    fun record(latitude: Double, longitude: Double, accuracyMeters: Double?) {
        if (!latitude.isFinite() || !longitude.isFinite()) return
        store.save(latitude, longitude, accuracyMeters)
    }

    /**
     * Persist a GPS fix and, when sharing is on, push it to the server.
     * Used from Explore continuous updates (parity with iOS `ingest`).
     */
    suspend fun recordAndSyncIfEnabled(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Double?,
    ) {
        record(latitude, longitude, accuracyMeters)
        // syncIfEnabled already notes consecutive failures before rethrowing.
        runCatching { syncIfEnabled(force = false) }
    }

    /**
     * Upload last-known coordinates when sharing is on.
     * Failures throw so callers can roll back toggles on enable.
     */
    suspend fun syncIfEnabled(force: Boolean = true) {
        val prefs = prefsRepo.loadPrivacyPrefs()
        if (!prefs.shareLocation) return
        if (graph.tokenStore.getAccessToken().isNullOrBlank()) return

        val stored = store.load()
            ?: getLastKnownLocationForExplore(graph.application)?.let { (lat, lng) ->
                store.save(lat, lng, null)
                store.load()
            }
            ?: return

        if (!force && shouldSkipUpload(stored.latitude, stored.longitude)) return

        val source = if (System.currentTimeMillis() - stored.savedAtMs < 120_000) "live" else "last_known"
        try {
            socialRepo.reportLocation(
                lat = stored.latitude,
                lng = stored.longitude,
                accuracy = stored.accuracyMeters,
                source = source,
                shareLocation = true,
            )
            lastUploadAtMs = System.currentTimeMillis()
            lastUploadedLat = stored.latitude
            lastUploadedLng = stored.longitude
            consecutiveUploadFailures = 0
        } catch (e: Exception) {
            noteUploadFailure(e)
            throw e
        }
    }

    private fun noteUploadFailure(error: Throwable) {
        consecutiveUploadFailures += 1
        if (consecutiveUploadFailures < FAILURES_BEFORE_SURFACE) return
        val now = System.currentTimeMillis()
        if (now - lastFailureToastAtMs < SURFACE_COOLDOWN_MS) return
        lastFailureToastAtMs = now
        consecutiveUploadFailures = 0
        val detail = error.message?.takeIf { it.isNotBlank() }?.take(120)
        val msg = if (detail != null) {
            graph.application.getString(
                com.divehub.app.R.string.settings_location_upload_failed_detail,
                detail,
            )
        } else {
            graph.application.getString(com.divehub.app.R.string.settings_location_upload_failed)
        }
        _uploadErrors.tryEmit(msg)
    }

    private fun shouldSkipUpload(lat: Double, lng: Double): Boolean {
        if (!lastUploadedLat.isFinite() || !lastUploadedLng.isFinite()) return false
        val age = System.currentTimeMillis() - lastUploadAtMs
        if (age >= MIN_UPLOAD_INTERVAL_MS) return false
        return haversineMeters(lastUploadedLat, lastUploadedLng, lat, lng) < MIN_UPLOAD_DISTANCE_M
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    companion object {
        private const val MIN_UPLOAD_INTERVAL_MS = 15_000L
        private const val MIN_UPLOAD_DISTANCE_M = 40.0
        private const val FAILURES_BEFORE_SURFACE = 3
        private const val SURFACE_COOLDOWN_MS = 120_000L
    }
}

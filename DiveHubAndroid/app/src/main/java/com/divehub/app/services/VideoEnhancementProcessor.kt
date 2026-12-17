package com.divehub.app.services

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import com.divehub.app.data.diveeditor.CardLookProfile
import com.divehub.app.data.diveeditor.DiveEditorPhotoRepository
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

/**
 * Chooses UVM (server) vs on-device Bech by network cost, battery, and clip size.
 * Offline path always keeps original audio (Media3 AAC).
 */
object VideoEnhancementProcessor {

    suspend fun process(
        context: Context,
        source: Uri,
        output: File,
        repo: DiveEditorPhotoRepository,
        onProgress: (Float, Int) -> Unit,
    ): String {
        val durationSec = probeDurationSec(context, source)
        val fileBytes = probeFileBytes(context, source)
        val preferOffline = VideoProcessingRoute.preferOffline(context, durationSec, fileBytes)

        if (!preferOffline) {
            try {
                onProgress(0.08f, maxOf(60, (durationSec * 2.6).toInt()))
                val prepared = FeedVideoPrep.prepareForUnderwaterUpload(context, source)
                try {
                    val bytes = prepared.readBytes()
                    onProgress(0.14f, maxOf(45, (durationSec * 2.4).toInt()))
                    val profile = CardLookProfile.default
                    val enhanced = VideoProcessProgressChaos.whileRunning(
                        sourceDurationSec = durationSec,
                        onProgress = onProgress,
                    ) {
                        repo.processVideoUnderwaterVisionModule(
                            videoMp4 = bytes,
                            engine = profile.engine,
                        )
                    }
                    if (output.exists()) output.delete()
                    output.outputStream().use { it.write(enhanced) }
                    onProgress(1f, 0)
                    if (output.exists() && output.length() > 0L) return "server"
                } finally {
                    prepared.delete()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (output.exists()) output.delete()
            }
        }

        BechUnderwaterVideoProcessor.process(context, source, output, onProgress)
        if (output.exists() && output.length() > 0L) return "offline"
        error("video processing failed")
    }

    private fun probeDurationSec(context: Context, source: Uri): Double {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, source)
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            maxOf(8.0, ms / 1000.0)
        } catch (_: Throwable) {
            30.0
        } finally {
            runCatching { r.release() }
        }
    }

    private fun probeFileBytes(context: Context, source: Uri): Long {
        return try {
            context.contentResolver.openFileDescriptor(source, "r")?.use { it.statSize } ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }
}

object VideoProcessingRoute {
    fun preferOffline(context: Context, durationSec: Double, fileBytes: Long): Boolean {
        val app = context.applicationContext
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return true
        }

        val (level, charging) = battery(app)
        if (level in 0..11 && !charging) return true

        val wifiOrEthernet =
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val expensive = !wifiOrEthernet || metered

        if (expensive && fileBytes > 80L * 1024 * 1024) return true
        return false
    }

    private fun battery(context: Context): Pair<Int, Boolean> {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging =
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        return level to charging
    }
}

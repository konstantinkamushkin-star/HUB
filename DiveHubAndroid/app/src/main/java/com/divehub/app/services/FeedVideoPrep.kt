package com.divehub.app.services

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Compress feed video uploads under Nest `/api/media/upload` video limit.
 * Branding (“colored by DiveHub”) is applied on the backend after enhance.
 */
@OptIn(UnstableApi::class)
object FeedVideoPrep {

    const val MAX_FEED_UPLOAD_BYTES = 90L * 1024L * 1024L
    private const val TARGET_BITRATE = 2_500_000

    /**
     * Returns a local MP4 suitable for feed upload (≤720p H.264 when needed).
     * Falls back to a copy of the input if transform fails.
     */
    suspend fun prepareForFeedUpload(context: Context, source: Uri): File = withContext(Dispatchers.IO) {
        val copyOnly = File(context.cacheDir, "feed_video_raw_${System.currentTimeMillis()}.mp4")
        context.contentResolver.openInputStream(source)?.use { input ->
            copyOnly.outputStream().use { input.copyTo(it) }
        } ?: error("Unable to read video")
        if (copyOnly.length() in 1..MAX_FEED_UPLOAD_BYTES) {
            return@withContext copyOnly
        }

        val out = File(context.cacheDir, "feed_video_${System.currentTimeMillis()}.mp4")
        val ok = runCatching {
            transform(
                context = context,
                source = source,
                output = out,
                shortSide = 720,
                bitrate = TARGET_BITRATE,
            )
        }.getOrDefault(false)
        if (ok && out.exists() && out.length() > 0L) {
            copyOnly.delete()
            if (out.length() <= MAX_FEED_UPLOAD_BYTES) return@withContext out
            val low = File(context.cacheDir, "feed_video_low_${System.currentTimeMillis()}.mp4")
            val lowOk = runCatching {
                transform(
                    context = context,
                    source = source,
                    output = low,
                    shortSide = 540,
                    bitrate = 1_200_000,
                )
            }.getOrDefault(false)
            if (lowOk && low.exists() && low.length() > 0L) {
                out.delete()
                return@withContext low
            }
            low.delete()
            return@withContext out
        }
        out.delete()
        copyOnly
    }

    /**
     * Prep for UVM: avoid heavy recompress on typical 1080p phone clips — OpenCV
     * downscale on the server keeps Bech histograms intact. Re-encode only when
     * the file is very large (4K / high bitrate).
     */
    suspend fun prepareForUnderwaterUpload(context: Context, source: Uri): File = withContext(Dispatchers.IO) {
        val copyOnly = File(context.cacheDir, "uvm_video_raw_${System.currentTimeMillis()}.mp4")
        context.contentResolver.openInputStream(source)?.use { input ->
            copyOnly.outputStream().use { input.copyTo(it) }
        } ?: error("Unable to read video")
        val softCap = 70L * 1024L * 1024L
        if (copyOnly.length() in 1..softCap) {
            return@withContext copyOnly
        }

        val out = File(context.cacheDir, "uvm_video_${System.currentTimeMillis()}.mp4")
        val ok = runCatching {
            transform(
                context = context,
                source = source,
                output = out,
                shortSide = 1080,
                bitrate = 8_000_000,
            )
        }.getOrDefault(false)
        if (ok && out.exists() && out.length() > 0L) {
            copyOnly.delete()
            return@withContext out
        }
        out.delete()
        copyOnly
    }

    private suspend fun transform(
        context: Context,
        source: Uri,
        output: File,
        shortSide: Int,
        bitrate: Int,
    ): Boolean = suspendCancellableCoroutine { cont ->
        if (output.exists()) output.delete()

        val edited = EditedMediaItem.Builder(MediaItem.fromUri(source))
            .setEffects(
                Effects(
                    /* audio= */ emptyList(),
                    listOf(Presentation.createForHeight(shortSide)),
                ),
            )
            .build()

        val encoderFactory = DefaultEncoderFactory.Builder(context.applicationContext)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder().setBitrate(bitrate).build(),
            )
            .build()

        val transformer = Transformer.Builder(context.applicationContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(
                object : Transformer.Listener {
                    override fun onCompleted(
                        composition: androidx.media3.transformer.Composition,
                        exportResult: ExportResult,
                    ) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onError(
                        composition: androidx.media3.transformer.Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
            )
            .build()

        cont.invokeOnCancellation {
            runCatching { transformer.cancel() }
        }

        try {
            transformer.start(edited, output.absolutePath)
        } catch (_: Throwable) {
            if (cont.isActive) cont.resume(false)
        }
    }
}

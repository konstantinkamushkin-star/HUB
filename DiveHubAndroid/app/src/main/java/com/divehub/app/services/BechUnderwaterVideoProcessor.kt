package com.divehub.app.services

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
object BechUnderwaterVideoProcessor {
    private const val SAMPLE_COUNT = 12
    private const val SAMPLE_MAX_SIDE = 1280
    private const val OFFLINE_MAX_SIDE = 1280
    private const val MAX_DURATION_MS = 60_050L

    suspend fun process(
        context: Context,
        source: Uri,
        output: File,
        onProgress: (Float, Int) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val originals = sampleFrames(context, source)
        onProgress(0.08f, 50)
        val matrix = BechUnderwaterColorCorrection.colorFilterMatrixFromBitmaps(originals)
            ?: error("Bech: no video frames")
        originals.forEach { it.recycle() }
        val cube = BechUnderwaterColorCorrection.lutCube(matrix)
        val (dw, dh) = displaySize(context, source)
        val (outW, outH) = outputSize(dw, dh)
        val overlay = if (outW > 0 && outH > 0) {
            ProcessedMediaBranding.overlayBitmap(context.applicationContext, outW, outH)
        } else {
            null
        }
        onProgress(0.18f, 40)
        try {
            export(context, source, output, cube, overlay, outW, outH, onProgress)
        } finally {
            overlay?.recycle()
        }
    }

    private fun outputSize(dw: Int, dh: Int): Pair<Int, Int> {
        if (dw <= 0 || dh <= 0) return 0 to 0
        val longEdge = max(dw, dh)
        if (longEdge <= OFFLINE_MAX_SIDE) return dw to dh
        val scale = OFFLINE_MAX_SIDE.toFloat() / longEdge
        val ow = ((dw * scale).toInt().coerceAtLeast(2) / 2) * 2
        val oh = ((dh * scale).toInt().coerceAtLeast(2) / 2) * 2
        return ow to oh
    }

    private fun sampleFrames(context: Context, source: Uri): List<Bitmap> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, source)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
            if (durationMs <= 0L) error("Bech: unreadable video")
            if (durationMs > MAX_DURATION_MS) error("video too long")
            val frames = ArrayList<Bitmap>(SAMPLE_COUNT)
            for (i in 0 until SAMPLE_COUNT) {
                val t = if (SAMPLE_COUNT == 1) 0L else durationMs * i / (SAMPLE_COUNT - 1)
                val raw = retriever.getFrameAtTime(t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: continue
                val scaled = scaleForSample(raw)
                if (scaled !== raw) raw.recycle()
                frames += scaled
            }
            frames
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun displaySize(context: Context, source: Uri): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, source)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val dw = if (rot == 90 || rot == 270) h else w
            val dh = if (rot == 90 || rot == 270) w else h
            dw to dh
        } catch (_: Throwable) {
            0 to 0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleForSample(src: Bitmap): Bitmap {
        val m = max(src.width, src.height)
        if (m <= SAMPLE_MAX_SIDE) return src
        val s = SAMPLE_MAX_SIDE.toFloat() / m
        val nw = (src.width * s).toInt().coerceAtLeast(1)
        val nh = (src.height * s).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, nw, nh, true)
    }

    private suspend fun export(
        context: Context,
        source: Uri,
        output: File,
        cube: Array<Array<IntArray>>,
        overlay: Bitmap?,
        outW: Int,
        outH: Int,
        onProgress: (Float, Int) -> Unit,
    ) {
        if (output.exists()) output.delete()
        suspendCancellableCoroutine { cont ->
            val videoEffects = buildList {
                if (outW > 0 && outH > 0) {
                    add(Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT))
                }
                add(LabLutGlEffect(cube))
                if (overlay != null) {
                    add(OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(overlay))))
                }
            }
            val edited = EditedMediaItem.Builder(MediaItem.fromUri(source))
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            val encoderFactory = DefaultEncoderFactory.Builder(context.applicationContext)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder().setBitrate(16_000_000).build(),
                )
                .build()

            var ticker: Job? = null
            val transformer = Transformer.Builder(context.applicationContext)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
                .addListener(
                    object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            ticker?.cancel()
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            ticker?.cancel()
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    },
                )
                .build()

            ticker = CoroutineScope(cont.context).launch {
                val holder = ProgressHolder()
                while (isActive) {
                    transformer.getProgress(holder)
                    val p = (holder.progress / 100f).coerceIn(0f, 1f)
                    onProgress(0.18f + 0.80f * p, ((1f - p) * 40).toInt())
                    delay(200)
                }
            }

            cont.invokeOnCancellation {
                ticker?.cancel()
                runCatching { transformer.cancel() }
            }

            try {
                transformer.start(edited, output.absolutePath)
            } catch (t: Throwable) {
                ticker?.cancel()
                if (cont.isActive) cont.resumeWithException(t)
            }
        }
    }
}

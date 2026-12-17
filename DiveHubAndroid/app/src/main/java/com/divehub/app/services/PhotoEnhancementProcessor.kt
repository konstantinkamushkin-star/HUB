package com.divehub.app.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.divehub.app.data.diveeditor.CardLookProfile
import com.divehub.app.data.diveeditor.DiveEditorPhotoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * UVM server first. On-device Bech only if the cloud path fails.
 */
object PhotoEnhancementProcessor {

    data class Result(val jpeg: ByteArray, val source: String)

    suspend fun process(jpeg: ByteArray, repo: DiveEditorPhotoRepository, context: Context): ByteArray {
        return processResult(jpeg, repo, context).jpeg
    }

    suspend fun processResult(jpeg: ByteArray, repo: DiveEditorPhotoRepository, context: Context): Result {
        val profile = CardLookProfile.default
        return runCatching {
            Result(
                repo.processPhotoUnderwaterVisionModule(
                    imageJpeg = jpeg,
                    engine = profile.engine,
                    mode = profile.mode,
                ),
                "server",
            )
        }.getOrElse {
            runCatching {
                val imageId = repo.uploadImageForProcessing(jpeg)
                val payload = DiveEditorPhotoRepository.ImageProcessParamsPayload(
                    depth = 25.0,
                    strength = 50.0,
                    dehaze = 0.0,
                    clarity = 0.0,
                    temperature = 0.0,
                    autoAi = false,
                    pipeline = "default",
                )
                val job = repo.createImageProcessJob(imageId, payload)
                Result(
                    repo.waitForImageProcessJob(jobId = job.jobId, maxWaitSeconds = 120),
                    "server",
                )
            }.getOrElse {
                runCatching {
                    Result(
                        repo.processUnderwaterPhotoWithAI(
                            imageJpeg = jpeg,
                            depthMeters = 10.0,
                            strength = profile.strength ?: 0.7,
                            useAi = false,
                            pipeline = "default",
                        ),
                        "server",
                    )
                }.getOrElse { last ->
                    val strength = profile.strength ?: BechUnderwaterColorCorrection.DEFAULT_STRENGTH
                    val local = withContext(Dispatchers.Default) {
                        runCatching {
                            val processed = BechUnderwaterColorCorrection.processJpeg(jpeg, strength)
                            ProcessedMediaBranding.watermarkJpeg(context.applicationContext, processed)
                        }.getOrNull()
                    }
                    if (local != null) Result(local, "offline") else throw last
                }
            }
        }
    }

    fun jpegData(bitmap: Bitmap, maxSide: Int = 2048, quality: Int = 92): ByteArray {
        val scaled = scaleBitmap(bitmap, maxSide)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled != bitmap) scaled.recycle()
        return out.toByteArray()
    }

    fun jpegData(imageBytes: ByteArray, maxSide: Int = 2048, quality: Int = 92): ByteArray? {
        val bmp = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size) ?: return null
        return try {
            jpegData(bmp, maxSide, quality)
        } finally {
            bmp.recycle()
        }
    }

    private fun scaleBitmap(source: Bitmap, maxSide: Int): Bitmap {
        val w = source.width
        val h = source.height
        val max = maxOf(w, h)
        if (max <= maxSide) return source
        val scale = maxSide.toFloat() / max.toFloat()
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, nw, nh, true)
    }
}

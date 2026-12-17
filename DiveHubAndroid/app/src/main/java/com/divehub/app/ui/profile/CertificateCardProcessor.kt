package com.divehub.app.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Canvas as AndroidCanvas
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.divehub.app.ui.util.fileProviderImageUri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class CertificateCardProcessResult(
    val displayUri: Uri,
    val ocr: CertificateOcrResult,
)

/**
 * Silent auto-crop + OCR — Android port of iOS
 * [CertificateCardImageProcessor.processCard] + [OCRService.extractAfterCardProcessing].
 *
 * Gallery/camera only. No external document-scanner UI.
 */
object CertificateCardProcessor {
    private const val tag = "CertCardProcessor"
    private const val maxSide = 2000
    private const val analysisMax = 1400

    suspend fun process(context: Context, sourceUri: Uri): CertificateCardProcessResult =
        withContext(Dispatchers.Default) {
            val originalFile = copyToCache(context, sourceUri)
                ?: return@withContext CertificateCardProcessResult(sourceUri, CertificateOcrResult())
            // Use file:// for internal decode — FileProvider content:// can fail BitmapFactory.decodeStream.
            val originalUri = Uri.fromFile(originalFile)

            val normalized = decodeArgb(context, originalUri)
            if (normalized == null) {
                return@withContext CertificateCardProcessResult(
                    fileProviderImageUri(context, originalFile),
                    CertificateOcrResult(),
                )
            }

            val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                // 1) iOS bestOrientationForReading
                val oriented = bestOrientationForReading(normalized, client)
                if (oriented !== normalized) normalized.recycle()

                // 2) iOS crop candidates (doc mask + text cluster + card aspect)
                val (cropped, wasCropped) = autoCropLikeIos(oriented, client)
                if (cropped !== oriented) oriented.recycle()

                // 3) iOS finalizeReadingOrientation
                val finalized = finalizeReadingOrientation(cropped, client)
                if (finalized !== cropped) cropped.recycle()

                // 4) OCR first — winning rotation also uprights the display.
                val ocrCroppedAttempt = recognizeBest(finalized, client)
                val displayBmp =
                    if (ocrCroppedAttempt.rotationDeg != 0) {
                        rotate(finalized, ocrCroppedAttempt.rotationDeg.toFloat())
                    } else {
                        finalized
                    }
                val displayUri = saveJpeg(context, displayBmp)
                if (displayBmp !== finalized && !displayBmp.isRecycled) displayBmp.recycle()
                Log.i(
                    tag,
                    "prepared wasCropped=$wasCropped size=${finalized.width}x${finalized.height} " +
                        "ocrRot=${ocrCroppedAttempt.rotationDeg}",
                )

                val originalBmp = decodeArgb(context, originalUri)
                val ocr = if (originalBmp != null) {
                    try {
                        ocrCroppedAttempt.result.mergeWith(recognizeBest(originalBmp, client).result)
                    } finally {
                        if (!originalBmp.isRecycled) originalBmp.recycle()
                    }
                } else {
                    ocrCroppedAttempt.result
                }

                if (!finalized.isRecycled) finalized.recycle()
                Log.i(
                    tag,
                    "ocr fill=${ocr.fillScore} org=${ocr.organization} level=${ocr.level} " +
                        "cert=${ocr.certificateNumber} inst=${ocr.instructorName}/${ocr.instructorNumber}",
                )
                CertificateCardProcessResult(displayUri, ocr)
            } catch (e: Exception) {
                Log.e(tag, "process failed", e)
                if (!normalized.isRecycled) normalized.recycle()
                CertificateCardProcessResult(fileProviderImageUri(context, originalFile), CertificateOcrResult())
            } finally {
                client.close()
            }
        }

    // region Orientation (iOS)

    private suspend fun bestOrientationForReading(image: Bitmap, client: TextRecognizer): Bitmap {
        var best = image
        var bestScore = orientationScore(image, client)
        for (deg in listOf(90, 270, 180)) {
            val candidate = rotate(image, deg.toFloat())
            val score = orientationScore(candidate, client)
            Log.d(tag, "orient $deg → $score (best=$bestScore)")
            if (score > bestScore) {
                if (best !== image) best.recycle()
                best = candidate
                bestScore = score
            } else {
                candidate.recycle()
            }
        }
        return best
    }

    private suspend fun finalizeReadingOrientation(image: Bitmap, client: TextRecognizer): Bitmap {
        val base = readableScore(image, client)
        var best = image
        var bestScore = base
        // Landscape frames: only allow 180; accept any readable improvement.
        val degrees = if (image.width >= image.height) listOf(180) else listOf(180, 90, 270)
        for (deg in degrees) {
            val candidate = rotate(image, deg.toFloat())
            val score = readableScore(candidate, client)
            if (score > bestScore) {
                if (best !== image) best.recycle()
                best = candidate
                bestScore = score
            } else {
                candidate.recycle()
            }
        }
        // Plastic cards display landscape; if still portrait, force a landscape frame.
        if (best.height > best.width) {
            val forced = rotate(best, 90f)
            val forcedScore = readableScore(forced, client)
            val alt = rotate(best, 270f)
            val altScore = readableScore(alt, client)
            val winner = if (forcedScore >= altScore) {
                alt.recycle()
                forced to forcedScore
            } else {
                forced.recycle()
                alt to altScore
            }
            if (winner.second >= bestScore * 0.75f) {
                if (best !== image) best.recycle()
                best = winner.first
            } else {
                winner.first.recycle()
            }
        }
        return best
    }

    private suspend fun orientationScore(image: Bitmap, client: TextRecognizer): Float {
        var score = readableScore(image, client) * 10f
        score += cardAspectScore(image.width.toFloat(), image.height.toFloat()) * 2f
        if (image.width >= image.height) score += 4f else score -= 1f
        documentMaskRect(image)?.let { rect ->
            val frac = (rect.width() * rect.height()) / (image.width.toFloat() * image.height)
            score += cardAspectScore(rect.width().toFloat(), rect.height().toFloat()) *
                areaWeightForCard(frac) * 8f
        }
        return score
    }

    /** iOS fastReadableScore — keywords + horizontal text bonus. */
    private suspend fun readableScore(image: Bitmap, client: TextRecognizer): Float {
        val analysis = downscale(image, analysisMax)
        return try {
            val text = recognize(analysis, client)
            var score = 0f
            for (block in text.textBlocks) {
                val t = block.text.uppercase()
                val box = block.boundingBox
                score += if (box != null && box.width() >= box.height()) 1.3f else 0.45f
                if (t.contains("DIVER") || t.contains("NITROX") || t.contains("WATER")) score += 2f
                if (t.contains("TDI") || t.contains("PADI") || t.contains("SDI") || t.contains("SSI")) score += 2.5f
                if (t.contains("ADVANCED") || t.contains("OPEN") || t.contains("DEEP") || t.contains("CERT")) score += 1.5f
                if (Regex("""\d{4}[-/.]\d{1,2}[-/.]\d{1,2}""").containsMatchIn(t)) score += 2f
            }
            score
        } catch (e: Exception) {
            Log.w(tag, "readableScore failed: ${e.message}")
            0f
        } finally {
            if (analysis !== image && !analysis.isRecycled) analysis.recycle()
        }
    }

    // endregion

    // region Crop (iOS)

    private data class CropOption(
        val bmp: Bitmap,
        val areaFrac: Float,
        val detectScore: Float,
        val kind: String,
    )

    private suspend fun autoCropLikeIos(oriented: Bitmap, client: TextRecognizer): Pair<Bitmap, Boolean> {
        val options = mutableListOf<CropOption>()
        val full = oriented.width.toFloat() * oriented.height

        // iOS documentSegmentationCrop ≈ Otsu / bright-card mask
        documentMaskRect(oriented)?.let { rect ->
            cropBitmap(oriented, pad(rect, oriented.width, oriented.height, 0.04f))?.let { bmp ->
                options.add(CropOption(bmp, (bmp.width * bmp.height) / full, 1.25f, "docMask"))
            }
        }

        // iOS textClusterCrop — reject logo-only / tiny unions
        textClusterCrop(oriented, client)?.let { bmp ->
            val frac = (bmp.width * bmp.height) / full
            if (frac >= 0.20f && min(bmp.width, bmp.height) >= 180) {
                options.add(CropOption(bmp, frac, 1.15f, "textCluster"))
            } else {
                bmp.recycle()
            }
        }

        // Fallback: centered ID-card aspect
        centerCardRect(oriented.width, oriented.height).let { rect ->
            cropBitmap(oriented, rect)?.let { bmp ->
                options.add(CropOption(bmp, (bmp.width * bmp.height) / full, 0.55f, "centerAspect"))
            }
        }

        val baseScore = readableScore(oriented, client)
        val winner = options
            .filter { it.areaFrac in 0.05f..0.68f }
            .maxByOrNull { it.detectScore * areaWeightForCard(it.areaFrac) }

        options.filter { it !== winner }.forEach { if (!it.bmp.isRecycled) it.bmp.recycle() }

        if (winner == null) return oriented to false

        val cropScore = readableScore(winner.bmp, client)
        val prefer = shouldPreferCrop(winner.areaFrac, cropScore, baseScore) &&
            isMeaningfulCrop(winner.bmp, oriented.width, oriented.height)
        val zeroScoreKeep = baseScore == 0f && cropScore == 0f && winner.areaFrac in 0.08f..0.55f &&
            isMeaningfulCrop(winner.bmp, oriented.width, oriented.height)
        return if (prefer) {
            winner.bmp to true
        } else {
            // Still keep geometric card crop when OCR scores are both empty (model cold).
            if (zeroScoreKeep) {
                winner.bmp to true
            } else {
                winner.bmp.recycle()
                oriented to false
            }
        }
    }

    private suspend fun textClusterCrop(image: Bitmap, client: TextRecognizer): Bitmap? {
        val analysis = downscale(image, analysisMax)
        val sx = image.width.toFloat() / analysis.width
        val sy = image.height.toFloat() / analysis.height
        try {
            val text = recognize(analysis, client)
            var union: RectF? = null
            var hits = 0
            for (block in text.textBlocks) {
                val t = block.text.uppercase()
                val box = block.boundingBox ?: continue
                val certLike = listOf(
                    "TDI", "PADI", "SDI", "SSI", "DIVER", "NITROX", "ADVANCED", "CERT",
                    "INST", "MEMBER", "RATING", "DEEP", "OPEN", "WATER",
                ).any { t.contains(it) } ||
                    Regex("""\d{4,}""").containsMatchIn(t) ||
                    Regex("""\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}""").containsMatchIn(t)
                if (!certLike) continue
                hits++
                val r = RectF(box)
                union = union?.also { it.union(r) } ?: RectF(r)
            }
            if (union == null) {
                for (block in text.textBlocks) {
                    val box = block.boundingBox ?: continue
                    hits++
                    val r = RectF(box)
                    union = union?.also { it.union(r) } ?: RectF(r)
                }
                if (hits < 2) return null
            }
            var u = union ?: return null
            u = RectF(u.left * sx, u.top * sy, u.right * sx, u.bottom * sy)
            u = expandAsym(u, 0.12f, 0.08f)
            u = expandToCardAspect(u)
            u = clampMaxArea(u, image.width, image.height, 0.42f)
            val padded = pad(
                Rect(u.left.toInt(), u.top.toInt(), u.right.toInt(), u.bottom.toInt()),
                image.width,
                image.height,
                0.02f,
            )
            val cropped = cropBitmap(image, padded) ?: return null
            if (!isMeaningfulCrop(cropped, image.width, image.height)) {
                cropped.recycle()
                return null
            }
            return cropped
        } catch (e: Exception) {
            Log.w(tag, "textClusterCrop failed: ${e.message}")
            return null
        } finally {
            if (analysis !== image && !analysis.isRecycled) analysis.recycle()
        }
    }

    /** iOS VNDetectDocumentSegmentationRequest stand-in: Otsu mask of bright card. */
    private fun documentMaskRect(bitmap: Bitmap): Rect? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 32 || h < 32) return null
        val step = max(1, min(w, h) / 160)
        val hist = IntArray(256)
        val row = IntArray(w)
        var samples = 0
        for (y in 0 until h step step) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w step step) {
                hist[luminance(row[x])]++
                samples++
            }
        }
        if (samples < 50) return null
        val thr = max(otsu(hist, samples), 95)

        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0
        var hits = 0
        for (y in 0 until h step step) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w step step) {
                if (luminance(row[x]) < thr) continue
                hits++
                minX = min(minX, x)
                minY = min(minY, y)
                maxX = max(maxX, x)
                maxY = max(maxY, y)
            }
        }
        if (hits < 20 || maxX <= minX || maxY <= minY) return null
        val rect = Rect(minX, minY, maxX + 1, maxY + 1)
        val frac = (rect.width() * rect.height()) / (w.toFloat() * h)
        if (frac !in 0.05f..0.62f) return null
        val ratio = max(rect.width(), rect.height()).toFloat() / max(1, min(rect.width(), rect.height()))
        if (ratio !in 1.05f..2.45f) return null
        return rect
    }

    private fun otsu(hist: IntArray, total: Int): Int {
        var sum = 0
        for (i in 0..255) sum += i * hist[i]
        var sumB = 0
        var wB = 0
        var maxVar = 0.0
        var threshold = 110
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t]
            val mB = sumB.toDouble() / wB
            val mF = (sum - sumB).toDouble() / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > maxVar) {
                maxVar = between
                threshold = t
            }
        }
        return threshold
    }

    private fun luminance(c: Int): Int {
        val r = (c shr 16) and 0xff
        val g = (c shr 8) and 0xff
        val b = c and 0xff
        return (r * 30 + g * 59 + b * 11) / 100
    }

    // endregion

    // region OCR

    private data class OcrAttempt(
        val result: CertificateOcrResult,
        val rotationDeg: Int,
    )

    /** Prefer upright card reading order; penalize upside-down OCR artifacts. */
    private fun uprightBonus(raw: String): Int {
        val u = raw.uppercase()
        var s = 0
        if (Regex("""CERT\s*#""").containsMatchIn(u)) s += 5
        if (Regex("""DATE\s*:""").containsMatchIn(u)) s += 3
        if (u.contains("DEEP DIVER") || u.contains("OPEN WATER") || u.contains("INST")) s += 2
        val certIdx = u.indexOf("CERT")
        if (certIdx in 0..60) s += 4
        // Common upside-down OCR artifacts on plastic cards
        if (u.contains("UNTERNATIONA") || u.contains("GNIVID") || u.contains("DIYING UNTERN")) s -= 10
        return s
    }

    private suspend fun recognizeBest(bitmap: Bitmap, client: TextRecognizer): OcrAttempt {
        var bestFields = CertificateOcrResult()
        var bestRot = 0
        var bestRotScore = Int.MIN_VALUE
        val boosted = boostContrast(bitmap)
        val source = boosted ?: bitmap
        val landscape = source.width >= source.height
        try {
            for (deg in listOf(0, 90, 180, 270)) {
                val frame = if (deg == 0) source else rotate(source, deg.toFloat())
                try {
                    val raw = try {
                        recognize(frame, client).text
                    } catch (e: Exception) {
                        Log.w(tag, "OCR $deg failed: ${e.message}")
                        continue
                    }
                    Log.d(tag, "OCR $deg chars=${raw.length} snip=${raw.take(90)}")
                    if (raw.isBlank()) continue
                    val parsed = CertificateTextParser.parseFromLines(
                        CertificateOcr.filterNoiseLinesPublic(
                            raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() },
                        ),
                    )
                    // Merge best fields from every rotation (instructor often clearest upright).
                    bestFields = when {
                        parsed.fillScore > bestFields.fillScore -> parsed.mergeWith(bestFields)
                        parsed.fillScore < bestFields.fillScore -> bestFields.mergeWith(parsed)
                        else -> bestFields.mergeWith(parsed)
                    }

                    // Display rotation: never apply 90/270 to a landscape card (keeps preview landscape).
                    if (landscape && deg != 0 && deg != 180) continue
                    val rotScore = parsed.fillScore * 1000 + uprightBonus(raw) * 100 + raw.length
                    if (rotScore > bestRotScore) {
                        bestRotScore = rotScore
                        bestRot = deg
                    }
                } finally {
                    if (deg != 0 && !frame.isRecycled) frame.recycle()
                }
            }
        } finally {
            if (boosted != null && boosted !== bitmap && !boosted.isRecycled) boosted.recycle()
        }
        return OcrAttempt(bestFields, bestRot)
    }

    private suspend fun recognize(bitmap: Bitmap, client: TextRecognizer): Text {
        val image = InputImage.fromBitmap(ensureArgb(bitmap), 0)
        return client.process(image).await()
    }

    private fun boostContrast(src: Bitmap): Bitmap? {
        return try {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(out)
            val paint = Paint()
            val cm = ColorMatrix(
                floatArrayOf(
                    1.35f, 0f, 0f, 0f, -20f,
                    0f, 1.35f, 0f, 0f, -20f,
                    0f, 0f, 1.35f, 0f, -20f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
            paint.colorFilter = ColorMatrixColorFilter(cm)
            canvas.drawBitmap(src, 0f, 0f, paint)
            out
        } catch (_: Exception) {
            null
        }
    }

    // endregion

    // region Geometry helpers (iOS numbers)

    private fun shouldPreferCrop(areaFrac: Float, cropScore: Float, baseScore: Float): Boolean {
        if (areaFrac !in 0.05f..0.68f) return false
        return if (areaFrac <= 0.55f) cropScore >= baseScore * 0.35f
        else cropScore > baseScore * 0.85f
    }

    private fun isMeaningfulCrop(image: Bitmap, ow: Int, oh: Int): Boolean {
        val frac = (image.width.toFloat() * image.height) / max(1f, ow.toFloat() * oh)
        if (frac !in 0.06f..0.68f) return false
        val ratio = image.width.toFloat() / max(1, image.height)
        if (ratio !in 0.52f..2.1f) return false
        return cardAspectScore(image.width.toFloat(), image.height.toFloat()) >= 0.28f
    }

    private fun cardAspectScore(width: Float, height: Float): Float {
        val ratio = max(width, height) / max(1f, min(width, height))
        return max(0f, 1f - abs(ratio - 1.586f) / 1.2f)
    }

    private fun areaWeightForCard(areaFrac: Float): Float {
        if (areaFrac < 0.05f) return 0f
        if (areaFrac <= 0.42f) return max(0.35f, 1f - abs(areaFrac - 0.24f) * 2.2f)
        if (areaFrac <= 0.62f) return max(0.08f, 0.55f - (areaFrac - 0.42f) * 2.2f)
        return max(0.02f, 0.18f - (areaFrac - 0.62f) * 1.2f)
    }

    private fun expandAsym(rect: RectF, hx: Float, vy: Float): RectF {
        val px = rect.width() * hx
        val py = rect.height() * vy
        return RectF(rect.left - px, rect.top - py, rect.right + px, rect.bottom + py)
    }

    private fun expandToCardAspect(rect: RectF): RectF {
        if (rect.width() <= 0 || rect.height() <= 0) return rect
        val ratio = rect.width() / rect.height()
        val target = if (ratio >= 1f) 1.586f else 0.631f
        val r = RectF(rect)
        if (ratio < target) {
            val nw = r.height() * target
            r.left -= (nw - r.width()) / 2f
            r.right = r.left + nw
        } else if (ratio > target) {
            val nh = r.width() / target
            r.top -= (nh - r.height()) / 2f
            r.bottom = r.top + nh
        }
        return r
    }

    private fun clampMaxArea(rect: RectF, w: Int, h: Int, maxFrac: Float): RectF {
        val maxArea = w * h * maxFrac
        val cur = rect.width() * rect.height()
        if (cur <= maxArea || cur <= 0) return rect
        val scale = sqrt(maxArea / cur)
        val nw = rect.width() * scale
        val nh = rect.height() * scale
        return RectF(rect.centerX() - nw / 2, rect.centerY() - nh / 2, rect.centerX() + nw / 2, rect.centerY() + nh / 2)
    }

    private fun pad(rect: Rect, w: Int, h: Int, frac: Float): Rect {
        val px = (rect.width() * frac).toInt()
        val py = (rect.height() * frac).toInt()
        val left = (rect.left - px).coerceIn(0, w - 1)
        val top = (rect.top - py).coerceIn(0, h - 1)
        val right = (rect.right + px).coerceIn(left + 1, w)
        val bottom = (rect.bottom + py).coerceIn(top + 1, h)
        return Rect(left, top, right, bottom)
    }

    private fun centerCardRect(w: Int, h: Int): Rect {
        val target = 1.586f
        val ratio = w.toFloat() / h
        val cw: Int
        val ch: Int
        if (ratio > target) {
            ch = h
            cw = (h * target).toInt().coerceAtMost(w)
        } else {
            cw = w
            ch = (w / target).toInt().coerceAtMost(h)
        }
        val left = (w - cw) / 2
        val top = (h - ch) / 2
        return Rect(left, top, left + cw, top + ch)
    }

    private fun cropBitmap(source: Bitmap, rect: Rect): Bitmap? {
        if (rect.width() < 48 || rect.height() < 48) return null
        if (rect.left < 0 || rect.top < 0 || rect.right > source.width || rect.bottom > source.height) return null
        return Bitmap.createBitmap(source, rect.left, rect.top, rect.width(), rect.height())
    }

    // endregion

    // region IO

    private fun downscale(source: Bitmap, maxSide: Int): Bitmap {
        val side = max(source.width, source.height)
        if (side <= maxSide) return source
        val scale = maxSide.toFloat() / side
        return Bitmap.createScaledBitmap(
            source,
            max(1, (source.width * scale).toInt()),
            max(1, (source.height * scale).toInt()),
            true,
        )
    }

    private fun rotate(source: Bitmap, degrees: Float): Bitmap {
        if (degrees == 0f) return source
        val m = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }

    private fun ensureArgb(bitmap: Bitmap): Bitmap {
        if (bitmap.config == Bitmap.Config.ARGB_8888) return bitmap
        return bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
    }

    private fun copyToCache(context: Context, sourceUri: Uri): File? {
        val out = File(context.cacheDir, "cert_card_src_${System.currentTimeMillis()}.jpg")
        return try {
            open(context, sourceUri)?.use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
            } ?: return null
            out
        } catch (e: Exception) {
            Log.w(tag, "copy failed", e)
            null
        }
    }

    private fun saveJpeg(context: Context, bitmap: Bitmap): Uri {
        val out = File(context.cacheDir, "cert_card_cropped_${System.currentTimeMillis()}.jpg")
        FileOutputStream(out).use { ensureArgb(bitmap).compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return fileProviderImageUri(context, out)
    }

    private fun open(context: Context, uri: Uri): InputStream? = try {
        when (uri.scheme?.lowercase()) {
            "file" -> uri.path?.let { FileInputStream(File(it)) }
            else -> context.contentResolver.openInputStream(uri)
        }
    } catch (e: Exception) {
        Log.w(tag, "open failed $uri", e)
        null
    }

    private fun decodeArgb(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // IMPORTANT: with inJustDecodeBounds=true, decodeStream returns null by design.
        // Do NOT use `?.use { decode... } ?: return null` — that aborts on every image
        val boundStream = open(context, uri) ?: return null
        boundStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = open(context, uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val argb = ensureArgb(decoded)
        if (argb !== decoded) decoded.recycle()
        return applyExif(context, uri, argb)
    }

    private fun applyExif(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val rotation = try {
            open(context, uri)?.use { stream ->
                when (
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
        if (rotation == 0f) return bitmap
        val rotated = rotate(bitmap, rotation)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    // endregion
}

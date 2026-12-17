package com.divehub.app.services

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/**
 * On-device port of Nikolaj Bech underwater color correction
 * (https://github.com/nikolajbech/underwater-image-color-correction)
 * matching backend `process_bgr_uint8`.
 */
object BechUnderwaterColorCorrection {
    /** Server `/v1/process/photo` default when the client omits `strength`. */
    const val DEFAULT_STRENGTH = 1.0
    /** Matches Python `cv2.IMWRITE_JPEG_QUALITY = 92`. */
    const val OUTPUT_JPEG_QUALITY = 92

    fun processJpeg(jpeg: ByteArray, strength: Double = DEFAULT_STRENGTH): ByteArray {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
        }
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, opts)
            ?: error("Bech: JPEG decode failed")
        val work = if (decoded.config == Bitmap.Config.ARGB_8888 && decoded.isMutable) {
            decoded
        } else {
            val copy = decoded.copy(Bitmap.Config.ARGB_8888, true)
            decoded.recycle()
            copy ?: error("Bech: bitmap copy failed")
        }
        try {
            processInPlace(work, strength)
            val out = ByteArrayOutputStream()
            if (!work.compress(Bitmap.CompressFormat.JPEG, OUTPUT_JPEG_QUALITY, out)) {
                error("Bech: JPEG encode failed")
            }
            return out.toByteArray()
        } finally {
            work.recycle()
        }
    }

    fun processInPlace(bitmap: Bitmap, strength: Double = DEFAULT_STRENGTH) {
        val width = bitmap.width
        val height = bitmap.height
        val count = width * height
        if (count <= 0) return

        val pixels = IntArray(count)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val matrix = colorFilterMatrix(pixels)
        val s = min(1.0, max(0.0, strength))
        val f0 = matrix[0]
        val f1 = matrix[1]
        val f2 = matrix[2]
        val f4 = matrix[4]
        val f6 = matrix[6]
        val f9 = matrix[9]
        val f12 = matrix[12]
        val f14 = matrix[14]

        for (i in 0 until count) {
            val p = pixels[i]
            val r = Color.red(p).toDouble()
            val g = Color.green(p).toDouble()
            val b = Color.blue(p).toDouble()
            val a = Color.alpha(p)
            var nr = min(255.0, max(0.0, r * f0 + g * f1 + b * f2 + f4 * 255.0))
            var ng = min(255.0, max(0.0, g * f6 + f9 * 255.0))
            var nb = min(255.0, max(0.0, b * f12 + f14 * 255.0))
            val mag = min(nr, nb) - ng
            if (mag > 6.0) {
                val w = min(1.0, max(0.0, (mag - 6.0) / 18.0))
                val magW = mag * w
                nr = max(0.0, nr - magW)
                ng = min(255.0, ng + magW * 0.45)
            }
            if (s < 1.0) {
                nr = s * nr + (1.0 - s) * r
                ng = s * ng + (1.0 - s) * g
                nb = s * nb + (1.0 - s) * b
            }
            pixels[i] = Color.argb(
                a,
                min(255.0, max(0.0, round(nr))).toInt(),
                min(255.0, max(0.0, round(ng))).toInt(),
                min(255.0, max(0.0, round(nb))).toInt(),
            )
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    fun enhanceCopy(bitmap: Bitmap, strength: Double = DEFAULT_STRENGTH): Bitmap {
        val work = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: error("Bech: bitmap copy failed")
        processInPlace(work, strength)
        return work
    }

    /** JS `getColorFilterMatrix` — 20 coefficients (row-major 4×5). */
    internal fun colorFilterMatrix(pixels: IntArray): DoubleArray {
        val numOfPixels = pixels.size
        val thresholdLevel = numOfPixels / 2000.0
        val minAvgRed = 60.0
        val maxHueShift = 120
        val blueMagicValue = 1.2

        var avgR = 0.0
        var avgG = 0.0
        var avgB = 0.0
        for (p in pixels) {
            avgR += Color.red(p)
            avgG += Color.green(p)
            avgB += Color.blue(p)
        }
        val n = numOfPixels.toDouble()
        avgR /= n
        avgG /= n
        avgB /= n

        var hueShift = 0
        var newAvgRed = avgR
        while (newAvgRed < minAvgRed) {
            val shifted = hueShiftRed(avgR, avgG, avgB, hueShift)
            newAvgRed = shifted[0] + shifted[1] + shifted[2]
            hueShift += 1
            if (hueShift > maxHueShift) {
                newAvgRed = 60.0
                break
            }
        }

        val histR = IntArray(256)
        val histG = IntArray(256)
        val histB = IntArray(256)
        for (p in pixels) {
            val red = Color.red(p).toDouble()
            val green = Color.green(p)
            val blue = Color.blue(p)
            val shifted = hueShiftRed(red, green.toDouble(), blue.toDouble(), hueShift)
            var newRed = shifted[0] + shifted[1] + shifted[2]
            newRed = min(255.0, max(0.0, newRed))
            histR[round(newRed).toInt()] += 1
            histG[green] += 1
            histB[blue] += 1
        }

        val normalizeR = ArrayList<Int>(64)
        val normalizeG = ArrayList<Int>(64)
        val normalizeB = ArrayList<Int>(64)
        normalizeR.add(0)
        normalizeG.add(0)
        normalizeB.add(0)
        for (i in 0 until 256) {
            if (histR[i].toDouble() - thresholdLevel < 2) normalizeR.add(i)
            if (histG[i].toDouble() - thresholdLevel < 2) normalizeG.add(i)
            if (histB[i].toDouble() - thresholdLevel < 2) normalizeB.add(i)
        }
        normalizeR.add(255)
        normalizeG.add(255)
        normalizeB.add(255)

        val adjustR = normalizingInterval(normalizeR)
        val adjustG = normalizingInterval(normalizeG)
        val adjustB = normalizingInterval(normalizeB)
        val shiftedOne = hueShiftRed(1.0, 1.0, 1.0, hueShift)

        val spanR = max(1, adjustR[1] - adjustR[0])
        val spanG = max(1, adjustG[1] - adjustG[0])
        val spanB = max(1, adjustB[1] - adjustB[0])
        // Peaked blue-water histograms → tiny span → gain 20–32 and neon clip. Cap stretch.
        val maxGain = 2.75
        val redGain = minOf(256.0 / spanR, maxGain)
        val greenGain = minOf(256.0 / spanG, maxGain)
        val blueGain = minOf(256.0 / spanB, maxGain)

        val redOffset = (-adjustR[0].toDouble() / 256.0) * redGain
        val greenOffset = (-adjustG[0].toDouble() / 256.0) * greenGain
        val blueOffset = (-adjustB[0].toDouble() / 256.0) * blueGain

        val adjstRed = shiftedOne[0] * redGain
        val adjstRedGreen = shiftedOne[1] * redGain
        val adjstRedBlue = shiftedOne[2] * redGain * blueMagicValue

        return doubleArrayOf(
            adjstRed, adjstRedGreen, adjstRedBlue, 0.0, redOffset,
            0.0, greenGain, 0.0, 0.0, greenOffset,
            0.0, 0.0, blueGain, 0.0, blueOffset,
            0.0, 0.0, 0.0, 1.0, 0.0,
        )
    }

    /** Histogram matrix from sample frames (on-device video). */
    fun colorFilterMatrixFromBitmaps(bitmaps: List<Bitmap>): DoubleArray? {
        if (bitmaps.isEmpty()) return null
        val total = bitmaps.sumOf { it.width * it.height }
        if (total <= 0) return null
        val all = IntArray(total)
        var offset = 0
        for (bmp in bitmaps) {
            val n = bmp.width * bmp.height
            bmp.getPixels(all, offset, bmp.width, 0, 0, bmp.width, bmp.height)
            offset += n
        }
        return colorFilterMatrix(all)
    }

    /** One pixel: Bech 4×5 matrix + magenta→teal fold (same as `processInPlace`). */
    fun applyPixel(r: Double, g: Double, b: Double, matrix: DoubleArray, strength: Double = DEFAULT_STRENGTH): IntArray {
        val s = min(1.0, max(0.0, strength))
        val f0 = matrix[0]
        val f1 = matrix[1]
        val f2 = matrix[2]
        val f4 = matrix[4]
        val f6 = matrix[6]
        val f9 = matrix[9]
        val f12 = matrix[12]
        val f14 = matrix[14]
        var nr = min(255.0, max(0.0, r * f0 + g * f1 + b * f2 + f4 * 255.0))
        var ng = min(255.0, max(0.0, g * f6 + f9 * 255.0))
        var nb = min(255.0, max(0.0, b * f12 + f14 * 255.0))
        val mag = min(nr, nb) - ng
        if (mag > 6.0) {
            val w = min(1.0, max(0.0, (mag - 6.0) / 18.0))
            val magW = mag * w
            nr = max(0.0, nr - magW)
            ng = min(255.0, ng + magW * 0.45)
        }
        if (s < 1.0) {
            nr = s * nr + (1.0 - s) * r
            ng = s * ng + (1.0 - s) * g
            nb = s * nb + (1.0 - s) * b
        }
        return intArrayOf(
            min(255.0, max(0.0, round(nr))).toInt(),
            min(255.0, max(0.0, round(ng))).toInt(),
            min(255.0, max(0.0, round(nb))).toInt(),
        )
    }

    /** Media3 `SingleColorLut.createFromCube`: cube[r][g][b] packed ARGB of the Bech matrix. */
    fun lutCube(matrix: DoubleArray, strength: Double = DEFAULT_STRENGTH, size: Int = 64): Array<Array<IntArray>> {
        val denom = (size - 1).toDouble()
        return Array(size) { r ->
            Array(size) { g ->
                IntArray(size) { b ->
                    val rgb = applyPixel(
                        r / denom * 255.0,
                        g / denom * 255.0,
                        b / denom * 255.0,
                        matrix,
                        strength,
                    )
                    Color.rgb(rgb[0], rgb[1], rgb[2])
                }
            }
        }
    }

    private fun hueShiftRed(r: Double, g: Double, b: Double, h: Int): DoubleArray {
        val rad = h * Math.PI / 180.0
        val u = cos(rad)
        val w = sin(rad)
        return doubleArrayOf(
            (0.299 + 0.701 * u + 0.168 * w) * r,
            (0.587 - 0.587 * u + 0.330 * w) * g,
            (0.114 - 0.114 * u - 0.497 * w) * b,
        )
    }

    private fun normalizingInterval(normArray: List<Int>): IntArray {
        var high = 255
        var low = 0
        var maxDist = 0
        for (i in 1 until normArray.size) {
            val dist = normArray[i] - normArray[i - 1]
            if (dist > maxDist) {
                maxDist = dist
                high = normArray[i]
                low = normArray[i - 1]
            }
        }
        return intArrayOf(low, high)
    }
}

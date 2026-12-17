package com.divehub.app.services

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Reinhard LAB transfer in OpenCV 8-bit Lab — same as `video_global_tone.py`. */
object LabColorTransfer {
    const val CUBE_SIZE = 33

    data class Stats(val mean: DoubleArray, val std: DoubleArray)

    fun pooledStats(bitmaps: List<Bitmap>): Stats? {
        var n = 0.0
        val sum = DoubleArray(3)
        val sum2 = DoubleArray(3)
        for (bmp in bitmaps) {
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            for (p in pixels) {
                val lab = rgbToLab(Color.red(p).toDouble(), Color.green(p).toDouble(), Color.blue(p).toDouble())
                n += 1.0
                for (c in 0..2) {
                    sum[c] += lab[c]
                    sum2[c] += lab[c] * lab[c]
                }
            }
        }
        if (n <= 0) return null
        val mean = DoubleArray(3) { sum[it] / n }
        val std = DoubleArray(3) {
            val v = max(0.0, sum2[it] / n - mean[it] * mean[it])
            max(sqrt(v), 1e-3)
        }
        return Stats(mean, std)
    }

    fun apply(lab: DoubleArray, src: Stats, dst: Stats): DoubleArray {
        return doubleArrayOf(
            (lab[0] - src.mean[0]) / src.std[0] * dst.std[0] + dst.mean[0],
            (lab[1] - src.mean[1]) / src.std[1] * dst.std[1] + dst.mean[1],
            (lab[2] - src.mean[2]) / src.std[2] * dst.std[2] + dst.mean[2],
        )
    }

    /** Media3 `SingleColorLut.createFromCube`: cube[r][g][b] packed ARGB. */
    fun lutCube(src: Stats, dst: Stats): Array<Array<IntArray>> {
        val n = CUBE_SIZE
        val denom = (n - 1).toDouble()
        return Array(n) { r ->
            Array(n) { g ->
                IntArray(n) { b ->
                    val rf = r / denom * 255.0
                    val gf = g / denom * 255.0
                    val bf = b / denom * 255.0
                    val lab = rgbToLab(rf, gf, bf)
                    val t = apply(lab, src, dst)
                    val rgb = labToRgb(
                        t[0].coerceIn(0.0, 255.0),
                        t[1].coerceIn(0.0, 255.0),
                        t[2].coerceIn(0.0, 255.0),
                    )
                    Color.rgb(
                        rgb[0].toInt().coerceIn(0, 255),
                        rgb[1].toInt().coerceIn(0, 255),
                        rgb[2].toInt().coerceIn(0, 255),
                    )
                }
            }
        }
    }

    fun rgbToLab(r: Double, g: Double, b: Double): DoubleArray {
        fun invGamma(u: Double): Double {
            val x = u / 255.0
            return if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
        }
        val R = invGamma(r)
        val G = invGamma(g)
        val B = invGamma(b)
        var X = R * 0.412453 + G * 0.357580 + B * 0.180423
        var Y = R * 0.212671 + G * 0.715160 + B * 0.072169
        var Z = R * 0.019334 + G * 0.119193 + B * 0.950227
        X /= 0.950456
        Z /= 1.088754
        fun f(t: Double) = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116.0
        val fx = f(X)
        val fy = f(Y)
        val fz = f(Z)
        return doubleArrayOf(
            (116 * fy - 16) * (255.0 / 100.0),
            500 * (fx - fy) + 128,
            200 * (fy - fz) + 128,
        )
    }

    fun labToRgb(L: Double, a: Double, bLab: Double): DoubleArray {
        val fy = (L * (100.0 / 255.0) + 16) / 116.0
        val fx = (a - 128.0) / 500.0 + fy
        val fz = fy - (bLab - 128.0) / 200.0
        fun finv(t: Double): Double {
            val t3 = t * t * t
            return if (t3 > 0.008856) t3 else (t - 16.0 / 116.0) / 7.787
        }
        val X = finv(fx) * 0.950456
        val Y = finv(fy)
        val Z = finv(fz) * 1.088754
        fun gamma(u: Double): Double {
            val x = max(0.0, u)
            val srgb = if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1.0 / 2.4) - 0.055
            return min(255.0, max(0.0, srgb * 255.0))
        }
        val R = 3.240479 * X - 1.537150 * Y - 0.498535 * Z
        val G = -0.969256 * X + 1.875992 * Y + 0.041556 * Z
        val B = 0.055648 * X - 0.204043 * Y + 1.057311 * Z
        return doubleArrayOf(gamma(R), gamma(G), gamma(B))
    }
}

package com.divehub.app.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.divehub.app.R
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * On-device match of backend MediaBrandingService: logo + “colored by DiveHub”
 * at 50% opacity, bottom-trailing.
 */
object ProcessedMediaBranding {
    const val CAPTION = "colored by DiveHub"
    const val OPACITY = 0.5f

    fun watermarkJpeg(context: Context, jpeg: ByteArray): ByteArray {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, opts) ?: return jpeg
        var stamped: Bitmap? = null
        return try {
            stamped = stamp(context, decoded)
            val out = ByteArrayOutputStream()
            if (!stamped.compress(Bitmap.CompressFormat.JPEG, 92, out)) jpeg else out.toByteArray()
        } finally {
            if (stamped != null && stamped !== decoded) stamped.recycle()
            decoded.recycle()
        }
    }

    /** Transparent full-frame overlay (logo + caption) for burning into video frames. */
    fun overlayBitmap(context: Context, width: Int, height: Int): Bitmap? {
        if (width < 32 || height < 32) return null
        val blank = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return try {
            stamp(context, blank)
        } finally {
            blank.recycle()
        }
    }

    fun stamp(context: Context, source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 32 || h < 32) return source

        val work = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val canvas = Canvas(work)

        val margin = max(8, (w * 0.03).roundToInt())
        val gap = max(4, (w * 0.012).roundToInt())
        val fontSize = min(42, max(18, (w * 0.028).roundToInt()))
        val textWidthApprox = (CAPTION.length * fontSize * 0.55).roundToInt()
        val textHeight = (fontSize * 1.25).roundToInt()
        val logoTargetH = min(56, max(22, (textHeight * 1.35).roundToInt()))

        var logoW = 0
        var logoH = 0
        var scaledLogo: Bitmap? = null
        val rawLogo = BitmapFactory.decodeResource(context.resources, R.drawable.brand_logo_mask)
        if (rawLogo != null && rawLogo.height > 0) {
            val scale = logoTargetH.toFloat() / rawLogo.height
            logoW = max(1, (rawLogo.width * scale).roundToInt())
            logoH = logoTargetH
            scaledLogo = Bitmap.createScaledBitmap(rawLogo, logoW, logoH, true)
            if (scaledLogo != rawLogo) rawLogo.recycle()
        }

        val hasLogo = scaledLogo != null
        val blockW = logoW + (if (hasLogo) gap else 0) + textWidthApprox
        val blockH = max(logoH, textHeight)
        val left = max(0, w - blockW - margin).toFloat()
        val top = max(0, h - blockH - margin).toFloat()
        val textX = left + logoW + (if (hasLogo) gap else 0)
        val textY = top + ((blockH + fontSize) / 2f).roundToInt()
        val shadowBlur = max(1, (fontSize * 0.15).roundToInt()).toFloat()
        val shadowDy = max(1, (fontSize * 0.06).roundToInt()).toFloat()

        scaledLogo?.let { logo ->
            val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (OPACITY * 255).roundToInt() }
            val logoTop = top + (blockH - logoH) / 2f
            canvas.drawBitmap(logo, left, logoTop, logoPaint)
            logo.recycle()
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = (OPACITY * 255).roundToInt()
            textSize = fontSize.toFloat()
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setShadowLayer(shadowBlur, 0f, shadowDy, Color.argb((0.45f * 255).roundToInt(), 0, 0, 0))
        }
        canvas.drawText(CAPTION, textX, textY.toFloat(), textPaint)
        return work
    }
}

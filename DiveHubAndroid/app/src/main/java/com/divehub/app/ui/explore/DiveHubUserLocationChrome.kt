package com.divehub.app.ui.explore

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

/** MapKit-like blue “you are here” dot (not osmdroid’s white navigation arrow). */
object DiveHubUserLocationChrome {
    fun blueDotBitmap(context: Context): Bitmap {
        val dp = context.resources.displayMetrics.density
        val size = (22 * dp).toInt().coerceAtLeast(18)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f
        val cy = size / 2f
        canvas.drawCircle(
            cx,
            cy,
            size / 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x552F7BFF
                style = Paint.Style.FILL
            },
        )
        canvas.drawCircle(
            cx,
            cy,
            size / 2f - 3f * dp,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF2F7BFF.toInt()
                style = Paint.Style.FILL
            },
        )
        canvas.drawCircle(
            cx,
            cy,
            size / 2f - 3f * dp,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2f * dp
            },
        )
        return bitmap
    }

    fun blueDotDrawable(context: Context): Drawable =
        BitmapDrawable(context.resources, blueDotBitmap(context))
}

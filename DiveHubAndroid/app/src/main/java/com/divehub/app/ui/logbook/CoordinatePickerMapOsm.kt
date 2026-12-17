package com.divehub.app.ui.logbook

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toDrawable
import com.divehub.app.ui.explore.DiveHubMapTileSources
import com.divehub.app.ui.explore.TouchDisallowMapView
import com.divehub.app.ui.theme.LocalDiveHubDarkTheme
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker

/**
 * Compact tap-to-pick coordinate map (iOS [CoordinatePickerMapView] parity via osmdroid).
 */
@Composable
fun CoordinatePickerMapOsm(
    pickedLatLng: Pair<Double, Double>?,
    onPick: (latitude: Double, longitude: Double) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    /** Camera center when there is no pin yet (iOS default ~Gulf). */
    initialCenter: Pair<Double, Double> = 25.0 to 55.0,
    initialZoom: Double = 4.0,
    /** Zoom used when centering on a picked/site coordinate. */
    pickZoom: Double = 10.0,
) {
    val context = LocalContext.current
    val darkTheme = LocalDiveHubDarkTheme.current
    val pinIcon = remember(context) { createMapPickPinDrawable(context) }
    val mapRef = remember { arrayOfNulls<MapView>(1) }
    val markerRef = remember { arrayOfNulls<Marker>(1) }
    val lastDark = remember { booleanArrayOf(darkTheme) }
    val onPickRef = remember { arrayOf(onPick) }
    onPickRef[0] = onPick

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .clipToBounds(),
        factory = {
            TouchDisallowMapView(it).apply {
                DiveHubMapTileSources.applyTo(this, darkTheme)
                lastDark[0] = darkTheme
                setBuiltInZoomControls(false)
                setMultiTouchControls(true)
                setTilesScaledToDpi(true)
                isHorizontalMapRepetitionEnabled = true
                isVerticalMapRepetitionEnabled = false
                minZoomLevel = 3.0
                maxZoomLevel = 19.0
                val start = pickedLatLng ?: initialCenter
                controller.setZoom(if (pickedLatLng != null) pickZoom else initialZoom)
                controller.setCenter(GeoPoint(start.first, start.second))
                mapRef[0] = this

                overlays.add(
                    0,
                    MapEventsOverlay(
                        object : MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                                if (p == null) return false
                                if (!p.latitude.isFinite() || !p.longitude.isFinite()) return false
                                onPickRef[0](p.latitude, p.longitude)
                                return true
                            }

                            override fun longPressHelper(p: GeoPoint?): Boolean = false
                        },
                    ),
                )
            }
        },
        update = { map ->
            if (lastDark[0] != darkTheme) {
                DiveHubMapTileSources.applyTo(map, darkTheme)
                lastDark[0] = darkTheme
            }
            syncPickMarker(map, markerRef, pinIcon, pickedLatLng)
        },
    )

    LaunchedEffect(pickedLatLng?.first, pickedLatLng?.second) {
        val map = mapRef[0] ?: return@LaunchedEffect
        val pair = pickedLatLng ?: return@LaunchedEffect
        val (lat, lng) = pair
        if (!lat.isFinite() || !lng.isFinite()) return@LaunchedEffect
        map.controller.setZoom(pickZoom)
        map.controller.animateTo(GeoPoint(lat, lng))
    }

    DisposableEffect(Unit) {
        onDispose {
            mapRef[0]?.onDetach()
            mapRef[0] = null
            markerRef[0] = null
        }
    }
}

private fun syncPickMarker(
    map: MapView,
    markerRef: Array<Marker?>,
    icon: Drawable,
    pickedLatLng: Pair<Double, Double>?,
) {
    if (pickedLatLng == null) {
        markerRef[0]?.let { marker ->
            map.overlays.remove(marker)
            markerRef[0] = null
            map.invalidate()
        }
        return
    }
    val (lat, lng) = pickedLatLng
    val point = GeoPoint(lat, lng)
    val existing = markerRef[0]
    if (existing == null) {
        val marker = Marker(map).apply {
            position = point
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            this.icon = icon
            setOnMarkerClickListener { _, _ -> true }
        }
        markerRef[0] = marker
        map.overlays.add(marker)
    } else {
        existing.position = point
        existing.icon = icon
        if (!map.overlays.contains(existing)) {
            map.overlays.add(existing)
        }
    }
    map.invalidate()
}

private fun createMapPickPinDrawable(context: android.content.Context): Drawable {
    val density = context.resources.displayMetrics.density
    val w = (28 * density).toInt().coerceAtLeast(24)
    val h = (36 * density).toInt().coerceAtLeast(30)
    val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE53935.toInt()
        style = Paint.Style.FILL
    }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    val cx = w / 2f
    val cy = h * 0.38f
    val radius = w * 0.28f
    canvas.drawCircle(cx, cy, radius, fill)
    canvas.drawCircle(cx, cy, radius, stroke)
    val path = Path().apply {
        moveTo(cx - radius * 0.72f, cy + radius * 0.35f)
        lineTo(cx, h - 2f * density)
        lineTo(cx + radius * 0.72f, cy + radius * 0.35f)
        close()
    }
    canvas.drawPath(path, fill)
    return bitmap.toDrawable(context.resources)
}

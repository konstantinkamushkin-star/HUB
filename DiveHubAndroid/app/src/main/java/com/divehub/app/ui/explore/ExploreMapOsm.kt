package com.divehub.app.ui.explore

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.divehub.app.R
import com.divehub.app.data.remote.dto.ExploreDiveSite
import com.divehub.app.ui.theme.LocalDiveHubDarkTheme
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

data class ExploreMapActions(
    val zoomIn: () -> Unit,
    val zoomOut: () -> Unit,
    val centerOn: (Double, Double) -> Unit,
    /** lat, lng, zoomLevel — iOS “show on map” span */
    val centerOnZoom: (Double, Double, Double) -> Unit,
)

@Composable
fun ExploreMapOsm(
    sites: List<ExploreDiveSite>,
    onSiteTap: (ExploreDiveSite) -> Unit,
    onActionsReady: (ExploreMapActions) -> Unit,
    /** iOS `showsUserLocation` — blue MapKit-style dot (never osmdroid’s white arrow). */
    showUserLocation: Boolean = false,
    userLatLng: Pair<Double, Double>? = null,
    /**
     * iOS `onValueChange(of: mapRegion)` → `loadMapSites`.
     * Emits north/south/east/west after pan/zoom settles (~450ms).
     */
    onViewportSettled: ((north: Double, south: Double, east: Double, west: Double) -> Unit)? = null,
) {
    val context = LocalContext.current
    val darkTheme = LocalDiveHubDarkTheme.current
    val markerIcon = remember(context) { createDiveHubMarker(context) }
    val userDotIcon = remember(context) { DiveHubUserLocationChrome.blueDotDrawable(context) }
    val mapRef = remember { arrayOfNulls<MapView>(1) }
    val userMarkerRef = remember { arrayOfNulls<Marker>(1) }
    val viewportInitialized = remember { booleanArrayOf(false) }
    val userMovedCamera = remember { booleanArrayOf(false) }
    val lastSitesSignature = remember { intArrayOf(0) }
    val lastDark = remember { booleanArrayOf(darkTheme) }
    val settleRunnable = remember { arrayOfNulls<Runnable>(1) }
    val viewportCallback = remember { arrayOfNulls<((Double, Double, Double, Double) -> Unit)?>(1) }
    val suppressViewportNotifyUntil = remember { longArrayOf(0L) }
    viewportCallback[0] = onViewportSettled

    fun notifyViewport(map: MapView) {
        if (System.currentTimeMillis() < suppressViewportNotifyUntil[0]) return
        val callback = viewportCallback[0] ?: return
        val box = map.boundingBox ?: return
        callback(box.latNorth, box.latSouth, box.lonEast, box.lonWest)
    }

    fun markProgrammaticCamera(durationMs: Long = 600L) {
        suppressViewportNotifyUntil[0] = System.currentTimeMillis() + durationMs
    }

    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        factory = {
            TouchDisallowMapView(it).apply {
                DiveHubMapTileSources.applyTo(this, darkTheme)
                lastDark[0] = darkTheme
                setBuiltInZoomControls(false)
                setMultiTouchControls(true)
                setTilesScaledToDpi(true)
                // MapKit wraps the world east–west; keep vertical locked (poles).
                isHorizontalMapRepetitionEnabled = true
                isVerticalMapRepetitionEnabled = false
                minZoomLevel = 3.0
                maxZoomLevel = 19.0
                controller.setZoom(4.0)
                controller.setCenter(GeoPoint(25.7617, -80.1918))
                mapRef[0] = this

                if (onViewportSettled != null) {
                    addMapListener(
                        object : MapListener {
                            override fun onScroll(event: ScrollEvent?): Boolean {
                                if (System.currentTimeMillis() >= suppressViewportNotifyUntil[0]) {
                                    userMovedCamera[0] = true
                                    viewportInitialized[0] = true
                                }
                                scheduleViewportNotify(this@apply)
                                return false
                            }

                            override fun onZoom(event: ZoomEvent?): Boolean {
                                if (System.currentTimeMillis() >= suppressViewportNotifyUntil[0]) {
                                    userMovedCamera[0] = true
                                    viewportInitialized[0] = true
                                }
                                scheduleViewportNotify(this@apply)
                                return false
                            }

                            private fun scheduleViewportNotify(map: MapView) {
                                if (System.currentTimeMillis() < suppressViewportNotifyUntil[0]) return
                                settleRunnable[0]?.let { map.removeCallbacks(it) }
                                val r = Runnable { notifyViewport(map) }
                                settleRunnable[0] = r
                                map.postDelayed(r, 450L)
                            }
                        },
                    )
                }
            }
        },
        update = { map ->
            if (lastDark[0] != darkTheme) {
                DiveHubMapTileSources.applyTo(map, darkTheme)
                lastDark[0] = darkTheme
            }

            val signature = 31 * sites.size + sites.fold(0) { acc, site -> 31 * acc + site.id.hashCode() }
            if (signature != lastSitesSignature[0]) {
                lastSitesSignature[0] = signature
                map.overlays.removeAll { overlay ->
                    overlay is Marker && overlay !== userMarkerRef[0]
                }
                sites.take(500).forEach { site ->
                    map.overlays.add(site.asMarker(map, markerIcon, onSiteTap))
                }
            }

            syncUserLocationMarker(
                map = map,
                userMarkerRef = userMarkerRef,
                icon = userDotIcon,
                showUserLocation = showUserLocation,
                userLatLng = userLatLng,
            )

            // When bounds loading is wired, don't yank the camera back to pins on every fetch.
            // Only auto-fit once if the user hasn't moved and we have no viewport callback yet.
            if (onViewportSettled == null &&
                sites.isNotEmpty() &&
                !viewportInitialized[0] &&
                !userMovedCamera[0]
            ) {
                markProgrammaticCamera()
                if (sites.size == 1) {
                    map.controller.setZoom(10.5)
                    map.controller.setCenter(GeoPoint(sites.first().latitude, sites.first().longitude))
                } else if (sites.size > 40) {
                    map.controller.setZoom(5.8)
                    map.controller.setCenter(GeoPoint(sites.first().latitude, sites.first().longitude))
                } else {
                    val lats = sites.map { it.latitude }
                    val lngs = sites.map { it.longitude }
                    val box = BoundingBox(
                        lats.maxOrNull() ?: 0.0,
                        lngs.maxOrNull() ?: 0.0,
                        lats.minOrNull() ?: 0.0,
                        lngs.minOrNull() ?: 0.0,
                    )
                    map.post {
                        markProgrammaticCamera()
                        map.zoomToBoundingBox(box, true, 120)
                    }
                }
                viewportInitialized[0] = true
            }
            map.invalidate()
        },
    )

    LaunchedEffect(mapRef[0]) {
        val map = mapRef[0] ?: return@LaunchedEffect
        onActionsReady(
            ExploreMapActions(
                zoomIn = {
                    markProgrammaticCamera(300L)
                    map.controller.setZoom(map.zoomLevelDouble + 1.0)
                },
                zoomOut = {
                    markProgrammaticCamera(300L)
                    map.controller.setZoom(map.zoomLevelDouble - 1.0)
                },
                centerOn = { lat, lng ->
                    markProgrammaticCamera()
                    map.controller.animateTo(GeoPoint(lat, lng))
                },
                centerOnZoom = { lat, lng, zoom ->
                    markProgrammaticCamera()
                    map.controller.setZoom(zoom)
                    map.controller.animateTo(GeoPoint(lat, lng))
                },
            ),
        )
        if (onViewportSettled != null) {
            map.post { notifyViewport(map) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mapRef[0]?.let { map ->
                settleRunnable[0]?.let { map.removeCallbacks(it) }
            }
        }
    }
}

/** Always a blue MapKit-style dot — never the osmdroid white navigation chevron. */
internal fun syncUserLocationMarker(
    map: MapView,
    userMarkerRef: Array<Marker?>,
    icon: Drawable,
    showUserLocation: Boolean,
    userLatLng: Pair<Double, Double>?,
) {
    if (!showUserLocation || userLatLng == null) {
        userMarkerRef[0]?.let { marker ->
            map.overlays.remove(marker)
            userMarkerRef[0] = null
        }
        return
    }
    val (lat, lng) = userLatLng
    val existing = userMarkerRef[0]
    if (existing == null) {
        val marker = Marker(map).apply {
            position = GeoPoint(lat, lng)
            title = "You"
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            this.icon = icon
            setOnMarkerClickListener { _, _ -> true }
        }
        userMarkerRef[0] = marker
        map.overlays.add(marker)
    } else {
        existing.position = GeoPoint(lat, lng)
        existing.icon = icon
        if (!map.overlays.contains(existing)) {
            map.overlays.add(existing)
        }
    }
}

private fun createDiveHubMarker(context: Context): Drawable {
    val dp = context.resources.displayMetrics.density
    val w = (40 * dp).toInt().coerceAtLeast(36)
    val h = w
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val logo = ContextCompat.getDrawable(context, R.drawable.brand_logo_mask)
    if (logo != null) {
        logo.setBounds(0, 0, w, h)
        logo.draw(canvas)
    }
    return BitmapDrawable(context.resources, bitmap)
}

private fun ExploreDiveSite.asMarker(
    map: MapView,
    icon: Drawable?,
    onTap: (ExploreDiveSite) -> Unit,
): Marker {
    return Marker(map).apply {
        position = GeoPoint(latitude, longitude)
        title = name
        snippet = "${diveType} • ${difficulty}"
        setAnchor(Marker.ANCHOR_CENTER, 1f)
        this.icon = icon
        setOnMarkerClickListener { _, _ ->
            onTap(this@asMarker)
            true
        }
    }
}

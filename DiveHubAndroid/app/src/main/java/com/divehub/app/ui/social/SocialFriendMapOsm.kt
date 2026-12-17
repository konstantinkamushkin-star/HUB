package com.divehub.app.ui.social

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.divehub.app.data.remote.dto.DiscoverNearbyDto
import com.divehub.app.data.remote.dto.FriendLocationDto
import com.divehub.app.ui.explore.DiveHubMapTileSources
import com.divehub.app.ui.explore.DiveHubUserLocationChrome
import com.divehub.app.ui.explore.TouchDisallowMapView
import com.divehub.app.ui.theme.LocalDiveHubDarkTheme
import com.divehub.app.ui.explore.syncUserLocationMarker
import coil.ImageLoader
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.divehub.app.ui.components.ProfileAvatarPresets
import com.divehub.app.util.absoluteMediaUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/** Consume scroll deltas so a parent verticalScroll / sheet does not steal map pans. */
@Composable
fun rememberMapPanNestedScrollConnection(): NestedScrollConnection = remember {
    object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = available
    }
}

enum class SocialMapPinKind {
    Friend,
    Discover,
    Self,
}

data class SocialMapPin(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val title: String,
    val kind: SocialMapPinKind,
    val userId: String? = null,
    val avatarUrl: String? = null,
    val distanceKm: Double? = null,
    val updatedAt: String? = null,
)

data class SocialMapActions(
    val zoomIn: () -> Unit,
    val zoomOut: () -> Unit,
    val centerOn: (Double, Double) -> Unit,
    val centerOnZoom: (lat: Double, lng: Double, zoom: Double) -> Unit,
)

/** Visible half-span in km from current map zoom (approx). */
fun mapViewRadiusKm(map: MapView): Double {
    val bbox = map.boundingBox ?: return 20_015.0
    val latSpan = (bbox.latNorth - bbox.latSouth).coerceAtLeast(0.0)
    val lngSpan = (bbox.lonEast - bbox.lonWest).coerceAtLeast(0.0)
    val midLatRad = Math.toRadians((bbox.latNorth + bbox.latSouth) / 2.0)
    val halfLatKm = (latSpan / 2.0) * 111.32
    val halfLngKm = (lngSpan / 2.0) * 111.32 * cos(midLatRad).coerceAtLeast(0.2)
    return min(20_015.0, max(50.0, max(halfLatKm, halfLngKm) * 1.25))
}

@Composable
fun SocialFriendMapOsm(
    pins: List<SocialMapPin>,
    imageApiRoot: String,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(220.dp),
    mapHeight: Dp? = null,
    showUserLocation: Boolean = false,
    userLatLng: Pair<Double, Double>? = null,
    /** Fit all pins once (friends world map). Off for discover-by-pan. */
    autoFitPins: Boolean = true,
    onPinTap: (SocialMapPin) -> Unit = {},
    onActionsReady: (SocialMapActions) -> Unit = {},
    onViewportSettled: ((centerLat: Double, centerLng: Double, radiusKm: Double) -> Unit)? = null,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { context.imageLoader }
    val darkTheme = LocalDiveHubDarkTheme.current
    val userDotIcon = remember(context) { DiveHubUserLocationChrome.blueDotDrawable(context) }
    val mapRef = remember { arrayOfNulls<MapView>(1) }
    val userMarkerRef = remember { arrayOfNulls<Marker>(1) }
    val markerRefs = remember { mutableMapOf<String, Marker>() }
    var avatarIconsRevision by remember { mutableIntStateOf(0) }
    val lastFittedPinIds = remember { arrayOfNulls<String>(1) }
    val userMovedCamera = remember { booleanArrayOf(false) }
    val pinIconCache = remember { mutableMapOf<String, Drawable>() }
    val pinsRef = remember { arrayOf(pins) }
    pinsRef[0] = pins
    val settleRunnable = remember { arrayOfNulls<Runnable>(1) }
    val viewportCallback = remember { arrayOfNulls<((Double, Double, Double) -> Unit)?>(1) }
    val suppressViewportNotifyUntil = remember { longArrayOf(0L) }
    val lastDark = remember { booleanArrayOf(darkTheme) }
    viewportCallback[0] = onViewportSettled

    val mapModifier = if (mapHeight != null) {
        modifier
            .fillMaxWidth()
            .height(mapHeight)
            .clipToBounds()
    } else {
        modifier.clipToBounds()
    }

    val overlayPins = remember(pins) { pins.filter { it.kind != SocialMapPinKind.Self } }

    LaunchedEffect(overlayPins, imageApiRoot) {
        var changed = false
        for (pin in overlayPins) {
            val cacheKey = pinIconCacheKey(pin)
            if (pinIconCache.containsKey(cacheKey)) continue
            val icon = resolvePinIcon(
                context = context,
                loader = imageLoader,
                apiRoot = imageApiRoot,
                pin = pin,
            )
            pinIconCache[cacheKey] = icon
            changed = true
        }
        if (changed) avatarIconsRevision++
    }

    fun notifyViewport(map: MapView) {
        if (System.currentTimeMillis() < suppressViewportNotifyUntil[0]) return
        val callback = viewportCallback[0] ?: return
        val center = map.mapCenter ?: return
        callback(center.latitude, center.longitude, mapViewRadiusKm(map))
    }

    fun markProgrammaticCamera(durationMs: Long = 600L) {
        suppressViewportNotifyUntil[0] = System.currentTimeMillis() + durationMs
    }

    AndroidView(
        modifier = mapModifier,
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
                controller.setZoom(3.0)
                controller.setCenter(GeoPoint(20.0, 0.0))
                mapRef[0] = this

                if (onViewportSettled != null) {
                    addMapListener(
                        object : MapListener {
                            override fun onScroll(event: ScrollEvent?): Boolean {
                                if (System.currentTimeMillis() >= suppressViewportNotifyUntil[0]) {
                                    userMovedCamera[0] = true
                                }
                                scheduleViewportNotify(this@apply)
                                return false
                            }

                            override fun onZoom(event: ZoomEvent?): Boolean {
                                if (System.currentTimeMillis() >= suppressViewportNotifyUntil[0]) {
                                    userMovedCamera[0] = true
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

            // Re-run marker sync when avatars finish loading.
            @Suppress("UNUSED_VARIABLE")
            val iconsRevision = avatarIconsRevision

            val activeIds = overlayPins.map { it.id }.toSet()
            markerRefs.keys.toList().forEach { id ->
                if (id !in activeIds) {
                    markerRefs.remove(id)?.let { map.overlays.remove(it) }
                }
            }

            overlayPins.forEach { pin ->
                val cacheKey = pinIconCacheKey(pin)
                val icon = pinIconCache[cacheKey] ?: placeholderPinIcon(context, pin)

                val existing = markerRefs[pin.id]
                if (existing != null) {
                    existing.position = GeoPoint(pin.latitude, pin.longitude)
                    existing.title = pin.title
                    if (existing.icon !== icon) {
                        existing.icon = icon
                    }
                } else {
                    val pinId = pin.id
                    val marker = Marker(map).apply {
                        position = GeoPoint(pin.latitude, pin.longitude)
                        title = pin.title
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        this.icon = icon
                        setOnMarkerClickListener { _, _ ->
                            pinsRef[0].find { it.id == pinId }?.let(onPinTap)
                            true
                        }
                    }
                    map.overlays.add(marker)
                    markerRefs[pin.id] = marker
                }
            }

            syncUserLocationMarker(
                map = map,
                userMarkerRef = userMarkerRef,
                icon = userDotIcon,
                showUserLocation = showUserLocation,
                userLatLng = userLatLng,
            )

            if (autoFitPins && !userMovedCamera[0]) {
                val fitPins = buildList {
                    addAll(overlayPins)
                    if (showUserLocation) {
                        userLatLng?.let { (lat, lng) ->
                            add(
                                SocialMapPin(
                                    id = "self-fit",
                                    latitude = lat,
                                    longitude = lng,
                                    title = "You",
                                    kind = SocialMapPinKind.Self,
                                ),
                            )
                        }
                    }
                }
                // Re-fit when the friend pin set changes (fixes: GPS arrived first → map
                // locked on self before friend locations loaded).
                val pinIdsKey = buildList {
                    addAll(overlayPins.map { it.id })
                    if (showUserLocation && userLatLng != null) add("self-fit")
                }.sorted().joinToString("|")
                val shouldFit = fitPins.isNotEmpty() && pinIdsKey != lastFittedPinIds[0]
                if (shouldFit) {
                    lastFittedPinIds[0] = pinIdsKey
                    markProgrammaticCamera()
                    if (fitPins.size == 1) {
                        map.controller.setZoom(13.0)
                        map.controller.setCenter(GeoPoint(fitPins.first().latitude, fitPins.first().longitude))
                    } else {
                        val lats = fitPins.map { it.latitude }
                        val lngs = fitPins.map { it.longitude }
                        val box = BoundingBox(
                            lats.maxOrNull() ?: 0.0,
                            lngs.maxOrNull() ?: 0.0,
                            lats.minOrNull() ?: 0.0,
                            lngs.minOrNull() ?: 0.0,
                        )
                        map.post {
                            markProgrammaticCamera()
                            map.zoomToBoundingBox(box, false, 80)
                        }
                    }
                }
            }
            map.invalidate()
        },
    )

    LaunchedEffect(mapRef[0]) {
        val map = mapRef[0] ?: return@LaunchedEffect
        onActionsReady(
            SocialMapActions(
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

fun friendPinsForMap(locations: List<FriendLocationDto>): List<SocialMapPin> =
    locations.map { pin ->
        SocialMapPin(
            id = pin.userId,
            latitude = pin.latitude,
            longitude = pin.longitude,
            title = pin.displayName(),
            kind = SocialMapPinKind.Friend,
            userId = pin.userId,
            avatarUrl = pin.avatarUrl,
            distanceKm = pin.distanceKm,
            updatedAt = pin.updatedAt,
        )
    }

fun discoverPinsForMap(users: List<DiscoverNearbyDto>): List<SocialMapPin> =
    users.map { user ->
        SocialMapPin(
            id = user.userId,
            latitude = user.latitude,
            longitude = user.longitude,
            title = user.displayName(),
            kind = SocialMapPinKind.Discover,
            userId = user.userId,
            avatarUrl = user.avatarUrl,
            distanceKm = user.distanceKm,
            updatedAt = user.updatedAt,
        )
    }

private fun pinIconCacheKey(pin: SocialMapPin): String =
    "${pin.kind}:${pin.id}:${pin.avatarUrl.orEmpty()}"

private fun placeholderPinIcon(context: Context, pin: SocialMapPin): Drawable {
    val preset = ProfileAvatarPresets.itemForAvatarUrl(pin.avatarUrl)?.drawableRes
        ?.let { ContextCompat.getDrawable(context, it) }
    return createAvatarPinIcon(
        context = context,
        title = pin.title,
        kind = pin.kind,
        overlayDrawable = preset,
    )
}

private suspend fun resolvePinIcon(
    context: Context,
    loader: ImageLoader,
    apiRoot: String,
    pin: SocialMapPin,
): Drawable {
    val preset = ProfileAvatarPresets.itemForAvatarUrl(pin.avatarUrl)
    if (preset != null) {
        val drawable = ContextCompat.getDrawable(context, preset.drawableRes)
        return createAvatarPinIcon(
            context = context,
            title = pin.title,
            kind = pin.kind,
            overlayDrawable = drawable,
        )
    }
    val raw = pin.avatarUrl?.trim().orEmpty()
    if (raw.isNotEmpty()) {
        loadRemoteAvatarPinIcon(context, loader, apiRoot, pin)?.let { return it }
    }
    return placeholderPinIcon(context, pin)
}

private suspend fun loadRemoteAvatarPinIcon(
    context: Context,
    loader: ImageLoader,
    apiRoot: String,
    pin: SocialMapPin,
): Drawable? = withContext(Dispatchers.IO) {
    val raw = pin.avatarUrl?.trim().orEmpty()
    if (raw.isEmpty()) return@withContext null
    val model = absoluteMediaUrl(apiRoot, raw).ifBlank { raw }
    if (!model.startsWith("http", ignoreCase = true)) return@withContext null
    val result = runCatching {
        loader.execute(
            ImageRequest.Builder(context)
                .data(model)
                .allowHardware(false)
                .build(),
        )
    }.getOrNull()
    if (result !is SuccessResult) return@withContext null
    val bitmap = drawableToBitmap(result.drawable) ?: return@withContext null
    createAvatarPinIcon(
        context = context,
        title = pin.title,
        kind = pin.kind,
        photo = bitmap,
    )
}

private fun drawableToBitmap(drawable: Drawable): Bitmap? {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val w = drawable.intrinsicWidth.coerceAtLeast(1)
    val h = drawable.intrinsicHeight.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

private fun createAvatarPinIcon(
    context: Context,
    title: String,
    kind: SocialMapPinKind,
    photo: Bitmap? = null,
    overlayDrawable: Drawable? = null,
): Drawable {
    val size = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = size * 0.08f
        color = when (kind) {
            SocialMapPinKind.Friend -> 0xFF007AFF.toInt()
            SocialMapPinKind.Discover -> 0xFFFF9500.toInt()
            SocialMapPinKind.Self -> 0xFF34C759.toInt()
        }
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE8EEF4.toInt()
    }
    val cx = size / 2f
    val cy = size / 2f
    val r = size / 2f - 2f
    canvas.drawCircle(cx, cy, r, fill)
    when {
        photo != null -> {
            val inset = border.strokeWidth + 1f
            val innerR = r - inset
            val diameter = (innerR * 2).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(photo, diameter, diameter, true)
            val save = canvas.save()
            canvas.clipPath(
                Path().apply { addCircle(cx, cy, innerR, Path.Direction.CW) },
            )
            canvas.drawBitmap(scaled, cx - innerR, cy - innerR, null)
            canvas.restoreToCount(save)
        }
        overlayDrawable != null -> {
            val pad = (size * 0.14f).toInt()
            overlayDrawable.setBounds(pad, pad, size - pad, size - pad)
            overlayDrawable.draw(canvas)
        }
        else -> {
            val initials = title.split(Regex("""[\s\-]+"""))
                .filter { it.isNotBlank() }
                .take(2)
                .mapNotNull { it.firstOrNull()?.uppercaseChar()?.toString() }
                .joinToString("")
                .ifEmpty { title.trim().take(1).uppercase().ifEmpty { "?" } }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF3C3C43.toInt()
                textSize = size * 0.34f
                textAlign = Paint.Align.CENTER
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            }
            canvas.drawText(initials, cx, cy - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
        }
    }
    canvas.drawCircle(cx, cy, r - border.strokeWidth / 2f, border)
    return BitmapDrawable(context.resources, bitmap)
}

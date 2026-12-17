package com.divehub.app.ui.explore

import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.views.MapView

/**
 * Exact parity with iOS [DiveHubRasterTileOverlay]:
 * OSM raster for both themes. Dark mode applies the CSS-equivalent of
 * `invert(1) hue-rotate(180deg) brightness(95%) contrast(90%)` at draw time
 * so water stays blue. Carto Dark Matter is no longer used — those tiles now
 * watermark "API KEY REQUIRED" without a CARTO key.
 */
object DiveHubMapTileSources {
    val osmLight: ITileSource = XYTileSource(
        "DiveHub-OSM-Main-v2",
        0,
        19,
        256,
        ".png",
        arrayOf(
            "https://a.tile.openstreetmap.org/",
            "https://b.tile.openstreetmap.org/",
            "https://c.tile.openstreetmap.org/",
        ),
        "© OpenStreetMap contributors",
    )

    /**
     * Combined sRGB color matrix matching iOS `DiveHubRasterTileOverlay`.
     * Translation column is 0–255 (Android ColorMatrix).
     */
    private val darkOsmColorFilter: ColorFilter = ColorMatrixColorFilter(
        ColorMatrix(
            floatArrayOf(
                0.490770f, -1.222650f, -0.123120f, 0f, 230.825f,
                -0.364230f, -0.367650f, -0.123120f, 0f, 230.825f,
                -0.364230f, -1.222650f, 0.731880f, 0f, 230.825f,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )

    /** Apply the same basemap DiveHub uses on iOS MapKit tile overlays. */
    fun applyTo(map: MapView, dark: Boolean) {
        if (map.tileProvider.tileSource?.name() != osmLight.name()) {
            map.setTileSource(osmLight)
        }
        map.overlayManager.tilesOverlay.setColorFilter(if (dark) darkOsmColorFilter else null)
        // Avoid a flash of the default gray while tiles load (iOS replaces map content).
        map.setBackgroundColor(if (dark) Color.parseColor("#1A1A1A") else Color.parseColor("#E8EEF4"))
        map.invalidate()
    }
}

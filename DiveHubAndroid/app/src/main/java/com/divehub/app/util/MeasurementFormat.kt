package com.divehub.app.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.divehub.app.AppGraph
import kotlin.math.roundToInt

private const val METERS_TO_FEET = 3.280839895

/** Format stored depth (meters) for display — matches iOS `formatDepth`. */
fun formatDepthMeters(meters: Double, metric: Boolean): String {
    if (meters <= 0) return "—"
    return if (metric) {
        "${meters.roundToInt()}m"
    } else {
        "${(meters * METERS_TO_FEET).roundToInt()}ft"
    }
}

/** Format stored temperature (°C) for display — matches iOS logbook stats. */
fun formatTemperatureCelsius(celsius: Double, metric: Boolean): String {
    return if (metric) {
        "${celsius.roundToInt()}°C"
    } else {
        "${celsiusToFahrenheit(celsius).roundToInt()}°F"
    }
}

fun celsiusToFahrenheit(celsius: Double): Double = celsius * 9.0 / 5.0 + 32.0

@Composable
fun rememberMeasurementMetric(graph: AppGraph): Boolean {
    val metric by graph.tokenStore.measurementMetricFlow.collectAsState(initial = true)
    return metric
}

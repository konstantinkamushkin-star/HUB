package com.divehub.app.data.local

import android.content.Context

data class StoredUserLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double?,
    val savedAtMs: Long,
)

/** Persists the last known device coordinates for social map / discover when sharing is on. */
class UserLastLocationStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(latitude: Double, longitude: Double, accuracyMeters: Double?) {
        prefs.edit()
            .putLong(KEY_SAVED_AT, System.currentTimeMillis())
            .putFloat(KEY_LAT, latitude.toFloat())
            .putFloat(KEY_LNG, longitude.toFloat())
            .apply {
                if (accuracyMeters != null && accuracyMeters >= 0) {
                    putFloat(KEY_ACCURACY, accuracyMeters.toFloat())
                } else {
                    remove(KEY_ACCURACY)
                }
            }
            .apply()
    }

    fun load(): StoredUserLocation? {
        if (!prefs.contains(KEY_LAT) || !prefs.contains(KEY_LNG)) return null
        return StoredUserLocation(
            latitude = prefs.getFloat(KEY_LAT, 0f).toDouble(),
            longitude = prefs.getFloat(KEY_LNG, 0f).toDouble(),
            accuracyMeters = prefs.getFloat(KEY_ACCURACY, -1f).takeIf { it >= 0 }?.toDouble(),
            savedAtMs = prefs.getLong(KEY_SAVED_AT, 0L),
        )
    }

    companion object {
        private const val PREFS = "user_last_location"
        private const val KEY_LAT = "lat"
        private const val KEY_LNG = "lng"
        private const val KEY_ACCURACY = "accuracy"
        private const val KEY_SAVED_AT = "saved_at"
    }
}

package com.divehub.app.util

import com.google.gson.JsonParser
import retrofit2.HttpException
import java.util.Locale

/**
 * Detect legacy join/book conflicts after a prior success that the client
 * treated as failure (e.g. old 503 after seats committed, or timeout).
 */
object TripJoinBookErrors {
    fun isAlreadyOnTripConflict(error: Throwable?): Boolean {
        val http = generateSequence(error) { it?.cause }.filterIsInstance<HttpException>().firstOrNull()
            ?: return false
        if (http.code() != 409) return false
        val raw = runCatching { http.response()?.errorBody()?.string().orEmpty() }.getOrDefault("")
        val msg = extractMessage(raw).ifBlank { raw }
        val lower = msg.lowercase(Locale.ROOT)
        return lower.contains("already joined") ||
            lower.contains("already booked")
    }

    private fun extractMessage(raw: String): String {
        if (raw.isBlank()) return ""
        return try {
            val el = JsonParser.parseString(raw).asJsonObject
            when {
                el.has("message") && el.get("message").isJsonPrimitive ->
                    el.get("message").asString
                el.has("message") && el.get("message").isJsonArray -> {
                    val arr = el.getAsJsonArray("message")
                    (0 until arr.size()).joinToString("; ") { arr[it].asString }
                }
                else -> raw
            }
        } catch (_: Exception) {
            raw
        }
    }
}

package com.divehub.app.util

import android.content.Context
import com.divehub.app.R
import retrofit2.HttpException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

/** Maps raw network / API exception text into short, user-readable copy. */
object UserFacingError {
    private val ipv4 = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}\b""")
    private val hostWithPort = Regex("""(?i)[\w.-]+(?:/\d{1,3}(?:\.\d{1,3}){3})?:\d{2,5}""")
    private val httpCode = Regex("""(?i)\bHTTP\s*(\d{3})\b""")

    fun isNetworkLikeMessage(raw: String?): Boolean {
        val m = raw?.lowercase(Locale.ROOT).orEmpty()
        if (m.isBlank()) return false
        return m.contains("failed to connect") ||
            m.contains("unable to resolve") ||
            m.contains("network is unreachable") ||
            m.contains("failed to resolve") ||
            m.contains("connection refused") ||
            m.contains("connection reset") ||
            m.contains("connection timed out") ||
            m.contains("no route to host") ||
            m.contains("broken pipe") ||
            m.contains("ssl handshake") ||
            m.contains("cleartext") ||
            m.contains("timeout") ||
            m.contains("timed out") ||
            m.contains("after 30000ms") ||
            m.contains("unreachable") ||
            hostWithPort.containsMatchIn(m) ||
            (m.contains("connect") && ipv4.containsMatchIn(m))
    }

    /** True when the string looks like a debug/transport leak, not product copy. */
    fun isTechnicalNoise(raw: String?): Boolean {
        val m = raw?.trim().orEmpty()
        if (m.isEmpty()) return true
        if (isNetworkLikeMessage(m)) return true
        if (httpCode.containsMatchIn(m)) return true
        if (ipv4.containsMatchIn(m) && m.contains(':')) return true
        if (m.contains("api.dive-hub", ignoreCase = true)) return true
        if (m.contains("okhttp", ignoreCase = true)) return true
        if (m.contains("retrofit", ignoreCase = true)) return true
        if (Regex("""(?i)\b(ECONNREFUSED|ETIMEDOUT|ENETUNREACH|EHOSTUNREACH)\b""").containsMatchIn(m)) {
            return true
        }
        // Java exception class names leaked as messages
        if (Regex("""(?i)^(java|javax|android|kotlin)\.[\w.]+(Exception|Error)$""").matches(m)) {
            return true
        }
        return false
    }

    fun isNetworkLike(error: Throwable?): Boolean {
        if (error == null) return false
        generateSequence(error) { it.cause }.forEach { t ->
            when (t) {
                is UnknownHostException,
                is ConnectException,
                is NoRouteToHostException,
                is SocketTimeoutException,
                is InterruptedIOException,
                is SSLException,
                -> return true
            }
            if (isNetworkLikeMessage(t.message)) return true
        }
        return false
    }

    fun message(context: Context, raw: String?): String {
        val msg = raw?.trim().orEmpty()
        if (msg.isEmpty()) return context.getString(R.string.api_error_generic)
        if (isNetworkLikeMessage(msg)) return context.getString(R.string.api_error_no_internet)
        httpCode.find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { code ->
            return httpStatusMessage(context, code)
        }
        if (isTechnicalNoise(msg)) return context.getString(R.string.api_error_generic)
        return msg
    }

    fun message(context: Context, error: Throwable?): String {
        if (error == null) return context.getString(R.string.api_error_generic)
        generateSequence(error) { it.cause }.forEach { t ->
            when (t) {
                is HttpException -> return httpStatusMessage(context, t.code())
                is UnknownHostException,
                is ConnectException,
                is NoRouteToHostException,
                is SocketTimeoutException,
                is InterruptedIOException,
                is SSLException,
                -> return context.getString(R.string.api_error_no_internet)
            }
            if (isNetworkLikeMessage(t.message)) {
                return context.getString(R.string.api_error_no_internet)
            }
        }
        return message(context, error.message)
    }

    private fun httpStatusMessage(context: Context, code: Int): String = when (code) {
        401 -> context.getString(R.string.api_error_invalid_login)
        403 -> context.getString(R.string.api_error_forbidden)
        404 -> context.getString(R.string.api_error_not_found)
        409 -> context.getString(R.string.api_error_conflict)
        429 -> context.getString(R.string.api_error_too_many_requests)
        in 500..599 -> context.getString(R.string.api_error_server)
        else -> context.getString(R.string.api_error_generic)
    }
}

fun Context.userFacingErrorMessage(raw: String?): String = UserFacingError.message(this, raw)

fun Context.userFacingErrorMessage(error: Throwable?): String = UserFacingError.message(this, error)

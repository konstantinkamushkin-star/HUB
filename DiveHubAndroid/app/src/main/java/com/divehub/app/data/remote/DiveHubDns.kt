package com.divehub.app.data.remote

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import android.util.Log
import com.divehub.app.BuildConfig
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Эмуляторы часто не резолвят **никакие** hostname (system DNS = unknown host),
 * при этом IP-пинг работает. Для api/dive-hub.ru — короткий system lookup + fallback IP.
 * Для CDN (Unsplash/imgix и т.п.) — DNS-over-HTTPS на `1.1.1.1` (без hostname bootstrap).
 */
object DiveHubDns : Dns {
    private const val TAG = "DiveHubDns"

    private val fallbackIpv4 = mapOf(
        // Fornex NL (api + public site). Keep in sync with live DNS A records.
        "api.dive-hub.ru" to "80.247.209.244",
        "dive-hub.ru" to "80.247.209.244",
        "www.dive-hub.ru" to "80.247.209.244",
    )

    private val cache = ConcurrentHashMap<String, List<InetAddress>>()
    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "divehub-dns").apply { isDaemon = true }
    }

    /**
     * Bootstrap URL is an IP so DoH itself does not need working system DNS.
     * Prefer IPv4 — dual-stack answers sometimes break Pixel emulators.
     */
    private val doh: Dns by lazy {
        val bootstrap = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
        DnsOverHttps.Builder()
            .client(bootstrap)
            .url("https://1.1.1.1/dns-query".toHttpUrl())
            .includeIPv6(false)
            .build()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val key = hostname.lowercase()
        cache[key]?.let { return it }

        val fallbackIp = fallbackIpv4[key]
        val systemTimeoutMs = if (fallbackIp != null) 1_500L else 2_500L
        val system = lookupSystemTimed(hostname, systemTimeoutMs)
        val ipv4 = system.filter { it.address.size == 4 }
        if (ipv4.isNotEmpty()) {
            cache[key] = ipv4
            return ipv4
        }
        if (system.isNotEmpty()) {
            cache[key] = system
            return system
        }

        if (fallbackIp != null) {
            if (BuildConfig.DEBUG) Log.d(TAG, "fallback IP for $key → $fallbackIp")
            val result = listOf(InetAddress.getByName(fallbackIp))
            cache[key] = result
            return result
        }

        val viaDoh = lookupDoh(hostname)
        if (viaDoh.isNotEmpty()) {
            val preferV4 = viaDoh.filter { it.address.size == 4 }.ifEmpty { viaDoh }
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "DoH $key → ${preferV4.joinToString { it.hostAddress ?: "?" }}")
            }
            cache[key] = preferV4
            return preferV4
        }

        if (BuildConfig.DEBUG) Log.w(TAG, "failed to resolve $key")
        throw UnknownHostException(hostname)
    }

    private fun lookupDoh(hostname: String): List<InetAddress> =
        try {
            doh.lookup(hostname)
        } catch (_: Exception) {
            emptyList()
        }

    private fun lookupSystemTimed(hostname: String, timeoutMs: Long): List<InetAddress> {
        val future = executor.submit<List<InetAddress>> {
            Dns.SYSTEM.lookup(hostname)
        }
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            future.cancel(true)
            emptyList()
        } catch (_: Exception) {
            future.cancel(true)
            emptyList()
        }
    }
}

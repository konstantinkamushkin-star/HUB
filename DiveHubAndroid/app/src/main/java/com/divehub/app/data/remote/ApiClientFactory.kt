package com.divehub.app.data.remote

import com.divehub.app.BuildConfig
import com.divehub.app.data.local.TokenStore
import com.divehub.app.data.remote.dto.AuthSessionResponse
import com.divehub.app.data.remote.dto.RefreshRequest
import com.divehub.app.util.absoluteMediaUrl
import com.divehub.app.util.mediaOriginBaseUrl
import com.google.gson.Gson
import com.google.gson.JsonObject
import okhttp3.Authenticator
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class ApiClientFactory(
    private val tokenStore: TokenStore,
    private val gson: Gson,
) {

    private val logging: HttpLoggingInterceptor =
        HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

    private val authInterceptor = Interceptor { chain ->
        val incoming = chain.request()
        if (shouldSkipAuth(incoming)) {
            return@Interceptor chain.proceed(incoming)
        }
        // Peek only — never runBlocking DataStore on OkHttp threads (starvation / ANR risk).
        // Tokens are hydrated at app start (DiveHubApp) and on Splash before Main.
        val token = tokenStore.peekAccessToken()
        val req = incoming.newBuilder().apply {
            if (!token.isNullOrBlank()) {
                header("Authorization", "Bearer $token")
            }
        }.build()
        chain.proceed(req)
    }

    /**
     * Public media and third-party CDNs must not get a Bearer token (and must not
     * `runBlocking` DataStore) — that stalls Coil on the emulator for tens of seconds.
     */
    private fun shouldSkipAuth(request: Request): Boolean {
        val url = request.url
        val path = url.encodedPath
        // Public feed media carries ?exp=&sig= — skip Bearer (avoid DataStore).
        // Do NOT skip /media/private/ — chat-scoped files need JWT + cid ACL.
        if (request.method.equals("GET", ignoreCase = true) &&
            path.contains("/media/files/")
        ) {
            return true
        }
        val host = url.host.lowercase()
        return host !in ourApiHosts &&
            !host.endsWith(".dive-hub.ru") &&
            host != "localhost" &&
            host != "127.0.0.1" &&
            host != "10.0.2.2"
    }

    private val ourApiHosts = setOf("api.dive-hub.ru", "dive-hub.ru")

    /**
     * Coil: clean client (no auth / refresh). Uses [DiveHubDns] so Unsplash works when
     * the emulator's system DNS is broken (DoH via 1.1.1.1).
     * Private or signed public media 401/403 → one-shot resign via authenticated
     * [sharedOkHttpClient] (covers expired 7d feed URL TTL).
     */
    val imageOkHttpClient: OkHttpClient by lazy {
        val imageLogging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        OkHttpClient.Builder()
            .dns(DiveHubDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val incoming = chain.request()
                var builder = incoming.newBuilder()
                if (incoming.header("User-Agent").isNullOrBlank()) {
                    builder = builder.header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36 DiveHub/1.0",
                    )
                }
                // Conversation-scoped private chat media requires JWT + participant ACL.
                // Never attach Bearer to off-origin hosts — path-only checks leak tokens
                // via planted https://evil/.../media/private/… URLs.
                if (
                    isTrustedMediaHost(incoming.url.host) &&
                    isResignableMediaPath(incoming.url.encodedPath) &&
                    incoming.header("Authorization").isNullOrBlank()
                ) {
                    val token = tokenStore.peekAccessToken()?.trim().orEmpty()
                    if (token.isNotEmpty()) {
                        builder = builder.header("Authorization", "Bearer $token")
                    }
                }
                val req = builder.build()
                val response = chain.proceed(req)
                if (response.code != 401 && response.code != 403) return@addInterceptor response
                if (req.header("X-DiveHub-Media-Resign") != null) return@addInterceptor response
                if (!isTrustedMediaHost(req.url.host)) return@addInterceptor response
                if (!isResignableMediaPath(req.url.encodedPath)) return@addInterceptor response
                val resigned = resignMediaUrl(req.url.toString())
                val absolute = resigned
                    ?.let { absoluteMediaUrl(tokenStore.peekRootBaseUrl(), it) }
                    ?.takeIf { it.isNotBlank() }
                if (absolute == null) return@addInterceptor response
                val retryUrl = absolute.toHttpUrlOrNull()
                if (retryUrl == null || !isTrustedMediaHost(retryUrl.host)) {
                    return@addInterceptor response
                }
                response.close()
                val retryBuilder = req.newBuilder()
                    .url(retryUrl)
                    .header("X-DiveHub-Media-Resign", "1")
                if (
                    isTrustedMediaHost(retryUrl.host) &&
                    retryBuilder.build().header("Authorization").isNullOrBlank()
                ) {
                    val token = tokenStore.peekAccessToken()?.trim().orEmpty()
                    if (token.isNotEmpty()) {
                        retryBuilder.header("Authorization", "Bearer $token")
                    }
                }
                chain.proceed(retryBuilder.build())
            }
            .addInterceptor(imageLogging)
            .build()
    }

    private fun isPrivateMediaPath(encodedPath: String): Boolean =
        encodedPath.contains("/media/private/")

    private fun isPublicMediaPath(encodedPath: String): Boolean =
        encodedPath.contains("/media/files/")

    private fun isResignableMediaPath(encodedPath: String): Boolean =
        isPrivateMediaPath(encodedPath) || isPublicMediaPath(encodedPath)

    /** Same host allowlist as API auth — never send Bearer off-origin. */
    private fun isTrustedMediaHost(host: String): Boolean {
        val h = host.lowercase()
        return h in ourApiHosts ||
            h.endsWith(".dive-hub.ru") ||
            h == "localhost" ||
            h == "127.0.0.1" ||
            h == "10.0.2.2"
    }

    /**
     * POST /api/media/resign with the expired signed URL. Returns a fresh relative
     * signed path, or null when resign is unavailable.
     */
    private fun resignMediaUrl(expiredUrl: String): String? {
        val token = tokenStore.peekAccessToken()?.trim().orEmpty()
        if (token.isEmpty()) return null
        val root = mediaOriginBaseUrl(tokenStore.peekRootBaseUrl()).trimEnd('/')
        if (root.isEmpty()) return null
        val bodyJson = JsonObject().apply { addProperty("url", expiredUrl) }
        val body = gson.toJson(bodyJson).toRequestBody("application/json; charset=utf-8".toMediaType())
        val resignReq = Request.Builder()
            .url("$root/api/media/resign")
            .post(body)
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .build()
        return try {
            sharedOkHttpClient.newCall(resignReq).execute().use { res ->
                if (!res.isSuccessful) return null
                val text = res.body?.string() ?: return null
                val parsed = gson.fromJson(text, JsonObject::class.java) ?: return null
                parsed.get("url")?.takeUnless { it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() }
            }
        } catch (_: Exception) {
            null
        }
    }
    val sharedOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(DiveHubDns)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .addInterceptor(authInterceptor)
            .authenticator(TokenRefreshAuthenticator(tokenStore, gson))
            .build()
    }

    fun buildRetrofit(rootBaseUrl: String): Retrofit {
        val root = mediaOriginBaseUrl(rootBaseUrl).trimEnd('/')
        return Retrofit.Builder()
            .baseUrl("$root/api/")
            .client(sharedOkHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    private class TokenRefreshAuthenticator(
        private val tokenStore: TokenStore,
        private val gson: Gson,
    ) : Authenticator {

        companion object {
            /**
             * Single-flight refresh across parallel 401 responses.
             * Do not use Mutex + runBlocking here — that blocks OkHttp threads on DataStore
             * and can starve / deadlock the limited dispatcher (ANR risk).
             */
            private val refreshLock = Any()
        }

        override fun authenticate(route: Route?, response: Response): Request? {
            val path = response.request.url.encodedPath
            if (path.contains("auth/refresh")) return null
            if (responseCount(response) >= 3) return null

            synchronized(refreshLock) {
                // Another call may have already refreshed while we waited.
                val failedAccess = response.request.header("Authorization")
                    ?.removePrefix("Bearer ")
                    ?.trim()
                    .orEmpty()
                val currentAccess = tokenStore.peekAccessToken().orEmpty()
                if (failedAccess.isNotBlank() &&
                    currentAccess.isNotBlank() &&
                    currentAccess != failedAccess
                ) {
                    return response.request.newBuilder()
                        .header("Authorization", "Bearer $currentAccess")
                        .build()
                }

                val epochBeforeRefresh = tokenStore.peekSessionEpoch()
                val refresh = tokenStore.peekRefreshToken() ?: return null
                val rootBaseUrl = tokenStore.peekRootBaseUrl()
                val url = "${mediaOriginBaseUrl(rootBaseUrl).trimEnd('/')}/api/auth/refresh"
                val json = gson.toJson(RefreshRequest(refresh))
                val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())

                val plain = OkHttpClient.Builder()
                    .dns(DiveHubDns)
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS)
                    .build()

                val refreshReq = Request.Builder()
                    .url(url)
                    .post(body)
                    .header("Content-Type", "application/json")
                    .build()

                val refreshRes = try {
                    plain.newCall(refreshReq).execute()
                } catch (_: Exception) {
                    // Transport / timeout — keep session; caller can retry later.
                    return null
                }

                return refreshRes.use {
                    if (!it.isSuccessful) {
                        // Wipe only on definitive auth rejection (invalid/expired refresh).
                        if (it.code == 401 || it.code == 403) {
                            tokenStore.clearSessionSync()
                        }
                        return@use null
                    }
                    // Logout cleared the session while refresh was in flight.
                    if (tokenStore.peekSessionEpoch() != epochBeforeRefresh) {
                        return@use null
                    }
                    val text = it.body?.string() ?: return@use null
                    val parsed = try {
                        gson.fromJson(text, AuthSessionResponse::class.java)
                    } catch (_: Exception) {
                        return@use null
                    }
                    val newAccess = parsed.accessToken?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@use null
                    val newRefresh = parsed.refreshToken?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@use null
                    val applied = tokenStore.applyRefreshedSession(
                        newAccess,
                        newRefresh,
                        gson.toJson(parsed.user),
                        expectedEpoch = epochBeforeRefresh,
                    )
                    if (!applied) return@use null
                    response.request.newBuilder()
                        .header("Authorization", "Bearer $newAccess")
                        .build()
                }
            }
        }

        private fun responseCount(response: Response): Int {
            var n = 1
            var p = response.priorResponse
            while (p != null) {
                n++
                p = p.priorResponse
            }
            return n
        }
    }
}

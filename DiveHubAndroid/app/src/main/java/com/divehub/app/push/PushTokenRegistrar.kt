package com.divehub.app.push

import android.util.Log
import com.divehub.app.AppGraph
import com.divehub.app.data.remote.dto.RegisterPushTokenRequest
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import retrofit2.HttpException

object PushTokenRegistrar {
    private const val TAG = "PushTokenRegistrar"

    /** After login / cold start: obtain FCM token and register if it changed since last POST. */
    suspend fun syncCurrentTokenIfNeeded(graph: AppGraph) {
        if (graph.tokenStore.getAccessToken().isNullOrBlank()) return

        // Retry a previously failed registration even if Firebase returns the same token.
        val pending = graph.tokenStore.getPendingFcmToken()?.trim()?.takeIf { it.isNotEmpty() }
        if (pending != null && pending != graph.tokenStore.getLastRegisteredFcmToken()) {
            registerKnownToken(graph, pending)
        }

        val token = try {
            FirebaseMessaging.getInstance().token.await()
        } catch (e: Exception) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "FCM token unavailable"
            Log.w(TAG, "FCM token unavailable (will retry later)", e)
            // Surface in Settings so push-on prefs are not a silent lie.
            runCatching {
                graph.tokenStore.markFcmRegistrationPending(
                    token = pending.orEmpty(),
                    error = msg,
                )
            }
            return
        }
        if (token.isBlank()) return
        if (token == graph.tokenStore.getLastRegisteredFcmToken()) return
        registerKnownToken(graph, token)
    }

    /** Token rotation: always send to backend when logged in. */
    suspend fun registerKnownToken(graph: AppGraph, token: String) {
        if (token.isBlank()) return
        if (graph.tokenStore.getAccessToken().isNullOrBlank()) return
        runCatching {
            try {
                graph.usersApi().registerPushToken(
                    RegisterPushTokenRequest(token = token),
                )
            } catch (e: HttpException) {
                // Account switch on same handset: server refuses silent steal of a
                // recently-active binding — confirm once (proof = authenticated session).
                if (e.code() != 409) throw e
                graph.usersApi().registerPushToken(
                    RegisterPushTokenRequest(token = token, confirmReplace = true),
                )
            }
            graph.tokenStore.setLastRegisteredFcmToken(token)
        }.onFailure { e ->
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "POST users/me/push-token failed"
            Log.w(TAG, "POST users/me/push-token failed — queued for retry", e)
            // Persist so the next session / foreground sync retries (not silent forever).
            runCatching {
                graph.tokenStore.markFcmRegistrationPending(token = token, error = msg)
            }
        }
    }
}

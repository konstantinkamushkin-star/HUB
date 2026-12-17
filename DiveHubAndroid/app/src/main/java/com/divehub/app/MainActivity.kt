package com.divehub.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.divehub.app.localization.AppLocale
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.divehub.app.ui.RootNav
import com.divehub.app.ui.localization.ProvideLocalization
import com.divehub.app.ui.theme.DiveHubTheme
import com.divehub.app.ui.theme.ProvideDiveHubDarkTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deliverDeepLink(intent)
        // Locale is applied in DiveHubApp.onCreate + AppLocale.wrap — do not
        // runBlocking DataStore here (blocks main → startup ANR / "crash").
        val graph = diveHubApp().graph
        setContent {
            val themePref by graph.tokenStore.appThemeFlow.collectAsStateWithLifecycle(initialValue = "")
            val scalePreset by graph.tokenStore.interfaceScaleFlow.collectAsStateWithLifecycle(initialValue = "standard")
            val systemDark = isSystemInDarkTheme()
            val useDark = when (themePref) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }
            // iOS DiveHubApp: frame(size/s) → scaleEffect(s) → frame(screen).
            // Bare Modifier.scale(fillMaxSize) letterboxes — that was the broken “tiny + empty” look.
            val scaleFactor = when (scalePreset) {
                "compact" -> 0.9f
                "comfortable" -> 1.1f
                "large" -> 1.25f
                else -> 1f
            }.coerceIn(0.8f, 1.35f)
            ProvideDiveHubDarkTheme(darkTheme = useDark) {
                DiveHubTheme(darkTheme = useDark) {
                    ProvideLocalization(graph = graph) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .semantics { testTagsAsResourceId = true },
                        ) {
                            Box(
                                modifier = Modifier
                                    .requiredSize(
                                        width = maxWidth / scaleFactor,
                                        height = maxHeight / scaleFactor,
                                    )
                                    .scale(scaleFactor)
                                    .align(Alignment.Center),
                            ) {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    RootNav(graph = graph)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deliverDeepLink(intent)
    }

    private fun deliverDeepLink(intent: Intent?) {
        if (intent == null) return
        // Local/FCM PendingIntent sets data = divehub://…
        intent.data?.let { uri ->
            diveHubApp().handleDeepLink(uri)
            return
        }
        // System-tray FCM (notification+data while backgrounded) puts data keys in extras,
        // not as Intent.data — mirror DiveHubFirebaseMessagingService actionUrl resolution.
        val actionUrl = intent.getStringExtra("actionUrl")?.trim().orEmpty()
        val type = (
            intent.getStringExtra("type")
                ?: intent.getStringExtra(com.divehub.app.push.DiveHubFirebaseMessagingService.EXTRA_PUSH_TYPE)
            )?.trim()?.lowercase(java.util.Locale.ROOT).orEmpty()
        val bookingId = intent.getStringExtra("bookingId")?.trim().orEmpty()
        val conversationId = (
            intent.getStringExtra("conversationId")
                ?: intent.getStringExtra(com.divehub.app.push.DiveHubFirebaseMessagingService.EXTRA_CONVERSATION_ID)
            )?.trim().orEmpty()
        val groupTripId = intent.getStringExtra("groupTripId")?.trim().orEmpty()
        val resolved = when {
            actionUrl.isNotBlank() -> resolveBookingNotificationActionUrl(actionUrl, type)
            type == "friend_request" -> "divehub://social"
            type == "group_trip_invite" ->
                if (groupTripId.isNotEmpty()) {
                    "divehub://social?groupTripId=$groupTripId"
                } else {
                    "divehub://social"
                }
            conversationId.isNotEmpty() -> "divehub://chat?conversationId=$conversationId"
            type == "message" -> "divehub://chat"
            type == "center_booking" || type == "booking_payment_review" ->
                if (bookingId.isNotEmpty()) {
                    "divehub://admin_bookings?bookingId=$bookingId"
                } else {
                    "divehub://admin_bookings"
                }
            type == "booking" || type == "booking_reminder" ->
                if (bookingId.isNotEmpty()) {
                    "divehub://bookings?bookingId=$bookingId"
                } else {
                    "divehub://bookings"
                }
            else -> null
        } ?: return
        diveHubApp().handleDeepLink(android.net.Uri.parse(resolved))
    }
}

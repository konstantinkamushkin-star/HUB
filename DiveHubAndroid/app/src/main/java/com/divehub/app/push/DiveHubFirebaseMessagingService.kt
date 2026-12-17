package com.divehub.app.push

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.divehub.app.MainActivity
import com.divehub.app.R
import com.divehub.app.diveHubApp
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.launch

/**
 * FCM entry point. Backend uses channel `divehub_messages` for chat/friend pushes.
 */
class DiveHubFirebaseMessagingService : FirebaseMessagingService() {

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = applicationContext.diveHubApp()
        app.applicationWorkScope.launch {
            PushTokenRegistrar.registerKnownToken(app.graph, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        ensureChannels()
        val title = message.notification?.title
            ?: message.data["title"]
            ?: getString(R.string.app_name)
        val body = message.notification?.body
            ?: message.data["body"]
            ?: message.data["message"]
            ?: return
        // When app is backgrounded, FCM already shows notification+data payloads.
        // Still show for data-only, and when notification payload arrives in foreground.
        if (message.notification != null && !isAppInForeground()) {
            return
        }
        val type = message.data["type"].orEmpty()
        val conversationId = message.data["conversationId"].orEmpty()
        val bookingId = message.data["bookingId"].orEmpty()
        val groupTripId = message.data["groupTripId"].orEmpty()
        val actionUrl = message.data["actionUrl"].orEmpty().ifBlank {
            when {
                type == "friend_request" -> "divehub://social"
                type == "group_trip_invite" ->
                    if (groupTripId.isNotBlank()) {
                        "divehub://social?groupTripId=$groupTripId"
                    } else {
                        "divehub://social"
                    }
                conversationId.isNotBlank() -> "divehub://chat?conversationId=$conversationId"
                type == "message" -> "divehub://chat"
                type == "center_booking" || type == "booking_payment_review" ->
                    if (bookingId.isNotBlank()) {
                        "divehub://admin_bookings?bookingId=$bookingId"
                    } else {
                        "divehub://admin_bookings"
                    }
                type == "booking" || type == "booking_reminder" ->
                    if (bookingId.isNotBlank()) {
                        "divehub://bookings?bookingId=$bookingId"
                    } else {
                        "divehub://bookings"
                    }
                else -> ""
            }
        }
        showNotification(
            title = title,
            body = body,
            actionUrl = actionUrl,
            conversationId = conversationId,
            type = type,
        )
    }

    private fun isAppInForeground(): Boolean {
        val am = getSystemService(ACTIVITY_SERVICE) as? ActivityManager ?: return true
        val procs = am.runningAppProcesses ?: return true
        val pkg = packageName
        return procs.any {
            it.processName == pkg &&
                it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }
    }

    private fun ensureChannels() {
        DiveHubNotificationChannels.ensure(this)
    }

    private fun showNotification(
        title: String,
        body: String,
        actionUrl: String,
        conversationId: String,
        type: String,
    ) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            // Only attach divehub:// — never http(s)/custom schemes as Intent data.
            if (actionUrl.isNotBlank()) {
                val uri = android.net.Uri.parse(actionUrl)
                if (uri.scheme.equals("divehub", ignoreCase = true)) {
                    data = uri
                }
            }
            if (conversationId.isNotBlank()) {
                putExtra(EXTRA_CONVERSATION_ID, conversationId)
            }
            if (type.isNotBlank()) {
                putExtra(EXTRA_PUSH_TYPE, type)
            }
        }
        val pending = PendingIntent.getActivity(
            this,
            (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, DiveHubNotificationChannels.MESSAGES)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(
                (title + body).hashCode(),
                notification,
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission missing", e)
        }
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "conversationId"
        const val EXTRA_PUSH_TYPE = "pushType"
        private const val TAG = "DiveHubFCM"
    }
}

package com.divehub.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.divehub.app.R

/** Matches backend FCM `android.notification.channel_id`. */
object DiveHubNotificationChannels {
    const val MESSAGES = "divehub_messages"
    const val PROCESSING = "divehub_processing"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        mgr.createNotificationChannel(
            NotificationChannel(
                MESSAGES,
                context.getString(R.string.push_channel_messages_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.push_channel_messages_desc)
                enableVibration(true)
            },
        )
        mgr.createNotificationChannel(
            NotificationChannel(
                PROCESSING,
                context.getString(R.string.push_channel_processing_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.push_channel_processing_desc)
                enableVibration(true)
            },
        )
    }
}

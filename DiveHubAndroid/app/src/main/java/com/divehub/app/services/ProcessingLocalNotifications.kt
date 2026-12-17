package com.divehub.app.services

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.divehub.app.MainActivity
import com.divehub.app.R
import com.divehub.app.push.DiveHubNotificationChannels

/** Local alerts when Dive Editor photo/video finishes (parity with iOS). */
object ProcessingLocalNotifications {
    private const val VIDEO_READY_ID = 71001
    private const val VIDEO_FAIL_ID = 71002

    fun notifyVideoReady(context: Context) {
        DiveHubNotificationChannels.ensure(context)
        if (!canPost(context)) return
        val open = PendingIntent.getActivity(
            context,
            VIDEO_READY_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, DiveHubNotificationChannels.PROCESSING)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(context.getString(R.string.video_enhancement_ready_title))
            .setContentText(context.getString(R.string.video_enhancement_ready_body))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.video_enhancement_ready_body)),
            )
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        NotificationManagerCompat.from(context).notify(VIDEO_READY_ID, n)
    }

    fun notifyVideoFailed(context: Context) {
        DiveHubNotificationChannels.ensure(context)
        if (!canPost(context)) return
        val open = PendingIntent.getActivity(
            context,
            VIDEO_FAIL_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, DiveHubNotificationChannels.PROCESSING)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(context.getString(R.string.video_enhancement_failed_title))
            .setContentText(context.getString(R.string.video_enhancement_failed_body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(VIDEO_FAIL_ID, n)
    }

    private fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            val ok = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!ok) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}

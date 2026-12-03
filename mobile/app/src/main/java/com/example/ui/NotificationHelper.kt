package com.example.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity

object NotificationHelper {
    private const val TAG = "NotificationHelper"
    private const val CHANNEL_ID = "availability_alerts"
    private const val CHANNEL_NAME = "Movie Availability"
    private const val CHANNEL_DESC = "Notifications when a watchlist movie becomes streamable"
    private const val GROUPED_NOTIFICATION_ID = 42001

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun ensureChannel(notificationManager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = CHANNEL_DESC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createLaunchPendingIntent(context: Context): PendingIntent? {
        return try {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } catch (_: Exception) {
            null
        }
    }

    fun showAvailabilityNotification(context: Context, title: String, providerName: String) {
        if (!canPostNotifications(context)) {
            Log.d(TAG, "POST_NOTIFICATIONS permission not granted; skipping notification for $title.")
            return
        }
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(notificationManager)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Now Streaming!")
            .setContentText("\"$title\" is now available on $providerName.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply {
                createLaunchPendingIntent(context)?.let { setContentIntent(it) }
            }

        notificationManager.notify(title.hashCode(), builder.build())
    }

    /**
     * Posts a single grouped notification summarizing all watchlist titles that newly arrived
     * on the user's active streaming services during a sync run.
     */
    fun showGroupedAvailabilityNotification(
        context: Context,
        arrivals: List<Pair<String, String>>
    ) {
        if (arrivals.isEmpty()) return
        if (!canPostNotifications(context)) {
            Log.d(TAG, "POST_NOTIFICATIONS permission not granted; skipping grouped notification for ${arrivals.size} titles.")
            return
        }

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(notificationManager)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply {
                createLaunchPendingIntent(context)?.let { setContentIntent(it) }
            }

        if (arrivals.size == 1) {
            val (title, providerName) = arrivals.first()
            builder
                .setContentTitle("Now Streaming on Your Services")
                .setContentText("\"$title\" just arrived on $providerName.")
        } else {
            val (firstTitle, firstProvider) = arrivals.first()
            val summary = "\"$firstTitle\" on $firstProvider and ${arrivals.size - 1} more"
            val inboxStyle = NotificationCompat.InboxStyle()
                .setBigContentTitle("${arrivals.size} Watchlist Movies Now Streaming")
            arrivals.take(5).forEach { (title, providerName) ->
                inboxStyle.addLine("$title — $providerName")
            }
            if (arrivals.size > 5) {
                inboxStyle.setSummaryText("+${arrivals.size - 5} more on your services")
            }
            builder
                .setContentTitle("${arrivals.size} Watchlist Movies Now Streaming")
                .setContentText(summary)
                .setStyle(inboxStyle)
        }

        notificationManager.notify(GROUPED_NOTIFICATION_ID, builder.build())
    }
}

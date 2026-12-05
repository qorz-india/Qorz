package com.yrel.partner

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import android.os.Build
import androidx.core.app.NotificationManagerCompat

object YrelBookingNotifications {
    const val CHANNEL_ID = "yrel-booking-alerts-v2"
    fun show(context: Context, data: Map<String, String>) {
        val bookingId = data["booking_id"].orEmpty()
        if (bookingId.isBlank()) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            val channel = android.app.NotificationChannel(
                CHANNEL_ID,
                "YREL Booking Alerts",
                android.app.NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "New customer trip requests"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context, bookingId.hashCode(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val acceptIntent = actionIntent(context, bookingId, "accept")
        val rejectIntent = actionIntent(context, bookingId, "decline")
        val pickup = data["pickup"].orEmpty()
        val drop = data["drop"].orEmpty()
        val fare = data["fare"].orEmpty()
        val km = data["km"].orEmpty()
        val details = buildString {
            append(pickup)
            if (drop.isNotBlank()) append(" → ").append(drop)
            if (fare.isNotBlank()) append(" · ₹").append(fare)
            if (km.isNotBlank() && km != "—") append(" · ").append(km).append(" km")
        }
        val dismissIntent = Intent(context, PartnerBookingActionReceiver::class.java).apply {
            putExtra("booking_id", bookingId)
            putExtra("booking_action", "dismiss")
        }
        val dismissPending = PendingIntent.getBroadcast(context, ("dismiss" + bookingId).hashCode(), dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(data["title"]?.ifBlank { "New YREL Booking" } ?: "New YREL Booking")
            .setContentText(details.ifBlank { data["booking_code"] ?: "A new ride request is available." })
            .setStyle(NotificationCompat.BigTextStyle().bigText(details.ifBlank { "A new ride request is available." }))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(30_000L)
            .setDeleteIntent(dismissPending)
            .setFullScreenIntent(openPending, true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_send, "ACCEPT", acceptIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "REJECT", rejectIntent)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(bookingId.hashCode(), notification)
            val alert = Intent(context, PartnerOnlineService::class.java).setAction(PartnerOnlineService.ACTION_BOOKING_ALERT)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(alert) else context.startService(alert)
        } catch (_: Exception) { /* Notification/foreground permissions are handled by the app. */ }
    }

    fun showStatus(context: Context, title: String, body: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(android.app.NotificationChannel(CHANNEL_ID, "YREL Booking Alerts", android.app.NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try { NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification) }
        catch (_: SecurityException) { }
    }

    private fun actionIntent(context: Context, bookingId: String, action: String): PendingIntent {
        val intent = Intent(context, PartnerBookingActionReceiver::class.java).apply {
            putExtra("booking_id", bookingId)
            putExtra("booking_action", action)
        }
        return PendingIntent.getBroadcast(
            context,
            (bookingId + action).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

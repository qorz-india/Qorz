package `in`.qorz.hero

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class QorzFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        NativePushRegistration.register(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val type = data["type"].orEmpty()
        val bookingId = data["booking_id"].orEmpty()

        // New-booking FCM wakes the app and reuses the existing deduplicated overlay,
        // ringtone, vibration and accept/reject lifecycle.
        if (type == "new_booking" && bookingId.isNotBlank()) {
            val payload = org.json.JSONObject(data).toString()
            val intent = Intent(this, FloatingBubbleService::class.java)
                .setAction(FloatingBubbleService.ACTION_PUSH_BOOKING)
                .putExtra("payload", payload)
            try {
                androidx.core.content.ContextCompat.startForegroundService(this, intent)
            } catch (error: Exception) {
                Log.e("QORZ-FCM", "Unable to start online booking alert service", error)
                showBookingFallbackNotification(data, bookingId)
            }
            return
        }

        if (type == "chat_message" || type == "customer_chat_message") {
            if (bookingId.isNotBlank()) {
                val title = message.notification?.title?.takeIf { it.isNotBlank() }
                    ?: data["title"]?.takeIf { it.isNotBlank() }
                    ?: "New message from your QORZ Customer"
                val body = message.notification?.body?.takeIf { it.isNotBlank() }
                    ?: data["body"]?.takeIf { it.isNotBlank() }
                    ?: "You have a new booking chat message."
                showChatNotification(data, bookingId, title, body)
            }
            return
        }

        if (type == "booking_update" || type == "customer_booking_cancelled" ||
            type == "booking_details_changed" || type == "vehicle_document_expiry_reminder" || type == "district_announcement") {
            showHeroUpdateNotification(data, message.notification?.title, message.notification?.body)
        }
    }

    private fun notificationId(key: String): Int {
        val value = key.hashCode()
        return if (value == 0) 1 else value
    }

    private fun showChatNotification(
        data: Map<String, String>,
        bookingId: String,
        title: String,
        body: String,
    ) {
        val messageId = data["message_id"]?.takeIf { it.isNotBlank() }
            ?: data["chat_message_id"]?.takeIf { it.isNotBlank() }
            ?: System.currentTimeMillis().toString()
        val id = notificationId("chat:$messageId")
        val channelId = "qorz_chat_messages"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "QORZ Chat Messages", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("qorz_open_chat_booking_id", bookingId)
            putExtra("booking_id", bookingId)
            putExtra("type", "customer_chat_message")
        }
        val open = PendingIntent.getActivity(
            this, id, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(id, notification)
        } catch (error: SecurityException) {
            Log.w("QORZ-FCM", "Chat notification permission is not granted", error)
        }
    }

    private fun showHeroUpdateNotification(
        data: Map<String, String>,
        notificationTitle: String?,
        notificationBody: String?,
    ) {
        val type = data["type"].orEmpty()
        val bookingId = data["booking_id"].orEmpty()
        val eventKey = data["event_key"]?.takeIf { it.isNotBlank() }
            ?: data["event_id"]?.takeIf { it.isNotBlank() }
            ?: listOf(type, bookingId, data["document_type"].orEmpty(),
                data["expiry_date"].orEmpty(), data["status"].orEmpty()).joinToString(":")
        val id = notificationId("hero-update:$eventKey")
        val channelId = "qorz_booking_updates"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "QORZ Booking and Document Updates", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val title = notificationTitle?.takeIf { it.isNotBlank() }
            ?: data["title"]?.takeIf { it.isNotBlank() }
            ?: when (type) {
                "customer_booking_cancelled" -> "Booking cancelled"
                "booking_details_changed" -> "Booking details updated"
                "vehicle_document_expiry_reminder" -> "Vehicle document expiry reminder"
                else -> "QORZ Booking Update"
            }
        val body = notificationBody?.takeIf { it.isNotBlank() }
            ?: data["body"]?.takeIf { it.isNotBlank() }
            ?: when (type) {
                "customer_booking_cancelled" -> "This booking has been cancelled."
                "booking_details_changed" -> "The Customer's booking details have changed."
                "vehicle_document_expiry_reminder" ->
                    "${data["document_type"] ?: "Vehicle document"} expires on ${data["expiry_date"] ?: "soon"}."
                else -> "Your QORZ booking status has changed."
            }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (bookingId.isNotBlank()) {
                putExtra("qorz_open_trip_booking_id", bookingId)
                putExtra("booking_id", bookingId)
            }
            putExtra("type", type)
            putExtra("document_type", data["document_type"].orEmpty())
        }
        val open = PendingIntent.getActivity(
            this, id, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(id, notification)
        } catch (error: SecurityException) {
            Log.w("QORZ-FCM", "Booking update notification permission is not granted", error)
        }
    }

    private fun showBookingFallbackNotification(data: Map<String, String>, bookingId: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "qorz_booking_invitation"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "QORZ Instant Booking Alerts", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val payload = org.json.JSONObject(data)
        val openIntent = Intent(this, MainActivity::class.java)
            .putExtra("qorz_booking_payload", payload.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(
            this, bookingId.hashCode(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun action(kind: String, request: Int) = PendingIntent.getBroadcast(
            this, bookingId.hashCode() xor request,
            Intent(this, BookingActionReceiver::class.java)
                .setAction(kind).putExtra("booking_id", bookingId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = "Pickup: ${data["pickup"] ?: "Pickup"} · Drop: ${data["drop"] ?: "Drop"}"
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle(data["title"] ?: "New QORZ Booking")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .addAction(0, "ACCEPT", action(BookingActionReceiver.ACTION_ACCEPT, 0x51))
            .addAction(0, "IGNORE", action(BookingActionReceiver.ACTION_REJECT, 0x52))
            .setDeleteIntent(action(BookingActionReceiver.ACTION_DISMISS, 0x53))
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(bookingId.hashCode(), notification)
        } catch (error: SecurityException) {
            Log.w("QORZ-FCM", "Booking notification permission is not granted", error)
        }
    }
}

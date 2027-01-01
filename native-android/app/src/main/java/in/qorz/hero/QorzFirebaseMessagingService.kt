package `in`.qorz.hero

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.util.Log
import org.json.JSONObject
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
        when (data["type"]) {
            "new_booking" -> {
                // High-priority FCM wakes the app when Android has reclaimed the process.
                // The foreground service then restores the same durable invitation/overlay path.
                val payload = JSONObject()
                data.forEach { (key, value) -> payload.put(key, value) }
                val bookingId = data["booking_id"].orEmpty()
                if (bookingId.isBlank()) {
                    Log.w("QORZ-FCM", "Booking push is missing booking_id")
                    return
                }
                payload.put("booking_id", bookingId)
                try {
                    val service = Intent(this, FloatingBubbleService::class.java).apply {
                        action = FloatingBubbleService.ACTION_PUSH_BOOKING
                        putExtra("payload", payload.toString())
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service)
                    else startService(service)
                    Log.i("QORZ-FCM", "Booking push handed to foreground invitation service")
                } catch (error: Exception) {
                    Log.e("QORZ-FCM", "Could not start booking invitation service; showing fallback notification", error)
                    showBookingFallbackNotification(data)
                }
            }
            "customer_chat_message", "chat_message" -> showCustomerChatNotification(data)
            "customer_booking_cancelled", "booking_details_changed", "vehicle_document_expiry_reminder" ->
                showHeroUpdateNotification(data)
        }
    }

    private fun showBookingFallbackNotification(data: Map<String, String>) {
        val bookingId = data["booking_id"].orEmpty()
        if (bookingId.isBlank()) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "qorz_booking_invitation"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(NotificationChannel(
                channelId, "QORZ new booking invitations", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "New booking invitations when the floating overlay cannot be shown." })
        }
        val open = PendingIntent.getActivity(
            this, bookingId.hashCode(),
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("qorz_booking_payload", org.json.JSONObject(data).put("booking_id", bookingId).toString())
            },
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
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(this).notify(bookingId.hashCode(), notification) }
        catch (error: SecurityException) { Log.w("QORZ-FCM", "Booking notification permission is not granted", error) }
    }

    private fun showCustomerChatNotification(data: Map<String, String>) {
        val bookingId = data["booking_id"].orEmpty()
        if (bookingId.isBlank()) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "qorz_chat_messages"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(NotificationChannel(
                channelId, "Customer Chat Messages", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Messages from customers for your active bookings" })
        }
        // Each message gets a unique notification and PendingIntent; booking-only IDs overwrite.
        val messageId = data["message_id"]?.takeIf { it.isNotBlank() }
            ?: data["chat_message_id"]?.takeIf { it.isNotBlank() }
            ?: System.currentTimeMillis().toString()
        val notificationId = ("chat:" + messageId).hashCode().let { if (it == 0) 1 else it }
        val open = PendingIntent.getActivity(
            this, notificationId,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("qorz_open_chat_booking_id", bookingId)
                putExtra("qorz_chat_message_id", data["message_id"].orEmpty())
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = data["title"]?.takeIf { it.isNotBlank() } ?: "New message from your QORZ Customer"
        val body = data["body"]?.takeIf { it.isNotBlank() } ?: "You have a new chat message."
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(notificationId, notification)
        } catch (e: SecurityException) {
            Log.w("QORZ-FCM", "Notification permission is not granted", e)
        }
    }

    private fun showHeroUpdateNotification(data: Map<String, String>) {
        val type = data["type"].orEmpty()
        val bookingId = data["booking_id"].orEmpty()
        val eventKey = data["event_key"]?.takeIf { it.isNotBlank() }
            ?: data["event_id"]?.takeIf { it.isNotBlank() }
            ?: listOf(type, bookingId, data["document_type"].orEmpty(), data["expiry_date"].orEmpty()).joinToString(":")
        val notificationId = ("hero-update:" + eventKey).hashCode().let { if (it == 0) 1 else it }
        val channelId = "qorz_booking_updates"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(NotificationChannel(
                channelId, "QORZ Booking and Document Updates", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Booking changes, cancellations and document expiry reminders" })
        }
        val open = PendingIntent.getActivity(
            this, notificationId,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (bookingId.isNotBlank()) putExtra("qorz_open_trip_booking_id", bookingId)
                putExtra("qorz_notification_type", type)
                putExtra("qorz_document_type", data["document_type"].orEmpty())
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = data["title"]?.takeIf { it.isNotBlank() } ?: when (type) {
            "customer_booking_cancelled" -> "Booking cancelled by Customer"
            "booking_details_changed" -> "Booking details updated"
            else -> "Vehicle document expiry reminder"
        }
        val body = data["body"]?.takeIf { it.isNotBlank() } ?: when (type) {
            "customer_booking_cancelled" -> "The Customer has cancelled the booking."
            "booking_details_changed" -> "The Customer's booking details have changed."
            else -> "${data["document_type"] ?: "Vehicle document"} expires on ${data["expiry_date"] ?: "soon"}."
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(notificationId, notification)
        } catch (e: SecurityException) {
            Log.w("QORZ-FCM", "Notification permission is not granted", e)
        }
    }

}

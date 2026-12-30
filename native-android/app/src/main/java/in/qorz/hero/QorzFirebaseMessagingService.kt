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
        when (data["type"]) {
            "new_booking" -> {
                if (data["booking_id"].isNullOrBlank()) return
                // High-priority booking data push wakes the existing online service.
                val payload = org.json.JSONObject(data).toString()
                val intent = Intent(this, FloatingBubbleService::class.java)
                    .setAction(FloatingBubbleService.ACTION_PUSH_BOOKING)
                    .putExtra("payload", payload)
                try {
                    androidx.core.content.ContextCompat.startForegroundService(this, intent)
                } catch (e: Exception) {
                    Log.e("QORZ-FCM", "Unable to start online booking alert service", e)
                    showBookingFallback(data)
                }
            }
            "customer_chat_message" -> showCustomerChatNotification(data)
        }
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
        val open = PendingIntent.getActivity(
            this, bookingId.hashCode(),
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
            NotificationManagerCompat.from(this).notify(("chat:" + bookingId).hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w("QORZ-FCM", "Notification permission is not granted", e)
        }
    }

    private fun showBookingFallback(data: Map<String, String>) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "qorz_booking_alerts_v4"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(NotificationChannel(channelId, "QORZ Instant Booking Alerts", NotificationManager.IMPORTANCE_HIGH))
        }
        val id = data["booking_id"].orEmpty()
        val payload = org.json.JSONObject(data)
        val open = PendingIntent.getActivity(this, id.hashCode(),
            Intent(this, MainActivity::class.java).putExtra("qorz_booking_id", id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun action(kind: String, request: Int) = PendingIntent.getBroadcast(
            this, id.hashCode() xor request,
            Intent(this, BookingActionReceiver::class.java).setAction(kind).putExtra("booking_id", id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle(HeroAlertText.t(this, "NEW BOOKING"))
            .setContentText(HeroAlertText.t(this, "PICKUP") + ": " + HeroAlertText.value(payload, "pickup", "pickup_address"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(HeroAlertText.details(this, payload)))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .addAction(0, HeroAlertText.t(this, "ACCEPT"), action(BookingActionReceiver.ACTION_ACCEPT, 0x51))
            .addAction(0, HeroAlertText.t(this, "IGNORE"), action(BookingActionReceiver.ACTION_REJECT, 0x52))
            .setDeleteIntent(action(BookingActionReceiver.ACTION_DISMISS, 0x53))
            .setAutoCancel(true).build()
        try { NotificationManagerCompat.from(this).notify(id.hashCode(), notification) }
        catch (_: SecurityException) { }
    }
}

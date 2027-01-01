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

        // Keep the existing high-priority online booking overlay and accept/reject actions unchanged.
        if (type == "new_booking" && bookingId.isNotBlank()) {
            val payload = org.json.JSONObject(data).toString()
            val intent = Intent(this, FloatingBubbleService::class.java)
                .setAction(FloatingBubbleService.ACTION_PUSH_BOOKING)
                .putExtra("payload", payload)
            try {
                androidx.core.content.ContextCompat.startForegroundService(this, intent)
            } catch (e: Exception) {
                Log.e("QORZ-FCM", "Unable to start online booking alert service", e)
                showBookingFallbackNotification(data, bookingId)
            }
            return
        }

        // FCM's notification payload is displayed by Android while the app is backgrounded.
        // This handler displays the same event only when Firebase delivers it to the foreground app.
        if ((type == "chat_message" || type == "booking_update") && bookingId.isNotBlank()) {
            val title = message.notification?.title?.takeIf { it.isNotBlank() }
                ?: data["title"]?.takeIf { it.isNotBlank() }
                ?: if (type == "chat_message") "New QORZ message" else "QORZ Booking Update"
            val body = message.notification?.body?.takeIf { it.isNotBlank() }
                ?: data["body"]?.takeIf { it.isNotBlank() }
                ?: if (type == "chat_message") "You have a new booking chat message." else "Your booking status has changed."
            showBookingNotification(type, bookingId, title, body)
        }
    }

    private fun showBookingNotification(type: String, bookingId: String, title: String, body: String) {
        val channelId = if (type == "chat_message") "qorz_chat" else "qorz_booking_updates"
        val channelName = if (type == "chat_message") "QORZ Chat Messages" else "QORZ Booking Updates"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val openIntent = Intent(this, MainActivity::class.java)
            .putExtra("qorz_open_trip_booking_id", bookingId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(
            this, bookingId.hashCode() xor type.hashCode(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(bookingId.hashCode() xor type.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w("QORZ-FCM", "Notification permission is not granted", e)
        }
    }

    private fun showBookingFallbackNotification(data: Map<String, String>, bookingId: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "qorz_booking_invitation"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(NotificationChannel(channelId, "QORZ Instant Booking Alerts", NotificationManager.IMPORTANCE_HIGH))
        }
        val payload = org.json.JSONObject(data)
        val openIntent = Intent(this, MainActivity::class.java)
            .putExtra("qorz_booking_payload", payload.toString())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(this, bookingId.hashCode(), openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun action(kind: String, request: Int) = PendingIntent.getBroadcast(
            this, bookingId.hashCode() xor request,
            Intent(this, BookingActionReceiver::class.java).setAction(kind).putExtra("booking_id", bookingId),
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
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(bookingId.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w("QORZ-FCM", "Notification permission is not granted", e)
        }
    }
}

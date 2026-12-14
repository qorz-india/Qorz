package `in`.qorz.hero

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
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
        if (data["type"] != "new_booking" || data["booking_id"].isNullOrBlank()) return
        showBookingAlert(data)
    }

    private fun showBookingAlert(data: Map<String, String>) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "qorz-booking-alerts-v2"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            val channel = NotificationChannel(channelId, "QORZ New Booking Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Urgent new booking requests for online QORZ Heroes"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 700, 250, 700, 250, 700)
                setSound(
                    Uri.parse("android.resource://$packageName/${R.raw.qorz_booking_tone}"),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val bookingId = data["booking_id"].orEmpty()
        val bookingCode = data["booking_code"].orEmpty().ifBlank { bookingId.take(8).uppercase() }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("qorz_booking_id", bookingId)
        }
        val fullScreen = PendingIntent.getActivity(this, bookingId.hashCode(), openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val accept = PendingIntent.getBroadcast(this, bookingId.hashCode() xor 0x51, Intent(this, BookingActionReceiver::class.java).apply {
            action = BookingActionReceiver.ACTION_ACCEPT
            putExtra("booking_id", bookingId)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val reject = PendingIntent.getBroadcast(this, bookingId.hashCode() xor 0x52, Intent(this, BookingActionReceiver::class.java).apply {
            action = BookingActionReceiver.ACTION_REJECT
            putExtra("booking_id", bookingId)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val details = buildString {
            append(data["title"] ?: "New QORZ Booking")
            append("\nPickup: ").append(data["pickup"] ?: "—")
            append("\nDrop: ").append(data["drop"] ?: "—")
            append("\nFare: ₹").append(data["fare"] ?: "—")
            append("\nTrip distance (Pickup → Drop): ").append(data["km"] ?: "—").append(" km")
            append("\nHero → Pickup: ").append(data["pickup_distance_km"] ?: "—").append(" km")
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle("NEW BOOKING · $bookingCode")
            .setContentText(data["pickup"] ?: "New customer booking")
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .addAction(0, "ACCEPT", accept)
            .addAction(0, "REJECT", reject)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(bookingId.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.e("QORZ-FCM", "Notification permission is not granted", e)
        }
    }
}

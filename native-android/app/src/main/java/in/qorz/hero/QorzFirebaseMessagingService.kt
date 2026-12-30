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
        // High-priority data push wakes the existing online service. Both transports share
        // one deduplicated alert, tone, localized notification and overlay lifecycle.
        val payload = org.json.JSONObject(data).toString()
        val intent = Intent(this, FloatingBubbleService::class.java)
            .setAction(FloatingBubbleService.ACTION_PUSH_BOOKING)
            .putExtra("payload", payload)
        try {
            androidx.core.content.ContextCompat.startForegroundService(this, intent)
        } catch (e: Exception) {
            Log.e("QORZ-FCM", "Unable to start online booking alert service", e)
            // Keep a localized high-priority notification if Android denies background start.
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "qorz_booking_alerts_v4"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
                manager.createNotificationChannel(NotificationChannel(channelId,"QORZ Instant Booking Alerts",NotificationManager.IMPORTANCE_HIGH))
            }
            val id = data["booking_id"].orEmpty()
            val j = org.json.JSONObject(data)
            val open = PendingIntent.getActivity(this,id.hashCode(),Intent(this,MainActivity::class.java).putExtra("qorz_booking_id",id),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            fun action(kind:String,request:Int)=PendingIntent.getBroadcast(this,id.hashCode() xor request,Intent(this,BookingActionReceiver::class.java).setAction(kind).putExtra("booking_id",id),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification=NotificationCompat.Builder(this,channelId)
                .setSmallIcon(R.mipmap.qorz_hero_app_icon)
                .setContentTitle(HeroAlertText.t(this,"NEW BOOKING"))
                .setContentText(HeroAlertText.t(this,"PICKUP")+": "+HeroAlertText.value(j,"pickup","pickup_address"))
                .setStyle(NotificationCompat.BigTextStyle().bigText(HeroAlertText.details(this,j)))
                .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open)
                .addAction(0,HeroAlertText.t(this,"ACCEPT"),action(BookingActionReceiver.ACTION_ACCEPT,0x51))
                .addAction(0,HeroAlertText.t(this,"IGNORE"),action(BookingActionReceiver.ACTION_REJECT,0x52))
                .setDeleteIntent(action(BookingActionReceiver.ACTION_DISMISS,0x53))
                .setAutoCancel(true).build()
            try{NotificationManagerCompat.from(this).notify(id.hashCode(),notification)}catch(_:SecurityException){}
        }
    }
}

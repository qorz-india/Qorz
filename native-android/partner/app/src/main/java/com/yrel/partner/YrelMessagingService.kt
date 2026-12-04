package com.yrel.partner

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class YrelMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // The authenticated app registers the current FCM token when its session is restored.
        // Avoid persisting or logging raw push tokens from this background callback.
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        if (data["type"] != "new_booking" || data["yrel_booking"] != "true") return
        YrelBookingNotifications.show(this, data)
    }
}

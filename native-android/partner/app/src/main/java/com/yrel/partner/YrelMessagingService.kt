package com.yrel.partner

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class YrelMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val session = PartnerAuthClient(applicationContext).restoreSession() ?: return@launch
                PartnerApiClient().registerPushToken(session, token)
            } catch (_: Exception) {
                // The next authenticated app start retries registration.
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        if (data["type"] != "new_booking" || data["yrel_booking"] != "true") return
        YrelBookingNotifications.show(this, data)
    }
}

package com.yrel.partner

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives the existing data-only YREL booking push.
 *
 * Do not accept/reject a booking from this callback alone. The eventual native
 * notification action must resume an authenticated session and call the
 * existing authorized backend operation; the server remains authoritative.
 */
class YrelMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // TODO(native-migration): register/rotate this token using the
        // authenticated partner_push_tokens contract after session integration.
        // Never log or persist the token in plaintext logs.
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        if (data["type"] != "new_booking" || data["yrel_booking"] != "true") return
        // TODO(native-migration): render the native full-screen/high-priority
        // booking alert with Accept/Reject PendingIntents after action routing
        // and Android 13+ notification permission handling are implemented.
    }
}

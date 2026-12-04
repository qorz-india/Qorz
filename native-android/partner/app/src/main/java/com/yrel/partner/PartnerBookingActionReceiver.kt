package com.yrel.partner

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PartnerBookingActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val bookingId = intent.getStringExtra("booking_id").orEmpty()
        val action = intent.getStringExtra("booking_action").orEmpty()
        if (bookingId.isBlank() || action !in listOf("accept", "decline")) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val session = PartnerAuthClient(context.applicationContext).restoreSession()
                    ?: throw IllegalStateException("Open YREL Partner and sign in to respond to this booking.")
                PartnerApiClient().action(session, bookingId, action)
                NotificationManagerCompat.from(context).cancel(bookingId.hashCode())
                withContext(Dispatchers.Main) {
                    val data = mapOf(
                        "booking_id" to "result-${bookingId}",
                        "title" to if (action == "accept") "Booking accepted" else "Booking rejected",
                        "pickup" to if (action == "accept") "YREL booking is now assigned to you." else "You will not receive this request again."
                    )
                    YrelBookingNotifications.show(context, data)
                }
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    YrelBookingNotifications.show(
                        context,
                        mapOf(
                            "booking_id" to "error-${bookingId}",
                            "title" to "Could not process booking",
                            "pickup" to (error.message ?: "Open YREL Partner and refresh.")
                        )
                    )
                }
            } finally { pending.finish() }
        }
    }
}

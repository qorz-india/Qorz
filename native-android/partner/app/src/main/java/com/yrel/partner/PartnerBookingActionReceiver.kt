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
        if (action == "dismiss") {
            context.startService(Intent(context, PartnerOnlineService::class.java).setAction(PartnerOnlineService.ACTION_STOP_BOOKING_ALERT))
            if (bookingId.isNotBlank()) NotificationManagerCompat.from(context).cancel(bookingId.hashCode())
            return
        }
        if (bookingId.isBlank() || action !in listOf("accept", "decline")) return
        context.startService(Intent(context, PartnerOnlineService::class.java).setAction(PartnerOnlineService.ACTION_STOP_BOOKING_ALERT))
        NotificationManagerCompat.from(context).cancel(bookingId.hashCode())
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val auth = PartnerAuthClient(context.applicationContext)
                val session = auth.restoreSession()
                    ?: throw IllegalStateException("Open YREL Partner and sign in to respond to this booking.")
                val fresh = auth.refreshIfNeeded(session)
                PartnerApiClient().action(fresh, bookingId, action)
                NotificationManagerCompat.from(context).cancel(bookingId.hashCode())
                withContext(Dispatchers.Main) {
                    YrelBookingNotifications.showStatus(
                        context,
                        if (action == "accept") "Booking accepted" else "Booking rejected",
                        if (action == "accept") "YREL booking is now assigned to you." else "You will not receive this request again."
                    )
                }
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    YrelBookingNotifications.showStatus(
                        context,
                        "Could not process booking",
                        error.message ?: "Open YREL Partner and refresh."
                    )
                }
            } finally { pending.finish() }
        }
    }
}

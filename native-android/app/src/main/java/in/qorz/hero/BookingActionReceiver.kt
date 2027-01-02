package `in`.qorz.hero

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class BookingActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_ACCEPT = "in.qorz.hero.BOOKING_ACCEPT"
        const val ACTION_DISMISS = "in.qorz.hero.BOOKING_DISMISS"
        const val ACTION_REJECT = "in.qorz.hero.BOOKING_REJECT"
        private val executor = Executors.newSingleThreadExecutor()
    }

    override fun onReceive(context: Context, intent: Intent) {
        val bookingId = intent.getStringExtra("booking_id").orEmpty()
        if (intent.action == ACTION_DISMISS) {
            if (bookingId.isNotBlank()) runCatching {
                context.startService(Intent(context, FloatingBubbleService::class.java)
                    .setAction(FloatingBubbleService.ACTION_DISMISS_ALERT)
                    .putExtra("booking_id", bookingId)
                    .putExtra("is_driver_booking", intent.getBooleanExtra("is_driver_booking", false)))
            }
            return
        }
        val action = when (intent.action) {
            ACTION_ACCEPT -> "accept"
            ACTION_REJECT -> "reject"
            else -> return
        }
        if (bookingId.isBlank()) return

        // Stop the local alert immediately; the server action continues asynchronously.
        FloatingBubbleService.stopBookingAlert(context, bookingId)
        NotificationManagerCompat.from(context).cancel(bookingId.hashCode())

        // The authenticated REST RPC is the single source of truth for accept/reject.
        // Do not also send the same action over WebSocket: that creates two competing
        // writes, so the first can accept/reject and the second returns "already declined".
        val pending = goAsync()
        executor.execute {
            try {
                val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                val prefs = EncryptedSharedPreferences.create(
                    context, "qorz_partner_secure_session", masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
                val accessToken = prefs.getString("access_token", "").orEmpty()
                if (accessToken.isBlank()) throw IllegalStateException("Please log in to QORZ Hero again.")
                val connection = (URL("https://hero.qorz.in/api/partner/native-push").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 20000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $accessToken")
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                }
                val payload = JSONObject().put("action", action).put("booking_id", bookingId)
                var responseBody = ""
                val code = try {
                    connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                    val responseCode = connection.responseCode
                    val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
                    responseBody = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    responseCode
                } finally { connection.disconnect() }

                if (code !in 200..299) {
                    val serverMessage = runCatching {
                        JSONObject(responseBody).optString("error").takeIf { it.isNotBlank() }
                    }.getOrNull() ?: "Please refresh your booking list and try again."
                    FloatingBubbleService.sendActionResult(action, bookingId, false, serverMessage)
                    throw IllegalStateException(serverMessage)
                }
                val responseJson = try { JSONObject(responseBody) } catch (_: Exception) { JSONObject() }
                if (responseJson.optBoolean("ok") != true) {
                    throw IllegalStateException(responseJson.optString("error").ifBlank { "Booking action was not confirmed by the server." })
                }
                FloatingBubbleService.sendActionResult(action, bookingId, true)
                if (action == "accept") {
                    context.getSharedPreferences("qorz_partner_trip_state", Context.MODE_PRIVATE)
                        .edit().putString("active_booking_id", bookingId).apply()
                }
                if (action == "accept" && !intent.getBooleanExtra("qorz_activity_opened", false)) {
                    // Notification actions and in-app actions may not have opened the Activity
                    // before reaching this receiver. Preserve that fallback for those paths.
                    val launch = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra("qorz_open_trip_booking_id", bookingId)
                    }
                    context.startActivity(launch)
                }
            } catch (e: Exception) {
                Log.e("BOOKING", "Native booking action failed", e)
                FloatingBubbleService.sendActionResult(action, bookingId, false, e.message ?: "REST backup failed")
                if (action == "accept") android.os.Handler(context.mainLooper).post {
                    Toast.makeText(context, e.message ?: "Could not process booking.", Toast.LENGTH_LONG).show()
                }
            } finally {
                pending.finish()
            }
        }
    }
}
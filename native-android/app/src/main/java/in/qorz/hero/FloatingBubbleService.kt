package `in`.qorz.hero

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import okhttp3.Callback
import okhttp3.Call
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class FloatingBubbleService : Service() {
    companion object {
        const val ACTION_ENABLE = "in.qorz.hero.BUBBLE_ENABLE"
        const val ACTION_APP_FOREGROUND = "in.qorz.hero.APP_FOREGROUND"
        const val ACTION_APP_BACKGROUND = "in.qorz.hero.APP_BACKGROUND"
        const val ACTION_STOP = "in.qorz.hero.BUBBLE_STOP"
        const val ACTION_RECOVER = "in.qorz.hero.BUBBLE_RECOVER"
        private const val BUBBLE_PREFS = "qorz_bubble_lifecycle"
        private const val KEY_BUBBLE_SHOULD_SHOW = "bubble_should_show"
        private const val KEY_APP_FOREGROUND = "app_foreground"
        const val ACTION_STOP_ALERT = "in.qorz.hero.STOP_BOOKING_ALERT"
        const val ACTION_DISMISS_ALERT = "in.qorz.hero.DISMISS_BOOKING_ALERT"
        const val ACTION_PUSH_BOOKING = "in.qorz.hero.PUSH_BOOKING"
        private const val CHANNEL_ID = "qorz_booking_reminder"
        private const val NOTIFICATION_ID = 2401
        private const val BOOKING_ALERT_CHANNEL_ID = "qorz_booking_alert"
        private const val SOCKET_URL = "wss://hero.qorz.in/ws/partner"
        private const val TAG = "BOOKING"
        private const val BOOKING_RECOVERY_GRACE_MS = 10_000L

        @Volatile private var activeSocket: WebSocket? = null

        fun sendBookingAction(action: String, bookingId: String): Boolean {
            val payload = JSONObject().put("type", action.uppercase()).put("booking_id", bookingId)
            return activeSocket?.send(payload.toString()) == true
        }

        fun sendActionResult(action: String, bookingId: String, success: Boolean, message: String = ""): Boolean {
            val payload = JSONObject()
                .put("type", "ACTION_RESULT")
                .put("action", action.uppercase())
                .put("booking_id", bookingId)
                .put("success", success)
                .put("message", message)
            return activeSocket?.send(payload.toString()) == true
        }

        fun stopBookingAlert(context: Context, bookingId: String) {
            context.startService(Intent(context, FloatingBubbleService::class.java).apply {
                action = ACTION_STOP_ALERT
                putExtra("booking_id", bookingId)
            })
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var bubbleView: ImageView? = null
    private val invitationOverlay by lazy { HeroInvitationOverlay(this) }
    internal fun handleInvitationAction(action: String, id: String) {
        invitationOverlay.hide()
        if (action == BookingActionReceiver.ACTION_DISMISS && id.isNotBlank()) {
            rememberDismissedDriverBooking(id)
            stopAlertNow()
        }
        var activityOpened = false
        if (action == BookingActionReceiver.ACTION_ACCEPT && id.isNotBlank()) {
            // The overlay tap is a direct user interaction. Open Hero immediately instead
            // of relying on a BroadcastReceiver to launch an Activity from the background.
            getSharedPreferences("qorz_partner_trip_state", MODE_PRIVATE)
                .edit().putString("active_booking_id", id).apply()
            val launch = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("qorz_open_trip_booking_id", id)
            }
            activityOpened = try {
                startActivity(launch)
                true
            } catch (error: Exception) {
                Log.e(TAG, "Could not open Hero after invitation accept tap", error)
                false
            }
        }
        sendBroadcast(Intent(this, BookingActionReceiver::class.java).setAction(action)
            .putExtra("booking_id", id)
            .putExtra("is_driver_booking", action == BookingActionReceiver.ACTION_DISMISS)
            .putExtra("qorz_activity_opened", activityOpened))
    }
    private var locationManager: LocationManager? = null
    private var currentLocation: Location? = null
    private var socket: WebSocket? = null
    private var mediaPlayer: MediaPlayer? = null
    private val volumeRamp = object : Runnable {
        var step = 0
        override fun run() {
            val player = mediaPlayer ?: return
            step = (step + 1).coerceAtMost(5)
            val gain = step / 5f
            try { player.setVolume(gain, gain) } catch (_: Exception) { return }
            if (step < 5) handler.postDelayed(this, 1000L)
        }
    }
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var activeBookingId: String? = null
    private var activeBookingShownAtMs = 0L
    private var consecutiveMissingRecoveryChecks = 0
    @Volatile private var appForeground = false
    private var reconnectDelayMs = 2000L
    private var reconnectScheduled = false
    private var heartbeatStarted = false
    private var manuallyStopping = false
    @Volatile private var socketConnected = false
    @Volatile private var tokenRefreshInProgress = false
    private val recoveryRequestInFlight = AtomicBoolean(false)
    private val pendingRecoveryRunnable = object : Runnable {
        override fun run() {
            recoverPendingBookings()
            handler.postDelayed(this, 5_000L)
        }
    }
    private val pendingBookingPrefs by lazy { getSharedPreferences("qorz_pending_booking", MODE_PRIVATE) }
    private val dismissedDriverBookingsPrefs by lazy { getSharedPreferences("qorz_dismissed_driver_bookings", MODE_PRIVATE) }

    private fun isDriverBooking(data: JSONObject): Boolean =
        data.optBoolean("is_driver_booking") ||
            data.optString("service_type").startsWith("driver_", true) ||
            data.optJSONObject("booking_details")?.optString("service").equals("driver", true)

    private fun isDriverBookingDismissed(bookingId: String): Boolean =
        dismissedDriverBookingsPrefs.getStringSet("ids", emptySet())?.contains(bookingId) == true

    private fun rememberDismissedDriverBooking(bookingId: String) {
        if (bookingId.isBlank()) return
        val ids = dismissedDriverBookingsPrefs.getStringSet("ids", emptySet())?.toMutableSet() ?: mutableSetOf()
        ids.add(bookingId)
        while (ids.size > 250) ids.remove(ids.first())
        dismissedDriverBookingsPrefs.edit().putStringSet("ids", ids).apply()
    }

    private fun forgetDismissedDriverBooking(bookingId: String) {
        if (bookingId.isBlank()) return
        val ids = dismissedDriverBookingsPrefs.getStringSet("ids", emptySet())?.toMutableSet() ?: return
        if (ids.remove(bookingId)) dismissedDriverBookingsPrefs.edit().putStringSet("ids", ids).apply()
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val locationListener = LocationListener { location ->
        currentLocation = location
        sendLocation("location")
    }

    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            if (!isHeroOnline()) {
                heartbeatStarted = false
                return
            }
            val location = latestLocation()
            if (location != null) {
                val sent = socket?.send(locationPayload("heartbeat", location).toString()) == true
                if (sent) Log.i(TAG, "Heartbeat sent")
                else ensureConnected()
            } else {
                Log.w(TAG, "Heartbeat waiting for GPS fix")
            }
            handler.postDelayed(this, 10_000L)
        }
    }

    private val reconnectRunnable = Runnable {
        reconnectScheduled = false
        if (isHeroOnline() && socket == null) connectWebSocket()
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
        createNotificationChannel()
        createBookingNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val online = isHeroOnline()
        if (intent?.action == ACTION_DISMISS_ALERT) {
            // Driver Booking IGNORE hides only this alert; the database request remains open.
            if (intent.getBooleanExtra("is_driver_booking", false)) {
                val bookingId = intent.getStringExtra("booking_id").orEmpty()
                rememberDismissedDriverBooking(bookingId)
                if (bookingId.isBlank() || activeBookingId == bookingId) stopAlertNow()
            }
            return START_STICKY
        }
        if (intent?.action == ACTION_STOP_ALERT) {
            val bookingId = intent.getStringExtra("booking_id").orEmpty()
            if (bookingId.isBlank() || activeBookingId == bookingId) stopAlertNow()
            return START_STICKY
        }
        if (intent?.action == ACTION_STOP || !online) {
            manuallyStopping = true
            setBubbleShouldShow(false)
            sendOfflineAndClose()
            removeBubble()
            stopAlertNow()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification(if (socketConnected) "Live booking connection active." else "Connecting to live booking server…"))
        manuallyStopping = false
        when (intent?.action) {
            ACTION_APP_FOREGROUND, ACTION_ENABLE -> setAppForeground(true)
            ACTION_APP_BACKGROUND -> setAppForeground(false)
            // Preserve the last Activity lifecycle state across service/process restarts.
            // A restored service must not draw a system overlay over an open Hero app.
            ACTION_RECOVER, null -> appForeground = getSharedPreferences(BUBBLE_PREFS, MODE_PRIVATE)
                .getBoolean(KEY_APP_FOREGROUND, false)
        }
        restorePersistedBooking()
        handler.removeCallbacks(pendingRecoveryRunnable)
        handler.postDelayed(pendingRecoveryRunnable, 500L)
        if (intent?.action == ACTION_PUSH_BOOKING) intent.getStringExtra("payload")?.let { raw -> runCatching { showBookingAlert(JSONObject(raw)) } }
        ensureConnected()
        startLocationUpdates()
        when (intent?.action) {
            ACTION_APP_BACKGROUND -> {
                setAppForeground(false)
                setBubbleShouldShow(true)
                showBubble()
                // Preserve the same invitation overlay as the Hero app moves to background.
                QorzBookingEvents.current.value?.let { booking ->
                    if (booking.optString("booking_id") == activeBookingId) {
                        if (!invitationOverlay.show(booking)) showBookingNotification(booking)
                    }
                }
            }
            ACTION_APP_FOREGROUND, ACTION_ENABLE -> {
                setAppForeground(true)
                // Keep the same booking invitation overlay visible over the foreground
                // app; only the floating shortcut is background-only.
                setBubbleShouldShow(false)
                removeBubble()
                QorzBookingEvents.current.value?.let { booking ->
                    if (booking.optString("booking_id") == activeBookingId) {
                        if (!invitationOverlay.show(booking)) showBookingNotification(booking)
                    }
                }
            }
            ACTION_RECOVER, null -> {
                // START_STICKY restarts the service with a null intent after process death.
                // Restore visibility from the last persisted Activity lifecycle state.
                appForeground = getSharedPreferences(BUBBLE_PREFS, MODE_PRIVATE)
                    .getBoolean(KEY_APP_FOREGROUND, false)
                if (!appForeground && shouldShowBubble()) showBubble()
            }
        }
        return START_STICKY
    }

    private fun setAppForeground(foreground: Boolean) {
        appForeground = foreground
        getSharedPreferences(BUBBLE_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_APP_FOREGROUND, foreground).apply()
    }

    private fun setBubbleShouldShow(show: Boolean) {
        getSharedPreferences(BUBBLE_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_BUBBLE_SHOULD_SHOW, show).apply()
    }

    private fun shouldShowBubble(): Boolean =
        getSharedPreferences(BUBBLE_PREFS, MODE_PRIVATE).getBoolean(KEY_BUBBLE_SHOULD_SHOW, false)

    private fun isHeroOnline(): Boolean =
        getSharedPreferences("qorz_partner_state", MODE_PRIVATE).getBoolean("partner_online", false)

    private fun accessToken(): String =
        try {
            val masterKey = androidx.security.crypto.MasterKey.Builder(this)
                .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM).build()
            val prefs = androidx.security.crypto.EncryptedSharedPreferences.create(
                this, "qorz_partner_secure_session", masterKey,
                androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            prefs.getString("access_token", "").orEmpty()
        } catch (error: Exception) {
            Log.e(TAG, "Could not read encrypted Hero session", error)
            ""
        }

    private fun ensureConnected() {
        if (!isHeroOnline()) return
        if (socket == null) connectWebSocket()
    }

    private fun connectWebSocket() {
        if (!isHeroOnline() || socket != null || tokenRefreshInProgress) return
        val refresh = refreshToken()
        if (refresh.isBlank()) {
            val current = accessToken()
            if (current.isBlank()) {
                Log.e(TAG, "No access or refresh token; WebSocket cannot connect")
                scheduleReconnect()
            } else openSocket(current)
            return
        }

        tokenRefreshInProgress = true
        val body = JSONObject().put("refresh_token", refresh)
            .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val refreshRequest = Request.Builder()
            .url("https://wuoxlqhjguyvbehfhlot.supabase.co/auth/v1/token?grant_type=refresh_token")
            .header("apikey", "sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-")
            .header("Content-Type", "application/json")
            .post(body)
            .build()
        client.newCall(refreshRequest).enqueue(object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                tokenRefreshInProgress = false
                Log.w(TAG, "Access-token refresh failed; retrying with the current session", e)
                handler.post {
                    if (isHeroOnline() && !manuallyStopping) {
                        val current = accessToken()
                        if (current.isNotBlank()) openSocket(current) else scheduleReconnect()
                    }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val raw = response.body?.string().orEmpty()
                tokenRefreshInProgress = false
                if (response.isSuccessful) {
                    try {
                        val tokens = JSONObject(raw)
                        val newAccess = tokens.optString("access_token")
                        val newRefresh = tokens.optString("refresh_token")
                        if (newAccess.isNotBlank()) saveRefreshedTokens(newAccess, newRefresh)
                        handler.post {
                            if (isHeroOnline() && !manuallyStopping && newAccess.isNotBlank()) openSocket(newAccess)
                            else if (isHeroOnline() && !manuallyStopping) scheduleReconnect()
                        }
                        return
                    } catch (error: Exception) {
                        Log.e(TAG, "Invalid token refresh response", error)
                    }
                } else {
                    Log.w(TAG, "Access-token refresh returned HTTP " + response.code)
                }
                handler.post {
                    if (isHeroOnline() && !manuallyStopping) {
                        val current = accessToken()
                        if (current.isNotBlank()) openSocket(current) else scheduleReconnect()
                    }
                }
            }
        })
    }

    private fun refreshToken(): String = try {
        val masterKey = androidx.security.crypto.MasterKey.Builder(this)
            .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM).build()
        val prefs = androidx.security.crypto.EncryptedSharedPreferences.create(
            this, "qorz_partner_secure_session", masterKey,
            androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        prefs.getString("refresh_token", "").orEmpty()
    } catch (error: Exception) {
        Log.e(TAG, "Could not read Hero refresh token", error)
        ""
    }

    private fun saveRefreshedTokens(access: String, refresh: String) {
        try {
            val masterKey = androidx.security.crypto.MasterKey.Builder(this)
                .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM).build()
            val prefs = androidx.security.crypto.EncryptedSharedPreferences.create(
                this, "qorz_partner_secure_session", masterKey,
                androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            val editor = prefs.edit().putString("access_token", access)
            if (refresh.isNotBlank()) editor.putString("refresh_token", refresh)
            editor.apply()
        } catch (error: Exception) {
            Log.e(TAG, "Could not store refreshed Hero tokens", error)
        }
    }

    private fun openSocket(token: String) {
        if (!isHeroOnline() || manuallyStopping || socket != null) return
        val request = Request.Builder()
            .url(SOCKET_URL)
            .header("Authorization", "Bearer $token")
            .build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!isHeroOnline()) {
                    webSocket.close(1000, "Hero is offline")
                    return
                }
                socket = webSocket
                activeSocket = webSocket
                reconnectDelayMs = 2000L
                reconnectScheduled = false
                socketConnected = true
                updateForegroundNotification("Live booking connection active.")
                Log.i(TAG, "WebSocket Connected")
                val location = latestLocation()
                if (location != null) {
                    webSocket.send(locationPayload("heartbeat", location).toString())
                    Log.i(TAG, "Heartbeat sent")
                }
                startHeartbeat()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerMessage(text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (socket === webSocket) socket = null
                if (activeSocket === webSocket) activeSocket = null
                socketConnected = false
                updateForegroundNotification("Connection lost — reconnecting…")
                if (isHeroOnline() && !manuallyStopping) {
                    Log.w(TAG, "WebSocket Disconnected - Reconnecting")
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (socket === webSocket) socket = null
                if (activeSocket === webSocket) activeSocket = null
                socketConnected = false
                updateForegroundNotification("Connection failed — retrying…")
                if (isHeroOnline() && !manuallyStopping) {
                    Log.e(TAG, "WebSocket Disconnected - Reconnecting", t)
                    scheduleReconnect()
                }
            }
        })
    }

    private fun scheduleReconnect() {
        if (!isHeroOnline() || manuallyStopping || reconnectScheduled) return
        reconnectScheduled = true
        val delay = reconnectDelayMs
        reconnectDelayMs = (reconnectDelayMs * 2).coerceAtMost(60_000L)
        handler.removeCallbacks(reconnectRunnable)
        handler.postDelayed(reconnectRunnable, delay)
    }

    private fun startHeartbeat() {
        if (heartbeatStarted) return
        heartbeatStarted = true
        handler.removeCallbacks(heartbeatRunnable)
        handler.postDelayed(heartbeatRunnable, 10_000L)
    }

    private fun latestLocation(): Location? {
        currentLocation?.let { return it }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (error: Exception) {
            Log.w(TAG, "Could not read last known GPS location", error)
            null
        }
    }

    private fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "Location permission is missing; cannot keep Hero GPS live")
            return
        }
        try {
            locationManager?.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 1000L, 0f, locationListener, Looper.getMainLooper()
            )
            locationManager?.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER, 3000L, 0f, locationListener, Looper.getMainLooper()
            )
            latestLocation()?.let { currentLocation = it; sendLocation("location") }
        } catch (error: Exception) {
            Log.e(TAG, "Could not start continuous location updates", error)
        }
    }

    private fun sendLocation(type: String) {
        if (!isHeroOnline()) return
        val location = currentLocation ?: return
        val sent = socket?.send(locationPayload(type, location).toString()) == true
        if (!sent) ensureConnected()
    }

    private fun locationPayload(type: String, location: Location): JSONObject =
        JSONObject()
            .put("type", type)
            .put("lat", location.latitude)
            .put("lng", location.longitude)
            .put("bearing", if (location.hasBearing()) location.bearing.toDouble() else 0.0)
            .put("speed", if (location.hasSpeed()) location.speed.toDouble() else 0.0)
            .put("is_online", true)

    private fun handleServerMessage(raw: String) {
        val message = try { JSONObject(raw) } catch (error: Exception) {
            Log.e(TAG, "Invalid WebSocket server message", error)
            return
        }
        when (message.optString("type")) {
            "NEW_BOOKING" -> {
                Log.i(TAG, "NEW BOOKING received")
                showBookingAlert(message)
            }
            "BOOKING_CLOSED" -> {
                val bookingId = message.optString("booking_id")
                forgetDismissedDriverBooking(bookingId)
                if (bookingId == activeBookingId) stopAlertNow()
            }
            "ERROR" -> Log.e(TAG, "Server error: " + message.optString("message"))
        }
    }

    private fun restorePersistedBooking() {
        val raw = pendingBookingPrefs.getString("payload", null) ?: return
        val savedAt = pendingBookingPrefs.getLong("saved_at", 0L)
        if (savedAt <= 0L || System.currentTimeMillis() - savedAt > 65_000L) {
            pendingBookingPrefs.edit().clear().commit()
            return
        }
        runCatching { showBookingAlert(JSONObject(raw), persist = false) }
            .onFailure { Log.e(TAG, "Could not restore persisted booking invitation", it) }
    }

    private fun recoverPendingBookings() {
        if (!isHeroOnline() || manuallyStopping || !recoveryRequestInFlight.compareAndSet(false, true)) return
        val token = accessToken()
        if (token.isBlank()) { recoveryRequestInFlight.set(false); return }
        val request = Request.Builder()
            .url("https://hero.qorz.in/api/partner/native-push")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .header("Cache-Control", "no-cache")
            .get()
            .build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                recoveryRequestInFlight.set(false)
                Log.w(TAG, "Pending booking recovery request failed; will retry", e)
            }
            override fun onResponse(call: Call, response: Response) {
                val raw = response.body?.string().orEmpty()
                recoveryRequestInFlight.set(false)
                if (!response.isSuccessful) {
                    Log.w(TAG, "Pending booking recovery returned HTTP ${response.code}")
                    return
                }
                try {
                    val payload = JSONObject(raw)
                    val bookings = payload.optJSONArray("bookings") ?: org.json.JSONArray()
                    handler.post {
                        val currentId = activeBookingId
                        val currentStillOpen = (0 until bookings.length()).any { bookings.optJSONObject(it)?.optString("id") == currentId }
                        if (!currentId.isNullOrBlank()) {
                            if (currentStillOpen) {
                                consecutiveMissingRecoveryChecks = 0
                            } else {
                                val shownForMs = SystemClock.elapsedRealtime() - activeBookingShownAtMs
                                if (shownForMs < BOOKING_RECOVERY_GRACE_MS) {
                                    consecutiveMissingRecoveryChecks = 0
                                    Log.d(TAG, "Keeping new booking visible during recovery grace period")
                                } else {
                                    consecutiveMissingRecoveryChecks += 1
                                    Log.w(TAG, "Active booking missing from recovery check " +
                                        "$consecutiveMissingRecoveryChecks/2")
                                    if (consecutiveMissingRecoveryChecks >= 2) stopAlertNow()
                                }
                            }
                        } else {
                            consecutiveMissingRecoveryChecks = 0
                        }
                        if (activeBookingId.isNullOrBlank() && bookings.length() > 0) {
                            val next = (0 until bookings.length()).mapNotNull { bookings.optJSONObject(it) }
                                .firstOrNull { row ->
                                    val id = row.optString("id").ifBlank { row.optString("booking_id") }
                                    !(isDriverBooking(row) && isDriverBookingDismissed(id))
                                } ?: return@post
                            val normalized = JSONObject(next.toString())
                            if (!normalized.has("booking_id")) normalized.put("booking_id", normalized.optString("id"))
                            showBookingAlert(normalized)
                        }
                    }
                } catch (error: Exception) {
                    Log.e(TAG, "Invalid pending booking recovery response", error)
                }
            }
        })
    }

    private fun showBookingAlert(data: JSONObject, persist: Boolean = true) {
        val bookingId = data.optString("booking_id")
        if (bookingId.isBlank() || activeBookingId == bookingId) return
        if (isDriverBooking(data) && isDriverBookingDismissed(bookingId)) return
        if (activeBookingId != null) stopAlertNow()
        activeBookingId = bookingId
        activeBookingShownAtMs = SystemClock.elapsedRealtime()
        consecutiveMissingRecoveryChecks = 0
        if (persist) {
            val saved = JSONObject(data.toString()).put("booking_id", bookingId).toString()
            val stored = pendingBookingPrefs.edit().putString("payload", saved)
                .putLong("saved_at", System.currentTimeMillis()).commit()
            if (!stored) Log.e(TAG, "Could not durably persist pending booking invitation")
        }
        QorzBookingEvents.current.value = JSONObject(data.toString())
        // A new booking must alert the Hero in both foreground and background.
        // The overlay is shared across app states; audio/vibration must be too.
        startBookingToneAndVibration()
        // One invitation surface for both app states: the WindowManager overlay
        // stays on top of the Hero activity when open and remains the same card
        // when the activity is backgrounded or removed from Recents.
        handler.post {
            if (activeBookingId != bookingId) return@post
            if (!invitationOverlay.show(data)) showBookingNotification(data)
        }
        Log.i(TAG, "Booking invitation delivered through the shared overlay")
    }

    private fun startBookingToneAndVibration() {
        stopToneAndVibration()
        try {
            mediaPlayer = MediaPlayer.create(this, R.raw.qorz_booking_tone)?.apply {
                isLooping = true
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setVolume(0.25f, 0.25f)
                start()
            }
            volumeRamp.step = 1
            handler.postDelayed(volumeRamp, 1000L)
        } catch (error: Exception) {
            Log.e(TAG, "Could not start booking ringtone", error)
        }
        try {
            vibrator?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 350, 900, 350), 0))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(longArrayOf(0, 900, 350, 900, 350), 0)
                }
            }
        } catch (error: Exception) {
            Log.e(TAG, "Could not start booking vibration", error)
        }
        try {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            if (wakeLock?.isHeld != true) {
                wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "QORZ:BookingAlert")
                    .apply { acquire(120_000L) }
            }
        } catch (error: Exception) {
            Log.e(TAG, "Could not acquire booking wake lock", error)
        }
    }

    private fun stopToneAndVibration() {
        handler.removeCallbacks(volumeRamp)
        try { mediaPlayer?.stop() } catch (_: Exception) {}
        try { mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
        try { vibrator?.cancel() } catch (_: Exception) {}
        try { wakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
        wakeLock = null
    }

    private fun stopAlertNow() {
        val bookingId = activeBookingId
        activeBookingId = null
        activeBookingShownAtMs = 0L
        consecutiveMissingRecoveryChecks = 0
        invitationOverlay.hide()
        stopToneAndVibration()
        if (!bookingId.isNullOrBlank()) {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(bookingId.hashCode())
        }
        QorzBookingEvents.current.value = null
        pendingBookingPrefs.edit().clear().commit()
    }

    private fun sendOfflineAndClose() {
        handler.removeCallbacks(heartbeatRunnable)
        heartbeatStarted = false
        handler.removeCallbacks(reconnectRunnable)
        reconnectScheduled = false
        try {
            socket?.send(JSONObject().put("type", "offline").put("is_online", false).toString())
            socket?.close(1000, "Hero went offline")
        } catch (_: Exception) {}
        socket = null
        activeSocket = null
        socketConnected = false
        try { locationManager?.removeUpdates(locationListener) } catch (_: Exception) {}
        currentLocation = null
    }

    private fun createBookingNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(BOOKING_ALERT_CHANNEL_ID, "QORZ new booking invitations", NotificationManager.IMPORTANCE_HIGH)
            channel.description = "Alerts for new QORZ bookings when the floating invitation overlay is unavailable."
            channel.enableVibration(true)
            channel.vibrationPattern = longArrayOf(0, 900, 350, 900, 350)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun showBookingNotification(data: JSONObject) {
        val bookingId = data.optString("booking_id").ifBlank { data.optString("id") }
        if (bookingId.isBlank()) return
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("qorz_booking_payload", data.toString())
        }
        val content = PendingIntent.getActivity(this, bookingId.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun actionIntent(action: String, requestCode: Int): PendingIntent {
            val intent = Intent(this, BookingActionReceiver::class.java).apply {
                this.action = action
                putExtra("booking_id", bookingId)
                putExtra("is_driver_booking", data.optBoolean("is_driver_booking"))
            }
            return PendingIntent.getBroadcast(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val isDriverBooking = data.optBoolean("is_driver_booking")
        val startRaw = data.optString("scheduled_at")
        val startTime = if (isDriverBooking && startRaw.isNotBlank()) runCatching {
            java.time.Instant.parse(startRaw).atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault()))
        }.getOrElse { startRaw.replace("T", " ").removeSuffix("Z").take(16) } else ""
        val vehicle = data.optString("vehicle_type").let { value ->
            if (value.isBlank()) "" else "Vehicle: " + value +
                data.optString("transmission").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        }
        val startLine = if (startTime.isNotBlank()) "Start: $startTime" else ""
        val notificationDetails = listOf(
            "Pickup: ${data.optString("pickup", "—")}",
            "Drop: ${data.optString("drop", data.optString("dropoff", "—"))}",
            vehicle,
            startLine,
            "Fare: ₹${data.optString("fare", data.optString("estimated_fare", "—"))}"
        ).filter { it.isNotBlank() }.joinToString("\n")
        val ignoreAction = if (isDriverBooking) {
            BookingActionReceiver.ACTION_DISMISS
        } else {
            BookingActionReceiver.ACTION_REJECT
        }
        val notification = NotificationCompat.Builder(this, BOOKING_ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle("New QORZ booking")
            .setContentText(if (startLine.isNotBlank()) "Driver Booking · $startTime" else data.optString("pickup", "New nearby booking"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(notificationDetails))
            .setContentIntent(content)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(false)
            .setOngoing(true)
            .addAction(0, "ACCEPT", actionIntent(BookingActionReceiver.ACTION_ACCEPT, bookingId.hashCode() xor 1))
            .addAction(0, "IGNORE", actionIntent(ignoreAction, bookingId.hashCode() xor 2))
            .build()
        val notifications = NotificationManagerCompat.from(this)
        if (notifications.areNotificationsEnabled()) notifications.notify(bookingId.hashCode(), notification)
        else Log.w(TAG, "Booking remains persisted; Android notifications are disabled by the user")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "QORZ booking reminder", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Keeps the QORZ Hero live connection and booking reminder active while online."
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun updateForegroundNotification(message: String) {
        if (!isHeroOnline()) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(message: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(this, 2402, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle("QORZ Hero is online")
            .setContentText(message)
            .setContentIntent(pending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun showBubble() {
        if (appForeground || !isHeroOnline() || bubbleView != null || !Settings.canDrawOverlays(this)) return
        val size = (96 * resources.displayMetrics.density).toInt()
        val prefs = getSharedPreferences("qorz_bubble_position", MODE_PRIVATE)
        val metrics = resources.displayMetrics
        val maxX = (metrics.widthPixels - size).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - size).coerceAtLeast(0)
        // Keep the draggable reminder clear of the status and navigation bar regions.
        val minY = (32 * metrics.density).toInt().coerceAtMost(maxY)
        val safeMaxY = (maxY - (48 * metrics.density).toInt()).coerceAtLeast(minY)
        val edgeInset = (8 * metrics.density).toInt()
        val params = WindowManager.LayoutParams(size, size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", maxX - edgeInset).coerceIn(0, maxX)
            y = prefs.getInt("y", (metrics.heightPixels - size) / 2).coerceIn(minY, safeMaxY)
        }
        val image = ImageView(this).apply {
            setImageResource(R.drawable.qorz_hero_floating_bubble)
            scaleType = ImageView.ScaleType.MATRIX
            cropToPadding = true
            post {
                drawable?.let { artwork ->
                    val dw = artwork.intrinsicWidth.toFloat()
                    val dh = artwork.intrinsicHeight.toFloat()
                    if (dw > 0f && dh > 0f) {
                        // The workflow already crops the Customer icon to its Q artwork
                        // and renders it at 94% of the bubble canvas. Fit it without clipping
                        // the Q's outer curves or leaving the old Hero-logo margins.
                        val scale = maxOf(width / dw, height / dh)
                        imageMatrix = android.graphics.Matrix().apply {
                            setScale(scale, scale)
                            postTranslate((width - dw * scale) / 2f, (height - dh * scale) / 2f)
                        }
                    }
                }
            }
            contentDescription = "Drag to move QORZ Hero reminder bubble. Tap to open the app."
        }
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val touchSlop = (8 * metrics.density).toInt()
        image.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (kotlin.math.abs(dx) > touchSlop || kotlin.math.abs(dy) > touchSlop) moved = true
                    if (moved) {
                        params.x = (startX + dx).coerceIn(0, maxX)
                        params.y = (startY + dy).coerceIn(minY, safeMaxY)
                        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        // Keep the exact position selected by the Hero; do not force
                        // the bubble to either screen edge.
                        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                        prefs.edit().putInt("x", params.x).putInt("y", params.y).apply()
                    } else {
                        removeBubble()
                        val open = Intent(this@FloatingBubbleService, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(open)
                    }
                    view.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
        try { windowManager?.addView(image, params); bubbleView = image } catch (_: Exception) { bubbleView = null }
    }

    private fun removeBubble() {
        bubbleView?.let { view -> try { windowManager?.removeView(view) } catch (_: Exception) {} }
        bubbleView = null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!isHeroOnline() || manuallyStopping) return

        // Clearing the app card from Recents is not an Offline action.
        // The app is now backgrounded, so show the online-only reminder bubble.
        setAppForeground(false)
        setBubbleShouldShow(true)
        if (bubbleView == null) showBubble()
        ensureConnected()
        if (!heartbeatStarted && socketConnected) startHeartbeat()
        startLocationUpdates()
        Log.i(TAG, "Hero task removed from Recents; foreground booking service retained.")
    }

    override fun onDestroy() {
        handler.removeCallbacks(heartbeatRunnable)
        handler.removeCallbacks(reconnectRunnable)
        handler.removeCallbacks(pendingRecoveryRunnable)
        try { locationManager?.removeUpdates(locationListener) } catch (_: Exception) {}
        removeBubble()
        invitationOverlay.hide()
        stopToneAndVibration()
        // Keep the persisted pending invitation across service/process teardown.
        try { socket?.cancel() } catch (_: Exception) {}
        socket = null
        activeSocket = null
        client.dispatcher.executorService.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
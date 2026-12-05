package com.yrel.partner

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.media.MediaPlayer
import android.os.Vibrator
import android.os.VibrationEffect
import android.os.PowerManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class PartnerOnlineService : Service() {
    companion object {
        const val ACTION_BOOKING_ALERT = "com.yrel.partner.BOOKING_ALERT"
        const val ACTION_STOP_BOOKING_ALERT = "com.yrel.partner.STOP_BOOKING_ALERT"
    }
    private var bookingPlayer: MediaPlayer? = null
    private var alertVibrator: Vibrator? = null
    private var alertTimeout: kotlinx.coroutines.Job? = null
    private var alertWakeLock: PowerManager.WakeLock? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notificationId = 7301
    private var callback: LocationCallback? = null
    @Volatile private var activeTripId: String? = null
    @Volatile private var currentSession: PartnerSession? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(notificationId, buildNotification())
        when (intent?.action) {
            ACTION_BOOKING_ALERT -> startBookingAlert()
            ACTION_STOP_BOOKING_ALERT -> stopBookingAlert()
        }
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine) {
            stopSelf()
            return START_NOT_STICKY
        }
        val auth = PartnerAuthClient(applicationContext)
        val storedSession = auth.restoreSession()
        if (storedSession == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        currentSession = storedSession
        val client = LocationServices.getFusedLocationProviderClient(this)
        callback?.let { client.removeLocationUpdates(it) }
        activeTripId = null
        scope.launch {
            try {
                val fresh = auth.refreshIfNeeded(auth.restoreSession() ?: currentSession ?: storedSession)
                currentSession = fresh
                activeTripId = PartnerApiClient().loadDashboard(fresh).assignedBookings
                    .firstOrNull { it.status == "in_progress" }?.id
                activeTripId?.let { tripId ->
                    val firstFix = client.getCurrentLocation(
                        Priority.PRIORITY_HIGH_ACCURACY,
                        CancellationTokenSource().token
                    ).await()
                    if (firstFix != null) {
                        PartnerApiClient().setPresence(fresh, true, firstFix.latitude, firstFix.longitude)
                        PartnerApiClient().saveTripLocation(fresh, tripId, firstFix.latitude, firstFix.longitude)
                    }
                }
            } catch (_: Exception) { }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
            .setMinUpdateIntervalMillis(2_000L)
            .setWaitForAccurateLocation(false)
            .build()
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                scope.launch {
                    try {
                        val fresh = auth.refreshIfNeeded(currentSession ?: storedSession)
                        currentSession = fresh
                        PartnerApiClient().setPresence(fresh, true, location.latitude, location.longitude)
                        activeTripId?.let { tripId ->
                            try {
                                PartnerApiClient().saveTripLocation(fresh, tripId, location.latitude, location.longitude)
                            } catch (tripError: Exception) {
                                if (tripError.message?.contains("active trip", ignoreCase = true) == true) {
                                    activeTripId = null
                                }
                            }
                        }
                    } catch (error: Exception) {
                        if (error.message?.contains("wallet", ignoreCase = true) == true ||
                            error.message?.contains("approved", ignoreCase = true) == true ||
                            error.message?.contains("account", ignoreCase = true) == true ||
                            error.message?.contains("blocked", ignoreCase = true) == true ||
                            error.message?.contains("session", ignoreCase = true) == true ||
                            error.message?.contains("unauthorized", ignoreCase = true) == true
                        ) {
                            try {
                                val latest = auth.refreshIfNeeded(auth.restoreSession() ?: currentSession ?: storedSession)
                                currentSession = latest
                                PartnerApiClient().setPresence(latest, false, 0.0, 0.0)
                            } catch (_: Exception) { }
                            YrelBookingNotifications.showStatus(applicationContext, "QORZ Partner is offline", error.message ?: "Account availability changed.")
                            stopSelf()
                        }
                    }
                }
            }
        }
        try {
            client.requestLocationUpdates(request, callback!!, mainLooper)
        } catch (_: SecurityException) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startBookingAlert() {
        stopBookingAlert()
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            alertWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "YRELPartner:BookingAlert").apply {
                setReferenceCounted(false)
                acquire(35_000L)
            }
        } catch (_: Exception) { }
        try {
            bookingPlayer = MediaPlayer.create(this, R.raw.yrel_alert_echo)?.apply {
                isLooping = true
                setVolume(1f, 1f)
                start()
            }
        } catch (_: Exception) { bookingPlayer = null }
        try {
            alertVibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
            if (alertVibrator?.hasVibrator() == true) {
                val pattern = longArrayOf(0, 400, 200, 400)
                if (Build.VERSION.SDK_INT >= 26) alertVibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                else {
                    @Suppress("DEPRECATION")
                    alertVibrator?.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) { }
        alertTimeout = scope.launch {
            kotlinx.coroutines.delay(30_000L)
            stopBookingAlert()
        }
    }

    private fun stopBookingAlert() {
        alertTimeout?.cancel()
        alertTimeout = null
        try { bookingPlayer?.let { if (it.isPlaying) it.stop(); it.release() } } catch (_: Exception) { }
        bookingPlayer = null
        try { alertVibrator?.cancel() } catch (_: Exception) { }
        alertVibrator = null
        try { alertWakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) { }
        alertWakeLock = null
    }

    override fun onDestroy() {
        stopBookingAlert()
        callback?.let { LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(it) }
        callback = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel("yrel-partner-online", "Partner Online Status", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, "yrel-partner-online")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("QORZ Partner - Online")
            .setContentText("Sharing your live location for nearby booking requests.")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
}

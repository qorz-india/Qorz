package `in`.qorz.hero

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat

class FloatingBubbleService : Service() {
    companion object {
        const val ACTION_ENABLE = "in.qorz.hero.BUBBLE_ENABLE"
        const val ACTION_APP_FOREGROUND = "in.qorz.hero.APP_FOREGROUND"
        const val ACTION_APP_BACKGROUND = "in.qorz.hero.APP_BACKGROUND"
        const val ACTION_STOP = "in.qorz.hero.BUBBLE_STOP"
        private const val CHANNEL_ID = "qorz_booking_reminder"
        private const val NOTIFICATION_ID = 2401
    }

    private var windowManager: WindowManager? = null
    private var bubbleView: ImageView? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val online = getSharedPreferences("qorz_partner_state", MODE_PRIVATE).getBoolean("partner_online", false)
        if (intent?.action == ACTION_STOP || !online) {
            removeBubble()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        when (intent?.action) {
            ACTION_APP_BACKGROUND -> showBubble()
            ACTION_APP_FOREGROUND, ACTION_ENABLE -> removeBubble()
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "QORZ booking reminder", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Keeps the online booking reminder available while QORZ Hero is online."
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        val pending = PendingIntent.getActivity(this, 2402, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.qorz_hero_app_icon)
            .setContentTitle("QORZ Hero is online")
            .setContentText("Booking reminder is active. Tap to open the app.")
            .setContentIntent(pending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun showBubble() {
        if (bubbleView != null || !Settings.canDrawOverlays(this)) return
        val size = (64 * resources.displayMetrics.density).toInt()
        val prefs = getSharedPreferences("qorz_bubble_position", MODE_PRIVATE)
        val metrics = resources.displayMetrics
        val maxX = (metrics.widthPixels - size).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - size).coerceAtLeast(0)
        val params = WindowManager.LayoutParams(size, size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", maxX - (8 * metrics.density).toInt()).coerceIn(0, maxX)
            y = prefs.getInt("y", (metrics.heightPixels - size) / 2).coerceIn(0, maxY)
        }
        val image = ImageView(this).apply {
            setImageResource(R.drawable.qorz_hero_floating_bubble)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Drag to move QORZ Hero reminder. Tap to open the app."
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
                        params.y = (startY + dy).coerceIn(0, maxY)
                        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) { }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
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
        bubbleView?.let { view -> try { windowManager?.removeView(view) } catch (_: Exception) { } }
        bubbleView = null
    }

    override fun onDestroy() { removeBubble(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}
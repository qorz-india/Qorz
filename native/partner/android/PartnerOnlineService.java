package com.yrel.partner;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import androidx.core.app.NotificationCompat;

public class PartnerOnlineService extends Service {
    public static final String ACTION_START = "com.yrel.partner.START_ONLINE";
    public static final String ACTION_STOP = "com.yrel.partner.STOP_ONLINE";
    private static final String STATUS_CHANNEL = "yrel_partner_status";
    private WindowManager windowManager;
    private View bubble;
    private WindowManager.LayoutParams bubbleParams;
    private android.media.Ringtone alertTone;
    private final Handler alertHandler = new Handler(Looper.getMainLooper());
    private Runnable stopAlert;

    @Override public void onCreate() { super.onCreate(); createStatusChannel(); }

    private void createStatusChannel() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(STATUS_CHANNEL) == null) {
            NotificationChannel channel = new NotificationChannel(STATUS_CHANNEL, "YREL Online Status", NotificationManager.IMPORTANCE_LOW);
            channel.setSound(null, null);
            channel.enableVibration(false);
            manager.createNotificationChannel(channel);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopBookingAlert(); removeBubble(); stopForeground(true); stopSelf(); return START_NOT_STICKY;
        }
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pendingOpen = PendingIntent.getActivity(this, 7101, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification ongoing = new NotificationCompat.Builder(this, STATUS_CHANNEL)
            .setSmallIcon(getApplicationInfo().icon).setContentTitle("YREL Partner - Online")
            .setContentText("Ready to receive nearby booking requests").setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setContentIntent(pendingOpen).build();
        startForeground(7101, ongoing);
        showBubble();
        if ("BOOKING_ALERT".equals(action)) startBookingAlert();
        return START_STICKY;
    }

    private void startBookingAlert() {
        if (bubble instanceof ImageView) {
            ((ImageView) bubble).setBackground(makeCircle(0xffd71920));
            bubble.animate().cancel();
            bubble.animate().alpha(0.25f).setDuration(350).withEndAction(() -> {
                if (bubble != null) bubble.animate().alpha(1f).setDuration(350).start();
            }).start();
        }
        try {
            android.net.Uri uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE);
            alertTone = android.media.RingtoneManager.getRingtone(this, uri);
            if (alertTone != null) alertTone.play();
        } catch (Exception ignored) { }
        try {
            Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 500, 300, 500}, 0));
                else vibrator.vibrate(new long[]{0, 500, 300, 500}, 0);
            }
        } catch (Exception ignored) { }
        if (stopAlert != null) alertHandler.removeCallbacks(stopAlert);
        stopAlert = this::stopBookingAlert;
        alertHandler.postDelayed(stopAlert, 30000);
    }

    private void stopBookingAlert() {
        if (stopAlert != null) { alertHandler.removeCallbacks(stopAlert); stopAlert = null; }
        try { if (alertTone != null && alertTone.isPlaying()) alertTone.stop(); } catch (Exception ignored) { }
        alertTone = null;
        try { Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE); if (vibrator != null) vibrator.cancel(); } catch (Exception ignored) { }
        if (bubble instanceof ImageView) { ((ImageView) bubble).setBackground(makeCircle(0xfff47716)); bubble.setAlpha(1f); }
    }

    private void showBubble() {
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) return;
        if (windowManager != null && bubble != null) return;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        ImageView view = new ImageView(this);
        view.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setPadding(dp(8), dp(8), dp(8), dp(8));
        view.setBackground(makeCircle(0xfff47716));
        view.setElevation(12);
        bubbleParams = new WindowManager.LayoutParams(dp(58), dp(58),
            Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START; bubbleParams.x = dp(14); bubbleParams.y = dp(220);
        view.setOnTouchListener(new View.OnTouchListener() {
            int startX, startY, initialX, initialY;
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startX = (int) event.getRawX(); startY = (int) event.getRawY();
                    initialX = bubbleParams.x; initialY = bubbleParams.y; return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    bubbleParams.x = initialX + (int) event.getRawX() - startX;
                    bubbleParams.y = initialY + (int) event.getRawY() - startY;
                    windowManager.updateViewLayout(view, bubbleParams); return true;
                }
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    if (Math.abs(event.getRawX() - startX) < 12 && Math.abs(event.getRawY() - startY) < 12) {
                        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
                        if (launch != null) { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP); startActivity(launch); }
                    } else {
                        int width = getResources().getDisplayMetrics().widthPixels;
                        bubbleParams.x = bubbleParams.x + dp(29) < width / 2 ? dp(4) : width - dp(62);
                        windowManager.updateViewLayout(view, bubbleParams);
                    }
                    return true;
                }
                return true;
            }
        });
        bubble = view;
        try { windowManager.addView(bubble, bubbleParams); } catch (Exception ignored) { bubble = null; }
    }

    private android.graphics.drawable.GradientDrawable makeCircle(int color) {
        android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
        drawable.setShape(android.graphics.drawable.GradientDrawable.OVAL); drawable.setColor(color); drawable.setStroke(dp(2), 0xffffffff);
        return drawable;
    }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
    private void removeBubble() {
        if (windowManager != null && bubble != null) { try { windowManager.removeView(bubble); } catch (Exception ignored) { } }
        bubble = null; windowManager = null;
    }

    public static void showBooking(Context context, String title, String pickup, String drop, String fare, String km) {
        String channelId = "yrel-bookings";
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(channelId) == null) {
            NotificationChannel channel = new NotificationChannel(channelId, "Booking Alerts", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Urgent new YREL trip requests"); channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0, 500, 250, 500, 250, 700});
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC); manager.createNotificationChannel(channel);
        }
        Intent open = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        if (open == null) return;
        open.putExtra("yrel_booking_alert", true);
        PendingIntent pendingOpen = PendingIntent.getActivity(context, 7102, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new NotificationCompat.Builder(context, channelId)
            .setSmallIcon(context.getApplicationInfo().icon).setContentTitle(title)
            .setContentText("Pickup: " + pickup + " · Drop: " + drop + " · ₹" + fare + " · " + km + " km")
            .setStyle(new NotificationCompat.BigTextStyle().bigText("Pickup: " + pickup + "\nDrop: " + drop + "\nFare: ₹" + fare + "\nDistance: " + km + " km"))
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pendingOpen, true).setContentIntent(pendingOpen).setAutoCancel(true)
            .setTimeoutAfter(30000).setVibrate(new long[]{0, 500, 250, 500, 250, 700}).build();
        manager.notify((int) (System.currentTimeMillis() % 100000), notification);
        Intent alert = new Intent(context, PartnerOnlineService.class).setAction("BOOKING_ALERT");
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(alert); else context.startService(alert);
    }

    @Override public void onDestroy() { stopBookingAlert(); removeBubble(); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}

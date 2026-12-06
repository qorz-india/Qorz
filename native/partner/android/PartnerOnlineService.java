package com.qorz.partner;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import java.io.File;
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
    public static final String ACTION_BOOKING_ALERT = "com.yrel.partner.BOOKING_ALERT";
    public static final String ACTION_STOP_BOOKING_ALERT = "com.yrel.partner.STOP_BOOKING_ALERT";
    public static final String ACTION_APP_VISIBILITY = "com.yrel.partner.APP_VISIBILITY";
    private static final String STATUS_CHANNEL = "yrel_partner_status";
    private static final String BOOKING_CHANNEL = "yrel_partner_booking_alert_v2";
    private static final int FOREGROUND_ID = 7101;
    private static final int BOOKING_NOTIFICATION_ID = 7102;
    private WindowManager windowManager;
    private View bubble;
    private WindowManager.LayoutParams bubbleParams;
    private MediaPlayer alertPlayer;
    private PowerManager.WakeLock alertWakeLock;
    private final Handler alertHandler = new Handler(Looper.getMainLooper());
    private final Runnable bookingAlertTimeout = () -> stopBookingAlert();
    private final BroadcastReceiver screenOffReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) stopBookingAlert();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        createChannels();
        try {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenOffReceiver, filter);
        } catch (Exception ignored) { }
    }

    private void createChannels() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            if (manager.getNotificationChannel(STATUS_CHANNEL) == null) {
                NotificationChannel status = new NotificationChannel(STATUS_CHANNEL, "QORZ Online Status", NotificationManager.IMPORTANCE_LOW);
                status.setSound(null, null); status.enableVibration(false); manager.createNotificationChannel(status);
            }
            NotificationChannel booking = manager.getNotificationChannel(BOOKING_CHANNEL);
            if (booking == null) {
                booking = new NotificationChannel(BOOKING_CHANNEL, "QORZ Booking Alerts", NotificationManager.IMPORTANCE_HIGH);
                booking.setDescription("Continuous QORZ booking alert tone and vibration");
                booking.setSound(null, null);
                booking.enableVibration(true);
                booking.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                manager.createNotificationChannel(booking);
            }
            try {
                NotificationChannel current=manager.getNotificationChannel(BOOKING_CHANNEL);
                if (current != null && manager.isNotificationPolicyAccessGranted() && !current.canBypassDnd()) {
                    current.setBypassDnd(true);
                    manager.createNotificationChannel(current);
                }
            } catch(Exception ignored) { }
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP_BOOKING_ALERT.equals(action)) { stopBookingAlert(); return START_STICKY; }
        if (ACTION_APP_VISIBILITY.equals(action)) {
            boolean appForeground = intent != null && intent.getBooleanExtra("app_foreground", false);
            getSharedPreferences("yrel_partner_alert_settings", MODE_PRIVATE).edit().putBoolean("app_foreground", appForeground).apply();
            if (appForeground) removeBubble();
            else showBubble();
            return START_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            getSharedPreferences("yrel_partner_alert_settings", MODE_PRIVATE).edit().putBoolean("online_active", false).putBoolean("app_foreground", true).apply();
            stopBookingAlert(); removeBubble(); stopForeground(true); stopSelf(); return START_NOT_STICKY;
        }
        startOnlineForeground();
        if (isAppForeground()) removeBubble(); else showBubble();
        if (ACTION_BOOKING_ALERT.equals(action)) startBookingAlert(intent);
        else if (intent == null) {
            android.content.SharedPreferences prefs=getSharedPreferences("yrel_partner_alert_settings",MODE_PRIVATE);
            if(prefs.getBoolean("alert_active",false)){
                Intent restored=new Intent();
                restored.putExtra("tone",prefs.getString("active_tone","yrel_default"));
                restored.putExtra("volume",prefs.getFloat("active_volume",1.0f));
                restored.putExtra("vibration",prefs.getBoolean("active_vibration",true));
                startBookingAlert(restored);
            }
        }
        return START_STICKY;
    }

    private void startOnlineForeground() {
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pendingOpen = open == null ? null : PendingIntent.getActivity(this, 7101, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, STATUS_CHANNEL)
            .setSmallIcon(getApplicationInfo().icon).setContentTitle("QORZ Partner - Online")
            .setContentText("Searching for new bookings").setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE);
        if (pendingOpen != null) builder.setContentIntent(pendingOpen);
        startForeground(FOREGROUND_ID, builder.build());
    }

    private void startBookingAlert(Intent intent) {
        alertHandler.removeCallbacks(bookingAlertTimeout);
        // FCM high-priority booking alerts must ring even when the app is backgrounded
        // or the screen is locked. Keep the native foreground service and wake lock active
        // until accept/reject/expiry stops the alert.
        android.content.SharedPreferences prefs=getSharedPreferences("yrel_partner_alert_settings",MODE_PRIVATE);
        String selectedTone=intent==null?prefs.getString("tone","yrel_default"):intent.getStringExtra("tone");
        float selectedVolume=intent==null?prefs.getFloat("volume",1.0f):intent.getFloatExtra("volume",1.0f);
        boolean selectedVibration=intent==null?prefs.getBoolean("vibration",true):intent.getBooleanExtra("vibration",true);
        prefs.edit().putBoolean("alert_active",true).putString("active_tone",selectedTone).putFloat("active_volume",selectedVolume).putBoolean("active_vibration",selectedVibration).apply();
        try { if (alertPlayer != null) { if (alertPlayer.isPlaying()) alertPlayer.stop(); alertPlayer.release(); } } catch (Exception ignored) { }
        alertPlayer = null;
        try { Vibrator oldVibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE); if (oldVibrator != null) oldVibrator.cancel(); } catch (Exception ignored) { }
        try { if (alertWakeLock != null && alertWakeLock.isHeld()) alertWakeLock.release(); } catch (Exception ignored) { }
        alertWakeLock = null;
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                alertWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "QORZPartner:BookingAlert");
                alertWakeLock.setReferenceCounted(false);
                alertWakeLock.acquire();
            }
        } catch (Exception ignored) { }
        try {
            String toneChoice = selectedTone;
            Uri defaultTone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if ("custom".equals(toneChoice)) {
                File customTone = new File(getFilesDir(), "yrel_booking_tone_custom");
                alertPlayer = customTone.exists() ? MediaPlayer.create(this, Uri.fromFile(customTone)) : MediaPlayer.create(this, R.raw.yrel_alert_echo);
            } else {
                alertPlayer = MediaPlayer.create(this, R.raw.yrel_alert_echo);
            }
            if (alertPlayer == null) alertPlayer = MediaPlayer.create(this, R.raw.yrel_alert_echo);
            if (alertPlayer == null) throw new IllegalStateException("Selected booking tone is unavailable");
            if (Build.VERSION.SDK_INT >= 21) {
                alertPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            }
            alertPlayer.setLooping(true);
            float requestedVolume = selectedVolume;
            float volume = Math.max(0.0f, Math.min(1.0f, requestedVolume));
            alertPlayer.setVolume(volume, volume);
            alertPlayer.setOnErrorListener((mp, what, extra) -> { stopBookingAlert(); return true; });
            alertPlayer.start();
        } catch (Exception missingTone) {
            try {
                alertPlayer = MediaPlayer.create(this, R.raw.yrel_alert_echo);
                if (alertPlayer != null) {
                    alertPlayer.setLooping(true);
                    alertPlayer.setVolume(1.0f, 1.0f);
                    alertPlayer.start();
                }
            } catch (Exception ignored) { }
        }
        boolean vibrationEnabled = selectedVibration;
        try {
            Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrationEnabled && vibrator != null && vibrator.hasVibrator()) {
                long[] pattern = new long[]{0, 400, 200, 400};
                if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0));
                else vibrator.vibrate(pattern, 0);
            }
        } catch (Exception ignored) { }
        alertHandler.postDelayed(bookingAlertTimeout, 30000);
        if (bubble instanceof ImageView) {
            ((ImageView) bubble).setBackground(makeCircle(0xffd71920));
            bubble.setAlpha(1f);
        }
    }

    public void stopBookingAlert() {
        alertHandler.removeCallbacks(bookingAlertTimeout);
        getSharedPreferences("yrel_partner_alert_settings",MODE_PRIVATE).edit().putBoolean("alert_active",false).apply();
        try { if (alertPlayer != null) { if (alertPlayer.isPlaying()) alertPlayer.stop(); alertPlayer.release(); } } catch (Exception ignored) { }
        alertPlayer = null;
        try { Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE); if (vibrator != null) vibrator.cancel(); } catch (Exception ignored) { }
        try { if (alertWakeLock != null && alertWakeLock.isHeld()) alertWakeLock.release(); } catch (Exception ignored) { }
        alertWakeLock = null;
        if (bubble instanceof ImageView) { bubble.setBackground(makeCircle(0xfff47716)); bubble.setAlpha(1f); }
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(BOOKING_NOTIFICATION_ID);
    }

    private boolean isAppForeground() {
        return getSharedPreferences("yrel_partner_alert_settings", MODE_PRIVATE).getBoolean("app_foreground", false);
    }

    private boolean isOnlineActive() {
        return getSharedPreferences("yrel_partner_alert_settings", MODE_PRIVATE).getBoolean("online_active", false);
    }

    private void showBubble() {
        if (!isOnlineActive() || isAppForeground()) { removeBubble(); return; }
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) return;
        if (windowManager != null && bubble != null) return;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        ImageView view = new ImageView(this);
        view.setImageResource(R.drawable.yrel_bubble_icon);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setPadding(dp(3), dp(3), dp(3), dp(3));
        view.setBackground(makeCircle(0xfffff8ef)); view.setElevation(12);
        bubbleParams = new WindowManager.LayoutParams(dp(58), dp(58),
            Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START; bubbleParams.x = dp(14); bubbleParams.y = dp(220);
        view.setOnTouchListener(new View.OnTouchListener() {
            int startX, startY, initialX, initialY;
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    startX=(int)event.getRawX(); startY=(int)event.getRawY(); initialX=bubbleParams.x; initialY=bubbleParams.y; return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    bubbleParams.x=initialX+(int)event.getRawX()-startX; bubbleParams.y=initialY+(int)event.getRawY()-startY;
                    windowManager.updateViewLayout(view,bubbleParams); return true;
                }
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    if (Math.abs(event.getRawX()-startX)<12 && Math.abs(event.getRawY()-startY)<12) {
                        Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());
                        if(launch!=null){launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(launch);}
                    } else {
                        int width=getResources().getDisplayMetrics().widthPixels;
                        bubbleParams.x=bubbleParams.x+dp(29)<width/2?dp(4):width-dp(62);
                        windowManager.updateViewLayout(view,bubbleParams);
                    }
                    return true;
                }
                return true;
            }
        });
        bubble=view;
        try { windowManager.addView(bubble,bubbleParams); } catch(Exception ignored) { bubble=null; }
    }

    private android.graphics.drawable.GradientDrawable makeCircle(int color) {
        android.graphics.drawable.GradientDrawable drawable=new android.graphics.drawable.GradientDrawable();
        drawable.setShape(android.graphics.drawable.GradientDrawable.OVAL); drawable.setColor(color); drawable.setStroke(dp(2),0xffffffff); return drawable;
    }
    private int dp(int value){return (int)(value*getResources().getDisplayMetrics().density+0.5f);}
    private void removeBubble(){
        if(windowManager!=null&&bubble!=null){try{windowManager.removeView(bubble);}catch(Exception ignored){}}
        bubble=null;windowManager=null;
    }

    public static void showBooking(Context context,String bookingId,String title,String pickup,String drop,String fare,String km,String tone,float volume,boolean vibration) {
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        if(Build.VERSION.SDK_INT>=26 && manager.getNotificationChannel(BOOKING_CHANNEL)==null){
            NotificationChannel channel=new NotificationChannel(BOOKING_CHANNEL,"QORZ Booking Alerts",NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Continuous QORZ booking alert tone and vibration");channel.setSound(null,null);channel.enableVibration(true);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);manager.createNotificationChannel(channel);
        }
        Intent open=context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        PendingIntent pendingOpen=null;
        if(open!=null){
            open.putExtra("yrel_booking_alert",true);
            pendingOpen=PendingIntent.getActivity(context,7102,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        }
        PendingIntent acceptAction=bookingAction(context,bookingId,"accept",7103);
        PendingIntent rejectAction=bookingAction(context,bookingId,"reject",7104);
        NotificationCompat.Builder builder=new NotificationCompat.Builder(context,BOOKING_CHANNEL)
            .setSmallIcon(context.getApplicationInfo().icon).setContentTitle(title)
            .setContentText("Pickup: "+pickup+" · Drop: "+drop+" · ₹"+fare+" · "+km+" km")
            .setStyle(new NotificationCompat.BigTextStyle().bigText("Pickup: "+pickup+"\nDrop: "+drop+"\nFare: ₹"+fare+"\nDistance: "+km+" km"))
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true).setAutoCancel(false).setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        if(pendingOpen!=null) builder.setFullScreenIntent(pendingOpen,true).setContentIntent(pendingOpen);
        manager.notify(BOOKING_NOTIFICATION_ID,builder.build());
        Intent alert=new Intent(context,PartnerOnlineService.class).setAction(ACTION_BOOKING_ALERT);
        alert.putExtra("tone",tone);alert.putExtra("volume",volume);alert.putExtra("vibration",vibration);
        if(Build.VERSION.SDK_INT>=26) context.startForegroundService(alert); else context.startService(alert);
    }

    private static PendingIntent bookingAction(Context context,String bookingId,String action,int requestCode) {
        Intent open=context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        if(open==null) return null;
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("yrel_booking_action",action);
        open.putExtra("yrel_booking_id",bookingId);
        return PendingIntent.getActivity(context,requestCode,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        getSharedPreferences("yrel_partner_alert_settings", MODE_PRIVATE).edit().putBoolean("app_foreground", false).apply();
        if (isOnlineActive()) showBubble(); else removeBubble();
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy(){
        try { unregisterReceiver(screenOffReceiver); } catch (Exception ignored) { }
        removeBubble();
        try { if(alertPlayer!=null){if(alertPlayer.isPlaying())alertPlayer.stop();alertPlayer.release();} } catch(Exception ignored) { }
        alertPlayer=null;
        try { Vibrator v=(Vibrator)getSystemService(VIBRATOR_SERVICE); if(v!=null)v.cancel(); } catch(Exception ignored) { }
        try { if(alertWakeLock!=null && alertWakeLock.isHeld())alertWakeLock.release(); } catch(Exception ignored) { }
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
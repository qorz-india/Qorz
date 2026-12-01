package com.yrel.partner;

import android.app.*;
import android.content.*;
import android.graphics.PixelFormat;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.core.app.NotificationCompat;

public class PartnerOnlineService extends Service {
  public static final String ACTION_START="com.yrel.partner.START_ONLINE";
  public static final String ACTION_STOP="com.yrel.partner.STOP_ONLINE";
  private WindowManager wm; private View bubble; private WindowManager.LayoutParams params;
  private static final String CHANNEL="yrel_partner_status";\n  private android.media.Ringtone alertTone; private final Handler alertHandler=new Handler(Looper.getMainLooper()); private Runnable stopAlert;
  @Override public void onCreate(){ super.onCreate(); createChannel(); }
  private void createChannel(){
    NotificationManager nm=getSystemService(NotificationManager.class);
    if(Build.VERSION.SDK_INT>=26 && nm.getNotificationChannel(CHANNEL)==null){
      NotificationChannel ch=new NotificationChannel(CHANNEL,"YREL Online Status",NotificationManager.IMPORTANCE_LOW);
      ch.setSound(null,null); ch.enableVibration(false); nm.createNotificationChannel(ch);
    }
  }
  @Override public int onStartCommand(Intent intent,int flags,int startId){
    String action=intent==null?ACTION_START:intent.getAction();
    if(ACTION_STOP.equals(action)){ stopBookingAlert(); removeBubble(); stopForeground(true); stopSelf(); return START_NOT_STICKY; }\n    if("BOOKING_ALERT".equals(action)){ startBookingAlert(); return START_STICKY; }
    Intent open=getPackageManager().getLaunchIntentForPackage(getPackageName());
    PendingIntent pi=PendingIntent.getActivity(this,1,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    Notification n=new NotificationCompat.Builder(this,CHANNEL).setSmallIcon(getApplicationInfo().icon)
      .setContentTitle("YREL Partner - Online").setContentText("Ready to receive nearby booking requests")
      .setOngoing(true).setCategory(NotificationCompat.CATEGORY_SERVICE).setContentIntent(pi).build();
    startForeground(7101,n);
    showBubble();
    return START_STICKY;
  }
  private void startBookingAlert(){\n    if(bubble instanceof TextView){ ((TextView)bubble).setBackground(makeCircle(0xffd71920)); bubble.animate().cancel(); bubble.animate().alpha(.25f).setDuration(350).withEndAction(()->{if(bubble!=null)bubble.animate().alpha(1f).setDuration(350).start();}).start(); }\n    try { android.net.Uri uri=android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE); alertTone=android.media.RingtoneManager.getRingtone(this,uri); if(alertTone!=null) alertTone.play(); } catch(Exception ignored){}\n    try { Vibrator v=(Vibrator)getSystemService(VIBRATOR_SERVICE); if(v!=null&&v.hasVibrator()){ if(Build.VERSION.SDK_INT>=26) v.vibrate(VibrationEffect.createWaveform(new long[]{0,500,300,500},0)); else v.vibrate(new long[]{0,500,300,500},0); } } catch(Exception ignored){}\n    if(stopAlert!=null)alertHandler.removeCallbacks(stopAlert);\n    stopAlert=()->stopBookingAlert(); alertHandler.postDelayed(stopAlert,30000);\n  }\n  private void stopBookingAlert(){\n    if(stopAlert!=null){alertHandler.removeCallbacks(stopAlert);stopAlert=null;}\n    try{if(alertTone!=null&&alertTone.isPlaying())alertTone.stop();}catch(Exception ignored){} alertTone=null;\n    try{Vibrator v=(Vibrator)getSystemService(VIBRATOR_SERVICE);if(v!=null)v.cancel();}catch(Exception ignored){}\n    if(bubble instanceof TextView){((TextView)bubble).setBackground(makeCircle(0xfff47716));bubble.setAlpha(1f);}\n  }\n  private void showBubble(){
    if(Build.VERSION.SDK_INT>=23 && !android.provider.Settings.canDrawOverlays(this)) return;
    if(wm!=null && bubble!=null) return;
    wm=(WindowManager)getSystemService(WINDOW_SERVICE);
    TextView v=new TextView(this); v.setText("Y"); v.setTextColor(0xffffffff); v.setTextSize(23); v.setGravity(Gravity.CENTER);
    v.setTypeface(null,1); v.setBackground(makeCircle(0xfff47716)); v.setElevation(12);
    params=new WindowManager.LayoutParams(dp(58),dp(58),Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
    params.gravity=Gravity.TOP|Gravity.START; params.x=dp(14); params.y=dp(220);
    v.setOnTouchListener(new View.OnTouchListener(){
      int sx,sy,ix,iy; long down;
      public boolean onTouch(View view,android.view.MotionEvent e){
        if(e.getAction()==MotionEvent.ACTION_DOWN){sx=(int)e.getRawX();sy=(int)e.getRawY();ix=params.x;iy=params.y;down=System.currentTimeMillis();return true;}
        if(e.getAction()==MotionEvent.ACTION_MOVE){params.x=ix+(int)e.getRawX()-sx;params.y=iy+(int)e.getRawY()-sy;wm.updateViewLayout(v,params);return true;}
        if(e.getAction()==MotionEvent.ACTION_UP){
          if(Math.abs(e.getRawX()-sx)<12 && Math.abs(e.getRawY()-sy)<12){Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());if(launch!=null){launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(launch);}}
          else {int width=getResources().getDisplayMetrics().widthPixels;params.x=params.x+dp(29)<width/2?dp(4):width-dp(62);wm.updateViewLayout(v,params);}
          return true;
        } return true;
      }
    });
    bubble=v; try{wm.addView(bubble,params);}catch(Exception ignored){bubble=null;}
  }
  private android.graphics.drawable.GradientDrawable makeCircle(int color){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setShape(android.graphics.drawable.GradientDrawable.OVAL);d.setColor(color);d.setStroke(dp(2),0xffffffff);return d;}
  private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
  private void removeBubble(){if(wm!=null&&bubble!=null){try{wm.removeView(bubble);}catch(Exception ignored){}}bubble=null;wm=null;}
  public static void showBooking(Context c,String title,String pickup,String drop,String fare,String km){
    String id="yrel-bookings";
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    if(Build.VERSION.SDK_INT>=26 && nm.getNotificationChannel(id)==null){
      NotificationChannel ch=new NotificationChannel(id,"Booking Alerts",NotificationManager.IMPORTANCE_HIGH);
      ch.setDescription("Urgent new YREL trip requests");ch.enableVibration(true);ch.setVibrationPattern(new long[]{0,500,250,500,250,700});
      ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);nm.createNotificationChannel(ch);
    }
    Intent open=c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
    if(open==null)return;
    open.putExtra("yrel_booking_alert",true);
    PendingIntent pi=PendingIntent.getActivity(c,7102,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    Notification n=new NotificationCompat.Builder(c,id).setSmallIcon(c.getApplicationInfo().icon).setContentTitle(title)
      .setContentText("Pickup: "+pickup+" · Drop: "+drop+" · ₹"+fare+" · "+km+" km")
      .setStyle(new NotificationCompat.BigTextStyle().bigText("Pickup: "+pickup+"\nDrop: "+drop+"\nFare: ₹"+fare+"\nDistance: "+km+" km"))
      .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL)
      .setFullScreenIntent(pi,true).setContentIntent(pi).setAutoCancel(true).setTimeoutAfter(30000)
      .setVibrate(new long[]{0,500,250,500,250,700}).build();
    nm.notify((int)(System.currentTimeMillis()%100000),n);\n    if(Build.VERSION.SDK_INT>=26) c.startForegroundService(new Intent(c,PartnerOnlineService.class).setAction("BOOKING_ALERT")); else c.startService(new Intent(c,PartnerOnlineService.class).setAction("BOOKING_ALERT"));
  }
  @Override public void onDestroy(){stopBookingAlert();removeBubble();super.onDestroy();}
  @Override public android.os.IBinder onBind(Intent i){return null;}
}

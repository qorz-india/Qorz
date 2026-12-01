package com.yrel.partner;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.content.ContextCompat;
import com.getcapacitor.*;
import com.getcapacitor.annotation.*;
import org.json.JSONObject;

@CapacitorPlugin(name = "PartnerBackground", permissions = {\n  @Permission(alias = "location", strings = { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }),\n  @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })\n})
public class PartnerBackgroundPlugin extends Plugin {
  @PluginMethod public void status(PluginCall call) {
    JSObject out = new JSObject();
    Context c = getContext();
    out.put("location", ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED);
    out.put("backgroundLocation", Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED);
    out.put("notifications", Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED);
    out.put("batteryUnrestricted", ((PowerManager)c.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(c.getPackageName()));
    out.put("overlay", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c));
    out.put("fullScreenIntent", Build.VERSION.SDK_INT < 34 || c.getSystemService(android.app.NotificationManager.class).canUseFullScreenIntent());
    call.resolve(out);
  }

  @PluginMethod public void requestLocationOnly(PluginCall call) {
    if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
      requestPermissionForAlias("location", call, "locationPermsCallback");
    } else { call.resolve(); }
  }
  @PluginMethod public void requestNotificationsOnly(PluginCall call) {
    if (Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(getContext(),Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
      requestPermissionForAlias("notifications",call,"notificationsOnlyCallback");
    else call.resolve();
  }
  @PermissionCallback private void notificationsOnlyCallback(PluginCall call) { call.resolve(); }
  @PluginMethod public void requestRuntime(PluginCall call) {
    if (Build.VERSION.SDK_INT >= 33) {
      requestPermissionForAlias("notifications", call, "runtimePermsCallback");
    } else {
      requestLocation(call);
    }
  }
  @PermissionCallback private void runtimePermsCallback(PluginCall call) { requestLocation(call); }
  private void requestLocation(PluginCall call) {
    if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
      requestPermissionForAlias("location", call, "locationPermsCallback");
    } else { call.resolve(); }
  }
  @PermissionCallback private void locationPermsCallback(PluginCall call) { call.resolve(); }

  @PluginMethod public void openSetting(PluginCall call) {
    String type=call.getString("type","");
    Intent i;
    Context c=getContext();
    try {
      switch(type) {
        case "battery":
          i=new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:"+c.getPackageName())); break;
        case "overlay":
          i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+c.getPackageName())); break;
        case "fullscreen":
          if (Build.VERSION.SDK_INT>=34) i=new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:"+c.getPackageName()));
          else { call.resolve(); return; } break;
        case "app":
          i=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:"+c.getPackageName())); break;
        case "backgroundLocation":
          i=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:"+c.getPackageName())); break;
        default: call.reject("Unknown permission setting"); return;
      }
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      c.startActivity(i);
      call.resolve();
    } catch(Exception e) { call.reject("Could not open Android settings: "+e.getMessage()); }
  }

  @PluginMethod public void startOnline(PluginCall call) {
    Context c=getContext();
    if (Build.VERSION.SDK_INT>=23 && !Settings.canDrawOverlays(c)) { call.reject("Display over other apps permission is required."); return; }
    Intent i=new Intent(c, PartnerOnlineService.class);
    i.setAction(PartnerOnlineService.ACTION_START);
    ContextCompat.startForegroundService(c,i);
    call.resolve();
  }
  @PluginMethod public void stopOnline(PluginCall call) {
    Intent i=new Intent(getContext(),PartnerOnlineService.class);
    i.setAction(PartnerOnlineService.ACTION_STOP);
    getContext().startService(i);
    call.resolve();
  }
  @PluginMethod public void showBooking(PluginCall call) {
    String title=call.getString("title","New YREL Booking");
    String pickup=call.getString("pickup","Pickup");
    String drop=call.getString("drop","Drop");
    String fare=call.getString("fare","—");
    String km=call.getString("km","—");
    PartnerOnlineService.showBooking(getContext(),title,pickup,drop,fare,km);
    call.resolve();
  }
}

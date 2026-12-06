package com.yrel.partner;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import com.getcapacitor.PluginMethod;

@CapacitorPlugin(name = "PartnerBackground", permissions = {
    @Permission(alias = "location", strings = { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }),
    @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })
})
public class PartnerBackgroundPlugin extends Plugin {
    @PluginMethod public void status(PluginCall call) {
        JSObject out = new JSObject();
        Context c = getContext();
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        out.put("location", ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED);
        out.put("backgroundLocation", Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED);
        out.put("notifications", Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED);
        out.put("batteryUnrestricted", pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        out.put("overlay", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c));
        out.put("fullScreenIntent", Build.VERSION.SDK_INT < 34 || c.getSystemService(android.app.NotificationManager.class).canUseFullScreenIntent());
        call.resolve(out);
    }

    @PluginMethod public void requestLocationOnly(PluginCall call) {
        if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionForAlias("location", call, "locationPermsCallback");
        } else call.resolve();
    }

    @PluginMethod public void requestNotificationsOnly(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(getContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionForAlias("notifications", call, "notificationsOnlyCallback");
        } else call.resolve();
    }

    @PermissionCallback private void notificationsOnlyCallback(PluginCall call) { call.resolve(); }
    @PermissionCallback private void locationPermsCallback(PluginCall call) { call.resolve(); }

    @PluginMethod public void openSetting(PluginCall call) {
        String type = call.getString("type", "");
        Context c = getContext();
        Intent intent;
        try {
            switch (type) {
                case "battery":
                    intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + c.getPackageName())); break;
                case "overlay":
                    intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName())); break;
                case "fullscreen":
                    if (Build.VERSION.SDK_INT >= 34) intent = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + c.getPackageName()));
                    else { call.resolve(); return; }
                    break;
                case "app":
                case "backgroundLocation":
                    intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName())); break;
                default: call.reject("Unknown permission setting"); return;
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(intent);
            call.resolve();
        } catch (Exception e) { call.reject("Could not open Android settings: " + e.getMessage()); }
    }

    @PluginMethod public void startOnline(PluginCall call) {
        Context c = getContext();
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(c)) { call.reject("Display over other apps permission is required."); return; }
        c.getSharedPreferences("yrel_partner_alert_settings", Context.MODE_PRIVATE).edit().putBoolean("online_active", true).putBoolean("app_foreground", true).apply();
        Intent intent = new Intent(c, PartnerOnlineService.class);
        intent.setAction(PartnerOnlineService.ACTION_START);
        ContextCompat.startForegroundService(c, intent);
        call.resolve();
    }

    @PluginMethod public void stopOnline(PluginCall call) {
        getContext().getSharedPreferences("yrel_partner_alert_settings", Context.MODE_PRIVATE).edit().putBoolean("online_active", false).putBoolean("app_foreground", true).apply();
        Intent intent = new Intent(getContext(), PartnerOnlineService.class);
        intent.setAction(PartnerOnlineService.ACTION_STOP);
        getContext().startService(intent);
        call.resolve();
    }

    @PluginMethod public void setCustomBookingTone(PluginCall call) {
        String dataUrl=call.getString("dataUrl");
        if(dataUrl==null || !dataUrl.startsWith("data:audio/") || !dataUrl.contains(",")) {
            call.reject("Choose a valid audio file."); return;
        }
        try {
            byte[] bytes=Base64.decode(dataUrl.substring(dataUrl.indexOf(",")+1),Base64.DEFAULT);
            if(bytes.length==0 || bytes.length>8*1024*1024) { call.reject("Audio file must be smaller than 8 MB."); return; }
            File file=new File(getContext().getFilesDir(),"yrel_booking_tone_custom");
            try(FileOutputStream output=new FileOutputStream(file)){output.write(bytes);output.flush();}
            call.resolve();
        } catch(Exception e) { call.reject("Could not save the selected booking tone.",e); }
    }

    @PluginMethod public void setBookingAlertSettings(PluginCall call) {
        SharedPreferences prefs=getContext().getSharedPreferences("yrel_partner_alert_settings",Context.MODE_PRIVATE);
        prefs.edit()
            .putString("tone",call.getString("tone","yrel_default"))
            .putFloat("volume",call.getDouble("volume",1.0).floatValue())
            .putBoolean("vibration",call.getBoolean("vibration",true))
            .apply();
        call.resolve();
    }

    @PluginMethod public void openDoNotDisturbSettings(PluginCall call) {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                Intent intent=new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(intent);
            }
            call.resolve();
        } catch(Exception e) { call.reject("Could not open Android Do Not Disturb settings.",e); }
    }

    @PluginMethod public void setAppForeground(PluginCall call) {
        boolean isActive = call.getBoolean("isActive", false);
        Context context = getContext();
        context.getSharedPreferences("yrel_partner_alert_settings", Context.MODE_PRIVATE)
            .edit().putBoolean("app_foreground", isActive).apply();
        Intent intent = new Intent(context, PartnerOnlineService.class);
        intent.setAction(PartnerOnlineService.ACTION_APP_VISIBILITY);
        intent.putExtra("app_foreground", isActive);
        try {
            context.startService(intent);
        } catch (Exception e) {
            call.reject("Could not update QORZ floating bubble visibility: " + e.getMessage());
            return;
        }
        call.resolve();
    }

    @PluginMethod public void stopBookingAlert(PluginCall call) {
        Intent intent = new Intent(getContext(), PartnerOnlineService.class);
        intent.setAction(PartnerOnlineService.ACTION_STOP_BOOKING_ALERT);
        getContext().startService(intent);
        call.resolve();
    }

    @PluginMethod public void consumeBookingAction(PluginCall call) {
        Intent intent=getActivity()==null?null:getActivity().getIntent();
        JSObject out=new JSObject();
        if(intent!=null){
            out.put("action",intent.getStringExtra("yrel_booking_action"));
            out.put("bookingId",intent.getStringExtra("yrel_booking_id"));
            intent.removeExtra("yrel_booking_action");
            intent.removeExtra("yrel_booking_id");
        }
        call.resolve(out);
    }

    @PluginMethod public void showBooking(PluginCall call) {
        PartnerOnlineService.showBooking(getContext(), call.getString("bookingId", ""), call.getString("title", "New QORZ Booking"), call.getString("pickup", "Pickup"), call.getString("drop", "Drop"), call.getString("fare", "—"), call.getString("km", "—"), call.getString("tone", "yrel_default"), call.getDouble("volume", 1.0).floatValue(), call.getBoolean("vibration", true));
        call.resolve();
    }
}

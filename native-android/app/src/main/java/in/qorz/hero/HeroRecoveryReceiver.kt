package `in`.qorz.hero

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Restores an explicitly online Hero after device restart or app replacement. */
class HeroRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!context.getSharedPreferences("qorz_partner_state", Context.MODE_PRIVATE).getBoolean("partner_online", false)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w("QORZ_RECOVERY", "Online restore skipped: background location permission is not granted.")
            return
        }

        val hasSession = try {
            val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            val secure = EncryptedSharedPreferences.create(
                context, "qorz_partner_secure_session", key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            secure.getString("access_token", "").orEmpty().isNotBlank() || secure.getString("refresh_token", "").orEmpty().isNotBlank()
        } catch (error: Exception) {
            Log.e("QORZ_RECOVERY", "Could not validate stored Hero session.", error)
            false
        }
        if (!hasSession) return

        try {
            ContextCompat.startForegroundService(
                context, Intent(context, FloatingBubbleService::class.java).setAction(FloatingBubbleService.ACTION_RECOVER)
            )
            Log.i("QORZ_RECOVERY", "Restoring online Hero foreground service after $action.")
        } catch (error: Exception) {
            Log.e("QORZ_RECOVERY", "Android did not allow automatic Hero service restoration.", error)
        }
    }
}

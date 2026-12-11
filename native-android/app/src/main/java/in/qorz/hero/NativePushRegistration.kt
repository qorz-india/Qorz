package `in`.qorz.hero

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object NativePushRegistration {
    private val executor = Executors.newSingleThreadExecutor()

    fun requestToken(context: Context) {
        FirebaseMessaging.getInstance().token.addOnSuccessListener { register(context, it) }
            .addOnFailureListener { Log.e("QORZ-FCM", "Could not obtain Firebase token", it) }
    }

    fun register(context: Context, fcmToken: String) {
        if (fcmToken.isBlank()) return
        executor.execute {
            try {
                val masterKey = androidx.security.crypto.MasterKey.Builder(context)
                    .setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM).build()
                val prefs = androidx.security.crypto.EncryptedSharedPreferences.create(
                    context, "qorz_partner_secure_session", masterKey,
                    androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
                val accessToken = prefs.getString("access_token", "").orEmpty()
                if (accessToken.isBlank()) return@execute
                val connection = (URL("https://hero.qorz.in/api/partner/native-push").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 20000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $accessToken")
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val body = JSONObject().put("action", "register").put("fcm_token", fcmToken)
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        val error = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        Log.e("QORZ-FCM", "Token registration failed ($code): $error")
                    } else Log.i("QORZ-FCM", "Native Hero FCM token registered")
                } finally { connection.disconnect() }
            } catch (e: Exception) {
                Log.e("QORZ-FCM", "Native Hero FCM registration failed", e)
            }
        }
    }
}

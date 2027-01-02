package `in`.qorz.hero

import android.content.Context
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Single-process refresh coordinator shared by MainActivity and FloatingBubbleService.
 * The backend route owns Supabase refresh-token rotation; the app never refreshes
 * the same token directly against Supabase from separate components.
 */
object HeroSessionRefreshCoordinator {
    private val mutex = Mutex()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun refresh(context: Context): String? = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                val appContext = context.applicationContext
                val masterKey = MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                val prefs = EncryptedSharedPreferences.create(
                    appContext,
                    "qorz_partner_secure_session",
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
                val refreshToken = prefs.getString("refresh_token", "").orEmpty()
                if (refreshToken.isBlank()) return@withContext null

                val body = JSONObject().put("refresh_token", refreshToken)
                    .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url("https://hero.qorz.in/api/partner/native-session-refresh")
                    .post(body)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("Cache-Control", "no-store")
                    .build()

                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
                    if (!response.isSuccessful || !json.optBoolean("ok")) {
                        Log.w("QORZ_AUTH", "Central Hero session refresh failed: HTTP ${response.code}")
                        return@withContext null
                    }
                    val session = json.optJSONObject("session") ?: return@withContext null
                    val access = session.optString("access_token")
                    val nextRefresh = session.optString("refresh_token")
                    val userId = session.optString("user_id")
                    if (access.isBlank() || nextRefresh.isBlank() || userId.isBlank()) {
                        Log.e("QORZ_AUTH", "Central refresh returned an incomplete session")
                        return@withContext null
                    }
                    val saved = prefs.edit()
                        .putString("access_token", access)
                        .putString("refresh_token", nextRefresh)
                        .putString("user_id", userId)
                        .putLong("expires_at", session.optLong("expires_at", 0L))
                        .commit()
                    if (!saved) {
                        Log.e("QORZ_AUTH", "Central refresh could not persist the Hero session")
                        return@withContext null
                    }
                    access
                }
            } catch (error: Exception) {
                Log.e("QORZ_AUTH", "Central Hero session refresh failed", error)
                null
            }
        }
    }
    fun userId(context: Context): String = try {
        sessionPrefs(context).getString("user_id", "").orEmpty()
    } catch (error: Exception) {
        Log.e("QORZ_AUTH", "Could not read encrypted Hero user ID", error)
        ""
    }

    /**
     * Realtime may ask for a JWT on initial subscribe and after reconnect.
     * Reuse a still-valid token; rotate only when it is near expiry.
     */
    suspend fun validAccessToken(context: Context): String? {
        val prefs = try { sessionPrefs(context) } catch (error: Exception) {
            Log.e("QORZ_AUTH", "Could not read encrypted Hero session", error)
            return null
        }
        val access = prefs.getString("access_token", "").orEmpty()
        val refresh = prefs.getString("refresh_token", "").orEmpty()
        val expiresAt = prefs.getLong("expires_at", 0L)
        val nowSeconds = System.currentTimeMillis() / 1000L
        if (access.isNotBlank() && expiresAt > nowSeconds + 90L) return access
        if (refresh.isBlank()) return access.takeIf { it.isNotBlank() }
        return refresh(context) ?: access.takeIf { it.isNotBlank() }
    }

    private fun sessionPrefs(context: Context) = EncryptedSharedPreferences.create(
        context.applicationContext,
        "qorz_partner_secure_session",
        MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

}

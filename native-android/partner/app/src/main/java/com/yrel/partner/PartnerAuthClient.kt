package com.yrel.partner

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val YREL_API_BASE = BuildConfig.YREL_API_BASE_URL

data class PartnerSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val phone: String,
    val expiresAt: Long
)

class PartnerAuthClient(context: Context) {
    private val preferences = EncryptedSharedPreferences.create(
        context,
        "yrel_partner_session",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    suspend fun sendOtp(phone: String): String = withContext(Dispatchers.IO) {
        val result = post("/api/partner/whatsapp-otp/send", JSONObject().put("phone", normalize(phone)))
        result.optString("message", "WhatsApp OTP sent.")
    }

    suspend fun verifyOtp(phone: String, otp: String): PartnerSession = withContext(Dispatchers.IO) {
        val result = post(
            "/api/partner/whatsapp-otp/verify",
            JSONObject().put("phone", normalize(phone)).put("otp", otp)
        )
        val session = result.optJSONObject("session")
            ?: throw IllegalStateException("The server did not return a valid login session.")
        val access = session.optString("access_token")
        val refresh = session.optString("refresh_token")
        val userId = result.optString("userId")
        if (access.isBlank() || refresh.isBlank() || userId.isBlank()) {
            throw IllegalStateException("The login session is incomplete. Please try again.")
        }
        val phoneValue = result.optString("phone", normalize(phone))
        val expiresAt = session.optLong("expires_at", System.currentTimeMillis() / 1000 + 3600)
        val saved = PartnerSession(access, refresh, userId, phoneValue, expiresAt)
        saveSession(saved)
        saved
    }

    fun restoreSession(): PartnerSession? {
        val access = preferences.getString("access_token", null) ?: return null
        val refresh = preferences.getString("refresh_token", null) ?: return null
        val userId = preferences.getString("user_id", null) ?: return null
        val phone = preferences.getString("phone", "") ?: ""
        val expiresAt = preferences.getLong("expires_at", 0L)
        return PartnerSession(access, refresh, userId, phone, expiresAt)
    }

    suspend fun refreshIfNeeded(session: PartnerSession): PartnerSession = withContext(Dispatchers.IO) {
        if (session.expiresAt > System.currentTimeMillis() / 1000 + 120) return@withContext session
        val result = post("/api/native/session/refresh", JSONObject().put("refresh_token", session.refreshToken))
        val renewed = result.optJSONObject("session")
            ?: throw IllegalStateException("Your YREL session expired. Please sign in again.")
        val access = renewed.optString("access_token")
        val refresh = renewed.optString("refresh_token")
        if (access.isBlank() || refresh.isBlank()) throw IllegalStateException("Could not refresh your YREL session.")
        val updated = PartnerSession(
            access, refresh, result.optString("userId", session.userId),
            renewed.optString("phone", session.phone),
            renewed.optLong("expires_at", System.currentTimeMillis() / 1000 + 3600)
        )
        saveSession(updated)
        updated
    }

    private fun saveSession(session: PartnerSession) {
        preferences.edit()
            .putString("access_token", session.accessToken)
            .putString("refresh_token", session.refreshToken)
            .putString("user_id", session.userId)
            .putString("phone", session.phone)
            .putLong("expires_at", session.expiresAt)
            .apply()
    }

    fun signOut() {
        preferences.edit().clear().apply()
    }

    private fun normalize(value: String): String {
        val digits = value.filter { it.isDigit() }.let {
            if (it.length == 12 && it.startsWith("91")) it.substring(2) else it
        }
        require(digits.matches(Regex("[6-9][0-9]{9}"))) {
            "Enter a valid 10-digit Indian mobile number."
        }
        return digits
    }

    private fun post(path: String, body: JSONObject): JSONObject {
        val connection = (URL(YREL_API_BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = if (payload.isBlank()) JSONObject() else JSONObject(payload)
            if (status !in 200..299) {
                throw IllegalStateException(json.optString("error").ifBlank { "YREL server error ($status). Please try again." })
            }
            return json
        } finally {
            connection.disconnect()
        }
    }
}

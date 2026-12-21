package `in`.qorz.customer

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.msg91.sendotp.OTPWidget
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class MainActivity : FlutterActivity() {\n    companion object { private const val SMS_CONSENT_REQUEST = 701 }
    private val channelName = "in.qorz.customer/auth"
    private var channel: MethodChannel? = null
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS).callTimeout(100, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val smsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
            val status = intent.extras?.get(SmsRetriever.EXTRA_STATUS) as? Status
            if (status?.statusCode == CommonStatusCodes.SUCCESS) {
                @Suppress("DEPRECATION")
                val consentIntent = intent.extras?.getParcelable<Intent>(SmsRetriever.EXTRA_CONSENT_INTENT)
                consentIntent?.let { startActivityForResult(it, SMS_CONSENT_REQUEST) }
            }
        }
    }
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName)
        channel?.setMethodCallHandler { call, result ->
            when (call.method) {
                "startSmsConsent" -> SmsRetriever.getClient(this).startSmsUserConsent(null)
                    .addOnSuccessListener { result.success(true) }
                    .addOnFailureListener { result.error("SMS_CONSENT", it.message, null) }
                "sendOtp" -> Thread {
                    try {
                        val phone = call.argument<String>("phone").orEmpty()
                        val config = postQorz("/api/auth/msg91/widget-config", JSONObject())
                        if (config.first !in 200..299) throw IllegalStateException(config.second.optString("error", "MSG91 configuration failed"))
                        val widgetId = config.second.optString("widgetId")
                        val tokenAuth = config.second.optString("tokenAuth")
                        if (widgetId.isBlank() || tokenAuth.isBlank()) throw IllegalStateException("MSG91 OTP Widget is not configured.")
                        val response = JSONObject(OTPWidget.sendOTP(widgetId, tokenAuth, "91$phone").toString())
                        val reqId = response.optString("message").ifBlank { response.optString("reqId") }.ifBlank { response.optString("request_id") }
                        if (response.optString("type") == "error" || reqId.isBlank()) throw IllegalStateException(response.optString("message", "MSG91 could not send SMS."))
                        runOnUiThread { result.success(mapOf("ok" to true, "reqId" to reqId)) }
                    } catch (e: Exception) {
                        runOnUiThread { result.success(mapOf("ok" to false, "message" to (e.message ?: "SMS OTP send failed"))) }
                    }
                }.start()
                "verifyOtp" -> Thread {
                    try {
                        val phone = call.argument<String>("phone").orEmpty()
                        val reqId = call.argument<String>("reqId").orEmpty()
                        val otp = call.argument<String>("otp").orEmpty()
                        val config = postQorz("/api/auth/msg91/widget-config", JSONObject())
                        if (config.first !in 200..299) throw IllegalStateException(config.second.optString("error", "MSG91 configuration failed"))
                        val widgetId = config.second.optString("widgetId")
                        val tokenAuth = config.second.optString("tokenAuth")
                        val verified = JSONObject(OTPWidget.verifyOTP(widgetId, tokenAuth, reqId, otp).toString())
                        val jwt = listOf("access-token", "accessToken", "token", "message").map { verified.optString(it) }
                            .firstOrNull { token -> token.length in 20..4096 && token.split(".").size == 3 }.orEmpty()
                        if (!verified.optString("type").equals("success", true) || jwt.isBlank()) throw IllegalStateException("MSG91 did not return a valid verification token.")
                        val normalizedPhone = phone.filter(Char::isDigit).takeLast(10)
                        if (!normalizedPhone.matches(Regex("^[6-9][0-9]{9}$"))) throw IllegalStateException("Invalid mobile number.")
                        val auth = postQorz("/api/auth/msg91/verify", JSONObject().put("phone", normalizedPhone).put("accessToken", jwt))
                        if (auth.first !in 200..299) throw IllegalStateException(auth.second.optString("error", auth.second.optString("message", "QORZ login failed.")))
                        val session = auth.second.optJSONObject("session")
                        val access = session?.optString("access_token").orEmpty()
                        val refresh = session?.optString("refresh_token").orEmpty()
                        val userId = auth.second.optString("userId")
                        if (access.isBlank() || refresh.isBlank() || userId.isBlank()) throw IllegalStateException("QORZ session response is incomplete.")
                        runOnUiThread { result.success(mapOf("ok" to true, "accessToken" to access, "refreshToken" to refresh, "userId" to userId)) }
                    } catch (e: Exception) {
                        runOnUiThread { result.success(mapOf("ok" to false, "message" to (e.message ?: "OTP verification failed"))) }
                    }
                }.start()
                else -> result.notImplemented()
            }
        }
    }
    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SMS_CONSENT_REQUEST && resultCode == Activity.RESULT_OK) {
            val sms = data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE).orEmpty()
            Regex("(?<!\\\\d)\\\\d{4}(?!\\\\d)").find(sms)?.value?.let { code ->
                channel?.invokeMethod("otpReceived", code)
            }
        }
    }
    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this, smsReceiver, IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION), ContextCompat.RECEIVER_EXPORTED)
    }
    override fun onStop() { runCatching { unregisterReceiver(smsReceiver) }; super.onStop() }
    private fun postQorz(path: String, body: JSONObject): Pair<Int, JSONObject> {
        val request = Request.Builder().url("https://qorz.in$path")
            .post(body.toString().toRequestBody(jsonType)).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val parsed = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
            return response.code to parsed
        }
    }
}

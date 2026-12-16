package `in`.qorz.customer
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status

import android.os.Bundle
import android.location.Geocoder
import java.util.Locale
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import com.msg91.sendotp.OTPWidget
import java.util.concurrent.TimeUnit
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.CarRental
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val QorzOrange = Color(0xFFFF6B00)
private val QorzInk = Color(0xFF252525)
private val QorzCream = Color(0xFFFFF8F0)
private val QorzMuted = Color(0xFF5A5A5A)
private val QorzLine = Color(0xFFF1E2D5)
private val QorzScreenGradient = Brush.verticalGradient(colorStops = arrayOf(0.0f to Color(0xFFFFFFFF), 0.48f to Color(0xFFFFF3C9), 1.0f to Color(0xFFFFE0E0)))

private fun customerDisplayAmount(value: Any?): String {
    val amount = value?.toString()?.toDoubleOrNull() ?: return "—"
    if (!amount.isFinite()) return "—"
    return kotlin.math.floor(amount + 0.5).toLong().toString()
}

private const val CUSTOMER_API = "https://qorz.in"
private val customerHttp = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()
// Keep OTP auth requests separate: the website fetch has no 25-second read deadline,
// and the verify route may need longer while it resolves/creates the Supabase user.
private val customerAuthHttp = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(90, TimeUnit.SECONDS)
    .callTimeout(100, TimeUnit.SECONDS)
    .build()
private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
data class CustomerApiResult(val ok: Boolean, val body: JSONObject, val message: String)

class CustomerMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw behind system bars, but keep all interactive app UI inside the safe device area.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        setContent { CustomerApp() }
    }
    private fun securePrefs() = EncryptedSharedPreferences.create(
        this, "qorz_customer_secure_session",
        MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    fun hasCustomerSession(): Boolean = try { securePrefs().getString("access_token", "").orEmpty().isNotBlank() }
        catch (e: Exception) { Log.e("QORZ_CUSTOMER_AUTH", "Unable to read secure session", e); false }
    fun saveCustomerSession(access: String, refresh: String, userId: String): Boolean = try {
        securePrefs().edit().putString("access_token", access).putString("refresh_token", refresh).putString("user_id", userId).commit()
    } catch (e: Exception) { Log.e("QORZ_CUSTOMER_AUTH", "Unable to save secure session", e); false }
    fun customerAccessToken(): String = try { securePrefs().getString("access_token", "").orEmpty() } catch (_: Exception) { "" }
    fun customerUserId(): String = try { securePrefs().getString("user_id", "").orEmpty() } catch (_: Exception) { "" }
    fun clearCustomerSession() { try { securePrefs().edit().clear().commit() } catch (_: Exception) {} }
    suspend fun customerGet(path: String): CustomerApiResult = customerRequest(path, null, "GET")
    suspend fun customerPost(path: String, payload: JSONObject): CustomerApiResult = customerRequest(path, payload, "POST")
    suspend fun customerPatch(path: String, payload: JSONObject): CustomerApiResult = customerRequest(path, payload, "PATCH")
    suspend fun dispatchCustomerBooking(bookingId: String): CustomerApiResult = withContext(Dispatchers.IO) {
        try {
            val token = customerAccessToken()
            if (token.isBlank()) return@withContext CustomerApiResult(false, JSONObject(), "Please sign in again before starting a booking search.")
            val request = Request.Builder()
                .url("https://hero.qorz.in/ws/dispatch")
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(JSONObject().put("booking_id", bookingId).toString().toRequestBody(jsonMediaType))
                .build()
            customerHttp.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val body = try { if (raw.trimStart().startsWith("{")) JSONObject(raw) else JSONObject() } catch (_: Exception) { JSONObject() }
                CustomerApiResult(response.isSuccessful, body, body.optString("error").ifBlank { body.optString("message") })
            }
        } catch (e: Exception) {
            Log.e("QORZ_CUSTOMER_DISPATCH", "Live Hero dispatch failed", e)
            CustomerApiResult(false, JSONObject(), e.message ?: "Live Hero connection could not be reached.")
        }
    }

    suspend fun cancelCustomerBookingDispatch(bookingId: String): CustomerApiResult = withContext(Dispatchers.IO) {
        try {
            val token = customerAccessToken()
            if (token.isBlank()) return@withContext CustomerApiResult(false, JSONObject(), "Please sign in again.")
            val request = Request.Builder()
                .url("https://hero.qorz.in/ws/cancel")
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .post(JSONObject().put("booking_id", bookingId).toString().toRequestBody(jsonMediaType))
                .build()
            customerHttp.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val body = try { if (raw.trimStart().startsWith("{")) JSONObject(raw) else JSONObject() } catch (_: Exception) { JSONObject() }
                CustomerApiResult(response.isSuccessful, body, body.optString("error").ifBlank { body.optString("message") })
            }
        } catch (e: Exception) {
            Log.e("QORZ_CUSTOMER_DISPATCH", "Hero cancellation signal failed", e)
            CustomerApiResult(false, JSONObject(), e.message ?: "Could not notify Hero about cancellation.")
        }
    }
    private suspend fun customerRequest(path: String, payload: JSONObject?, method: String): CustomerApiResult = withContext(Dispatchers.IO) {
        try {
            // Supabase URL and publishable key are public client configuration.
            // User data access remains protected by the signed-in Supabase session and RLS.
            val base = BuildConfig.SUPABASE_URL.trimEnd('/')
            val anon = BuildConfig.SUPABASE_PUBLISHABLE_KEY
            if (base.isBlank() || anon.isBlank()) return@withContext CustomerApiResult(false, JSONObject(), "Customer data configuration unavailable.")
            val builder = Request.Builder().url(base + path).header("apikey", anon).header("Authorization", "Bearer " + customerAccessToken()).header("Accept", "application/json").header("Prefer", "return=representation")
            when (method) {
                "POST" -> builder.post((payload ?: JSONObject()).toString().toRequestBody(jsonMediaType))
                "PATCH" -> builder.patch((payload ?: JSONObject()).toString().toRequestBody(jsonMediaType))
                else -> builder.get()
            }
            customerHttp.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val body = try {
                    when {
                        raw.isBlank() -> JSONObject()
                        raw.trimStart().startsWith("[") -> JSONObject().put("rows", org.json.JSONArray(raw))
                        raw.trimStart().startsWith("{") -> JSONObject(raw)
                        else -> JSONObject().put("message", "QORZ server returned an unexpected response (HTTP " + response.code + ").")
                    }
                } catch (_: Exception) { JSONObject().put("message", "Unable to read the QORZ server response.") }
                CustomerApiResult(response.isSuccessful, body, body.optString("message").ifBlank { body.optString("error").ifBlank { body.optString("details") } })
            }
        } catch (e: Exception) {
            Log.e("QORZ_CUSTOMER_DATA", "Supabase request failed: $path", e)
            CustomerApiResult(false, JSONObject(), e.message ?: "Unable to connect to QORZ data.")
        }
    }
    suspend fun sendCustomerWhatsAppOtp(phone: String): CustomerApiResult =
        customerAuthPost("/api/auth/whatsapp-verification/send", JSONObject().put("phone", phone))
    suspend fun sendCustomerSmsOtp(phone: String): CustomerApiResult = withContext(Dispatchers.IO) {
        try {
            val config = customerAuthPost("/api/auth/msg91/widget-config", JSONObject())
            if (!config.ok) return@withContext config
            val widgetId = config.body.optString("widgetId")
            val tokenAuth = config.body.optString("tokenAuth")
            if (widgetId.isBlank() || tokenAuth.isBlank()) {
                return@withContext CustomerApiResult(false, JSONObject(), "MSG91 OTP Widget is not configured on QORZ server.")
            }
            val result = OTPWidget.sendOTP(widgetId, tokenAuth, "91$phone")
            val raw = result.toString()
            val parsed = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("message", raw) }
            val reqId = parsed.optString("message").ifBlank { parsed.optString("reqId") }.ifBlank { parsed.optString("request_id") }
            if (parsed.optString("type") == "error" || reqId.isBlank()) {
                CustomerApiResult(false, parsed, parsed.optString("message").ifBlank { "MSG91 could not send the SMS OTP." })
            } else CustomerApiResult(true, JSONObject().put("reqId", reqId), "SMS OTP sent.")
        } catch (e: Exception) {
            Log.e("QORZ_CUSTOMER_AUTH", "MSG91 Widget sendOTP failed", e)
            CustomerApiResult(false, JSONObject(), e.message ?: "Unable to send SMS OTP.")
        }
    }
    suspend fun verifyCustomerSmsOtp(phone: String, reqId: String, otp: String): CustomerApiResult = withContext(Dispatchers.IO) {
        try {
            val config = customerAuthPost("/api/auth/msg91/widget-config", JSONObject())
            if (!config.ok) return@withContext config
            val widgetId = config.body.optString("widgetId")
            val tokenAuth = config.body.optString("tokenAuth")
            val result = OTPWidget.verifyOTP(widgetId, tokenAuth, reqId, otp)
            val raw = result.toString()
            val parsed = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("message", raw) }
            // MSG91 OTP Widget Verify OTP returns a JWT access token in the
            // successful response message. Do not mistake a status message or reqId
            // for that token; the backend validates this JWT with verifyAccessToken.
            val responseType = parsed.optString("type")
            val accessToken = listOf(
                parsed.optString("access-token"),
                parsed.optString("accessToken"),
                parsed.optString("token"),
                parsed.optString("message")
            ).firstOrNull { candidate ->
                val parts = candidate.split(".")
                candidate.length in 20..4096 &&
                    parts.size == 3 &&
                    parts.all { it.isNotBlank() }
            }.orEmpty()
            if (!responseType.equals("success", ignoreCase = true) || accessToken.isBlank()) {
                Log.w(
                    "QORZ_CUSTOMER_AUTH",
                    "MSG91 verifyOTP rejected: type=" + responseType +
                        ", keys=" + parsed.keys().asSequence().toList() +
                        ", messageLength=" + parsed.optString("message").length +
                        ", jwtShapeValid=" + accessToken.isNotBlank()
                )
                return@withContext CustomerApiResult(
                    false,
                    JSONObject(),
                    "MSG91 did not return a valid access token. Please retry SMS OTP."
                )
            }
            val normalizedPhone = phone.filter(Char::isDigit).takeLast(10)
            if (!normalizedPhone.matches(Regex("^[6-9][0-9]{9}$"))) {
                return@withContext CustomerApiResult(false, JSONObject(), "Please check the 10-digit mobile number and try again.")
            }
            customerAuthPost(
                "/api/auth/msg91/verify",
                JSONObject().put("phone", normalizedPhone).put("accessToken", accessToken)
            )
        } catch (e: Exception) {
            Log.e("QORZ_CUSTOMER_AUTH", "MSG91 Widget verifyOTP failed", e)
            CustomerApiResult(false, JSONObject(), e.message ?: "Unable to verify SMS OTP.")
        }
    }
    suspend fun verifyCustomerWhatsAppOtp(phone: String, otp: String): CustomerApiResult =
        customerAuthPost("/api/auth/whatsapp-verification/verify", JSONObject().put("phone", phone).put("otp", otp))
    private suspend fun customerAuthPost(path: String, payload: JSONObject): CustomerApiResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$CUSTOMER_API$path")
                .post(payload.toString().toRequestBody(jsonMediaType)).header("Accept", "application/json").build()
            customerAuthHttp.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val body = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("error", "QORZ server returned an invalid response (HTTP " + response.code + ").") }
                CustomerApiResult(response.isSuccessful, body, body.optString("error").ifBlank { body.optString("message") })
            }
        } catch (e: Exception) {
            Log.e("QORZ_CUSTOMER_AUTH", "Customer auth request failed: $path", e)
            CustomerApiResult(false, JSONObject(), e.message ?: "Network error. Please try again.")
        }
    }
}

@Composable
private fun CustomerApp() {
    var showSplash by remember { mutableStateOf(true) }
    val activity = LocalContext.current as CustomerMainActivity
    var authenticated by remember { mutableStateOf(activity.hasCustomerSession()) }

    LaunchedEffect(Unit) {
        delay(2400)
        showSplash = false
    }

    MaterialTheme(colorScheme = lightColorScheme(
        primary = QorzOrange,
        onPrimary = Color.White,
        background = QorzCream,
        surface = Color.White,
        onSurface = QorzInk
    )) {
        Box(Modifier.fillMaxSize().background(QorzScreenGradient)) {
            when {
                showSplash -> CustomerSplashScreen()
                !authenticated -> CustomerLoginScreen(activity, onLoginSuccess = { authenticated = true })
                else -> CustomerMainContent(activity, onLogout = { authenticated = false })
            }
        }
    }
}

@Composable
private fun CustomerBrandLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id = R.drawable.qorz_main_logo_vertical_new),
        contentDescription = "QORZ Customer",
        modifier = modifier
    )
}

@Composable
private fun CustomerSplashScreen() {
    val logoScale = remember { Animatable(0.78f) }
    LaunchedEffect(Unit) { logoScale.animateTo(1f, animationSpec = tween(560)) }
    Box(
        modifier = Modifier.fillMaxSize().background(QorzScreenGradient).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        CustomerBrandLogo(Modifier.width(190.dp).height(150.dp).scale(logoScale.value))
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(modifier = Modifier.size(23.dp), color = QorzOrange, strokeWidth = 2.2.dp)
            Spacer(Modifier.height(10.dp))
            Text(
                "GETTING THINGS READY",
                color = QorzMuted,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp
            )
        }
    }
}


@Composable
private fun rememberSmsOtpConsent(onOtpReceived: (String) -> Unit): () -> Unit {
    val activity = LocalContext.current as ComponentActivity
    val latestOnOtpReceived by rememberUpdatedState(onOtpReceived)
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val sms = result.data?.getStringExtra(com.google.android.gms.auth.api.phone.SmsRetriever.EXTRA_SMS_MESSAGE).orEmpty()
            Regex("(?<!\\d)\\d{6}(?!\\d)").find(sms)?.value?.let(latestOnOtpReceived)
        }
    }
    DisposableEffect(activity) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
                if (intent.action != com.google.android.gms.auth.api.phone.SmsRetriever.SMS_RETRIEVED_ACTION) return
                val extras = intent.extras ?: return
                val status = extras.get(com.google.android.gms.auth.api.phone.SmsRetriever.EXTRA_STATUS) as? com.google.android.gms.common.api.Status
                if (status?.statusCode == com.google.android.gms.auth.api.phone.CommonStatusCodes.SUCCESS) {
                    @Suppress("DEPRECATION")
                    val consentIntent = extras.getParcelable<android.content.Intent>(
                        com.google.android.gms.auth.api.phone.SmsRetriever.EXTRA_CONSENT_INTENT
                    )
                    consentIntent?.let {
                        consentLauncher.launch(
                            androidx.activity.result.IntentSenderRequest.Builder(it.intentSender).build()
                        )
                    }
                }
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            activity, receiver,
            android.content.IntentFilter(com.google.android.gms.auth.api.phone.SmsRetriever.SMS_RETRIEVED_ACTION),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED
        )
        onDispose { runCatching { activity.unregisterReceiver(receiver) } }
    }
    return {
        com.google.android.gms.auth.api.phone.SmsRetriever.getClient(activity)
            .startSmsUserConsent(null)
    }
}

@Composable
private fun CustomerLoginScreen(activity: CustomerMainActivity, onLoginSuccess: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var otpVisible by remember { mutableStateOf(false) }
    var otp by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var autoVerifyAttempted by remember { mutableStateOf(false) }
    var otpChannel by remember { mutableStateOf("sms") }
    var msg91ReqId by remember { mutableStateOf("") }
    var resendSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(resendSeconds) { if (resendSeconds > 0) { delay(1000); resendSeconds -= 1 } }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val startSmsConsent = rememberSmsOtpConsent { code -> otp = code }

    LaunchedEffect(otpVisible) { if (otpVisible) { delay(180); focusRequester.requestFocus(); keyboard?.show() } }

    fun sendOtp() {
        if (busy || phone.length != 10) return
        startSmsConsent()
        scope.launch {
            busy = true; message = ""
            val result = activity.sendCustomerSmsOtp(phone)
            busy = false
            if (result.ok) {
                msg91ReqId = result.body.optString("reqId")
                otpChannel = "sms"
                otp = ""; otpVisible = true; resendSeconds = 60
                message = "SMS OTP sent. Enter the 6-digit code."
            } else message = result.message.ifBlank { "Could not send SMS OTP. Please try again." }
        }
    }
    fun verifyOtp() {
        if (busy || otp.length != 6 || autoVerifyAttempted) return
        autoVerifyAttempted = true
        scope.launch {
            busy = true; message = ""
            val result = activity.verifyCustomerSmsOtp(phone, msg91ReqId, otp)
            busy = false
            if (result.ok) {
                val session = result.body.optJSONObject("session")
                val access = session?.optString("access_token").orEmpty()
                val refresh = session?.optString("refresh_token").orEmpty()
                val userId = result.body.optString("userId")
                if (access.isBlank() || refresh.isBlank() || userId.isBlank()) message = "Verified, but customer session was incomplete. Please retry."
                else if (activity.saveCustomerSession(access, refresh, userId)) { keyboard?.hide(); onLoginSuccess() }
                else message = "Could not securely save your session. Please try again."
            } else message = result.message.ifBlank { "OTP verification failed. Please try again." }
        }
    }
    LaunchedEffect(otp, otpVisible, busy) {
        if (otp.length < 6) autoVerifyAttempted = false
        if (otpVisible && otp.length == 6 && !busy && !autoVerifyAttempted) verifyOtp()
    }

    Box(
        Modifier.fillMaxSize().background(QorzScreenGradient).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 22.dp)
    ) {
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CustomerBrandLogo(Modifier.width(116.dp).height(82.dp))
            Spacer(Modifier.height(4.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, QorzLine),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Customer Login", fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                    Text("Book your ride with QORZ", fontSize = 13.sp, color = QorzMuted, textAlign = TextAlign.Center)
                    Text("Mobile number", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFFEFC)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("+91", Modifier.padding(start = 14.dp, end = 10.dp), color = QorzInk, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.width(1.dp).height(24.dp).background(QorzLine))
                        BasicTextField(
                            value = phone,
                            onValueChange = { phone = it.filter(Char::isDigit).take(10); otpVisible = false; otp = ""; message = "" },
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            textStyle = androidx.compose.ui.text.TextStyle(color = QorzInk, fontSize = 15.sp),
                            decorationBox = { inner ->
                                if (phone.isEmpty()) Text("10-digit mobile number", color = QorzMuted, fontSize = 14.sp)
                                inner()
                            }
                        )
                    }
                    AnimatedVisibility(otpVisible) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Enter the 6-digit OTP", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                            OutlinedTextField(
                                value = otp,
                                onValueChange = { otp = it.filter(Char::isDigit).take(6); if (it.filter(Char::isDigit).length < 6) autoVerifyAttempted = false },
                                modifier = Modifier.fillMaxWidth().height(66.dp).focusRequester(focusRequester),
                                singleLine = true,
                                placeholder = { Text("•  •  •  •  •  •", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = QorzInk, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                                    letterSpacing = 7.sp, textAlign = TextAlign.Center
                                ),
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = QorzOrange, unfocusedBorderColor = QorzLine, cursorColor = QorzOrange
                                )
                            )
                        }
                    }
                    Button(
                        onClick = { if (!otpVisible) sendOtp() else verifyOtp() },
                        enabled = !busy && if (otpVisible) otp.length == 6 else phone.length == 10,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(46.dp),
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = QorzOrange)
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        else Text(if (otpVisible) "VERIFY & CONTINUE" else "SEND SMS OTP", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .5.sp)
                    }
                    if (message.isNotBlank()) {
                        Text(
                            text = message,
                            color = if (message.contains("sent", ignoreCase = true)) Color(0xFF287A43) else Color(0xFFB23A32),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (otpVisible) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                if (!busy) {
                                    otpVisible = false
                                    otp = ""
                                    resendSeconds = 0
                                    message = ""
                                }
                            }) { Text("Change Number", color = QorzOrange, fontWeight = FontWeight.Bold) }
                            TextButton(onClick = { if (!busy && resendSeconds == 0) sendOtp() }, enabled = !busy && resendSeconds == 0) {
                                Text(if (resendSeconds > 0) "Resend in ${resendSeconds}s" else "Resend OTP", color = if (resendSeconds > 0) QorzMuted else QorzOrange, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (!otpVisible) {
                        Text(
                            "You will receive a one-time password on your mobile number.",
                            color = QorzMuted, fontSize = 11.sp, textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        Text(
            "© 2026 QORZ Technologies     Version 1.0",
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            color = QorzMuted, fontSize = 11.sp, textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CustomerMainContent(activity: CustomerMainActivity, onLogout: () -> Unit) {
    var page by remember { mutableStateOf("Home") }
    var service by remember { mutableStateOf("City Local") }
    var vehicle by remember { mutableStateOf("Sedan") }
    var pickup by remember { mutableStateOf("") }
    var pickupExpanded by remember { mutableStateOf(true) }
    var dropExpanded by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuSection by remember { mutableStateOf("Menu") }
    var drop by remember { mutableStateOf("") }
    var pickupLat by remember { mutableStateOf<Double?>(null) }
    var pickupLng by remember { mutableStateOf<Double?>(null) }
    var pickupCity by remember { mutableStateOf("") }
    var pickupState by remember { mutableStateOf("") }
    var dropLat by remember { mutableStateOf<Double?>(null) }
    var dropLng by remember { mutableStateOf<Double?>(null) }
    var dropCity by remember { mutableStateOf("") }
    var dropState by remember { mutableStateOf("") }
    var bookings by remember { mutableStateOf(listOf<JSONObject>()) }
    var customer by remember { mutableStateOf<JSONObject?>(null) }
    var profileEditOpen by remember { mutableStateOf(false) }
    var profilePhoneDraft by remember { mutableStateOf("") }
    var profileEmailDraft by remember { mutableStateOf("") }
    var profileGenderDraft by remember { mutableStateOf("") }
    var profileDobDraft by remember { mutableStateOf("") }
    var genderMenuOpen by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var selectedBooking by remember { mutableStateOf<JSONObject?>(null) }
    var bookingPopupMinimized by remember { mutableStateOf(false) }
    var instantSearchBookingId by remember { mutableStateOf("") }
    var instantSearchStartedAt by remember { mutableLongStateOf(0L) }
    var instantSearchElapsed by remember { mutableIntStateOf(0) }
    var instantSearchExpired by remember { mutableStateOf(false) }
    var tripOtp by remember { mutableStateOf("") }
    var invoiceBooking by remember { mutableStateOf<JSONObject?>(null) }
    var date by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var savedPlaces by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var savedMenuOpen by remember { mutableStateOf(false) }
    var homeService by remember { mutableStateOf("Book a Cab") }
    var rentalMode by remember { mutableStateOf("Point-to-Point Service") }
    var seatCount by remember { mutableIntStateOf(1) }
    var seatTrips by remember { mutableStateOf(listOf<JSONObject>()) }
    var seatSearchDone by remember { mutableStateOf(false) }
    var seatSearching by remember { mutableStateOf(false) }
    var selectedSeatTrip by remember { mutableStateOf<JSONObject?>(null) }
    var selectedSeatPickupStop by remember { mutableStateOf<JSONObject?>(null) }
    var selectedSeatDropoffStop by remember { mutableStateOf<JSONObject?>(null) }
    var homeSchedule by remember { mutableStateOf("Instant") }
    var homeAc by remember { mutableStateOf("Non-AC") }
    var pickupSuggestions by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var dropSuggestions by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var pickupSearching by remember { mutableStateOf(false) }
    var dropSearching by remember { mutableStateOf(false) }
    var activeLocationField by remember { mutableStateOf("") }
    var searchCenterLat by remember { mutableStateOf<Double?>(null) }
    var searchCenterLng by remember { mutableStateOf<Double?>(null) }
    var pinDialogOpen by remember { mutableStateOf(false) }
    var pinTarget by remember { mutableStateOf("pickup") }
    var pinLabel by remember { mutableStateOf("") }
    var pinLat by remember { mutableDoubleStateOf(12.9716) }
    var pinLng by remember { mutableDoubleStateOf(77.5946) }
    var pinSuggestions by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var routeKm by remember { mutableStateOf<Double?>(null) }
    var routeEta by remember { mutableStateOf<Int?>(null) }
    var routeGeometry by remember { mutableStateOf<List<Pair<Double, Double>>>(emptyList()) }
    var selectedPackage by remember { mutableIntStateOf(0) }
    var driverVehicle by remember { mutableStateOf("Sedan") }
    var driverGear by remember { mutableStateOf("Manual") }
    var driverTripType by remember { mutableStateOf("Round trip") }
    var driverHours by remember { mutableIntStateOf(2) }
    var bookingDays by remember { mutableIntStateOf(1) }
    var bookingBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val invoiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val booking=invoiceBooking
        if(uri!=null && booking!=null) scope.launch(Dispatchers.IO) {
            runCatching {
                val pdf=android.graphics.pdf.PdfDocument()
                val page=pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,1).create())
                val paint=android.graphics.Paint().apply{color=android.graphics.Color.rgb(35,35,35);textSize=15f;isAntiAlias=true}
                val title=android.graphics.Paint(paint).apply{typeface=android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);textSize=24f;color=android.graphics.Color.rgb(220,100,25)}
                var y=64f
                page.canvas.drawText("QORZ TRIP INVOICE",48f,y,title);y+=42f
                val details=booking.optJSONObject("booking_details")?:JSONObject()
                val rows=listOf(
                    "Booking ID: "+booking.optString("booking_code"),
                    "Date: "+booking.optString("created_at").replace("T"," ").take(16),
                    "Customer: "+(customer?.optString("full_name")?:"QORZ Customer"),
                    "Pickup: "+booking.optString("pickup"),
                    "Drop: "+booking.optString("dropoff"),
                    "Hero: "+details.optString("driver_name","—"),
                    "Vehicle: "+details.optString("vehicle_number",booking.optString("vehicle_type")),
                    "Distance travelled: "+listOf("actual_distance_km","trip_distance_km").firstNotNullOfOrNull{details.opt(it)?.toString()}?.plus(" km").orEmpty().ifBlank{"Not recorded"},
                    "Trip started: "+details.optString("trip_started_at","Not recorded"),
                    "Trip completed: "+details.optString("trip_completed_at","Not recorded"),
                    "Estimated fare: Rs. "+customerDisplayAmount(booking.opt("estimated_fare")),
                    "Final amount: Rs. "+customerDisplayAmount(booking.opt("payment_amount")?.takeUnless{it==JSONObject.NULL} ?: booking.opt("final_fare")),
                    "Payment status: "+booking.optString("payment_status","pending")
                )
                rows.forEach{line->
                    val safe=line.replace(Regex("[^\\x20-\\x7E]")," ")
                    val chunks=safe.chunked(72)
                    chunks.forEach{page.canvas.drawText(it,48f,y,paint);y+=25f}
                    y+=5f
                }
                y+=20f
                paint.textSize=10f;paint.color=android.graphics.Color.GRAY
                page.canvas.drawText("Generated by QORZ Customer App. This document reflects trip data available in the booking record.",48f,y,paint)
                pdf.finishPage(page)
                activity.contentResolver.openOutputStream(uri)?.use{pdf.writeTo(it)}?:error("Could not open the selected PDF destination.")
                pdf.close()
            }.onFailure{Log.e("QORZ_INVOICE","Invoice PDF generation failed",it)}
        }
    }
    val userId = activity.customerUserId()
    val locationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        if (permissions.values.any { it }) {
            try {
                val lm=activity.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
                val loc=lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) ?: lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                if(loc!=null){pickup="Current Location";pickupLat=loc.latitude;pickupLng=loc.longitude;pickupCity="";pickupState="";searchCenterLat=loc.latitude;searchCenterLng=loc.longitude;activeLocationField="drop"}
                else message="Turn on device location and try again."
            } catch (_: Exception) { message="Current location is unavailable. Please try again." }
        } else message="Location permission is required to use current location."
    }
    val isRental = homeService == "Cab Rentals" && rentalMode == "Cab Rentals Package"
    val isDriver = homeService == "Book a Driver"
    val cityTrip = customerIsCityTrip(pickupLat, pickupLng, pickupCity, pickupState, dropLat, dropLng, dropCity, dropState)
    val vehicleOptions = when { isDriver -> listOf("Hatchback","Sedan","SUV"); isRental -> listOf("Hatchback","Sedan","Ertiga","Crysta"); else -> if(cityTrip) listOf("Auto","Hatchback","Sedan","Ertiga","Crysta") else listOf("Hatchback","Sedan","Ertiga","Crysta") }
    val fareEstimate = run {
        val km=routeKm ?: 0.0
        val currentHour=java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val hour=if(homeSchedule=="Advance" && time.matches(Regex("\\d{2}:\\d{2}"))) time.substringBefore(':').toIntOrNull() ?: currentHour else currentHour
        when {
            isDriver && cityTrip -> (if(driverTripType=="Round trip")299.0 else 399.0)+(driverHours-2).coerceAtLeast(0)*150.0
            isDriver && !cityTrip && driverTripType=="One way" -> if(routeKm!=null)1000.0+(km-250).coerceAtLeast(0.0)*2.0 else 0.0
            isDriver && !cityTrip -> if(bookingDays==1)1300.0 else 1499.0*bookingDays
            isRental && cityTrip -> (when(vehicle){"Hatchback"->listOf(1150.0,2150.0,3150.0);"Sedan"->listOf(1300.0,2400.0,3500.0);"Ertiga"->listOf(1650.0,3050.0,4450.0);else->listOf(1900.0,3500.0,5100.0)})[selectedPackage]
            isRental && !cityTrip -> { val r=when(vehicle){"Hatchback"->12.0;"Sedan"->13.0;"Ertiga"->16.0;else->20.0}; val b=when(vehicle){"Hatchback"->300.0;"Sedan"->350.0;"Ertiga"->400.0;else->500.0}; maxOf(km*2,bookingDays*300.0)*r+b*bookingDays }
            !isDriver && !isRental && cityTrip && vehicle=="Auto" -> if(routeKm!=null){val base=maxOf(36.0,36.0+(km-2).coerceAtLeast(0.0)*18.0);if(hour>=22||hour<5)base*1.5 else base}else 0.0
            !isDriver && !isRental && cityTrip -> { val min=when(vehicle){"Hatchback"->105.0;"Sedan"->119.0;"Ertiga"->159.0;else->179.0}; val rate=when(vehicle){"Hatchback"->if(homeAc=="AC")22.0 else 18.0;"Sedan"->if(homeAc=="AC")24.0 else 20.0;"Ertiga"->if(homeAc=="AC")25.0 else 22.0;else->if(homeAc=="AC")28.0 else 26.0}; if(routeKm!=null){val base=maxOf(min,min+(km-4).coerceAtLeast(0.0)*rate);base+if(hour>=23||hour<5)50.0 else 0.0}else 0.0 }
            !isDriver && !isRental && !cityTrip -> { val r=when(vehicle){"Hatchback"->15.0;"Sedan"->16.0;"Ertiga"->18.0;else->25.0}; val b=when(vehicle){"Hatchback"->300.0;"Sedan"->350.0;"Ertiga"->400.0;else->500.0}; if(routeKm!=null)km*r+b else 0.0 }
            else -> 0.0
        }
    }


    suspend fun refreshCustomerData() {
        if (userId.isBlank()) return
        val profile = activity.customerGet("/rest/v1/customers?select=id,customer_code,full_name,phone,phone_verified,gender,date_of_birth,email&id=eq.$userId")
        if (profile.ok) customer = profile.body.optJSONArray("rows")?.optJSONObject(0)
        val result = activity.customerGet("/rest/v1/bookings?select=*&user_id=eq.$userId&order=created_at.desc&limit=50")
        if (result.ok) {
            val rows = result.body.optJSONArray("rows")
            bookings = (0 until (rows?.length() ?: 0)).mapNotNull { rows?.optJSONObject(it) }
        } else message = result.message.ifBlank { "Could not load bookings from QORZ." }
    }

    suspend fun cancelCustomerBookingNative(booking: JSONObject): Boolean {
        val id = booking.optString("id")
        val status = booking.optString("status").lowercase()
        if (id.isBlank() || status !in listOf("requested","searching","accepted","assigned","driver_assigned")) {
            message = "Hero has reached pickup or this booking is no longer cancellable. Please contact QORZ Support."
            return false
        }
        val details = JSONObject(booking.optJSONObject("booking_details")?.toString() ?: "{}")
            .put("cancellation_reason","Cancelled by customer")
            .put("cancellation_fee",0)
            .put("cancelled_at",java.time.Instant.now().toString())
        val result = activity.customerPatch(
            "/rest/v1/bookings?id=eq." + id + "&user_id=eq." + userId + "&status=eq." + status,
            JSONObject().put("status","cancelled").put("booking_details",details)
        )
        if (!result.ok) { message = result.message.ifBlank { "Booking cancellation failed. Please contact QORZ Support." }; return false }
        activity.cancelCustomerBookingDispatch(id)
        refreshCustomerData()
        if (instantSearchBookingId == id) instantSearchBookingId = ""
        message = "Booking cancelled successfully."
        return true
    }

    LaunchedEffect(instantSearchBookingId) {
        if (instantSearchBookingId.isBlank()) return@LaunchedEffect
        instantSearchExpired = false
        while (instantSearchBookingId.isNotBlank()) {
            val elapsed = ((System.currentTimeMillis() - instantSearchStartedAt) / 1000L).toInt().coerceAtLeast(0)
            instantSearchElapsed = elapsed
            refreshCustomerData()
            val current = bookings.firstOrNull { it.optString("id") == instantSearchBookingId }
            val status = current?.optString("status")?.lowercase().orEmpty()
            if (current != null && selectedBooking?.optString("id") == instantSearchBookingId) selectedBooking = current
            if (status in listOf("accepted","assigned","driver_assigned","driver_arrived","in_progress","ongoing")) {
                selectedBooking = current
                instantSearchBookingId = ""
                break
            }
            if (status in listOf("cancelled","rejected","expired","completed")) {
                instantSearchBookingId = ""
                break
            }
            if (elapsed >= 60) { instantSearchExpired = true; break }
            kotlinx.coroutines.delay(3000)
        }
    }

    LaunchedEffect(selectedBooking?.optString("id")) {
        val id=selectedBooking?.optString("id").orEmpty()
        if(id.isBlank()) return@LaunchedEffect
        while(true){
            kotlinx.coroutines.delay(3000)
            refreshCustomerData()
            val latest=bookings.firstOrNull{it.optString("id")==id}
            if(latest!=null){
                selectedBooking=latest
                if(latest.optString("status").lowercase() in listOf("completed","cancelled","rejected","expired")) break
            } else break
        }
    }

    LaunchedEffect(selectedBooking?.optString("id"), selectedBooking?.optString("status")) {
        val booking = selectedBooking ?: return@LaunchedEffect
        if (booking.optString("status").lowercase() != "driver_arrived") { tripOtp = ""; return@LaunchedEffect }
        repeat(10) {
            val otp = activity.customerGet("/rest/v1/booking_trip_otps?select=otp_code,expires_at,used_at&booking_id=eq." + booking.optString("id"))
            val row = otp.body.optJSONArray("rows")?.optJSONObject(0)
            val unused = row != null && (row.isNull("used_at") || row.optString("used_at").isBlank())
            val unexpired = row != null && runCatching { java.time.Instant.parse(row.optString("expires_at")).isAfter(java.time.Instant.now()) }.getOrDefault(false)
            if (otp.ok && unused && unexpired) { tripOtp = row!!.optString("otp_code"); return@LaunchedEffect }
            kotlinx.coroutines.delay(2000)
        }
    }

    LaunchedEffect(pickup, activeLocationField, searchCenterLat, searchCenterLng) {
        if (activeLocationField == "pickup" && pickup.trim().length >= 3 && pickupLat == null) {
            pickupSearching = true
            pickupSuggestions = emptyList()
            delay(300)
            pickupSuggestions = customerPhotonSearch(pickup, searchCenterLat, searchCenterLng, true, activity)
            pickupSearching = false
        } else {
            pickupSearching = false
            pickupSuggestions = emptyList()
        }
    }
    LaunchedEffect(drop, activeLocationField, searchCenterLat, searchCenterLng) {
        if (activeLocationField == "drop" && drop.trim().length >= 3 && dropLat == null) {
            dropSearching = true
            dropSuggestions = emptyList()
            delay(300)
            dropSuggestions = customerPhotonSearch(drop, searchCenterLat, searchCenterLng, false, activity)
            dropSearching = false
        } else {
            dropSearching = false
            dropSuggestions = emptyList()
        }
    }
    LaunchedEffect(pickupLat, pickupLng, dropLat, dropLng) {
        routeKm = null; routeEta = null; routeGeometry = emptyList()
        val a = pickupLat; val b = pickupLng; val c = dropLat; val d = dropLng
        if (a != null && b != null && c != null && d != null) {
            delay(250)
            val route = customerRoadRoute(a, b, c, d)
            routeKm = route?.distanceKm
            routeEta = route?.etaMinutes
            routeGeometry = route?.coordinates.orEmpty()
        }
    }
    LaunchedEffect(pinLabel, pinDialogOpen) {
        if (pinDialogOpen && pinLabel.trim().length >= 2) {
            delay(250)
            pinSuggestions = customerPhotonSearch(pinLabel, context = activity)
        } else pinSuggestions = emptyList()
    }

    LaunchedEffect(userId) {
        val saved = activity.customerGet("/rest/v1/customer_saved_locations?select=id,label,place&user_id=eq.$userId&order=created_at.asc")
        if (saved.ok) {
            val rows = saved.body.optJSONArray("rows")
            savedPlaces = (0 until (rows?.length() ?: 0)).mapNotNull { index ->
                val row = rows?.optJSONObject(index) ?: return@mapNotNull null
                val place = row.optJSONObject("place") ?: return@mapNotNull null
                val label = place.optString("label").ifBlank { row.optString("label") }
                val lat = place.optDouble("lat", Double.NaN)
                val lon = place.optDouble("lon", Double.NaN)
                if (label.isBlank() || !lat.isFinite() || !lon.isFinite()) null else CustomerPlace(label, lat, lon, place.optString("city"), place.optString("state"))
            }
        }
        loading = true
        refreshCustomerData()
        loading = false
        while (true) {
            delay(5000)
            refreshCustomerData()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.White,
        topBar = {
            Surface(color = Color(0xFFF1F1F1), shadowElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().height(88.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = QorzOrange, modifier = Modifier.size(28.dp)) }

                    }
                    CustomerBrandLogo(Modifier.width(82.dp).height(52.dp))
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { page = "Notifications" }) { Icon(Icons.Filled.Notifications, contentDescription = "Notifications", tint = QorzOrange, modifier = Modifier.size(30.dp)) }
                }
            }
        },
        bottomBar = {
            Column {
                val tracked = selectedBooking ?: bookings.firstOrNull { it.optString("id")==instantSearchBookingId }
                val trackedStatus=tracked?.optString("status")?.lowercase().orEmpty()
                if ((tracked != null && trackedStatus !in listOf("completed","cancelled","rejected","expired")) || instantSearchBookingId.isNotBlank()) {
                    Surface(
                        Modifier.fillMaxWidth().clickable { bookingPopupMinimized=false; if(tracked!=null) selectedBooking=tracked },
                        color=Color(0xFFFFF5E9), shadowElevation=8.dp
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            Surface(Modifier.size(36.dp),shape=CircleShape,color=Color(0xFFFFE4C8)){Box(contentAlignment=Alignment.Center){Icon(Icons.Filled.Route,contentDescription=null,tint=QorzOrange)}}
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                                Text(if(instantSearchBookingId.isNotBlank()) "Finding your Hero" else "Track your booking",fontWeight=FontWeight.ExtraBold,color=QorzInk,fontSize=13.sp)
                                Text("Booking ID · ${tracked?.optString("booking_code") ?: instantSearchBookingId.take(8)}",fontSize=11.sp,color=QorzMuted)
                            }
                            Text("OPEN  →",fontWeight=FontWeight.ExtraBold,color=QorzOrange,fontSize=11.sp)
                        }
                    }
                }
                NavigationBar(containerColor = Color(0xFFF1F1F1), tonalElevation = 0.dp) {
                    listOf("Home", "Booking History", "Support", "Profile").forEach { item ->
                    val navIcon = when(item) { "Booking History" -> Icons.Filled.History; "Support" -> Icons.Filled.SupportAgent; else -> Icons.Filled.Home }
                    val genderForNavAvatar = customer?.optString("gender")?.trim()?.lowercase().orEmpty()
                    NavigationBarItem(selected = page == item, onClick = { page = item }, icon = {
                        if (item == "Profile" && genderForNavAvatar == "male") Image(painterResource(R.drawable.qorz_profile_male), contentDescription = "Male profile", modifier = Modifier.size(25.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                        else if (item == "Profile" && genderForNavAvatar == "female") Image(painterResource(R.drawable.qorz_profile_female), contentDescription = "Female profile", modifier = Modifier.size(25.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                        else if (item == "Profile") Icon(Icons.Filled.Person, contentDescription = item)
                        else Icon(navIcon, contentDescription = item)
                    }, label = { Text(when(item) { "Booking History" -> "Bookings"; "Support" -> "Help"; else -> item }, maxLines = 1, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = QorzOrange, selectedTextColor = QorzOrange, indicatorColor = Color(0xFFFFE8D1), unselectedIconColor = QorzMuted, unselectedTextColor = QorzMuted))
                }
                }
            }
        }
    ) { padding ->
        if (menuOpen) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { menuOpen = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                Row(Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = true,
                        enter = slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(280, easing = FastOutSlowInEasing)) + fadeIn(tween(180))
                    ) {
                    Column(
                        Modifier.fillMaxHeight().fillMaxWidth(0.82f).background(Color.White, RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(menuSection, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = QorzInk)
                            TextButton(onClick = { if (menuSection == "Menu") menuOpen = false else menuSection = "Menu" }) {
                                Text(if (menuSection == "Menu") "Close" else "Back", color = QorzOrange)
                            }
                        }
                        HorizontalDivider(color = QorzLine)
                        if (menuSection == "Menu") {
                            val options = listOf(
                                Triple("Wallet", Icons.Filled.AccountBalanceWallet, "Wallet"),
                                Triple("Services", Icons.Filled.DirectionsCar, "Services"),
                                Triple("How it works", Icons.Filled.MenuBook, "How it works"),
                                Triple("Privacy Policy", Icons.Filled.Policy, "Privacy Policy"),
                                Triple("Terms & Conditions", Icons.Filled.Gavel, "Terms & Conditions"),
                                Triple("Cancellation Policy", Icons.Filled.EventBusy, "Cancellation Policy")
                            )
                            options.forEachIndexed { index, (label, icon, destination) ->
                                Surface(
                                    Modifier.fillMaxWidth().height(58.dp)
                                        .shadow(elevation = 3.dp, shape = RoundedCornerShape(16.dp), ambientColor = Color(0x1A8A4A20), spotColor = Color(0x1A8A4A20))
                                        .clickable {
                                            menuSection = destination
                                        },
                                    color = Color(0xFFF8F8F8),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, Color(0xFFF0ECE7))
                                ) {
                                    Row(
                                        Modifier.fillMaxSize().padding(horizontal = 15.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.size(36.dp),
                                            color = Color(0xFFFFE8D6),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(icon, contentDescription = null, tint = QorzOrange, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                        Text(label, Modifier.weight(1f), color = QorzInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                        Text("›", color = QorzOrange, fontSize = 24.sp)
                                    }
                                }
                            }
                            Surface(
                                Modifier.fillMaxWidth().height(54.dp).clickable {
                                    activity.clearCustomerSession()
                                    menuOpen = false
                                    profileEditOpen = false
                                    selectedBooking = null
                                    bookings = emptyList()
                                    customer = null
                                    message = ""
                                    activity.recreate()
                                },
                                color = Color(0xFFFFF1EE), shape = RoundedCornerShape(15.dp),
                                border = BorderStroke(1.dp, Color(0xFFF6D9D4))
                            ) {
                                Row(Modifier.fillMaxSize().padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Filled.Logout, contentDescription = null, tint = Color(0xFFB23A32), modifier = Modifier.size(21.dp))
                                    Text("Sign out", color = Color(0xFFB23A32), fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            Column(
                                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                when (menuSection) {
                                    "Wallet" -> {
                                        MenuDetailIntro("QORZ Wallet", "Your wallet balance, transaction history and recharge options will appear here when wallet integration is enabled.")
                                    }
                                    "Services" -> {
                                        MenuDetailIntro("Choose the QORZ service that fits your journey.", "Select a service below to understand what it includes.")
                                        MenuDetailCard("Book a Cab", "City and outstation rides with clear fare estimates. Choose your pickup and destination, select a vehicle and confirm your trip.")
                                        MenuDetailCard("Book a Driver", "Book a professional driver for your own vehicle. Select the date, time and vehicle details before confirming.")
                                        MenuDetailCard("Cab Rentals", "Flexible hourly and daily rental packages. Select a package that suits the duration and distance of your journey.")
                                        MenuDetailCard("Seat Sharing", "Reserve a seat on eligible shared routes, including outstation and airport journeys. Select the route, travel date and number of seats.")
                                    }
                                    "How it works" -> {
                                        MenuDetailIntro("Four simple steps to get moving with QORZ.", "Follow these steps to place and manage a booking.")
                                        MenuDetailCard("1. Choose a service", "Select Cab, Driver, Cab Rentals or Seat Sharing.")
                                        MenuDetailCard("2. Add your locations", "Enter your pickup and destination, then review the route details.")
                                        MenuDetailCard("3. Choose your time", "Book instantly or schedule your trip in advance.")
                                        MenuDetailCard("4. Confirm your booking", "Review the service and fare estimate, confirm your request and follow updates in Bookings.")
                                    }
                                    "Privacy Policy" -> {
                                        MenuDetailIntro("Your information and privacy", "QORZ uses information needed to provide bookings and customer support.")
                                        MenuDetailCard("Information we use", "Your name, mobile number, account details, pickup and destination, and booking details.")
                                        MenuDetailCard("How we use information", "To manage bookings, contact drivers, provide customer support, maintain safety and improve our service.")
                                        MenuDetailCard("Sharing and location", "Booking details needed to fulfil a trip may be shared with the relevant service partner. Location is used for pickup, destination and trip coordination features.")
                                        MenuDetailCard("Your choices", "You can contact QORZ to request access to or correction of your personal information, subject to applicable requirements.")
                                        MenuDetailCard("Contact", "For privacy questions, contact qorzcabs@gmail.com.")
                                    }
                                    "Terms & Conditions" -> {
                                        MenuDetailIntro("Terms for using QORZ", "The following basic terms apply when you make a booking using QORZ.")
                                        MenuDetailCard("Booking information", "Customers are responsible for providing a correct contact number, pickup, destination and travel time.")
                                        MenuDetailCard("Fare and service", "Review the estimated fare and service details before booking. Additional distance or time may incur extra charges.")
                                        MenuDetailCard("Safety", "Check driver and vehicle details before starting the trip. Share the trip OTP only with the driver when required.")
                                        MenuDetailCard("Support", "Contact QORZ Support for service-related questions.")
                                    }
                                    "Cancellation Policy" -> {
                                        MenuDetailIntro("Cancellation charges", "Cancellation charges depend on the driver's arrival status.")
                                        MenuDetailCard("Before the driver arrives", "No cancellation fee applies if you cancel before the driver reaches the pickup location.")
                                        MenuDetailCard("After the driver arrives", "A ₹30 cancellation fee applies if you cancel after the driver reaches the pickup location.")
                                        MenuDetailCard("If the driver cancels", "No cancellation fee applies if the driver cancels or does not arrive.")
                                        MenuDetailCard("If no driver accepts", "No cancellation fee applies if no driver accepts an instant cab request within one minute.")
                                    }
                                }
                            }
                        }
                    }
                    }
                    Spacer(Modifier.fillMaxSize().weight(1f).clickable { menuOpen = false })
                }
            }
        }
        when (page) {
            "Home" -> {
                Column(
                    Modifier.fillMaxSize().padding(padding).background(Color.White)
                ) {
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append("Hi, how was the day, ")
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = QorzOrange))
                            append(customer?.optString("full_name")?.trim()?.ifBlank { "there" } ?: "there")
                            pop()
                            append("?")
                        },
                        Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 18.dp),
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = QorzInk,
                        softWrap = true,
                        maxLines = Int.MAX_VALUE,
                        overflow = TextOverflow.Clip
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth().weight(1f).padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 8.dp),
                        color = Color(0xFFF1F1F1),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        androidx.compose.foundation.lazy.LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(15.dp)
                        ) {
                    item {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.LocationOn, null, tint = QorzOrange)
                                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text("PICKUP LOCATION", fontSize = 10.sp, color = QorzMuted, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                    Text(if (pickupLat != null) pickup else "Choose your pickup point", color = QorzInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(onClick = { activeLocationField = "pickup" }) { Text("Edit", color = QorzOrange, fontWeight = FontWeight.Bold) }
                            }
                            if (activeLocationField == "pickup") {
                                OutlinedTextField(value = pickup, onValueChange = { pickup = it; pickupLat = null; pickupLng = null; pickupCity = ""; pickupState = ""; activeLocationField = "pickup" },
                                    modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search pickup location") })
                                if (pickup.trim().length >= 3 && pickupLat == null) {
                                    if (pickupSearching) Text("Searching locations…", color = QorzMuted, fontSize = 12.sp)
                                    pickupSuggestions.forEach { p -> TextButton(onClick = { pickup=p.label; pickupLat=p.lat; pickupLng=p.lon; pickupCity=p.city; pickupState=p.state; pickupSuggestions=emptyList(); activeLocationField="" }, modifier = Modifier.fillMaxWidth()) { Text(p.label, color = QorzInk, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start, maxLines = 1) } }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { pinTarget = "pickup"; pinLabel = ""; pinLat = pickupLat ?: 12.9716; pinLng = pickupLng ?: 77.5946; pinDialogOpen = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 5.dp)) { Text("📌 Pin Location", maxLines = 1, fontSize = 11.sp) }
                                    OutlinedButton(onClick = {
                                        if (activity.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED || activity.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                            try {
                                                val lm = activity.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
                                                val loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) ?: lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                                                if (loc != null) {
                                                    pickup = "Current Location"; pickupLat = loc.latitude; pickupLng = loc.longitude
                                                    searchCenterLat = loc.latitude; searchCenterLng = loc.longitude
                                                    activeLocationField = "drop"
                                                    scope.launch { customerPhotonReverseGeocode(loc.latitude, loc.longitude)?.let { p -> pickup = p.label; pickupCity = p.city; pickupState = p.state } }
                                                } else message = "Turn on device location and try again."
                                            } catch (_: Exception) { message = "Current location is unavailable." }
                                        } else locationPermissionLauncher.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
                                    }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 5.dp)) { Text("📍 Current Location", maxLines = 1, fontSize = 11.sp) }
                                    OutlinedButton(onClick = { savedMenuOpen = !savedMenuOpen }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 5.dp)) { Text("🔖 Saved Locations", maxLines = 1, fontSize = 10.sp) }
                                }

                                if (savedMenuOpen) {
                                    if (savedPlaces.isEmpty()) Text("No saved locations in your account.", color = QorzMuted, fontSize = 12.sp)
                                    savedPlaces.forEach { p -> TextButton(onClick = { pickup=p.label; pickupLat=p.lat; pickupLng=p.lon; pickupCity=p.city; pickupState=p.state; activeLocationField=""; savedMenuOpen=false }, modifier = Modifier.fillMaxWidth()) { Text(p.label, color = QorzInk, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start, maxLines = 1) } }
                                }
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Spacer(Modifier.width(34.dp))
                            Box(Modifier.width(1.dp).height(18.dp).background(QorzLine))
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = {
                                val oldPickup = pickup; pickup = drop; drop = oldPickup
                                val oldPickupLat = pickupLat; pickupLat = dropLat; dropLat = oldPickupLat
                                val oldPickupLng = pickupLng; pickupLng = dropLng; dropLng = oldPickupLng
                                val oldPickupCity = pickupCity; pickupCity = dropCity; dropCity = oldPickupCity
                                val oldPickupState = pickupState; pickupState = dropState; dropState = oldPickupState
                                pickupSuggestions = emptyList(); dropSuggestions = emptyList(); activeLocationField = ""
                            }, modifier = Modifier.size(34.dp)) { Icon(Icons.Filled.SwapVert, contentDescription = "Swap pickup and drop", tint = QorzOrange) }
                        }
                    }
                    item {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.LocationOn, null, tint = QorzOrange)
                                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text("DROP LOCATION", fontSize = 10.sp, color = QorzMuted, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                    Text(if (dropLat != null) drop else "Choose your destination", color = QorzInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(onClick = { activeLocationField = "drop" }) { Text("Select", color = QorzOrange, fontWeight = FontWeight.Bold) }
                            }
                            if (activeLocationField == "drop") {
                                OutlinedTextField(value = drop, onValueChange = { drop=it; dropLat=null; dropLng=null; dropCity=""; dropState=""; activeLocationField="drop" }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search destination") })
                                if (drop.trim().length >= 3 && dropLat == null) {
                                    if (dropSearching) Text("Searching locations…", color = QorzMuted, fontSize = 12.sp)
                                    dropSuggestions.forEach { p -> TextButton(onClick = { drop=p.label; dropLat=p.lat; dropLng=p.lon; dropCity=p.city; dropState=p.state; dropSuggestions=emptyList(); activeLocationField="" }, modifier = Modifier.fillMaxWidth()) { Text(p.label, color = QorzInk, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start, maxLines = 1) } }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { pinTarget="drop"; pinLabel=""; pinLat=dropLat ?: pickupLat ?: 12.9716; pinLng=dropLng ?: pickupLng ?: 77.5946; pinDialogOpen=true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("📌 Pin Location", maxLines = 1, fontSize = 11.sp) }
                                    OutlinedButton(onClick = { savedMenuOpen=!savedMenuOpen }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("🔖 Saved Locations", maxLines = 1, fontSize = 11.sp) }
                                }

                                if (savedMenuOpen) {
                                    if (savedPlaces.isEmpty()) Text("No saved locations in your account.", color = QorzMuted, fontSize = 12.sp)
                                    savedPlaces.forEach { p -> TextButton(onClick = { drop=p.label; dropLat=p.lat; dropLng=p.lon; dropCity=p.city; dropState=p.state; activeLocationField=""; savedMenuOpen=false }, modifier = Modifier.fillMaxWidth()) { Text(p.label, color = QorzInk, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start, maxLines = 1) } }
                                }
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            HomeServiceImageTile("Book a Cab", R.drawable.bookacab_icon_new, homeService=="Book a Cab" || homeService=="Cab Rentals", Modifier.weight(1f)) { homeService="Book a Cab"; vehicle="Sedan" }
                            HomeServiceImageTile("Book a Driver", R.drawable.bookadriver_icon_new, homeService=="Book a Driver", Modifier.weight(1f)) { homeService="Book a Driver"; vehicle="Sedan" }
                            Column(Modifier.weight(1f).clickable { homeService="Seat Sharing" }, horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Image(painterResource(R.drawable.qorz_seat_sharing),contentDescription="Seat Sharing",modifier=Modifier.size(88.dp),contentScale=ContentScale.Fit)
                                Text("Seat Sharing", color=QorzInk, fontSize=11.sp, fontWeight=FontWeight.Bold, maxLines=1)
                            }
                        }
                        if (homeService=="Book a Cab") {
                            TextButton(onClick = { homeService="Cab Rentals"; rentalMode="Point-to-Point Service"; vehicle="Hatchback" }) { Text("Cab Rentals", color = QorzOrange, fontWeight = FontWeight.Bold) }
                        }
                        if (homeService=="Cab Rentals") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HomeChoiceGroup(Modifier.weight(1f), listOf("Point-to-Point Service","Cab Rentals Package"), rentalMode) { rentalMode=it }
                            }
                        }
                    }
                    if (homeService == "Seat Sharing") item {
                        Text("Seat Sharing",fontSize=18.sp,fontWeight=FontWeight.Bold,color=QorzInk)
                        Text("Choose a published Hero route, a convenient pickup point and drop-off point.",fontSize=12.sp,color=QorzMuted)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick={val c=java.util.Calendar.getInstance();android.app.DatePickerDialog(activity,{_,y,m,d->date="%04d-%02d-%02d".format(y,m+1,d)},c.get(java.util.Calendar.YEAR),c.get(java.util.Calendar.MONTH),c.get(java.util.Calendar.DAY_OF_MONTH)).show()},modifier=Modifier.weight(1f)){Text(if(date.isBlank())"Travel date" else date,maxLines=1)}
                            OutlinedButton(onClick={val c=java.util.Calendar.getInstance();android.app.TimePickerDialog(activity,{_,h,m->time="%02d:%02d".format(h,m)},c.get(java.util.Calendar.HOUR_OF_DAY),c.get(java.util.Calendar.MINUTE),false).show()},modifier=Modifier.weight(1f)){Text(if(time.isBlank())"Preferred time" else time,maxLines=1)}
                        }
                        Surface(Modifier.fillMaxWidth(),color=Color(0xFFF1F1F1),shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,Color(0xFFE5E5E5))) {
                            Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                    Text("Seats",fontWeight=FontWeight.SemiBold,color=QorzInk)
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick={seatCount=(seatCount-1).coerceAtLeast(1)}){Text("−",fontSize=20.sp)}
                                    Text(seatCount.toString(),fontWeight=FontWeight.Bold,color=QorzInk,fontSize=17.sp)
                                    TextButton(onClick={seatCount=(seatCount+1).coerceAtMost(7)}){Text("+",fontSize=20.sp)}
                                }
                                Button(onClick={
                                    if(pickupLat==null||dropLat==null){message="Select From and To using location suggestions.";return@Button}
                                    if(cityTrip&&!pickup.contains("airport",true)&&!drop.contains("airport",true)){message="Seat Sharing is available for airport connections within a city or Outstation routes.";return@Button}
                                    if(date.isBlank()||time.isBlank()){message="Select travel date and preferred time.";return@Button}
                                    if(runCatching{java.time.LocalDateTime.parse(date+"T"+time).isBefore(java.time.LocalDateTime.now())}.getOrDefault(true)){message="Choose a future date and time.";return@Button}
                                    scope.launch {
                                        seatSearching=true;seatSearchDone=false;seatTrips=emptyList();selectedSeatTrip=null
                                        val start=java.time.LocalDate.parse(date).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toString()
                                        val end=java.time.LocalDate.parse(date).plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toString()
                                        val routeKind=if(cityTrip)"city_airport" else "outstation"
                                        val q="/rest/v1/seat_share_trips?select=id,driver_user_id,pickup,dropoff,departure_at,arrival_at,route_kind,total_seats,available_seats,fare_per_seat,status,vehicle_type_snapshot,vehicle_number_snapshot,pickup_stops,route_geometry,route_options&route_kind=eq."+routeKind+"&status=eq.published&departure_at=gte."+java.net.URLEncoder.encode(start,"UTF-8")+"&departure_at=lt."+java.net.URLEncoder.encode(end,"UTF-8")+"&available_seats=gte."+seatCount+"&order=departure_at.asc"
                                        val result=activity.customerGet(q);val rows=result.body.optJSONArray("rows")
                                        seatTrips=(0 until (rows?.length()?:0)).mapNotNull{rows?.optJSONObject(it)}.filter{trip->
                                            val p=trip.optString("pickup");val d=trip.optString("dropoff")
                                            val stops=trip.optJSONArray("pickup_stops")?:org.json.JSONArray()
                                            val stopLabels=(0 until stops.length()).mapNotNull{stops.optJSONObject(it)?.optString("label")}
                                            val pickupMatch=p.contains(pickup.substringBefore(','),true)||pickup.contains(p.substringBefore(','),true)||stopLabels.any{it.contains(pickup.substringBefore(','),true)||pickup.contains(it.substringBefore(','),true)}
                                            val dropMatch=d.contains(drop.substringBefore(','),true)||drop.contains(d.substringBefore(','),true)||stopLabels.any{it.contains(drop.substringBefore(','),true)||drop.contains(it.substringBefore(','),true)}
                                            pickupMatch&&dropMatch&&trip.optInt("available_seats")>=seatCount&&runCatching{java.time.Instant.parse(trip.optString("departure_at")).isAfter(java.time.Instant.now())}.getOrDefault(false)
                                        }
                                        selectedSeatTrip=null;selectedSeatPickupStop=null;selectedSeatDropoffStop=null;seatSearchDone=true;seatSearching=false
                                        message=if(!result.ok)result.message else if(seatTrips.isEmpty())"No matching published trips are available for this route and date." else seatTrips.size.toString()+" matching trip(s) found."
                                    }
                                },modifier=Modifier.fillMaxWidth().height(50.dp),enabled=!seatSearching,colors=ButtonDefaults.buttonColors(containerColor=QorzOrange)) {
                                    if(seatSearching) CircularProgressIndicator(Modifier.size(16.dp),color=Color.White,strokeWidth=2.dp)
                                    else Text("Search Seats",fontSize=15.sp,fontWeight=FontWeight.Bold)
                                }
                            }
                        }
                        if(seatSearchDone&&seatTrips.isNotEmpty()){
                            Text("Available shared rides",fontWeight=FontWeight.Bold,color=QorzInk)
                            seatTrips.forEach{trip->val chosen=selectedSeatTrip?.optString("id")==trip.optString("id");Surface(Modifier.fillMaxWidth().clickable{selectedSeatTrip=trip;selectedSeatPickupStop=null;selectedSeatDropoffStop=null},color=if(chosen)Color(0xFFFFF0E2) else Color.White,shape=RoundedCornerShape(14.dp),border=BorderStroke(if(chosen)2.dp else 1.dp,if(chosen)QorzOrange else QorzLine)){Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){Text(trip.optString("pickup")+" → "+trip.optString("dropoff"),fontWeight=FontWeight.Bold,color=QorzInk);Text(trip.optString("departure_at").replace("T"," ").take(16)+" · Arrive "+trip.optString("arrival_at").replace("T"," ").take(16),fontSize=12.sp,color=QorzMuted);Text(trip.optString("vehicle_type_snapshot")+" · "+trip.optInt("available_seats")+" / "+trip.optInt("total_seats")+" seats",fontSize=12.sp,color=QorzMuted);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("₹"+trip.optString("fare_per_seat")+" / seat",fontWeight=FontWeight.Bold,color=QorzOrange);Text("Route details",fontSize=11.sp,color=QorzOrange)}}}}
                            selectedSeatTrip?.let{trip->
                                val stops=trip.optJSONArray("pickup_stops")?:org.json.JSONArray()
                                val choices=mutableListOf<JSONObject>()
                                choices.add(JSONObject().put("label",trip.optString("pickup")).put("kind","origin"))
                                for(i in 0 until stops.length()){val stop=stops.optJSONObject(i);if(stop!=null)choices.add(stop)}
                                choices.add(JSONObject().put("label",trip.optString("dropoff")).put("kind","destination"))
                                Text("Choose your pickup point",fontWeight=FontWeight.Bold,color=QorzInk)
                                choices.dropLast(1).forEach{point->FilterChip(selected=selectedSeatPickupStop?.optString("label")==point.optString("label"),onClick={selectedSeatPickupStop=point},label={Text(point.optString("label"),maxLines=1)})}
                                Text("Choose your drop-off point",fontWeight=FontWeight.Bold,color=QorzInk)
                                choices.drop(1).forEach{point->FilterChip(selected=selectedSeatDropoffStop?.optString("label")==point.optString("label"),onClick={selectedSeatDropoffStop=point},label={Text(point.optString("label"),maxLines=1)})}
                                Text("Your fare is paid directly to the Hero: ₹"+(trip.optDouble("fare_per_seat")*seatCount),fontWeight=FontWeight.Bold,color=QorzOrange)
                            }
                            Button(onClick={val trip=selectedSeatTrip;val from=selectedSeatPickupStop;val to=selectedSeatDropoffStop;if(trip==null||from==null||to==null){message="Select your trip, pickup point and drop-off point.";return@Button};scope.launch{bookingBusy=true;val result=activity.customerPost("/rest/v1/rpc/book_seat_share_trip",JSONObject().put("p_trip_id",trip.optString("id")).put("p_seats",seatCount).put("p_pickup_stop",from).put("p_dropoff_stop",to));val row=result.body.optJSONArray("rows")?.optJSONObject(0)?:result.body;message=if(result.ok&&row.has("booking_code"))"Seat Sharing booking "+row.optString("booking_code")+" confirmed. "+row.optInt("seats_booked")+" seat(s), total ₹"+row.optString("total_fare")+". Pay directly to your Hero." else result.message.ifBlank{"Seat Sharing booking could not be confirmed."};bookingBusy=false;refreshCustomerData()}},enabled=selectedSeatTrip!=null&&selectedSeatPickupStop!=null&&selectedSeatDropoffStop!=null&&!bookingBusy,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=QorzOrange)){Text("Confirm Seat Booking")}
                        }
                        if(message.isNotBlank())Text(message,color=QorzMuted,fontSize=12.sp)
                    }
                    if(homeService!="Seat Sharing") item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HomeChoiceGroup(Modifier.weight(1f), listOf("Instant","Advance"), homeSchedule) { homeSchedule=it; if(it=="Instant"){date="";time=""} }
                            if (isDriver) HomeChoiceGroup(Modifier.weight(1f), listOf("Automatic","Manual"), driverGear) { driverGear=it }
                            else HomeChoiceGroup(Modifier.weight(1f), listOf("AC","Non-AC"), homeAc) { homeAc=it }
                        }
                        if (homeSchedule=="Advance") Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick={val c=java.util.Calendar.getInstance();android.app.DatePickerDialog(activity,{_,y,m,d->date="%04d-%02d-%02d".format(y,m+1,d)},c.get(java.util.Calendar.YEAR),c.get(java.util.Calendar.MONTH),c.get(java.util.Calendar.DAY_OF_MONTH)).show()}, modifier=Modifier.weight(1f)) { Text(if(date.isBlank()) "Select date" else date, maxLines=1) }
                            OutlinedButton(onClick={val c=java.util.Calendar.getInstance();android.app.TimePickerDialog(activity,{_,h,m->time="%02d:%02d".format(h,m)},c.get(java.util.Calendar.HOUR_OF_DAY),c.get(java.util.Calendar.MINUTE),false).show()}, modifier=Modifier.weight(1f)) { Text(if(time.isBlank()) "Select time" else time, maxLines=1) }
                        }
                    }
                    if (homeService=="Book a Driver") item {
                        Text("Your car type", fontWeight=FontWeight.Bold, color=QorzInk)
                        Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) { listOf("Hatchback","Sedan","SUV").forEach { v -> FilterChip(selected=driverVehicle==v,onClick={driverVehicle=v},label={Text(v,maxLines=1)}) } }
                    }
                    if (homeService=="Cab Rentals" && rentalMode=="Cab Rentals Package" && pickupLat!=null && dropLat!=null && cityTrip) item {
                        Text("Rental package", fontWeight=FontWeight.Bold, color=QorzInk)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(4.dp)) { listOf("4hrs / 40km","8hrs / 80km","12hrs / 120km").forEachIndexed { i,v -> FilterChip(selected=selectedPackage==i,onClick={selectedPackage=i},label={Text(v,maxLines=1,fontSize=10.sp)}) } }
                    }
                    if ((homeService=="Book a Cab" || homeService=="Cab Rentals") && pickupLat!=null && dropLat!=null) item {
                        Text(if(homeService=="Cab Rentals") "Choose your rental vehicle" else "Choose your cab", fontWeight=FontWeight.Bold, color=QorzInk, fontSize=17.sp)
                        val choices = if(homeService=="Cab Rentals") listOf("Hatchback","Sedan","Ertiga","Crysta") else if(cityTrip) listOf("Auto","Hatchback","Sedan","Ertiga","Crysta") else listOf("Hatchback","Sedan","Ertiga","Crysta")
                        Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            choices.forEach { v ->
                                val img = when(v) { "Auto" -> R.drawable.qorz_vehicle_auto; "Hatchback" -> R.drawable.qorz_vehicle_hatchback; "Sedan" -> R.drawable.qorz_vehicle_sedan; "Ertiga" -> R.drawable.qorz_vehicle_ertiga; else -> R.drawable.qorz_vehicle_crysta }
                                val price = when {
                                    homeService=="Cab Rentals" && rentalMode=="Cab Rentals Package" && cityTrip -> (when(v) { "Hatchback" -> listOf(1150,2150,3150); "Sedan" -> listOf(1300,2400,3500); "Ertiga" -> listOf(1650,3050,4450); else -> listOf(1900,3500,5100) })[selectedPackage]
                                    homeService=="Cab Rentals" && rentalMode=="Cab Rentals Package" && routeKm!=null -> { val r=when(v){"Hatchback"->12.0;"Sedan"->13.0;"Ertiga"->16.0;else->20.0}; val b=when(v){"Hatchback"->300.0;"Sedan"->350.0;"Ertiga"->400.0;else->500.0}; (maxOf(routeKm!!*2,bookingDays*300.0)*r+b*bookingDays).toInt() }
                                    v=="Auto" && routeKm!=null -> { val k=routeKm!!; val base=maxOf(36.0,36.0+(k-2).coerceAtLeast(0.0)*18.0); if(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)>=22) (base*1.5).toInt() else base.toInt() }
                                    cityTrip && routeKm!=null -> { val min=when(v){"Hatchback"->105;"Sedan"->119;"Ertiga"->159;else->179}; val rate=when(v){"Hatchback"->if(homeAc=="AC")22 else 18;"Sedan"->if(homeAc=="AC")24 else 20;"Ertiga"->if(homeAc=="AC")25 else 22;else->if(homeAc=="AC")28 else 26}; maxOf(min,min+((routeKm!!-4).coerceAtLeast(0.0)*rate).toInt())+(if(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)>=23)50 else 0) }
                                    routeKm!=null -> (routeKm!!*when(v){"Hatchback"->15;"Sedan"->16;"Ertiga"->18;else->25}+when(v){"Hatchback"->300;"Sedan"->350;"Ertiga"->400;else->500}).toInt()
                                    else -> 0
                                }
                                Surface(Modifier.fillMaxWidth().animateContentSize(tween(220)).clickable { vehicle=v }, color=if(vehicle==v) Color(0xFFFFF0E2) else Color.White.copy(alpha=.82f), shape=RoundedCornerShape(14.dp), border=BorderStroke(if(vehicle==v)2.dp else 1.dp,if(vehicle==v)QorzOrange else QorzLine), shadowElevation=if(vehicle==v)4.dp else 1.dp) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                        Image(painterResource(img),contentDescription=v,modifier=Modifier.size(width=104.dp,height=58.dp),contentScale=ContentScale.Fit)
                                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) { Text(if(v=="Crysta") "Innova (Crysta)" else if(v=="Ertiga") "Ertiga (MUV)" else v,fontWeight=FontWeight.Bold,color=QorzInk,fontSize=15.sp); Text(if(v=="Auto") "3 seats" else if(v=="Ertiga"||v=="Crysta") "6–7 seats" else "4 seats",fontSize=11.sp,color=QorzMuted) }
                                        Column(horizontalAlignment=Alignment.End) { Text(if(price>0) "₹"+price else "—",fontSize=16.sp,fontWeight=FontWeight.ExtraBold,color=QorzOrange); Text("Estimated",fontSize=10.sp,color=QorzMuted) }
                                    }
                                }
                            }
                        }
                    }
                    if (pickupLat!=null && dropLat!=null && (homeService!="Book a Cab" || routeKm!=null)) item {
                        CustomerMapView(Modifier.fillMaxWidth().height(170.dp), Triple((pickupLat!!+dropLat!!)/2,(pickupLng!!+dropLng!!)/2,11.5), CustomerPlace(pickup,pickupLat!!,pickupLng!!), CustomerPlace(drop,dropLat!!,dropLng!!), routeGeometry=routeGeometry)
                        Text(if(routeKm!=null) "Route: %.2f km · %d min".format(java.util.Locale.US,routeKm,routeEta ?: 0) else "Calculating route…", color=QorzMuted, fontSize=11.sp)
                    }
                    if (pickupLat!=null && dropLat!=null && routeKm!=null && homeService!="Seat Sharing") item {
                        Text("Estimated fare  ₹" + customerDisplayAmount(fareEstimate), fontSize=20.sp, fontWeight=FontWeight.Bold, color=QorzInk)
                        Text("Final fare may vary by route, waiting, tolls and applicable rules.", fontSize=10.sp, color=QorzMuted)
                        Button(onClick={
                            if(userId.isBlank()){message="Please sign in again to book.";return@Button}
                            if(pickup.isBlank()||drop.isBlank()||pickupLat==null||dropLat==null){message="Choose pickup and destination from location suggestions.";return@Button}
                            if(homeSchedule=="Advance"&&(date.isBlank()||time.isBlank())){message="Select advance booking date and time.";return@Button}
                            if(routeKm==null){message="Please wait for the road distance calculation.";return@Button}
                            if(fareEstimate<=0){message="Fare cannot be calculated for this route.";return@Button}
                            if(bookings.any{val st=it.optString("status").lowercase();st !in listOf("completed","cancelled","rejected","expired") && it.optString("service_type").startsWith(if(homeService=="Book a Driver")"driver_" else if(isRental)"rental_" else "cab_")}){message="You already have an active booking for this service.";return@Button}
                            if(bookingBusy)return@Button
                            scope.launch {
                                bookingBusy=true; message=""
                                val scheduled=if(homeSchedule=="Advance") "${date}T${time}:00+05:30" else null
                                val serviceLabel=when { homeService=="Book a Driver" -> if(cityTrip)"driver_city" else "driver_outstation"; isRental -> if(cityTrip)"rental_city" else "rental_outstation"; else -> if(cityTrip)"cab_city" else "cab_outstation" }
                                val bookingService=when { homeService=="Book a Driver" -> "driver"; isRental -> "rental"; else -> "cab" }
                                val details=JSONObject().put("service",bookingService).put("area",if(cityTrip)"city" else "outstation")
                                    .put("booking_schedule",if(homeSchedule=="Advance")"later" else "now")
                                    .put("trip_type",if(bookingService=="cab")"one-way" else if(driverTripType=="One way")"one-way" else "round-trip")
                                    .put("ac_preference",if(bookingService=="driver")JSONObject.NULL else homeAc)
                                    .put("distance_km",routeKm).put("eta_minutes",routeEta ?: JSONObject.NULL)
                                    .put("gear",if(bookingService=="driver")driverGear else JSONObject.NULL)
                                    .put("customer_vehicle_class",if(bookingService=="driver")driverVehicle else JSONObject.NULL)
                                    .put("rental_package",if(bookingService=="rental" && cityTrip)listOf("4 hours / 40 km","8 hours / 80 km","12 hours / 120 km")[selectedPackage] else JSONObject.NULL)
                                    .put("rental_included_hours",if(bookingService=="rental" && cityTrip)listOf(4,8,12)[selectedPackage] else JSONObject.NULL)
                                    .put("rental_included_km",if(bookingService=="rental" && cityTrip)listOf(40,80,120)[selectedPackage] else JSONObject.NULL)
                                    .put("pickup_lat",pickupLat).put("pickup_lng",pickupLng).put("drop_lat",dropLat).put("drop_lng",dropLng)
                                if(homeSchedule=="Instant") details.put("search_started_at",java.time.Instant.now().toString())
                                val payload=JSONObject().put("user_id",userId).put("service_type",serviceLabel)
                                    .put("vehicle_type",if(bookingService=="driver")"Driver ($driverVehicle)" else vehicle)
                                    .put("pickup",pickup).put("dropoff",drop).put("scheduled_at",scheduled ?: JSONObject.NULL)
                                    .put("estimated_fare",fareEstimate).put("status","requested").put("booking_details",details)
                                val result=activity.customerPost("/rest/v1/bookings",payload)
                                val row=result.body.optJSONArray("rows")?.optJSONObject(0)
                                if(result.ok && row!=null) {
                                    val id=row.optString("id"); val code=row.optString("booking_code")
                                    if(homeSchedule=="Advance") message="Advance booking $code confirmed for ${scheduled ?: "your selected time"}."
                                    else {
                                        instantSearchBookingId=id
                                        instantSearchStartedAt=System.currentTimeMillis()
                                        instantSearchElapsed=0
                                        instantSearchExpired=false
                                        val dispatch=activity.dispatchCustomerBooking(id)
                                        message=if(dispatch.ok) "Searching for an available Hero…" else "Booking saved, but Hero search could not start: ${dispatch.message}"
                                    }
                                    refreshCustomerData()
                                } else message=result.message.ifBlank{"Booking could not be created. Please retry."}
                                bookingBusy=false
                            }
                        }, modifier=Modifier.fillMaxWidth(), enabled=!bookingBusy && fareEstimate>0, colors=ButtonDefaults.buttonColors(containerColor=QorzOrange)) {
                            if(bookingBusy) CircularProgressIndicator(Modifier.size(18.dp),color=Color.White,strokeWidth=2.dp) else Text(if(homeSchedule=="Advance")"Confirm Advance Booking" else "Confirm Booking")
                        }
                        if(message.isNotBlank()) Text(message,color=QorzMuted,fontSize=11.sp)
                    }
                    item { Text("© 2026 QORZ Technologies     Version 1.0",Modifier.fillMaxWidth(),color=QorzMuted,textAlign=TextAlign.Center,fontSize=12.sp) }
                        }
                    }
                }
            }
            "Booking History" -> {
                Column(Modifier.fillMaxSize().padding(padding).background(Color.White).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("My Bookings", fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, color = QorzInk)
                            Text("Your rides, driver bookings and trip history", color = QorzMuted, fontSize = 12.sp)
                        }
                        IconButton(onClick = { scope.launch { loading = true; refreshCustomerData(); loading = false } }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh bookings", tint = QorzOrange) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Active" to bookings.count { it.optString("status").lowercase() !in listOf("completed","cancelled","rejected","expired") },
                               "Completed" to bookings.count { it.optString("status").lowercase() == "completed" },
                               "Total" to bookings.size).forEach { (label,count) ->
                            Surface(Modifier.weight(1f), color = Color.White.copy(alpha=.92f), shape = RoundedCornerShape(15.dp), border = BorderStroke(1.dp,QorzLine)) {
                                Column(Modifier.padding(vertical=12.dp,horizontal=8.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                                    Text(count.toString(),fontSize=20.sp,fontWeight=FontWeight.ExtraBold,color=QorzOrange)
                                    Text(label,fontSize=11.sp,color=QorzMuted)
                                }
                            }
                        }
                    }
                    if (loading) CircularProgressIndicator(color = QorzOrange)
                    if (bookings.isEmpty() && !loading) {
                        Surface(Modifier.fillMaxWidth(),color=Color.White.copy(alpha=.94f),shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,QorzLine)) {
                            Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.History,contentDescription=null,tint=QorzOrange,modifier=Modifier.size(42.dp))
                                Text("No bookings yet",fontSize=18.sp,fontWeight=FontWeight.Bold,color=QorzInk)
                                Text("Your confirmed QORZ bookings will appear here.",color=QorzMuted,textAlign=TextAlign.Center)
                                Button(onClick={page="Home"},colors=ButtonDefaults.buttonColors(containerColor=QorzOrange)){Text("Book a ride")}
                            }
                        }
                    }
                    bookings.forEach { booking ->
                        val status=booking.optString("status","pending").replace("_"," ").replaceFirstChar { it.uppercase() }
                        val active=booking.optString("status").lowercase() !in listOf("completed","cancelled","rejected","expired")
                        Surface(color=Color.White.copy(alpha=.96f),shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,QorzLine),shadowElevation=2.dp,modifier=Modifier.fillMaxWidth().animateContentSize(tween(260))) {
                            Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                                        Text(booking.optString("booking_code","QORZ Booking"),fontWeight=FontWeight.ExtraBold,color=QorzOrange,fontSize=14.sp)
                                        Text(booking.optString("service_type").replace("_"," ").replaceFirstChar { it.uppercase() }+" · "+booking.optString("vehicle_type"),color=QorzMuted,fontSize=12.sp)
                                    }
                                    Surface(color=if(active) Color(0xFFFFEBD8) else Color(0xFFEDEDED),shape=RoundedCornerShape(30.dp)) {
                                        Text(status,color=if(active) QorzOrange else QorzMuted,fontSize=11.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(horizontal=11.dp,vertical=7.dp))
                                    }
                                }
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                                    Icon(Icons.Filled.LocationOn,contentDescription=null,tint=QorzOrange,modifier=Modifier.size(18.dp))
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                                        Text(booking.optString("pickup","Pickup"),color=QorzInk,fontSize=13.sp,maxLines=2)
                                        Text("↓",color=QorzMuted,fontSize=12.sp)
                                        Text(booking.optString("dropoff","Drop"),color=QorzInk,fontSize=13.sp,maxLines=2)
                                    }
                                }
                                HorizontalDivider(color=QorzLine)
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) { Text("Estimated fare",fontSize=11.sp,color=QorzMuted); Text("₹${customerDisplayAmount(booking.opt("estimated_fare"))}",fontSize=18.sp,fontWeight=FontWeight.ExtraBold,color=QorzInk) }
                                    TextButton(onClick={selectedBooking=booking}) { Text(if(active) "Track / Details →" else "Trip details →",color=QorzOrange,fontWeight=FontWeight.Bold) }
                                }
                                val bookingStatus=booking.optString("status").lowercase()
                                if(bookingStatus in listOf("requested","searching","accepted","assigned","driver_assigned")) {
                                    TextButton(onClick={scope.launch{cancelCustomerBookingNative(booking)}}) { Text("Cancel booking",color=Color(0xFFB23A32),fontWeight=FontWeight.Bold) }
                                }
                            }
                        }
                    }
                }
            }
            "Profile" -> {
                Column(Modifier.fillMaxSize().padding(padding).background(Color.White).verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(15.dp)) {
                    Text("My Profile",fontSize=25.sp,fontWeight=FontWeight.ExtraBold,color=QorzInk)
                    Surface(Modifier.fillMaxWidth(),color=Color(0xFFFFF5E9),shape=RoundedCornerShape(22.dp),border=BorderStroke(1.dp,Color(0xFFF4DDC8)),shadowElevation=3.dp) {
                        Row(Modifier.padding(18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                            val genderForAvatar = customer?.optString("gender")?.trim()?.lowercase().orEmpty()
                            Surface(color=Color(0xFFFFE4C8),shape=CircleShape,modifier=Modifier.size(66.dp)) {
                                when (genderForAvatar) {
                                    "male" -> Image(painterResource(R.drawable.qorz_profile_male),contentDescription="Male profile icon",modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
                                    "female" -> Image(painterResource(R.drawable.qorz_profile_female),contentDescription="Female profile icon",modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
                                    else -> Box(contentAlignment=Alignment.Center) { Text((customer?.optString("full_name")?.firstOrNull()?.uppercaseChar() ?: 'Q').toString(),fontSize=28.sp,fontWeight=FontWeight.ExtraBold,color=QorzOrange) }
                                }
                            }
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Text(customer?.optString("full_name")?.takeIf{it.isNotBlank()} ?: "QORZ Customer",fontSize=19.sp,fontWeight=FontWeight.Bold,color=QorzInk)
                                Text("Customer ID · ${customer?.optString("customer_code")?.takeIf{it.isNotBlank()} ?: "Loading…"}",fontSize=11.sp,color=QorzMuted)
                                Text("QORZ Member",fontSize=12.sp,color=QorzOrange,fontWeight=FontWeight.SemiBold)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text("PERSONAL INFORMATION",Modifier.weight(1f),fontSize=11.sp,letterSpacing=1.sp,fontWeight=FontWeight.Bold,color=QorzMuted)
                        TextButton(onClick={
                            profilePhoneDraft=customer?.optString("phone")?.replace("+91","")?.replace(" ","").orEmpty()
                            profileEmailDraft=customer?.optString("email")?.takeUnless{it=="null"}.orEmpty()
                            profileGenderDraft=customer?.optString("gender")?.takeUnless{it=="null"}.orEmpty()
                            profileDobDraft=customer?.optString("date_of_birth")?.takeUnless{it=="null"}?.take(10).orEmpty()
                            profileEditOpen=true
                        }) { Text("Edit Profile",color=QorzOrange,fontWeight=FontWeight.Bold) }
                    }
                    Surface(Modifier.fillMaxWidth(),color=Color(0xFFFFFAF4),shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,Color(0xFFF1E2D5))) {
                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(13.dp)) {
                            ProfileInfoRow("Mobile number",customer?.optString("phone")?.takeIf{it.isNotBlank()} ?: "Not available")
                            HorizontalDivider(color=QorzLine)
                            ProfileInfoRow("Email address",customer?.optString("email")?.takeIf{it.isNotBlank() && it!="null"} ?: "Not added")
                            HorizontalDivider(color=QorzLine)
                            ProfileInfoRow("Gender",customer?.optString("gender")?.takeIf{it.isNotBlank() && it!="null"}?.replaceFirstChar{it.uppercase()} ?: "Not selected")
                            HorizontalDivider(color=QorzLine)
                            ProfileInfoRow("Date of birth",customer?.optString("date_of_birth")?.takeIf{it.isNotBlank() && it!="null"}?.take(10) ?: "Not added")
                            HorizontalDivider(color=QorzLine)
                            ProfileInfoRow("Customer ID",customer?.optString("customer_code")?.takeIf{it.isNotBlank()} ?: "Loading…")
                        }
                    }
                }
                if(profileEditOpen) {
                    AlertDialog(
                        onDismissRequest={},
                        properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false),
                        title={Text("Edit Profile",fontWeight=FontWeight.Bold,color=QorzInk)},
                        containerColor=Color(0xFFF7F1F8),shape=RoundedCornerShape(28.dp),
                        text={
                            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                Text("Full name (cannot be changed)",fontSize=12.sp,color=QorzMuted)
                                OutlinedTextField(value=customer?.optString("full_name").orEmpty(),onValueChange={},readOnly=true,modifier=Modifier.fillMaxWidth(),singleLine=true)
                                Text("Mobile number *",fontSize=12.sp,color=QorzMuted)
                                OutlinedTextField(value=profilePhoneDraft,onValueChange={profilePhoneDraft=it.filter(Char::isDigit).take(10)},modifier=Modifier.fillMaxWidth(),singleLine=true,leadingIcon={Text("+91")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone))
                                Text("Email address (optional)",fontSize=12.sp,color=QorzMuted)
                                OutlinedTextField(value=profileEmailDraft,onValueChange={profileEmailDraft=it},modifier=Modifier.fillMaxWidth(),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email))
                                Text("Gender *",fontSize=12.sp,color=QorzMuted)
                                Box {
                                    OutlinedButton(onClick={genderMenuOpen=true},modifier=Modifier.fillMaxWidth()) { Text(if(profileGenderDraft.isBlank()) "Select gender" else profileGenderDraft.replaceFirstChar{it.uppercase()},Modifier.weight(1f)); Icon(Icons.Filled.ExpandMore,contentDescription=null) }
                                    DropdownMenu(expanded=genderMenuOpen,onDismissRequest={genderMenuOpen=false}) {
                                        listOf("male" to "Male","female" to "Female","prefer_not_to_say" to "Other").forEach { (value,label) ->
                                            DropdownMenuItem(text={Text(label)},onClick={profileGenderDraft=value;genderMenuOpen=false})
                                        }
                                    }
                                }
                                Text("Date of birth (optional · YYYY-MM-DD)",fontSize=12.sp,color=QorzMuted)
                                OutlinedTextField(value=profileDobDraft,onValueChange={profileDobDraft=it.take(10)},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("YYYY-MM-DD")})
                                Text("If you change your mobile number, it will need to be verified again before it is trusted for login.",fontSize=11.sp,color=QorzMuted,lineHeight=16.sp)
                            }
                        },
                        confirmButton={
                            TextButton(onClick={
                                val phoneDigits=profilePhoneDraft.filter(Char::isDigit).takeLast(10)
                                val email=profileEmailDraft.trim()
                                val gender=profileGenderDraft
                                val dob=profileDobDraft.trim()
                                val oldPhone=customer?.optString("phone").orEmpty().filter(Char::isDigit).takeLast(10)
                                when {
                                    !Regex("^[6-9][0-9]{9}$").matches(phoneDigits) -> message="Enter a valid 10-digit Indian mobile number."
                                    gender !in listOf("male","female","prefer_not_to_say") -> message="Please select your gender."
                                    email.isNotBlank() && !Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email) -> message="Enter a valid email address."
                                    dob.isNotBlank() && !Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(dob) -> message="Enter date of birth as YYYY-MM-DD."
                                    dob.isNotBlank() && runCatching { java.time.LocalDate.parse(dob).isAfter(java.time.LocalDate.now()) }.getOrDefault(true) -> message="Date of birth cannot be in the future."
                                    else -> scope.launch {
                                        loading=true
                                        val payload=JSONObject()
                                            .put("phone","+91$phoneDigits")
                                            .put("phone_verified",if(phoneDigits==oldPhone) customer?.optBoolean("phone_verified",false) ?: false else false)
                                            .put("email",if(email.isBlank()) JSONObject.NULL else email)
                                            .put("gender",gender)
                                            .put("date_of_birth",if(dob.isBlank()) JSONObject.NULL else dob)
                                        val saved=activity.customerPatch("/rest/v1/customers?id=eq.${activity.customerUserId()}",payload)
                                        loading=false
                                        if(saved.ok) {
                                            profileEditOpen=false
                                            message=if(phoneDigits!=oldPhone) "Profile saved. Verify your new mobile number before using it for login." else "Profile updated successfully."
                                            refreshCustomerData()
                                        } else message=saved.message.ifBlank{"Profile update failed. Please try again."}
                                    }
                                }
                            }) { Text("Save Changes",color=QorzOrange,fontWeight=FontWeight.Bold) }
                        },
                        dismissButton={TextButton(onClick={profileEditOpen=false}){Text("Cancel",color=QorzOrange,fontWeight=FontWeight.SemiBold)}}
                    )
                }
            }
            "Support" -> {
                Column(
                    Modifier.fillMaxSize().padding(padding).background(Color.White).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("Contact QORZ", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = QorzInk)
                    Text("Choose how you would like to reach our support team.", fontSize = 14.sp, lineHeight = 21.sp, color = QorzMuted)
                    val supportActions = listOf(
                        Triple(Icons.Filled.Chat, "Chat", "https://wa.me/911169652687?text=Hello%20QORZ%20Support"),
                        Triple(Icons.Filled.Chat, "WhatsApp", "https://wa.me/911169652687"),
                        Triple(Icons.Filled.Email, "Email", "mailto:qorz.india@gmail.com"),
                        Triple(Icons.Filled.Call, "Call", "tel:01169652687")
                    )
                    supportActions.chunked(2).forEach { rowActions ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowActions.forEach { (icon, label, target) ->
                                Surface(
                                    Modifier.weight(1f).height(116.dp).clickable {
                                        val intent = when {
                                            target.startsWith("tel:") -> android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse(target))
                                            target.startsWith("mailto:") -> android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse(target))
                                            else -> android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(target))
                                        }
                                        runCatching { activity.startActivity(intent) }
                                    },
                                    color = Color.White.copy(alpha = .96f), shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, QorzLine), shadowElevation = 2.dp
                                ) {
                                    Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Icon(icon, contentDescription = null, tint = QorzOrange, modifier = Modifier.size(30.dp))
                                        Spacer(Modifier.height(9.dp))
                                        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "Notifications" -> {
                Column(Modifier.fillMaxSize().padding(padding).background(Color.White).verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(13.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)){Text("Notifications",fontSize=25.sp,fontWeight=FontWeight.ExtraBold,color=QorzInk);Text("Your latest booking activity",fontSize=12.sp,color=QorzMuted)}
                        IconButton(onClick={scope.launch{loading=true;refreshCustomerData();loading=false}}){Icon(Icons.Filled.Refresh,contentDescription="Refresh notifications",tint=QorzOrange)}
                    }
                    if(bookings.isEmpty()) {
                        Surface(Modifier.fillMaxWidth(),color=Color.White.copy(alpha=.96f),shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,QorzLine)) {
                            Column(Modifier.fillMaxWidth().padding(26.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                                Icon(Icons.Filled.Notifications,contentDescription=null,tint=QorzOrange,modifier=Modifier.size(40.dp))
                                Text("You're all caught up",fontSize=18.sp,fontWeight=FontWeight.Bold,color=QorzInk)
                                Text("New booking activity will appear here after you book with QORZ.",color=QorzMuted,textAlign=TextAlign.Center,fontSize=13.sp)
                            }
                        }
                    } else bookings.take(30).forEach { booking ->
                        val status=booking.optString("status","pending").replace("_"," ").replaceFirstChar{it.uppercase()}
                        Surface(Modifier.fillMaxWidth().clickable{selectedBooking=booking},color=Color.White.copy(alpha=.96f),shape=RoundedCornerShape(17.dp),border=BorderStroke(1.dp,QorzLine)) {
                            Row(Modifier.padding(15.dp),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                Surface(color=Color(0xFFFFE8D1),shape=RoundedCornerShape(12.dp),modifier=Modifier.size(42.dp)){Box(contentAlignment=Alignment.Center){Icon(Icons.Filled.Notifications,contentDescription=null,tint=QorzOrange)}}
                                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    Text("Booking update · $status",fontWeight=FontWeight.Bold,color=QorzInk,fontSize=14.sp)
                                    Text("${booking.optString("pickup")} → ${booking.optString("dropoff")}",fontSize=12.sp,color=QorzMuted,maxLines=2)
                                    Text("Booking ${booking.optString("booking_code")} · Tap to view details",fontSize=11.sp,color=QorzOrange)
                                }
                            }
                        }
                    }
                }
            }
            else -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) { Text("QORZ", fontSize = 22.sp, fontWeight = FontWeight.Bold); Text(message) }
        }
    }
    if (pinDialogOpen) {
        AlertDialog(
            onDismissRequest={pinDialogOpen=false},
            title={Text("Pin a location")},
            text={
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value=pinLabel,onValueChange={pinLabel=it},modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("Search location")})
                    pinSuggestions.take(4).forEach { p ->
                        TextButton(onClick={pinLabel=p.label; if(pinTarget=="drop"){drop=p.label;dropLat=p.lat;dropLng=p.lon}else{pickup=p.label;pickupLat=p.lat;pickupLng=p.lon};pinDialogOpen=false;activeLocationField=""}) {
                            Text(p.label,color=QorzInk,modifier=Modifier.fillMaxWidth())
                        }
                    }
                    CustomerMapView(Modifier.fillMaxWidth().height(210.dp),Triple(pinLat,pinLng,13.0),null,null,onMapTap = { lat,lon -> pinLat=lat;pinLng=lon })
                    Text("Tap the map to move the pin, or choose a search suggestion.",fontSize=11.sp,color=QorzMuted)
                }
            },
            confirmButton={
                Row {
                    TextButton(onClick={pinDialogOpen=false}){Text("Cancel",color=QorzMuted)}
                    TextButton(onClick={
                        val label=pinLabel.trim().ifBlank{"Pinned location"}
                        if(pinTarget=="drop"){drop=label;dropLat=pinLat;dropLng=pinLng}else{pickup=label;pickupLat=pinLat;pickupLng=pinLng}
                        activeLocationField="";pinDialogOpen=false
                    }){Text("Use this pin",color=QorzOrange,fontWeight=FontWeight.Bold)}
                }
            }
        )
    }
    selectedBooking?.let { b ->
        val status=b.optString("status").lowercase()
        val details=b.optJSONObject("booking_details") ?: JSONObject()
        if(!bookingPopupMinimized) AlertDialog(
            onDismissRequest={},
            properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false),
            title={Text("Trip ${b.optString("booking_code")}",fontWeight=FontWeight.Bold,color=QorzInk)},
            containerColor=Color(0xFFF7F1F8),shape=RoundedCornerShape(28.dp),
            text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(7.dp)){
                Text("Status: ${status.replace("_"," ").replaceFirstChar{it.uppercase()}}",fontWeight=FontWeight.Bold,color=QorzOrange)
                Text("Pickup: ${b.optString("pickup")}")
                Text("Drop: ${b.optString("dropoff")}")
                Text("Estimated fare: ₹${customerDisplayAmount(b.opt("estimated_fare"))}")
                Text("Final amount: ₹${customerDisplayAmount(b.opt("payment_amount")?.takeUnless{it==JSONObject.NULL} ?: b.opt("final_fare"))}")
                val actualKm=listOf("actual_distance_km","trip_distance_km").firstNotNullOfOrNull{key->(details.opt(key)?:b.opt(key))?.takeUnless{it==JSONObject.NULL}?.toString()?.toDoubleOrNull()}
                val started=listOf("trip_started_at","started_at","start_time").firstNotNullOfOrNull{key->(details.optString(key).takeIf{it.isNotBlank()&&it!="null"}?:b.optString(key).takeIf{it.isNotBlank()&&it!="null"})}
                val ended=listOf("trip_completed_at","completed_at","end_time").firstNotNullOfOrNull{key->(details.optString(key).takeIf{it.isNotBlank()&&it!="null"}?:b.optString(key).takeIf{it.isNotBlank()&&it!="null"})}
                if(actualKm!=null) Text("Distance travelled: %.2f km".format(java.util.Locale.US,actualKm))
                if(started!=null&&ended!=null){
                    val duration=runCatching{java.time.Duration.between(java.time.Instant.parse(started),java.time.Instant.parse(ended)).seconds.coerceAtLeast(0)}.getOrNull()
                    if(duration!=null) Text("Trip duration: ${duration/3600} hr ${(duration%3600)/60} min")
                }
                Text("Payment: ${b.optString("payment_status","pending")}")
                if(status in listOf("accepted","driver_arrived","in_progress","ongoing")){
                    Text("Hero: ${details.optString("driver_name").ifBlank{"Assigned"}}",fontWeight=FontWeight.Bold)
                    Text("Vehicle: ${details.optString("driver_vehicle_number").ifBlank{b.optString("vehicle_type")}}")
                    val phone=details.optString("driver_phone").ifBlank{details.optString("hero_phone")}
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        if(phone.isNotBlank() && phone!="null") {
                            TextButton(onClick={activity.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL,android.net.Uri.parse("tel:$phone")))}){Text("Call Hero",color=QorzOrange)}
                            val waPhone=phone.filter(Char::isDigit).let{if(it.startsWith("91"))it else "91$it"}
                            TextButton(onClick={activity.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://wa.me/$waPhone?text="+java.net.URLEncoder.encode("Hello, regarding QORZ booking "+b.optString("booking_code"),"UTF-8"))))}){Text("Chat",color=QorzOrange)}
                        }
                    }
                    val liveLat=details.optDouble("driver_latitude",Double.NaN)
                    val liveLng=details.optDouble("driver_longitude",Double.NaN)
                    if(liveLat.isFinite()&&liveLng.isFinite()){
                        Text("Hero live location",fontWeight=FontWeight.Bold,color=QorzInk)
                        CustomerMapView(Modifier.fillMaxWidth().height(170.dp),Triple(liveLat,liveLng,14.0),null,null)
                    }
                    val eta=details.opt("driver_eta_minutes")?.toString()?.toIntOrNull()
                    val toPickupKm=details.opt("driver_distance_km")?.toString()?.toDoubleOrNull()
                    if(eta!=null||toPickupKm!=null) Text(listOfNotNull(eta?.let{"ETA · $it min"},toPickupKm?.let{"To pickup · %.1f km".format(it)}).joinToString("  ·  "),color=QorzMuted,fontSize=12.sp)
                }
                if(status=="driver_arrived"){
                    Text("Hero reached pickup. Share this OTP only with your Hero to start the trip.",color=QorzMuted)
                    if(tripOtp.isNotBlank()) Text(tripOtp,Modifier.fillMaxWidth(),fontSize=28.sp,fontWeight=FontWeight.ExtraBold,color=QorzOrange,textAlign=TextAlign.Center) else Text("Loading trip OTP…",color=QorzMuted)
                    val elapsed=runCatching{java.time.Duration.between(java.time.Instant.parse(details.optString("driver_arrived_at")),java.time.Instant.now()).seconds.coerceAtLeast(0)}.getOrDefault(0)
                    Text("Waiting: ${elapsed/60} min ${elapsed%60} sec")
                    Text("For cancellation after arrival, contact QORZ Support.",color=Color(0xFFB23A32),fontSize=11.sp)
                }
                if(status=="in_progress") Text("Your trip is in progress. Final trip details will appear when the Hero completes it.")
                if(status=="completed") Text("Final fare: ₹${b.optString("payment_amount",b.optString("estimated_fare"))}")
                if(status=="completed"){
                    val hasFinalFare=b.opt("payment_amount")!=null || b.opt("final_fare")!=null
                    TextButton(onClick={
                        if(!hasFinalFare) message="Final invoice amount is not recorded for this trip yet."
                        else {invoiceBooking=b;invoiceLauncher.launch("QORZ-Invoice-${b.optString("booking_code")}.pdf")}
                    }){Text("Download Invoice PDF",color=QorzOrange,fontWeight=FontWeight.Bold)}
                }
                Text("Booking ID: ${b.optString("id")}",fontSize=10.sp,color=QorzMuted)
            }},
            confirmButton={Row{
                if(status in listOf("requested","searching","accepted","assigned","driver_assigned")) TextButton(onClick={scope.launch{cancelCustomerBookingNative(b);selectedBooking=null}}){Text("Cancel",color=Color(0xFFB23A32))}
                TextButton(onClick={bookingPopupMinimized=true}){Text("Minimize",color=QorzMuted)}
                TextButton(onClick={bookingPopupMinimized=true}){Text("Close",color=QorzOrange)}
            }}
        )
    }
    if(instantSearchBookingId.isNotBlank() && !bookingPopupMinimized){
        val remaining=(60-instantSearchElapsed).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest={},
            properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false),
            title={Text(if(instantSearchExpired)"No Hero accepted yet" else "Finding your Hero",fontWeight=FontWeight.Bold,color=QorzInk)},
            containerColor=Color(0xFFF7F1F8),shape=RoundedCornerShape(28.dp),
            text={Column(verticalArrangement=Arrangement.spacedBy(10.dp),horizontalAlignment=Alignment.CenterHorizontally){
                if(!instantSearchExpired) {
                    val pulse= rememberInfiniteTransition(label="qorzRadar").animateFloat(initialValue=.72f,targetValue=1.12f,animationSpec=infiniteRepeatable(animation=tween(900),repeatMode=RepeatMode.Reverse),label="radarPulse")
                    Box(Modifier.size(116.dp),contentAlignment=Alignment.Center){
                        listOf(112.dp,82.dp,52.dp).forEachIndexed{index,size->Surface(Modifier.size(size).scale(pulse.value),shape=CircleShape,color=QorzOrange.copy(alpha=.06f+index*.025f),border=BorderStroke(1.dp,QorzOrange.copy(alpha=.35f))){}
                        }
                        Surface(Modifier.size(34.dp),shape=CircleShape,color=QorzOrange,shadowElevation=8.dp){Box(contentAlignment=Alignment.Center){Icon(Icons.Filled.Search,contentDescription=null,tint=Color.White)}}
                    }
                    Text("SCANNING NEARBY HEROES",fontSize=11.sp,fontWeight=FontWeight.ExtraBold,letterSpacing=1.sp,color=QorzOrange)
                }
                Text(if(instantSearchExpired)"No eligible Hero accepted this request within 60 seconds. Try again or cancel without a fee." else "QORZ is contacting eligible nearby Heroes for your booking.",textAlign=TextAlign.Center,color=QorzMuted)
                Text("Booking: ${bookings.firstOrNull{it.optString("id")==instantSearchBookingId}?.optString("booking_code") ?: instantSearchBookingId.take(8)}",fontSize=11.sp)
                Text(if(instantSearchExpired)"Search time completed" else "Time remaining: ${remaining}s",fontWeight=FontWeight.Bold,color=QorzOrange)
            }},
            confirmButton={Row{
                if(instantSearchExpired) TextButton(onClick={
                    val id=instantSearchBookingId
                    scope.launch{
                        val current=bookings.firstOrNull{it.optString("id")==id}
                        if(current!=null){
                            val d=JSONObject(current.optJSONObject("booking_details")?.toString() ?: "{}")
                                .put("search_started_at",java.time.Instant.now().toString())
                                .put("search_retry_count",(current.optJSONObject("booking_details")?.optInt("search_retry_count") ?: 0)+1)
                            val retry=activity.customerPatch("/rest/v1/bookings?id=eq.$id&user_id=eq.$userId&status=in.(requested,searching)",JSONObject().put("status","requested").put("booking_details",d))
                            if(retry.ok){instantSearchStartedAt=System.currentTimeMillis();instantSearchElapsed=0;instantSearchExpired=false;activity.dispatchCustomerBooking(id)}else message=retry.message
                        }
                    }
                }){Text("Try Again",color=QorzOrange)}
                TextButton(onClick={bookingPopupMinimized=true}){Text("Minimize",color=QorzMuted)}
                TextButton(onClick={
                    val current=bookings.firstOrNull{it.optString("id")==instantSearchBookingId}
                    if(current!=null) scope.launch{cancelCustomerBookingNative(current)}
                    instantSearchBookingId=""
                }){Text("Cancel",color=Color(0xFFB23A32))}
            }}
        )
    }
}


private data class CustomerPlace(val label: String, val lat: Double, val lon: Double, val city: String = "", val state: String = "")

private fun customerNormalizePlace(value: String): String = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").trim().lowercase(java.util.Locale.ROOT)
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ").replace(Regex("\\s+"), " ")

private fun customerIsCityTrip(
    pickupLat: Double?, pickupLng: Double?, pickupCity: String, pickupState: String,
    dropLat: Double?, dropLng: Double?, dropCity: String, dropState: String
): Boolean {
    if (pickupLat == null || pickupLng == null || dropLat == null || dropLng == null) return true
    val pState = customerNormalizePlace(pickupState); val dState = customerNormalizePlace(dropState)
    if (pState.isNotBlank() && dState.isNotBlank() && pState != dState) return false
    fun canonical(value: String): String {
        val city = customerNormalizePlace(value)
        return if (city in setOf("bengaluru", "bangalore", "bengaluru urban", "bangalore urban")) "bengaluru" else city
    }
    val pCity = canonical(pickupCity); val dCity = canonical(dropCity)
    val bengaluru = pickupLat in 12.70..13.30 && pickupLng in 77.25..77.95 && dropLat in 12.70..13.30 && dropLng in 77.25..77.95
    if (bengaluru || (pCity == "bengaluru" && dCity == "bengaluru")) return true
    if (pCity.isNotBlank() && dCity.isNotBlank() && pCity != dCity) return false
    val lat1 = Math.toRadians(pickupLat); val lat2 = Math.toRadians(dropLat)
    val dLat = Math.toRadians(dropLat - pickupLat); val dLon = Math.toRadians(dropLng - pickupLng)
    val a = kotlin.math.sin(dLat / 2).let { it * it } + kotlin.math.cos(lat1) * kotlin.math.cos(lat2) * kotlin.math.sin(dLon / 2).let { it * it }
    val straightKm = 6371.0 * 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1.0 - a))
    return straightKm <= 35.0
}

private suspend fun customerExecuteSearch(request: Request): okhttp3.Response = suspendCancellableCoroutine { continuation ->
    val call = customerHttp.newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : okhttp3.Callback {
        override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }
        override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
            if (continuation.isActive) continuation.resume(response) else response.close()
        }
    })
}

private suspend fun customerPhotonSearch(query: String, nearLat: Double? = null, nearLng: Double? = null, sortPickupNear: Boolean = false, context: android.content.Context? = null): List<CustomerPlace> = withContext(Dispatchers.IO) {
    val cleanQuery = query.trim()
    if (cleanQuery.length < 3) return@withContext emptyList()
    try {
        // Keep the same Photon query semantics as Website main/app/page.tsx.
        // Crucially, use cancellable OkHttp calls so each new keystroke aborts
        // the previous network request just as the website AbortController does.
        val near = if (nearLat != null && nearLng != null) "&lat=$nearLat&lon=$nearLng" else ""
        val collected = linkedMapOf<String, CustomerPlace>()

        suspend fun fetchPhoton(searchText: String, limit: Int, useLocationBias: Boolean) {
            val requestNear = if (useLocationBias) near else ""
            val url = "https://photon.komoot.io/api/?q=${java.net.URLEncoder.encode(searchText, "UTF-8")}&limit=$limit&lang=en$requestNear"
            val request = Request.Builder().url(url).header("Accept", "application/json")
                .header("User-Agent", "QORZ-Customer-Android/1.0 (https://qorz.in)").get().build()
            customerExecuteSearch(request).use { response ->
                if (!response.isSuccessful) {
                    Log.w("QORZ_PLACE_SEARCH", "Photon HTTP ${response.code} for query=$searchText")
                    return
                }
                val features = JSONObject(response.body?.string().orEmpty()).optJSONArray("features") ?: org.json.JSONArray()
                for (i in 0 until features.length()) {
                    val feature = features.optJSONObject(i) ?: continue
                    val props = feature.optJSONObject("properties") ?: JSONObject()
                    val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                    val lon = coords.optDouble(0, Double.NaN)
                    val lat = coords.optDouble(1, Double.NaN)
                    if (!lat.isFinite() || !lon.isFinite() || lat !in 6.0..38.5 || lon !in 68.0..97.5) continue
                    // Match the website: use India coordinate bounds only. Photon country metadata can be absent or inconsistent.
                    val city = props.optString("city").ifBlank {
                        props.optString("town").ifBlank {
                            props.optString("village").ifBlank {
                                props.optString("municipality").ifBlank {
                                    props.optString("locality").ifBlank { props.optString("district") }
                                }
                            }
                        }
                    }
                    val state = props.optString("state")
                    val name = props.optString("name").ifBlank {
                        props.optString("street").ifBlank {
                            props.optString("postcode").ifBlank { city.ifBlank { "Location" } }
                        }
                    }
                    val label = listOf(name, city, state).filter { it.isNotBlank() }.distinct().joinToString(", ")
                    if (label.isNotBlank()) collected.putIfAbsent(label.trim().lowercase(), CustomerPlace(label, lat, lon, city, state))
                }
            }
        }

        // Nationwide search must not let the current GPS location hide matches elsewhere in India.
        // Use an unbiased query first and retrieve enough candidates for common short prefixes.
        fetchPhoton(cleanQuery, 50, false)
        currentCoroutineContext().ensureActive()

        // Last Photon retry explicitly scopes the phrase to India, also unbiased.
        if (collected.isEmpty()) {
            fetchPhoton("$cleanQuery, India", 100, false)
            currentCoroutineContext().ensureActive()
        }

        // Nominatim fallback: try the exact typed text and an India-qualified
        // variant. Some place names resolve only when the country is explicit.
        if (collected.isEmpty()) {
            for (searchText in listOf(cleanQuery, "$cleanQuery, India").distinct()) {
                val encoded = java.net.URLEncoder.encode(searchText, "UTF-8")
                val url = "https://nominatim.openstreetmap.org/search?q=$encoded&format=jsonv2&addressdetails=1&countrycodes=in&limit=20"
                val request = Request.Builder().url(url).header("Accept", "application/json")
                    .header("User-Agent", "QORZ-Customer-Android/1.0 (https://qorz.in)").get().build()
                customerExecuteSearch(request).use { response ->
                    if (response.isSuccessful) {
                        val rows = org.json.JSONArray(response.body?.string().orEmpty())
                        Log.i("QORZ_PLACE_SEARCH", "Nominatim query=$searchText results=${rows.length()}")
                        for (i in 0 until rows.length()) {
                            val row = rows.optJSONObject(i) ?: continue
                            val lat = row.optString("lat").toDoubleOrNull() ?: continue
                            val lon = row.optString("lon").toDoubleOrNull() ?: continue
                            if (lat !in 6.0..38.5 || lon !in 68.0..97.5) continue
                            val address = row.optJSONObject("address") ?: JSONObject()
                            val city = address.optString("city").ifBlank {
                                address.optString("town").ifBlank {
                                    address.optString("village").ifBlank {
                                        address.optString("municipality").ifBlank {
                                            address.optString("suburb").ifBlank { address.optString("county") }
                                        }
                                    }
                                }
                            }
                            val state = address.optString("state")
                            val name = row.optString("name").ifBlank {
                                address.optString("road").ifBlank { row.optString("display_name").substringBefore(",") }
                            }
                            val label = listOf(name, city, state).filter { it.isNotBlank() }.distinct().joinToString(", ")
                            if (label.isNotBlank()) collected.putIfAbsent(label.trim().lowercase(), CustomerPlace(label, lat, lon, city, state))
                        }
                    } else Log.w("QORZ_PLACE_SEARCH", "Nominatim HTTP ${response.code} for query=$searchText")
                }
                currentCoroutineContext().ensureActive()
                if (collected.isNotEmpty()) break
            }
        }

        // Android platform geocoder is a final independent provider. This avoids
        // depending on Photon/Nominatim availability for common Indian place names.
        if (collected.isEmpty() && context != null && Geocoder.isPresent()) {
            for (searchText in listOf("$cleanQuery, India", cleanQuery).distinct()) {
                currentCoroutineContext().ensureActive()
                try {
                    @Suppress("DEPRECATION")
                    val addresses = Geocoder(context, Locale.ENGLISH).getFromLocationName(searchText, 12).orEmpty()
                    Log.i("QORZ_PLACE_SEARCH", "Android Geocoder query=$searchText results=${addresses.size}")
                    for (address in addresses) {
                        val lat = address.latitude
                        val lon = address.longitude
                        if (lat !in 6.0..38.5 || lon !in 68.0..97.5) continue
                        val city = address.locality ?: address.subAdminArea ?: address.subLocality ?: ""
                        val state = address.adminArea ?: ""
                        val name = address.featureName ?: address.thoroughfare ?: city.ifBlank { "Location" }
                        val label = listOf(name, city, state).filter { it.isNotBlank() }.distinct().joinToString(", ")
                        if (label.isNotBlank()) collected.putIfAbsent(label.trim().lowercase(), CustomerPlace(label, lat, lon, city, state))
                    }
                } catch (e: Exception) {
                    Log.w("QORZ_PLACE_SEARCH", "Android Geocoder failed for query=$searchText", e)
                }
                if (collected.isNotEmpty()) break
            }
        }

        currentCoroutineContext().ensureActive()
        val places = collected.values.toList()
        if (sortPickupNear && nearLat != null && nearLng != null) {
            fun distance(p: CustomerPlace): Double {
                val lat1 = Math.toRadians(nearLat)
                val dLat = Math.toRadians(p.lat - nearLat)
                val dLon = Math.toRadians(p.lon - nearLng)
                val a = kotlin.math.sin(dLat / 2).let { it * it } +
                    kotlin.math.cos(lat1) * kotlin.math.cos(Math.toRadians(p.lat)) * kotlin.math.sin(dLon / 2).let { it * it }
                return 6371.0 * 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1.0 - a))
            }
            places.sortedBy { distance(it) }.take(8)
        } else places.take(8)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("QORZ_PLACE_SEARCH", "Location search failed for query=$cleanQuery", e)
        emptyList()
    }
}

private suspend fun customerPhotonReverseGeocode(lat: Double, lon: Double): CustomerPlace? = withContext(Dispatchers.IO) {
    try {
        val request = Request.Builder().url("https://photon.komoot.io/reverse?lat=$lat&lon=$lon&lang=en").header("Accept", "application/json").get().build()
        customerHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val feature = JSONObject(response.body?.string().orEmpty()).optJSONArray("features")?.optJSONObject(0) ?: return@withContext null
            val props = feature.optJSONObject("properties") ?: JSONObject()
            val city = props.optString("city").ifBlank { props.optString("town").ifBlank { props.optString("village").ifBlank { props.optString("municipality").ifBlank { props.optString("locality").ifBlank { props.optString("district") } } } } }
            val state = props.optString("state")
            val name = props.optString("name").ifBlank { props.optString("street").ifBlank { props.optString("suburb").ifBlank { "Current location" } } }
            CustomerPlace(listOf(name, city, state).filter { it.isNotBlank() }.distinct().joinToString(", "), lat, lon, city, state)
        }
    } catch (_: Exception) { null }
}

private data class CustomerRoadRoute(val distanceKm: Double, val etaMinutes: Int, val coordinates: List<Pair<Double, Double>>)

private suspend fun customerRoadRoute(pickupLat: Double, pickupLng: Double, dropLat: Double, dropLng: Double): CustomerRoadRoute? = withContext(Dispatchers.IO) {
    try {
        val url = "https://router.project-osrm.org/route/v1/driving/$pickupLng,$pickupLat;$dropLng,$dropLat?overview=full&geometries=geojson"
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        customerHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val routes = JSONObject(response.body?.string().orEmpty()).optJSONArray("routes") ?: return@withContext null
            val route = routes.optJSONObject(0) ?: return@withContext null
            val metres = route.optDouble("distance", 0.0)
            val points = route.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@withContext null
            val coordinates = (0 until points.length()).mapNotNull { index ->
                val point = points.optJSONArray(index) ?: return@mapNotNull null
                val lon = point.optDouble(0, Double.NaN)
                val lat = point.optDouble(1, Double.NaN)
                if (lat.isFinite() && lon.isFinite()) Pair(lat, lon) else null
            }
            if (metres <= 0 || coordinates.size < 2) null
            else CustomerRoadRoute(metres / 1000.0, (route.optDouble("duration", 0.0) / 60.0).toInt(), coordinates)
        }
    } catch (_: Exception) { null }
}

@Composable
private fun CustomerHomeScreen(activity: CustomerMainActivity, userId: String, modifier: Modifier = Modifier, customerVerified: Boolean) {
    var pickup by remember { mutableStateOf("") }
    var drop by remember { mutableStateOf("") }
    var pickupPlace by remember { mutableStateOf<CustomerPlace?>(null) }
    var dropPlace by remember { mutableStateOf<CustomerPlace?>(null) }
    var savedPlaces by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var service by remember { mutableStateOf("cab") }
    var schedule by remember { mutableStateOf("Instant") }
    var ac by remember { mutableStateOf("Non-AC") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var mapCenter by remember { mutableStateOf(Triple(12.9716,77.5946,11.5)) }
    val scope = rememberCoroutineScope()

    suspend fun loadSaved() {
        if (userId.isBlank()) return
        loading = true
        val result = activity.customerGet("/rest/v1/customer_saved_locations?select=id,label,place&user_id=eq.$userId&order=created_at.asc")
        if (result.ok) {
            val rows = result.body.optJSONArray("rows")
            savedPlaces = (0 until (rows?.length() ?: 0)).mapNotNull { i ->
                val row=rows?.optJSONObject(i) ?: return@mapNotNull null
                val p=row.optJSONObject("place") ?: return@mapNotNull null
                val label=p.optString("label").ifBlank { row.optString("label") }
                val lat=p.optDouble("lat",Double.NaN); val lon=p.optDouble("lon",Double.NaN)
                if(label.isBlank() || !lat.isFinite() || !lon.isFinite()) null else CustomerPlace(label,lat,lon)
            }
        } else message=result.message.ifBlank { "Could not load saved locations from your QORZ account." }
        loading=false
    }
    suspend fun savePlace(place: CustomerPlace) {
        if(userId.isBlank()) { message="Please sign in to save locations."; return }
        val p=JSONObject().put("label",place.label).put("lat",place.lat).put("lon",place.lon)
        val body=JSONObject().put("user_id",userId).put("label",place.label).put("place",p)
        val result=activity.customerPost("/rest/v1/customer_saved_locations",body)
        if(result.ok) { loadSaved(); message="Location saved to your QORZ account." }
        else message=result.message.ifBlank { "Supabase could not save this location." }
    }
    LaunchedEffect(userId) { loadSaved() }

    Column(modifier.background(Color.White).verticalScroll(rememberScrollState()).padding(15.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Where would you like to go?", color=QorzInk, fontSize=23.sp, fontWeight=FontWeight.ExtraBold)
        Surface(color=Color.White, shape=RoundedCornerShape(20.dp), border=BorderStroke(1.dp,QorzLine)) {
            Column(Modifier.padding(12.dp), verticalArrangement=Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(value=pickup,onValueChange={pickup=it;pickupPlace=null},modifier=Modifier.fillMaxWidth(),label={Text("Pickup location")},singleLine=true)
                OutlinedTextField(value=drop,onValueChange={drop=it;dropPlace=null},modifier=Modifier.fillMaxWidth(),label={Text("Destination")},singleLine=true)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Saved locations",modifier=Modifier.weight(1f),fontWeight=FontWeight.Bold,color=QorzInk)
                    TextButton(onClick={scope.launch { loadSaved() }}) { Text("Refresh",color=QorzOrange) }
                }
                if(loading) CircularProgressIndicator(Modifier.size(18.dp),color=QorzOrange,strokeWidth=2.dp)
                if(savedPlaces.isEmpty() && !loading) Text("No saved locations in your account.",color=QorzMuted,fontSize=12.sp)
                savedPlaces.forEach { place ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Filled.Bookmark,contentDescription=null,tint=QorzOrange)
                        Text(place.label,modifier=Modifier.weight(1f).padding(start=7.dp),fontSize=12.sp,color=QorzInk)
                        TextButton(onClick={pickup=place.label;pickupPlace=place;mapCenter=Triple(place.lat,place.lon,14.0)}) { Text("Pickup",color=QorzOrange) }
                        TextButton(onClick={drop=place.label;dropPlace=place;mapCenter=Triple(place.lat,place.lon,14.0)}) { Text("Drop",color=QorzOrange) }
                    }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    pickupPlace?.let { p -> OutlinedButton(onClick={scope.launch { savePlace(p) }},modifier=Modifier.weight(1f)) { Text("Save pickup") } }
                    dropPlace?.let { p -> OutlinedButton(onClick={scope.launch { savePlace(p) }},modifier=Modifier.weight(1f)) { Text("Save drop") } }
                }
                if(message.isNotBlank()) Text(message,color=QorzMuted,fontSize=11.sp)
            }
        }
        Surface(color=Color.White,shape=RoundedCornerShape(18.dp),border=BorderStroke(1.dp,QorzLine)) {
            Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Text("QORZ Map",fontWeight=FontWeight.Bold,color=QorzInk)
                CustomerMapView(Modifier.fillMaxWidth().height(230.dp),mapCenter,pickupPlace,dropPlace)
                Text("MapLibre · OpenFreeMap · OpenStreetMap contributors",fontSize=9.sp,color=QorzMuted)
            }
        }
        Surface(color=Color.White,shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,QorzLine)) {
            Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Select a QORZ service",fontWeight=FontWeight.Bold,color=QorzInk)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                    HomeServiceTile("Book a Cab",R.drawable.bookacab_icon_new,service=="cab",{service="cab"},Modifier.weight(1f))
                    HomeServiceTile("Book a Driver",R.drawable.bookadriver_icon_new,service=="driver",{service="driver"},Modifier.weight(1f))
                    HomeServiceTile("Cab Rentals",R.drawable.cabrentals_new_icon,service=="rental",{service="rental"},Modifier.weight(1f))
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    HomeChoiceGroup(Modifier.weight(1f),listOf("Instant","Advance"),schedule){schedule=it}
                    if(service!="driver") HomeChoiceGroup(Modifier.weight(1f),listOf("AC","Non-AC"),ac){ac=it}
                }
                if(customerVerified) Text("Mobile number verified successfully.",color=Color(0xFF287A43),fontSize=12.sp)
            }
        }
    }
}

@Composable
private fun HomeServiceTile(
    label: String,
    image: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color(0xFFFFF4E9) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Image(
            painter = painterResource(image),
            contentDescription = label,
            modifier = Modifier.fillMaxWidth().height(88.dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit
        )
        Text(label, color = QorzInk, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun HomeChoiceGroup(
    modifier: Modifier = Modifier,
    options: List<String>,
    selected: String,
    onSelected: (String) -> Unit
) {
    Surface(
        modifier = modifier.height(58.dp),
        color = Color(0xFFFFF9F1),
        shape = RoundedCornerShape(17.dp),
        border = BorderStroke(1.dp, Color(0xFFEFE2D6))
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { option ->
                val active = option == selected
                Surface(
                    modifier = Modifier.weight(1f).fillMaxHeight().clickable { onSelected(option) },
                    color = if (active) QorzOrange else Color.Transparent,
                    shape = RoundedCornerShape(13.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            option,
                            color = if (active) Color.White else QorzMuted,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
@Composable
private fun HomeServiceImageTile(label: String, image: Int, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier = modifier.height(124.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Image(
            painter = painterResource(image),
            contentDescription = label,
            modifier = Modifier.fillMaxWidth().weight(1f)
                .scale(if (pressed) 0.97f else 1f)
                .clip(RoundedCornerShape(12.dp))
                .then(if (selected) Modifier.border(2.dp, Color(0xFF299B61), RoundedCornerShape(12.dp)) else Modifier),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit
        )
        Text(label, color = QorzInk, fontWeight = FontWeight.Bold, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HomeSegment(modifier: Modifier, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Surface(modifier = modifier.height(66.dp), color = Color(0xFFFFFAF0), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, QorzLine)) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            options.forEach { option ->
                Surface(
                    modifier = Modifier.weight(1f).fillMaxHeight().clickable { onSelect(option) },
                    color = if (selected == option) QorzOrange else Color.Transparent,
                    shape = RoundedCornerShape(17.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(option, color = if (selected == option) Color.White else QorzMuted, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrustFeatureCard(image: Int, title: String, description: String) {
    Surface(Modifier.fillMaxWidth(), color = Color.White, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, QorzLine), shadowElevation = 1.dp) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painter = painterResource(image), contentDescription = title, modifier = Modifier.size(80.dp).clip(RoundedCornerShape(16.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, color = QorzInk, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text(description, color = QorzMuted, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
    }
}

@Composable
private fun CustomerLocationInput(label: String, value: String, onValue: (String) -> Unit, trailing: @Composable () -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, QorzLine)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 5.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.LocationOn, contentDescription = "Pin location", tint = if (label == "Pickup") Color(0xFF299B61) else QorzOrange)
            Spacer(Modifier.width(8.dp))
            BasicTextField(value = value, onValueChange = onValue, modifier = Modifier.weight(1f).padding(vertical = 15.dp), singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = QorzInk, fontSize = 14.sp),
                decorationBox = { inner -> Box { if (value.isEmpty()) Text("Enter $label location", color = QorzMuted, fontSize = 14.sp); inner() } })
            trailing()
        }
    }
}

@Composable
private fun CustomerMapView(modifier: Modifier = Modifier, center: Triple<Double,Double,Double>, pickup: CustomerPlace?, drop: CustomerPlace?, routeGeometry: List<Pair<Double, Double>> = emptyList(), onMapTap: ((Double, Double) -> Unit)? = null) {
    val context=LocalContext.current
    val mapView=remember {
        org.maplibre.android.MapLibre.getInstance(context)
        org.maplibre.android.maps.MapView(context).apply { onCreate(null) }
    }
    AndroidView(factory={mapView},modifier=modifier,update={ view ->
        view.getMapAsync { map ->
            map.setStyle("https://tiles.openfreemap.org/styles/liberty") {
                map.clear()
                map.cameraPosition=org.maplibre.android.camera.CameraPosition.Builder()
                    .target(org.maplibre.android.geometry.LatLng(center.first,center.second)).zoom(center.third).build()
                pickup?.let { map.addMarker(org.maplibre.android.annotations.MarkerOptions().position(org.maplibre.android.geometry.LatLng(it.lat,it.lon)).title("Pickup")) }
                drop?.let { map.addMarker(org.maplibre.android.annotations.MarkerOptions().position(org.maplibre.android.geometry.LatLng(it.lat,it.lon)).title("Destination")) }
                map.addOnMapClickListener { point -> onMapTap?.invoke(point.latitude, point.longitude); true }
                if (routeGeometry.size > 1) {
                    val routePoints = org.maplibre.android.annotations.PolylineOptions()
                    routeGeometry.forEach { (lat, lon) ->
                        routePoints.add(org.maplibre.android.geometry.LatLng(lat, lon))
                    }
                    map.addPolyline(routePoints.color(android.graphics.Color.rgb(255,107,0)).width(4f))
                }
            }
        }
    })
    DisposableEffect(mapView) { mapView.onStart(); onDispose { mapView.onStop(); mapView.onDestroy() } }
}


// Customer app profile information component.
@Composable
private fun ProfileInfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontSize = 11.sp, color = QorzMuted, fontWeight = FontWeight.Medium)
        Text(value, fontSize = 14.sp, color = QorzInk, fontWeight = FontWeight.SemiBold)
    }
}


@Composable
private fun MenuDetailIntro(title: String, description: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).animateContentSize(tween(260)), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = QorzInk)
        Text(description, fontSize = 13.sp, lineHeight = 19.sp, color = QorzMuted)
    }
}

@Composable
private fun MenuDetailCard(title: String, description: String) {
    Surface(
        Modifier.fillMaxWidth(),
        color = Color(0xFFFFFAF4),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFFF1E2D5)),
        shadowElevation = 1.dp
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = QorzInk)
            Text(description, fontSize = 12.sp, lineHeight = 18.sp, color = QorzMuted)
        }
    }
}

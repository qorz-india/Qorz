package `in`.qorz.hero

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val QORZ_API = "https://hero.qorz.in"
private val CanvasCream = Color.White
private val CardWhite = Color.White
private val Ink = Color(0xFF4B3028)
private val Muted = Color(0xFF8A7469)
private val Orange = Color(0xFFE76523)
private val Line = Color(0xFFEADCCD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.WHITE
        window.navigationBarColor = android.graphics.Color.WHITE
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContent { QorzHeroApp() }
    }

    private fun securePrefs() = EncryptedSharedPreferences.create(
        this, "qorz_partner_secure_session",
        MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun savePartnerSession(accessToken: String, refreshToken: String, userId: String) {
        securePrefs().edit().putString("access_token", accessToken)
            .putString("refresh_token", refreshToken).putString("user_id", userId).apply()
    }

    fun partnerAccessToken(): String = securePrefs().getString("access_token", "").orEmpty()
    fun clearPartnerSession() { securePrefs().edit().clear().apply() }
}

private data class ApiResult(val ok: Boolean, val body: JSONObject, val message: String)

private suspend fun getQorz(path: String, accessToken: String): ApiResult = withContext(Dispatchers.IO) {
    val connection = (URL("$QORZ_API$path").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 20000
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Authorization", "Bearer $accessToken")
        setRequestProperty("Cache-Control", "no-store")
    }
    try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        ApiResult(code in 200..299, json, json.optString("error").ifBlank { "Request failed ($code)." })
    } finally { connection.disconnect() }
}

private suspend fun postQorz(path: String, payload: JSONObject): ApiResult = withContext(Dispatchers.IO) {
    val connection = (URL("$QORZ_API$path").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15000
        readTimeout = 20000
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Cache-Control", "no-store")
    }
    try {
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        ApiResult(code in 200..299, json, json.optString("error").ifBlank { "Request failed ($code)." })
    } finally { connection.disconnect() }
}

@Composable
private fun QorzHeroApp() {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity
    var showSplash by remember { mutableStateOf(true) }
    var showDashboard by remember { mutableStateOf(activity.partnerAccessToken().isNotBlank()) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1000); showSplash = false }
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Orange, onPrimary = Color.White,
        background = CanvasCream, surface = CardWhite, onSurface = Ink
    )) {
        Surface(Modifier.fillMaxSize(), color = CanvasCream) {
            when {
                showSplash -> SplashScreen()
                showDashboard -> PartnerDashboardScreen(
                    onLogout = { activity.clearPartnerSession(); showDashboard = false }
                )
                else -> PartnerLoginScreen(onLoginSuccess = { showDashboard = true })
            }
        }
    }
}

@Composable
private fun BrandLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.qorz_main_logo),
        contentDescription = "QORZ",
        modifier = modifier.width(100.dp).height(122.dp)
    )
}

@Composable
private fun SplashScreen() {
    Box(Modifier.fillMaxSize().background(CanvasCream), contentAlignment = Alignment.Center) {
        BrandLogo()
    }
}

@Composable
private fun PartnerDashboardScreen(onLogout: () -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    var partner by remember { mutableStateOf<JSONObject?>(null) }

    suspend fun loadDashboard() {
        loading = true
        message = ""
        try {
            val result = getQorz("/api/partner/native-dashboard", activity.partnerAccessToken())
            if (result.ok) {
                partner = result.body.optJSONObject("partner")
                if (partner == null) message = "Dashboard data was empty. Please retry."
            } else {
                message = result.message
                if (result.message.contains("Session expired", ignoreCase = true) ||
                    result.message.contains("sign-in required", ignoreCase = true)) onLogout()
            }
        } catch (e: Exception) {
            message = e.message ?: "Could not load dashboard."
        } finally { loading = false }
    }

    LaunchedEffect(Unit) { loadDashboard() }
    val p = partner
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF7F7F7)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("QORZ PARTNER", color = Orange, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                Text("Dashboard", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onLogout) { Text("LOG OUT", color = Orange, fontWeight = FontWeight.Bold) }
        }
        if (loading) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Orange)
            }
        } else if (p != null) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Welcome", color = Muted, fontSize = 13.sp)
                Text(p.optString("name", "QORZ Partner"), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(p.optString("phone"), color = Muted, fontSize = 14.sp)
                HorizontalDivider(color = Line)
                Text("ACCOUNT STATUS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(p.optString("approvalStatus", "pending").replaceFirstChar { it.uppercase() }, color = if (p.optString("approvalStatus") == "approved") Color(0xFF287A43) else Orange, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Application: " + p.optString("applicationStatus", "pending").replace('_', ' '), color = Muted, fontSize = 13.sp)
                if (p.optBoolean("isBlocked") || !p.optBoolean("isActive", true)) {
                    Text("Your account is currently restricted. Please contact QORZ support.", color = Color(0xFFB23A32), fontSize = 13.sp)
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("VEHICLE DETAILS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(p.optString("vehicleType").ifBlank { "Vehicle details pending" }, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(p.optString("vehicleNumber").ifBlank { "Vehicle number not added" }, color = Muted, fontSize = 14.sp)
                if (p.optString("gearType").isNotBlank()) Text("Transmission: " + p.optString("gearType"), color = Muted, fontSize = 13.sp)
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("WALLET BALANCE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("₹" + String.format("%.2f", p.optDouble("walletBalance", 0.0)), color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text(p.optString("walletCurrency", "INR"), color = Muted, fontSize = 12.sp)
            }
            Button(onClick = { scope.launch { loadDashboard() } }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Orange)) {
                Text("REFRESH DETAILS", color = Color.White, fontWeight = FontWeight.Bold)
            }
        } else {
            Text(message.ifBlank { "Partner dashboard could not be loaded." }, color = Color(0xFFB23A32), fontSize = 14.sp)
            Button(onClick = { scope.launch { loadDashboard() } }, colors = ButtonDefaults.buttonColors(containerColor = Orange)) { Text("TRY AGAIN") }
        }
    }
}

@Composable
private fun PartnerLoginScreen(onLoginSuccess: () -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var registerMode by remember { mutableStateOf(false) }
    var phoneChecked by remember { mutableStateOf(false) }
    var isRegistered by remember { mutableStateOf<Boolean?>(null) }

    fun request(path: String, values: JSONObject, onSuccess: (JSONObject) -> Unit) {
        scope.launch {
            busy = true
            error = ""
            try {
                val result = postQorz(path, values)
                if (!result.ok) error = result.message else onSuccess(result.body)
            } catch (e: Exception) {
                error = e.message ?: "Network error. Please try again."
            } finally { busy = false }
        }
    }

    Box(
        Modifier.fillMaxSize().background(CanvasCream).imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF0DFD1)),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BrandLogo(Modifier.align(Alignment.CenterHorizontally))
                    Text(
                        "QORZ DRIVER & PARTNER APP",
                        fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp, color = Color(0xFFB65C39)
                    )
                    Text(
                        if (registerMode) "Create Partner Account" else "Partner Login",
                        fontSize = 28.sp, lineHeight = 33.sp,
                        fontWeight = FontWeight.Bold, color = Ink
                    )
                    Text(
                        if (registerMode)
                            "Create your QORZ Partner account with your WhatsApp number. Name, email, vehicle number, driving licence and documents can all be added later."
                        else "Log in to your existing QORZ Partner account using your registered WhatsApp number.",
                        fontSize = 14.sp, lineHeight = 21.sp, color = Muted
                    )
                    Text("Mobile number", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                    Row(
                        Modifier.fillMaxWidth().height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("+91", Modifier.padding(start = 14.dp, end = 10.dp), color = Ink, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.width(1.dp).height(24.dp).background(Line))
                        androidx.compose.foundation.text.BasicTextField(
                            value = phone,
                            onValueChange = {
                                phone = it.filter(Char::isDigit).take(10)
                                error = ""; phoneChecked = false; isRegistered = null; otpSent = false; otp = ""
                            },
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            textStyle = androidx.compose.ui.text.TextStyle(color = Ink, fontSize = 15.sp),
                            decorationBox = { inner ->
                                if (phone.isEmpty()) Text("10-digit mobile number", color = Muted, fontSize = 14.sp)
                                inner()
                            }
                        )
                    }
                    AnimatedVisibility(otpSent) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("6-digit WhatsApp OTP", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                            OutlinedTextField(
                                value = otp,
                                onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                placeholder = { Text("Enter OTP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Orange, unfocusedBorderColor = Line
                                )
                            )
                        }
                    }
                    Button(
                        onClick = {
                            when {
                                !phoneChecked -> request(
                                    "/api/auth/phone-lookup",
                                    JSONObject().put("phone", phone).put("accountType", "partner")
                                ) { result ->
                                    isRegistered = result.optBoolean("registered", false)
                                    phoneChecked = true
                                    val canContinue = if (registerMode) isRegistered == false else isRegistered == true
                                    if (!canContinue) {
                                        error = if (registerMode)
                                            "This number is already registered. Please use Partner Login."
                                        else
                                            "This number is not registered. Tap Create Partner Account below to sign up."
                                    } else {
                                        request(
                                            "/api/partner/whatsapp-otp/send",
                                            JSONObject().put("phone", phone)
                                        ) {
                                            otpSent = true
                                            otp = ""
                                            error = "6-digit WhatsApp OTP sent. Enter it below."
                                        }
                                    }
                                }
                                !otpSent -> {
                                    if ((!registerMode && isRegistered != true) || (registerMode && isRegistered == true)) {
                                        error = if (registerMode)
                                            "This number is already registered. Please use Partner Login."
                                        else
                                            "This number is not registered. Tap Create Partner Account below to sign up."
                                    } else request(
                                        "/api/partner/whatsapp-otp/send",
                                        JSONObject().put("phone", phone)
                                    ) {
                                        otpSent = true; otp = ""
                                        error = "6-digit WhatsApp OTP sent. Enter it below."
                                    }
                                }
                                else -> request(
                                    "/api/partner/whatsapp-otp/verify",
                                    JSONObject().put("phone", phone).put("otp", otp)
                                ) { result ->
                                    val session = result.optJSONObject("session")
                                    val access = session?.optString("access_token").orEmpty()
                                    val refresh = session?.optString("refresh_token").orEmpty()
                                    val userId = result.optString("userId")
                                    if (access.isBlank() || refresh.isBlank() || userId.isBlank()) {
                                        error = "Verification succeeded but the Partner session was incomplete."
                                    } else {
                                        activity.savePartnerSession(access, refresh, userId)
                                        otp = ""; otpSent = false
                                        error = ""
                                        onLoginSuccess()
                                    }
                                }
                            }
                        },
                        enabled = !busy && phone.length == 10 &&
                            if (!phoneChecked) true else if (!otpSent) true else otp.length == 6,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Orange)
                    ) {
                        if (busy) CircularProgressIndicator(
                            modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp
                        ) else Text(
                            when {
                                !phoneChecked -> if (registerMode) "CREATE ACCOUNT" else "LOGIN"
                                !otpSent -> if (registerMode) "SEND SIGN-UP OTP" else "SEND LOGIN OTP"
                                else -> "VERIFY & LOGIN"
                            },
                            fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .5.sp
                        )
                    }
                    if (phoneChecked && !otpSent) {
                        TextButton(
                            onClick = { phoneChecked = false; isRegistered = null; registerMode = false; error = "" },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Change mobile number", color = Orange, fontWeight = FontWeight.Bold) }
                    }
                    TextButton(
                        onClick = {
                            registerMode = !registerMode
                            phoneChecked = false
                            isRegistered = null
                            otpSent = false
                            otp = ""
                            error = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (registerMode) "Already have an account? Login" else "Create Partner Account",
                            color = Orange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                    if (error.isNotBlank()) {
                        Text(error, color = if (error.startsWith("Welcome") || error.startsWith("6-digit") || error.startsWith("Phone verified")) Color(0xFF287A43) else Color(0xFFB23A32), fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "QORZ Partner App",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontSize = 10.sp, color = Muted
            )
        }
    }
}

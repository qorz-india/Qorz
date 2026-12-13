package `in`.qorz.hero

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val QorzOrange = Color(0xFFFF8A00)
private val QorzInk = Color(0xFF252525)
private val QorzCream = Color(0xFFFFF8EF)
private val QorzMuted = Color(0xFF8B8178)
private val QorzLine = Color(0xFFE9E1D8)

private const val CUSTOMER_API = "https://qorz.in"
private val customerHttp = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()
private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
data class CustomerApiResult(val ok: Boolean, val body: JSONObject, val message: String)

class CustomerMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(255, 248, 239)
        window.navigationBarColor = android.graphics.Color.rgb(255, 248, 239)
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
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
    private suspend fun customerRequest(path: String, payload: JSONObject?, method: String): CustomerApiResult = withContext(Dispatchers.IO) {
        try {
            val configReq = Request.Builder().url("$CUSTOMER_API/api/mobile/supabase-config").get().build()
            val config = customerHttp.newCall(configReq).execute().use { JSONObject(it.body?.string().orEmpty()) }
            val base = config.optString("supabaseUrl").trimEnd("/")
            val anon = config.optString("anonKey")
            if (base.isBlank() || anon.isBlank()) return@withContext CustomerApiResult(false, JSONObject(), "Customer data configuration unavailable.")
            val builder = Request.Builder().url(base + path).header("apikey", anon).header("Authorization", "Bearer " + customerAccessToken()).header("Accept", "application/json").header("Prefer", "return=representation")
            when (method) {
                "POST" -> builder.post((payload ?: JSONObject()).toString().toRequestBody(jsonMediaType))
                "PATCH" -> builder.patch((payload ?: JSONObject()).toString().toRequestBody(jsonMediaType))
                else -> builder.get()
            }
            customerHttp.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val body = try { if (raw.startsWith("[")) JSONObject().put("rows", org.json.JSONArray(raw)) else JSONObject(raw) } catch (_: Exception) { JSONObject().put("raw", raw) }
                CustomerApiResult(response.isSuccessful, body, body.optString("message").ifBlank { body.optString("error").ifBlank { body.optString("details") } })
            }
        } catch (e: Exception) {
            Log.e("QORZ_CUSTOMER_DATA", "Supabase request failed: $path", e)
            CustomerApiResult(false, JSONObject(), e.message ?: "Unable to connect to QORZ data.")
        }
    }
    suspend fun sendCustomerWhatsAppOtp(phone: String): CustomerApiResult =
        customerPost("/api/auth/whatsapp-verification/send", JSONObject().put("phone", phone))
    suspend fun verifyCustomerWhatsAppOtp(phone: String, otp: String): CustomerApiResult =
        customerPost("/api/auth/whatsapp-verification/verify", JSONObject().put("phone", phone).put("otp", otp))
    private suspend fun customerPost(path: String, payload: JSONObject): CustomerApiResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url("$CUSTOMER_API$path")
                .post(payload.toString().toRequestBody(jsonMediaType)).header("Accept", "application/json").build()
            customerHttp.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val body = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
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
        Box(Modifier.fillMaxSize().background(QorzCream)) {
            when {
                showSplash -> CustomerSplashScreen()
                !authenticated -> CustomerLoginScreen(activity, onLoginSuccess = { authenticated = true })
                else -> CustomerMainContent()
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
        modifier = Modifier.fillMaxSize().background(QorzCream).statusBarsPadding(),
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
private fun CustomerLoginScreen(activity: CustomerMainActivity, onLoginSuccess: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var otpVisible by remember { mutableStateOf(false) }
    var otp by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var autoVerifyAttempted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    LaunchedEffect(otpVisible) { if (otpVisible) { delay(180); focusRequester.requestFocus(); keyboard?.show() } }

    fun sendOtp() {
        if (busy || phone.length != 10) return
        scope.launch {
            busy = true; message = ""
            val result = activity.sendCustomerWhatsAppOtp(phone)
            busy = false
            if (result.ok) {
                otp = ""; otpVisible = true
                message = "WhatsApp OTP sent. Check your WhatsApp and enter the 6-digit code."
            } else message = result.message.ifBlank { "Could not send WhatsApp OTP. Please try again." }
        }
    }
    fun verifyOtp() {
        if (busy || otp.length != 6 || autoVerifyAttempted) return
        autoVerifyAttempted = true
        scope.launch {
            busy = true; message = ""
            val result = activity.verifyCustomerWhatsAppOtp(phone, otp)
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
        Modifier.fillMaxSize().background(QorzCream).statusBarsPadding().imePadding().padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CustomerBrandLogo(Modifier.width(76.dp).height(76.dp))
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
                        else Text(if (otpVisible) "VERIFY & CONTINUE" else "SEND WHATSAPP OTP", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .5.sp)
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
                        TextButton(onClick = {
                            if (!busy) {
                                otpVisible = false
                                otp = ""
                                message = ""
                            }
                        }) {
                            Text("Change mobile number", color = QorzOrange, fontWeight = FontWeight.Bold)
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
    }
}

@Composable
private fun CustomerMainContent() {
    var page by remember { mutableStateOf("Home") }
    var pickup by remember { mutableStateOf("") }
    var drop by remember { mutableStateOf("") }
    var selectedVehicle by remember { mutableStateOf("Hatchback") }

    Scaffold(
        containerColor = Color(0xFFF7F7F7),
        topBar = {
            Surface(color = Color.White, shadowElevation = 2.dp) {
                Row(
                    Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("QORZ", fontSize = 25.sp, fontWeight = FontWeight.Black, color = QorzInk)
                    Text("Your ride, your way", fontSize = 12.sp, color = Color.DarkGray)
                    IconButton(onClick = { page = "Notifications" }) {
                        Text("♧", fontSize = 22.sp, color = QorzInk)
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                listOf("Home", "My Trips", "Profile").forEach { item ->
                    NavigationBarItem(
                        selected = page == item,
                        onClick = { page = item },
                        icon = { Text(when (item) { "My Trips" -> "◷"; "Profile" -> "●"; else -> "⌂" }, fontSize = 22.sp) },
                        label = { Text(item) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = QorzOrange,
                            selectedTextColor = QorzOrange,
                            indicatorColor = Color(0xFFFFF0DD)
                        )
                    )
                }
            }
        }
    ) { padding ->
        when (page) {
            "Home" -> CustomerHome(Modifier.padding(padding), pickup, { pickup = it }, drop, { drop = it }, selectedVehicle, { selectedVehicle = it }, { page = "Booking" })
            "My Trips" -> EmptyCustomerPage(Modifier.padding(padding), "My Trips", "Your rides will appear here.")
            "Profile" -> EmptyCustomerPage(Modifier.padding(padding), "Profile", "Manage your account and preferences.")
            "Notifications" -> EmptyCustomerPage(Modifier.padding(padding), "Notifications", "You are all caught up.")
            else -> EmptyCustomerPage(Modifier.padding(padding), "Confirm your ride", "Booking connection will be enabled in the next integration step.")
        }
    }
}

@Composable
private fun CustomerHome(
    modifier: Modifier, pickup: String, onPickup: (String) -> Unit,
    drop: String, onDrop: (String) -> Unit, vehicle: String,
    onVehicle: (String) -> Unit, onBook: () -> Unit
) {
    androidx.compose.foundation.lazy.LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("Good day!", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                Text("Where would you like to go?", color = Color.Gray, fontSize = 14.sp)
            }
        }
        item {
            Surface(shape = RoundedCornerShape(20.dp), color = Color.White, shadowElevation = 1.dp) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CustomerLocationField("Pickup location", pickup, onPickup, "◎")
                    HorizontalDivider(color = Color(0xFFEEEEEE))
                    CustomerLocationField("Drop location", drop, onDrop, "●")
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFECEBE7)) {
                Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("◫", fontSize = 38.sp, color = Color(0xFF777777))
                        Text("Live map and location search", fontWeight = FontWeight.SemiBold, color = Color.DarkGray)
                        Text("MapLibre integration", fontSize = 12.sp, color = Color.Gray)
                    }
                }
            }
        }
        item { Text("Choose your ride", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Auto", "Hatchback", "Sedan", "Ertiga", "Innova", "Spare Driver").forEach { type ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (vehicle == type) Color(0xFFFFF2E1) else Color.White,
                        border = BorderStroke(1.dp, if (vehicle == type) QorzOrange else Color(0xFFEAEAEA)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("🚕", fontSize = 20.sp)
                            Spacer(Modifier.width(12.dp))
                            Text(type, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            RadioButton(selected = vehicle == type, onClick = { onVehicle(type) }, colors = RadioButtonDefaults.colors(selectedColor = QorzOrange))
                        }
                    }
                }
            }
        }
        item {
            Button(onClick = onBook, enabled = pickup.isNotBlank() && drop.isNotBlank(), modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = QorzOrange)) {
                Text("Continue", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CustomerLocationField(label: String, value: String, onValue: (String) -> Unit, marker: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(marker, color = QorzOrange, fontSize = 22.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = Color.Gray)
            OutlinedTextField(
                value = value, onValueChange = onValue, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Enter $label", fontSize = 13.sp) }, singleLine = true, shape = RoundedCornerShape(10.dp)
            )
        }
    }
}

@Composable
private fun EmptyCustomerPage(modifier: Modifier, title: String, subtitle: String) {
    Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, color = Color.Gray)
    }
}

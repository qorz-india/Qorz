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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip\nimport androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Person\nimport androidx.compose.material.icons.filled.Search\nimport androidx.compose.material.icons.filled.ExpandMore\nimport androidx.compose.material.icons.filled.AccountBalanceWallet\nimport androidx.compose.material.icons.filled.LocalTaxi\nimport androidx.compose.material.icons.filled.Route\nimport androidx.compose.material.icons.filled.Flight\nimport androidx.compose.material.icons.filled.Groups\nimport androidx.compose.material.icons.filled.CarRental\nimport androidx.compose.material.icons.filled.Badge\nimport androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextOverflow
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

private val QorzOrange = Color(0xFFFF6B00)
private val QorzInk = Color(0xFF252525)
private val QorzCream = Color(0xFFFFF8F0)
private val QorzMuted = Color(0xFF5A5A5A)
private val QorzLine = Color(0xFFF1E2D5)
private val QorzScreenGradient = Brush.verticalGradient(listOf(Color(0xFFFFF9D9), Color(0xFFFFF0DF), Color(0xFFFFE4E5)))

private const val CUSTOMER_API = "https://qorz.in"
private val customerHttp = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()
private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
data class CustomerApiResult(val ok: Boolean, val body: JSONObject, val message: String)

class CustomerMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(255, 248, 240)
        window.navigationBarColor = android.graphics.Color.rgb(255, 248, 240)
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
            val base = config.optString("supabaseUrl").trimEnd('/')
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
        customerAuthPost("/api/auth/whatsapp-verification/send", JSONObject().put("phone", phone))
    suspend fun verifyCustomerWhatsAppOtp(phone: String, otp: String): CustomerApiResult =
        customerAuthPost("/api/auth/whatsapp-verification/verify", JSONObject().put("phone", phone).put("otp", otp))
    private suspend fun customerAuthPost(path: String, payload: JSONObject): CustomerApiResult = withContext(Dispatchers.IO) {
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
        Box(Modifier.fillMaxSize().background(QorzScreenGradient)) {
            when {
                showSplash -> CustomerSplashScreen()
                !authenticated -> CustomerLoginScreen(activity, onLoginSuccess = { authenticated = true })
                else -> CustomerMainContent(activity)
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
        modifier = Modifier.fillMaxSize().background(QorzScreenGradient).statusBarsPadding(),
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
private fun CustomerMainContent(activity: CustomerMainActivity) {
    var page by remember { mutableStateOf("Home") }
    var service by remember { mutableStateOf("City Local") }
    var vehicle by remember { mutableStateOf("Sedan") }
    var pickup by remember { mutableStateOf("") }
    var pickupExpanded by remember { mutableStateOf(true) }
    var dropExpanded by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var drop by remember { mutableStateOf("") }
    var pickupLat by remember { mutableStateOf<Double?>(null) }
    var pickupLng by remember { mutableStateOf<Double?>(null) }
    var dropLat by remember { mutableStateOf<Double?>(null) }
    var dropLng by remember { mutableStateOf<Double?>(null) }
    var bookings by remember { mutableStateOf(listOf<JSONObject>()) }
    var customer by remember { mutableStateOf<JSONObject?>(null) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var selectedBooking by remember { mutableStateOf<JSONObject?>(null) }
    var date by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val userId = activity.customerUserId()
    val activeService = service
    val isSeatShare = service == "Seat Sharing"
    val isRental = service == "Cab Rentals"
    val isDriver = service == "Spare Driver"
    val area = when (service) { "Outstation" -> "outstation"; "Airport" -> "airport"; else -> "city" }
    val serviceType = when {
        isDriver -> "driver_${if (area == "outstation") "outstation" else "city"}"
        isRental -> "rental_${if (area == "outstation") "outstation" else "city"}"
        else -> "cab_${if (area == "city") "city" else "outstation"}"
    }
    val fare = remember(service, vehicle, pickup, drop) {
        when {
            isSeatShare -> 0
            isRental -> when (vehicle) { "Hatchback" -> 1150; "Sedan" -> 1300; "Innova Crysta" -> 1650; else -> 1300 }
            isDriver -> 0
            vehicle == "Auto" -> 36
            vehicle == "Hatchback" -> 105
            vehicle == "Sedan" -> 119
            else -> 179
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

    LaunchedEffect(userId) {
        loading = true
        refreshCustomerData()
        loading = false
        while (true) {
            delay(5000)
            refreshCustomerData()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Surface(color = Color.White.copy(alpha = .60f), shadowElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CustomerBrandLogo(Modifier.width(70.dp).height(48.dp))
                    Surface(Modifier.weight(1f).padding(horizontal = 7.dp), color = Color(0xFFFFF5E9), shape = RoundedCornerShape(22.dp)) {
                        Row(Modifier.padding(horizontal = 9.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = QorzOrange, modifier = Modifier.size(16.dp))
                            Text("Current Location", Modifier.padding(start = 5.dp).weight(1f), fontSize = 10.sp, color = QorzInk, maxLines = 1)
                            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = QorzMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(onClick = { page = "Notifications" }) { Icon(Icons.Filled.Notifications, contentDescription = "Notifications", tint = QorzOrange) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.Person, contentDescription = "Profile and menu", tint = QorzInk) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            listOf("Profile", "Support", "Booking History").forEach { destination ->
                                DropdownMenuItem(text = { Text(destination) }, onClick = { page = destination; menuOpen = false })
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White.copy(alpha = .60f), tonalElevation = 0.dp) {
                listOf("Home", "Booking History", "Wallet", "Support").forEach { item ->
                    val navIcon = when(item) { "Booking History" -> Icons.Filled.History; "Wallet" -> Icons.Filled.AccountBalanceWallet; "Support" -> Icons.Filled.SupportAgent; else -> Icons.Filled.Home }
                    NavigationBarItem(selected = page == item, onClick = { page = item }, icon = { Icon(navIcon, contentDescription = item) }, label = { Text(if (item == "Booking History") "Bookings" else if (item == "Support") "Help" else item, maxLines = 1, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = QorzOrange, selectedTextColor = QorzOrange, indicatorColor = Color(0xFFFFE8D1), unselectedIconColor = QorzMuted, unselectedTextColor = QorzMuted))
                }
            }
        }
    ) { padding ->
        when (page) {
            "Home" -> {
                BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                    val mapHeight = maxHeight
                    CustomerMapView(Modifier.fillMaxSize())
                    // Floating pickup/drop search card; the MapLibre view remains mounted behind it.
                    Column(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            Modifier.fillMaxWidth().clickable { pickupExpanded = true; dropExpanded = true },
                            shape = RoundedCornerShape(20.dp), color = Color.White.copy(alpha = .97f),
                            border = BorderStroke(1.dp, Color(0xFFFFE1C6)), shadowElevation = 8.dp
                        ) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.LocationOn, contentDescription = null, tint = QorzOrange, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Where to go?", color = QorzInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Text(if (pickup.isBlank()) "Pickup · Current Location" else "Pickup · $pickup", color = QorzMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (drop.isNotBlank()) Text("Drop · $drop", color = QorzMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Filled.Search, contentDescription = "Edit pickup and drop", tint = QorzOrange)
                            }
                        }
                        AnimatedVisibility(pickupExpanded || dropExpanded) {
                            Surface(color = Color.White.copy(alpha = .98f), shape = RoundedCornerShape(18.dp), shadowElevation = 5.dp) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    CustomerLocationInput("Pickup", pickup, { pickup = it; pickupLat = null; pickupLng = null }, trailing = {
                                        IconButton(onClick = {
                                            scope.launch {
                                                try {
                                                    val lm = activity.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
                                                    val loc = lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) ?: lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                                                    if (loc != null) { pickup = "Current location"; pickupLat = loc.latitude; pickupLng = loc.longitude; pickupExpanded = false; dropExpanded = true }
                                                    else message = "Turn on Location and allow QORZ location access."
                                                } catch (_: SecurityException) { message = "Allow location permission in Android Settings." }
                                                catch (_: Exception) { message = "Current location is unavailable. Please enter pickup manually." }
                                            }
                                        }) { Icon(Icons.Filled.MyLocation, contentDescription = "Use current location", tint = QorzOrange) }
                                    })
                                    CustomerLocationInput("Drop", drop, { drop = it; dropLat = null; dropLng = null }, trailing = {
                                        IconButton(onClick = {
                                            val oldPickup = pickup; val oldLat = pickupLat; val oldLng = pickupLng
                                            pickup = drop; pickupLat = dropLat; pickupLng = dropLng
                                            drop = oldPickup; dropLat = oldLat; dropLng = oldLng
                                        }) { Icon(Icons.Filled.SwapVert, contentDescription = "Swap locations", tint = QorzOrange) }
                                    })
                                    TextButton(onClick = { pickupExpanded = false; dropExpanded = false }, modifier = Modifier.align(Alignment.End)) {
                                        Text("Done", color = QorzOrange, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Service and vehicle chooser sits above the map as a compact bottom sheet.
                    Surface(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = mapHeight * .56f),
                        color = Color(0xFFFFFCF8).copy(alpha = .98f),
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                        shadowElevation = 12.dp
                    ) {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            Box(Modifier.width(38.dp).height(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFE4D8CF)).align(Alignment.CenterHorizontally))
                            Text("Choose your service", Modifier.padding(horizontal = 18.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                            val serviceOptions = listOf("City Local", "Outstation", "Airport", "Seat Sharing", "Cab Rentals", "Spare Driver")
                            androidx.compose.foundation.lazy.LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(13.dp)
                            ) {
                                items(serviceOptions.size) { index ->
                                    val option = serviceOptions[index]
                                    val icon = when(option) {
                                        "City Local" -> Icons.Filled.LocalTaxi
                                        "Outstation" -> Icons.Filled.Route
                                        "Airport" -> Icons.Filled.Flight
                                        "Seat Sharing" -> Icons.Filled.Groups
                                        "Cab Rentals" -> Icons.Filled.CarRental
                                        else -> Icons.Filled.Badge
                                    }
                                    val pngIcon = when(option) {
                                        "City Local" -> R.drawable.bookacab_icon_new
                                        "Cab Rentals" -> R.drawable.cabrentals_new_icon
                                        "Spare Driver" -> R.drawable.bookadriver_icon_new
                                        else -> 0
                                    }
                                    Column(
                                        Modifier.width(82.dp).clickable { service = option }.padding(vertical = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            Modifier.size(58.dp).clip(RoundedCornerShape(17.dp))
                                                .background(if (service == option) Color(0xFFFFF0E2) else Color.White)
                                                .then(if (service == option) Modifier.border(1.6.dp, Color(0xFF36A56A), RoundedCornerShape(17.dp)) else Modifier)
                                                .padding(10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (pngIcon != 0) Image(painter = painterResource(pngIcon), contentDescription = option, modifier = Modifier.fillMaxSize())
                                            else Icon(icon, contentDescription = option, tint = QorzOrange, modifier = Modifier.size(32.dp))
                                        }
                                        Text(option, color = QorzInk, fontSize = 10.sp, fontWeight = if (service == option) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 12.sp)
                                    }
                                }
                            }
                            Text("Select vehicle", Modifier.padding(horizontal = 18.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                            val vehicleOptions = if (isDriver) listOf("Hatchback", "Sedan", "SUV") else listOf("Auto", "Hatchback", "Sedan", "Innova Crysta")
                            androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(vehicleOptions.size) { index ->
                                    val name = vehicleOptions[index]
                                    Column(Modifier.width(78.dp).clickable { vehicle = name }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Box(
                                            Modifier.size(54.dp).clip(RoundedCornerShape(15.dp))
                                                .background(if (vehicle == name) Color(0xFFFFF0E2) else Color.White)
                                                .then(if (vehicle == name) Modifier.border(1.6.dp, Color(0xFF36A56A), RoundedCornerShape(15.dp)) else Modifier),
                                            contentAlignment = Alignment.Center
                                        ) { Icon(Icons.Filled.DirectionsCar, contentDescription = name, tint = QorzOrange, modifier = Modifier.size(30.dp)) }
                                        Text(name, color = QorzInk, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 12.sp)
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Estimated fare", color = QorzMuted, fontSize = 11.sp)
                                    Text(if (fare > 0) "From ₹$fare" else "Fare after route selection", color = QorzInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            if (userId.isBlank()) { message = "Please sign in again."; return@launch }
                                            if (pickup.isBlank() || drop.isBlank()) { message = "Select pickup and drop locations."; pickupExpanded = true; dropExpanded = true; return@launch }
                                            if (isSeatShare) { message = "Seat Sharing trip search requires a published matching trip and date. This screen will not create a fake booking."; return@launch }
                                            loading = true
                                            val details = JSONObject()
                                                .put("service", if (isDriver) "driver" else if (isRental) "rental" else "cab")
                                                .put("area", area)
                                                .put("booking_schedule", "now")
                                                .put("trip_type", "one-way")
                                                .put("pickup_lat", pickupLat).put("pickup_lng", pickupLng)
                                                .put("drop_lat", dropLat).put("drop_lng", dropLng)
                                            val payload = JSONObject()
                                                .put("user_id", userId)
                                                .put("service_type", serviceType)
                                                .put("vehicle_type", if (isDriver) "Driver ($vehicle)" else vehicle)
                                                .put("pickup", pickup).put("dropoff", drop)
                                                .put("estimated_fare", fare)
                                                .put("status", "requested")
                                                .put("booking_details", details.put("search_started_at", java.time.Instant.now().toString()))
                                            val created = activity.customerPost("/rest/v1/bookings", payload)
                                            loading = false
                                            if (created.ok) {
                                                val row = created.body.optJSONArray("rows")?.optJSONObject(0)
                                                if (row != null) {
                                                    message = "Booking request sent. Booking ID: ${row.optString("booking_code")}"
                                                    pickup = ""; drop = ""; pickupLat = null; pickupLng = null; dropLat = null; dropLng = null
                                                    refreshCustomerData()
                                                    page = "Booking History"
                                                } else message = "Booking saved, but response was incomplete. Refresh Booking History."
                                            } else message = created.message.ifBlank { "Booking failed. Please try again." }
                                        }
                                    },
                                    enabled = !loading && pickup.isNotBlank() && drop.isNotBlank(),
                                    modifier = Modifier.weight(1f).height(50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = QorzOrange)
                                ) { Text(if (loading) "Please wait…" else "GO / BOOK", fontWeight = FontWeight.ExtraBold) }
                            }
                            if (isRental) Text("Rental packages: 4h / 40km · 8h / 80km · 12h / 120km", Modifier.padding(horizontal = 18.dp), color = QorzMuted, fontSize = 10.sp)
                            if (isSeatShare) Text("Seat Sharing availability is checked against published trips.", Modifier.padding(horizontal = 18.dp), color = QorzMuted, fontSize = 10.sp)
                            if (message.isNotBlank()) Text(message, Modifier.padding(horizontal = 18.dp), color = Color(0xFFB23A32), fontSize = 11.sp)
                        }
                    }
                }
            }
            "Booking History" -> {
                Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("My Bookings", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                    Text("Synced from your QORZ website account.", color = QorzMuted, fontSize = 12.sp)
                    if (loading) CircularProgressIndicator(color = QorzOrange)
                    if (bookings.isEmpty()) Text("No bookings found for this account.", color = QorzMuted)
                    bookings.forEach { booking ->
                        Surface(color = Color.White, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, QorzLine), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(booking.optString("booking_code"), fontWeight = FontWeight.Bold, color = QorzOrange)
                                Text("${booking.optString("pickup")} → ${booking.optString("dropoff")}", color = QorzInk)
                                Text("${booking.optString("service_type").replace("_", " ")} · ${booking.optString("vehicle_type")}", color = QorzMuted, fontSize = 12.sp)
                                Text("₹${booking.optString("estimated_fare")} · ${booking.optString("status").replace("_", " ")}", color = QorzInk, fontWeight = FontWeight.SemiBold)
                                TextButton(onClick = { selectedBooking = booking }) { Text("View trip details", color = QorzOrange) }
                            }
                        }
                    }
                }
            }
            "Wallet" -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Text("QORZ Wallet", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = QorzInk); Text("Wallet balance and recharge will appear here when wallet services are connected.", color = QorzMuted) }\n            "Profile" -> {
                Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("My Profile", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                    Text(customer?.optString("full_name")?.takeIf { it.isNotBlank() } ?: "QORZ Customer", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Customer ID: ${customer?.optString("customer_code") ?: "Loading…"}", color = QorzMuted)
                    Text("Mobile: ${customer?.optString("phone") ?: "—"}", color = QorzMuted)
                    Text("Email: ${customer?.optString("email") ?: "—"}", color = QorzMuted)
                    OutlinedButton(onClick = { scope.launch { loading = true; refreshCustomerData(); loading = false } }) { Text("Refresh profile and bookings", color = QorzOrange) }
                    TextButton(onClick = { activity.clearCustomerSession(); page = "Signed out"; message = "Please reopen QORZ to sign in again." }) { Text("Sign out", color = Color(0xFFB23A32)) }
                }
            }
            "Support" -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) { Text("QORZ Support", fontSize = 23.sp, fontWeight = FontWeight.Bold); Text("Contact QORZ support for booking assistance.", color = QorzMuted) }
            "Notifications" -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) { Text("Notifications", fontSize = 23.sp, fontWeight = FontWeight.Bold); Text("Booking updates are reflected in Booking History.", color = QorzMuted) }
            else -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) { Text("QORZ", fontSize = 22.sp, fontWeight = FontWeight.Bold); Text(message) }
        }
    }
    selectedBooking?.let { b ->
        AlertDialog(
            onDismissRequest = { selectedBooking = null },
            title = { Text("Trip ${b.optString("booking_code")}") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Status: ${b.optString("status")}")
                Text("Pickup: ${b.optString("pickup")}")
                Text("Drop: ${b.optString("dropoff")}")
                Text("Fare: ₹${b.optString("estimated_fare")}")
                Text("Payment: ${b.optString("payment_status", "pending")}")
                Text("Booking ID: ${b.optString("id")}", fontSize = 10.sp, color = QorzMuted)
            } },
            confirmButton = { TextButton(onClick = { selectedBooking = null }) { Text("Close", color = QorzOrange) } }
        )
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
private fun CustomerMapView(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mapView = remember {
        org.maplibre.android.MapLibre.getInstance(context)
        org.maplibre.android.maps.MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                map.setStyle("https://tiles.openfreemap.org/styles/liberty") {
                    map.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                        .target(org.maplibre.android.geometry.LatLng(12.9716, 77.5946))
                        .zoom(11.5)
                        .build()
                }
            }
        }
    }
    androidx.compose.ui.viewinterop.AndroidView(factory = { mapView }, modifier = modifier)
    DisposableEffect(mapView) {
        mapView.onStart()
        onDispose { mapView.onStop(); mapView.onDestroy() }
    }
}

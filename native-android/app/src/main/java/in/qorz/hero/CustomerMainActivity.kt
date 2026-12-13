package `in`.qorz.hero

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.AccountBalanceWallet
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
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
private val QorzScreenGradient = Brush.verticalGradient(listOf(Color(0xFFFFF9D9), Color(0xFFFFF0DF), Color(0xFFFFE4E5)))

private const val CUSTOMER_API = "https://qorz.in"
private val customerHttp = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()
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
        Modifier.fillMaxSize().background(QorzCream).windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(horizontal = 22.dp),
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
    var savedPlaces by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var savedMenuOpen by remember { mutableStateOf(false) }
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
        val saved = activity.customerGet("/rest/v1/customer_saved_locations?select=id,label,place&user_id=eq.$userId&order=created_at.asc")
        if (saved.ok) {
            val rows = saved.body.optJSONArray("rows")
            savedPlaces = (0 until (rows?.length() ?: 0)).mapNotNull { index ->
                val row = rows?.optJSONObject(index) ?: return@mapNotNull null
                val place = row.optJSONObject("place") ?: return@mapNotNull null
                val label = place.optString("label").ifBlank { row.optString("label") }
                val lat = place.optDouble("lat", Double.NaN)
                val lon = place.optDouble("lon", Double.NaN)
                if (label.isBlank() || !lat.isFinite() || !lon.isFinite()) null else CustomerPlace(label, lat, lon)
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
        containerColor = Color.Transparent,
        topBar = {
            Surface(color = Color.White.copy(alpha = .60f), shadowElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = QorzInk) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            listOf("Home", "Booking History", "Support", "Profile").forEach { destination ->
                                DropdownMenuItem(text = { Text(destination) }, onClick = { page = destination; menuOpen = false })
                            }
                        }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { CustomerBrandLogo(Modifier.width(92.dp).height(48.dp)) }
                    IconButton(onClick = { page = "Notifications" }) { Icon(Icons.Filled.Notifications, contentDescription = "Notifications", tint = QorzOrange) }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White.copy(alpha = .60f), tonalElevation = 0.dp) {
                listOf("Home", "Booking History", "Support", "Profile").forEach { item ->
                    val navIcon = when(item) { "Booking History" -> Icons.Filled.History; "Support" -> Icons.Filled.SupportAgent; "Profile" -> Icons.Filled.Person; else -> Icons.Filled.Home }
                    NavigationBarItem(selected = page == item, onClick = { page = item }, icon = { Icon(navIcon, contentDescription = item) }, label = { Text(item, maxLines = 1, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = QorzOrange, selectedTextColor = QorzOrange, indicatorColor = Color(0xFFFFE8D1), unselectedIconColor = QorzMuted, unselectedTextColor = QorzMuted))
                }
            }
        }
    ) { padding ->
        when (page) {
                        "Home" -> {
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text("Where would you like to go?", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                            Text("Choose a QORZ service and plan your journey.", fontSize = 13.sp, color = QorzMuted)
                        }
                    }
                    item {
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (pickupExpanded || pickup.isBlank()) {
                                CustomerLocationInput("Pickup", pickup, { pickup = it; pickupLat = null; pickupLng = null }, trailing = {
                                    Box {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = { savedMenuOpen = true }) {
                                                Icon(Icons.Filled.Bookmark, contentDescription = "Saved locations", tint = QorzOrange)
                                            }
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
                                    }) { Icon(Icons.Filled.MyLocation, contentDescription = "Current location", tint = QorzOrange) }
                                            }
                                        }
                                        DropdownMenu(expanded = savedMenuOpen, onDismissRequest = { savedMenuOpen = false }) {
                                            if (savedPlaces.isEmpty()) {
                                                DropdownMenuItem(text = { Text("No saved locations") }, onClick = { savedMenuOpen = false }, enabled = false)
                                            } else savedPlaces.forEach { place ->
                                                DropdownMenuItem(text = { Text(place.label, maxLines = 1) }, onClick = {
                                                    pickup = place.label; pickupLat = place.lat; pickupLng = place.lon
                                                    pickupExpanded = false; dropExpanded = true; savedMenuOpen = false
                                                })
                                            }
                                        }
                                    })
                            } else {
                                Surface(Modifier.fillMaxWidth().clickable { pickupExpanded = true }, color = Color.White.copy(alpha = .86f), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, QorzLine)) {
                                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = Color(0xFF299B61))
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) { Text("PICKUP", fontSize = 9.sp, color = QorzMuted); Text(pickup, color = QorzInk, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        Text("Edit", color = QorzOrange, fontSize = 11.sp)
                                    }
                                }
                            }
                            if (dropExpanded || drop.isNotBlank()) {
                                CustomerLocationInput("Drop", drop, { drop = it; dropLat = null; dropLng = null }, trailing = {
                                    IconButton(onClick = {
                                        val oldPickup = pickup; val oldLat = pickupLat; val oldLng = pickupLng
                                        pickup = drop; pickupLat = dropLat; pickupLng = dropLng
                                        drop = oldPickup; dropLat = oldLat; dropLng = oldLng
                                    }) { Icon(Icons.Filled.SwapVert, contentDescription = "Swap locations", tint = QorzOrange) }
                                })
                            }
                        }
                    }
                    item {
                        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("City Local", "Outstation", "Airport", "Seat Sharing", "Cab Rentals", "Spare Driver").size) { index ->
                                val option = listOf("City Local", "Outstation", "Airport", "Seat Sharing", "Cab Rentals", "Spare Driver")[index]
                                FilterChip(selected = service == option, onClick = { service = option }, label = { Text(option) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFFFE8D1), selectedLabelColor = QorzInk))
                            }
                        }
                    }
                    item {
                        Box(Modifier.fillMaxWidth().height(260.dp)) {
                            CustomerMapView(Modifier.fillMaxSize(), Triple(pickupLat ?: dropLat ?: 12.9716, pickupLng ?: dropLng ?: 77.5946, if (pickupLat != null || dropLat != null) 14.0 else 11.5), if (pickupLat != null && pickupLng != null) CustomerPlace(pickup, pickupLat!!, pickupLng!!) else null, if (dropLat != null && dropLng != null) CustomerPlace(drop, dropLat!!, dropLng!!) else null)
                            Surface(Modifier.align(Alignment.TopStart).padding(12.dp), color = Color.White, shape = RoundedCornerShape(12.dp), shadowElevation = 3.dp) {
                                Text("OpenStreetMap · MapLibre", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), fontSize = 10.sp, color = QorzInk)
                            }
                        }
                    }
                    item { Text("Choose your vehicle", Modifier.padding(horizontal = 16.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = QorzInk) }
                    item {
                        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items((if (isDriver) listOf("Hatchback", "Sedan", "SUV") else listOf("Auto", "Hatchback", "Sedan", "Innova Crysta")).size) { index ->
                                val options = if (isDriver) listOf("Hatchback", "Sedan", "SUV") else listOf("Auto", "Hatchback", "Sedan", "Innova Crysta")
                                val name = options[index]
                                FilterChip(selected = vehicle == name, onClick = { vehicle = name }, label = { Text(name) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFFFE8D1), selectedLabelColor = QorzInk))
                            }
                        }
                    }
                    if (isRental) item {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            Text("Rental packages", fontWeight = FontWeight.Bold, color = QorzInk)
                            Text("4 hours / 40 km · 8 hours / 80 km · 12 hours / 120 km", color = QorzMuted, fontSize = 12.sp)
                        }
                    }
                    if (isSeatShare) item {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            OutlinedTextField(date, { date = it }, label = { Text("Travel date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(time, { time = it }, label = { Text("Preferred time (HH:MM)") }, modifier = Modifier.fillMaxWidth())
                            Text("Seat Sharing availability is read from published trips in QORZ.", color = QorzMuted, fontSize = 11.sp)
                        }
                    }
                    item {
                        Surface(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), color = Color.White, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, QorzLine)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("Fare estimate", color = QorzMuted, fontSize = 12.sp)
                                Text(if (fare > 0) "From ₹$fare · final fare depends on route and website fare rules" else "Fare shown after route and package selection", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                                Button(
                                    onClick = {
                                        scope.launch {
                                            if (userId.isBlank()) { message = "Please sign in again."; return@launch }
                                            if (pickup.isBlank() || drop.isBlank()) { message = "Select pickup and drop locations."; return@launch }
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
                                                } else message = "Booking saved, but response was incomplete. Refresh My Trips."
                                            } else message = created.message.ifBlank { "Booking failed. Please try again." }
                                        }
                                    },
                                    enabled = !loading && pickup.isNotBlank() && drop.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = QorzOrange),
                                    shape = RoundedCornerShape(14.dp)
                                ) { Text(if (loading) "Please wait…" else "Confirm Booking", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                    if (message.isNotBlank()) item { Text(message, Modifier.padding(horizontal = 16.dp), color = Color(0xFFB23A32), fontSize = 12.sp) }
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
            "Wallet" -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Text("QORZ Wallet", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = QorzInk); Text("Wallet balance and recharge will appear here when wallet services are connected.", color = QorzMuted) }
            "Profile" -> {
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


private data class CustomerPlace(val label: String, val lat: Double, val lon: Double)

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

    Column(modifier.background(QorzScreenGradient).verticalScroll(rememberScrollState()).padding(15.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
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
private fun TrustFeature(image: Int, title: String, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(image),
            contentDescription = null,
            modifier = Modifier.size(88.dp).clip(RoundedCornerShape(15.dp)),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = QorzInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = QorzMuted, fontSize = 12.sp)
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
private fun CustomerMapView(modifier: Modifier = Modifier, center: Triple<Double,Double,Double>, pickup: CustomerPlace?, drop: CustomerPlace?) {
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
                if(pickup!=null && drop!=null) map.addPolyline(org.maplibre.android.annotations.PolylineOptions()
                    .add(org.maplibre.android.geometry.LatLng(pickup.lat,pickup.lon))
                    .add(org.maplibre.android.geometry.LatLng(drop.lat,drop.lon))
                    .color(android.graphics.Color.rgb(255,107,0)).width(4f))
            }
        }
    })
    DisposableEffect(mapView) { mapView.onStart(); onDispose { mapView.onStop(); mapView.onDestroy() } }
}

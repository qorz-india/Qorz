package `in`.qorz.hero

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
import java.util.concurrent.TimeUnit
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
private val QorzScreenGradient = Brush.verticalGradient(colorStops = arrayOf(0.0f to Color(0xFFFFFFFF), 0.48f to Color(0xFFFFF3C9), 1.0f to Color(0xFFFFE0E0)))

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
        Modifier.fillMaxSize().background(QorzScreenGradient).windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CustomerBrandLogo(Modifier.width(152.dp).height(152.dp))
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
    var pickupCity by remember { mutableStateOf("") }
    var pickupState by remember { mutableStateOf("") }
    var dropLat by remember { mutableStateOf<Double?>(null) }
    var dropLng by remember { mutableStateOf<Double?>(null) }
    var dropCity by remember { mutableStateOf("") }
    var dropState by remember { mutableStateOf("") }
    var bookings by remember { mutableStateOf(listOf<JSONObject>()) }
    var customer by remember { mutableStateOf<JSONObject?>(null) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var selectedBooking by remember { mutableStateOf<JSONObject?>(null) }
    var date by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var savedPlaces by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var savedMenuOpen by remember { mutableStateOf(false) }
    var homeService by remember { mutableStateOf("Book a Cab") }
    var homeSchedule by remember { mutableStateOf("Instant") }
    var homeAc by remember { mutableStateOf("Non-AC") }
    var pickupSuggestions by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var dropSuggestions by remember { mutableStateOf(listOf<CustomerPlace>()) }
    var pickupSearching by remember { mutableStateOf(false) }
    var dropSearching by remember { mutableStateOf(false) }
    var activeLocationField by remember { mutableStateOf("pickup") }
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
    val isRental = homeService == "Cab Rentals"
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
        containerColor = Color.Transparent,
        topBar = {
            Surface(color = Color.White.copy(alpha = 0.80f), shadowElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().height(88.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = QorzOrange, modifier = Modifier.size(28.dp)) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Home") }, onClick = { page = "Home"; menuOpen = false })
                            DropdownMenuItem(text = { Text("Booking History") }, onClick = { page = "Booking History"; menuOpen = false })
                            DropdownMenuItem(text = { Text("Support") }, onClick = { page = "Support"; menuOpen = false })
                            DropdownMenuItem(text = { Text("Profile") }, onClick = { page = "Profile"; menuOpen = false })
                            DropdownMenuItem(text = { Text("Notifications") }, onClick = { page = "Notifications"; menuOpen = false })
                            DropdownMenuItem(text = { Text("Sign out", color = Color(0xFFB23A32)) }, onClick = { activity.clearCustomerSession(); page = "Signed out"; message = "You have been signed out."; menuOpen = false })
                        }
                    }
                    CustomerBrandLogo(Modifier.width(82.dp).height(52.dp))
                    Column(Modifier.weight(1f).padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(customer?.optString("full_name").orEmpty().ifBlank { "QORZ Customer" }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(customer?.optString("customer_code").orEmpty().ifBlank { "Customer account" }, color = Color.White.copy(alpha=.88f), fontSize = 12.sp, maxLines = 1)
                    }
                    IconButton(onClick = { page = "Notifications" }) { Icon(Icons.Filled.Notifications, contentDescription = "Notifications", tint = QorzOrange, modifier = Modifier.size(30.dp)) }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White.copy(alpha = 0.80f), tonalElevation = 0.dp) {
                listOf("Home", "Booking History", "Support", "Profile").forEach { item ->
                    val navIcon = when(item) { "Booking History" -> Icons.Filled.History; "Support" -> Icons.Filled.SupportAgent; "Profile" -> Icons.Filled.Person; else -> Icons.Filled.Home }
                    NavigationBarItem(selected = page == item, onClick = { page = item }, icon = { Icon(navIcon, contentDescription = item) }, label = { Text(when(item) { "Booking History" -> "Bookings"; "Support" -> "Help"; else -> item }, maxLines = 1, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = QorzOrange, selectedTextColor = QorzOrange, indicatorColor = Color(0xFFFFE8D1), unselectedIconColor = QorzMuted, unselectedTextColor = QorzMuted))
                }
            }
        }
    ) { padding ->
        when (page) {
            "Home" -> {
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.fillMaxSize().padding(padding).background(QorzScreenGradient),
                    contentPadding=PaddingValues(start=16.dp,end=16.dp,top=16.dp,bottom=16.dp),
                    verticalArrangement=Arrangement.spacedBy(12.dp)
                ) {
                    item { Spacer(Modifier.height(30.dp)) }
                    item {
                        Surface(Modifier.fillMaxWidth(),color=Color.White,shape=RoundedCornerShape(24.dp),border=BorderStroke(1.dp,QorzLine),shadowElevation=2.dp) {
                            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
                                if (pickupLat != null && pickupLng != null && dropLat != null && dropLng != null && activeLocationField.isBlank()) {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("PICKUP LOCATION", color=QorzMuted, fontSize=9.sp, fontWeight=FontWeight.Bold)
                                                Text(pickup, color=QorzInk, fontSize=12.sp, maxLines=2, overflow=TextOverflow.Ellipsis)
                                            }
                                            TextButton(onClick={activeLocationField="pickup"}) { Text("Edit", color=QorzOrange) }
                                        }
                                        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("DROP LOCATION", color=QorzMuted, fontSize=9.sp, fontWeight=FontWeight.Bold)
                                                Text(drop, color=QorzInk, fontSize=12.sp, maxLines=2, overflow=TextOverflow.Ellipsis)
                                            }
                                            TextButton(onClick={activeLocationField="drop"}) { Text("Edit", color=QorzOrange) }
                                            IconButton(onClick={val p=pickup;pickup=drop;drop=p;val la=pickupLat;pickupLat=dropLat;dropLat=la;val lo=pickupLng;pickupLng=dropLng;dropLng=lo;val c=pickupCity;pickupCity=dropCity;dropCity=c;val st=pickupState;pickupState=dropState;dropState=st;routeKm=null;routeEta=null;routeGeometry=emptyList()}) { Icon(Icons.Filled.SwapVert, contentDescription="Swap locations", tint=QorzOrange) }
                                        }
                                    }
                                } else {
                                    val target = if (activeLocationField=="pickup") "pickup" else if (activeLocationField=="drop" || (pickupLat!=null && pickupLng!=null)) "drop" else "pickup"
                                    if (target=="drop" && pickupLat!=null && pickupLng!=null) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("PICKUP LOCATION SAVED", color=QorzMuted, fontSize=9.sp, fontWeight=FontWeight.Bold)
                                                Text(pickup, color=QorzInk, fontSize=12.sp, maxLines=2, overflow=TextOverflow.Ellipsis)
                                            }
                                            TextButton(onClick={pickup="";pickupLat=null;pickupLng=null;pickupCity="";pickupState="";pickupSuggestions=emptyList();pickupSearching=false;routeKm=null;routeEta=null;routeGeometry=emptyList();activeLocationField="pickup"}) { Text("Edit pickup", color=QorzOrange) }
                                        }
                                    }
                                    if (target=="pickup") {
                                        OutlinedTextField(value=pickup,onValueChange={pickup=it;pickupLat=null;pickupLng=null;pickupCity="";pickupState="";activeLocationField="pickup"},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Enter pickup area")},leadingIcon={Icon(Icons.Filled.LocationOn,contentDescription=null,tint=QorzOrange)},trailingIcon={IconButton(onClick={
                                            if(activity.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED || activity.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED){try{val lm=activity.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager;val loc=lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) ?: lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);if(loc!=null){pickup="Current Location";pickupLat=loc.latitude;pickupLng=loc.longitude;searchCenterLat=loc.latitude;searchCenterLng=loc.longitude;activeLocationField="drop";scope.launch{customerPhotonReverseGeocode(loc.latitude,loc.longitude)?.let{p->pickup=p.label;pickupCity=p.city;pickupState=p.state}}}else message="Turn on device location and try again."}catch(_:Exception){message="Current location is unavailable."}}else locationPermissionLauncher.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION))
                                        }){Icon(Icons.Filled.MyLocation,contentDescription="Current location",tint=QorzOrange)}},colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=QorzOrange,unfocusedBorderColor=QorzLine))
                                        if(activeLocationField=="pickup" && pickup.trim().length>=3 && pickupLat==null) Surface(Modifier.fillMaxWidth(),color=Color(0xFFFFFCF7),shape=RoundedCornerShape(12.dp),border=BorderStroke(1.dp,QorzLine)){Column(Modifier.fillMaxWidth().heightIn(max=240.dp).verticalScroll(rememberScrollState()).padding(vertical=4.dp)){when{pickupSearching->Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){CircularProgressIndicator(Modifier.size(16.dp),color=QorzOrange,strokeWidth=2.dp);Text("Searching locations…",color=QorzMuted,fontSize=12.sp)};pickupSuggestions.isNotEmpty()->pickupSuggestions.take(8).forEach{p->TextButton(onClick={pickup=p.label;pickupLat=p.lat;pickupLng=p.lon;pickupCity=p.city;pickupState=p.state;pickupSuggestions=emptyList();activeLocationField="drop"},modifier=Modifier.fillMaxWidth()){Text(p.label,color=QorzInk,modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Start)}};else->Text("No matching locations found. Try a nearby area or landmark.",Modifier.padding(12.dp),color=QorzMuted,fontSize=12.sp)}}}
                                        if(pickup.trim().length<3 && activeLocationField=="pickup") Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("Airport","Railway Station","Bus Stand").forEach{place->TextButton(onClick={pickup=place;pickupLat=null;pickupLng=null;pickupCity="";pickupState="";scope.launch{pickupSuggestions=customerPhotonSearch(place,searchCenterLat,searchCenterLng,true,activity)}}){Text(place,color=QorzOrange,fontSize=11.sp)}}}
                                    } else {
                                        OutlinedTextField(value=drop,onValueChange={drop=it;dropLat=null;dropLng=null;dropCity="";dropState="";activeLocationField="drop"},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Enter destination")},leadingIcon={Icon(Icons.Filled.LocationOn,contentDescription=null,tint=QorzOrange)},trailingIcon={IconButton(onClick={val p=pickup;pickup=drop;drop=p;val la=pickupLat;pickupLat=dropLat;dropLat=la;val lo=pickupLng;pickupLng=dropLng;dropLng=lo;activeLocationField="pickup"}){Icon(Icons.Filled.SwapVert,contentDescription="Swap locations",tint=QorzOrange)}},colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=QorzOrange,unfocusedBorderColor=QorzLine))
                                        if(activeLocationField=="drop" && drop.trim().length>=3 && dropLat==null) Surface(Modifier.fillMaxWidth(),color=Color(0xFFFFFCF7),shape=RoundedCornerShape(12.dp),border=BorderStroke(1.dp,QorzLine)){Column(Modifier.fillMaxWidth().heightIn(max=240.dp).verticalScroll(rememberScrollState()).padding(vertical=4.dp)){when{dropSearching->Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){CircularProgressIndicator(Modifier.size(16.dp),color=QorzOrange,strokeWidth=2.dp);Text("Searching locations…",color=QorzMuted,fontSize=12.sp)};dropSuggestions.isNotEmpty()->dropSuggestions.take(8).forEach{p->TextButton(onClick={drop=p.label;dropLat=p.lat;dropLng=p.lon;dropCity=p.city;dropState=p.state;dropSuggestions=emptyList();activeLocationField=""},modifier=Modifier.fillMaxWidth()){Text(p.label,color=QorzInk,modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Start)}};else->Text("No matching locations found. Try a nearby area or landmark.",Modifier.padding(12.dp),color=QorzMuted,fontSize=12.sp)}}}
                                        if(drop.trim().length<3 && activeLocationField=="drop") Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("Airport","Railway Station","Bus Stand").forEach{place->TextButton(onClick={drop=place;dropLat=null;dropLng=null;dropCity="";dropState="";scope.launch{dropSuggestions=customerPhotonSearch(place,searchCenterLat,searchCenterLng,false,activity)}}){Text(place,color=QorzOrange,fontSize=11.sp)}}}
                                    }
                                }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                                    TextButton(onClick={val target=if(activeLocationField=="drop" || (pickupLat!=null && dropLat==null))"drop" else "pickup";pinTarget=target;pinLabel="";pinLat=if(target=="drop")dropLat?:pickupLat?:12.9716 else pickupLat?:12.9716;pinLng=if(target=="drop")dropLng?:pickupLng?:77.5946 else pickupLng?:77.5946;pinDialogOpen=true}){Text("📍 Pin location",color=QorzOrange,fontWeight=FontWeight.Bold)}
                                    Box{TextButton(onClick={savedMenuOpen=true}){Text("Saved Locations",color=QorzMuted,fontWeight=FontWeight.Bold)};DropdownMenu(expanded=savedMenuOpen,onDismissRequest={savedMenuOpen=false}){if(savedPlaces.isEmpty())DropdownMenuItem(text={Text("No saved locations")},onClick={savedMenuOpen=false},enabled=false);savedPlaces.forEach{p->DropdownMenuItem(text={Text(p.label,maxLines=1)},onClick={if(activeLocationField=="drop" || (pickupLat!=null && dropLat==null)){drop=p.label;dropLat=p.lat;dropLng=p.lon;dropCity=p.city;dropState=p.state;activeLocationField=""}else{pickup=p.label;pickupLat=p.lat;pickupLng=p.lon;pickupCity=p.city;pickupState=p.state;activeLocationField="drop"};savedMenuOpen=false})}}}
                                }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    if (pickupLat != null && pickupLng != null) TextButton(onClick={scope.launch { val p=CustomerPlace(pickup,pickupLat!!,pickupLng!!,pickupCity,pickupState); val body=JSONObject().put("user_id",userId).put("label",p.label).put("place",JSONObject().put("label",p.label).put("lat",p.lat).put("lon",p.lon).put("city",p.city).put("state",p.state)); val result=activity.customerPost("/rest/v1/customer_saved_locations",body); if(result.ok){savedPlaces=(savedPlaces+p).distinctBy{it.label};message="Pickup saved."}else message=result.message.ifBlank{"Could not save pickup."} }}) { Text("Save pickup",color=QorzOrange,fontSize=11.sp) }
                                    if (dropLat != null && dropLng != null) TextButton(onClick={scope.launch { val p=CustomerPlace(drop,dropLat!!,dropLng!!,dropCity,dropState); val body=JSONObject().put("user_id",userId).put("label",p.label).put("place",JSONObject().put("label",p.label).put("lat",p.lat).put("lon",p.lon)); val result=activity.customerPost("/rest/v1/customer_saved_locations",body); if(result.ok){savedPlaces=(savedPlaces+p).distinctBy{it.label};message="Drop saved."}else message=result.message.ifBlank{"Could not save drop."} }}) { Text("Save drop",color=QorzOrange,fontSize=11.sp) }
                                }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                    HomeServiceImageTile("Book a Cab",R.drawable.bookacab_icon_new,homeService=="Book a Cab",Modifier.weight(1f)){homeService="Book a Cab";vehicle="Sedan"}
                                    HomeServiceImageTile("Book a Driver",R.drawable.bookadriver_icon_new,homeService=="Book a Driver",Modifier.weight(1f)){homeService="Book a Driver";vehicle="Sedan"}
                                    HomeServiceImageTile("Cab Rentals",R.drawable.cabrentals_new_icon,homeService=="Cab Rentals",Modifier.weight(1f)){homeService="Cab Rentals";vehicle="Hatchback"}
                                }
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    HomeChoiceGroup(Modifier.weight(1f),listOf("Instant","Advance"),homeSchedule){homeSchedule=it;if(it=="Instant"){date="";time=""}}
                                    if (isDriver) HomeChoiceGroup(Modifier.weight(1f),listOf("One way","Round trip"),driverTripType){driverTripType=it}
                                    else HomeChoiceGroup(Modifier.weight(1f),listOf("AC","Non-AC"),homeAc){homeAc=it}
                                }
                                if(homeSchedule=="Advance") Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    OutlinedButton(onClick={val c=java.util.Calendar.getInstance();android.app.DatePickerDialog(activity,{_,y,m,d->date="%04d-%02d-%02d".format(y,m+1,d)},c.get(java.util.Calendar.YEAR),c.get(java.util.Calendar.MONTH),c.get(java.util.Calendar.DAY_OF_MONTH)).show()},modifier=Modifier.weight(1f)){Text(if(date.isBlank())"Select date" else date,color=QorzInk)}
                                    OutlinedButton(onClick={val c=java.util.Calendar.getInstance();android.app.TimePickerDialog(activity,{_,h,m->time="%02d:%02d".format(h,m)},c.get(java.util.Calendar.HOUR_OF_DAY),c.get(java.util.Calendar.MINUTE),false).show()},modifier=Modifier.weight(1f)){Text(if(time.isBlank())"Select time" else time,color=QorzInk)}
                                }
                                if (homeService=="Book a Cab" && pickup.isNotBlank() && drop.isNotBlank() && pickupLat != null && pickupLng != null && dropLat != null && dropLng != null && routeKm != null) {
                                    val midLat = (pickupLat!! + dropLat!!) / 2.0
                                    val midLng = (pickupLng!! + dropLng!!) / 2.0
                                    val span = maxOf(kotlin.math.abs(pickupLat!! - dropLat!!), kotlin.math.abs(pickupLng!! - dropLng!!))
                                    val zoom = when { span < 0.02 -> 13.5; span < 0.08 -> 12.0; span < 0.25 -> 10.5; span < 0.8 -> 9.0; else -> 7.0 }
                                    Surface(Modifier.fillMaxWidth(), color = Color.White, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, QorzLine)) {
                                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                            CustomerMapView(
                                                Modifier.fillMaxWidth().height(190.dp),
                                                Triple(midLat, midLng, zoom),
                                                CustomerPlace(pickup, pickupLat!!, pickupLng!!),
                                                CustomerPlace(drop, dropLat!!, dropLng!!),
                                                routeGeometry = routeGeometry
                                            )
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(if (routeKm != null) "Route distance" else "Calculating route…", color = QorzMuted, fontSize = 11.sp)
                                                Text(if (routeKm != null) "%.1f km · %s min".format(routeKm, routeEta ?: 0) else "Please wait", color = QorzInk, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                                if(homeService=="Book a Cab" && pickupLat!=null && dropLat!=null && routeKm!=null){
                                    Text("Vehicle category",fontWeight=FontWeight.Bold,color=QorzInk)
                                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){vehicleOptions.forEach{v->FilterChip(selected=vehicle==v,onClick={vehicle=v},label={Text(v,fontSize=10.sp)},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Color(0xFFFFE4D0),selectedLabelColor=QorzOrange))}}
                                } else if(homeService=="Book a Driver"){
                                    Text("Driver booking options",fontWeight=FontWeight.Bold,color=QorzInk)
                                    Text("Your car details",fontWeight=FontWeight.Bold,color=QorzInk)
                                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){listOf("Manual","Automatic").forEach{v->FilterChip(selected=driverGear==v,onClick={driverGear=v},label={Text(v,fontSize=10.sp)})}}
                                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){listOf("Hatchback","Sedan","SUV").forEach{v->FilterChip(selected=driverVehicle==v,onClick={driverVehicle=v},label={Text(v,fontSize=10.sp)})}}
                                    if(cityTrip && driverTripType=="Round trip") Row(verticalAlignment=Alignment.CenterVertically){Text("Required hours (minimum 2)",Modifier.weight(1f),color=QorzMuted);TextButton(onClick={driverHours=(driverHours-1).coerceAtLeast(2)}){Text("−")};Text("$driverHours");TextButton(onClick={driverHours=(driverHours+1).coerceAtMost(24)}){Text("+")}}
                                    if(!cityTrip && driverTripType=="Round trip") Row(verticalAlignment=Alignment.CenterVertically){Text("Number of days",Modifier.weight(1f),color=QorzMuted);TextButton(onClick={bookingDays=(bookingDays-1).coerceAtLeast(1)}){Text("−")};Text("$bookingDays");TextButton(onClick={bookingDays=(bookingDays+1).coerceAtMost(30)}){Text("+")}}
                                } else if(homeService=="Cab Rentals" && pickupLat!=null && dropLat!=null && (cityTrip || routeKm!=null)) {
                                    Text("Rental vehicle category",fontWeight=FontWeight.Bold,color=QorzInk)
                                    Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){listOf("Hatchback","Sedan","Ertiga","Crysta").forEach{v->FilterChip(selected=vehicle==v,onClick={vehicle=v},label={Text(v,fontSize=10.sp)})}}
                                    Text("Rental package",fontWeight=FontWeight.Bold,color=QorzInk)
                                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("4h / 40km","8h / 80km","12h / 120km").forEachIndexed{i,v->FilterChip(selected=selectedPackage==i,onClick={selectedPackage=i},label={Text(v,fontSize=10.sp)})}}
                                    Row(verticalAlignment=Alignment.CenterVertically){Text("Days",Modifier.weight(1f),color=QorzMuted);TextButton(onClick={bookingDays=(bookingDays-1).coerceAtLeast(1)}){Text("−")};Text("$bookingDays");TextButton(onClick={bookingDays=(bookingDays+1).coerceAtMost(30)}){Text("+")}}
                                }
                                if(routeKm!=null) Text("Road distance: %.1f km · ETA %s min".format(routeKm,routeEta?:0),fontSize=11.sp,color=QorzMuted)
                                if(pickupLat!=null && dropLat!=null && routeKm!=null) Surface(Modifier.fillMaxWidth(),color=Color(0xFFFFFBF5),shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,QorzLine)){
                                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                        Text("Rate card estimate",fontSize=12.sp,color=QorzMuted)
                                        Text(if(fareEstimate>0)"₹"+kotlin.math.round(fareEstimate).toInt() else "Choose pickup and destination to calculate",fontSize=21.sp,fontWeight=FontWeight.ExtraBold,color=QorzInk)
                                        Text("Final fare may vary by route, waiting, tolls and applicable rules.",fontSize=10.sp,color=QorzMuted)
                                        Button(onClick={
                                            if(userId.isBlank()){message="Please sign in again to book.";return@Button}
                                            if(pickup.isBlank()||drop.isBlank()||pickupLat==null||dropLat==null){message="Choose pickup and destination from location suggestions.";return@Button}
                                            if(homeSchedule=="Advance"&&(date.isBlank()||time.isBlank())){message="Select advance booking date and time.";return@Button}
                                            val needsRoadDistance = homeService=="Book a Cab" || (homeService=="Cab Rentals" && !cityTrip) || (homeService=="Book a Driver" && !cityTrip && driverTripType=="One way");if(needsRoadDistance && routeKm==null){message="Please wait for the road distance calculation.";return@Button};if(fareEstimate<=0){message="Fare cannot be calculated for this route.";return@Button};if(bookings.any{val st=it.optString("status").lowercase();val active=st !in listOf("completed","cancelled","rejected","expired");active && it.optString("service_type").startsWith(if(homeService=="Book a Driver")"driver_" else if(homeService=="Cab Rentals")"rental_" else "cab_")}){message="You already have an active booking for this service.";return@Button}
                                            if(bookingBusy)return@Button
                                            scope.launch{
                                                bookingBusy=true;message=""
                                                val scheduled=if(homeSchedule=="Advance") "${date}T${time}:00+05:30" else null
                                                val serviceLabel=when(homeService){"Book a Driver"->if(cityTrip)"driver_city" else "driver_outstation";"Cab Rentals"->if(cityTrip)"rental_city" else "rental_outstation";else->if(cityTrip)"cab_city" else "cab_outstation"}
                                                val vehicleLabel=if(homeService=="Book a Driver")"Driver ($driverVehicle)" else vehicle
                                                val bookingService=when(homeService){"Book a Driver"->"driver";"Cab Rentals"->"rental";else->"cab"}
                                                val tripType=if(bookingService=="cab")"one-way" else if(driverTripType=="One way")"one-way" else "round-trip"
                                                val rentalCity=bookingService=="rental" && cityTrip
                                                val rentalVehicleKey=when(vehicle){"Ertiga"->"MPV";"Crysta"->"SUV";else->vehicle}
                                                val rentalExtraHour=when(rentalVehicleKey){"Hatchback"->250;"Sedan"->275;"MPV"->350;else->400}
                                                val rentalExtraKm=when(rentalVehicleKey){"Hatchback"->18;"Sedan"->20;"MPV"->22;else->26}
                                                val details=JSONObject()
                                                    .put("service",bookingService)
                                                    .put("area",if(cityTrip)"city" else "outstation")
                                                    .put("booking_schedule",if(homeSchedule=="Advance")"later" else "now")
                                                    .put("trip_type",tripType)
                                                    .put("ac_preference",if(bookingService=="driver")JSONObject.NULL else homeAc)
                                                    .put("distance_km",routeKm ?: JSONObject.NULL)
                                                    .put("eta_minutes",routeEta ?: JSONObject.NULL)
                                                    .put("hours",if(bookingService=="driver" && cityTrip)driverHours else JSONObject.NULL)
                                                    .put("days",if((bookingService=="driver" && !cityTrip) || (bookingService=="rental" && !cityTrip))bookingDays else JSONObject.NULL)
                                                    .put("rental_package",if(rentalCity)listOf("4 hours / 40 km","8 hours / 80 km","12 hours / 120 km")[selectedPackage] else JSONObject.NULL)
                                                    .put("rental_included_hours",if(rentalCity)listOf(4,8,12)[selectedPackage] else JSONObject.NULL)
                                                    .put("rental_included_km",if(rentalCity)listOf(40,80,120)[selectedPackage] else JSONObject.NULL)
                                                    .put("rental_extra_hour_charge",if(rentalCity)rentalExtraHour else JSONObject.NULL)
                                                    .put("rental_extra_km_charge",if(rentalCity)rentalExtraKm else JSONObject.NULL)
                                                    .put("gear",if(bookingService=="driver")driverGear else JSONObject.NULL)
                                                    .put("customer_vehicle_class",if(bookingService=="driver")driverVehicle else JSONObject.NULL)
                                                    .put("note",if(bookingService=="rental" && homeAc=="AC")"AC/Non-AC is a preference only; same fare. Subject to availability." else JSONObject.NULL)
                                                    .put("toll_parking","Actual charges, if applicable, are extra.")
                                                    .put("pickup_lat",pickupLat).put("pickup_lng",pickupLng)
                                                    .put("drop_lat",dropLat).put("drop_lng",dropLng)
                                                if(homeSchedule=="Instant") details.put("search_started_at",java.time.Instant.now().toString())
                                                val payload=JSONObject().put("user_id",userId).put("service_type",serviceLabel).put("vehicle_type",vehicleLabel).put("pickup",pickup).put("dropoff",drop).put("scheduled_at",scheduled ?: JSONObject.NULL).put("estimated_fare",fareEstimate).put("status","requested").put("booking_details",details)
                                                val result=activity.customerPost("/rest/v1/bookings",payload)
                                                val row=result.body.optJSONArray("rows")?.optJSONObject(0)
                                                if(result.ok&&row!=null){
                                                    val id=row.optString("id")
                                                    val bookingCode=row.optString("booking_code")
                                                    if(homeSchedule=="Advance") {
                                                        message="Advance booking $bookingCode created."
                                                    } else {
                                                        val dispatch=activity.dispatchCustomerBooking(id)
                                                        message=if(dispatch.ok) {
                                                            "Booking $bookingCode created. Hero search has been started."
                                                        } else {
                                                            "Booking $bookingCode saved, but live Hero search could not start: ${dispatch.message.ifBlank{"Please retry from My Bookings."}}"
                                                        }
                                                    }
                                                    refreshCustomerData()
                                                } else message=result.message.ifBlank{"Booking could not be created. Please retry."}
                                                bookingBusy=false
                                            }
                                        },modifier=Modifier.fillMaxWidth(),enabled=!bookingBusy&&fareEstimate>0&&(!(homeService=="Book a Cab" || (homeService=="Cab Rentals" && !cityTrip) || (homeService=="Book a Driver" && !cityTrip && driverTripType=="One way")) || routeKm!=null),colors=ButtonDefaults.buttonColors(containerColor=QorzOrange),shape=RoundedCornerShape(14.dp)){if(bookingBusy)CircularProgressIndicator(Modifier.size(18.dp),color=Color.White,strokeWidth=2.dp)else Text(if(homeSchedule=="Advance")"Confirm Advance Booking" else "Confirm Booking",fontWeight=FontWeight.Bold)}
                                        if(message.isNotBlank() && !message.contains("temporarily unavailable",true) && !message.contains("server configuration",true)) Text(message,color=QorzMuted,fontSize=11.sp)
                                    }
                                }
                            }
                        }
                    }
                    item { TrustFeatureCard(R.drawable.reliable_bookings,"Reliable bookings","Clear booking updates from QORZ") }
                    item { TrustFeatureCard(R.drawable.india_wide_locations,"India-wide locations","Coverage across 200+ cities nationwide") }
                    item { TrustFeatureCard(R.drawable.simple_scheduling,"Simple scheduling","Schedule rides up to 30 days in advance") }
                    item { Text("© 2026 QORZ Technologies     Version 1.0",Modifier.fillMaxWidth(),color=QorzMuted,textAlign=TextAlign.Center,fontSize=12.sp) }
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
            "Profile" -> {
                Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("My Profile", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                    Text(customer?.optString("full_name")?.takeIf { it.isNotBlank() } ?: "QORZ Customer", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Customer ID: ${customer?.optString("customer_code") ?: "Loading…"}", color = QorzMuted)
                    Text("Mobile: ${customer?.optString("phone") ?: "—"}", color = QorzMuted)
                    Text("Email: ${customer?.optString("email") ?: "—"}", color = QorzMuted)
                    OutlinedButton(onClick = { scope.launch { loading = true; refreshCustomerData(); loading = false } }) { Text("Refresh profile and bookings", color = QorzOrange) }
                    TextButton(onClick = { activity.clearCustomerSession(); page = "Signed out"; message = "You have been signed out." }) { Text("Sign out", color = Color(0xFFB23A32)) }
                }
            }
            "Support" -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) { Text("QORZ Support", fontSize = 23.sp, fontWeight = FontWeight.Bold); Text("Contact QORZ support for booking assistance.", color = QorzMuted) }
            "Notifications" -> Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) { Text("Notifications", fontSize = 23.sp, fontWeight = FontWeight.Bold); Text("Booking updates are reflected in Booking History.", color = QorzMuted) }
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
private fun HomeServiceImageTile(label: String, image: Int, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier = modifier.height(124.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color(0xFFFFD9B8) else Color.White)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Image(
            painter = painterResource(image),
            contentDescription = label,
            modifier = Modifier.fillMaxWidth().weight(1f).scale(if (pressed) 0.94f else 1f)
                .clip(RoundedCornerShape(12.dp))
                .then(if (pressed) Modifier.border(2.dp, Color(0xFF299B61), RoundedCornerShape(12.dp)) else Modifier),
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

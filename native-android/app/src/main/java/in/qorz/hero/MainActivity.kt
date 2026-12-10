package `in`.qorz.hero

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.DisposableEffect
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val QORZ_API = "https://hero.qorz.in"
private val CanvasCream = Color(0xFFFFF9DD)
private val CardWhite = Color.White
private val Ink = Color(0xFF4B3028)
private val Muted = Color(0xFF8A7469)
private val Orange = Color(0xFFE76523)
private val Line = Color(0xFFEADCCD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(255, 249, 221)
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
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1800); showSplash = false }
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
    Box(
        modifier = Modifier.fillMaxSize().background(CanvasCream).statusBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BrandLogo(Modifier.width(116.dp).height(134.dp))
            Spacer(Modifier.height(18.dp))
            Text(
                text = "QORZ TECHNOLOGIES",
                color = Ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "QORZ HERO",
                color = Orange,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.4.sp
            )
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(23.dp),
                color = Orange,
                strokeWidth = 2.2.dp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "GETTING THINGS READY",
                color = Muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp
            )
        }
    }
}

private enum class PartnerTab(val label: String) { HOME("Home"), EARNINGS("Earnings"), REWARDS("Rewards"), TRIPS("My Trips"), ACCOUNT("Account") }

@Composable
private fun PartnerDashboardScreen(onLogout: () -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    var partner by remember { mutableStateOf<JSONObject?>(null) }
    var selected by remember { mutableStateOf(PartnerTab.HOME) }
    var online by remember { mutableStateOf(false) }
    var showNotifications by remember { mutableStateOf(false) }
    BackHandler(enabled = selected != PartnerTab.HOME) { selected = PartnerTab.HOME }
    suspend fun refresh(showLoader: Boolean = true) {
        if (showLoader) { loading = true; message = "" }
        try {
            val result = getQorz("/api/partner/native-dashboard", activity.partnerAccessToken())
            if (result.ok) { partner = result.body.optJSONObject("partner"); if (partner == null) message = "Dashboard data was empty." }
            else { message = result.message; if (message.contains("Session expired", true) || message.contains("sign-in required", true)) onLogout() }
        } catch (e: Exception) { message = e.message ?: "Could not load dashboard." }
        finally { if (showLoader) loading = false }
    }
    LaunchedEffect(Unit) {
        refresh()
        while (true) {
            kotlinx.coroutines.delay(60_000)
            refresh(showLoader = false)
        }
    }
    val p = partner
    Column(Modifier.fillMaxSize().background(CanvasCream).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFFF36B21)).padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painterResource(R.drawable.qorz_main_logo), "QORZ",
                Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(5.dp)
            )
            Column(Modifier.padding(start = 8.dp)) {
                Text("QORZ", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.1.sp)
                Text("QORZ HERO", color = Color.White.copy(alpha = .85f), fontSize = 8.sp, letterSpacing = 1.1.sp)
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (online) Color(0xFF267A45) else Color(0xFFB83B35),
                onClick = { online = !online }
            ) {
                Row(
                    Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(Color.White))
                    Text(if (online) "ONLINE" else "OFFLINE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(9.dp))
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color.White.copy(alpha = .18f),
                onClick = { showNotifications = true }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("♧", color = Color.White, fontSize = 22.sp)
                    Text("•", Modifier.align(Alignment.TopEnd).padding(end = 7.dp, top = 1.dp), color = Color.White, fontSize = 14.sp)
                }
            }
        }
        if (showNotifications) {
            AlertDialog(
                onDismissRequest = { showNotifications = false },
                title = { Text("Notifications", fontWeight = FontWeight.Bold) },
                text = { Text("Booking and account notifications will appear here when notification services are connected.") },
                confirmButton = {
                    TextButton(onClick = { showNotifications = false }) { Text("CLOSE", color = Orange) }
                },
                containerColor = Color.White
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Orange) }
            p == null -> Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(message.ifBlank { "Hero information could not be loaded." }, color = Color(0xFFB23A32), textAlign = TextAlign.Center)
                Button(onClick = { scope.launch { refresh() } }, colors = ButtonDefaults.buttonColors(containerColor = Orange)) { Text("RETRY") }
                TextButton(onClick = onLogout) { Text("LOG OUT", color = Orange) }
            }
            else -> when (selected) {
                PartnerTab.HOME -> PartnerHomeContent(p, online)
                PartnerTab.EARNINGS -> PartnerInfoContent("MONEY & PAYOUTS", "Earnings & Wallet", "₹" + String.format("%.2f", p.optDouble("walletBalance", 0.0)), "Available wallet balance. Recharge and transaction history.")
                PartnerTab.REWARDS -> PartnerInfoContent("QORZ HERO CLUB", "Rewards & Progress", p.optInt("completedTrips", 0).toString() + " completed trips", "Milestones: 1 trip · 10 trips · 50 trips")
                PartnerTab.TRIPS -> PartnerInfoContent("YOUR BOOKINGS", "My Trips", "Bookings will appear here", "Active, completed and cancelled trips.")
                PartnerTab.ACCOUNT -> PartnerAccountContent(p, onLogout)
            }
        }
        }
        NavigationBar(containerColor = Color(0xFF30343A)) {
            PartnerTab.entries.forEach { tab ->
                NavigationBarItem(selected = selected == tab, onClick = { selected = tab },
                    icon = { Text(when(tab) { PartnerTab.HOME -> "⌂"; PartnerTab.EARNINGS -> "₹"; PartnerTab.REWARDS -> "★"; PartnerTab.TRIPS -> "▤"; PartnerTab.ACCOUNT -> "●" }, fontSize = 18.sp) },
                    label = { Text(tab.label, fontSize = 9.sp, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = Color(0xFFFF8A32), selectedTextColor = Color(0xFFFF8A32), indicatorColor = Color(0xFF484D54), unselectedIconColor = Color.White, unselectedTextColor = Color.White))
            }
        }
    }
}

@Composable
private fun PartnerHomeContent(p: JSONObject, online: Boolean) {
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(top = 17.dp, bottom = 18.dp)) {
        item {
            Text("GOOD TO SEE YOU", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
            Text("Hello, " + p.optString("name", "Hero") + " 👋", color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text(if (online) "You are online and ready for bookings" else "You are offline · Go online to receive bookings", color = Muted, fontSize = 12.sp)
        }
        item {
            Card(shape = RoundedCornerShape(19.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Box(Modifier.fillMaxWidth().height(245.dp)) {
                    Box(
                        Modifier.fillMaxSize().background(Color(0xFFE9EDF1)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Map temporarily paused for crash testing",
                            color = Muted,
                            fontSize = 12.sp
                        )
                    }
                    Surface(Modifier.align(Alignment.TopStart).padding(12.dp), shape = RoundedCornerShape(12.dp), color = Color.White) {
                        Text("Live map · OpenStreetMap", Modifier.padding(10.dp), color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = Color.White.copy(alpha = .96f)) {
                        Text("Your location and nearby bookings", Modifier.padding(10.dp), color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PartnerStatCard("TODAY'S TRIPS", p.optInt("todayTrips", 0).toString(), Modifier.weight(1f))
                PartnerStatCard("THIS MONTH", "₹" + String.format("%.0f", p.optDouble("monthEstimate", 0.0)), Modifier.weight(1f))
                PartnerStatCard("ACTIVE TRIPS", p.optInt("activeTrips", 0).toString(), Modifier.weight(1f))
            }
        }
        item {
            Card(shape = RoundedCornerShape(17.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("ACCOUNT STATUS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(p.optString("approvalStatus", "pending").replaceFirstChar { it.uppercase() }, color = if (p.optString("approvalStatus") == "approved") Color(0xFF287A43) else Orange, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Application: " + p.optString("applicationStatus", "pending").replace('_', ' '), color = Muted, fontSize = 12.sp)
                    if (p.optBoolean("isBlocked") || !p.optBoolean("isActive", true)) Text("Your account is restricted. Contact QORZ support.", color = Color(0xFFB23A32), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun NativePartnerMap(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val locationManager = remember { context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager }
    var currentLocation by remember { mutableStateOf<android.location.Location?>(null) }
    var permissionGranted by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    var mapView by remember { mutableStateOf<org.maplibre.android.maps.MapView?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    var locationMarker by remember { mutableStateOf<org.maplibre.android.annotations.Marker?>(null) }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionGranted = result[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    LaunchedEffect(Unit) {
        if (!permissionGranted) permissionLauncher.launch(arrayOf(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ))
    }

    DisposableEffect(permissionGranted, locationManager) {
        if (!permissionGranted) return@DisposableEffect onDispose { }
        val listener = object : android.location.LocationListener {
            override fun onLocationChanged(location: android.location.Location) { currentLocation = location }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        try {
            val providers = locationManager.getProviders(true)
            providers.forEach { provider ->
                try {
                    @Suppress("MissingPermission")
                    locationManager.getLastKnownLocation(provider)?.let { last ->
                        if (currentLocation == null || last.time > (currentLocation?.time ?: 0L)) currentLocation = last
                    }
                    @Suppress("MissingPermission")
                    locationManager.requestLocationUpdates(provider, 3000L, 5f, listener, android.os.Looper.getMainLooper())
                } catch (_: Exception) { }
            }
        } catch (_: SecurityException) { }
        onDispose { try { locationManager.removeUpdates(listener) } catch (_: Exception) { } }
    }

    androidx.compose.ui.viewinterop.AndroidView(modifier = modifier, factory = { ctx ->
        org.maplibre.android.maps.MapView(ctx).also { view ->
            mapView = view
            view.onCreate(null)
            view.getMapAsync { map ->
                map.setStyle("https://demotiles.maplibre.org/style.json") {
                    mapReady = true
                    currentLocation?.let { loc ->
                        val point = org.maplibre.android.geometry.LatLng(loc.latitude, loc.longitude)
                        locationMarker = map.addMarker(org.maplibre.android.annotations.MarkerOptions().position(point).title("Your current location"))
                        map.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(point, 15.0))
                    }
                }
                map.uiSettings.isCompassEnabled = true
            }
        }
    }, update = {
        val loc = currentLocation
        if (mapReady && loc != null) {
            mapView?.getMapAsync { map ->
                val point = org.maplibre.android.geometry.LatLng(loc.latitude, loc.longitude)
                val marker = locationMarker
                if (marker == null) {
                    locationMarker = map.addMarker(org.maplibre.android.annotations.MarkerOptions().position(point).title("Your current location"))
                    map.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(point, 15.0))
                } else {
                    marker.position = point
                }
            }
        }
    })

    DisposableEffect(lifecycle, mapView) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> mapView?.onStart()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> mapView?.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> mapView?.onPause()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> mapView?.onStop()
                androidx.lifecycle.Lifecycle.Event.ON_DESTROY -> mapView?.onDestroy()
                else -> Unit
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer); mapView?.onDestroy(); mapView = null }
    }
}

@Composable
private fun PartnerStatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(title, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, lineHeight = 11.sp)
        }
    }
}

@Composable
private fun PartnerInfoContent(eyebrow: String, title: String, value: String, detail: String) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text(eyebrow, color = Orange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
        Text(title, color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(value, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(detail, color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
    }
}

@Composable
private fun PartnerAccountContent(p: JSONObject, onLogout: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("YOUR PROFILE", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
        Text("Account", color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(p.optString("name", "QORZ Hero"), color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(p.optString("phone"), color = Muted, fontSize = 13.sp)
                HorizontalDivider(color = Line)
                Text("Vehicle: " + p.optString("vehicleType", "Not added"), color = Ink, fontSize = 14.sp)
                Text("Number: " + p.optString("vehicleNumber", "Not added"), color = Muted, fontSize = 13.sp)
                Text("Verification: " + p.optString("approvalStatus", "pending"), color = Muted, fontSize = 13.sp)
            }
        }
        OutlinedButton(onClick = onLogout, Modifier.fillMaxWidth()) { Text("LOG OUT", color = Orange) }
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

    var autoVerifyAttempted by remember { mutableStateOf(false) }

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

    fun verifyOtp() {
        if (busy || otp.length != 6) return
        autoVerifyAttempted = true
        request(
            "/api/partner/whatsapp-otp/verify",
            JSONObject().put("phone", phone).put("otp", otp)
        ) { result ->
            val session = result.optJSONObject("session")
            val access = session?.optString("access_token").orEmpty()
            val refresh = session?.optString("refresh_token").orEmpty()
            val userId = result.optString("userId")
            if (access.isBlank() || refresh.isBlank() || userId.isBlank()) {
                error = "Verification succeeded but the Hero session was incomplete."
            } else {
                activity.savePartnerSession(access, refresh, userId)
                otp = ""; otpSent = false
                error = ""
                onLoginSuccess()
            }
        }
    }

    LaunchedEffect(otp, otpSent, busy) {
        if (otpSent && otp.length == 6 && !busy && !autoVerifyAttempted) verifyOtp()
        if (otp.length < 6) autoVerifyAttempted = false
    }

    Box(
        Modifier.fillMaxSize().background(CanvasCream).statusBarsPadding().imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 22.dp).padding(top = 20.dp, bottom = 20.dp),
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
                    BrandLogo(Modifier.align(Alignment.CenterHorizontally).width(82.dp).height(100.dp))
                    Text(
                        "QORZ HERO APP",
                        fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp, color = Color(0xFFB65C39)
                    )
                    Text(
                        if (registerMode) "Create Hero Account" else "Hero Login",
                        fontSize = 28.sp, lineHeight = 33.sp,
                        fontWeight = FontWeight.Bold, color = Ink
                    )
                    Text(
                        if (registerMode)
                            "Create your QORZ Hero account with your WhatsApp number. Name, email, vehicle number, driving licence and documents can all be added later."
                        else "Log in to your existing QORZ Hero account using your registered WhatsApp number.",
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
                                error = ""; phoneChecked = false; isRegistered = null; otpSent = false; otp = ""; autoVerifyAttempted = false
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
                            Text("Enter the 6-digit WhatsApp OTP", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF775E52))
                            OutlinedTextField(
                                value = otp,
                                onValueChange = {
                                    otp = it.filter(Char::isDigit).take(6)
                                    if (it.filter(Char::isDigit).length < 6) autoVerifyAttempted = false
                                },
                                modifier = Modifier.fillMaxWidth().height(66.dp),
                                singleLine = true,
                                placeholder = { Text("•  •  •  •  •  •", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                                    letterSpacing = 7.sp, textAlign = TextAlign.Center
                                ),
                                visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Orange, unfocusedBorderColor = Line,
                                    cursorColor = Orange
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
                                            "This number is already registered. Please use Hero Login."
                                        else
                                            "This number is not registered. Tap Create Hero Account below to sign up."
                                    } else {
                                        request(
                                            "/api/partner/whatsapp-otp/send",
                                            JSONObject().put("phone", phone)
                                        ) {
                                            otpSent = true
                                            otp = ""
                                            autoVerifyAttempted = false
                                            error = "6-digit WhatsApp OTP sent. Enter it below."
                                        }
                                    }
                                }
                                !otpSent -> {
                                    if ((!registerMode && isRegistered != true) || (registerMode && isRegistered == true)) {
                                        error = if (registerMode)
                                            "This number is already registered. Please use Hero Login."
                                        else
                                            "This number is not registered. Tap Create Hero Account below to sign up."
                                    } else request(
                                        "/api/partner/whatsapp-otp/send",
                                        JSONObject().put("phone", phone)
                                    ) {
                                        otpSent = true; otp = ""; autoVerifyAttempted = false
                                        error = "6-digit WhatsApp OTP sent. Enter it below."
                                    }
                                }
                                else -> verifyOtp()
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
                            if (registerMode) "Already have an account? Login" else "Create Hero Account",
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
                "QORZ Hero App",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontSize = 10.sp, color = Muted
            )
        }
    }
}

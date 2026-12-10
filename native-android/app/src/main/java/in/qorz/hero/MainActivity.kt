package `in`.qorz.hero

import android.os.Bundle
import android.util.Log
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import androidx.compose.ui.viewinterop.AndroidView
import org.maplibre.android.maps.MapView
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import android.app.DatePickerDialog
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Notifications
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
private val CanvasCream = Color.White
private val CardWhite = Color.White
private val Ink = Color(0xFF24282D)
private val Muted = Color(0xFF747B83)
private val Orange = Color(0xFFE76523)
private val Line = Color(0xFFE3E6E9)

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

    override fun onStart() {
        super.onStart()
        if (isPartnerOnline()) startService(Intent(this, FloatingBubbleService::class.java).setAction(FloatingBubbleService.ACTION_APP_FOREGROUND))
    }

    override fun onStop() {
        if (isPartnerOnline()) startService(Intent(this, FloatingBubbleService::class.java).setAction(FloatingBubbleService.ACTION_APP_BACKGROUND))
        super.onStop()
    }

    fun isPartnerOnline(): Boolean = getSharedPreferences("qorz_partner_state", MODE_PRIVATE).getBoolean("partner_online", false)

    fun setPartnerOnline(online: Boolean) {
        getSharedPreferences("qorz_partner_state", MODE_PRIVATE).edit().putBoolean("partner_online", online).apply()
        val intent = Intent(this, FloatingBubbleService::class.java)
        if (online) { intent.action = FloatingBubbleService.ACTION_ENABLE; startForegroundService(intent) }
        else { intent.action = FloatingBubbleService.ACTION_STOP; startService(intent) }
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
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(2400); showSplash = false }
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Orange, onPrimary = Color.White,
        background = Color.White, surface = CardWhite, onSurface = Ink
    )) {
        Surface(Modifier.fillMaxSize(), color = Color.White) {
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
        painter = painterResource(R.drawable.qorz_main_logo_vertical_new),
        contentDescription = "QORZ",
        modifier = modifier.width(116.dp).height(92.dp)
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
            BrandLogo(Modifier.width(190.dp).height(150.dp))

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
private fun PartnerBellIcon() {
    Canvas(Modifier.size(22.dp)) {
        val bell = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.20f, size.height * 0.70f)
            lineTo(size.width * 0.28f, size.height * 0.59f)
            lineTo(size.width * 0.28f, size.height * 0.40f)
            quadraticTo(size.width * 0.28f, size.height * 0.17f, size.width * 0.50f, size.height * 0.15f)
            quadraticTo(size.width * 0.72f, size.height * 0.17f, size.width * 0.72f, size.height * 0.40f)
            lineTo(size.width * 0.72f, size.height * 0.59f)
            lineTo(size.width * 0.80f, size.height * 0.70f)
            close()
        }
        drawPath(bell, Color.White)
        drawLine(Color.White, Offset(size.width * 0.20f, size.height * 0.73f), Offset(size.width * 0.80f, size.height * 0.73f), strokeWidth = 2.dp.toPx())
        drawCircle(Color.White, radius = size.width * 0.07f, center = Offset(size.width * 0.50f, size.height * 0.84f))
    }
}

@Composable
private fun PartnerNotificationsContent(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.White).statusBarsPadding().padding(horizontal = 22.dp)) {
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Notifications", Modifier.weight(1f), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onBack) { Text("CLOSE", color = Orange, fontWeight = FontWeight.Bold) }
        }
        HorizontalDivider(color = Line)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Filled.Notifications, contentDescription = null, tint = Muted, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(14.dp))
            Text("No notifications yet", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("New booking and account updates will appear here.", color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PartnerDashboardScreen(onLogout: () -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    var partner by remember { mutableStateOf<JSONObject?>(null) }
    var walletData by remember { mutableStateOf<JSONObject?>(null) }
    var walletLoading by remember { mutableStateOf(false) }
    var walletError by remember { mutableStateOf("") }
    var tripsData by remember { mutableStateOf<JSONObject?>(null) }
    var tripsLoading by remember { mutableStateOf(false) }
    var tripsError by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(PartnerTab.HOME) }
    var showNotifications by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(activity.isPartnerOnline()) }
    val overlayPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(activity)) { online = true; activity.setPartnerOnline(true) }
        else Toast.makeText(activity, "Overlay permission is needed for the online booking reminder bubble.", Toast.LENGTH_LONG).show()
    }
    BackHandler(enabled = showNotifications || selected != PartnerTab.HOME) {
        if (showNotifications) showNotifications = false else selected = PartnerTab.HOME
    }
    suspend fun refreshWallet() {
        walletLoading = true
        try {
            val result = getQorz("/api/partner/native-wallet", activity.partnerAccessToken())
            if (result.ok) { walletData = result.body; walletError = "" }
            else {
                walletError = result.message
                if (result.message.contains("Session expired", true) || result.message.contains("sign-in required", true)) { walletError = ""; onLogout() }
            }
        } catch (e: Exception) { walletError = e.message ?: "Could not refresh wallet." }
        finally { walletLoading = false }
    }
    suspend fun refreshTrips() {
        tripsLoading = true
        tripsError = ""
        try {
            val result = getQorz("/api/partner/native-trips", activity.partnerAccessToken())
            if (result.ok) tripsData = result.body
            else {
                tripsError = result.message
                if (result.message.contains("Session expired", true) || result.message.contains("sign-in required", true)) { tripsError = ""; onLogout() }
            }
        } catch (e: Exception) {
            tripsError = e.message ?: "Could not load completed trips."
        } finally {
            tripsLoading = false
        }
    }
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
    LaunchedEffect(selected) { if (selected == PartnerTab.EARNINGS) { refreshWallet(); while (true) { kotlinx.coroutines.delay(30_000); refreshWallet() } } }
    LaunchedEffect(selected) { if (selected == PartnerTab.TRIPS || selected == PartnerTab.REWARDS) refreshTrips() }
    val p = partner
    fun toggleOnline() {
        if (online) { online = false; activity.setPartnerOnline(false) }
        else if (Settings.canDrawOverlays(activity)) { online = true; activity.setPartnerOnline(true) }
        else overlayPermissionLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName)))
    }
    Box(Modifier.fillMaxSize().background(Color.White).statusBarsPadding()) {
        if (showNotifications) {
            PartnerNotificationsContent(onBack = { showNotifications = false })
        } else {
            Column(Modifier.fillMaxSize().background(Color.White)) {
                Row(Modifier.fillMaxWidth().height(64.dp).background(Color.White).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.qorz_main_logo_vertical_new), "QORZ", Modifier.width(76.dp).height(54.dp))
                    Spacer(Modifier.weight(1f))
                    Surface(onClick = { showNotifications = true }, shape = RoundedCornerShape(14.dp), color = Color.White,
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE6E8EB)), modifier = Modifier.size(42.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Notifications, "Notifications", tint = Color(0xFF30363D), modifier = Modifier.size(22.dp))
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFF0F1F2))
                Box(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
                    when {
                        loading -> Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Orange) }
                        p == null -> Column(Modifier.fillMaxSize().background(Color.White).padding(22.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(message.ifBlank { "Hero information could not be loaded." }, color = Color(0xFFB23A32), textAlign = TextAlign.Center)
                            Button(onClick = { scope.launch { refresh() } }, colors = ButtonDefaults.buttonColors(containerColor = Orange)) { Text("RETRY") }
                            TextButton(onClick = onLogout) { Text("LOG OUT", color = Orange) }
                        }
                        else -> when (selected) {
                            PartnerTab.HOME -> PartnerHomeContent(p, online, activity, ::toggleOnline)
                            PartnerTab.EARNINGS -> PartnerEarningsWalletContent(walletData, walletLoading, walletError, { scope.launch { refreshWallet() } })
                            PartnerTab.REWARDS -> PartnerRewardsContent(tripsData?.optInt("completedTrips", 0) ?: 0, tripsLoading, tripsError, { scope.launch { refreshTrips() } })
                            PartnerTab.TRIPS -> PartnerTripsContent(tripsData, tripsLoading, tripsError, { scope.launch { refreshTrips() } })
                            PartnerTab.ACCOUNT -> PartnerAccountContent(p, onLogout)
                        }
                    }
                }
                NavigationBar(containerColor = Color.White, contentColor = Color(0xFF747B83), tonalElevation = 0.dp) {
                    PartnerTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            PartnerTab.HOME -> Icons.Filled.Home
                            PartnerTab.EARNINGS -> Icons.Filled.AccountBalanceWallet
                            PartnerTab.REWARDS -> Icons.Filled.Star
                            PartnerTab.TRIPS -> Icons.Filled.History
                            PartnerTab.ACCOUNT -> Icons.Filled.Person
                        }
                        NavigationBarItem(selected = selected == tab, onClick = { selected = tab },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label, fontSize = 10.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Orange, selectedTextColor = Orange,
                                indicatorColor = Color(0xFFFFF1E8), unselectedIconColor = Color(0xFF858B92), unselectedTextColor = Color(0xFF858B92)))
                    }
                }
            }
        }
    }
}


@Composable
private fun PartnerEarningsWalletContent(data: JSONObject?, loading: Boolean, error: String, onRefresh: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var period by remember { mutableStateOf("Today") }
    var showPeriodMenu by remember { mutableStateOf(false) }
    var rechargeAmount by remember { mutableStateOf("100") }
    var customStart by remember { mutableStateOf<LocalDate?>(null) }
    var customEnd by remember { mutableStateOf<LocalDate?>(null) }
    val today = LocalDate.now()
    val startDate = when (period) { "Yesterday" -> today.minusDays(1); "This Week" -> today.with(DayOfWeek.MONDAY); "This Month" -> today.withDayOfMonth(1); "Custom Date Range" -> customStart ?: today; else -> today }
    val endDate = when (period) { "Yesterday" -> today.minusDays(1); "This Week" -> today.with(DayOfWeek.SATURDAY); "This Month" -> today.withDayOfMonth(today.lengthOfMonth()); "Custom Date Range" -> customEnd ?: customStart ?: today; else -> today }
    val completed = data?.optJSONArray("completedBookings")
    val allTrips = (0 until (completed?.length() ?: 0)).mapNotNull { completed?.optJSONObject(it) }
    val selectedTrips = allTrips.filter { item ->
        val date = try { Instant.parse(item.optString("completedAt")).atZone(ZoneId.systemDefault()).toLocalDate() } catch (_: Exception) { today }
        !date.isBefore(startDate) && !date.isAfter(endDate)
    }
    val total = selectedTrips.sumOf { it.optDouble("totalFare", 0.0) }
    val wallet = data?.optJSONObject("wallet")
    val balance = wallet?.optDouble("balance", 0.0) ?: 0.0
    val blocked = wallet?.optBoolean("isOnlineBlocked", false) == true || balance < -500.0
    val transactions = data?.optJSONArray("transactions")
    val fmt = DateTimeFormatter.ofPattern("dd MMM yyyy")
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 88.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Earnings & Wallet", color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("Track trip earnings and wallet activity.", color = Muted, fontSize = 13.sp)
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Orange), elevation = CardDefaults.cardElevation(defaultElevation = 9.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("COMPLETED TRIP EARNINGS", color = Color.White.copy(alpha = .85f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("₹" + String.format("%,.2f", total), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                HorizontalDivider(color = Color.White.copy(alpha = .35f))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("EARNINGS PERIOD", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    Surface(
                        onClick = { showPeriodMenu = true },
                        shape = RoundedCornerShape(13.dp),
                        color = Orange,
                        shadowElevation = 4.dp
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Text(period.uppercase(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("  ▾", color = Color.White, fontSize = 12.sp)
                        }
                    }
                    DropdownMenu(expanded = showPeriodMenu, onDismissRequest = { showPeriodMenu = false }) {
                        listOf("Yesterday", "Today", "This Week", "This Month").forEach { item ->
                            DropdownMenuItem(text = { Text(item) }, onClick = { period = item; showPeriodMenu = false })
                        }
                    }
                }
                Surface(
                    onClick = {
                        period = "Custom Date Range"
                        val cal = java.util.Calendar.getInstance()
                        DatePickerDialog(context, { _, y, m, d ->
                            customStart = LocalDate.of(y, m + 1, d)
                            val endCal = java.util.Calendar.getInstance()
                            DatePickerDialog(context, { _, ey, em, ed ->
                                customEnd = LocalDate.of(ey, em + 1, ed)
                                if (customEnd!!.isBefore(customStart)) { val tmp = customStart; customStart = customEnd; customEnd = tmp }
                            }, endCal.get(java.util.Calendar.YEAR), endCal.get(java.util.Calendar.MONTH), endCal.get(java.util.Calendar.DAY_OF_MONTH)).show()
                        }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).show()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(13.dp),
                    color = if (period == "Custom Date Range") Orange else Color.White,
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (period == "Custom Date Range") Orange else Line),
                    shadowElevation = 3.dp
                ) {
                    Text("CUSTOM RANGE", Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 13.dp), color = if (period == "Custom Date Range") Color.White else Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
            if (period == "Custom Date Range" && customStart != null && customEnd != null) Text(customStart!!.format(fmt) + " – " + customEnd!!.format(fmt), color = Muted, fontSize = 11.sp)
        }
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("DRIVER WALLET", Modifier.weight(1f), color = Orange, fontSize = 19.sp, fontWeight = FontWeight.Black)
                    TextButton(onClick = onRefresh, enabled = !loading) { if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Orange, strokeWidth = 2.dp) else Text("⟳", color = Orange, fontSize = 22.sp) }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFF8F9FA), border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("AVAILABLE BALANCE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text("₹" + String.format("%,.2f", balance), color = Ink, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(if (blocked) Color(0xFFB83B35) else Color(0xFF27834A)))
                            Text(if (blocked) "Booking access blocked · Recharge required" else "Wallet active", color = if (blocked) Color(0xFFB83B35) else Color(0xFF27834A), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Wallet recharge", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    val required = if (blocked && balance < 0) kotlin.math.abs(balance) else 100.0
                    if (blocked) Text("Full outstanding balance recharge required: ₹" + String.format("%.2f", required), color = Muted, fontSize = 12.sp)
                    OutlinedTextField(
                        value = rechargeAmount,
                        onValueChange = { rechargeAmount = it.filter(Char::isDigit).take(6) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Enter recharge amount") },
                        leadingIcon = { Text("₹", color = Muted, fontWeight = FontWeight.Bold) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(13.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf("100", "200", "300", "500").forEach { amount ->
                            Surface(
                                onClick = { rechargeAmount = amount },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(11.dp),
                                color = if (rechargeAmount == amount) Orange else Color(0xFFF7F8F9),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE3E6E9))
                            ) {
                                Text("₹$amount", Modifier.padding(vertical = 10.dp), color = if (rechargeAmount == amount) Color.White else Orange, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    OutlinedButton(onClick = { Toast.makeText(context, "Payment gateway will be enabled in the final payment stage.", Toast.LENGTH_LONG).show() }, enabled = false, modifier = Modifier.fillMaxWidth()) {
                        Text(if (blocked) "PAY FULL OUTSTANDING · ₹" + String.format("%.2f", required) else "RECHARGE WALLET")
                    }
                }
                Text(if (blocked) "Your wallet balance is below −₹500. New booking access is paused. Complete the required recharge to restore online booking access. Any ongoing trip can be completed." else "Negative balance is allowed up to −₹500. Below −₹500, new booking access is paused. A successful recharge restores access automatically.", color = if (blocked) Color(0xFFB23A32) else Muted, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Wallet history & deductions", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if ((transactions?.length() ?: 0) == 0) {
                    Text("No wallet activity yet", color = Ink, fontWeight = FontWeight.SemiBold)
                    Text("Recharges and commission deductions appear here.", color = Muted, fontSize = 12.sp)
                } else {
                    (0 until minOf(transactions!!.length(), 100)).forEach { index ->
                        val item = transactions.optJSONObject(index) ?: JSONObject()
                        val type = item.optString("transaction_type").replace("_", " ").replaceFirstChar { it.uppercase() }
                        val credit = item.optString("transaction_type") == "recharge" || item.optString("transaction_type") == "refund"
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(type, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(item.optString("description").ifBlank { "Wallet transaction" }, color = Muted, fontSize = 10.sp)
                                Text(item.optString("created_at").take(10), color = Muted, fontSize = 9.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text((if (credit) "+" else "−") + "₹" + String.format("%.2f", item.optDouble("amount", 0.0)), color = if (credit) Color(0xFF27834A) else Color(0xFFB23A32), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Balance ₹" + String.format("%.2f", item.optDouble("balance_after", 0.0)), color = Muted, fontSize = 9.sp)
                            }
                        }
                        if (index < transactions.length() - 1) HorizontalDivider(color = Line)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PartnerHomeContent(p: JSONObject, online: Boolean, activity: MainActivity, onToggleOnline: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val locationManager = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    val mapView = remember {
        org.maplibre.android.MapLibre.getInstance(context)
        MapView(context)
    }
    val scope = rememberCoroutineScope()
    var currentLocation by remember { mutableStateOf<Location?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var mapReady by remember { mutableStateOf(false) }
    var mapError by remember { mutableStateOf("") }
    var selectedPoi by remember { mutableStateOf<String?>(null) }
    var poiLoading by remember { mutableStateOf(false) }
    var mapStyle by remember { mutableStateOf<org.maplibre.android.maps.Style?>(null) }

    val locationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasLocationPermission = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    LaunchedEffect(Unit) {
        if (!hasLocationPermission) {
            locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    DisposableEffect(hasLocationPermission) {
        var listener: LocationListener? = null
        if (hasLocationPermission) {
            try {
                currentLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                listener = LocationListener { currentLocation = it }
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2500L, 2f, listener!!, Looper.getMainLooper())
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 5f, listener!!, Looper.getMainLooper())
            } catch (_: SecurityException) {
                hasLocationPermission = false
            }
        }
        onDispose { listener?.let { locationManager.removeUpdates(it) } }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> mapView.onStart()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> mapView.onResume()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        onDispose {
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    fun enableDriverCompass(style: org.maplibre.android.maps.Style) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            val options = org.maplibre.android.location.LocationComponentOptions.builder(context)
                .accuracyColor(android.graphics.Color.rgb(66, 165, 245))
                .accuracyAlpha(0.18f)
                .elevation(4f)
                .build()
            mapView.getMapAsync { map ->
                try {
                    map.locationComponent.activateLocationComponent(
                        org.maplibre.android.location.LocationComponentActivationOptions.builder(context, style)
                            .locationComponentOptions(options)
                            .build()
                    )
                    map.locationComponent.isLocationComponentEnabled = true
                    map.locationComponent.renderMode = org.maplibre.android.location.modes.RenderMode.COMPASS
                    map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING_COMPASS
                } catch (e: Exception) {
                    Log.w("QORZ_MAP", "Could not enable compass location component", e)
                }
            }
        } catch (e: Exception) {
            Log.w("QORZ_MAP", "Location component activation failed", e)
        }
    }

    fun installPoiLayer(style: org.maplibre.android.maps.Style) {
        try {
            if (style.getSource("qorz-poi-source") == null) {
                style.addSource(org.maplibre.android.style.sources.GeoJsonSource(
                    "qorz-poi-source",
                    org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray())
                ))
            }
            if (style.getLayer("qorz-poi-layer") == null) {
                style.addLayer(
                    org.maplibre.android.style.layers.CircleLayer("qorz-poi-layer", "qorz-poi-source")
                        .withProperties(
                            org.maplibre.android.style.layers.PropertyFactory.circleColor("#E53935"),
                            org.maplibre.android.style.layers.PropertyFactory.circleRadius(8f),
                            org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor("#FFFFFF"),
                            org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(2.5f)
                        )
                )
            }
        } catch (e: Exception) {
            Log.e("QORZ_MAP", "Could not install POI marker layer", e)
        }
    }

    fun clearPoiPins() {
        selectedPoi = null
        mapStyle?.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-poi-source")
            ?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(emptyArray()))
    }

    fun searchNearbyPoi(category: String) {
        if (selectedPoi == category) {
            clearPoiPins()
            return
        }
        val center = currentLocation
        if (center == null) {
            Toast.makeText(context, "Waiting for your current location.", Toast.LENGTH_SHORT).show()
            return
        }
        selectedPoi = category
        poiLoading = true
        scope.launch {
            try {
                val radius = if (category == "Hospital" || category == "Petrol") 6000 else 4000
                val filter = when (category) {
                    "Petrol" -> "node[\"amenity\"=\"fuel\"];way[\"amenity\"=\"fuel\"];"
                    "Food" -> "node[\"amenity\"~\"restaurant|cafe|fast_food|food_court\"];way[\"amenity\"~\"restaurant|cafe|fast_food|food_court\"];"
                    "Hospital" -> "node[\"amenity\"~\"hospital|clinic|doctors\"];way[\"amenity\"~\"hospital|clinic|doctors\"];"
                    else -> "node[\"amenity\"=\"atm\"];way[\"amenity\"=\"atm\"];"
                }
                val query = "[out:json][timeout:12];(" + filter.replace(";", "(around:" + radius + "," +
                    String.format(java.util.Locale.US, "%.6f,%.6f", center.latitude, center.longitude) + ");") + ");out center;"
                val features = withContext(Dispatchers.IO) {
                    val connection = (URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 10000
                        readTimeout = 16000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    }
                    try {
                        connection.outputStream.use {
                            it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray(Charsets.UTF_8))
                        }
                        val raw = connection.inputStream.bufferedReader().use { it.readText() }
                        val elements = JSONObject(raw).optJSONArray("elements") ?: org.json.JSONArray()
                        val result = ArrayList<org.maplibre.geojson.Feature>()
                        for (i in 0 until elements.length()) {
                            val item = elements.optJSONObject(i) ?: continue
                            val centerObj = item.optJSONObject("center")
                            val lat = if (item.has("lat")) item.optDouble("lat", Double.NaN) else centerObj?.optDouble("lat", Double.NaN) ?: Double.NaN
                            val lon = if (item.has("lon")) item.optDouble("lon", Double.NaN) else centerObj?.optDouble("lon", Double.NaN) ?: Double.NaN
                            if (!lat.isFinite() || !lon.isFinite()) continue
                            val feature = org.maplibre.geojson.Feature.fromGeometry(org.maplibre.geojson.Point.fromLngLat(lon, lat))
                            val name = item.optJSONObject("tags")?.optString("name").orEmpty()
                            if (name.isNotBlank()) feature.addStringProperty("name", name)
                            result.add(feature)
                        }
                        result
                    } finally {
                        connection.disconnect()
                    }
                }
                mapView.getMapAsync { map ->
                    map.style?.let { style ->
                        installPoiLayer(style)
                        style.getSourceAs<org.maplibre.android.style.sources.GeoJsonSource>("qorz-poi-source")
                            ?.setGeoJson(org.maplibre.geojson.FeatureCollection.fromFeatures(features))
                    }
                }
                if (features.isEmpty()) Toast.makeText(context, "No nearby $category locations found.", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                selectedPoi = null
                Toast.makeText(context, "Could not load nearby places. Try again.", Toast.LENGTH_SHORT).show()
                Log.w("QORZ_MAP", "Nearby POI lookup failed", e)
            } finally {
                poiLoading = false
            }
        }
    }

    fun refreshMap() {
        mapView.getMapAsync { map ->
            mapView.invalidate()
            currentLocation?.let { point ->
                map.animateCamera(
                    org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                        org.maplibre.android.geometry.LatLng(point.latitude, point.longitude), 16.0
                    ), 450
                )
            }
        }
    }

    fun recenterMap() {
        mapView.getMapAsync { map ->
            currentLocation?.let { point ->
                map.animateCamera(
                    org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                        org.maplibre.android.geometry.LatLng(point.latitude, point.longitude), 16.0
                    ), 400
                )
            } ?: Toast.makeText(context, "Waiting for your location.", Toast.LENGTH_SHORT).show()
        }
    }

    fun resetNorth() {
        mapView.getMapAsync { map ->
            val target = map.cameraPosition.target ?: currentLocation?.let {
                org.maplibre.android.geometry.LatLng(it.latitude, it.longitude)
            }
            if (target != null) {
                map.animateCamera(
                    org.maplibre.android.camera.CameraUpdateFactory.newCameraPosition(
                        org.maplibre.android.camera.CameraPosition.Builder()
                            .target(target).zoom(map.cameraPosition.zoom).tilt(0.0).bearing(0.0).build()
                    ), 400
                )
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING_COMPASS
                }
            }
        }
    }

    LaunchedEffect(currentLocation, mapReady) {
        val point = currentLocation ?: return@LaunchedEffect
        if (mapReady) {
            mapView.getMapAsync { map ->
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    try { map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING_COMPASS } catch (_: Exception) { }
                } else {
                    map.animateCamera(
                        org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(
                            org.maplibre.android.geometry.LatLng(point.latitude, point.longitude), 15.5
                        ), 350
                    )
                }
            }
        }
    }

    fun loadMapStyle() {
        mapReady = false
        mapError = ""
        mapView.getMapAsync { map ->
            map.setStyle(
                org.maplibre.android.maps.Style.Builder().fromUri("https://basemaps.cartocdn.com/gl/voyager-gl-style/style.json")
            ) { style ->
                mapStyle = style
                installPoiLayer(style)
                map.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                    .target(currentLocation?.let { org.maplibre.android.geometry.LatLng(it.latitude, it.longitude) }
                        ?: org.maplibre.android.geometry.LatLng(12.9716, 77.5946))
                    .zoom(15.0).build()
                enableDriverCompass(style)
                mapReady = true
                mapError = ""
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.White), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().weight(0.60f).heightIn(min = 190.dp).background(Color(0xFFF5F6F7))) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    mapView.apply {
                        onCreate(null)
                        addOnDidFailLoadingMapListener { error ->
                            Log.e("MAP", "style failed", RuntimeException(error.ifBlank { "MapLibre map/style load failed" }))
                            mapReady = false
                            mapError = "Map failed to load. Check your internet connection and retry."
                        }
                        getMapAsync { map ->
                            map.setStyle(
                                org.maplibre.android.maps.Style.Builder().fromUri("https://basemaps.cartocdn.com/gl/voyager-gl-style/style.json")
                            ) { style ->
                                mapStyle = style
                                installPoiLayer(style)
                                map.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder()
                                    .target(currentLocation?.let { org.maplibre.android.geometry.LatLng(it.latitude, it.longitude) }
                                        ?: org.maplibre.android.geometry.LatLng(12.9716, 77.5946))
                                    .zoom(15.0).build()
                                enableDriverCompass(style)
                                mapReady = true
                                mapError = ""
                            }
                        }
                    }
                }
            )
            Column(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(onClick = { refreshMap() }, shape = RoundedCornerShape(50), color = Color.White, shadowElevation = 3.dp, modifier = Modifier.size(42.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("⟳", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
                }
                Surface(onClick = { recenterMap() }, shape = RoundedCornerShape(50), color = Color.White, shadowElevation = 3.dp, modifier = Modifier.size(42.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("◎", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                }
                Surface(onClick = { resetNorth() }, shape = RoundedCornerShape(50), color = Color.White, shadowElevation = 3.dp, modifier = Modifier.size(42.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("N", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold) }
                }
            }
            if (!mapReady) {
                Surface(Modifier.align(Alignment.TopStart).padding(12.dp), shape = RoundedCornerShape(12.dp), color = Color.White) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(if (mapError.isBlank()) "Loading map…" else mapError, color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        if (mapError.isNotBlank()) TextButton(onClick = { loadMapStyle() }) { Text("RETRY", color = Orange, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Petrol", "Food", "Hospital", "ATM").forEach { category ->
                val active = selectedPoi == category
                Surface(onClick = { searchNearbyPoi(category) }, modifier = Modifier.weight(1f).height(36.dp),
                    shape = RoundedCornerShape(20.dp), color = if (active) Color(0xFFFFEEEE) else Color.White,
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (active) Color(0xFFE53935) else Line)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(category, color = if (active) Color(0xFFE53935) else Ink, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        Surface(onClick = onToggleOnline, shape = RoundedCornerShape(24.dp),
            color = if (online) Color(0xFF168A50) else Color(0xFFD83B36), shadowElevation = 3.dp,
            modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Row(Modifier.padding(horizontal = 25.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(Color.White))
                Text(if (online) "ONLINE" else "OFFLINE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (poiLoading) CircularProgressIndicator(Modifier.size(13.dp), color = Color.White, strokeWidth = 1.5.dp)
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            PartnerStatCard("TODAY'S TRIPS", p.optInt("todayTrips", 0).toString(), Modifier.weight(1f).height(76.dp))
            PartnerStatCard("TODAY'S EARNINGS", "₹" + String.format("%.0f", p.optDouble("todayEarnings", 0.0)), Modifier.weight(1f).height(76.dp))
            PartnerStatCard("WALLET", "₹" + String.format("%.0f", p.optDouble("walletBalance", 0.0)), Modifier.weight(1f).height(76.dp))
        }
    }
}

@Composable
private fun PartnerStatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE5E7EA)), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(title, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, lineHeight = 11.sp)
        }
    }
}

@Composable
private fun PartnerRewardsContent(completedTrips: Int, loading: Boolean, error: String, onRefresh: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.White).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 88.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("QORZ PARTNER CLUB", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.8.sp)
            Text("Rewards & progress", color = Color(0xFF202833), fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text("Your driving milestones.", color = Color(0xFF858B92), fontSize = 14.sp)
        }
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF202A34))) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.size(76.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFFD27A)), contentAlignment = Alignment.Center) {
                    Text("★", color = Color(0xFF8A4A08), fontSize = 43.sp, fontWeight = FontWeight.Bold)
                }
                Text("COMPLETED TRIPS", color = Color(0xFFFFD27A), fontSize = 11.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Medium)
                if (loading) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp)
                else Text(completedTrips.toString(), color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.ExtraBold)
                Text("Your partner journey", color = Color(0xFFCBD0D5), fontSize = 13.sp)
            }
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE8EAED))) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("♢", color = Orange, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text("Partner milestones", color = Color(0xFF202833), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onRefresh) { Text("↻", color = Orange, fontSize = 20.sp) }
                }
                listOf(1, 10, 50).forEachIndexed { index, target ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(listOf("🚗", "⭐", "🏆")[index], fontSize = 27.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("$target completed trips", color = Color(0xFF202833), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(if (completedTrips >= target) "Milestone achieved" else "${target - completedTrips} trips to go", color = Color(0xFF92979D), fontSize = 12.sp)
                        }
                        Text(if (completedTrips >= target) "UNLOCKED" else "IN PROGRESS", color = Color(0xFF25815B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    if (index < 2) HorizontalDivider(color = Color(0xFFE8EAED))
                }
                HorizontalDivider(color = Color(0xFFE8EAED))
                Text("Rewards and incentive payouts will appear when enabled by QORZ Admin.", Modifier.padding(top = 16.dp, bottom = 4.dp), color = Color(0xFF343A40), fontSize = 13.sp, lineHeight = 19.sp)
                if (error.isNotBlank()) Text(error, color = Color(0xFFB23A32), fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun PartnerTripsContent(data: JSONObject?, loading: Boolean, error: String, onRefresh: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = LocalDate.now()
    var period by remember { mutableStateOf("Today") }
    var menuExpanded by remember { mutableStateOf(false) }
    var customStart by remember { mutableStateOf<LocalDate?>(null) }
    var customEnd by remember { mutableStateOf<LocalDate?>(null) }
    val startDate = when (period) {
        "Yesterday" -> today.minusDays(1)
        "This Week" -> today.with(DayOfWeek.MONDAY)
        "This Month" -> today.withDayOfMonth(1)
        "Custom Date Range" -> customStart ?: today
        else -> today
    }
    val endDate = when (period) {
        "Yesterday" -> today.minusDays(1)
        "This Week" -> today.with(DayOfWeek.MONDAY).plusDays(6)
        "This Month" -> today.withDayOfMonth(today.lengthOfMonth())
        "Custom Date Range" -> customEnd ?: customStart ?: today
        else -> today
    }
    val trips = data?.optJSONArray("trips")
    val visible = (0 until (trips?.length() ?: 0)).mapNotNull { trips?.optJSONObject(it) }.filter { trip ->
        val completedAt = trip.optString("completedAt")
        val date = try { Instant.parse(completedAt).atZone(ZoneId.systemDefault()).toLocalDate() } catch (_: Exception) {
            try { java.time.OffsetDateTime.parse(completedAt).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate() } catch (_: Exception) { null }
        }
        date != null && !date.isBefore(startDate) && !date.isAfter(endDate)
    }
    val formatter = DateTimeFormatter.ofPattern("dd MMM yyyy")
    Column(
        Modifier.fillMaxSize().background(Color.White).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 88.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("My Bookings", color = Color(0xFF202833), fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Box {
            Surface(
                onClick = { menuExpanded = true },
                shape = RoundedCornerShape(13.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE3E6E9))
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(period.uppercase(), color = Orange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text("▾", color = Color(0xFF626970), fontSize = 13.sp)
                }
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                listOf("Yesterday", "Today", "This Week", "This Month", "Custom Date Range").forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = {
                        menuExpanded = false
                        if (option == "Custom Date Range") {
                            val cal = java.util.Calendar.getInstance()
                            DatePickerDialog(context, { _, year, month, day ->
                                customStart = LocalDate.of(year, month + 1, day)
                                val endCal = java.util.Calendar.getInstance()
                                DatePickerDialog(context, { _, ey, em, ed ->
                                    customEnd = LocalDate.of(ey, em + 1, ed)
                                    if (customEnd!!.isBefore(customStart)) {
                                        val swap = customStart
                                        customStart = customEnd
                                        customEnd = swap
                                    }
                                    period = "Custom Date Range"
                                }, endCal.get(java.util.Calendar.YEAR), endCal.get(java.util.Calendar.MONTH), endCal.get(java.util.Calendar.DAY_OF_MONTH)).show()
                            }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).show()
                        } else {
                            period = option
                        }
                    })
                }
            }
        }
        if (period == "Custom Date Range" && customStart != null && customEnd != null) {
            Text(customStart!!.format(formatter) + " – " + customEnd!!.format(formatter), color = Muted, fontSize = 12.sp)
        }
        if (loading && data == null) {
            Box(Modifier.fillMaxWidth().padding(35.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Orange) }
        } else if (visible.isEmpty()) {
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE8EAED))) {
                Column(Modifier.fillMaxWidth().heightIn(min = 220.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("🚕", color = Color(0xFFD6A77F), fontSize = 32.sp)
                    Spacer(Modifier.height(12.dp))
                    Text("No trips found", color = Color(0xFF343A40), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("Your completed bookings appear here.", color = Color(0xFF92979D), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    if (error.isNotBlank()) Text(error, color = Color(0xFFB23A32), fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
                    TextButton(onClick = onRefresh) { Text("Refresh", color = Orange) }
                }
            }
        } else {
            visible.forEach { trip ->
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE8EAED))) {
                    Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(trip.optString("booking_code").ifBlank { "Completed trip" }, Modifier.weight(1f), color = Color(0xFF202833), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("COMPLETED", color = Color(0xFF25815B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("Pickup  ·  " + trip.optString("pickup").ifBlank { "—" }, color = Color(0xFF59616A), fontSize = 12.sp)
                        Text("Drop  ·  " + trip.optString("dropoff").ifBlank { "—" }, color = Color(0xFF59616A), fontSize = 12.sp)
                        HorizontalDivider(color = Color(0xFFE8EAED))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(trip.optString("completedAt").take(10), Modifier.weight(1f), color = Color(0xFF92979D), fontSize = 11.sp)
                            Text("₹" + String.format("%,.2f", trip.optDouble("payment_amount", trip.optDouble("estimated_fare", 0.0))), color = Color(0xFF202833), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PartnerAccountContent(p: JSONObject, onLogout: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 88.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
        Modifier.fillMaxSize().background(CanvasCream).statusBarsPadding().imePadding().padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BrandLogo(Modifier.width(76.dp).height(92.dp))
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF0DFD1)),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (registerMode) "Create Hero Account" else "Hero Login",
                        fontSize = 27.sp, lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold, color = Ink
                    )
                    if (registerMode) {
                        Text(
                            "Create your QORZ Hero account. You can add your profile and vehicle details later.",
                            fontSize = 13.sp, lineHeight = 18.sp, color = Muted,
                            textAlign = TextAlign.Center
                        )
                    }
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
        }
    }
}

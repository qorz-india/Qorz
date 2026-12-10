package `in`.qorz.hero

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
    var walletData by remember { mutableStateOf<JSONObject?>(null) }
    var walletLoading by remember { mutableStateOf(false) }
    var walletError by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(PartnerTab.HOME) }
    var online by remember { mutableStateOf(false) }
    BackHandler(enabled = selected != PartnerTab.HOME) { selected = PartnerTab.HOME }
    suspend fun refreshWallet() {
        walletLoading = true
        try { val result = getQorz("/api/partner/native-wallet", activity.partnerAccessToken()); if (result.ok) { walletData = result.body; walletError = "" } else walletError = result.message }
        catch (e: Exception) { walletError = e.message ?: "Could not refresh wallet." }
        finally { walletLoading = false }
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
            Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("QORZ", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                Text("HERO", color = Color(0xFFFFE36A), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.3.sp)
            }
            Spacer(Modifier.weight(1f))
            if (selected != PartnerTab.EARNINGS) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (online) Color(0xFF267A45) else Color(0xFFB83B35),
                    onClick = { online = !online }
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(Color.White))
                        Text(if (online) "ONLINE" else "OFFLINE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Canvas(Modifier.padding(start = 12.dp).size(24.dp)) {
                val w = size.width
                val h = size.height
                drawArc(Color.White, 200f, 140f, false, Offset(w * .18f, h * .16f), Size(w * .64f, h * .64f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                drawLine(Color.White, Offset(w * .18f, h * .53f), Offset(w * .82f, h * .53f), strokeWidth = 2.dp.toPx())
                drawLine(Color.White, Offset(w * .18f, h * .53f), Offset(w * .28f, h * .72f), strokeWidth = 2.dp.toPx())
                drawLine(Color.White, Offset(w * .82f, h * .53f), Offset(w * .72f, h * .72f), strokeWidth = 2.dp.toPx())
                drawCircle(Color.White, radius = 1.8.dp.toPx(), center = Offset(w * .5f, h * .84f))
            }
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
                PartnerTab.EARNINGS -> PartnerEarningsWalletContent(walletData, walletLoading, walletError, { scope.launch { refreshWallet() } })
                PartnerTab.REWARDS -> PartnerInfoContent("QORZ HERO CLUB", "Rewards & Progress", p.optInt("completedTrips", 0).toString() + " completed trips", "Milestones: 1 trip · 10 trips · 50 trips")
                PartnerTab.TRIPS -> PartnerInfoContent("YOUR BOOKINGS", "My Trips", "Bookings will appear here", "Active, completed and cancelled trips.")
                PartnerTab.ACCOUNT -> PartnerAccountContent(p, onLogout)
            }
        }
        }
        NavigationBar(containerColor = Color(0xFF30343A)) {
            PartnerTab.entries.forEach { tab ->
                NavigationBarItem(selected = selected == tab, onClick = { selected = tab },
                    icon = {
                        if (tab == PartnerTab.ACCOUNT) {
                            Canvas(Modifier.size(20.dp)) {
                                drawCircle(Color.White, radius = size.minDimension * 0.18f, center = Offset(size.width / 2f, size.height * 0.30f))
                                drawArc(
                                    color = Color.White,
                                    startAngle = 180f,
                                    sweepAngle = 180f,
                                    useCenter = true,
                                    topLeft = Offset(size.width * 0.12f, size.height * 0.42f),
                                    size = Size(size.width * 0.76f, size.height * 0.58f)
                                )
                            }
                        } else {
                            Text(when(tab) { PartnerTab.HOME -> "⌂"; PartnerTab.EARNINGS -> "₹"; PartnerTab.REWARDS -> "★"; PartnerTab.TRIPS -> "▤"; PartnerTab.ACCOUNT -> "" }, fontSize = 18.sp)
                        }
                    },
                    label = { Text(tab.label, fontSize = 9.sp, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = Color(0xFFFF8A32), selectedTextColor = Color(0xFFFF8A32), indicatorColor = Color(0xFF484D54), unselectedIconColor = Color.White, unselectedTextColor = Color.White))
            }
        }
    }
}


@Composable
private fun PartnerEarningsWalletContent(data: JSONObject?, loading: Boolean, error: String, onRefresh: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var period by remember { mutableStateOf("Today") }
    var customStart by remember { mutableStateOf<LocalDate?>(null) }
    var customEnd by remember { mutableStateOf<LocalDate?>(null) }
    val today = LocalDate.now()
    val startDate = when (period) { "Yesterday" -> today.minusDays(1); "This Week" -> today.with(DayOfWeek.MONDAY); "This Month" -> today.withDayOfMonth(1); "Custom Date Range" -> customStart ?: today; else -> today }
    val endDate = when (period) { "Yesterday" -> today.minusDays(1); "Custom Date Range" -> customEnd ?: customStart ?: today; else -> today }
    val completed = data?.optJSONArray("completedBookings")
    val allTrips = (0 until (completed?.length() ?: 0)).mapNotNull { completed?.optJSONObject(it) }
    val selectedTrips = allTrips.filter { item ->
        val date = try { Instant.parse(item.optString("completedAt")).atZone(ZoneId.systemDefault()).toLocalDate() } catch (_: Exception) { today }
        !date.isBefore(startDate) && !date.isAfter(endDate)
    }
    val total = selectedTrips.sumOf { it.optDouble("totalFare", 0.0) }
    val wallet = data?.optJSONObject("wallet")
    val balance = wallet?.optDouble("balance", 0.0) ?: 0.0
    val blocked = wallet?.optBoolean("isOnlineBlocked", false) == true || balance < -200.0
    val transactions = data?.optJSONArray("transactions")
    val fmt = DateTimeFormatter.ofPattern("dd MMM yyyy")
    Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("MONEY & PAYOUTS", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
            Text("Earnings & Wallet", color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("Track trip earnings and wallet activity.", color = Muted, fontSize = 13.sp)
        }
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Orange)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("COMPLETED TRIP EARNINGS", color = Color.White.copy(alpha = .85f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("₹" + String.format("%,.2f", total), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                HorizontalDivider(color = Color.White.copy(alpha = .35f))
                Text(startDate.format(fmt) + " – " + endDate.format(fmt) + " · " + selectedTrips.size + " completed trips", color = Color.White, fontSize = 11.sp)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("EARNINGS PERIOD", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            listOf("Yesterday", "Today", "This Week", "This Month", "Custom Date Range").chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { item ->
                        val chosen = period == item
                        Surface(onClick = {
                            period = item
                            if (item == "Custom Date Range") {
                                val cal = java.util.Calendar.getInstance()
                                DatePickerDialog(context, { _, y, m, d ->
                                    customStart = LocalDate.of(y, m + 1, d)
                                    val endCal = java.util.Calendar.getInstance()
                                    DatePickerDialog(context, { _, ey, em, ed ->
                                        customEnd = LocalDate.of(ey, em + 1, ed)
                                        if (customEnd!!.isBefore(customStart)) { val tmp = customStart; customStart = customEnd; customEnd = tmp }
                                    }, endCal.get(java.util.Calendar.YEAR), endCal.get(java.util.Calendar.MONTH), endCal.get(java.util.Calendar.DAY_OF_MONTH)).show()
                                }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).show()
                            }
                        }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = if (chosen) Orange else Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, if (chosen) Orange else Line)) {
                            Text(item, Modifier.padding(horizontal = 6.dp, vertical = 10.dp), color = if (chosen) Color.White else Ink, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (period == "Custom Date Range" && customStart != null && customEnd != null) Text(customStart!!.format(fmt) + " – " + customEnd!!.format(fmt), color = Muted, fontSize = 11.sp)
        }
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("▣", color = Orange, fontSize = 22.sp)
                    Text("DRIVER WALLET", Modifier.weight(1f).padding(start = 9.dp), color = Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    TextButton(onClick = onRefresh, enabled = !loading) { if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Orange, strokeWidth = 2.dp) else Text("⟳", color = Orange, fontSize = 22.sp) }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFFF5E9), border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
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
                    Text(if (blocked) "Full outstanding balance recharge required: ₹" + String.format("%.2f", required) else "Minimum recharge ₹100", color = Muted, fontSize = 12.sp)
                    OutlinedButton(onClick = { Toast.makeText(context, "Payment gateway will be enabled in the final payment stage.", Toast.LENGTH_LONG).show() }, enabled = false, modifier = Modifier.fillMaxWidth()) {
                        Text(if (blocked) "PAY FULL OUTSTANDING · ₹" + String.format("%.2f", required) else "RECHARGE WALLET · MIN ₹100")
                    }
                }
                Text(if (blocked) "Your wallet balance is below −₹200. New booking access is paused. Complete the required recharge to restore online booking access. Any ongoing trip can be completed." else "Negative balance is allowed up to −₹200. Below −₹200, new booking access is paused. A successful recharge restores access automatically.", color = if (blocked) Color(0xFFB23A32) else Muted, fontSize = 11.sp, lineHeight = 16.sp)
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
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Customer Invoices", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (allTrips.isEmpty()) Text("Completed trip invoices will appear here.", color = Muted, fontSize = 12.sp)
                else allTrips.forEach { invoice ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(invoice.optString("bookingCode"), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(invoice.optString("customerName") + " · ₹" + String.format("%.2f", invoice.optDouble("totalFare", 0.0)), color = Muted, fontSize = 10.sp)
                        }
                        TextButton(onClick = {
                            val phone = invoice.optString("customerPhone").filter { it.isDigit() }
                            if (phone.isBlank()) Toast.makeText(context, "Customer WhatsApp number is not available.", Toast.LENGTH_LONG).show()
                            else {
                                val message = "QORZ Customer Trip Invoice\nBooking: " + invoice.optString("bookingCode") + "\nCustomer: " + invoice.optString("customerName") + "\nPickup: " + invoice.optString("pickup") + "\nDrop: " + invoice.optString("dropoff") + "\nCompleted: " + invoice.optString("completedAt") + "\nTotal Fare: ₹" + String.format("%.2f", invoice.optDouble("totalFare", 0.0)) + "\nPayment: " + invoice.optString("paymentMethod")
                                val encoded = URLEncoder.encode(message, "UTF-8")
                                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + phone + "?text=" + encoded))) }
                                catch (_: Exception) { Toast.makeText(context, "WhatsApp could not be opened.", Toast.LENGTH_LONG).show() }
                            }
                        }) { Text("WhatsApp", color = Orange, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                    HorizontalDivider(color = Line)
                }
            }
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFB23A32), fontSize = 11.sp)
        if (data == null && !loading) Text("Wallet details are unavailable. Use refresh to try again.", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PartnerHomeContent(p: JSONObject, online: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text("GOOD TO SEE YOU", color = Orange, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
            Text("Hello, " + p.optString("name", "Hero") + " 👋", color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text(
                if (online) "You are online, searching for new bookings."
                else "You are offline · Go online to receive bookings",
                color = Muted, fontSize = 12.sp
            )
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).heightIn(min = 170.dp)
                .background(Color(0xFFE9EDF1))
        ) {
            Text(
                "Live map · OpenStreetMap",
                Modifier.align(Alignment.TopStart).padding(12.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp),
                color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
            )
            Row(
                Modifier.align(Alignment.TopEnd).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(shape = RoundedCornerShape(11.dp), color = Color.White, shadowElevation = 2.dp) {
                    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        Text("◎", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(shape = RoundedCornerShape(11.dp), color = Color.White, shadowElevation = 2.dp) {
                    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        Text("⟳", color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                "Map integration will be enabled in the final stage",
                Modifier.align(Alignment.Center).padding(horizontal = 18.dp),
                color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center
            )
            Surface(
                Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth(),
                shape = RoundedCornerShape(12.dp), color = Color.White.copy(alpha = .96f)
            ) {
                Text("Your location and nearby bookings", Modifier.padding(10.dp), color = Muted, fontSize = 11.sp)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("ACCOUNT STATUS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(
                p.optString("approvalStatus", "pending").replaceFirstChar { it.uppercase() },
                color = if (p.optString("approvalStatus").equals("approved", true)) Color(0xFF287A43) else Orange,
                fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
            if (p.optBoolean("isBlocked") || !p.optBoolean("isActive", true)) {
                Text("Restricted", color = Color(0xFFB23A32), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PartnerStatCard("TODAY'S TRIPS", p.optInt("todayTrips", 0).toString(), Modifier.weight(1f).height(88.dp))
            PartnerStatCard("TODAY'S EARNINGS", "₹" + String.format("%.0f", p.optDouble("todayEarnings", 0.0)), Modifier.weight(1f).height(88.dp))
            PartnerStatCard("WALLET BALANCE", "₹" + String.format("%.0f", p.optDouble("walletBalance", 0.0)), Modifier.weight(1f).height(88.dp))
        }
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

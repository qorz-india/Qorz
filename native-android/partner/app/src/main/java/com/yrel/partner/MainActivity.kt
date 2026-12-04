package com.yrel.partner

import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

private val YrelOrange = Color(0xFFFF6B00)
private val YrelCream = Color(0xFFFFF8F0)
private val YrelSubtext = Color(0xFF5A5A5A)

private data class PartnerCompletedTripSummary(
    val bookingCode: String,
    val actualKm: Double,
    val billableKm: Double,
    val baseFare: Double,
    val kmFare: Double,
    val waitingMinutes: Int,
    val waitingCharge: Double,
    val totalFare: Double,
    val paymentMode: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val authClient = PartnerAuthClient(applicationContext)
        val apiClient = PartnerApiClient()
        setContent { MaterialTheme { PartnerApp(authClient, apiClient, authClient.restoreSession()) } }
    }
}

@Composable
private fun PartnerApp(authClient: PartnerAuthClient, api: PartnerApiClient, initialSession: PartnerSession?) {
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf(initialSession) }
    var dashboard by remember { mutableStateOf<PartnerDashboardData?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var tripOtp by remember { mutableStateOf("") }
    var requestedOnline by remember { mutableStateOf(false) }
    var needsBackgroundLocationSettings by remember { mutableStateOf(false) }
    var navigationBookingId by remember { mutableStateOf<String?>(null) }
    var navigationRoute by remember { mutableStateOf<PartnerNavRoute?>(null) }
    var navigationOrigin by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var navigationTarget by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var completedTripSummary by remember { mutableStateOf<PartnerCompletedTripSummary?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    suspend fun registerPushToken() {
        val current = session ?: return
        val fresh = authClient.refreshIfNeeded(current)
        if (fresh != current) session = fresh
        val token = FirebaseMessaging.getInstance().token.await()
        api.registerPushToken(fresh, token)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) scope.launch {
            try { registerPushToken() }
            catch (error: Exception) { message = "Push registration: ${error.message ?: "not available yet"}" }
        } else {
            message = "Allow notifications to receive new YREL booking requests."
        }
    }

    suspend fun refreshDashboard() {
        val current = session ?: return
        loading = true
        try {
            val fresh = authClient.refreshIfNeeded(current)
            if (fresh != current) session = fresh
            dashboard = api.loadDashboard(fresh)
            message = ""
        } catch (error: Exception) {
            message = error.message ?: "Could not load Partner dashboard."
        } finally { loading = false }
    }

    suspend fun changePresence(online: Boolean) {
        val current = session ?: return
        busy = true
        message = ""
        try {
            val fresh = authClient.refreshIfNeeded(current)
            if (fresh != current) session = fresh
            if (online) {
                val fused = LocationServices.getFusedLocationProviderClient(context)
                val location = fused.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    CancellationTokenSource().token
                ).await() ?: throw IllegalStateException("Could not get GPS fix. Turn on device Location and try again.")
                api.setPresence(fresh, true, location.latitude, location.longitude)
                ContextCompat.startForegroundService(context, Intent(context, PartnerOnlineService::class.java))
            } else {
                api.setPresence(fresh, false, 0.0, 0.0)
                context.stopService(Intent(context, PartnerOnlineService::class.java))
            }
            refreshDashboard()
            message = if (online) "You are now online." else "You are now offline."
        } catch (error: SecurityException) {
            message = "Location permission is required to go online."
        } catch (error: Exception) {
            message = error.message ?: "Could not update availability."
        } finally { busy = false }
    }

    val backgroundLocationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && requestedOnline) {
            needsBackgroundLocationSettings = false
            scope.launch { changePresence(true) }
        } else if (requestedOnline) {
            needsBackgroundLocationSettings = true
            message = "Set YREL Partner Location access to Allow all the time in Android App settings."
        }
        requestedOnline = false
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (granted && requestedOnline) {
            if (Build.VERSION.SDK_INT >= 29 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
            ) {
                backgroundLocationPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            } else {
                scope.launch { changePresence(true) }
                requestedOnline = false
            }
        } else {
            if (requestedOnline) message = "Allow precise location permission to go online."
            requestedOnline = false
        }
    }

    fun toggleOnline() {
        val current = dashboard ?: return
        if (current.isOnline) {
            scope.launch { changePresence(false) }
            return
        }
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fine) {
            if (Build.VERSION.SDK_INT >= 29 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
            ) {
                requestedOnline = true
                backgroundLocationPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            } else scope.launch { changePresence(true) }
        } else {
            requestedOnline = true
            locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    fun startYrelNavigation(booking: PartnerBooking) {
        val target = if (booking.status == "accepted") {
            if (booking.pickupLat != null && booking.pickupLng != null) booking.pickupLat to booking.pickupLng else null
        } else {
            if (booking.dropLat != null && booking.dropLng != null) booking.dropLat to booking.dropLng else null
        }
        if (target == null) {
            message = "This booking does not contain saved GPS coordinates. Use the address with external navigation."
            return
        }
        scope.launch {
            busy = true
            message = ""
            try {
                val fused = LocationServices.getFusedLocationProviderClient(context)
                val location = fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token).await()
                    ?: throw IllegalStateException("Could not get current GPS location.")
                val route = PartnerNavigation.route(location.latitude, location.longitude, target.first, target.second)
                navigationBookingId = booking.id
                navigationRoute = route
                navigationOrigin = location.latitude to location.longitude
                navigationTarget = target
                message = "YREL navigation is ready."
            } catch (error: Exception) {
                message = error.message ?: "Could not calculate YREL navigation route."
            } finally { busy = false }
        }
    }

    fun openExternalNavigation(booking: PartnerBooking) {
        val target = if (booking.status == "accepted") {
            if (booking.pickupLat != null && booking.pickupLng != null) booking.pickupLat to booking.pickupLng else null
        } else {
            if (booking.dropLat != null && booking.dropLng != null) booking.dropLat to booking.dropLng else null
        }
        if (target == null) {
            message = "Destination coordinates are unavailable for this booking."
            return
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${target.first},${target.second}")))
        } catch (_: Exception) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${target.first},${target.second}?q=${target.first},${target.second}")))
        }
    }

    fun performAction(booking: PartnerBooking, action: String) {
        val current = session ?: return
        scope.launch {
            busy = true
            message = ""
            try {
                val fresh = authClient.refreshIfNeeded(current)
                if (fresh != current) session = fresh
                val actionResult = api.action(fresh, booking.id, action, if (action == "start_trip") tripOtp else "")
                if (action == "complete") {
                    val details = actionResult.optJSONObject("booking_details") ?: org.json.JSONObject()
                    completedTripSummary = PartnerCompletedTripSummary(
                        bookingCode = actionResult.optString("booking_code", booking.bookingCode),
                        actualKm = details.optDouble("actual_travelled_km", 0.0),
                        billableKm = details.optDouble("billable_km", 0.0),
                        baseFare = details.optDouble("base_fare", 0.0),
                        kmFare = details.optDouble("km_fare", 0.0),
                        waitingMinutes = details.optInt("waiting_minutes", 0),
                        waitingCharge = details.optDouble("waiting_charge", 0.0),
                        totalFare = details.optDouble("total_fare", 0.0),
                        paymentMode = details.optString("payment_mode", "Cash")
                    )
                }
                if (action in listOf("start_trip", "complete", "cancel_before_otp")) {
                    ContextCompat.startForegroundService(context, Intent(context, PartnerOnlineService::class.java))
                }
                tripOtp = ""
                message = when (action) {
                    "accept" -> "Booking accepted."
                    "decline" -> "Booking rejected."
                    "arrived" -> "Pickup arrival updated."
                    "start_trip" -> "Trip started after OTP verification."
                    "cancel_before_otp" -> "Trip cancelled."
                    else -> "Booking updated."
                }
                refreshDashboard()
            } catch (error: Exception) {
                message = error.message ?: "Could not process booking action."
            } finally { busy = false }
        }
    }

    LaunchedEffect(session?.userId) {
        if (session != null) {
            refreshDashboard()
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                try { registerPushToken() }
                catch (error: Exception) { message = "Push registration is not ready: ${error.message ?: "Firebase setup is pending"}" }
            }
        }
    }

    LaunchedEffect(session?.userId) {
        while (session != null) {
            delay(5000)
            refreshDashboard()
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = YrelCream) {
        if (completedTripSummary != null) {
            val bill = completedTripSummary!!
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text("TRIP COMPLETED", color = YrelOrange, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Trip bill", fontWeight = FontWeight.Bold, fontSize = 28.sp, modifier = Modifier.padding(top = 6.dp))
                Text(bill.bookingCode, color = YrelSubtext, modifier = Modifier.padding(bottom = 20.dp))
                Text("Actual travelled distance", color = YrelSubtext)
                Text(String.format(java.util.Locale.ENGLISH, "%.2f km", bill.actualKm), fontWeight = FontWeight.Bold, fontSize = 24.sp, color = YrelOrange)
                Text("Billable distance: ${String.format(java.util.Locale.ENGLISH, "%.2f", bill.billableKm)} km", modifier = Modifier.padding(top = 12.dp))
                Text("Base fare: ₹${bill.baseFare.toInt()}")
                Text("Distance fare: ₹${bill.kmFare.toInt()}")
                Text("Waiting: ${bill.waitingMinutes} min · ₹${String.format(java.util.Locale.ENGLISH, "%.2f", bill.waitingCharge)}")
                Text("Payment mode: ${bill.paymentMode} · Collection status: Pending", color = YrelSubtext, modifier = Modifier.padding(top = 8.dp))
                Text("TOTAL FARE", color = YrelSubtext, modifier = Modifier.padding(top = 22.dp))
                Text("₹${String.format(java.util.Locale.ENGLISH, "%.2f", bill.totalFare)}", color = YrelOrange, fontWeight = FontWeight.Bold, fontSize = 34.sp)
                Button(
                    onClick = {
                        completedTripSummary = null
                        scope.launch { refreshDashboard() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp).height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("DONE") }
            }
        } else if (navigationBookingId != null && navigationRoute != null && navigationOrigin != null && navigationTarget != null) {
            Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("YREL Navigation", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = YrelOrange)
                        Text("Map stays fixed while you review directions.", color = YrelSubtext, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.TextButton(onClick = {
                            dashboard?.assignedBookings?.firstOrNull { it.id == navigationBookingId }?.let { startYrelNavigation(it) }
                        }, enabled = !busy) { Text("Refresh route", color = YrelOrange) }
                        androidx.compose.material3.TextButton(onClick = {
                            navigationBookingId = null
                            navigationRoute = null
                            navigationOrigin = null
                            navigationTarget = null
                        }) { Text("Close", color = YrelOrange) }
                    }
                }
                PartnerRouteMap(
                    fromLat = navigationOrigin!!.first,
                    fromLng = navigationOrigin!!.second,
                    toLat = navigationTarget!!.first,
                    toLng = navigationTarget!!.second,
                    route = navigationRoute,
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp)
                )
                Text(
                    String.format(java.util.Locale.ENGLISH, "%.1f km · %d min", navigationRoute!!.distanceKm, navigationRoute!!.etaMinutes),
                    color = YrelOrange,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    items(navigationRoute!!.steps) { step ->
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(step.instruction, fontWeight = FontWeight.SemiBold)
                            if (step.roadName.isNotBlank()) Text(step.roadName, color = YrelSubtext, fontSize = 12.sp)
                            Text(
                                if (step.distanceMeters >= 1000) String.format(java.util.Locale.ENGLISH, "%.1f km", step.distanceMeters / 1000) else "${step.distanceMeters.toInt()} m",
                                color = YrelOrange,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                Text("Map data © OpenStreetMap contributors · Route © OSRM", color = YrelSubtext, fontSize = 11.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            item {
                Text("YREL Partner", color = YrelOrange, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Driver Partner App", color = YrelSubtext, modifier = Modifier.padding(bottom = 22.dp))
            }
            if (session == null) {
                item {
                    Text("Sign in with your registered mobile number", color = YrelSubtext)
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("+91", fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it.filter(Char::isDigit).take(10) },
                            modifier = Modifier.weight(1f),
                            label = { Text("Mobile number") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                        )
                    }
                    if (otpSent) {
                        OutlinedTextField(
                            value = otp,
                            onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                            label = { Text("6-digit WhatsApp OTP") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                        )
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                busy = true
                                message = ""
                                try {
                                    if (!otpSent) {
                                        message = authClient.sendOtp(phone)
                                        otpSent = true
                                    } else {
                                        session = authClient.verifyOtp(phone, otp)
                                        message = "Mobile number verified successfully."
                                    }
                                } catch (error: Exception) {
                                    message = error.message ?: "Could not complete sign-in."
                                } finally { busy = false }
                            }
                        },
                        enabled = !busy && phone.length == 10 && (!otpSent || otp.length == 6),
                        colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text(if (busy) "Please wait…" else if (otpSent) "Verify OTP" else "Send WhatsApp OTP") }
                    if (otpSent) {
                        androidx.compose.material3.TextButton(onClick = {
                            scope.launch {
                                busy = true
                                try { message = authClient.sendOtp(phone) }
                                catch (error: Exception) { message = error.message ?: "Could not resend OTP." }
                                finally { busy = false }
                            }
                        }) { Text("Resend OTP", color = YrelOrange) }
                    }
                }
            } else {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dashboard?.fullName?.ifBlank { "YREL Partner" } ?: "YREL Partner", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            Text(session!!.phone, color = YrelSubtext)
                        }
                        androidx.compose.material3.TextButton(onClick = {
                            authClient.signOut()
                            session = null
                            dashboard = null
                            phone = ""
                            otp = ""
                            otpSent = false
                        }) { Text("Sign out", color = YrelOrange) }
                    }
                    if (loading && dashboard == null) {
                        CircularProgressIndicator(color = YrelOrange, modifier = Modifier.padding(28.dp))
                    }
                    dashboard?.let { data ->
                        Text("Account status: ${data.approvalStatus.replace('_', ' ')}", fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().padding(top = 18.dp))
                        if (data.approvalStatus != "approved" || !data.isActive) {
                            Text("Your Partner profile must be approved and active before you can go online. Complete your KYC or contact YREL support.", color = YrelSubtext, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        }
                        Text("Wallet: ₹${String.format(java.util.Locale.ENGLISH, "%.2f", data.walletBalance)}", color = YrelSubtext, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        if (data.walletBlocked || data.walletBalance < -200.0) {
                            Text("Wallet limit reached. Recharge to go online.", color = Color(0xFF9B2C2C), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        }
                        Button(
                            onClick = { toggleOnline() },
                            enabled = !busy && data.approvalStatus == "approved" && data.isActive &&
                                (data.isOnline || (!data.walletBlocked && data.walletBalance >= -200.0)) &&
                                !(data.isOnline && data.assignedBookings.any { it.status == "in_progress" }),
                            colors = ButtonDefaults.buttonColors(containerColor = if (data.isOnline) Color(0xFFB9382B) else YrelOrange),
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(if (busy) "Please wait…" else if (data.isOnline) "GO OFFLINE" else "GO ONLINE") }
                        Text(if (data.isOnline) "You are available for nearby bookings." else "You are currently offline.", color = YrelSubtext, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        androidx.compose.material3.TextButton(
                            onClick = { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("BATTERY OPTIMIZATION SETTINGS", color = YrelOrange) }
                    }
                    Text("Incoming bookings", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 8.dp))
                    if (dashboard?.openBookings.isNullOrEmpty()) {
                        Text("No new bookings right now.", color = YrelSubtext, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    }
                }
                items(dashboard?.openBookings ?: emptyList(), key = { "open-${it.id}" }) { booking ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(booking.bookingCode, fontWeight = FontWeight.Bold)
                        Text("Pickup: ${booking.pickup}", color = YrelSubtext)
                        Text("Drop: ${booking.dropoff.ifBlank { "—" }}", color = YrelSubtext)
                        Text("${booking.vehicleType} · ₹${booking.fare.toInt()}", color = YrelOrange, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Button(onClick = { performAction(booking, "accept") }, enabled = !busy && dashboard?.isOnline == true && dashboard?.walletBlocked == false && (dashboard?.walletBalance ?: -201.0) >= -200.0, colors = ButtonDefaults.buttonColors(containerColor = YrelOrange), modifier = Modifier.weight(1f)) { Text("Accept") }
                            Button(onClick = { performAction(booking, "decline") }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6A6A6A)), modifier = Modifier.weight(1f)) { Text("Reject") }
                        }
                    }
                }
                item {
                    Text("Your active trips", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 8.dp))
                    if (dashboard?.assignedBookings.orEmpty().none { it.status in listOf("accepted", "driver_arrived", "in_progress") }) {
                        Text("No active trips.", color = YrelSubtext, modifier = Modifier.fillMaxWidth())
                    }
                }
                items(
                    dashboard?.assignedBookings.orEmpty().filter { it.status in listOf("accepted", "driver_arrived", "in_progress") },
                    key = { "active-${it.id}" }
                ) { booking ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(booking.bookingCode, fontWeight = FontWeight.Bold)
                        Text("Status: ${booking.status.replace('_', ' ')}", color = YrelOrange, fontWeight = FontWeight.SemiBold)
                        Text("Pickup: ${booking.pickup}", color = YrelSubtext)
                        Text("Drop: ${booking.dropoff.ifBlank { "—" }}", color = YrelSubtext)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            Button(onClick = { startYrelNavigation(booking) }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = YrelOrange), modifier = Modifier.weight(1f)) { Text("YREL NAVIGATION") }
                            Button(onClick = { openExternalNavigation(booking) }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6A6A6A)), modifier = Modifier.weight(1f)) { Text("EXTERNAL NAV") }
                        }
                        if (navigationBookingId == booking.id && navigationRoute != null && navigationOrigin != null && navigationTarget != null) {
                            PartnerRouteMap(
                                fromLat = navigationOrigin!!.first,
                                fromLng = navigationOrigin!!.second,
                                toLat = navigationTarget!!.first,
                                toLng = navigationTarget!!.second,
                                route = navigationRoute,
                                modifier = Modifier.fillMaxWidth().height(240.dp).padding(top = 10.dp)
                            )
                            Text(
                                String.format(java.util.Locale.ENGLISH, "%.1f km · %d min", navigationRoute!!.distanceKm, navigationRoute!!.etaMinutes),
                                color = YrelOrange,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                            navigationRoute!!.steps.forEachIndexed { index, step ->
                                Text(
                                    "${index + 1}. ${step.instruction}${if (step.roadName.isNotBlank()) " · ${step.roadName}" else ""} · ${if (step.distanceMeters >= 1000) String.format(java.util.Locale.ENGLISH, "%.1f km", step.distanceMeters / 1000) else "${step.distanceMeters.toInt()} m"}",
                                    color = YrelSubtext,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                )
                            }
                            Text("Map data © OpenStreetMap contributors · Route © OSRM", color = YrelSubtext, fontSize = 11.sp)
                        }
                        when (booking.status) {
                            "accepted" -> {
                                Button(onClick = { performAction(booking, "arrived") }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = YrelOrange), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("I HAVE ARRIVED") }
                                Button(onClick = { performAction(booking, "cancel_before_otp") }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6A6A6A)), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Cancel (before customer OTP)") }
                            }
                            "driver_arrived" -> {
                                OutlinedTextField(
                                    value = tripOtp,
                                    onValueChange = { tripOtp = it.filter(Char::isDigit).take(6) },
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    label = { Text("Customer 6-digit OTP") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                                )
                                Button(onClick = { performAction(booking, "start_trip") }, enabled = !busy && tripOtp.length == 6, colors = ButtonDefaults.buttonColors(containerColor = YrelOrange), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("VERIFY OTP & START TRIP") }
                                Button(onClick = { performAction(booking, "cancel_before_otp") }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6A6A6A)), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Cancel (before customer OTP)") }
                            }
                            "in_progress" -> {
                                Text("Trip is in progress. Live GPS updates are being shared with the Customer.", color = YrelSubtext, modifier = Modifier.padding(top = 8.dp))
                                Button(
                                    onClick = { performAction(booking, "complete") },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                                ) { Text("COMPLETE TRIP") }
                            }
                        }
                    }
                }
            }
            if (message.isNotBlank()) {
                item { Text(message, color = Color(0xFF9B2C2C), modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) }
            }
            if (needsBackgroundLocationSettings) {
                item {
                    Button(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                            context.startActivity(intent)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    ) { Text("OPEN LOCATION APP SETTINGS") }
                }
            }
            item { Spacer(Modifier.height(30.dp)) }
            }
        }
    }
}

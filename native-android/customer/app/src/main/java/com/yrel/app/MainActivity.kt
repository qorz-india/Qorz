package com.yrel.app

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.material3.AlertDialog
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
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

private val YrelOrange = Color(0xFFFF6B00)
private val YrelCream = Color(0xFFFFF8F0)
private val YrelSubtext = Color(0xFF5A5A5A)

private fun fareForSelected(vehicle: String, area: String, distance: Double, ac: String): Double =
    YrelFare.estimate(vehicle, area, distance, ac)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val authClient = CustomerAuthClient(applicationContext)
        val apiClient = CustomerApiClient()
        setContent { MaterialTheme { CustomerApp(authClient, apiClient, authClient.restoreSession()) } }
    }
}

@Composable
private fun CustomerApp(authClient: CustomerAuthClient, api: CustomerApiClient, initialSession: CustomerSession?) {
    var phone by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf(initialSession) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var pickupText by remember { mutableStateOf("") }
    var dropText by remember { mutableStateOf("") }
    var pickupPoint by remember { mutableStateOf<YrelPlace?>(null) }
    var dropPoint by remember { mutableStateOf<YrelPlace?>(null) }
    var suggestions by remember { mutableStateOf<List<YrelPlace>>(emptyList()) }
    var searchingPickup by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var route by remember { mutableStateOf<YrelRoute?>(null) }
    var routeLoading by remember { mutableStateOf(false) }
    var dashboard by remember { mutableStateOf<CustomerDashboardData?>(null) }
    var activeBooking by remember { mutableStateOf<CustomerBooking?>(null) }
    var activeBookingRoute by remember { mutableStateOf<YrelRoute?>(null) }
    var customerTripOtp by remember { mutableStateOf("") }
    var selectedVehicle by remember { mutableStateOf("Sedan") }
    var ac by remember { mutableStateOf("Non-AC") }
    var bookingBusy by remember { mutableStateOf(false) }
    var showCancelConfirmation by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun runSearch(isPickup: Boolean) {
        val query = if (isPickup) pickupText else dropText
        if (query.trim().length < 3) {
            message = "Enter at least 3 characters to search."
            return
        }
        searchingPickup = isPickup
        scope.launch {
            searching = true
            message = ""
            suggestions = emptyList()
            try {
                suggestions = YrelPlaces.search(query, pickupPoint)
                if (suggestions.isEmpty()) message = "No matching places found in India. Try another search."
            } catch (error: Exception) {
                message = error.message ?: "Location search is temporarily unavailable."
            } finally { searching = false }
        }
    }

    fun selectPlace(place: YrelPlace) {
        if (searchingPickup) {
            pickupPoint = place
            pickupText = place.label
        } else {
            dropPoint = place
            dropText = place.label
        }
        suggestions = emptyList()
        message = ""
        route = null
    }

    suspend fun getCurrentPickup() {
        locating = true
        message = ""
        try {
            val fused = LocationServices.getFusedLocationProviderClient(context)
            val location = fused.getCurrentLocation(
                Priority.PRIORITY_HIGH_ACCURACY,
                CancellationTokenSource().token
            ).await() ?: throw IllegalStateException("Could not get GPS fix. Turn on device Location and try again.")
            val place = YrelPlaces.reverse(location.latitude, location.longitude)
            pickupPoint = place
            pickupText = place.label
            suggestions = emptyList()
            route = null
        } catch (error: SecurityException) {
            message = "Location permission is required. Allow YREL location access in Android Settings."
        } catch (error: Exception) {
            message = error.message ?: "Could not get your current location."
        } finally { locating = false }
    }

    LaunchedEffect(session?.userId) {
        val current = session
        if (current != null) {
            try {
                val fresh = authClient.refreshIfNeeded(current)
                session = fresh
                dashboard = api.loadDashboard(fresh)
                activeBooking = dashboard?.bookings?.firstOrNull {
                    it.status in listOf("requested", "searching", "accepted", "assigned", "driver_assigned", "driver_arrived", "in_progress")
                }
                customerTripOtp = activeBooking?.takeIf { it.status == "driver_arrived" }?.let { api.getTripOtp(fresh, it.id) }.orEmpty()
            } catch (error: Exception) {
                authClient.signOut()
                session = null
                dashboard = null
                activeBooking = null
                message = error.message ?: "Your session expired. Please sign in again."
            }
        }
    }

    LaunchedEffect(session?.userId, activeBooking?.id) {
        while (session != null && activeBooking != null) {
            delay(5000)
            val current = session ?: break
            try {
                val fresh = authClient.refreshIfNeeded(current)
                session = fresh
                dashboard = api.loadDashboard(fresh)
                activeBooking = dashboard?.bookings?.firstOrNull {
                    it.status in listOf("requested", "searching", "accepted", "assigned", "driver_assigned", "driver_arrived", "in_progress")
                }
                customerTripOtp = activeBooking?.takeIf { it.status == "driver_arrived" }?.let { api.getTripOtp(fresh, it.id) }.orEmpty()
            } catch (error: Exception) {
                message = error.message ?: "Could not refresh booking status."
            }
        }
    }

    fun bookSelectedCab() {
        val current = session ?: return
        val pickup = pickupPoint ?: run { message = "Select a pickup from the suggestions."; return }
        val drop = dropPoint ?: run { message = "Select a drop from the suggestions."; return }
        val drivingRoute = route ?: run { message = "Wait for the driving route to finish calculating."; return }
        val area = YrelFare.area(pickup, drop)
        val fare = YrelFare.estimate(selectedVehicle, area, drivingRoute.distanceKm, ac)
        if (fare <= 0.0) { message = "Fare is not available for this vehicle and route."; return }
        scope.launch {
            bookingBusy = true
            message = ""
            try {
                val fresh = authClient.refreshIfNeeded(current)
                session = fresh
                val created = api.bookCab(fresh, pickup, drop, drivingRoute, selectedVehicle, fare, area, ac)
                activeBooking = created
                dashboard = api.loadDashboard(fresh)
                message = if (area == "city") "Cab search started. Booking ID: ${created.bookingCode}" else "Outstation request created. Booking ID: ${created.bookingCode}"
                pickupPoint = null
                dropPoint = null
                pickupText = ""
                dropText = ""
                route = null
                suggestions = emptyList()
            } catch (error: Exception) {
                message = error.message ?: "Could not create your YREL booking."
            } finally { bookingBusy = false }
        }
    }

    fun cancelActiveBooking() {
        val current = session ?: return
        val booking = activeBooking ?: return
        scope.launch {
            bookingBusy = true
            try {
                val fresh = authClient.refreshIfNeeded(current)
                session = fresh
                api.cancelBooking(fresh, booking.id)
                dashboard = api.loadDashboard(fresh)
                activeBooking = null
                customerTripOtp = ""
                message = if (booking.status == "driver_arrived") {
                    "Booking cancelled. ₹30 cancellation charge recorded."
                } else {
                    "Booking cancelled successfully. No cancellation fee."
                }
            } catch (error: Exception) {
                message = error.message ?: "Could not cancel this booking."
            } finally { bookingBusy = false }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) scope.launch { getCurrentPickup() }
        else message = "Location permission is required to use Current Location."
    }

    LaunchedEffect(activeBooking?.id, activeBooking?.pickupLat, activeBooking?.dropLat) {
        val booking = activeBooking
        if (booking?.pickupLat != null && booking.pickupLng != null && booking.dropLat != null && booking.dropLng != null) {
            try {
                val start = YrelPlace(booking.pickup, booking.pickup, booking.pickupLat, booking.pickupLng)
                val end = YrelPlace(booking.dropoff, booking.dropoff, booking.dropLat, booking.dropLng)
                activeBookingRoute = YrelPlaces.route(start, end)
            } catch (_: Exception) { activeBookingRoute = null }
        } else activeBookingRoute = null
    }

    LaunchedEffect(session, pickupPoint, dropPoint) {
        val start = pickupPoint
        val end = dropPoint
        if (session != null && start != null && end != null) {
            routeLoading = true
            route = null
            try {
                route = YrelPlaces.route(start, end)
                message = ""
            } catch (error: Exception) {
                message = error.message ?: "Could not calculate the driving route."
            } finally { routeLoading = false }
        } else {
            route = null
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = YrelCream) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Text("YREL", color = YrelOrange, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Your city. Your ride. Your time.", color = YrelSubtext, modifier = Modifier.padding(bottom = 22.dp))
            }
            if (session == null) {
                item {
                    Text("Sign in with your mobile number", fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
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
                    ) { Text(if (busy) "Please wait…" else if (otpSent) "Verify OTP" else "Continue") }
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
                            Text("Welcome to YREL", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            Text(session!!.phone, color = YrelSubtext)
                            dashboard?.customerCode?.takeIf { it.isNotBlank() }?.let { Text("Customer ID: $it", color = YrelSubtext, fontSize = 12.sp) }
                        }
                        androidx.compose.material3.TextButton(onClick = {
                            authClient.signOut()
                            session = null
                            phone = ""
                            otp = ""
                            otpSent = false
                            pickupPoint = null
                            dropPoint = null
                            pickupText = ""
                            dropText = ""
                            suggestions = emptyList()
                            dashboard = null
                            activeBooking = null
                        }) { Text("Sign out", color = YrelOrange) }
                    }
                    Text("Book a cab", fontWeight = FontWeight.Bold, fontSize = 21.sp, modifier = Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 12.dp))
                    OutlinedTextField(
                        value = pickupText,
                        onValueChange = { pickupText = it; pickupPoint = null; route = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Pickup location") },
                        singleLine = true
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { runSearch(true) },
                            enabled = !searching && pickupText.length >= 3,
                            colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                            modifier = Modifier.weight(1f)
                        ) { Text("Search pickup") }
                        Button(
                            onClick = {
                                val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                if (fine || coarse) scope.launch { getCurrentPickup() }
                                else locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            },
                            enabled = !locating,
                            colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                            modifier = Modifier.weight(1f)
                        ) { Text(if (locating) "Locating…" else "Current location") }
                    }
                    OutlinedTextField(
                        value = dropText,
                        onValueChange = { dropText = it; dropPoint = null; route = null },
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                        label = { Text("Drop location") },
                        singleLine = true
                    )
                    Button(
                        onClick = { runSearch(false) },
                        enabled = !searching && dropText.length >= 3,
                        colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) { Text("Search drop") }
                    if (searching) {
                        CircularProgressIndicator(color = YrelOrange, modifier = Modifier.padding(16.dp))
                    }
                    if (suggestions.isNotEmpty()) {
                        Text(if (searchingPickup) "Pickup suggestions" else "Drop suggestions", fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                        suggestions.forEach { place ->
                            Button(
                                onClick = { selectPlace(place) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF111111)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                            ) {
                                Text(place.label, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    if (pickupPoint != null) Text("Pickup selected: ${pickupPoint!!.label}", color = YrelSubtext, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    if (dropPoint != null) Text("Drop selected: ${dropPoint!!.label}", color = YrelSubtext, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    if (pickupPoint != null && dropPoint != null) {
                        YrelRouteMap(
                            pickup = pickupPoint!!,
                            drop = dropPoint!!,
                            route = route,
                            modifier = Modifier.fillMaxWidth().height(250.dp).padding(top = 12.dp)
                        )
                        Text("© OpenStreetMap contributors", color = YrelSubtext, fontSize = 11.sp, modifier = Modifier.fillMaxWidth())
                    }
                    if (routeLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 18.dp)) {
                            CircularProgressIndicator(color = YrelOrange, modifier = Modifier.height(22.dp))
                            Text(" Calculating driving route…", color = YrelSubtext)
                        }
                    }
                    route?.let { result ->
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) {
                            Text("Route estimate", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(String.format(java.util.Locale.ENGLISH, "%.1f km", result.distanceKm), color = YrelOrange, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                            Text("Approx. ${result.durationMinutes} minutes · OpenStreetMap / OSRM", color = YrelSubtext)
                            Text("Vehicle options", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
                            val area = YrelFare.area(pickupPoint!!, dropPoint!!)
                            if (area == "outstation") Text("Outstation route · Auto is not available", color = YrelSubtext, fontSize = 12.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                listOf("Non-AC", "AC").forEach { option ->
                                    Button(
                                        onClick = { ac = option },
                                        colors = ButtonDefaults.buttonColors(containerColor = if (ac == option) YrelOrange else Color.White, contentColor = if (ac == option) Color.White else YrelOrange),
                                        modifier = Modifier.weight(1f)
                                    ) { Text(option) }
                                }
                            }
                            val vehicles = if (area == "city") listOf("Auto", "Hatchback", "Sedan", "Ertiga", "Crysta") else listOf("Hatchback", "Sedan", "Ertiga", "Crysta")
                            vehicles.forEach { vehicle ->
                                val fare = YrelFare.estimate(vehicle, area, result.distanceKm, ac)
                                Button(
                                    onClick = { selectedVehicle = vehicle },
                                    colors = ButtonDefaults.buttonColors(containerColor = if (selectedVehicle == vehicle) YrelOrange else Color.White, contentColor = if (selectedVehicle == vehicle) Color.White else Color(0xFF111111)),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                ) {
                                    Text("$vehicle  ·  ₹${fare.toInt()}", modifier = Modifier.fillMaxWidth())
                                }
                            }
                            Button(
                                onClick = { bookSelectedCab() },
                                enabled = !bookingBusy && activeBooking == null && fareForSelected(selectedVehicle, area, result.distanceKm, ac) > 0,
                                colors = ButtonDefaults.buttonColors(containerColor = YrelOrange),
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text(if (bookingBusy) "Please wait…" else "Book $selectedVehicle · ₹${fareForSelected(selectedVehicle, area, result.distanceKm, ac).toInt()}") }
                        }
                    }
                    if (activeBooking != null) {
                        val booking = activeBooking!!
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
                            Text("Current booking", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            Text(booking.bookingCode, color = YrelOrange, fontWeight = FontWeight.Bold)
                            Text("Status: ${booking.status.replace('_', ' ')}", fontWeight = FontWeight.SemiBold)
                            Text("Pickup: ${booking.pickup}", color = YrelSubtext)
                            Text("Drop: ${booking.dropoff}", color = YrelSubtext)
                            Text("Estimated fare: ₹${booking.estimatedFare.toInt()}", color = YrelSubtext)
                            if (booking.driverName.isNotBlank()) Text("Partner: ${booking.driverName}", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                            if (booking.driverPhone.isNotBlank()) Text("Partner phone: ${booking.driverPhone}", color = YrelSubtext)
                            if (booking.status == "driver_arrived" && customerTripOtp.length == 6) {
                                Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                                    Text("YOUR TRIP OTP", color = YrelSubtext, fontWeight = FontWeight.Bold)
                                    Text(customerTripOtp, color = YrelOrange, fontWeight = FontWeight.Bold, fontSize = 34.sp)
                                    Text("Share this OTP with your YREL Partner only when you are ready to start the trip.", color = YrelSubtext, fontSize = 12.sp)
                                }
                            }
                            if (booking.pickupLat != null && booking.pickupLng != null && booking.dropLat != null && booking.dropLng != null) {
                                YrelRouteMap(
                                    pickup = YrelPlace(booking.pickup, booking.pickup, booking.pickupLat, booking.pickupLng),
                                    drop = YrelPlace(booking.dropoff, booking.dropoff, booking.dropLat, booking.dropLng),
                                    route = activeBookingRoute,
                                    driver = if (booking.driverLat != null && booking.driverLng != null) booking.driverLat to booking.driverLng else null,
                                    modifier = Modifier.fillMaxWidth().height(240.dp).padding(top = 10.dp)
                                )
                                Text("© OpenStreetMap contributors", color = YrelSubtext, fontSize = 11.sp)
                            }
                            if (booking.status in listOf("requested", "searching", "accepted", "driver_arrived")) {
                                Button(
                                    onClick = { showCancelConfirmation = true },
                                    enabled = !bookingBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6A6A6A)),
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                                ) { Text(if (bookingBusy) "Please wait…" else "Cancel booking") }
                            }
                            val statusMessage = when (booking.status) {
                                "requested", "searching" -> "Finding a nearby YREL Partner for your ride."
                                "accepted" -> "Your Partner accepted the booking and is travelling to pickup."
                                "driver_arrived" -> "Your Partner has arrived at the pickup point. Share the OTP only when you are ready to start."
                                "in_progress" -> "Your trip is in progress. Live Partner location is shown on the map when available."
                                else -> "Booking status: ${booking.status.replace('_', ' ')}"
                            }
                            Text(statusMessage, color = YrelSubtext, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                    Text("Recent bookings", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp))
                    dashboard?.bookings?.take(10)?.forEach { booking ->
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text("${booking.bookingCode} · ${booking.status.replace('_', ' ')}", fontWeight = FontWeight.SemiBold)
                            Text("${booking.pickup} → ${booking.dropoff}", color = YrelSubtext, fontSize = 12.sp)
                            if (booking.status == "completed") {
                                Text(
                                    "Actual distance: ${booking.actualKm?.let { String.format(java.util.Locale.ENGLISH, "%.2f km", it) } ?: "—"} · Final fare: ₹${(booking.totalFare ?: booking.estimatedFare).toInt()}",
                                    color = YrelOrange,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                                Text("Payment: ${booking.paymentMethod.ifBlank { "Cash" }} · ${booking.paymentStatus.ifBlank { "Pending" }}", color = YrelSubtext, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            if (message.isNotBlank()) {
                item { Text(message, color = Color(0xFF9B2C2C), modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) }
            }
            item { Spacer(Modifier.height(30.dp)) }
        }
        if (showCancelConfirmation && activeBooking != null) {
            val arrived = activeBooking!!.status == "driver_arrived"
            AlertDialog(
                onDismissRequest = { showCancelConfirmation = false },
                title = { Text("Cancel this booking?") },
                text = {
                    Text(
                        if (arrived) "The Partner has reached pickup. A ₹30 cancellation fee will be recorded if you continue."
                        else "No cancellation fee applies before the Partner reaches pickup."
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        showCancelConfirmation = false
                        cancelActiveBooking()
                    }) { Text("Confirm cancel", color = YrelOrange) }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { showCancelConfirmation = false }) { Text("Keep booking") }
                }
            )
        }
    }
}

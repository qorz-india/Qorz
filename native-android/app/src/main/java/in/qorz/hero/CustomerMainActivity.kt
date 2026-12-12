package `in`.qorz.hero

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val QorzOrange = Color(0xFFFF8A00)
private val QorzInk = Color(0xFF252525)
private val QorzCanvas = Color(0xFFF7F7F7)

class CustomerMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CustomerApp() }
    }
}

@Composable
private fun CustomerApp() {
    var page by remember { mutableStateOf("Home") }
    var pickup by remember { mutableStateOf("") }
    var drop by remember { mutableStateOf("") }
    var selectedVehicle by remember { mutableStateOf("Hatchback") }

    MaterialTheme(colorScheme = lightColorScheme(
        primary = QorzOrange,
        onPrimary = Color.White,
        background = QorzCanvas,
        surface = Color.White,
        onSurface = QorzInk
    )) {
        Scaffold(
            containerColor = QorzCanvas,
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
                            Icon(Icons.Default.NotificationsNone, contentDescription = "Notifications")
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
                            icon = {
                                Icon(when (item) {
                                    "My Trips" -> Icons.Default.History
                                    "Profile" -> Icons.Default.Person
                                    else -> Icons.Default.Home
                                }, contentDescription = item)
                            },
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
                "Home" -> CustomerHome(
                    Modifier.padding(padding),
                    pickup, { pickup = it }, drop, { drop = it },
                    selectedVehicle, { selectedVehicle = it },
                    onBook = { page = "Booking" }
                )
                "My Trips" -> EmptyCustomerPage(Modifier.padding(padding), "My Trips", "Your rides will appear here.")
                "Profile" -> EmptyCustomerPage(Modifier.padding(padding), "Profile", "Manage your account and preferences.")
                "Notifications" -> EmptyCustomerPage(Modifier.padding(padding), "Notifications", "You are all caught up.")
                else -> EmptyCustomerPage(Modifier.padding(padding), "Confirm your ride", "Booking connection will be enabled in the next integration step.")
            }
        }
    }
}

@Composable
private fun CustomerHome(
    modifier: Modifier, pickup: String, onPickup: (String) -> Unit,
    drop: String, onDrop: (String) -> Unit, vehicle: String,
    onVehicle: (String) -> Unit, onBook: () -> Unit
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("Good day!", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = QorzInk)
                Text("Where would you like to go?", color = Color.Gray, fontSize = 14.sp)
            }
        }
        item {
            Surface(shape = RoundedCornerShape(20.dp), color = Color.White, shadowElevation = 1.dp) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LocationField("Pickup location", pickup, onPickup, Icons.Default.MyLocation)
                    HorizontalDivider(color = Color(0xFFEEEEEE))
                    LocationField("Drop location", drop, onDrop, Icons.Default.LocationOn)
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFECEBE7)) {
                Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Map, contentDescription = null, tint = Color(0xFF777777), modifier = Modifier.size(38.dp))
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
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (vehicle == type) QorzOrange else Color(0xFFEAEAEA)),
                        modifier = Modifier.fillMaxWidth().clickable { onVehicle(type) }
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = QorzOrange)
                            Spacer(Modifier.width(12.dp))
                            Text(type, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            RadioButton(selected = vehicle == type, onClick = { onVehicle(type) }, colors = RadioButtonDefaults.colors(selectedColor = QorzOrange))
                        }
                    }
                }
            }
        }
        item {
            Button(
                onClick = onBook,
                enabled = pickup.isNotBlank() && drop.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = QorzOrange)
            ) { Text("Continue", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun LocationField(label: String, value: String, onValue: (String) -> Unit, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = QorzOrange)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = Color.Gray)
            OutlinedTextField(
                value = value, onValueChange = onValue,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Enter $label", fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp)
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

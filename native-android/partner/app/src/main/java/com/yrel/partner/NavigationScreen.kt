package com.yrel.partner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val NavOrange = Color(0xFFFF6B00)
private val NavCream = Color(0xFFFFF8F0)
private val NavInk = Color(0xFF171717)
private val NavMuted = Color(0xFF686868)

@Composable
fun YrelNavigationScreen(
    origin: Pair<Double, Double>,
    destination: Pair<Double, Double>,
    route: PartnerNavRoute,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    busy: Boolean
) {
    val next = route.steps.firstOrNull()
    Column(
        modifier = Modifier.fillMaxSize().background(NavCream)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("YREL Navigation", color = NavOrange, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("Live route guidance", color = NavMuted, fontSize = 12.sp)
            }
            TextButton(onClick = onRefresh, enabled = !busy) { Text("Refresh", color = NavOrange) }
            TextButton(onClick = onClose) { Text("Close", color = NavMuted) }
        }

        // Map remains fixed; only the instruction list below scrolls.
        Box(Modifier.fillMaxWidth().weight(1f)) {
            PartnerRouteMap(
                fromLat = origin.first,
                fromLng = origin.second,
                toLat = destination.first,
                toLng = destination.second,
                route = route,
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF173F3B),
                shadowElevation = 8.dp
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(12.dp), color = Color.White.copy(alpha = 0.14f)) {
                        Text("↑", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(next?.instruction ?: "Follow the route", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(next?.roadName?.ifBlank { "Continue on the route" } ?: "Route guidance", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                    }
                    Text(
                        next?.let { if (it.distanceMeters >= 1000) String.format(java.util.Locale.ENGLISH, "%.1f km", it.distanceMeters / 1000) else "${it.distanceMeters.toInt()} m" } ?: "—",
                        color = Color.White, fontWeight = FontWeight.Bold
                    )
                }
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 6.dp
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(String.format(java.util.Locale.ENGLISH, "%.1f km", route.distanceKm), color = NavInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Route distance", color = NavMuted, fontSize = 11.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${route.etaMinutes} min", color = NavOrange, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Estimated time", color = NavMuted, fontSize = 11.sp)
                    }
                }
            }
        }

        Surface(color = Color.White, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth().heightIn(max = 230.dp)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Directions", color = NavInk, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("${route.steps.size} steps", color = NavMuted, fontSize = 12.sp)
                }
                LazyColumn(contentPadding = PaddingValues(top = 6.dp, bottom = 8.dp)) {
                    itemsIndexed(route.steps) { index, step ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(20.dp), color = NavCream) {
                                Text("${index + 1}", color = NavOrange, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp))
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(step.instruction, color = NavInk, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                if (step.roadName.isNotBlank()) Text(step.roadName, color = NavMuted, fontSize = 12.sp)
                            }
                            Text(
                                if (step.distanceMeters >= 1000) String.format(java.util.Locale.ENGLISH, "%.1f km", step.distanceMeters / 1000) else "${step.distanceMeters.toInt()} m",
                                color = NavOrange, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (index != route.steps.lastIndex) HorizontalDivider(color = Color(0xFFF0E8DF))
                    }
                }
                Text("Map data © OpenStreetMap contributors · Route © OSRM", color = NavMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

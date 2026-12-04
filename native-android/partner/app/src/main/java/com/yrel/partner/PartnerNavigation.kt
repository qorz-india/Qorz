package com.yrel.partner

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class PartnerNavStep(
    val instruction: String,
    val roadName: String,
    val distanceMeters: Double,
    val durationSeconds: Double
)

data class PartnerNavRoute(
    val distanceKm: Double,
    val etaMinutes: Int,
    val steps: List<PartnerNavStep>,
    val coordinates: List<Pair<Double, Double>>
)

object PartnerNavigation {
    suspend fun route(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): PartnerNavRoute =
        withContext(Dispatchers.IO) {
            val url = "https://router.project-osrm.org/route/v1/driving/$fromLng,$fromLat;$toLng,$toLat?overview=full&geometries=geojson&steps=true"
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12000
                readTimeout = 18000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "YREL-Partner-Android/0.2")
            }
            try {
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) throw IllegalStateException("Navigation service unavailable ($status).")
                val json = JSONObject(body)
                val route = json.optJSONArray("routes")?.optJSONObject(0)
                    ?: throw IllegalStateException("No driving route found.")
                val steps = ArrayList<PartnerNavStep>()
                val legs = route.optJSONArray("legs")
                if (legs != null) for (legIndex in 0 until legs.length()) {
                    val leg = legs.optJSONObject(legIndex) ?: continue
                    val legSteps = leg.optJSONArray("steps") ?: continue
                    for (stepIndex in 0 until legSteps.length()) {
                        val step = legSteps.optJSONObject(stepIndex) ?: continue
                        val maneuver = step.optJSONObject("maneuver") ?: JSONObject()
                        val type = maneuver.optString("type")
                        val modifier = maneuver.optString("modifier")
                        val road = step.optString("name")
                        val instruction = when {
                            type == "depart" -> "Start driving"
                            type == "arrive" -> "Arrive at destination"
                            type == "roundabout" || type == "rotary" -> "Enter the roundabout"
                            type == "merge" -> "Merge"
                            type == "fork" -> "Keep to the ${modifier.ifBlank { "main road" }}"
                            type == "turn" -> "Turn ${modifier.ifBlank { "ahead" }}"
                            type == "continue" -> "Continue"
                            type == "end of road" -> "At the end of the road, turn ${modifier.ifBlank { "ahead" }}"
                            else -> type.replaceFirstChar { it.uppercase() }.ifBlank { "Continue" }
                        }
                        steps.add(PartnerNavStep(instruction, road, step.optDouble("distance", 0.0), step.optDouble("duration", 0.0)))
                    }
                }
                val coordinates = ArrayList<Pair<Double, Double>>()
                val geometry = route.optJSONObject("geometry")?.optJSONArray("coordinates")
                if (geometry != null) for (i in 0 until geometry.length()) {
                    val point = geometry.optJSONArray(i) ?: continue
                    if (point.length() >= 2) coordinates.add(point.optDouble(1) to point.optDouble(0))
                }
                PartnerNavRoute(
                    distanceKm = route.optDouble("distance", 0.0) / 1000.0,
                    etaMinutes = (route.optDouble("duration", 0.0) / 60.0).toInt().coerceAtLeast(1),
                    steps = steps,
                    coordinates = coordinates
                )
            } finally { connection.disconnect() }
        }
}

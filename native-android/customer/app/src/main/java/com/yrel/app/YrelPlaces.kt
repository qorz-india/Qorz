package com.yrel.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

data class YrelPlace(
    val name: String,
    val label: String,
    val lat: Double,
    val lon: Double,
    val city: String = "",
    val state: String = ""
)

data class YrelRoute(
    val distanceKm: Double,
    val durationMinutes: Int,
    val coordinates: List<Pair<Double, Double>>
)

object YrelPlaces {
    private const val INDIA_MIN_LAT = 6.0
    private const val INDIA_MAX_LAT = 38.5
    private const val INDIA_MIN_LON = 68.0
    private const val INDIA_MAX_LON = 97.5

    suspend fun search(query: String, near: YrelPlace? = null): List<YrelPlace> = withContext(Dispatchers.IO) {
        require(query.trim().length >= 3) { "Enter at least 3 characters to search." }
        val nearby = if (near != null) "&lat=${near.lat}&lon=${near.lon}" else ""
        val url = "https://photon.komoot.io/api/?q=${URLEncoder.encode(query.trim(), "UTF-8")}&limit=8&lang=en$nearby"
        val json = getJson(url)
        val features = json.optJSONArray("features") ?: return@withContext emptyList()
        val results = ArrayList<YrelPlace>()
        for (index in 0 until features.length()) {
            val feature = features.optJSONObject(index) ?: continue
            val properties = feature.optJSONObject("properties") ?: JSONObject()
            val geometry = feature.optJSONObject("geometry") ?: continue
            val coordinates = geometry.optJSONArray("coordinates") ?: continue
            if (coordinates.length() < 2) continue
            val lon = coordinates.optDouble(0, Double.NaN)
            val lat = coordinates.optDouble(1, Double.NaN)
            if (!isIndia(lat, lon)) continue
            val city = properties.optString("city").ifBlank {
                properties.optString("town").ifBlank {
                    properties.optString("village").ifBlank {
                        properties.optString("municipality").ifBlank { properties.optString("locality") }
                    }
                }
            }
            val state = properties.optString("state")
            val name = properties.optString("name").ifBlank {
                properties.optString("street").ifBlank { properties.optString("postcode").ifBlank { city.ifBlank { "Location" } } }
            }
            val label = listOf(name, city, state).filter { it.isNotBlank() }.distinct().joinToString(", ")
            if (results.none { it.label.equals(label, ignoreCase = true) }) {
                results.add(YrelPlace(name, label, lat, lon, city, state))
            }
        }
        if (near != null) results.sortBy { distanceKm(near.lat, near.lon, it.lat, it.lon) }
        results
    }

    suspend fun reverse(lat: Double, lon: Double): YrelPlace = withContext(Dispatchers.IO) {
        require(isIndia(lat, lon)) { "YREL currently supports locations within India only." }
        val json = getJson("https://photon.komoot.io/reverse?lat=$lat&lon=$lon&lang=en")
        val feature = json.optJSONArray("features")?.optJSONObject(0)
        val p = feature?.optJSONObject("properties") ?: JSONObject()
        val city = p.optString("city").ifBlank {
            p.optString("town").ifBlank { p.optString("village").ifBlank { p.optString("municipality").ifBlank { p.optString("locality") } } }
        }
        val state = p.optString("state")
        val name = p.optString("name").ifBlank { p.optString("street").ifBlank { "Current location" } }
        YrelPlace(name, listOf(name, city, state).filter { it.isNotBlank() }.distinct().joinToString(", "), lat, lon, city, state)
    }

    suspend fun route(pickup: YrelPlace, drop: YrelPlace): YrelRoute = withContext(Dispatchers.IO) {
        val url = "https://router.project-osrm.org/route/v1/driving/${pickup.lon},${pickup.lat};${drop.lon},${drop.lat}?overview=full&geometries=geojson"
        val json = getJson(url)
        val routes = json.optJSONArray("routes") ?: throw IllegalStateException("No driving route found between these locations.")
        val route = routes.optJSONObject(0) ?: throw IllegalStateException("No driving route found between these locations.")
        val distance = route.optDouble("distance", 0.0)
        val duration = route.optDouble("duration", 0.0)
        if (distance <= 0.0 || duration <= 0.0) throw IllegalStateException("No driving route found between these locations.")
        val coordinates = ArrayList<Pair<Double, Double>>()
        val geometry = route.optJSONObject("geometry")?.optJSONArray("coordinates")
        if (geometry != null) {
            for (i in 0 until geometry.length()) {
                val point = geometry.optJSONArray(i) ?: continue
                if (point.length() >= 2) coordinates.add(point.optDouble(1) to point.optDouble(0))
            }
        }
        YrelRoute(distance / 1000.0, (duration / 60.0).toInt().coerceAtLeast(1), coordinates)
    }

    private fun isIndia(lat: Double, lon: Double) =
        lat.isFinite() && lon.isFinite() && lat in INDIA_MIN_LAT..INDIA_MAX_LAT && lon in INDIA_MIN_LON..INDIA_MAX_LON

    private fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val rad = Math.PI / 180.0
        val dLat = (lat2 - lat1) * rad
        val dLon = (lon2 - lon1) * rad
        val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            kotlin.math.cos(lat1 * rad) * kotlin.math.cos(lat2 * rad) *
            kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
        return 6371.0 * 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
    }

    private fun getJson(url: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 18000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "YREL-Android/0.2")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("Location service unavailable ($status). Please try again.")
            return JSONObject(body)
        } finally { connection.disconnect() }
    }
}

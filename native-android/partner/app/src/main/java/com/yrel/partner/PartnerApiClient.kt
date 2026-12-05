package com.yrel.partner

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val YREL_API_BASE = BuildConfig.YREL_API_BASE_URL

data class PartnerBooking(
    val id: String,
    val bookingCode: String,
    val pickup: String,
    val dropoff: String,
    val fare: Double,
    val status: String,
    val vehicleType: String,
    val pickupLat: Double? = null,
    val pickupLng: Double? = null,
    val dropLat: Double? = null,
    val dropLng: Double? = null
)

data class PartnerDashboardData(
    val approvalStatus: String,
    val isOnline: Boolean,
    val isActive: Boolean,
    val fullName: String,
    val phone: String,
    val vehicleType: String,
    val walletBalance: Double,
    val walletBlocked: Boolean,
    val openBookings: List<PartnerBooking>,
    val assignedBookings: List<PartnerBooking>
)

class PartnerApiClient {
    suspend fun loadDashboard(session: PartnerSession): PartnerDashboardData = withContext(Dispatchers.IO) {
        val json = request("GET", "/api/native/partner/bootstrap", session.accessToken)
        val profile = json.optJSONObject("profile") ?: JSONObject()
        val wallet = json.optJSONObject("wallet") ?: JSONObject()
        PartnerDashboardData(
            approvalStatus = profile.optString("approval_status", "pending"),
            isOnline = profile.optBoolean("is_online", false),
            isActive = profile.optBoolean("is_active", false),
            fullName = profile.optString("full_name"),
            phone = profile.optString("phone", session.phone),
            vehicleType = profile.optString("vehicle_type"),
            walletBalance = wallet.optDouble("balance", 0.0),
            walletBlocked = wallet.optBoolean("is_online_blocked", false),
            openBookings = parseBookings(json.optJSONArray("openBookings")),
            assignedBookings = parseBookings(json.optJSONArray("bookings"))
        )
    }

    suspend fun action(session: PartnerSession, bookingId: String, action: String, otp: String = ""): JSONObject =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("bookingId", bookingId).put("action", action)
            if (otp.isNotBlank()) body.put("otp", otp)
            val path = if (action == "complete") "/api/native/partner/complete-trip" else "/api/native/partner/booking-action"
            val result = request("POST", path, session.accessToken, body)
            result.optJSONObject("data") ?: result.optJSONObject("booking") ?: JSONObject()
        }

    suspend fun saveTripLocation(session: PartnerSession, bookingId: String, lat: Double, lng: Double) =
        withContext(Dispatchers.IO) {
            request(
                "POST", "/api/native/partner/trip-location", session.accessToken,
                JSONObject().put("bookingId", bookingId).put("lat", lat).put("lng", lng)
            )
        }

    suspend fun setPresence(session: PartnerSession, online: Boolean, lat: Double, lng: Double): JSONObject =
        withContext(Dispatchers.IO) {
            request(
                "POST", "/api/native/partner/presence", session.accessToken,
                JSONObject().put("online", online).put("lat", lat).put("lng", lng)
            ).optJSONObject("profile") ?: JSONObject()
        }

    suspend fun registerPushToken(session: PartnerSession, token: String) = withContext(Dispatchers.IO) {
        request("POST", "/api/native/partner/push-token", session.accessToken, JSONObject().put("token", token))
    }

    private fun parseBookings(array: JSONArray?): List<PartnerBooking> {
        if (array == null) return emptyList()
        val result = ArrayList<PartnerBooking>()
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            val details = row.optJSONObject("booking_details") ?: JSONObject()
            fun optionalNumber(primary: String, fallback: String? = null): Double? {
                val value = if (details.has(primary) && !details.isNull(primary)) details.optDouble(primary, Double.NaN)
                    else if (fallback != null && details.has(fallback) && !details.isNull(fallback)) details.optDouble(fallback, Double.NaN)
                    else Double.NaN
                return value.takeIf { it.isFinite() }
            }
            result.add(
                PartnerBooking(
                    id = row.optString("id"),
                    bookingCode = row.optString("booking_code"),
                    pickup = row.optString("pickup"),
                    dropoff = row.optString("dropoff"),
                    fare = row.optDouble("estimated_fare", 0.0),
                    status = row.optString("status"),
                    vehicleType = row.optString("vehicle_type", row.optString("service_type")),
                    pickupLat = optionalNumber("pickup_lat"),
                    pickupLng = optionalNumber("pickup_lng"),
                    dropLat = optionalNumber("drop_lat", "dropoff_lat"),
                    dropLng = optionalNumber("drop_lng", "dropoff_lng")
                )
            )
        }
        return result
    }

    private fun request(method: String, path: String, accessToken: String, body: JSONObject? = null): JSONObject {
        val connection = (URL(YREL_API_BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val payload = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try {
                if (payload.isBlank()) JSONObject() else JSONObject(payload)
            } catch (_: Exception) {
                val contentType = connection.contentType.orEmpty()
                val responseKind = if (contentType.contains("text/html", ignoreCase = true) ||
                    payload.trimStart().startsWith("<!DOCTYPE", ignoreCase = true) ||
                    payload.trimStart().startsWith("<html", ignoreCase = true)
                ) "HTML page" else "non-JSON response"
                throw IllegalStateException(
                    "YREL API returned a $responseKind (HTTP $status). Check the Preview API deployment and endpoint configuration."
                )
            }
            if (status !in 200..299) {
                throw IllegalStateException(json.optString("error").ifBlank { "YREL server error ($status)." })
            }
            return json
        } finally { connection.disconnect() }
    }
}

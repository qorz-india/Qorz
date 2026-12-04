package com.yrel.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val YREL_API_BASE = BuildConfig.YREL_API_BASE_URL

data class CustomerBooking(
    val id: String,
    val bookingCode: String,
    val serviceType: String,
    val vehicleType: String,
    val pickup: String,
    val dropoff: String,
    val estimatedFare: Double,
    val status: String,
    val createdAt: String,
    val driverName: String = "",
    val driverPhone: String = "",
    val pickupLat: Double? = null,
    val pickupLng: Double? = null,
    val dropLat: Double? = null,
    val dropLng: Double? = null,
    val driverLat: Double? = null,
    val driverLng: Double? = null,
    val actualKm: Double? = null,
    val totalFare: Double? = null,
    val waitingCharge: Double = 0.0,
    val paymentStatus: String = "",
    val paymentMethod: String = ""
)

data class CustomerDashboardData(
    val customerCode: String,
    val fullName: String,
    val phone: String,
    val profileComplete: Boolean,
    val bookings: List<CustomerBooking>
)

class CustomerApiClient {
    suspend fun loadDashboard(session: CustomerSession): CustomerDashboardData = withContext(Dispatchers.IO) {
        val json = request("GET", "/api/native/customer/bootstrap", session.accessToken)
        val customer = json.optJSONObject("customer") ?: JSONObject()
        CustomerDashboardData(
            customerCode = customer.optString("customer_code"),
            fullName = customer.optString("full_name"),
            phone = customer.optString("phone", session.phone),
            profileComplete = customer.optString("full_name").isNotBlank() &&
                !customer.isNull("gender") && customer.optString("gender").isNotBlank() &&
                !customer.isNull("date_of_birth") && customer.optString("date_of_birth").isNotBlank(),
            bookings = parseBookings(json.optJSONArray("bookings"))
        )
    }

    suspend fun bookCab(
        session: CustomerSession,
        pickup: YrelPlace,
        drop: YrelPlace,
        route: YrelRoute,
        vehicle: String,
        fare: Double,
        area: String,
        ac: String = "Non-AC"
    ): CustomerBooking = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("pickup", pickup.label)
            .put("dropoff", drop.label)
            .put("pickupLat", pickup.lat)
            .put("pickupLng", pickup.lon)
            .put("dropLat", drop.lat)
            .put("dropLng", drop.lon)
            .put("distanceKm", route.distanceKm)
            .put("etaMinutes", route.durationMinutes)
            .put("vehicleType", vehicle)
            .put("estimatedFare", fare)
            .put("area", area)
            .put("ac", ac)
        val json = request("POST", "/api/native/customer/book", session.accessToken, body)
        json.optJSONObject("booking")?.let { parseBooking(it) }
            ?: throw IllegalStateException("Booking response was incomplete. Check Booking History before trying again.")
    }

    suspend fun cancelBooking(session: CustomerSession, bookingId: String) = withContext(Dispatchers.IO) {
        request("POST", "/api/native/customer/cancel-booking", session.accessToken, JSONObject().put("bookingId", bookingId))
    }

    suspend fun getTripOtp(session: CustomerSession, bookingId: String): String = withContext(Dispatchers.IO) {
        request("POST", "/api/native/customer/trip-otp", session.accessToken, JSONObject().put("bookingId", bookingId))
            .optString("otp")
    }

    private fun parseBookings(array: org.json.JSONArray?): List<CustomerBooking> {
        if (array == null) return emptyList()
        val result = ArrayList<CustomerBooking>()
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            result.add(parseBooking(row))
        }
        return result
    }

    private fun parseBooking(row: JSONObject): CustomerBooking {
        val details = row.optJSONObject("booking_details") ?: JSONObject()
        fun numberOrNull(primary: String, fallback: String? = null): Double? {
            val value = if (details.has(primary) && !details.isNull(primary)) details.optDouble(primary, Double.NaN)
                else if (fallback != null && details.has(fallback) && !details.isNull(fallback)) details.optDouble(fallback, Double.NaN)
                else Double.NaN
            return value.takeIf { it.isFinite() }
        }
        return CustomerBooking(
            id = row.optString("id"),
            bookingCode = row.optString("booking_code"),
            serviceType = row.optString("service_type"),
            vehicleType = row.optString("vehicle_type"),
            pickup = row.optString("pickup"),
            dropoff = row.optString("dropoff"),
            estimatedFare = row.optDouble("estimated_fare", 0.0),
            status = row.optString("status"),
            createdAt = row.optString("created_at"),
            driverName = details.optString("driver_name"),
            driverPhone = details.optString("driver_phone"),
            pickupLat = numberOrNull("pickup_lat"),
            pickupLng = numberOrNull("pickup_lng"),
            dropLat = numberOrNull("drop_lat", "dropoff_lat"),
            dropLng = numberOrNull("drop_lng", "dropoff_lng"),
            driverLat = numberOrNull("driver_latitude"),
            driverLng = numberOrNull("driver_longitude"),
            actualKm = numberOrNull("actual_travelled_km"),
            totalFare = if (!row.isNull("payment_amount")) row.optDouble("payment_amount") else numberOrNull("total_fare"),
            waitingCharge = details.optDouble("waiting_charge", 0.0),
            paymentStatus = row.optString("payment_status"),
            paymentMethod = row.optString("payment_method", details.optString("payment_mode"))
        )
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
            val json = if (payload.isBlank()) JSONObject() else JSONObject(payload)
            if (status !in 200..299) {
                throw IllegalStateException(json.optString("error").ifBlank { "YREL server error ($status)." })
            }
            return json
        } finally { connection.disconnect() }
    }
}

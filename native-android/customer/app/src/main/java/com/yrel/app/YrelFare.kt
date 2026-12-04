package com.yrel.app

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object YrelFare {
    private data class CityRate(val minimum: Double, val nonAc: Double, val ac: Double)
    private data class OutstationRate(val oneWay: Double, val bata: Double)

    private val cityRates = mapOf(
        "Hatchback" to CityRate(105.0, 18.0, 22.0),
        "Sedan" to CityRate(119.0, 20.0, 24.0),
        "Ertiga" to CityRate(159.0, 22.0, 25.0),
        "Crysta" to CityRate(179.0, 26.0, 28.0)
    )
    private val outstationRates = mapOf(
        "Hatchback" to OutstationRate(15.0, 300.0),
        "Sedan" to OutstationRate(16.0, 350.0),
        "Ertiga" to OutstationRate(18.0, 400.0),
        "Crysta" to OutstationRate(25.0, 500.0)
    )

    fun area(pickup: YrelPlace, drop: YrelPlace): String {
        val pickupState = normalize(pickup.state)
        val dropState = normalize(drop.state)
        if (pickupState.isNotBlank() && dropState.isNotBlank() && pickupState != dropState) return "outstation"
        if (isBengaluruUrban(pickup) && isBengaluruUrban(drop)) return "city"
        val pickupCity = canonicalCity(pickup.city)
        val dropCity = canonicalCity(drop.city)
        if (pickupCity == "bengaluru" && dropCity == "bengaluru") return "city"
        if (pickupCity.isNotBlank() && dropCity.isNotBlank() && pickupCity != dropCity) return "outstation"
        return if (straightDistanceKm(pickup.lat, pickup.lon, drop.lat, drop.lon) <= 35.0) "city" else "outstation"
    }

    fun estimate(vehicle: String, area: String, distanceKm: Double, ac: String = "Non-AC"): Double {
        if (distanceKm <= 0.0) return 0.0
        val hour = java.time.LocalTime.now().hour
        val cabNight = hour >= 23 || hour < 5
        if (area == "city") {
            if (vehicle == "Auto") {
                val base = maxOf(36.0, 36.0 + maxOf(0.0, distanceKm - 2.0) * 18.0)
                return if (hour >= 22 || hour < 5) base * 1.5 else base
            }
            val rate = cityRates[vehicle] ?: return 0.0
            val perKm = if (ac == "AC") rate.ac else rate.nonAc
            val base = maxOf(rate.minimum, rate.minimum + maxOf(0.0, distanceKm - 4.0) * perKm)
            return base + if (cabNight) 50.0 else 0.0
        }
        val rate = outstationRates[vehicle] ?: return 0.0
        return distanceKm * rate.oneWay + rate.bata
    }

    private fun normalize(value: String): String = value.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    private fun canonicalCity(value: String): String {
        val city = normalize(value)
        return if (city in listOf("bengaluru", "bangalore", "bengaluru urban", "bangalore urban")) "bengaluru" else city
    }
    private fun isBengaluruUrban(place: YrelPlace) = place.lat in 12.70..13.30 && place.lon in 77.25..77.95

    private fun straightDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val rad = Math.PI / 180.0
        val dLat = (lat2 - lat1) * rad
        val dLon = (lon2 - lon1) * rad
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(lat1 * rad) * cos(lat2 * rad) * sin(dLon / 2) * sin(dLon / 2)
        return 6371.0 * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    }
}

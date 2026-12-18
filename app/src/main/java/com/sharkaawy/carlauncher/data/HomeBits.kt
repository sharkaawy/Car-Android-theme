package com.sharkaawy.carlauncher.data

import kotlin.math.roundToInt

/** Small pure helpers behind the dashboard cards (kept free of Android so the logic tests can check them). */
object Compass {
    /** 0 = north, 1 = north-east … 7 = north-west (the eight points of the compass). */
    fun point(deg: Double): Int = ((((deg % 360) + 360) % 360 + 22.5) / 45.0).toInt() % 8

    fun degrees(deg: Double): Int = (((deg % 360) + 360) % 360).roundToInt() % 360
}

/** Trips, distance and fuel over the last [WeekSummary.DAYS] days. */
data class WeekSummary(val trips: Int, val km: Float, val liters: Float) {
    companion object {
        const val DAYS = 7
        private const val DAY_MS = 24L * 60 * 60 * 1000

        fun of(trips: List<Trip>, nowMs: Long): WeekSummary {
            val from = nowMs - DAYS * DAY_MS
            val recent = trips.filter { it.startMs >= from && it.startMs <= nowMs }
            return WeekSummary(recent.size, recent.sumOf { it.distanceKm.toDouble() }.toFloat(), recent.sumOf { it.usedLiters.toDouble() }.toFloat())
        }
    }
}

enum class BatteryState { Charging, NotCharging, Low, Normal }

object Battery {
    /** Engine running (rpm above idle-off) and the alternator above 13.2 V means it charges; below 13 V while running it does not. Engine off under 12.2 V = a weak battery. */
    fun state(volts: Float?, rpm: Float?): BatteryState? {
        val v = volts ?: return null
        val running = (rpm ?: 0f) > 400f
        return when {
            running && v >= 13.2f -> BatteryState.Charging
            running && v < 13.0f -> BatteryState.NotCharging
            !running && v < 12.2f -> BatteryState.Low
            else -> BatteryState.Normal
        }
    }
}

object SpeedLimit {
    /** km/h above the limit the driver set, or null when there is no limit (0) or the car is within it. */
    fun over(speed: Float?, limit: Int): Int? {
        if (limit <= 0) return null
        val s = speed?.roundToInt() ?: return null
        return (s - limit).takeIf { it > 0 }
    }
}

/** Fuel gauge split into [segments] blocks: how many are lit (at least one while there is any fuel). */
fun fuelSegments(fuelPct: Float?, segments: Int = 10): Int {
    val f = fuelPct ?: return 0
    if (f <= 0f) return 0
    return (f / 100f * segments).roundToInt().coerceIn(1, segments)
}

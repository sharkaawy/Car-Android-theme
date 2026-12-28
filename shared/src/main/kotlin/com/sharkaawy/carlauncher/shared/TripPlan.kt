package com.sharkaawy.carlauncher.shared

import kotlin.math.ceil
import kotlin.math.max

/**
 * Planning a long drive before setting off: the fuel it takes, what that costs, whether the tank as it is now gets there or how many
 * times to fill up on the way, and how long it takes with a short rest every two hours.
 */
object TripPlan {
    /** A rest of [REST_MIN] minutes after every [REST_EVERY_MIN] minutes at the wheel. */
    const val REST_EVERY_MIN = 120
    const val REST_MIN = 15
    /** A fill-up on the way is planned with a quarter of the tank still in it. */
    private const val USE_OF_TANK = 0.75

    data class Plan(
        val km: Double, val liters: Double, val cost: Double?,
        /** true: the fuel in the tank now gets there (with a fifth to spare); null: not known. */
        val enoughNow: Boolean?,
        /** fill-ups on the way, after the one before leaving when [fillFirst]. */
        val stops: Int, val fillFirst: Boolean,
        val driveMin: Int, val rests: Int, val totalMin: Int,
    )

    /**
     * [l100] the car's own use (highway trips first, see [highwayL100]); [rangeNowKm] what the tank gets now; [tankL] the tank;
     * [kmh] the average speed expected; [roundTrip] there and back.
     */
    fun plan(km: Double, roundTrip: Boolean, l100: Double, rangeNowKm: Int?, tankL: Int?, kmh: Int, pricePerLitre: Double?): Plan {
        val total = if (roundTrip) km * 2 else km
        val liters = total * l100 / 100.0
        val enough = rangeNowKm?.let { it >= total * 1.2 }
        val legKm = tankL?.takeIf { it > 0 }?.let { it * USE_OF_TANK / l100 * 100.0 }
        val fillFirst = enough == false && rangeNowKm != null && rangeNowKm < (legKm ?: total) * 0.5
        val stops = when {
            enough == true || legKm == null -> 0
            fillFirst -> max(0, ceil(total / legKm).toInt() - 1)
            else -> max(0, ceil((total - (rangeNowKm ?: 0) * 0.8) / legKm).toInt())
        }
        val drive = ceil(total / kmh.coerceAtLeast(20) * 60.0).toInt()
        val rests = max(0, (drive - 1) / REST_EVERY_MIN)
        return Plan(total, liters, pricePerLitre?.takeIf { it > 0 }?.let { liters * it }, enough, stops, fillFirst, drive, rests, drive + rests * REST_MIN)
    }

    /**
     * The use to plan with: the trips of the last [days] driven at highway speed (average 60 km/h or more, 20 km or longer) when
     * there are enough of them, otherwise all trips with a measure; null without any.
     */
    fun highwayL100(trips: List<PhoneTrip>, today: String, days: Int = 90): Double? {
        val from = Days.of(today)?.let { Days.text(it - days) } ?: ""
        val withFuel = trips.filter { it.liters != null && it.km > 0f && it.day >= from }
        val fast = withFuel.filter { it.avgKmh >= 60 && it.km >= 20f }
        val use = if (fast.sumOf { it.km.toDouble() } >= 50.0) fast else withFuel
        val k = use.sumOf { it.km.toDouble() }
        return if (k < 10.0) null else use.sumOf { it.liters!!.toDouble() } / k * 100.0
    }
}

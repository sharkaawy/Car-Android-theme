package com.sharkaawy.carlauncher.data

/**
 * A rough "how gently was this trip driven" score from the recorded route (a point about every 25 m with its speed):
 * hard braking (already flagged while recording), hard acceleration (worked out from the speed change over the distance between
 * two points), time above [FAST_KMH], and the share of the route spent burning a lot of fuel.
 * It is a guide for comparing your own trips, not a measurement: GPS speed is not exact.
 */
object EcoScore {
    data class Result(val score: Int, val hardBrakes: Int, val hardAccels: Int, val fastPct: Int, val thirstyPct: Int)

    /** Accelerating harder than this (m/s², about 0.25 g) from the speed change over the distance between two points. */
    const val HARD_ACCEL_MS2 = 2.5
    const val FAST_KMH = 120f
    const val MIN_KM = 1.0
    const val MIN_POINTS = 12

    fun of(points: List<TrackPoint>): Result? {
        if (points.size < MIN_POINTS) return null
        var meters = 0.0
        var brakes = 0
        var accels = 0
        var fast = 0
        var thirsty = 0
        var brakeOpen = false
        var accelOpen = false
        for (i in points.indices) {
            val p = points[i]
            if (p.speedKmh > FAST_KMH) fast++
            if (p.thirsty) thirsty++
            // Neighbouring flagged points are one event, not several.
            if (p.hardBrake) { if (!brakeOpen) brakes++; brakeOpen = true } else brakeOpen = false
            if (i == 0) continue
            val q = points[i - 1]
            val d = distanceMeters(GeoPoint(q.lat, q.lon), GeoPoint(p.lat, p.lon))
            meters += d
            var hard = false
            if (d >= 8.0 && q.speedKmh >= 5f && p.speedKmh > q.speedKmh) {
                val v1 = q.speedKmh / 3.6
                val v2 = p.speedKmh / 3.6
                hard = (v2 * v2 - v1 * v1) / (2 * d) >= HARD_ACCEL_MS2
            }
            if (hard) { if (!accelOpen) accels++; accelOpen = true } else accelOpen = false
        }
        val km = meters / 1000.0
        if (km < MIN_KM) return null
        val per10 = 10.0 / km
        val fastPct = (fast * 100.0 / points.size).toInt()
        val thirstyPct = (thirsty * 100.0 / points.size).toInt()
        val penalty = minOf(40.0, brakes * per10 * 6.0) + minOf(30.0, accels * per10 * 5.0) + minOf(20.0, fastPct * 0.5) + minOf(10.0, thirstyPct * 0.2)
        return Result((100.0 - penalty).toInt().coerceIn(0, 100), brakes, accels, fastPct, thirstyPct)
    }
}

package com.sharkaawy.carlauncher.shared

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A point of a trip's route as the unit sends it. */
data class RoutePoint(val lat: Double, val lon: Double)

/**
 * A Google Maps directions link built on the phone from the route the unit sent once, so a trip opens on the map with no connection to the screen.
 * (The same rules as the unit's own link: the start, the end and up to eight spots between.)
 */
object RouteLink {
    fun meters(a: RoutePoint, b: RoutePoint): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    private fun coords(p: RoutePoint) = String.format(Locale.US, "%.6f,%.6f", p.lat, p.lon)

    /** "lat,lon;lat,lon;…" for the database. */
    fun encode(points: List<RoutePoint>): String = points.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lat, it.lon) }

    fun decode(text: String): List<RoutePoint> = text.split(';').mapNotNull {
        val p = it.split(','); val a = p.getOrNull(0)?.toDoubleOrNull(); val b = p.getOrNull(1)?.toDoubleOrNull()
        if (a != null && b != null) RoutePoint(a, b) else null
    }

    /** Null when there is no real route (under two points, or under 150 m along the way). */
    fun link(points: List<RoutePoint>, maxWaypoints: Int = 8): String? {
        if (points.size < 2) return null
        if (points.zipWithNext().sumOf { (a, b) -> meters(a, b) } < 150.0) return null
        val step = if (points.size <= maxWaypoints + 2) 1.0 else (points.size - 1).toDouble() / (maxWaypoints + 1)
        val picked = if (step == 1.0) points else (0..maxWaypoints + 1).map { points[(it * step).toInt().coerceAtMost(points.lastIndex)] }
        val between = picked.drop(1).dropLast(1)
        val sb = StringBuilder("https://www.google.com/maps/dir/?api=1&origin=${coords(picked.first())}&destination=${coords(picked.last())}&travelmode=driving")
        if (between.isNotEmpty()) sb.append("&waypoints=").append(between.joinToString("%7C") { coords(it) })
        return sb.toString()
    }
}

package com.sharkaawy.carlauncher.data

import java.net.URLEncoder
import java.util.Locale

/**
 * Addresses that open Google Maps on a spot or on a whole route. Google draws the map; the launcher only builds the link.
 * Pure text work, so it is tested without a phone.
 */
object MapLinks {
    /** "22.690351,58.549730": six decimals are about a tenth of a metre. */
    fun coords(p: GeoPoint): String = String.format(Locale.US, "%.6f,%.6f", p.lat, p.lon)

    /** A geo: link with a marker called [label]; any maps app can open it. */
    fun placeUri(p: GeoPoint, label: String): String =
        "geo:${coords(p)}?q=${coords(p)}(${URLEncoder.encode(label, "UTF-8").replace("+", "%20")})"

    /** A web link to the spot, for sharing in a message. */
    fun shareLink(p: GeoPoint): String = "https://www.google.com/maps/search/?api=1&query=${coords(p)}"

    /**
     * About [count] points of the route, spread evenly along its length and always including the first and the last.
     * (The routes are recorded every 25 m, far too many for a link.)
     */
    fun sample(points: List<GeoPoint>, count: Int): List<GeoPoint> {
        if (points.size <= count || count < 2) return points
        val along = ArrayList<Double>(points.size)
        var total = 0.0
        along += 0.0
        for (i in 1 until points.size) { total += distanceMeters(points[i - 1], points[i]); along += total }
        if (total <= 0.0) return listOf(points.first(), points.last())
        val picked = ArrayList<GeoPoint>()
        var from = 0
        for (k in 0 until count) {
            val target = total * k / (count - 1)
            var i = from
            while (i < points.lastIndex && along[i] < target) i++
            if (k == count - 1) i = points.lastIndex
            picked += points[i]
            from = i
        }
        return picked.distinct()
    }

    /**
     * A directions link that draws the route driven: the start, the end and up to [maxWaypoints] spots between (Google allows nine).
     * Google follows the roads between them, so it is close to what was driven, not an exact copy of the recorded line.
     * Null when there is no real route (under two points, or less than 150 m from start to end along the way).
     */
    fun routeLink(points: List<GeoPoint>, maxWaypoints: Int = 8): String? {
        if (points.size < 2) return null
        val length = points.zipWithNext().sumOf { (a, b) -> distanceMeters(a, b) }
        if (length < 150.0) return null
        val s = sample(points, maxWaypoints + 2)
        if (s.size < 2) return null
        val sb = StringBuilder("https://www.google.com/maps/dir/?api=1&origin=${coords(s.first())}&destination=${coords(s.last())}&travelmode=driving")
        val between = s.drop(1).dropLast(1)
        if (between.isNotEmpty()) sb.append("&waypoints=").append(between.joinToString("%7C") { coords(it) })
        return sb.toString()
    }
}

package com.sharkaawy.carlauncher.data

import kotlin.math.abs
import kotlin.math.roundToInt

/** The fuel stations known on the unit (OpenStreetMap, the Gulf countries), as packed by tools/stations/fetch.py. */
class FuelStations(private val lat: IntArray, private val lon: IntArray) {
    val size get() = lat.size
    fun at(i: Int) = GeoPoint(lat[i] / 1e5, lon[i] / 1e5)

    companion object {
        val EMPTY = FuelStations(IntArray(0), IntArray(0))

        /** Reads the packed file: int32 count, then int32 lat·1e5 and lon·1e5 per station (big-endian). Empty when it is damaged. */
        fun parse(bytes: ByteArray): FuelStations = runCatching {
            val b = java.nio.ByteBuffer.wrap(bytes)
            val n = b.int
            require(n in 0..200_000 && bytes.size >= 4 + n * 8)
            val la = IntArray(n); val lo = IntArray(n)
            for (i in 0 until n) { la[i] = b.int; lo[i] = b.int }
            FuelStations(la, lo)
        }.getOrDefault(EMPTY)
    }
}

/** A station ahead of the car: where it is and about how many road km away. */
data class StationAhead(val place: GeoPoint, val km: Int)

/**
 * What the fuel plan says. [NOW]: no station is known ahead within the fuel left, [next] is the nearest one in any direction.
 * [NEXT]: fill up at [next], since after it comes a stretch of about [gapKm] km with no station that the fuel left would not cover.
 * [ahead] is the stations ahead for the card's line, [usableKm] the distance the fuel covers before the reserve.
 */
data class FuelAdvice(val kind: Int, val next: StationAhead, val gapKm: Int, val usableKm: Int, val ahead: List<StationAhead>) {
    companion object { const val NOW = 0; const val NEXT = 1 }
}

/**
 * The fuel plan on a long drive: no route is known (navigation runs in another app), so "ahead" is the direction the car has been
 * driving over the last kilometres, a cone of ±[HALF_ANGLE]°, and the road distance is the straight one plus a share for bends.
 * It speaks only when it matters: before the last station ahead of a long empty stretch, or when no station is ahead within reach.
 */
object FuelPlan {
    const val HALF_ANGLE = 30.0
    const val MAX_KM = 450
    /** Roads are longer than the straight line between two places. */
    const val ROAD_FACTOR = 1.2
    /** A stretch shorter than this is never worth a word. */
    const val MIN_GAP_KM = 60
    /** How far back along the track the driving direction is taken from. */
    const val HEADING_BACK_M = 1_500.0

    /** The direction driven over the last [HEADING_BACK_M] of [track] (oldest first), null when the car has not gone that far. */
    fun heading(track: List<GeoPoint>): Double? {
        val here = track.lastOrNull() ?: return null
        for (i in track.indices.reversed()) if (distanceMeters(track[i], here) >= HEADING_BACK_M) return bearingDegrees(track[i], here)
        return null
    }

    /** The stations in the cone ahead of [here] facing [headingDeg], nearest first, up to [MAX_KM]. */
    fun ahead(stations: FuelStations, here: GeoPoint, headingDeg: Double): List<StationAhead> {
        val out = ArrayList<StationAhead>()
        val maxM = MAX_KM / ROAD_FACTOR * 1000
        for (i in 0 until stations.size) {
            val p = stations.at(i)
            if (abs(p.lat - here.lat) > 4.5 || abs(p.lon - here.lon) > 5.0) continue
            val d = distanceMeters(here, p)
            if (d > maxM || d < 300) continue
            val off = abs(((bearingDegrees(here, p) - headingDeg + 540) % 360) - 180)
            if (off <= HALF_ANGLE) out += StationAhead(p, (d * ROAD_FACTOR / 1000).roundToInt())
        }
        return out.sortedBy { it.km }
    }

    /** The nearest station in any direction, within [MAX_KM]. */
    fun nearest(stations: FuelStations, here: GeoPoint): StationAhead? {
        var best = -1; var bestD = Double.MAX_VALUE
        for (i in 0 until stations.size) {
            val p = stations.at(i)
            if (abs(p.lat - here.lat) > 4.5 || abs(p.lon - here.lon) > 5.0) continue
            val d = distanceMeters(here, p)
            if (d < bestD) { bestD = d; best = i }
        }
        if (best < 0 || bestD * ROAD_FACTOR / 1000 > MAX_KM) return null
        return StationAhead(stations.at(best), (bestD * ROAD_FACTOR / 1000).roundToInt())
    }

    /**
     * The advice for [usableKm] of fuel (before the reserve) with [ahead] stations in front, or null when all is well:
     * the next station can be reached, and so can the one after it (or the fuel lasts beyond what is looked at).
     */
    fun advise(ahead: List<StationAhead>, usableKm: Int, nearest: StationAhead?): FuelAdvice? {
        if (usableKm >= MAX_KM) return null
        val first = ahead.firstOrNull()
        if (first == null || first.km > usableKm) {
            val n = nearest ?: return null
            return FuelAdvice(FuelAdvice.NOW, n, (first?.km ?: MAX_KM), usableKm, ahead)
        }
        // The first station that is more than the shortest useful hop past this one (stations a few hundred metres apart are one stop).
        val after = ahead.firstOrNull { it.km > first.km + 2 }
        val afterKm = after?.km ?: MAX_KM
        if (afterKm <= usableKm) return null
        val gap = afterKm - first.km
        if (gap < MIN_GAP_KM) return null
        return FuelAdvice(FuelAdvice.NEXT, first, gap, usableKm, ahead)
    }
}

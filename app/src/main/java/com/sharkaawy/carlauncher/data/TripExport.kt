package com.sharkaawy.carlauncher.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Trips as CSV for a spreadsheet. Locale-independent: always '.' decimals, Latin digits and ISO-like dates. */
fun tripsToCsv(
    trips: List<Trip>, tankLiters: Int, eco: ((Trip) -> EcoScore.Result?)? = null,
    /** The Gulf country codes where each trip started and ended (from its route), for the phone's road trips; null leaves the columns out. */
    countries: ((Trip) -> Pair<String?, String?>)? = null,
): String {
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    fun num(v: Float?, decimals: Int) = if (v == null) "" else String.format(Locale.US, "%.${decimals}f", v)
    return buildString {
        append("start,end,duration_min,distance_km,avg_kmh,max_kmh,max_coolant_c,max_rpm,fuel_used_pct,l_per_100km,used_liters")
        if (eco != null) append(",eco_score,hard_brakes,hard_accels")
        if (eco != null && countries != null) append(",start_cc,end_cc")
        append('\n')
        for (t in trips.sortedBy { it.startMs }) {
            append(date.format(Date(t.startMs))).append(',')
            append(date.format(Date(t.endMs))).append(',')
            append(t.durationMs / 60_000).append(',')
            append(num(t.distanceKm, 2)).append(',')
            append(num(t.avgSpeed, 0)).append(',')
            append(num(t.maxSpeed, 0)).append(',')
            append(num(t.maxCoolant, 0)).append(',')
            append(num(t.maxRpm, 0)).append(',')
            append(num(t.fuelUsedPct, 1)).append(',')
            append(num(t.avgConsumptionL100(tankLiters), 1)).append(',')
            append(if (t.usedLiters > 0f) num(t.usedLiters, 2) else "")
            if (eco != null) {
                val e = eco(t)
                append(',').append(e?.score ?: "").append(',').append(e?.hardBrakes ?: "").append(',').append(e?.hardAccels ?: "")
                if (countries != null) { val (a, b) = countries(t); append(',').append(a ?: "").append(',').append(b ?: "") }
            }
            append('\n')
        }
    }
}

/**
 * Reads back what [tripsToCsv] wrote (a backup, or the trips of another unit). Lines that do not make sense are skipped.
 * The file has no ids and rounds some figures, so each trip is rebuilt from what it does have: the start time is its id,
 * the time spent moving comes from distance / average speed, and the fuel figures are kept as a drop in the level.
 */
fun csvToTrips(text: String): List<Trip> {
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false }
    fun parse(s: String) = runCatching { date.parse(s.trim())?.time }.getOrNull()
    val out = mutableListOf<Trip>()
    for (line in text.removePrefix("\uFEFF").lines()) {
        val c = line.split(',').map { it.trim() }
        if (c.size < 6) continue
        val start = parse(c[0]) ?: continue
        val end = parse(c[1]) ?: continue
        if (end < start) continue
        fun f(i: Int) = c.getOrNull(i)?.toFloatOrNull()
        val km = f(3) ?: continue
        val avg = f(4) ?: 0f
        val moving = if (avg > 0f) (km / avg * 3600f).toInt() else ((end - start) / 1000).toInt()
        val usedPct = f(8)
        val liters = f(10) ?: f(9)?.takeIf { km >= 0.5f }?.let { it * km / 100f } ?: 0f
        out += Trip(
            id = start, startMs = start, endMs = end, distanceKm = km, maxSpeed = f(5) ?: 0f, movingSeconds = moving,
            maxCoolant = f(6), maxRpm = f(7),
            fuelStart = usedPct, fuelEnd = usedPct?.let { 0f },
            usedLiters = liters,
        )
    }
    return out
}

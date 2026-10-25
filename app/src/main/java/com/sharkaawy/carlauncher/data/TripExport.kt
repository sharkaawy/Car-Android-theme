package com.sharkaawy.carlauncher.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Trips as CSV for a spreadsheet. Locale-independent: always '.' decimals, Latin digits and ISO-like dates. */
fun tripsToCsv(trips: List<Trip>, tankLiters: Int): String {
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    fun num(v: Float?, decimals: Int) = if (v == null) "" else String.format(Locale.US, "%.${decimals}f", v)
    return buildString {
        append("start,end,duration_min,distance_km,avg_kmh,max_kmh,max_coolant_c,max_rpm,fuel_used_pct,l_per_100km\n")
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
            append(num(t.avgConsumptionL100(tankLiters), 1)).append('\n')
        }
    }
}

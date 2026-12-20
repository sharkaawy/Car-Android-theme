package com.sharkaawy.carlauncher.shared

/** One line of the unit's trips.csv, as the phone shows it. Dates stay as text ("2026-11-22 07:38"): nothing here needs a clock. */
data class PhoneTrip(
    val start: String,
    val end: String,
    val minutes: Int,
    val km: Float,
    val avgKmh: Int,
    val maxKmh: Int,
    val maxCoolantC: Int?,
    val maxRpm: Int?,
    val lPer100: Float?,
    val liters: Float?,
    /** 0–100, how gently the trip was driven (from the unit's route data); null when the unit did not send it. */
    val ecoScore: Int? = null,
    val hardBrakes: Int? = null,
    val hardAccels: Int? = null,
    /** The Gulf country ("OM", "SA"…) where the trip started and where it ended, from the unit's route; null when unknown. */
    val startCc: String? = null,
    val endCc: String? = null,
) {
    /** "2026-11-22": the day the trip started. */
    val day: String get() = start.take(10)
    /** "07:38" – "08:00". */
    val times: String get() = start.drop(11).take(5) + " – " + end.drop(11).take(5)
}

data class DayTotals(val day: String, val trips: List<PhoneTrip>) {
    val km: Float get() = trips.sumOf { it.km.toDouble() }.toFloat()
    val liters: Float get() = trips.sumOf { (it.liters ?: 0f).toDouble() }.toFloat()
    val minutes: Int get() = trips.sumOf { it.minutes }
}

data class TripsSummary(
    val trips: Int,
    val km: Float,
    val minutes: Int,
    val liters: Float,
    /** Litres per 100 km over the trips that have a fuel figure; null when none do. */
    val lPer100: Float?,
    val maxKmh: Int,
    val days: Int,
    /** The average eco score of the trips that have one. */
    val avgEco: Int? = null,
)

data class MonthTotals(val month: String, val trips: Int, val km: Float, val liters: Float)

object TripsCsv {
    /** Trips shorter than this are mostly parking-lot moves and engine start/stops; the screen can hide them. */
    const val TINY_KM = 0.3f

    /**
     * Reads what the unit exports (header row first; columns are found by name, so a file with extra or reordered columns still reads).
     * Lines that do not make sense are skipped. Newest trip first.
     */
    fun parse(text: String): List<PhoneTrip> {
        val lines = text.removePrefix("﻿").lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val header = lines[0].split(',').map { it.trim().lowercase() }
        fun col(name: String, fallback: Int) = header.indexOf(name).takeIf { it >= 0 } ?: fallback
        val iStart = col("start", 0); val iEnd = col("end", 1); val iMin = col("duration_min", 2); val iKm = col("distance_km", 3)
        val iAvg = col("avg_kmh", 4); val iMax = col("max_kmh", 5); val iCool = col("max_coolant_c", 6); val iRpm = col("max_rpm", 7)
        val iL100 = col("l_per_100km", 9); val iLit = col("used_liters", 10)
        val iEco = col("eco_score", -1); val iBrakes = col("hard_brakes", -1); val iAccels = col("hard_accels", -1)
        val iCcA = col("start_cc", -1); val iCcB = col("end_cc", -1)
        val hasHeader = "start" in header
        val out = ArrayList<PhoneTrip>()
        for (line in lines.drop(if (hasHeader) 1 else 0)) {
            val c = line.split(',').map { it.trim() }
            val start = c.getOrNull(iStart)?.takeIf { DATE.matches(it) } ?: continue
            val end = c.getOrNull(iEnd)?.takeIf { DATE.matches(it) } ?: start
            val km = c.getOrNull(iKm)?.toFloatOrNull() ?: continue
            fun i(idx: Int) = c.getOrNull(idx)?.toFloatOrNull()?.toInt()
            out += PhoneTrip(
                start, end, i(iMin) ?: 0, km, i(iAvg) ?: 0, i(iMax) ?: 0, i(iCool), i(iRpm),
                c.getOrNull(iL100)?.toFloatOrNull(), c.getOrNull(iLit)?.toFloatOrNull(),
                i(iEco), i(iBrakes), i(iAccels),
                c.getOrNull(iCcA)?.takeIf { it.length == 2 }?.uppercase(), c.getOrNull(iCcB)?.takeIf { it.length == 2 }?.uppercase(),
            )
        }
        return out.sortedByDescending { it.start }
    }

    /**
     * The trips kept on the phone plus the ones the unit sent now. A trip is the same trip when it starts at the same minute; the unit's
     * copy wins (it may have more details), and a trip the unit no longer has (it keeps only its newest 1000) stays on the phone.
     */
    fun merge(kept: List<PhoneTrip>, fresh: List<PhoneTrip>): List<PhoneTrip> {
        val gone = absorbed(kept, fresh).toSet()
        return (kept.filter { it.start !in gone }.associateBy { it.start } + fresh.associateBy { it.start }).values.sortedByDescending { it.start }
    }

    /**
     * The trips kept on the phone that the unit has since joined into a longer one (a drive that had been split at a stop): they start inside
     * one of the unit's trips and the unit no longer sends them. Their starts, to be deleted.
     */
    fun absorbed(kept: List<PhoneTrip>, fresh: List<PhoneTrip>): List<String> {
        val sent = fresh.map { it.start }.toSet()
        return kept.filter { k -> k.start !in sent && fresh.any { f -> k.start > f.start && k.start <= f.end } }.map { it.start }
    }

    /** The phone's own copy of the trips, in the same columns [parse] reads. */
    fun toCsv(trips: List<PhoneTrip>): String {
        val sb = StringBuilder("start,end,duration_min,distance_km,avg_kmh,max_kmh,max_coolant_c,max_rpm,unused,l_per_100km,used_liters,eco_score,hard_brakes,hard_accels,start_cc,end_cc\n")
        for (t in trips) sb.append(listOf(
            t.start, t.end, t.minutes, t.km, t.avgKmh, t.maxKmh, t.maxCoolantC ?: "", t.maxRpm ?: "", "", t.lPer100 ?: "", t.liters ?: "",
            t.ecoScore ?: "", t.hardBrakes ?: "", t.hardAccels ?: "", t.startCc ?: "", t.endCc ?: "",
        ).joinToString(",")).append('\n')
        return sb.toString()
    }

    private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}$")

    /** The trips of at least [minKm] kilometres (0 keeps every trip). */
    fun withoutTiny(trips: List<PhoneTrip>, minKm: Float = TINY_KM): List<PhoneTrip> = trips.filter { it.km >= minKm }

    fun summary(trips: List<PhoneTrip>): TripsSummary {
        val km = trips.sumOf { it.km.toDouble() }.toFloat()
        val withFuel = trips.filter { (it.liters ?: 0f) > 0f && it.km >= 0.5f }
        val fuelKm = withFuel.sumOf { it.km.toDouble() }
        val fuelL = withFuel.sumOf { it.liters!!.toDouble() }
        return TripsSummary(
            trips.size, km, trips.sumOf { it.minutes }, trips.sumOf { (it.liters ?: 0f).toDouble() }.toFloat(),
            if (fuelKm > 0) (fuelL / fuelKm * 100).toFloat() else null,
            trips.maxOfOrNull { it.maxKmh } ?: 0, trips.map { it.day }.toSet().size,
            trips.mapNotNull { it.ecoScore }.let { if (it.isEmpty()) null else it.average().toInt() },
        )
    }

    /** What [liters] of fuel cost at [pricePerLiter]; null when either is unknown. */
    fun cost(liters: Float?, pricePerLiter: Float?): Float? =
        if (liters == null || pricePerLiter == null || pricePerLiter <= 0f || liters <= 0f) null else liters * pricePerLiter

    /** Totals per month ("2026-11"), newest month first. */
    fun byMonth(trips: List<PhoneTrip>): List<MonthTotals> =
        trips.groupBy { it.start.take(7) }.map { (m, list) ->
            MonthTotals(m, list.size, list.sumOf { it.km.toDouble() }.toFloat(), list.sumOf { (it.liters ?: 0f).toDouble() }.toFloat())
        }.sortedByDescending { it.month }

    /** The trips grouped by day, newest day first (trips inside a day keep newest first). */
    fun byDay(trips: List<PhoneTrip>): List<DayTotals> =
        trips.groupBy { it.day }.map { (d, list) -> DayTotals(d, list) }.sortedByDescending { it.day }
}

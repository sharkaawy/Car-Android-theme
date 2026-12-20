package com.sharkaawy.carlauncher.shared

/**
 * Calendar days as plain numbers (days since 1970-01-01), from and to "yyyy-MM-dd". Written by hand because java.time is missing
 * before Android 8 and the phone app runs from Android 6.
 */
object Days {
    /** "2026-12-19" → its day number; null when the text is not a date. */
    fun of(s: String): Long? {
        if (s.length < 10 || s[4] != '-' || s[7] != '-') return null
        val y = s.substring(0, 4).toIntOrNull() ?: return null
        val m = s.substring(5, 7).toIntOrNull() ?: return null
        val d = s.substring(8, 10).toIntOrNull() ?: return null
        if (m !in 1..12 || d < 1 || d > length(y, m)) return null
        return of(y, m, d)
    }

    fun of(y: Int, m: Int, d: Int): Long {
        val yy = if (m <= 2) y - 1 else y
        val era = Math.floorDiv(yy, 400)
        val yoe = yy - era * 400
        val mp = (m + 9) % 12
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468L
    }

    /** A day number → (year, month, day). */
    fun ymd(e: Long): Triple<Int, Int, Int> {
        val z = e + 719468L
        val era = Math.floorDiv(z, 146097L)
        val doe = (z - era * 146097L).toInt()
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val y = (yoe + era * 400).toInt() + if (m <= 2) 1 else 0
        return Triple(y, m, d)
    }

    fun text(e: Long): String { val (y, m, d) = ymd(e); return "%04d-%02d-%02d".format(y, m, d) }

    /** 0 = Sunday … 6 = Saturday. */
    fun weekday(e: Long): Int = Math.floorMod(e + 4, 7L).toInt()

    fun length(y: Int, m: Int): Int = when (m) {
        2 -> if ((y % 4 == 0 && y % 100 != 0) || y % 400 == 0) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    /** The same day [n] months later (earlier when negative), kept inside the shorter month: 31 March − 1 month = 28/29 February. */
    fun plusMonths(e: Long, n: Int): Long {
        val (y, m, d) = ymd(e)
        val total = y * 12 + (m - 1) + n
        val ny = Math.floorDiv(total, 12); val nm = Math.floorMod(total, 12) + 1
        return of(ny, nm, minOf(d, length(ny, nm)))
    }
}

/** An inclusive span of days, as day numbers. */
data class DayRange(val from: Long, val to: Long) {
    fun has(day: String): Boolean { val e = Days.of(day) ?: return false; return e in from..to }
}

/** The bars over a period: the km of each day (or month), a short label under each, and which bar is today (or null). */
data class TripBars(val km: List<Float>, val labels: List<String>, val today: Int?)

/** One plain finding about the driving in a period, worked out from the trips; the screen puts it in words. */
sealed interface TripInsight {
    /** L/100 km against the previous period: [pct] above (positive) or below (negative). */
    data class FuelChange(val pct: Int) : TripInsight
    /** Trips started in the morning or evening rush burn [l100], [pctAbove] % more than the rest. */
    data class RushHour(val l100: Float, val pctAbove: Int) : TripInsight
    /** [sharePct] % of the trips are under 3 km; their L/100 km when known. */
    data class ShortTrips(val sharePct: Int, val l100: Float?) : TripInsight
    /** The most gently driven trip. */
    data class BestTrip(val trip: PhoneTrip) : TripInsight
    /** The day of the week with the most km (0 = Sunday), and its share of all km. */
    data class BusiestDay(val weekday: Int, val sharePct: Int) : TripInsight
}

/** The trips page's sums: the period chosen (week, month, year, all), the one before it, the bars and the findings. */
object TripsView {
    const val WEEK = 0
    const val MONTH = 1
    const val YEAR = 2
    const val ALL = 3
    const val SHORT_KM = 3f

    /** The period [back] steps before the current one; null for "all". A week is the 7 days up to today. */
    fun range(period: Int, today: Long, back: Int): DayRange? = when (period) {
        WEEK -> { val to = today - 7L * back; DayRange(to - 6, to) }
        MONTH -> {
            val (y, m, _) = Days.ymd(Days.plusMonths(today, -back))
            DayRange(Days.of(y, m, 1), Days.of(y, m, Days.length(y, m)))
        }
        YEAR -> { val y = Days.ymd(today).first - back; DayRange(Days.of(y, 1, 1), Days.of(y, 12, 31)) }
        else -> null
    }

    /**
     * What the period is set against: the one before it, but while the current month or year is still running only as many days of it
     * as have passed, so the middle of a month is not set against a whole one.
     */
    fun compareRange(period: Int, today: Long, back: Int): DayRange? {
        val cur = range(period, today, back) ?: return null
        val prev = range(period, today, back + 1) ?: return null
        if (today !in cur.from..cur.to || period == WEEK) return prev
        return DayRange(prev.from, minOf(prev.to, prev.from + (today - cur.from)))
    }

    fun inRange(trips: List<PhoneTrip>, r: DayRange?): List<PhoneTrip> = if (r == null) trips else trips.filter { r.has(it.day) }

    /** L/100 km over the trips that have a fuel figure; null under 5 km of such trips. */
    fun l100(trips: List<PhoneTrip>): Float? {
        val f = trips.filter { it.liters != null && it.km > 0f }
        val km = f.sumOf { it.km.toDouble() }
        if (km < 5.0) return null
        return (f.sumOf { it.liters!!.toDouble() } / km * 100.0).toFloat()
    }

    /** The mean driving score of the trips that have one. */
    fun eco(trips: List<PhoneTrip>): Int? = trips.mapNotNull { it.ecoScore }.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() }

    /** The change from [before] to [now] in whole percent; null when either is missing or zero. */
    fun change(now: Float?, before: Float?): Int? =
        if (now == null || before == null || now <= 0f || before <= 0f) null else Math.round((now - before) / before * 100f)

    /**
     * The bars for a period: a bar a day for a week or a month, a bar a month for a year, and for "all" a bar a month over the last
     * 12 months up to today.
     */
    fun bars(trips: List<PhoneTrip>, period: Int, r: DayRange?, today: Long): TripBars {
        val byDay = HashMap<Long, Float>()
        for (t in trips) Days.of(t.day)?.let { byDay[it] = (byDay[it] ?: 0f) + t.km }
        return when (period) {
            WEEK, MONTH -> {
                val rr = r ?: return TripBars(emptyList(), emptyList(), null)
                val days = (rr.from..rr.to).toList()
                TripBars(days.map { byDay[it] ?: 0f }, days.map { Days.ymd(it).third.toString() }, days.indexOf(today).takeIf { it >= 0 })
            }
            else -> {
                val months: List<Pair<Int, Int>> = if (period == YEAR && r != null) {
                    val y = Days.ymd(r.from).first; (1..12).map { y to it }
                } else {
                    (11 downTo 0).map { Days.ymd(Days.plusMonths(today, -it)).let { (y, m, _) -> y to m } }
                }
                val byMonth = HashMap<Pair<Int, Int>, Float>()
                for ((e, km) in byDay) { val (y, m, _) = Days.ymd(e); byMonth[y to m] = (byMonth[y to m] ?: 0f) + km }
                val (ty, tm, _) = Days.ymd(today)
                TripBars(months.map { byMonth[it] ?: 0f }, months.map { it.second.toString() }, months.indexOf(ty to tm).takeIf { it >= 0 })
            }
        }
    }

    private fun hour(t: PhoneTrip): Int? = t.start.drop(11).take(2).toIntOrNull()
    private fun rush(t: PhoneTrip): Boolean = hour(t)?.let { it in 7..8 || it in 16..18 } == true

    /** Up to four findings about [cur], most useful first; [prev] is the period it is set against. */
    fun insights(cur: List<PhoneTrip>, prev: List<PhoneTrip>): List<TripInsight> {
        val out = ArrayList<TripInsight>()
        change(l100(cur), l100(prev))?.takeIf { kotlin.math.abs(it) >= 2 }?.let { out += TripInsight.FuelChange(it) }
        val (rushTrips, calm) = cur.partition(::rush)
        val rushL = l100(rushTrips); val calmL = l100(calm)
        if (rushTrips.count { it.liters != null } >= 3 && rushL != null && calmL != null) {
            change(rushL, calmL)?.takeIf { it >= 10 }?.let { out += TripInsight.RushHour(rushL, it) }
        }
        if (cur.size >= 5) {
            val short = cur.filter { it.km < SHORT_KM }
            val share = short.size * 100 / cur.size
            if (short.size >= 2 && share >= 20) out += TripInsight.ShortTrips(share, short.filter { it.liters != null && it.km > 0f }.let { s ->
                val km = s.sumOf { it.km.toDouble() }; if (km < 1.0) null else (s.sumOf { it.liters!!.toDouble() } / km * 100.0).toFloat()
            })
        }
        val scored = cur.filter { it.ecoScore != null }
        if (scored.size >= 3) out += TripInsight.BestTrip(scored.maxWith(compareBy<PhoneTrip> { it.ecoScore!! }.thenBy { it.km }))
        if (cur.size >= 7) {
            val total = cur.sumOf { it.km.toDouble() }
            if (total > 0.0) {
                val byWd = cur.mapNotNull { t -> Days.of(t.day)?.let { Days.weekday(it) to t.km.toDouble() } }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
                byWd.maxByOrNull { it.value }?.let { (wd, km) -> val s = (km / total * 100).toInt(); if (s >= 25) out += TripInsight.BusiestDay(wd, s) }
            }
        }
        return out.take(4)
    }
}

/**
 * A long journey made of several trips: the unit ends a trip when the engine is switched off, so each break on the road starts a new one.
 * [rests] are the breaks between them: when each began ("14:55") and how long it lasted (minutes).
 */
data class Journey(
    val trips: List<PhoneTrip>,
    val km: Float,
    val totalMin: Int,
    val driveMin: Int,
    val rests: List<Pair<String, Int>>,
    val liters: Float?,
    val eco: Int?,
    val maxCoolant: Int?,
) {
    val start: String get() = trips.first().start
    val end: String get() = trips.last().end
}

object Journeys {
    /** Trips this close together (minutes) are one journey. */
    const val GAP_MIN = 90
    /** Shorter than this (km) it is not a journey worth a summary. */
    const val MIN_KM = 150f

    /** "2026-12-25 07:38" → minutes since 1970; null when it is not such a time. */
    fun minutes(s: String): Long? {
        val d = Days.of(s.take(10)) ?: return null
        val h = s.drop(11).take(2).toIntOrNull() ?: return null
        val m = s.drop(14).take(2).toIntOrNull() ?: return null
        return d * 1440 + h * 60 + m
    }

    /** The latest journey (trips with breaks of [GAP_MIN] minutes or less between them) when it covers [MIN_KM] or more; null otherwise. */
    fun latest(trips: List<PhoneTrip>): Journey? {
        val sorted = trips.filter { minutes(it.start) != null && minutes(it.end) != null }.sortedBy { it.start }
        if (sorted.isEmpty()) return null
        val group = ArrayList<PhoneTrip>()
        group += sorted.last()
        for (i in sorted.size - 2 downTo 0) {
            val gap = minutes(group.first().start)!! - minutes(sorted[i].end)!!
            if (gap in 0..GAP_MIN.toLong()) group.add(0, sorted[i]) else break
        }
        val km = group.sumOf { it.km.toDouble() }.toFloat()
        if (km < MIN_KM) return null
        val rests = (1 until group.size).map { i -> group[i - 1].end.drop(11).take(5) to (minutes(group[i].start)!! - minutes(group[i - 1].end)!!).toInt() }
        val withFuel = group.filter { it.liters != null }
        return Journey(
            group, km, (minutes(group.last().end)!! - minutes(group.first().start)!!).toInt(), group.sumOf { it.minutes }, rests,
            if (withFuel.isEmpty()) null else withFuel.sumOf { it.liters!!.toDouble() }.toFloat(),
            TripsView.eco(group), group.mapNotNull { it.maxCoolantC }.maxOrNull(),
        )
    }
}

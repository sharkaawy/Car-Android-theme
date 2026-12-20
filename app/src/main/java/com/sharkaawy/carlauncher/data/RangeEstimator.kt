package com.sharkaawy.carlauncher.data

import kotlin.math.abs
import kotlin.math.roundToInt

/** How a stretch of driving is classed by its average speed: town, mixed, or open road. */
enum class DriveMode { City, Mixed, Highway }

/**
 * The fuel range as shown: [km] to empty (rounded to 10), [toReserveKm] until only the reserve is left, the consumption it used,
 * the driving it was matched to ([mode], null = in general), and whether there is enough history to trust it ([confident]).
 */
data class RangeEstimate(val km: Int, val toReserveKm: Int, val l100: Float, val mode: DriveMode?, val confident: Boolean)

/**
 * A smarter range: the consumption blends the fuel log (litres really put in), the last ~300 km of trips (how the car is driven lately)
 * or, better, the trips driven like this one (town / mixed / open road), and the trip under way once it is long enough to mean something.
 */
object RangeEstimator {
    const val RECENT_KM = 300f
    private const val MIN_TRIP_KM = 3f
    private const val MODE_MIN_KM = 40f

    fun mode(avgSpeedKmh: Float): DriveMode = when {
        avgSpeedKmh < 45f -> DriveMode.City
        avgSpeedKmh >= 75f -> DriveMode.Highway
        else -> DriveMode.Mixed
    }

    /** Distance-weighted L/100 km of [trips] (newest first), up to [maxKm]; with the km it covers. Null without usable trips. */
    fun weighted(trips: List<Trip>, tankLiters: Int, maxKm: Float = Float.MAX_VALUE): Pair<Float, Float>? {
        var km = 0f; var liters = 0f
        for (t in trips.sortedByDescending { it.startMs }) {
            if (km >= maxKm) break
            val l = t.avgConsumptionL100(tankLiters) ?: continue
            if (t.distanceKm < MIN_TRIP_KM || l !in 2f..40f) continue
            km += t.distanceKm; liters += l * t.distanceKm / 100f
        }
        return if (km > 0f) liters / km * 100f to km else null
    }

    /** L/100 km per kind of driving, learnt from the trips; a kind counts once it has [MODE_MIN_KM] km behind it. */
    fun byMode(trips: List<Trip>, tankLiters: Int): Map<DriveMode, Pair<Float, Float>> =
        trips.filter { it.movingSeconds > 0 }.groupBy { mode(it.avgSpeed) }
            .mapNotNull { (m, list) -> weighted(list.take(40), tankLiters)?.takeIf { it.second >= MODE_MIN_KM }?.let { m to it } }.toMap()

    /**
     * The consumption to plan with. [logL100] the fuel log's average, [recent] the last trips, [context] the trips driven like now,
     * [live] the trip under way (L/100, km). The longer a source's distance, the more it counts.
     */
    fun blend(logL100: Float?, recent: Pair<Float, Float>?, context: Pair<Float, Float>?, live: Pair<Float, Float>?): Float? {
        val ctx = context ?: recent
        val long = logL100 ?: recent?.first ?: ctx?.first ?: live?.first ?: return null
        val wCtx = if (ctx == null) 0f else (ctx.second / 150f).coerceIn(0f, 1f) * if (logL100 == null) 1f else 0.6f
        val base = long * (1 - wCtx) + (ctx?.first ?: long) * wCtx
        val wLive = if (live == null || live.second < 2f) 0f else (live.second / (live.second + 50f)).coerceAtMost(0.6f)
        return base * (1 - wLive) + (live?.first ?: base) * wLive
    }

    fun estimate(
        fuelPct: Float?, tankLiters: Int, reserveLiters: Int, logL100: Float?, trips: List<Trip>, liveTrip: Trip?,
    ): RangeEstimate? {
        if (fuelPct == null || tankLiters <= 0) return null
        val recent = weighted(trips, tankLiters, RECENT_KM)
        val liveL = liveTrip?.let { t -> t.avgConsumptionL100(tankLiters)?.takeIf { it in 2f..40f }?.let { it to t.distanceKm } }
        val liveMode = liveTrip?.takeIf { it.distanceKm >= MIN_TRIP_KM && it.movingSeconds >= 120 }?.let { mode(it.avgSpeed) }
        val ctx = liveMode?.let { byMode(trips, tankLiters)[it] }
        val l100 = blend(logL100, recent, ctx, liveL) ?: return null
        if (l100 <= 0f) return null
        val liters = fuelPct.coerceIn(0f, 100f) / 100f * tankLiters
        val km = liters / l100 * 100f
        val toReserve = ((liters - reserveLiters).coerceAtLeast(0f)) / l100 * 100f
        return RangeEstimate(round10(km), round10(toReserve), l100, if (ctx != null) liveMode else null, logL100 != null || (recent?.second ?: 0f) >= 150f)
    }

    fun round10(km: Float): Int = ((km / 10f).roundToInt() * 10).coerceAtLeast(0)
}

/** Keeps the shown range from flickering: it moves at most every [holdMs], unless it jumps a lot (a refuel). */
class RangeHold(private val holdMs: Long = 120_000L) {
    private var shown: RangeEstimate? = null
    private var at = 0L
    /** The next estimate is shown at once (after the level was corrected by hand). */
    fun reset() { shown = null }
    fun update(e: RangeEstimate?, now: Long): RangeEstimate? {
        val s = shown
        if (e == null) { shown = null; return null }
        if (s == null || now - at >= holdMs || abs(e.km - s.km) >= maxOf(50, s.km / 4) || e.confident != s.confident) { shown = e; at = now }
        return shown
    }
}

/** A refuel seen on the fuel gauge: the level before and after (percent). */
data class Refuel(val ms: Long, val beforePct: Float, val afterPct: Float)

/**
 * The float's reading, calmed down: the median of the last minute, so bumps, bends and slopes do not move it. A rise of 10 points or more
 * held for three readings while (almost) standing still is a refuel: it is reported and the reading starts afresh from the new level.
 */
class FuelSmoother(private val windowMs: Long = 60_000L, last: Float? = null) {
    private val samples = ArrayDeque<Pair<Long, Float>>()
    private var jumps = 0
    /** Starts from the last level kept from before the screen was off, so a fill-up made with the ignition off is still seen. */
    var value: Float? = last; private set

    /** Adds a reading; returns a [Refuel] when one was just detected. */
    fun add(ms: Long, pct: Float, speedKmh: Float?): Refuel? {
        val cur = value
        if (cur != null && pct - cur >= 10f && (speedKmh ?: 0f) < 5f) {
            if (++jumps >= 3) {
                jumps = 0; samples.clear(); samples.addLast(ms to pct); value = pct
                return Refuel(ms, cur, pct)
            }
            return null
        }
        jumps = 0
        samples.addLast(ms to pct)
        while (samples.isNotEmpty() && ms - samples.first().first > windowMs) samples.removeFirst()
        val sorted = samples.map { it.second }.sorted()
        value = sorted[sorted.size / 2]
        return null
    }
}

/**
 * The tank's real size, learnt from fill-ups: litres put in ÷ the share of the tank they filled (the level before and after, seen on the gauge
 * within three hours of the entry). Needs two fill-ups of at least 20 points that agree with a sensible tank (25–150 L); the median wins.
 */
object TankCalibration {
    private const val MATCH_MS = 3 * 3_600_000L

    fun samples(refuels: List<Refuel>, entries: List<FuelEntry>): List<Float> = entries.mapNotNull { e ->
        val r = refuels.filter { abs(it.ms - e.dateMs) <= MATCH_MS && it.afterPct - it.beforePct >= 20f }.minByOrNull { abs(it.ms - e.dateMs) } ?: return@mapNotNull null
        (e.liters / ((r.afterPct - r.beforePct) / 100f)).takeIf { it in 25f..150f }
    }

    fun tankLiters(refuels: List<Refuel>, entries: List<FuelEntry>): Int? {
        val s = samples(refuels, entries).sorted()
        if (s.size < 2) return null
        return s[s.size / 2].roundToInt()
    }
}

/** The refuels kept in the settings as JSON (the last dozen). */
object RefuelLog {
    fun encode(list: List<Refuel>): String = org.json.JSONArray().also { a ->
        list.forEach { a.put(org.json.JSONObject().put("t", it.ms).put("b", it.beforePct.toDouble()).put("a", it.afterPct.toDouble())) }
    }.toString()

    fun parse(text: String?): List<Refuel> = runCatching {
        val a = org.json.JSONArray(text ?: return emptyList())
        (0 until a.length()).map { i -> a.getJSONObject(i).let { Refuel(it.getLong("t"), it.getDouble("b").toFloat(), it.getDouble("a").toFloat()) } }
    }.getOrDefault(emptyList())
}

/**
 * Some cars answer the fuel-level request with the same number all the time (often 100 %). The reading is watched from an odometer
 * reading on: if it has not moved by a point over [STUCK_KM] km of driving, the sensor is not to be trusted.
 */
data class FuelSensorWatch(val startOdo: Double = -1.0, val minPct: Float = 101f, val maxPct: Float = -1f) {
    fun add(pct: Float, odo: Double): FuelSensorWatch =
        if (startOdo < 0) FuelSensorWatch(odo, pct, pct) else copy(minPct = minOf(minPct, pct), maxPct = maxOf(maxPct, pct))

    /** True = stuck; false = it moves (trusted for good); null = not enough driving yet to tell. */
    fun stuck(odo: Double): Boolean? = when {
        startOdo < 0 -> null
        maxPct - minPct >= 3f -> false
        odo - startOdo >= STUCK_KM -> true
        // Pinned at a full tank for 40 km is already a stuck reading (a real full tank shows a drop by then).
        minPct >= 99.5f && odo - startOdo >= 40.0 -> true
        else -> null
    }

    fun encode(): String = "$startOdo|$minPct|$maxPct"

    companion object {
        const val STUCK_KM = 80.0
        fun parse(s: String?): FuelSensorWatch = runCatching {
            val p = s!!.split('|'); FuelSensorWatch(p[0].toDouble(), p[1].toFloat(), p[2].toFloat())
        }.getOrDefault(FuelSensorWatch())
    }
}

/** The fuel in the tank as the driver set it by hand ([liters] at [ms]), e.g. from what the car's own display says. */
data class FuelAnchor(val ms: Long, val liters: Float) {
    fun encode() = "$ms|$liters"
    companion object {
        fun parse(s: String?): FuelAnchor? = runCatching { val p = s!!.split('|'); FuelAnchor(p[0].toLong(), p[1].toFloat()) }.getOrNull()
    }
}

/**
 * The fuel level worked out without the car's sensor: from the last full fill-up (a full tank), plus the part fill-ups since,
 * minus what the trips since then burnt (measured fuel flow when the car gives it, otherwise their distance at [l100]).
 * Null without a full fill-up in the log.
 */
object VirtualTank {
    fun percent(entries: List<FuelEntry>, tankLiters: Int, trips: List<Trip>, live: Trip?, l100: Float?, anchor: FuelAnchor? = null): Float? {
        if (tankLiters <= 0) return null
        // The starting point: the last full fill-up (a full tank) or the level the driver set by hand, whichever is later.
        val lastFull = entries.filter { it.full }.maxByOrNull { it.dateMs }
        val full = when {
            anchor != null && (lastFull == null || anchor.ms >= lastFull.dateMs) -> FuelEntry(-1, anchor.ms, 0.0, anchor.liters, null, true)
            lastFull != null -> lastFull.copy(liters = tankLiters.toFloat())
            else -> return null
        }
        fun burnt(t: Trip): Float = when {
            t.usedLiters > 0f -> t.usedLiters
            l100 != null -> t.distanceKm * l100 / 100f
            else -> 0f
        }
        // In the order they happened, so a part fill-up tops up what was already burnt (and never more than the tank holds).
        val events = entries.filter { !it.full && it.dateMs > full.dateMs }.map { it.dateMs to it.liters } +
            (trips.filter { it.id != live?.id } + listOfNotNull(live)).filter { it.startMs >= full.dateMs }.map { it.startMs to -burnt(it) }
        var liters = full.liters.coerceIn(0f, tankLiters.toFloat())
        events.sortedBy { it.first }.forEach { (_, d) -> liters = (liters + d).coerceIn(0f, tankLiters.toFloat()) }
        return (liters / tankLiters * 100f).coerceIn(0f, 100f)
    }
}

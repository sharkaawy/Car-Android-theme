package com.sharkaawy.carlauncher.shared

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * Works out the gear in use from the engine speed and the car's speed alone (the gearbox computer is not asked):
 * in each gear the engine turns a fixed number of times per km/h, so steady driving piles up around one ratio per gear.
 * It learns those ratios from the driving (kept with [save]/[load]) and names the gear whose ratio is nearest.
 */
class GearEstimator {
    private val bins = IntArray(BINS)

    /** One reading while driving: kept only when moving steadily enough to say something about the gear. */
    fun add(rpm: Float, kmh: Float) {
        if (kmh < MIN_KMH || rpm < MIN_RPM) return
        val b = bin(rpm / kmh) ?: return
        bins[b]++
        // keep the counts bounded: old driving weighs less than new
        if (bins[b] > CAP) for (i in bins.indices) bins[i] /= 2
    }

    /** How many forward gears the gearbox has (6 by default); gears not learnt yet are placed by the usual spacing. */
    var gears: Int = 6

    /** The learnt ratios (engine turns per minute for each km/h), first gear first; empty until enough driving. */
    fun ratios(): List<Float> {
        val total = bins.sum()
        if (total < MIN_SAMPLES) return emptyList()
        val smooth = IntArray(BINS) { i -> (-2..2).sumOf { bins.getOrElse(i + it) { 0 } } }
        val floor = maxOf(MIN_PEAK, total / 40)
        val peaks = (2 until BINS - 2).filter { i -> smooth[i] >= floor && (-3..3).all { it == 0 || smooth[i] >= smooth.getOrElse(i + it) { 0 } } }
            .sortedByDescending { smooth[it] }
        val kept = mutableListOf<Int>()
        for (p in peaks) if (kept.all { abs(it - p) >= MIN_GAP_BINS }) kept += p
        return kept.take(minOf(MAX_GEARS, gears)).map { ratioOf(it) }.sortedDescending()
    }

    /**
     * Every gear's ratio, first gear first, with whether it was learnt (true) or placed from the ones learnt (false).
     * First gear is often missed (the torque converter slips and it is left quickly), so the learnt ones are lined up
     * against the usual step between gears to find which gears they are.
     */
    fun table(): List<Pair<Float, Boolean>> {
        val rs = ratios()
        if (rs.size < 3) return emptyList()
        val n = gears.coerceAtLeast(rs.size)
        val steps = stepsFor(n)
        val missing = n - rs.size
        val k = if (missing == 0) 0 else (0..missing).minByOrNull { off ->
            (0 until rs.size - 1).sumOf { i -> abs(ln(rs[i] / rs[i + 1]) - ln(steps[off + i])) } + TOP_MISSING_COST * (missing - off)
        } ?: missing
        val out = arrayOfNulls<Pair<Float, Boolean>>(n)
        rs.forEachIndexed { i, r -> out[k + i] = r to true }
        for (g in k - 1 downTo 0) out[g] = (out[g + 1]!!.first * steps[g]).toFloat() to false
        for (g in k + rs.size until n) out[g] = (out[g - 1]!!.first / steps[g - 1]).toFloat() to false
        return out.map { it!! }
    }

    /** The gear (1 = first) for this moment, or null when not sure (standing, shifting, slipping, or still learning). */
    fun gear(rpm: Float?, kmh: Float?): Int? {
        if (rpm == null || kmh == null || kmh < 5f || rpm < MIN_RPM) return null
        val t = table()
        if (t.isEmpty()) return null
        val r = rpm / kmh
        val i = t.indices.minByOrNull { abs(ln(t[it].first / r)) } ?: return null
        val d = ln(r / t[i].first)   // above 0: the engine turns faster than the gear alone would (converter slip)
        val above = when { i == 0 -> FIRST_SLIP; !t[i].second -> PLACED_TOLERANCE; else -> TOLERANCE }
        val ok = d in -TOLERANCE..above
        return if (ok) i + 1 else null
    }

    /** The step from each gear to the next: a common 6-speed automatic's spacing, or an even spacing for other counts. */
    private fun stepsFor(n: Int): List<Double> =
        if (n == 6) listOf(1.64, 1.54, 1.33, 1.39, 1.30) else List(n - 1) { 1.0 + 0.6 * (n - 1 - it) / (n - 1) }

    fun save(): String = bins.joinToString(",")
    fun load(s: String?) {
        val parts = s?.split(',') ?: return
        if (parts.size != BINS) return
        parts.forEachIndexed { i, p -> bins[i] = p.toIntOrNull()?.coerceAtLeast(0) ?: 0 }
    }

    private fun bin(r: Float): Int? {
        if (r < LO || r > HI) return null
        return ((ln(r / LO)) / STEP).toInt().coerceIn(0, BINS - 1)
    }
    private fun ratioOf(b: Int) = (LO * exp((b + 0.5) * STEP)).toFloat()

    companion object {
        private const val LO = 10f            // rpm per km/h: tall top gear
        private const val HI = 400f           // short first gear
        private const val STEP = 0.015        // 1.5 % wide bins
        private val BINS = (ln(HI / LO.toDouble()) / STEP).toInt() + 1
        private const val MIN_KMH = 12f
        private const val MIN_RPM = 700f
        private const val CAP = 5000
        private const val MIN_SAMPLES = 300
        private const val MIN_PEAK = 25
        private const val MIN_GAP_BINS = 10   // gears at least ~15 % apart
        private const val MAX_GEARS = 8
        private const val TOLERANCE = 0.06    // within 6 % of a learnt ratio
        private const val PLACED_TOLERANCE = 0.18 // a placed (not learnt) gear: allow for the converter slipping
        private const val FIRST_SLIP = 0.35       // first gear pulling away: the converter slips the most
        private const val TOP_MISSING_COST = 0.05 // per top gear left unlearnt, when lining up
    }
}

/**
 * One gear for every place that shows it. The gearbox computer's gear is the truth but is read only every few seconds; the
 * worked-out gear follows a shift at once. So the worked-out one is shown only while it disagrees for a short moment (a shift the
 * computer has not been asked about yet); if it still disagrees after [graceMs], the computer has been read since and wins.
 */
class GearChooser(private val graceMs: Long = 4_000) {
    private var disagreeSince = 0L
    private var disagreeWith: Int? = null

    fun choose(worked: Int?, computer: Int?, nowMs: Long): Int? {
        if (computer == null) { disagreeSince = 0; disagreeWith = null; return worked }
        if (worked == null || worked == computer) { disagreeSince = 0; disagreeWith = null; return computer }
        if (worked != disagreeWith) { disagreeWith = worked; disagreeSince = nowMs }
        return if (nowMs - disagreeSince < graceMs) worked else computer
    }
}

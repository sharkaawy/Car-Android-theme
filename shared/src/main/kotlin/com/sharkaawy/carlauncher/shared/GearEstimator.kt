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
        return kept.take(MAX_GEARS).map { ratioOf(it) }.sortedDescending()
    }

    /** The gear (1 = first) for this moment, or null when not sure (standing, shifting, slipping, or still learning). */
    fun gear(rpm: Float?, kmh: Float?): Int? {
        if (rpm == null || kmh == null || kmh < 5f || rpm < MIN_RPM) return null
        val rs = ratios()
        if (rs.size < 3) return null
        val r = rpm / kmh
        val i = rs.indices.minByOrNull { abs(ln(rs[it] / r)) } ?: return null
        return if (abs(ln(rs[i] / r)) <= TOLERANCE) i + 1 else null
    }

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
    }
}

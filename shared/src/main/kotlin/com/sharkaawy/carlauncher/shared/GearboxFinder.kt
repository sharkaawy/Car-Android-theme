package com.sharkaawy.carlauncher.shared

import kotlin.math.abs
import kotlin.math.sqrt

/** Reassembles the data of one module's answer as the adapter prints it with headers on and no spaces ("7E9101E61A0FFFF0000 7E9210A00..."). */
object IsoTp {
    fun payload(raw: String, rxId: String): IntArray? {
        val frames = raw.uppercase().split(' ', '\r', '\n').map { it.trim() }.filter { it.startsWith(rxId.uppercase()) && it.length >= rxId.length + 2 }
        if (frames.isEmpty()) return null
        val out = ArrayList<Int>()
        var need = -1
        for (f in frames) {
            val b = f.substring(rxId.length).chunked(2).mapNotNull { if (it.length == 2) it.toIntOrNull(16) else null }
            if (b.isEmpty()) continue
            when (b[0] shr 4) {
                0 -> return b.drop(1).take(b[0] and 0x0F).toIntArray()           // single frame
                1 -> { need = ((b[0] and 0x0F) shl 8) or (b.getOrElse(1) { 0 }); out.clear(); out += b.drop(2) }
                2 -> if (need >= 0) out += b.drop(1)
            }
        }
        return if (need > 0) out.take(need).toIntArray() else null
    }
}

/** One moment of a gearbox recording: the gearbox computer's blocks with what the car said at the same time. */
data class GearboxSample(
    val ms: Long,
    val rpm: Float?, val kmh: Float?, val coolant: Float?, val gear: Int?,
    /** The block's data after the "61 xx" answer header, by block id. */
    val blocks: Map<String, IntArray>,
)

/**
 * Looks through a recording for the bytes that follow what is known (engine speed, road speed, the worked-out gear, the engine
 * warming up), to find where the gearbox computer keeps its readings. Each finding names the block, the byte(s) and how well it follows.
 */
object GearboxFinder {
    data class Finding(val what: String, val where: String, val score: Float, val sample: String)

    private class Series(val where: String, val values: DoubleArray)

    private fun series(samples: List<GearboxSample>): List<Series> {
        val ids = samples.flatMap { it.blocks.keys }.distinct().sorted()
        val out = ArrayList<Series>()
        for (id in ids) {
            val len = samples.mapNotNull { it.blocks[id]?.size }.minOrNull() ?: continue
            for (i in 0 until len) {
                out += Series("$id[$i]", DoubleArray(samples.size) { k -> samples[k].blocks[id]?.getOrNull(i)?.toDouble() ?: Double.NaN })
                if (i + 1 < len) out += Series("$id[$i..${i + 1}]", DoubleArray(samples.size) { k ->
                    val b = samples[k].blocks[id]; if (b == null || i + 1 >= b.size) Double.NaN else (b[i] * 256 + b[i + 1]).toDouble()
                })
            }
        }
        return out
    }

    private fun corr(a: DoubleArray, b: DoubleArray): Double {
        val idx = a.indices.filter { !a[it].isNaN() && !b[it].isNaN() }
        if (idx.size < 8) return 0.0
        val ma = idx.sumOf { a[it] } / idx.size; val mb = idx.sumOf { b[it] } / idx.size
        var sab = 0.0; var saa = 0.0; var sbb = 0.0
        for (i in idx) { val x = a[i] - ma; val y = b[i] - mb; sab += x * y; saa += x * x; sbb += y * y }
        return if (saa <= 0 || sbb <= 0) 0.0 else sab / sqrt(saa * sbb)
    }

    /** How well [s] names [gear]: each gear has its own value, and that value means that gear (1.0 = always). */
    private fun gearMatch(s: DoubleArray, gear: List<Int?>): Double {
        val pairs = s.indices.mapNotNull { i -> gear[i]?.let { g -> if (s[i].isNaN()) null else s[i] to g } }
        if (pairs.size < 20 || pairs.map { it.second }.distinct().size < 3) return 0.0
        val byValue = pairs.groupBy { it.first }
        val agree = byValue.values.sumOf { l -> l.groupingBy { it.second }.eachCount().values.max() }
        val values = byValue.size
        val gears = pairs.map { it.second }.distinct().size
        if (values < gears || values > gears * 2) return 0.0
        return agree.toDouble() / pairs.size
    }

    fun find(samples: List<GearboxSample>, top: Int = 3): List<Finding> {
        if (samples.size < 10) return emptyList()
        val all = series(samples).filter { s -> s.values.filter { !it.isNaN() }.distinct().size >= 3 }
        val out = ArrayList<Finding>()
        fun pick(what: String, score: (Series) -> Double) {
            all.map { it to score(it) }.filter { it.second >= 0.8 }.sortedByDescending { it.second }.take(top).forEach { (s, sc) ->
                val vals = s.values.filter { !it.isNaN() }
                out += Finding(what, s.where, sc.toFloat(), "${vals.min().toInt()}..${vals.max().toInt()}")
            }
        }
        val rpm = DoubleArray(samples.size) { samples[it].rpm?.toDouble() ?: Double.NaN }
        val kmh = DoubleArray(samples.size) { samples[it].kmh?.toDouble() ?: Double.NaN }
        val cool = DoubleArray(samples.size) { samples[it].coolant?.toDouble() ?: Double.NaN }
        val t = DoubleArray(samples.size) { (samples[it].ms - samples[0].ms).toDouble() }
        val gear = samples.map { it.gear }
        pick("gear") { gearMatch(it.values, gear) }
        pick("engine/input speed") { corr(it.values, rpm) }
        pick("output/road speed") { corr(it.values, kmh) }
        // the fluid warms slowly: follows the time and the coolant, and moves little from one reading to the next
        pick("fluid temperature?") { s ->
            val v = s.values.filter { !it.isNaN() }
            val jumpy = v.zipWithNext().count { (a, b) -> abs(a - b) > 3 } > v.size / 10
            if (jumpy || v.max() - v.min() < 3) 0.0 else (corr(s.values, t) + corr(s.values, cool)) / 2
        }
        return out
    }
}

/**
 * The gearbox computer's main live block (Hyundai/Kia 6-speed automatic, module 7E1, block 21 A0), as worked out from a drive
 * recording: the gear ratios fall out exactly (turbine ÷ output = 4.65, 2.83, 1.84, 1.39, 1.00, 0.77) and the fluid warms from
 * the coolant's start value. [data] is the block after the "61 A0" answer header.
 */
data class GearboxLive(
    /** Fluid temperature, °C. */
    val fluidC: Float,
    /** Gear in use, 1..6 (null when the computer gives none, e.g. park or neutral). */
    val gear: Int?,
    /** The torque converter is locked (engine and gearbox turn together). */
    val lockedUp: Boolean,
    val engineRpm: Float? = null,
    val turbineRpm: Float? = null,
    val outputRpm: Float? = null,
) {
    companion object {
        /** From a car profile's figures ("atf", "gear", "lock", "eng_rpm" …); null without the fluid temperature. */
        fun fromFields(m: Map<String, Float>): GearboxLive? = m["atf"]?.let { GearboxLive(it, m["gear"]?.toInt(), (m["lock"] ?: 0f) > 0f, m["eng_rpm"], m["turb_rpm"], m["out_rpm"]) }

        fun parse(data: IntArray): GearboxLive? {
            if (data.size < 23 || data[0] != 0xFF) return null
            fun w(i: Int) = (data[i] * 256 + data[i + 1]) / 4f
            return GearboxLive(
                fluidC = data[13] - 40f,
                gear = data[21].takeIf { it in 1..8 },
                lockedUp = data[22] and 0x10 != 0,
                engineRpm = w(4), turbineRpm = w(9), outputRpm = w(11),
            )
        }
    }
}

/**
 * The engine computer's own block 21 01 (data after "61 01"): engine oil temperature, for cars that do not give it as a standard
 * reading. Found from two drive recordings: byte 34 rises behind the coolant from a cold start and passes it on the highway,
 * with the same scale as the coolant copy in byte 25 (x × 0.75 − 48). Another car may lay the block out differently, so the
 * value is trusted only when that coolant copy agrees with the standard coolant reading [coolantC].
 */
object EngineBlock {
    fun oilC(data: IntArray, coolantC: Float?): Float? {
        if (data.size < 36 || coolantC == null) return null
        fun c(i: Int) = data[i] * 0.75f - 48f
        if (kotlin.math.abs(c(25) - coolantC) > 4f) return null
        return c(34).takeIf { it in -30f..170f }
    }
}

/** The standard ("mode 01") readings a computer says it has, from its answers to 0100, 0120, 0140… (data after "41 xx"). */
object PidSupport {
    fun supported(bitmaps: Map<Int, IntArray>): List<Int> {
        val out = ArrayList<Int>()
        var base = 0
        while (true) {
            val b = bitmaps[base] ?: break
            if (b.size < 4) break
            for (i in 0 until 32) if (b[i / 8] and (0x80 shr (i % 8)) != 0) out += base + i + 1
            if (base + 0x20 !in out) break
            base += 0x20
        }
        return out
    }
    /** The ones worth reading over and over: not the "which do you have" lists nor the ones that never change while driving. */
    fun live(supported: List<Int>) = supported.filter { it % 0x20 != 0 && it !in setOf(0x01, 0x13, 0x1C, 0x1D, 0x41, 0x4F, 0x50, 0x51) }
}

/** Matching every changing byte of the computers' own blocks against the standard readings recorded at the same time. */
object BlockMatcher {
    data class Match(val where: String, val pid: String, val r: Float, val range: String)

    private fun corr(a: DoubleArray, b: DoubleArray): Double {
        val idx = a.indices.filter { !a[it].isNaN() && !b[it].isNaN() }
        if (idx.size < 8) return 0.0
        val ma = idx.sumOf { a[it] } / idx.size; val mb = idx.sumOf { b[it] } / idx.size
        var sab = 0.0; var saa = 0.0; var sbb = 0.0
        for (i in idx) { val x = a[i] - ma; val y = b[i] - mb; sab += x * y; saa += x * x; sbb += y * y }
        return if (saa <= 0 || sbb <= 0) 0.0 else sab / sqrt(saa * sbb)
    }

    private fun columns(samples: List<GearboxSample>, keep: (String) -> Boolean): List<Pair<String, DoubleArray>> {
        val ids = samples.flatMap { it.blocks.keys }.distinct().filter(keep).sorted()
        val out = ArrayList<Pair<String, DoubleArray>>()
        for (id in ids) {
            val len = samples.mapNotNull { it.blocks[id]?.size }.maxOrNull() ?: continue
            for (i in 0 until len) {
                out += "$id[$i]" to DoubleArray(samples.size) { k -> samples[k].blocks[id]?.getOrNull(i)?.toDouble() ?: Double.NaN }
                if (i + 1 < len) out += "$id[$i..${i + 1}]" to DoubleArray(samples.size) { k ->
                    val b = samples[k].blocks[id]; if (b == null || i + 1 >= b.size) Double.NaN else (b[i] * 256 + b[i + 1]).toDouble()
                }
            }
        }
        return out.filter { (_, v) -> v.filter { !it.isNaN() }.distinct().size >= 4 }
    }

    /** For each changing byte (or byte pair) of the "E…" and "G…" blocks: the standard reading ("P…") it follows best, if any. */
    fun match(samples: List<GearboxSample>, minR: Double = 0.95): Pair<List<Match>, List<String>> {
        val known = columns(samples) { it.startsWith("P") }
        val targets = columns(samples) { !it.startsWith("P") }
        val found = ArrayList<Match>(); val unknown = ArrayList<String>()
        for ((where, v) in targets) {
            val best = known.map { it.first to corr(v, it.second) }.maxByOrNull { abs(it.second) }
            val vals = v.filter { !it.isNaN() }
            val range = "${vals.min().toInt()}..${vals.max().toInt()}"
            if (best != null && abs(best.second) >= minR) found += Match(where, best.first, best.second.toFloat(), range)
            else if (!where.contains("..")) unknown += "$where $range"
        }
        return found to unknown
    }
}

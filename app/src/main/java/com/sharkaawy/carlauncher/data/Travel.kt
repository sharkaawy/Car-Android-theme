package com.sharkaawy.carlauncher.data

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * The prayer-time conventions in use: the sun's angle below the horizon for Fajr and for Isha, or Isha a fixed time after Maghrib.
 * The stored setting is the [ordinal]: new ones go at the end.
 */
enum class PrayerMethod(val fajr: Double, val isha: Double, val ishaMinutes: Int = 0, val hanafi: Boolean = false) {
    MWL(18.0, 17.0),
    UMM_AL_QURA(18.5, 0.0, 90),
    EGYPT(19.5, 17.5),
    KARACHI(18.0, 18.0, hanafi = true),
    ISNA(15.0, 15.0),
    GULF(19.5, 0.0, 90),
    KUWAIT(18.0, 17.5),
    QATAR(18.0, 0.0, 90),
    DUBAI(18.2, 18.2),
    OMAN(18.0, 18.0),
    JORDAN(18.0, 18.0),
    TURKEY(18.0, 17.0);

    companion object {
        /**
         * The convention of the country the car is in: roughly from where it is (rectangles, checked small countries first), else from the
         * unit's language region, else the Muslim World League's. The owner can always pick another.
         */
        /** The convention of a Gulf country the car is in (see [com.sharkaawy.carlauncher.shared.Gcc]). */
        fun forGcc(c: com.sharkaawy.carlauncher.shared.GccCountry): PrayerMethod = when (c) {
            com.sharkaawy.carlauncher.shared.GccCountry.OM -> OMAN
            com.sharkaawy.carlauncher.shared.GccCountry.AE -> DUBAI
            com.sharkaawy.carlauncher.shared.GccCountry.SA -> UMM_AL_QURA
            com.sharkaawy.carlauncher.shared.GccCountry.QA -> QATAR
            com.sharkaawy.carlauncher.shared.GccCountry.BH -> GULF
            com.sharkaawy.carlauncher.shared.GccCountry.KW -> KUWAIT
        }

        fun forPlace(lat: Double?, lon: Double?, country: String?): PrayerMethod {
            if (lat != null && lon != null) {
                fun box(a: Double, b: Double, c: Double, d: Double) = lat in a..b && lon in c..d
                when {
                    box(24.4, 26.2, 50.7, 51.7) -> return QATAR
                    box(25.5, 26.4, 50.3, 50.85) -> return GULF
                    box(28.5, 30.1, 46.5, 48.5) -> return KUWAIT
                    box(22.6, 26.1, 51.5, 56.0) -> return DUBAI
                    box(16.6, 26.5, 51.9, 59.9) -> return OMAN
                    box(29.2, 33.4, 34.9, 39.3) -> return JORDAN
                    box(16.0, 32.2, 34.5, 55.7) -> return UMM_AL_QURA
                    box(22.0, 31.7, 24.7, 36.9) -> return EGYPT
                }
            }
            return when (country?.uppercase()) {
                "OM" -> OMAN; "SA" -> UMM_AL_QURA; "AE" -> DUBAI; "KW" -> KUWAIT; "QA" -> QATAR; "BH" -> GULF
                "EG" -> EGYPT; "JO" -> JORDAN; "TR" -> TURKEY; "PK", "IN", "BD" -> KARACHI; "US", "CA" -> ISNA
                else -> MWL
            }
        }
    }
}

/**
 * The five prayers of a day (plus sunrise), in minutes after local midnight, worked out on the unit from where the car is:
 * no internet needed. The usual astronomical formulas (sun declination and equation of time), one refinement pass.
 */
object PrayerTimes {
    const val FAJR = 0
    const val SUNRISE = 1
    const val DHUHR = 2
    const val ASR = 3
    const val MAGHRIB = 4
    const val ISHA = 5
    /** The five that are prayed (sunrise is not). */
    val PRAYERS = listOf(FAJR, DHUHR, ASR, MAGHRIB, ISHA)

    private fun rad(d: Double) = d * Math.PI / 180.0
    private fun deg(r: Double) = r * 180.0 / Math.PI
    private fun fix(a: Double, b: Double) = (a - b * floor(a / b)).let { if (it < 0) it + b else it }

    private fun julian(y: Int, m: Int, d: Int): Double {
        var yy = y; var mm = m
        if (mm <= 2) { yy -= 1; mm += 12 }
        val a = floor(yy / 100.0); val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (yy + 4716)) + floor(30.6001 * (mm + 1)) + d + b - 1524.5
    }

    /** (declination in degrees, equation of time in hours) for a Julian day. */
    private fun sun(jd: Double): Pair<Double, Double> {
        val dd = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * dd, 360.0)
        val q = fix(280.459 + 0.98564736 * dd, 360.0)
        val l = fix(q + 1.915 * sin(rad(g)) + 0.020 * sin(rad(2 * g)), 360.0)
        val e = 23.439 - 0.00000036 * dd
        val ra = fix(deg(atan2(cos(rad(e)) * sin(rad(l)), cos(rad(l)))) / 15.0, 24.0)
        val eqt = q / 15.0 - ra
        val decl = deg(asin(sin(rad(e)) * sin(rad(l))))
        return decl to eqt
    }

    /**
     * Minutes after local midnight for each of [FAJR]..[ISHA] on that day; null for a time that does not happen (far north in summer).
     * [tzHours] is the local offset from UTC, e.g. 4.0 for Oman.
     */
    fun day(lat: Double, lon: Double, tzHours: Double, y: Int, m: Int, d: Int, method: PrayerMethod): List<Int?> {
        val jd = julian(y, m, d) - lon / (15.0 * 24.0)
        fun midDay(t: Double): Double = fix(12.0 - sun(jd + t).second, 24.0)
        fun angleTime(angle: Double, t: Double, before: Boolean): Double? {
            val decl = sun(jd + t).first
            val c = (-sin(rad(angle)) - sin(rad(decl)) * sin(rad(lat))) / (cos(rad(decl)) * cos(rad(lat)))
            if (c < -1.0 || c > 1.0) return null
            val tt = deg(acos(c)) / 15.0
            return midDay(t) + if (before) -tt else tt
        }
        fun asr(t: Double): Double? {
            val decl = sun(jd + t).first
            val factor = if (method.hanafi) 2.0 else 1.0
            val angle = -deg(atan(1.0 / (factor + tan(rad(abs(lat - decl))))))
            return angleTime(angle, t, false)
        }
        // A first guess at each time, then once more with the sun where it is at that time.
        var t = doubleArrayOf(5.0, 6.0, 12.0, 13.0, 18.0, 18.0, 18.0)
        val out = arrayOfNulls<Double>(7)
        repeat(2) {
            val g = t.map { it / 24.0 }
            out[0] = angleTime(method.fajr, g[0], true)
            out[1] = angleTime(0.833, g[1], true)
            out[2] = midDay(g[2])
            out[3] = asr(g[3])
            out[4] = angleTime(0.833, g[4], false)
            out[6] = if (method.ishaMinutes > 0) null else angleTime(method.isha, g[6], false)
            t = DoubleArray(7) { i -> out[i] ?: t[i] }
        }
        val sunset = out[4]
        val isha = if (method.ishaMinutes > 0) sunset?.plus(method.ishaMinutes / 60.0) else out[6]
        val hours = listOf(out[0], out[1], out[2], out[3], sunset, isha)
        return hours.map { h -> h?.let { Math.round(fix(it + tzHours - lon / 15.0, 24.0) * 60.0).toInt() % (24 * 60) } }
    }

    /** The next prayer from [nowMin] (minutes after midnight): (which, its minute). Null when today has none left. */
    fun next(times: List<Int?>, nowMin: Int): Pair<Int, Int>? =
        PRAYERS.mapNotNull { p -> times.getOrNull(p)?.let { p to it } }.firstOrNull { it.second >= nowMin }
}

/**
 * Hours of driving without a real break. A stop counts as a break after [REST_MS] standing still; a red light does not.
 * The reminder comes back after a snooze, or after the break the driver said they were taking.
 */
class RestTimer {
    var drivingSince: Long? = null
        private set
    private var stoppedSince: Long? = null
    private var quietUntil = 0L

    fun feed(now: Long, speedKmh: Float?) {
        val moving = speedKmh != null && speedKmh > MOVING_KMH
        if (moving) {
            stoppedSince = null
            if (drivingSince == null) drivingSince = now
        } else {
            val s = stoppedSince ?: now.also { stoppedSince = it }
            if (now - s >= REST_MS) drivingSince = null
        }
    }

    /** Minutes driven since the last real break (0 when not driving). */
    fun minutes(now: Long): Int = drivingSince?.let { ((now - it) / 60_000L).toInt() } ?: 0

    /** True when a break is due: [intervalMin] driven (0 = off), still moving, and not snoozed. */
    fun due(now: Long, intervalMin: Int): Boolean =
        intervalMin > 0 && drivingSince != null && stoppedSince == null && minutes(now) >= intervalMin && now >= quietUntil

    fun snooze(now: Long) { quietUntil = now + SNOOZE_MS }
    /** "I am taking a break": quiet long enough for the stop to count, after which the count starts again. */
    fun resting(now: Long) { quietUntil = now + REST_MS + 5 * 60_000L }

    companion object {
        const val MOVING_KMH = 5f
        const val REST_MS = 10 * 60_000L
        const val SNOOZE_MS = 20 * 60_000L
        val CHOICES = listOf(0, 90, 120, 180)
    }
}

/**
 * The engine getting slowly hotter: still under the warning limit, but up by [RISE_C] or more over the last quarter hour,
 * so the driver can ease off or stop before the real alert.
 */
class HeatTrend {
    private val samples = ArrayDeque<Pair<Long, Float>>()
    private var quietUntil = 0L

    fun feed(now: Long, coolantC: Float?) {
        if (coolantC != null) samples.addLast(now to coolantC)
        while (samples.isNotEmpty() && now - samples.first().first > KEEP_MS) samples.removeFirst()
    }

    /** (now °C, rise °C) when the rise is worth a word; null otherwise. [warnC] is the coolant warning limit. */
    fun rising(now: Long, warnC: Int): Pair<Float, Float>? {
        if (now < quietUntil || samples.size < 2) return null
        val (lastAt, last) = samples.last()
        if (now - lastAt > 60_000L) return null
        val window = samples.filter { lastAt - it.first <= WINDOW_MS }
        if (lastAt - window.first().first < MIN_SPAN_MS) return null
        val rise = last - window.minOf { it.second }
        return if (last >= warnC - BELOW_C && last < warnC && rise >= RISE_C) last to rise else null
    }

    fun snooze(now: Long) { quietUntil = now + 30 * 60_000L }

    companion object {
        const val KEEP_MS = 20 * 60_000L
        const val WINDOW_MS = 15 * 60_000L
        const val MIN_SPAN_MS = 10 * 60_000L
        const val RISE_C = 6f
        const val BELOW_C = 8
    }
}

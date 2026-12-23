package com.sharkaawy.carlauncher.shared

import java.util.Locale

/** Numbers in 0-9 even when the words are Arabic: the locale given to the screens, dates and formats. */
object LatinDigits {
    /**
     * [sdk]: the Android version. Before Android 9 the resource system does not understand the "-u-nu-latn" ending: the
     * screen then turns right to left but every word stays English. There Arabic as written in Libya is used instead, which
     * has the same words, months and direction and writes its numbers 0-9.
     */
    fun of(l: Locale, sdk: Int = 99): Locale = when {
        l.language != "ar" -> l
        sdk < 28 -> Locale("ar", "LY")
        else -> Locale.Builder().setLocale(l).setUnicodeLocaleKeyword("nu", "latn").build()
    }
}

/** The small figures of the phone's home page. */
object HomeFigures {
    /** "Good morning" from 4 to 11, "Good evening" after. */
    fun morning(hour: Int) = hour in 4..11

    /** A month so far as a running total per day (day 1 to [upTo]): what the small line under a figure draws. */
    fun running(perDay: List<Pair<Int, Float>>, upTo: Int): List<Float> {
        val byDay = FloatArray(upTo.coerceAtLeast(0) + 1)
        for ((d, v) in perDay) if (d in 1..upTo) byDay[d] += v
        var sum = 0f
        return (1..upTo).map { sum += byDay[it]; sum }
    }

    /** Litres per 100 km so far on each day (the days before the first fuel figure are left out). */
    fun runningL100(km: List<Pair<Int, Float>>, liters: List<Pair<Int, Float>>, upTo: Int): List<Float> {
        val k = running(km, upTo); val l = running(liters, upTo)
        return k.indices.mapNotNull { i -> if (k[i] >= 1f && l[i] > 0f) l[i] / k[i] * 100f else null }
    }

    /** Change against before, in whole percent; null when either is nothing (no arrow then). */
    fun changePct(now: Float, before: Float): Int? = if (before > 0f && now > 0f) Math.round((now - before) / before * 100f) else null

    /** A line worth drawing: at least two points and not flat. */
    fun drawable(points: List<Float>) = points.size >= 2 && (points.maxOrNull() ?: 0f) > (points.minOrNull() ?: 0f)
}

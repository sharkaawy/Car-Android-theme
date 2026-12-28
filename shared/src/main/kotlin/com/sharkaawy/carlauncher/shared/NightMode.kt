package com.sharkaawy.carlauncher.shared

/** When the screen dims for night driving: off, with sunset and sunrise where the car is, or between two fixed times. */
object NightMode {
    const val OFF = 0
    const val SUN = 1
    const val FIXED = 2
    const val DIM_MIN = 10
    const val DIM_MAX = 70

    /** Inside [from, to) in minutes after midnight; a window that crosses midnight (19:00 to 06:00) is handled. */
    fun inWindow(nowMin: Int, from: Int, to: Int): Boolean = if (from == to) false else if (from < to) nowMin in from until to else nowMin >= from || nowMin < to

    /** With [SUN] and no sun times known (no place yet), the fixed window is used. */
    fun isNight(mode: Int, nowMin: Int, sunriseMin: Int?, sunsetMin: Int?, fromMin: Int, toMin: Int): Boolean = when (mode) {
        SUN -> if (sunriseMin != null && sunsetMin != null) inWindow(nowMin, sunsetMin, sunriseMin) else inWindow(nowMin, fromMin, toMin)
        FIXED -> inWindow(nowMin, fromMin, toMin)
        else -> false
    }

    /** How dark the veil over the screen is, 0..1, for a dim level in percent. */
    fun alpha(dimPct: Int): Float = dimPct.coerceIn(DIM_MIN, DIM_MAX) / 100f
}

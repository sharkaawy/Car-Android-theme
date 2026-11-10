package com.sharkaawy.carlauncher.data

/**
 * How much to shrink (or grow) the whole interface so the same layout fits any screen.
 * The pages are laid out for roughly [REF_W_DP] x [REF_H_DP] dp of landscape room; a phone held sideways has less
 * (about 800 x 360 dp), so everything is drawn a little smaller there instead of being cut off.
 */
object UiScale {
    const val REF_W_DP = 800f
    const val REF_H_DP = 430f
    const val AUTO = 0
    const val MIN_PCT = 60
    const val MAX_PCT = 150
    private const val AUTO_FLOOR = 0.55f

    /** [pct] = [AUTO] fits the screen (never bigger than 1); otherwise a fixed percentage chosen by the user. */
    fun factor(widthDp: Float, heightDp: Float, pct: Int): Float {
        if (pct != AUTO) return pct.coerceIn(MIN_PCT, MAX_PCT) / 100f
        if (widthDp <= 0f || heightDp <= 0f) return 1f
        return minOf(1f, widthDp / REF_W_DP, heightDp / REF_H_DP).coerceAtLeast(AUTO_FLOOR)
    }
}

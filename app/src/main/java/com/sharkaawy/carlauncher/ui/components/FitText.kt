package com.sharkaawy.carlauncher.ui.components

/**
 * The biggest size, in sp, at which a value and its unit still fit side by side in [widthDp]: digits are about 0.62 em wide
 * and the unit (drawn at [unitSp]) about 0.6 em per character. [fontScale] is the user's text-size setting (1.0 = normal).
 * Never above [maxSp] or below [minSp], so a very long value shrinks to a readable size instead of being cut off.
 */
fun fitValueSp(widthDp: Float, valueChars: Int, unitChars: Int, fontScale: Float, maxSp: Float = 46f, minSp: Float = 26f, unitSp: Float = 18f, gapDp: Float = 5f): Float {
    if (valueChars <= 0) return maxSp
    val unitDp = if (unitChars > 0) (unitChars * 0.6f * unitSp * fontScale + gapDp) else 0f
    val sp = (widthDp - unitDp) / (valueChars * 0.62f * fontScale)
    return sp.coerceIn(minSp, maxSp)
}

/**
 * The biggest value size that fits the tile's height: the label (18 sp), the value and, when there is one, a second line
 * (16 sp) each need about 1.6 line heights in the Cairo font. Never above [maxSp] or below [minSp].
 */
fun fitValueHeightSp(heightDp: Float, fontScale: Float, hasSub: Boolean, maxSp: Float = 46f, minSp: Float = 20f): Float {
    val sp = heightDp / (1.75f * fontScale) - 18f - (if (hasSub) 16f else 0f)
    return sp.coerceIn(minSp, maxSp)
}

/**
 * The biggest value size that fits a dashboard tile's height, from the real line heights: the label (about 24 dp), a segment
 * bar (14 dp) and a second line (20 dp) when there are any, and the value's own line (1.22 × its size).
 */
fun fitTileValueSp(heightDp: Float, fontScale: Float, hasSub: Boolean, hasBar: Boolean, maxSp: Float = 56f, minSp: Float = 20f): Float {
    val free = heightDp - 24f * fontScale - (if (hasSub) 20f * fontScale else 0f) - (if (hasBar) 14f else 0f)
    return (free / (1.22f * fontScale)).coerceIn(minSp, maxSp)
}

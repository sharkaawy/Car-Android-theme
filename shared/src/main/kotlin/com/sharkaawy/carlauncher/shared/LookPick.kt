package com.sharkaawy.carlauncher.shared

/** Picks the accent colour that suits the car's picture: the main colour of its body, matched to the nearest of the five accents. */
object LookPick {
    /** The hue (0-360) of the five accents: orange, cyan, green, pink, amber. */
    val accentHues = listOf(30f, 188f, 150f, 340f, 45f)

    /** The main colourful hue among [pixels] (ARGB): see-through, grey, very dark and very light pixels are left out. Null when there is none. */
    fun mainHue(pixels: IntArray): Float? {
        val bins = IntArray(36)
        var counted = 0
        for (p in pixels) {
            if ((p ushr 24) < 200) continue
            val r = (p shr 16 and 0xFF) / 255f; val g = (p shr 8 and 0xFF) / 255f; val b = (p and 0xFF) / 255f
            val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
            if (max < 0.25f || d / max < 0.35f) continue
            val h = when (max) { r -> 60f * (((g - b) / d) % 6f); g -> 60f * ((b - r) / d + 2f); else -> 60f * ((r - g) / d + 4f) }.let { if (it < 0) it + 360f else it }
            bins[(h / 10f).toInt().coerceIn(0, 35)]++; counted++
        }
        // at least 3 % of the picture must be colourful (a white or black car has no colour to follow)
        if (counted < pixels.size * 0.03f || counted == 0) return null
        val best = bins.indices.maxByOrNull { bins[it] * 2 + bins[(it + 1) % 36] + bins[(it + 35) % 36] } ?: return null
        return best * 10f + 5f
    }

    /** The accent (0-4) nearest to [hue] around the colour wheel. */
    fun nearestAccent(hue: Float): Int = accentHues.indices.minByOrNull { val d = Math.abs(accentHues[it] - hue) % 360f; minOf(d, 360f - d) } ?: 0
}

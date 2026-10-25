package com.sharkaawy.carlauncher.data

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** What plays when you get into the car. */
enum class WelcomeMode { OFF, CHIME, VOICE, FILE }

private const val MINUTE_MS = 60_000L

/** The greeting is played again only after the car has been left alone for a while (not at every screen wake-up). */
fun welcomeDue(nowMs: Long, lastMs: Long, gapMs: Long = 10 * MINUTE_MS): Boolean =
    lastMs == 0L || nowMs < lastMs || nowMs - lastMs >= gapMs

/** How long to wait before the next speeding beep: 0 when one is due now, null when the beep is switched off. */
fun speedBeepWaitMs(nowMs: Long, lastBeepMs: Long, everyMinutes: Int): Long? {
    if (everyMinutes <= 0) return null
    if (lastBeepMs == 0L || nowMs < lastBeepMs) return 0L
    return (lastBeepMs + everyMinutes * MINUTE_MS - nowMs).coerceAtLeast(0L)
}

/**
 * A short rising chime (C – E – G – C) as 16-bit mono samples: each note is a sine with a soft attack and a long
 * fade, overlapping the next one a little, like a bell. Made in code so the app needs no sound file.
 */
fun chimeSamples(sampleRate: Int = 22_050): ShortArray {
    val notes = listOf(523.25, 659.25, 783.99, 1046.50)
    val startStep = 0.18      // seconds between note starts
    val noteLength = 1.1      // seconds each note rings
    val total = ((notes.size - 1) * startStep + noteLength)
    val out = DoubleArray((total * sampleRate).toInt())
    notes.forEachIndexed { i, f ->
        val start = (i * startStep * sampleRate).toInt()
        val n = (noteLength * sampleRate).toInt()
        for (k in 0 until n) {
            if (start + k >= out.size) break
            val t = k.toDouble() / sampleRate
            val attack = (t / 0.01).coerceAtMost(1.0)
            val envelope = attack * exp(-3.2 * t)
            out[start + k] += 0.3 * envelope * (sin(2 * PI * f * t) + 0.25 * sin(4 * PI * f * t))
        }
    }
    return ShortArray(out.size) { (out[it].coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort() }
}

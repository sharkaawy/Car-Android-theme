package com.sharkaawy.carlauncher.media

/** A section of a track to play over and over (A to B), set with one button: first press marks A, second marks B, third clears it. */
data class Loop(val start: Int? = null, val end: Int? = null) {
    val active: Boolean get() = start != null && end != null

    /** The next state when the button is pressed at [position] (ms). A B that comes less than [MIN_LOOP_MS] after A moves A instead. */
    fun step(position: Int): Loop = when {
        start == null -> Loop(start = position)
        end == null -> if (position - start >= MIN_LOOP_MS) Loop(start, position) else Loop(start = position)
        else -> Loop()
    }

    /** Where to jump when playing at [position]: back to A once B is reached, otherwise nowhere (null). */
    fun jumpFor(position: Int): Int? = if (start != null && end != null && position >= end) start else null

    companion object { const val MIN_LOOP_MS = 1_000 }
}

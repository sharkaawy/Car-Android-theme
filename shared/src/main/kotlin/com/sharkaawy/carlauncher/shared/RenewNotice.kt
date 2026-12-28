package com.sharkaawy.carlauncher.shared

/**
 * Telling the customer that a yearly licence is about to end: once 30 days before and once 7 days before, on the screen and on the
 * phone (the server writes the same in the chat). A mark "end:stage" remembers what was told, so a renewal (a new end) starts over.
 */
object RenewNotice {
    private const val DAY = 86_400_000L

    fun daysLeft(expMs: Long, nowMs: Long): Int = Math.ceil((expMs - nowMs).toDouble() / DAY).toInt()

    /** 30, 7, or 0 (more than 30 days, already ended, or not a yearly licence). */
    fun stage(expMs: Long, nowMs: Long): Int {
        if (expMs <= 0L) return 0
        val d = daysLeft(expMs, nowMs)
        return if (d <= 0) 0 else if (d <= 7) 7 else if (d <= 30) 30 else 0
    }

    fun mark(expMs: Long, stage: Int) = "$expMs:$stage"

    /** The stage to tell now, or 0 when this stage (or a closer one) was already told for this end. */
    fun due(expMs: Long, nowMs: Long, last: String?): Int {
        val st = stage(expMs, nowMs)
        if (st == 0) return 0
        val p = last?.split(':')
        val told = if (p?.size == 2 && p[0].toLongOrNull() == expMs) p[1].toIntOrNull() ?: 0 else 0
        return if (told in 1..st) 0 else st
    }
}

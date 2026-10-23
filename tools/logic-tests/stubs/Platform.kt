@file:Suppress("unused", "UNUSED_PARAMETER")

package android.os

object SystemClock {
    fun elapsedRealtime(): Long = System.nanoTime() / 1_000_000
}

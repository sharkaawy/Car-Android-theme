package com.sharkaawy.carlauncher.shared

/**
 * Which customer features the phone app opens.
 * - The owner's choice for this app wins: [LOCK_CLOSED] closes it, [LOCK_OPEN] opens it, whatever the licence says.
 * - Otherwise it is open while the paired screen last said it is activated (also in its grace days), in its trial or built without an owner key,
 *   or while the customer's account has an active licence;
 * - and during the app's own free week, counted from when it was first seen ([trialStartMs]).
 */
object LicenceGate {
    const val LOCK_AUTO = 0
    const val LOCK_CLOSED = 1
    const val LOCK_OPEN = 2
    const val TRIAL_DAYS = 7
    private const val DAY_MS = 86_400_000L

    fun allowed(
        lastUnitStatus: String?, accountHasActive: Boolean, ownerApp: Boolean,
        trialStartMs: Long = 0L, nowMs: Long = 0L, ownerLock: Int = LOCK_AUTO,
    ): Boolean = when {
        ownerApp -> true
        ownerLock == LOCK_CLOSED -> false
        ownerLock == LOCK_OPEN -> true
        accountHasActive || lastUnitStatus in setOf(DeviceStatus.LICENSED, DeviceStatus.TRIAL, DeviceStatus.OPEN) -> true
        else -> trialDaysLeft(trialStartMs, nowMs) > 0
    }

    /** Whole days left of the free week (0 when it is over or never started). */
    fun trialDaysLeft(trialStartMs: Long, nowMs: Long): Int {
        if (trialStartMs <= 0L) return 0
        val left = trialStartMs + TRIAL_DAYS * DAY_MS - nowMs
        return if (left <= 0) 0 else ((left + DAY_MS - 1) / DAY_MS).toInt()
    }
}

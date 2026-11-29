package com.sharkaawy.carlauncher.data

import com.sharkaawy.carlauncher.shared.Entitlement
import com.sharkaawy.carlauncher.shared.License
import com.sharkaawy.carlauncher.shared.OnlineState

/** Whether the unit may show the full theme (glass, colours, Cairo): licensed by the owner's phone, on trial, or locked to the plain look. */
sealed interface ThemeStatus {
    /** No owner key is built in, so nothing is locked. */
    data object Open : ThemeStatus
    /**
     * [expiresMs] is the end of a yearly licence (0 = open). [graceDaysLeft] >= 0 means the licence was revoked or ran out and the theme
     * stays on for that many more days ([graceReason] "revoked" or "expired"); -1 = in good standing. [message] is the server's note to the customer.
     */
    data class Licensed(
        val name: String, val sinceMs: Long, val expiresMs: Long = 0, val daysToExpiry: Int = -1,
        val graceDaysLeft: Int = -1, val graceReason: String = "", val message: String = "",
    ) : ThemeStatus
    data class Trial(val daysLeft: Int) : ThemeStatus
    data object Locked : ThemeStatus
}

val ThemeStatus.themed: Boolean get() = this !is ThemeStatus.Locked

object ThemeAccess {
    const val TRIAL_DAYS = 7
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * [ownerKey] is the built-in public key (blank = no locking), [licenseText] what was installed on this unit (or null),
     * [trialStartMs] when this unit first ran with locking on (0 = not started yet).
     */
    fun status(
        ownerKey: String, licenseText: String?, deviceId: String, trialStartMs: Long, nowMs: Long, online: OnlineState = OnlineState(),
    ): ThemeStatus {
        if (ownerKey.isBlank()) return ThemeStatus.Open
        if (licenseText != null) License.verify(ownerKey, licenseText, deviceId)?.let { info ->
            val e = Entitlement.evaluate(info, online, nowMs)
            // A licence that ran out or was revoked and is past its grace days is the plain look, not a fresh trial.
            if (e.phase == Entitlement.Phase.LOCKED) return ThemeStatus.Locked
            return ThemeStatus.Licensed(
                info.name, info.issuedMs, e.expiresMs, if (e.phase == Entitlement.Phase.ACTIVE) e.daysLeft else -1,
                if (e.phase == Entitlement.Phase.GRACE) e.daysLeft else -1, if (e.phase == Entitlement.Phase.GRACE) e.reason else "", online.message,
            )
        }
        if (trialStartMs <= 0) return ThemeStatus.Trial(TRIAL_DAYS)
        // A clock set back must not give the trial back: the time that passed never counts as negative.
        val elapsed = (nowMs - trialStartMs).coerceAtLeast(0)
        val left = TRIAL_DAYS * DAY_MS - elapsed
        return if (left > 0) ThemeStatus.Trial(((left + DAY_MS - 1) / DAY_MS).toInt()) else ThemeStatus.Locked
    }

    /** Why a licence was refused: "device" if it is a real licence of this owner for another unit, "bad" otherwise. */
    fun refusal(ownerKey: String, licenseText: String, deviceId: String): String {
        if (ownerKey.isBlank()) return "nokey"
        val other = License.peekDevice(licenseText) ?: return "bad"
        if (License.verify(ownerKey, licenseText, other) != null && License.normalizeId(other) != License.normalizeId(deviceId)) return "device"
        return "bad"
    }
}

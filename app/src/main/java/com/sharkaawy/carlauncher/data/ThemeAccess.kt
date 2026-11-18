package com.sharkaawy.carlauncher.data

import com.sharkaawy.carlauncher.shared.License

/** Whether the unit may show the full theme (glass, colours, Cairo): licensed by the owner's phone, on trial, or locked to the plain look. */
sealed interface ThemeStatus {
    /** No owner key is built in, so nothing is locked. */
    data object Open : ThemeStatus
    data class Licensed(val name: String, val sinceMs: Long) : ThemeStatus
    data class Trial(val daysLeft: Int) : ThemeStatus
    /** The licence is valid, but it is tied to an OBD adapter that has not been connected to this unit yet. */
    data class NeedsAdapter(val address: String) : ThemeStatus
    data object Locked : ThemeStatus
}

val ThemeStatus.themed: Boolean get() = this !is ThemeStatus.Locked && this !is ThemeStatus.NeedsAdapter

object ThemeAccess {
    const val TRIAL_DAYS = 7
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * [ownerKey] is the built-in public key (blank = no locking), [licenseText] what was installed on this unit (or null),
     * [trialStartMs] when this unit first ran with locking on (0 = not started yet),
     * [adapterSeenMs] when the OBD adapter the licence is tied to (if any) was last connected here (0 = never). The adapter has to be
     * connected once, which proves it is the right one is with this screen; after that the theme stays on whether it is connected or not.
     */
    fun status(ownerKey: String, licenseText: String?, deviceId: String, trialStartMs: Long, nowMs: Long, adapterSeenMs: Long = 0): ThemeStatus {
        if (ownerKey.isBlank()) return ThemeStatus.Open
        var missingAdapter: String? = null
        if (licenseText != null) License.verify(ownerKey, licenseText, deviceId)?.let { info ->
            if (info.adapter == null) return ThemeStatus.Licensed(info.name, info.issuedMs)
            if (adapterSeenMs > 0) return ThemeStatus.Licensed(info.name, info.issuedMs)
            missingAdapter = info.adapter
        }
        if (trialStartMs <= 0) return ThemeStatus.Trial(TRIAL_DAYS)
        val elapsed = (nowMs - trialStartMs).coerceAtLeast(0)
        val left = TRIAL_DAYS * DAY_MS - elapsed
        if (left > 0) return ThemeStatus.Trial(((left + DAY_MS - 1) / DAY_MS).toInt())
        return missingAdapter?.let { ThemeStatus.NeedsAdapter(it) } ?: ThemeStatus.Locked
    }

    /** Why a licence was refused: "device" if it is a real licence of this owner for another unit, "bad" otherwise. */
    fun refusal(ownerKey: String, licenseText: String, deviceId: String): String {
        if (ownerKey.isBlank()) return "nokey"
        val other = License.peekDevice(licenseText) ?: return "bad"
        if (License.verify(ownerKey, licenseText, other) != null && License.normalizeId(other) != License.normalizeId(deviceId)) return "device"
        return "bad"
    }
}

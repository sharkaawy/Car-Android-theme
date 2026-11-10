package com.sharkaawy.carlauncher.data

/** An installed app as the "Manage apps" list sees it. [stopped]: the system says it has not run since it was last force-stopped (or installed). */
data class ManagedApp(val label: String, val packageName: String, val system: Boolean, val stopped: Boolean)

/** The choices behind cleaning memory and keeping apps closed; plain functions so they can be tested away from a device. */
object AppRules {
    /**
     * Which apps a memory clean should close: user-installed ones that may be running. System apps and anything in
     * [protect] (this launcher, the keyboard, the home app…) are left alone, and so are apps that are not running at all.
     */
    fun cleanTargets(apps: List<ManagedApp>, protect: Set<String>): List<String> =
        apps.filter { !it.system && !it.stopped && it.packageName !in protect }.map { it.packageName }

    /** The apps to close again on a schedule: the ones the user asked to keep closed, minus anything protected. */
    fun keepClosedTargets(keep: Set<String>, protect: Set<String>): List<String> = keep.filter { it !in protect }.sorted()

    /** The list on screen: apps that may be running first, then by name; system apps only when asked for. */
    fun listFor(apps: List<ManagedApp>, showSystem: Boolean): List<ManagedApp> =
        apps.filter { showSystem || !it.system }
            .sortedWith(compareBy<ManagedApp> { it.stopped }.thenBy { it.label.lowercase() })

    /** True when free memory is under [thresholdMb] and the last clean was at least [cooldownMs] ago (so it never runs in a loop). */
    fun memoryLow(freeMb: Long, thresholdMb: Int, lastCleanMs: Long, nowMs: Long, cooldownMs: Long = 5 * 60_000L): Boolean =
        thresholdMb > 0 && freeMb < thresholdMb && (lastCleanMs == 0L || nowMs < lastCleanMs || nowMs - lastCleanMs >= cooldownMs)

    fun encode(packages: Set<String>): String = packages.sorted().joinToString("\n")
    fun decode(text: String?): Set<String> = text.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}

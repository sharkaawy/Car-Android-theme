package com.sharkaawy.carlauncher.data

/**
 * What identifies one unit for the theme licence. In order of preference: the unit's serial number, its Wi-Fi hardware address,
 * its Android id. The first two survive a factory reset; units often report placeholder values (all the same on every unit of a model),
 * which would let one licence work on many screens, so those are thrown out here.
 */
object HardwareId {
    private val PLACEHOLDER_SERIALS = setOf(
        "unknown", "null", "none", "default", "android", "serialno", "n/a", "not available",
        "0123456789abcdef", "1234567890abcdef", "1234567890", "123456789", "12345678", "0000000000", "00000000", "xxxxxxxx", "0123456789",
    )

    /** The serial in one form, or null when it is missing or obviously not a real one. */
    fun usableSerial(raw: String?): String? {
        val s = raw?.trim()?.lowercase().orEmpty()
        if (s.length < 6 || s in PLACEHOLDER_SERIALS) return null
        if (s.toSet().size <= 2) return null // "aaaaaaaa", "01010101"
        return s
    }

    /** A Wi-Fi hardware address, or null for the made-up ones Android hands out (02:00:00:00:00:00) and for blanks. */
    fun usableMac(raw: String?): String? {
        val m = raw?.trim()?.lowercase() ?: return null
        if (!Regex("([0-9a-f]{2}:){5}[0-9a-f]{2}").matches(m)) return null
        if (m == "02:00:00:00:00:00" || m == "00:00:00:00:00:00" || m == "ff:ff:ff:ff:ff:ff") return null
        return m
    }

    private const val BROKEN_ANDROID_ID = "9774d56d682e549c"

    /** The identifier that survives a reset, as "serial:…" or "mac:…", or null when the unit gives neither. */
    fun pickStrong(serial: String?, mac: String?): String? =
        usableSerial(serial)?.let { "serial:$it" } ?: usableMac(mac)?.let { "mac:$it" }

    /** The weaker one: the Android id (it changes on a factory reset). Null when it is missing or the well-known broken value. */
    fun pickAndroidId(androidId: String?): String? =
        androidId?.trim()?.takeIf { it.isNotEmpty() && it != BROKEN_ANDROID_ID }?.let { "androidid:$it" }

    /** "serial", "mac", "androidid" or "random": what a stored seed was made from. */
    fun sourceOf(seed: String): String = seed.substringBefore(':', "random")
}

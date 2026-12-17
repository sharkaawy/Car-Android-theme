package com.sharkaawy.carlauncher.shared

/**
 * What the unit's pairing QR code holds: its address and PIN as "http://host:port/#pin=1234".
 * A phone camera opens the unit's web page with it; the Car Launcher phone app reads the address and PIN and pairs.
 * The PIN sits after "#", so a browser never sends it over the network.
 */
object PairQr {
    data class Target(val host: String, val port: Int, val pin: String)

    /** [url] is one of the unit's addresses, "http://host:port". */
    fun build(url: String, pin: String): String = url.trimEnd('/') + "/#pin=" + pin

    /** The address and PIN in a scanned code, or null when it is not a unit's pairing code. */
    fun parse(text: String): Target? {
        val t = text.trim()
        if (!t.startsWith("http://")) return null
        val rest = t.removePrefix("http://")
        val hostPort = rest.substringBefore('/').substringBefore('#')
        val pin = Regex("[#&]pin=(\\d{4})(?:$|&)").find(rest)?.groupValues?.get(1) ?: return null
        val host = hostPort.substringBefore(':')
        val port = hostPort.substringAfter(':', "8765").toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        if (!Regex("^[A-Za-z0-9.-]{1,253}$").matches(host)) return null
        return Target(host, port, pin)
    }
}

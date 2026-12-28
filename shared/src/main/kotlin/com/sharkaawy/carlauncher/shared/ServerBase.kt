package com.sharkaawy.carlauncher.shared

import java.net.HttpURLConnection
import java.net.URL

/**
 * Where the licence server is. Its own domain first; the old Cloudflare address (kept working for the apps already out there) when the
 * new one does not answer, e.g. a network that has not seen the new name yet. [probe] checks once and remembers the one that answered.
 */
object ServerBase {
    const val PRIMARY = "https://api.carlaunch.app"
    const val FALLBACK = "https://api.carlink.workers.dev"

    /** The website (the bare domain); the old address serves it too. */
    const val SITE = "https://carlaunch.app"

    /** The website for a server address: the bare domain for the new one, the address itself otherwise (the old one, or one set by hand). */
    fun site(base: String): String = base.trimEnd('/').let { if (it == PRIMARY) SITE else it }

    @Volatile var current: String = PRIMARY
        private set

    /** Which address to use, from whether each answered: the old one only when the new one failed and the old one did not. */
    fun choose(primaryOk: Boolean, fallbackOk: Boolean): String = if (!primaryOk && fallbackOk) FALLBACK else PRIMARY

    /** Asks both (new first) and keeps the one that answers. Blocking: call off the main thread. */
    fun probe(ping: (String) -> Boolean = ::ping): String {
        val p = ping(PRIMARY)
        current = choose(p, if (p) false else ping(FALLBACK))
        return current
    }

    /** True for one of the two built-in addresses (an address set by hand is kept as it is). */
    fun isBuiltIn(base: String) = base.trimEnd('/') == PRIMARY || base.trimEnd('/') == FALLBACK

    private fun ping(base: String): Boolean = runCatching {
        val c = URL("$base/api/ping").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6_000; c.readTimeout = 6_000
            c.responseCode == 200 && c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }.contains("\"ok\":true")
        } finally { c.disconnect() }
    }.getOrDefault(false)
}

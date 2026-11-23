package com.sharkaawy.carlauncher.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/** Follows a short Google Maps link (maps.app.goo.gl/…) to the long address that carries the place. Blocking: call from a background thread. */
object ShortLinks {
    private const val AGENT = "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"

    /** The address the link leads to, or null when it cannot be followed (no internet, too many hops). */
    fun follow(start: String, maxHops: Int = 6): String? {
        var url = start
        repeat(maxHops) {
            val c = runCatching { URL(url).openConnection() as HttpURLConnection }.getOrNull() ?: return null
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 5000
                c.readTimeout = 5000
                c.setRequestProperty("User-Agent", AGENT)
                val code = c.responseCode
                val location = c.getHeaderField("Location")
                if (code in 300..399 && !location.isNullOrEmpty()) {
                    val next = runCatching { URL(URL(url), location).toString() }.getOrNull() ?: return null
                    // A consent page in front of Maps carries the real address in its "continue" parameter.
                    url = if (next.contains("consent.google.") && next.contains("continue=")) {
                        runCatching { URLDecoder.decode(next.substringAfter("continue=").substringBefore('&'), "UTF-8") }.getOrDefault(next)
                    } else next
                } else return url
            } catch (_: Exception) {
                return null
            } finally {
                c.disconnect()
            }
        }
        return url
    }
}

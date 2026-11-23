package com.sharkaawy.carlauncher.shared

import java.net.URLDecoder

/** A place somebody shared: exact coordinates when the text carries them, otherwise a name or address to search for. */
data class SharedPlace(val lat: Double?, val lon: Double?, val query: String?) {
    /** What the navigation app is given: "lat,lon" when known, else the name. */
    val target: String get() = if (lat != null && lon != null) String.format(java.util.Locale.US, "%.6f,%.6f", lat, lon) else query.orEmpty()
}

/**
 * Reads a place out of what a maps app shares ("Name\nhttps://maps.app.goo.gl/…", a google.com/maps link, a geo: link, a Waze link,
 * or just "30.04,31.23"). Pure text work; a short link (maps.app.goo.gl) has no coordinates in it until it is followed, which the
 * unit does ([needsFollowing]).
 */
object PlaceShare {
    private val NUM = """-?\d{1,3}(?:\.\d+)?"""
    private val GEO = Regex("""geo:($NUM),($NUM)(?:\?(?:.*?[&?])?q=([^&]*))?""", RegexOption.IGNORE_CASE)
    private val PIN = Regex("""!3d($NUM)!4d($NUM)""")
    private val PARAM = Regex("""[?&](?:destination|daddr|ll|q|query|center|saddr_ignored)=($NUM),\s*($NUM)""")
    private val AT = Regex("""/@($NUM),($NUM)""")
    private val PLAIN = Regex("""(?<![\d.])($NUM)\s*,\s*($NUM)(?![\d.])""")
    private val NAME_PATH = Regex("""/maps/(?:place|search)/([^/@?]+)""")
    private val NAME_PARAM = Regex("""[?&](?:destination|daddr|q|query)=([^&]+)""")

    private fun host(url: String): String = runCatching { java.net.URI(url).host.orEmpty().lowercase().removePrefix("www.") }.getOrDefault("")
    private fun path(url: String): String = runCatching { java.net.URI(url).path.orEmpty() }.getOrDefault("")

    private fun isMapUrl(url: String): Boolean {
        val h = host(url)
        val p = path(url)
        return h == "maps.app.goo.gl" || h == "maps.google.com" || h == "goo.gl" && p.startsWith("/maps") ||
            h == "google.com" && p.startsWith("/maps") || h.endsWith(".google.com") && p.startsWith("/maps") ||
            h == "waze.com" || h == "ul.waze.com" || h == "maps.apple.com"
    }

    /** True for a shared text that is a place: a map link, a geo: link, or coordinates. */
    fun isPlace(text: String): Boolean {
        val t = text.trim()
        if (GEO.containsMatchIn(t)) return true
        StreamLinks.firstUrl(t)?.let { return isMapUrl(it) }
        return PLAIN.matches(t)
    }

    /** True when the shared link is a short Google Maps link that must be followed to learn the place. */
    fun needsFollowing(text: String): Boolean {
        val url = StreamLinks.firstUrl(text) ?: return false
        val h = host(url)
        return (h == "maps.app.goo.gl" || h == "goo.gl") && parse(url) == null
    }

    private fun valid(lat: Double, lon: Double) = lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)

    private fun coords(m: MatchResult): SharedPlace? {
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        return if (valid(lat, lon)) SharedPlace(lat, lon, null) else null
    }

    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s).trim()

    /** The place in [text], or null when it has neither coordinates nor a name (a short link not yet followed). */
    fun parse(text: String): SharedPlace? {
        val t = text.trim()
        GEO.find(t)?.let { m ->
            coords(m)?.let { return it }
            val q = m.groupValues[3]
            if (q.isNotEmpty()) decode(q).takeIf { it.isNotEmpty() }?.let { return SharedPlace(null, null, it) }
        }
        val url = StreamLinks.firstUrl(t)
        if (url != null) {
            val u = decode(url)
            PIN.find(u)?.let { m -> coords(m)?.let { return it } }
            PARAM.find(u)?.let { m -> coords(m)?.let { return it } }
            AT.find(u)?.let { m -> coords(m)?.let { return it } }
            NAME_PATH.find(url)?.let { m -> decode(m.groupValues[1].replace('+', ' ')).takeIf { it.isNotEmpty() }?.let { return SharedPlace(null, null, it) } }
            NAME_PARAM.find(url)?.let { m -> decode(m.groupValues[1].replace('+', ' ')).takeIf { it.isNotEmpty() }?.let { return SharedPlace(null, null, it) } }
            return null
        }
        PLAIN.find(t)?.let { m -> coords(m)?.let { return it } }
        return null
    }
}

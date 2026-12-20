package com.sharkaawy.carlauncher.data

import java.net.URLEncoder

/**
 * Which navigation app the launcher hands places to, and the plain-text bits around it (no Android here, so
 * the logic tests cover it). Organic Maps is preferred: it is light, free and works fully offline.
 */
object NavChoice {
    const val AUTO = 0
    const val ORGANIC = 1
    const val GOOGLE = 2

    const val ORGANIC_PKG = "app.organicmaps"
    const val GOOGLE_PKG = "com.google.android.apps.maps"

    /** The package to use; the chosen app first, the other one if it is missing, null when neither is installed. */
    fun pick(mode: Int, organic: Boolean, google: Boolean): String? {
        val first = if (mode == GOOGLE) google to GOOGLE_PKG else organic to ORGANIC_PKG
        val second = if (mode == GOOGLE) organic to ORGANIC_PKG else google to GOOGLE_PKG
        return when {
            first.first -> first.second
            second.first -> second.second
            else -> null
        }
    }

    /** The "get offline navigation ready" card is shown until Organic Maps is installed and its map is downloaded, unless Google Maps was picked. */
    fun needsSetup(mode: Int, organicInstalled: Boolean, mapDone: Boolean): Boolean =
        mode != GOOGLE && !(organicInstalled && mapDone)

    // ---- Recent searches ----
    const val MAX_RECENT = 8

    /** [query] goes first; an older copy of it (ignoring case and spaces) is dropped, and the list is cut to [max]. */
    fun addRecent(list: List<String>, query: String, max: Int = MAX_RECENT): List<String> {
        val q = query.trim().replace(Regex("\\s+"), " ")
        if (q.isEmpty()) return list
        return (listOf(q) + list.filterNot { it.equals(q, ignoreCase = true) }).take(max)
    }

    fun encodeRecent(list: List<String>): String = list.joinToString("\n") { it.replace("\n", " ") }
    fun decodeRecent(text: String?): List<String> = text.orEmpty().split("\n").map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_RECENT)

    /** A geo: search link: the navigation app searches for [query] (offline in Organic Maps), near the car when its position is known. */
    fun searchUri(query: String, near: GeoPoint?): String {
        val q = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val at = near?.let { String.format(java.util.Locale.US, "%.6f,%.6f", it.lat, it.lon) } ?: "0,0"
        return "geo:$at?q=$q"
    }

    // ---- Where to download Organic Maps from (its official releases) ----
    const val GITHUB_LATEST = "https://api.github.com/repos/organicmaps/organicmaps/releases/latest"
    const val FDROID_PACKAGE = "https://f-droid.org/api/v1/packages/$ORGANIC_PKG"
    const val HOME_PAGE = "https://organicmaps.app/"

    /** The APK in a GitHub release (JSON); a debug or beta build is never picked. */
    fun githubApk(json: String): String? =
        Regex("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.apk)\"").findAll(json).map { it.groupValues[1] }
            .firstOrNull { u -> listOf("debug", "beta").none { u.contains(it, ignoreCase = true) } }

    /** The APK F-Droid suggests (from its package JSON). */
    fun fdroidApk(json: String): String? =
        Regex("\"suggestedVersionCode\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)
            ?.let { "https://f-droid.org/repo/${ORGANIC_PKG}_$it.apk" }
}

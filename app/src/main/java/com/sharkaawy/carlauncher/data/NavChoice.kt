package com.sharkaawy.carlauncher.data

import java.net.URLEncoder

/**
 * Which navigation app the launcher hands places to, and the plain-text bits around it (no Android here, so
 * the logic tests cover it). OsmAnd is preferred: free, fully offline, and it can draw the map without the GPU,
 * so it runs on old head units whose graphics drivers make other map apps crash.
 */
object NavChoice {
    const val AUTO = 0
    const val OSMAND = 1
    const val GOOGLE = 2

    /** OsmAnd~ (F-Droid, no download limit) and OsmAnd+ share this id; the free Google Play OsmAnd is the second one. */
    const val OSMAND_PLUS_PKG = "net.osmand.plus"
    const val OSMAND_FREE_PKG = "net.osmand"
    val OSMAND_PKGS = listOf(OSMAND_PLUS_PKG, OSMAND_FREE_PKG)
    const val GOOGLE_PKG = "com.google.android.apps.maps"
    /** OsmAnd's link interface: ends the route being followed. */
    const val OSMAND_STOP = "osmand.api://stop_navigation"

    /** The installed OsmAnd, the full one first. */
    fun osmandOf(installed: (String) -> Boolean): String? = OSMAND_PKGS.firstOrNull(installed)

    /** The package to use: the chosen app first, the other one if it is missing, null when neither is installed. [osmand] = the installed OsmAnd package. */
    fun pick(mode: Int, osmand: String?, google: Boolean): String? {
        val g = if (google) GOOGLE_PKG else null
        return if (mode == GOOGLE) g ?: osmand else osmand ?: g
    }

    /** The "get offline navigation ready" card is shown until OsmAnd is installed and its map is downloaded, unless Google Maps was picked. */
    fun needsSetup(mode: Int, osmandInstalled: Boolean, mapDone: Boolean): Boolean =
        mode != GOOGLE && !(osmandInstalled && mapDone)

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

    /** A geo: search link: the navigation app searches for [query] (offline in OsmAnd), near the car when its position is known. */
    fun searchUri(query: String, near: GeoPoint?): String {
        val q = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val at = near?.let { String.format(java.util.Locale.US, "%.6f,%.6f", it.lat, it.lon) } ?: "0,0"
        return "geo:$at?q=$q"
    }

    // ---- Where to get OsmAnd ----
    const val PLAY_STORE_PKG = "com.android.vending"
    const val PLAY_DETAILS = "market://details?id=$OSMAND_FREE_PKG"
    const val FDROID_PACKAGE = "https://f-droid.org/api/v1/packages/$OSMAND_PLUS_PKG"
    const val HOME_PAGE = "https://osmand.net/"

    /**
     * The F-Droid APKs of OsmAnd~ to try, newest version first. F-Droid may build one APK per processor type (same version,
     * different version codes), so all codes of the suggested version come first; the caller checks which one suits the unit.
     */
    fun fdroidApks(json: String): List<String> {
        val suggested = Regex("\"suggestedVersionCode\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()
        val entries = Regex("\\{[^{}]*\\}").findAll(json).mapNotNull { m ->
            val o = m.value
            val code = Regex("\"versionCode\"\\s*:\\s*(\\d+)").find(o)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
            val name = Regex("\"versionName\"\\s*:\\s*\"([^\"]*)\"").find(o)?.groupValues?.get(1).orEmpty()
            name to code
        }.toList()
        val suggestedName = entries.firstOrNull { it.second == suggested }?.first
        val codes = listOfNotNull(suggested) +
            (if (suggestedName != null) entries.filter { it.first == suggestedName }.map { it.second }.sortedDescending() else emptyList())
        return codes.distinct().take(4).map { "https://f-droid.org/repo/${OSMAND_PLUS_PKG}_$it.apk" }
    }

    /** Whether an APK with native code for [apkAbis] ("lib/<abi>/" folders; empty = no native code) can run on a unit that supports [unitAbis]. */
    fun abiFits(apkAbis: Set<String>, unitAbis: List<String>): Boolean = apkAbis.isEmpty() || unitAbis.any { it in apkAbis }

    /**
     * The processor types an APK has native code for, read from the tail of the file (the zip's central directory),
     * so a wrong build is skipped without downloading all of it. Null when the tail holds no directory entries.
     */
    fun abisInZipTail(tail: ByteArray): Set<String>? {
        val abis = mutableSetOf<String>()
        var entries = 0
        var i = 0
        fun u16(at: Int) = (tail[at].toInt() and 0xFF) or ((tail[at + 1].toInt() and 0xFF) shl 8)
        while (i + 46 <= tail.size) {
            if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() && tail[i + 2] == 0x01.toByte() && tail[i + 3] == 0x02.toByte()) {
                val nameLen = u16(i + 28)
                if (i + 46 + nameLen <= tail.size) {
                    entries++
                    val name = String(tail, i + 46, nameLen, Charsets.UTF_8)
                    if (name.startsWith("lib/")) name.split('/').getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { abis += it }
                    i += 46 + nameLen
                    continue
                }
            }
            i++
        }
        return if (entries == 0) null else abis
    }
}

package com.sharkaawy.carlauncher.data

import org.json.JSONObject

/** The newest release as GitHub describes it. [apkUrl] is null when the release has no APK attached. */
data class ReleaseInfo(val tag: String, val version: String, val apkUrl: String?, val apkBytes: Long, val notes: String)

/** Reading GitHub's "latest release" answer and comparing version numbers. Pure, so it can be tested without a network. */
object Updater {
    /**
     * Where new versions are looked for: the repository whose releases carry the APKs. It can be a repository other than the one the code
     * lives in (so the code can stay private while the APKs stay downloadable): change it here, see docs/DISTRIBUTION.md.
     */
    const val UPDATE_REPO = "sharkaawy/Car-Android-theme"
    const val LATEST_URL = "https://api.github.com/repos/$UPDATE_REPO/releases/latest"

    fun parseRelease(json: String): ReleaseInfo? = runCatching {
        val o = JSONObject(json)
        val tag = o.getString("tag_name")
        val assets = o.optJSONArray("assets")
        var url: String? = null
        var size = 0L
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            // The release also carries the phone apps' APKs (CarLauncherPhone-…, CarLauncherLink-…): the unit must never install those on itself.
            val assetName = a.optString("name")
            if (assetName.endsWith(".apk", ignoreCase = true) && !assetName.contains("phone", ignoreCase = true) && !assetName.contains("link", ignoreCase = true)) {
                url = a.optString("browser_download_url").ifEmpty { null }
                size = a.optLong("size", 0)
                break
            }
        }
        ReleaseInfo(tag, tag.removePrefix("v"), url, size, newestNotes(o.optString("body")))
    }.getOrNull()

    /** The release notes hold every version's section; only the newest one ("## الجديد في …" up to the next) is of interest. */
    fun newestNotes(body: String): String {
        val lines = body.lines()
        val first = lines.indexOfFirst { it.startsWith("## ") && "ملاحظات" !in it && "التثبيت" !in it }
        if (first < 0) return ""
        val end = (first + 1 until lines.size).firstOrNull { lines[it].startsWith("## ") } ?: lines.size
        return lines.subList(first + 1, end).joinToString("\n").trim()
    }

    /** "v1.11.3" or "1.11.3-beta" -> [1, 11, 3]. */
    fun versionParts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V").substringBefore('-').split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    /** True when [latest] is a higher version than [current] (1.10.2 < 1.11.0 < 1.11.1). Missing parts count as 0. */
    fun isNewer(current: String, latest: String): Boolean {
        val a = versionParts(current)
        val b = versionParts(latest)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (y != x) return y > x
        }
        return false
    }
}

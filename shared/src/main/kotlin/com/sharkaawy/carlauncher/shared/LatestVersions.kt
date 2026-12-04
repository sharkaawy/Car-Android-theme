package com.sharkaawy.carlauncher.shared

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** The newest release of one app, as the licence server lists it. */
data class AppRelease(val code: Int, val name: String, val url: String, val sha256: String, val size: Long, val notes: String)

/** How the installed version compares with the newest one. */
enum class VersionStatus { UP_TO_DATE, NEWER_AVAILABLE, AHEAD, UNKNOWN }

/**
 * "Which is the newest version?": the server's public list (GET /api/latest) with one entry per app: "unit" (the car screen),
 * "owner" and "link" (the two phone apps). Reading and comparing only; installing is done elsewhere (and checks the SHA-256).
 */
object LatestVersions {
    fun parse(json: String): Map<String, AppRelease> = runCatching {
        val apps = JSONObject(json).optJSONObject("apps") ?: return emptyMap()
        buildMap {
            for (k in apps.keys()) {
                val o = apps.optJSONObject(k) ?: continue
                val r = AppRelease(o.optInt("code"), o.optString("name"), o.optString("url"), o.optString("sha256"), o.optLong("size"), o.optString("notes"))
                if (r.code > 0 && r.url.startsWith("https://")) put(k, r)
            }
        }
    }.getOrDefault(emptyMap())

    /** Compares by version code (always a whole number that only goes up), or by name when [latest] has no code. */
    fun compare(installedCode: Int, installedName: String, latest: AppRelease?): VersionStatus = when {
        latest == null -> VersionStatus.UNKNOWN
        latest.code > 0 -> when { latest.code > installedCode -> VersionStatus.NEWER_AVAILABLE; latest.code < installedCode -> VersionStatus.AHEAD; else -> VersionStatus.UP_TO_DATE }
        else -> {
            val a = parts(installedName); val b = parts(latest.name)
            var s = VersionStatus.UP_TO_DATE
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
                if (x != y) { s = if (y > x) VersionStatus.NEWER_AVAILABLE else VersionStatus.AHEAD; break }
            }
            s
        }
    }

    private fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    /** Asks the server (call off the main thread). Throws on a network problem. */
    fun fetch(base: String = AdminApi.DEFAULT_BASE): Map<String, AppRelease> {
        val c = URL(base.trimEnd('/') + "/api/latest").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000; c.readTimeout = 10_000
            if (c.responseCode != 200) throw java.io.IOException("HTTP ${c.responseCode}")
            return parse(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        } finally { c.disconnect() }
    }
}

package com.sharkaawy.carlauncher.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A video from one of the open video sites (Dailymotion, Internet Archive). [site] decides how it is played. */
data class WebVideo(val site: Site, val id: String, val title: String, val author: String, val thumb: String?, val durationSec: Int) {
    enum class Site { DAILYMOTION, ARCHIVE }
}

/** One channel of an IPTV playlist (M3U): a name, the address of its stream and the group it is listed under. */
data class Channel(val name: String, val url: String, val group: String, val logo: String?)

sealed interface WebSearch {
    data class Found(val videos: List<WebVideo>) : WebSearch
    data class Failed(val offline: Boolean, val detail: String? = null) : WebSearch
}

/**
 * Video that needs no web page and no key: searching Dailymotion and the Internet Archive through their public interfaces, and
 * reading IPTV playlists. Dailymotion videos are played with the site's own embedded player, Archive films and IPTV streams
 * with the unit's own video player. All parsing is plain text work, tested without a phone.
 */
object WebVideoApi {
    private const val AGENT = "CarLauncher (personal Android head-unit launcher)"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun dailymotionUrl(query: String) =
        "https://api.dailymotion.com/videos?search=${enc(query)}&limit=20&sort=relevance&fields=id,title,owner.screenname,thumbnail_240_url,duration"

    fun archiveUrl(query: String) =
        "https://archive.org/advancedsearch.php?q=${enc("($query) AND mediatype:movies")}&fl[]=identifier&fl[]=title&fl[]=creator&rows=20&output=json&sort[]=downloads+desc"

    fun archiveMetadataUrl(id: String) = "https://archive.org/metadata/${enc(id)}"

    /** An embedded player page for a Dailymotion video. */
    fun dailymotionEmbed(id: String) = "https://www.dailymotion.com/embed/video/${enc(id)}?autoplay=1"

    fun parseDailymotion(json: String): List<WebVideo> {
        val list = runCatching { JSONObject(json).optJSONArray("list") }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val title = o.optString("title")
                if (id.isEmpty() || title.isEmpty()) continue
                add(WebVideo(WebVideo.Site.DAILYMOTION, id, unescapeHtml(title), o.optString("owner.screenname"), o.optString("thumbnail_240_url").ifEmpty { null }, o.optInt("duration")))
            }
        }
    }

    /** Some fields come as a string or as a list of strings: the first text either way. */
    private fun firstText(v: Any?): String = when (v) {
        is String -> v
        is JSONArray -> if (v.length() > 0) v.optString(0) else ""
        else -> ""
    }

    fun parseArchive(json: String): List<WebVideo> {
        val docs = runCatching { JSONObject(json).optJSONObject("response")?.optJSONArray("docs") }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until docs.length()) {
                val o = docs.optJSONObject(i) ?: continue
                val id = o.optString("identifier")
                val title = firstText(o.opt("title"))
                if (id.isEmpty() || title.isEmpty()) continue
                add(WebVideo(WebVideo.Site.ARCHIVE, id, unescapeHtml(title), firstText(o.opt("creator")), "https://archive.org/services/img/${enc(id)}", 0))
            }
        }
    }

    /**
     * The file to play of an Archive item: an MP4 (the "h.264" derivative first, as it plays everywhere), the biggest one under about
     * 800 MB, skipping thumbnails and samples. Null when the item has no video file the player can use.
     */
    fun archiveFile(metadataJson: String): String? {
        val files = runCatching { JSONObject(metadataJson).optJSONArray("files") }.getOrNull() ?: return null
        class F(val name: String, val h264: Boolean, val size: Long)
        val all = buildList {
            for (i in 0 until files.length()) {
                val o = files.optJSONObject(i) ?: continue
                val name = o.optString("name")
                val lower = name.lowercase()
                if (!(lower.endsWith(".mp4") || lower.endsWith(".m4v")) || "thumb" in lower || "sample" in lower || "trailer" in lower) continue
                val format = o.optString("format").lowercase()
                add(F(name, "h.264" in format || "mpeg4" in format, o.optString("size").toLongOrNull() ?: 0L))
            }
        }
        if (all.isEmpty()) return null
        val limit = 800L * 1024 * 1024
        val pool = all.filter { it.h264 }.ifEmpty { all }
        return (pool.filter { it.size in 1..limit }.maxByOrNull { it.size } ?: pool.minByOrNull { it.size })?.name
    }

    /** The address the file of an Archive item can be streamed from (the path is encoded piece by piece, slashes stay). */
    fun archiveDownloadUrl(id: String, file: String) =
        "https://archive.org/download/${enc(id)}/" + file.split('/').joinToString("/") { enc(it).replace("+", "%20") }

    private fun get(url: String): Result<String> = try {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 12_000
            c.setRequestProperty("User-Agent", AGENT)
            if (c.responseCode == 200) Result.success(c.inputStream.bufferedReader().use { it.readText() })
            else Result.failure(IOException("HTTP ${c.responseCode}"))
        } finally { c.disconnect() }
    } catch (e: IOException) {
        Result.failure(e)
    }

    private fun search(url: String, parse: (String) -> List<WebVideo>): WebSearch {
        val r = get(url)
        val text = r.getOrNull() ?: return r.exceptionOrNull().let { WebSearch.Failed(offline = it?.message?.startsWith("HTTP") != true, detail = it?.message) }
        return WebSearch.Found(parse(text))
    }

    /** Blocking: call from a background thread. */
    fun searchDailymotion(query: String): WebSearch = search(dailymotionUrl(query), ::parseDailymotion)
    fun searchArchive(query: String): WebSearch = search(archiveUrl(query), ::parseArchive)

    /** Blocking. The streaming address of an Archive video, or null when it has none the player can use (or no internet). */
    fun archiveStream(id: String): String? {
        val file = archiveFile(get(archiveMetadataUrl(id)).getOrNull() ?: return null) ?: return null
        return archiveDownloadUrl(id, file)
    }

    /** Blocking. The text of a playlist (M3U) at [url]. */
    fun fetchPlaylist(url: String): Result<String> = get(url)
}

/** IPTV playlists (M3U / M3U8): "#EXTINF" lines with the channel's name, logo and group, each followed by the address of its stream. */
object M3u {
    private val ATTR = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    /** The comma that ends the attributes and starts the name (a comma inside quotes does not count). */
    private fun nameComma(s: String): Int {
        var quoted = false
        for (i in s.indices) {
            val ch = s[i]
            if (ch == '"') quoted = !quoted
            else if (ch == ',' && !quoted) return i
        }
        return -1
    }

    fun isStreamAddress(s: String) = s.startsWith("http://", true) || s.startsWith("https://", true) || s.startsWith("rtsp://", true)

    fun parse(text: String): List<Channel> {
        val out = ArrayList<Channel>()
        var name: String? = null
        var group = ""
        var logo: String? = null
        for (raw in text.removePrefix("﻿").lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val body = line.substringAfter(':', "")
                val comma = nameComma(body)
                val attrs = if (comma >= 0) body.substring(0, comma) else body
                val map = ATTR.findAll(attrs).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                name = (if (comma >= 0) body.substring(comma + 1).trim() else "").ifEmpty { map["tvg-name"].orEmpty() }
                group = map["group-title"].orEmpty()
                logo = map["tvg-logo"]?.takeIf { it.isNotEmpty() }
            } else if (!line.startsWith("#") && isStreamAddress(line)) {
                val title = name?.takeIf { it.isNotEmpty() } ?: line.substringAfterLast('/').substringBefore('?').ifEmpty { line }
                out += Channel(title, line, group, logo)
                name = null; group = ""; logo = null
            }
        }
        return out
    }

    /** The channels whose name or group contains [filter] (any case), in their original order. */
    fun filter(channels: List<Channel>, filter: String): List<Channel> {
        val f = filter.trim()
        return if (f.isEmpty()) channels else channels.filter { it.name.contains(f, ignoreCase = true) || it.group.contains(f, ignoreCase = true) }
    }
}

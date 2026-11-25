package com.sharkaawy.carlauncher.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A video from one of the open video sites (Dailymotion, Internet Archive). [site] decides how it is played. */
data class WebVideo(val site: Site, val id: String, val title: String, val author: String, val thumb: String?, val durationSec: Int) {
    enum class Site { DAILYMOTION, ARCHIVE, PEERTUBE, ODYSEE }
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

    /** SepiaSearch: the search engine of PeerTube, a network of independent video sites (no key, no account). */
    fun peertubeUrl(query: String) = "https://sepiasearch.org/api/v1/search/videos?search=${enc(query)}&count=20&sort=-match&nsfw=false"

    /** A PeerTube result is found by its site and its id: "host|uuid". */
    fun peertubeVideoUrl(id: String): String? {
        val host = id.substringBefore('|', "")
        val uuid = id.substringAfter('|', "")
        return if (host.isEmpty() || uuid.isEmpty() || !host.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == ':' }) null
        else "https://$host/api/v1/videos/${enc(uuid)}"
    }

    fun parsePeertube(json: String): List<WebVideo> {
        val data = runCatching { JSONObject(json).optJSONArray("data") }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until data.length()) {
                val o = data.optJSONObject(i) ?: continue
                if (o.optBoolean("isLive")) continue
                val uuid = o.optString("uuid")
                val title = o.optString("name")
                val channel = o.optJSONObject("channel")
                val host = channel?.optString("host").orEmpty().ifEmpty { runCatching { URL(o.optString("url")).host }.getOrDefault("") }
                if (uuid.isEmpty() || title.isEmpty() || host.isEmpty()) continue
                val by = channel?.optString("displayName").orEmpty().ifEmpty { host }
                add(WebVideo(WebVideo.Site.PEERTUBE, "$host|$uuid", unescapeHtml(title), "$by · $host", o.optString("thumbnailUrl").ifEmpty { null }, o.optInt("duration")))
            }
        }
    }

    /**
     * The address to play of a PeerTube video: an MP4 file of up to 720p (plays everywhere), else the HLS stream. Null when it has neither
     * (a video that needs a password, or is gone).
     */
    fun peertubeFile(videoJson: String): String? {
        val o = runCatching { JSONObject(videoJson) }.getOrNull() ?: return null
        val files = ArrayList<Pair<Int, String>>()
        fun collect(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val url = f.optString("fileUrl")
                if (url.isEmpty() || !url.lowercase().substringBefore('?').endsWith(".mp4")) continue
                files += (f.optJSONObject("resolution")?.optInt("id") ?: 0) to url
            }
        }
        collect(o.optJSONArray("files"))
        val lists = o.optJSONArray("streamingPlaylists")
        if (lists != null) for (i in 0 until lists.length()) collect(lists.optJSONObject(i)?.optJSONArray("files"))
        files.filter { it.first in 1..720 }.maxByOrNull { it.first }?.let { return it.second }
        files.minByOrNull { it.first }?.let { return it.second }
        if (lists != null) for (i in 0 until lists.length()) {
            val url = lists.optJSONObject(i)?.optString("playlistUrl").orEmpty()
            if (url.isNotEmpty()) return url
        }
        return null
    }

    // ---- Odysee (the LBRY network): its search engine (Lighthouse) gives claim ids, the public LBRY gateway says what they are ----
    private const val ODYSEE_RPC = "https://api.na-backend.odysee.com/api/v1/proxy?m=claim_search"

    fun odyseeSearchUrl(query: String) =
        "https://lighthouse.odysee.tv/search?s=${enc(query)}&size=20&from=0&claimType=file&mediaType=video&nsfw=false&free_only=true"

    /** The claim ids Lighthouse found, in its order (the answer is a list of objects with a "claimId"). */
    fun parseLighthouseIds(json: String): List<String> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("claimId").ifEmpty { o.optString("claim_id") }
                if (id.length in 20..64 && id.all { it.isLetterOrDigit() }) add(id)
            }
        }.distinct()
    }

    /** The request that asks the LBRY gateway what [ids] are (title, channel, picture, length, and what is needed to play them). */
    fun claimSearchBody(ids: List<String>): String = JSONObject()
        .put("jsonrpc", "2.0").put("method", "claim_search")
        .put("params", JSONObject().put("claim_ids", JSONArray(ids)).put("page_size", maxOf(ids.size, 1)).put("no_totals", true))
        .toString()

    private fun odyseeItems(json: String): List<JSONObject> {
        val items = runCatching { JSONObject(json).optJSONObject("result")?.optJSONArray("items") }.getOrNull() ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }
    }

    /** The videos behind [json] (a claim_search answer), in the order of [order] (Lighthouse's ranking). */
    fun parseOdyseeItems(json: String, order: List<String>): List<WebVideo> {
        val byId = odyseeItems(json).associateBy { it.optString("claim_id") }
        return order.mapNotNull { id ->
            val c = byId[id] ?: return@mapNotNull null
            val value = c.optJSONObject("value") ?: return@mapNotNull null
            val title = value.optString("title").ifEmpty { c.optString("name") }
            if (title.isEmpty() || value.optJSONObject("video") == null && value.optJSONObject("source")?.optString("media_type").orEmpty().startsWith("video").not()) return@mapNotNull null
            val channel = c.optJSONObject("signing_channel")
            val by = channel?.optJSONObject("value")?.optString("title").orEmpty().ifEmpty { channel?.optString("name").orEmpty() }
            WebVideo(WebVideo.Site.ODYSEE, id, unescapeHtml(title), by, value.optJSONObject("thumbnail")?.optString("url")?.ifEmpty { null }, value.optJSONObject("video")?.optInt("duration") ?: 0)
        }
    }

    /** What is needed to play one Odysee video: possible stream addresses (the first that answers is used), and its page on the site. */
    class OdyseePlay(val streams: List<String>, val page: String)

    /** "lbry://@chan#a/video#b" is "https://odysee.com/@chan:a/video:b". */
    fun odyseePage(canonicalUrl: String): String =
        "https://odysee.com/" + canonicalUrl.removePrefix("lbry://").replace('#', ':')

    fun parseOdyseePlay(json: String): OdyseePlay? {
        val c = odyseeItems(json).firstOrNull() ?: return null
        val name = c.optString("name")
        val id = c.optString("claim_id")
        if (name.isEmpty() || id.isEmpty()) return null
        val canonical = c.optString("canonical_url").ifEmpty { c.optString("permanent_url") }.ifEmpty { "lbry://$name#$id" }
        val streams = ArrayList<String>()
        c.optString("streaming_url").takeIf { it.startsWith("http") }?.let { streams += it }
        val sd = c.optJSONObject("value")?.optJSONObject("source")?.optString("sd_hash").orEmpty()
        if (sd.length >= 6) streams += "https://player.odycdn.com/api/v3/streams/free/${enc(name).replace("+", "%20")}/$id/${sd.take(6)}.mp4"
        return OdyseePlay(streams.distinct(), odyseePage(canonical))
    }

    fun dailymotionMetadataUrl(id: String) = "https://www.dailymotion.com/player/metadata/video/${enc(id)}"

    /**
     * The stream of a Dailymotion video from its player data: the adaptive HLS stream ("auto") first, otherwise the best fixed quality.
     * (This is the address the site's own player uses; it is not a published interface, so it can change.)
     */
    fun parseDailymotionStream(json: String): String? {
        val q = runCatching { JSONObject(json).optJSONObject("qualities") }.getOrNull() ?: return null
        fun urlOf(key: String, mpegOnly: Boolean): String? {
            val arr = q.optJSONArray(key) ?: return null
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val type = e.optString("type").lowercase()
                if (mpegOnly && "mpegurl" !in type) continue
                e.optString("url").substringBefore('#').takeIf { it.startsWith("http") }?.let { return it }
            }
            return null
        }
        urlOf("auto", mpegOnly = true)?.let { return it }
        val numeric = q.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to k } }.sortedByDescending { it.first }.toList()
        for ((n, k) in numeric) if (n <= 1080) urlOf(k, mpegOnly = false)?.let { return it }
        return null
    }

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

    private fun post(url: String, body: String): Result<String> = try {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 8000
            c.readTimeout = 12_000
            c.setRequestProperty("User-Agent", AGENT)
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
            if (c.responseCode == 200) Result.success(c.inputStream.bufferedReader().use { it.readText() })
            else Result.failure(IOException("HTTP ${c.responseCode}"))
        } finally { c.disconnect() }
    } catch (e: IOException) {
        Result.failure(e)
    }

    /** Blocking. Searches Odysee: Lighthouse for the ids, then the gateway for what they are. */
    fun searchOdysee(query: String): WebSearch {
        val found = get(odyseeSearchUrl(query))
        val text = found.getOrNull() ?: return found.exceptionOrNull().let { WebSearch.Failed(offline = it?.message?.startsWith("HTTP") != true, detail = it?.message) }
        val ids = parseLighthouseIds(text)
        if (ids.isEmpty()) return WebSearch.Found(emptyList())
        val claims = post(ODYSEE_RPC, claimSearchBody(ids))
        val body = claims.getOrNull() ?: return claims.exceptionOrNull().let { WebSearch.Failed(offline = it?.message?.startsWith("HTTP") != true, detail = it?.message) }
        return WebSearch.Found(parseOdyseeItems(body, ids))
    }

    /** True when [url] answers a request for its first bytes with video data (so the player is not given an address that leads nowhere). */
    private fun answers(url: String): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", AGENT)
            c.setRequestProperty("Range", "bytes=0-1")
            c.responseCode in listOf(200, 206)
        } finally { c.disconnect() }
    } catch (e: IOException) {
        false
    }

    /** Blocking. The stream address and the page of an Odysee video; the stream is null when no candidate answers. */
    fun odyseePlay(id: String): Pair<String?, String?> {
        val body = post(ODYSEE_RPC, claimSearchBody(listOf(id))).getOrNull() ?: return null to null
        val play = parseOdyseePlay(body) ?: return null to null
        return play.streams.firstOrNull { answers(it) } to play.page
    }

    /** Blocking: call from a background thread. */
    fun searchPeertube(query: String): WebSearch = search(peertubeUrl(query), ::parsePeertube)

    /** Blocking. The address to play of a PeerTube video (see [peertubeFile]), or null. */
    fun peertubeStream(id: String): String? {
        val url = peertubeVideoUrl(id) ?: return null
        return peertubeFile(get(url).getOrNull() ?: return null)
    }

    /** Blocking. The stream of a Dailymotion video, or null when it cannot be had (the embedded player is the fallback). */
    fun dailymotionStream(id: String): String? = get(dailymotionMetadataUrl(id)).getOrNull()?.let { parseDailymotionStream(it) }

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

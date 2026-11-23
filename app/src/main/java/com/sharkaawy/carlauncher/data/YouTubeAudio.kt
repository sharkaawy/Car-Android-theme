package com.sharkaawy.carlauncher.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sound only from YouTube, with no web page: search and "give me the audio stream" through the same internal
 * requests the YouTube apps use (no API key). It is not an official interface, so YouTube can change or block it
 * at any time; every failure comes back as a [YtProblem] the screen can explain instead of an exception.
 */
data class AudioItem(val id: String, val title: String, val channel: String, val duration: String)

data class AudioStream(val url: String, val title: String?, val channel: String?, val agent: String = YouTubeAudio.DEFAULT_AGENT, val ext: String = "m4a")

enum class YtProblem { OFFLINE, BLOCKED, UNAVAILABLE, NO_AUDIO, OTHER }

sealed interface YtResult<out T> {
    data class Ok<T>(val value: T) : YtResult<T>
    data class Failed(val problem: YtProblem, val detail: String? = null) : YtResult<Nothing>
}

object YouTubeAudio {
    private const val BASE = "https://www.youtube.com/youtubei/v1"
    const val DEFAULT_AGENT = "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip"
    private val ID = Regex("^[A-Za-z0-9_-]{11}$")

    /** The 11-character video id from a pasted link (watch, youtu.be, shorts, embed, music.youtube.com) or a bare id. */
    fun videoIdOf(text: String): String? {
        val t = text.trim()
        if (ID.matches(t)) return t
        val uri = runCatching { java.net.URI(if ("://" in t) t else "https://$t") }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val candidate = when {
            host == "youtu.be" -> uri.path?.trim('/')?.substringBefore('/')
            host == "youtube.com" || host == "music.youtube.com" || host == "youtube-nocookie.com" -> {
                val path = uri.path.orEmpty().trim('/')
                when {
                    path == "watch" -> uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter("v=")
                    path.startsWith("shorts/") || path.startsWith("embed/") || path.startsWith("live/") -> path.substringAfter('/').substringBefore('/')
                    else -> null
                }
            }
            else -> null
        }
        return candidate?.takeIf { ID.matches(it) }
    }

    private fun client(name: String, version: String, extra: JSONObject.() -> Unit = {}) =
        JSONObject().put("clientName", name).put("clientVersion", version).put("hl", "en").also(extra)

    fun searchBody(query: String): String = JSONObject()
        .put("context", JSONObject().put("client", client("WEB", "2.20240304.00.00")))
        .put("query", query)
        // Only videos, not channels, playlists or Shorts shelves.
        .put("params", "EgIQAQ%3D%3D")
        .toString()

    /**
     * The "app" we pretend to be when asking for the stream. YouTube serves direct audio links to some of them and refuses
     * others, and that changes over time, so [resolve] tries them in turn.
     */
    class Client(val name: String, val version: String, val agent: String, val id: Int, val extra: JSONObject.() -> Unit)

    val CLIENTS = listOf(
        Client("ANDROID_VR", "1.60.19", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip", 28) {
            put("deviceMake", "Oculus"); put("deviceModel", "Quest 3"); put("androidSdkVersion", 32); put("osName", "Android"); put("osVersion", "12L")
        },
        Client("ANDROID", "20.10.38", DEFAULT_AGENT, 3) { put("androidSdkVersion", 30); put("osName", "Android"); put("osVersion", "11") },
    )

    fun playerBody(id: String, c: Client = CLIENTS[0]): String = JSONObject()
        .put("context", JSONObject().put("client", client(c.name, c.version, c.extra)))
        .put("videoId", id)
        .put("contentCheckOk", true).put("racyCheckOk", true)
        .toString()

    private fun text(o: JSONObject?): String {
        if (o == null) return ""
        o.optString("simpleText").takeIf { it.isNotEmpty() }?.let { return it }
        val runs = o.optJSONArray("runs") ?: return ""
        return buildString { for (i in 0 until runs.length()) append(runs.getJSONObject(i).optString("text")) }
    }

    /** Walks the (deeply nested, often reshuffled) search reply and collects every videoRenderer, whatever shelf it sits in. */
    fun parseSearch(json: String): List<AudioItem> {
        val out = LinkedHashMap<String, AudioItem>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val v = node.optJSONObject("videoRenderer")
                    if (v != null) {
                        val id = v.optString("videoId")
                        val title = text(v.optJSONObject("title"))
                        if (id.isNotEmpty() && title.isNotEmpty() && id !in out) {
                            val channel = text(v.optJSONObject("ownerText")).ifEmpty { text(v.optJSONObject("longBylineText")) }
                            out[id] = AudioItem(id, title, channel, text(v.optJSONObject("lengthText")))
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) walk(node.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        runCatching { walk(JSONObject(json)) }
        return out.values.toList()
    }

    /** Picks the audio-only stream to play: AAC (m4a) first because every Android version decodes it, then the highest bitrate. */
    fun parseStream(json: String, agent: String = DEFAULT_AGENT): YtResult<AudioStream> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return YtResult.Failed(YtProblem.OTHER, "bad reply")
        val status = root.optJSONObject("playabilityStatus")
        val state = status?.optString("status").orEmpty()
        if (state.isNotEmpty() && state != "OK") {
            val reason = status?.optString("reason")?.takeIf { it.isNotEmpty() }
            val problem = when (state) {
                "LOGIN_REQUIRED" -> YtProblem.BLOCKED
                "UNPLAYABLE", "ERROR", "CONTENT_CHECK_REQUIRED", "AGE_CHECK_REQUIRED" -> YtProblem.UNAVAILABLE
                else -> YtProblem.OTHER
            }
            return YtResult.Failed(problem, reason ?: state)
        }
        val streaming = root.optJSONObject("streamingData") ?: return YtResult.Failed(YtProblem.BLOCKED, "no streams")
        data class Candidate(val url: String, val aac: Boolean, val bitrate: Int, val mime: String)
        val candidates = ArrayList<Candidate>()
        for (key in listOf("adaptiveFormats", "formats")) {
            val list = streaming.optJSONArray(key) ?: continue
            for (i in 0 until list.length()) {
                val f = list.getJSONObject(i)
                val mime = f.optString("mimeType")
                val url = f.optString("url")
                // A format with only a "signatureCipher" needs YouTube's player script to decode; skip it.
                if (url.isEmpty() || !mime.startsWith("audio/")) continue
                candidates += Candidate(url, "mp4a" in mime || mime.startsWith("audio/mp4"), f.optInt("bitrate"), mime)
            }
        }
        val best = candidates.sortedWith(compareByDescending<Candidate> { it.aac }.thenByDescending { it.bitrate }).firstOrNull()
            ?: return YtResult.Failed(YtProblem.NO_AUDIO)
        val details = root.optJSONObject("videoDetails")
        return YtResult.Ok(
            AudioStream(
                best.url,
                details?.optString("title")?.takeIf { it.isNotEmpty() },
                details?.optString("author")?.takeIf { it.isNotEmpty() },
                agent,
                if (best.mime.startsWith("audio/webm")) "webm" else "m4a",
            ),
        )
    }

    private fun post(endpoint: String, body: String, userAgent: String, clientId: Int? = null, clientVersion: String? = null): YtResult<String> {
        val c = URL("$BASE/$endpoint?prettyPrint=false").openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 12_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", userAgent)
            if (clientId != null) { c.setRequestProperty("X-YouTube-Client-Name", clientId.toString()); c.setRequestProperty("X-YouTube-Client-Version", clientVersion.orEmpty()) }
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            if (code == 200) YtResult.Ok(c.inputStream.bufferedReader().use { it.readText() })
            else YtResult.Failed(if (code == 403 || code == 429) YtProblem.BLOCKED else YtProblem.OTHER, "HTTP $code")
        } catch (e: IOException) {
            YtResult.Failed(YtProblem.OFFLINE, e.message)
        } finally {
            c.disconnect()
        }
    }

    /** Blocking: call from a background thread. */
    fun search(query: String): YtResult<List<AudioItem>> =
        when (val r = post("search", searchBody(query), "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")) {
            is YtResult.Failed -> r
            is YtResult.Ok -> parseSearch(r.value).let { if (it.isEmpty()) YtResult.Failed(YtProblem.OTHER, "no results") else YtResult.Ok(it) }
        }

    /**
     * Blocking: call from a background thread. The link is valid for a few hours, so resolve right before playing.
     * Tries each [CLIENTS] entry until one gives a stream; if none does, reports the most telling failure with every attempt in the detail.
     */
    fun resolve(id: String): YtResult<AudioStream> {
        val failures = ArrayList<Pair<String, YtResult.Failed>>()
        for (c in CLIENTS) {
            val r = post("player", playerBody(id, c), c.agent, c.id, c.version)
            val result = when (r) {
                is YtResult.Failed -> r
                is YtResult.Ok -> when (val parsed = parseStream(r.value, c.agent)) {
                    is YtResult.Ok -> return parsed
                    is YtResult.Failed -> parsed
                }
            }
            failures += c.name to result
            if (result.problem == YtProblem.OFFLINE) break // no point trying the others
        }
        val order = listOf(YtProblem.OFFLINE, YtProblem.UNAVAILABLE, YtProblem.NO_AUDIO, YtProblem.BLOCKED, YtProblem.OTHER)
        val best = failures.minByOrNull { order.indexOf(it.second.problem) }?.second?.problem ?: YtProblem.OTHER
        return YtResult.Failed(best, failures.joinToString("; ") { (n, f) -> "$n: ${f.detail ?: f.problem}" })
    }

    /**
     * Blocking: saves the stream into [dest] (written as a ".part" file first, renamed when complete) in 1 MB pieces, the way the
     * YouTube apps ask for it (one request for the whole file is throttled). [onProgress] gets bytes done and the total (or -1).
     */
    fun download(stream: AudioStream, dest: java.io.File, onProgress: (Long, Long) -> Unit): YtResult<java.io.File> {
        val part = java.io.File(dest.parentFile, dest.name + ".part")
        try {
            dest.parentFile?.mkdirs()
            var total = -1L
            var done = 0L
            part.outputStream().use { out ->
                while (total < 0 || done < total) {
                    val c = URL(stream.url).openConnection() as HttpURLConnection
                    try {
                        c.connectTimeout = 10_000
                        c.readTimeout = 20_000
                        c.setRequestProperty("User-Agent", stream.agent)
                        c.setRequestProperty("Range", "bytes=$done-${done + CHUNK - 1}")
                        val code = c.responseCode
                        if (code != 200 && code != 206) {
                            part.delete()
                            return YtResult.Failed(if (code == 403 || code == 429) YtProblem.BLOCKED else YtProblem.OTHER, "download HTTP $code")
                        }
                        val range = c.getHeaderField("Content-Range") // "bytes 0-1048575/3456789"
                        if (code == 206 && range != null) total = range.substringAfter('/').toLongOrNull() ?: -1L
                        c.inputStream.use { input ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                done += n
                                onProgress(done, total)
                            }
                        }
                        if (code == 200) break // the server ignored the range and sent everything
                        if (total < 0) break
                    } finally {
                        c.disconnect()
                    }
                }
            }
            if (done == 0L) { part.delete(); return YtResult.Failed(YtProblem.OTHER, "empty download") }
            dest.delete()
            if (!part.renameTo(dest)) { part.delete(); return YtResult.Failed(YtProblem.OTHER, "could not save the file") }
            return YtResult.Ok(dest)
        } catch (e: IOException) {
            part.delete()
            return YtResult.Failed(YtProblem.OFFLINE, e.message)
        }
    }

    private const val CHUNK = 1_048_576L
}

/** Songs saved from YouTube: "Title [videoId].m4a" in one folder, so the id says what is already saved. */
object YtFiles {
    private val ID_IN_NAME = Regex("\\s*\\[([A-Za-z0-9_-]{11})]\\.[A-Za-z0-9]+$")

    fun fileName(title: String, id: String, ext: String): String {
        val clean = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(80).trim().ifEmpty { "YouTube" }
        return "$clean [$id].$ext"
    }

    /** The video id a saved file was made from, or null for any other file. */
    fun idOf(file: java.io.File): String? = ID_IN_NAME.find(file.name)?.groupValues?.get(1)

    /** The saved songs, newest first (finished ones only, not half-downloaded ".part" files). */
    fun list(dir: java.io.File): List<java.io.File> =
        dir.listFiles()?.filter { it.isFile && idOf(it) != null && it.length() > 0 }?.sortedByDescending { it.lastModified() } ?: emptyList()
}

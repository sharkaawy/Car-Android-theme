package com.sharkaawy.carlauncher.data

import com.sharkaawy.carlauncher.media.Audio
import com.sharkaawy.carlauncher.shared.DeviceStatus
import com.sharkaawy.carlauncher.shared.NowPlaying
import com.sharkaawy.carlauncher.shared.StreamLinks
import com.sharkaawy.carlauncher.shared.Protocol
import com.sharkaawy.carlauncher.shared.UnitItem
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * A tiny web server on the unit. A phone browser opens its page (GET /, PIN, upload), and the phone app uses the /api calls:
 * /api/info (who is this), /api/pair (PIN -> token), /upload (phone -> unit), /api/files and /api/download (unit -> phone).
 * It speaks just enough HTTP for that. Plain Java only, so it is tested on a normal JVM.
 */
/** The car's position as a Google Maps link, when it was noted, and whether it is the parked spot (false = live position while driving). */
data class CarSpot(val url: String, val whenMs: Long, val parked: Boolean)

class HttpReceiver(
    private val pin: String,
    private val dirFor: (ReceiveKind) -> File,
    private val listener: Listener,
    private val tokens: Tokens = Tokens.NONE,
    private val provider: Provider = Provider.NONE,
    private val licensing: Licensing = Licensing.NONE,
    private val player: Player = Player.NONE,
    private val unitName: String = "Car Launcher",
    private val maxFileBytes: Long = 8L * 1024 * 1024 * 1024,
    private val pageHtml: String = RECEIVE_PAGE,
) {
    interface Listener {
        fun onProgress(name: String, done: Long, total: Long)
        fun onSaved(file: File, kind: ReceiveKind, device: String)
        fun onFailed(name: String, reason: String, device: String)
        /** A file went from the unit to a phone ([ok] false if the transfer broke off). */
        fun onServed(name: String, bytes: Long, device: String, ok: Boolean) {}
    }

    /** Phones that entered the PIN once get a token, so they can come back without it. */
    interface Tokens {
        fun issue(device: String): String
        fun nameOf(token: String): String?

        companion object {
            val NONE = object : Tokens {
                override fun issue(device: String) = ""
                override fun nameOf(token: String): String? = null
            }
        }
    }

    /** What the unit offers to the phone: a list, and the file behind each id. Only files the provider names can ever be fetched. */
    interface Provider {
        fun items(): List<UnitItem>
        fun fileFor(id: String): File?
        /** A Google Maps link that draws the route of the trip that started at [start] ("2026-11-22 07:38"), or null when there is no route. */
        fun tripRoute(start: String): String? = null
        /** The route of the trip that started at [start] as JSON {"pts":[[lat,lon],...]} (about 60 spread points), or null when there is none. */
        fun tripTrack(start: String): String? = null
        /** The phone's fuel entry (JSON liters, price, odo, full, date): adds it to the unit's fuel log. False when the body is not an entry. */
        fun addFuel(body: String): Boolean = false
        /** The unit's fuel log as JSON {"entries":[{date, liters, price, odo, full}]}, newest first. */
        fun fuelList(): String? = null
        /** The car settings shared with the phone (odometer start, tank, fuel price): [body] = the fields the phone changed (JSON), or null to only read. Answers with all of them as JSON. */
        fun carSettings(body: String?): String? = null
        /** The car's own picture on the dashboard (PNG), or null for the one that comes with the app. */
        fun carImage(): ByteArray? = null
        /** Sets the car's picture from a PNG, or with null goes back to the app's own. Null when it worked, otherwise why not. */
        fun setCarImage(png: ByteArray?): String? = "unsupported"
        /** A picture of the unit's screen (JPEG) while the app is in front, or null when another app is. */
        fun screenshot(): ByteArray? = null
        /** Where the car is: its parked spot or, while driving, its live position. Null when it has no position yet. */
        fun carSpot(): CarSpot? = null
        /** What the user sent to the phone from the unit's screen and the phone has not taken yet. */
        fun outbox(): List<UnitItem> = emptyList()
        /** The phone has the outbox file [id]: stop offering it. */
        fun delivered(id: String) {}
        /** The phone sends its service list; this merges it in and returns the merged list as JSON (the car's odometer too), or null when the body is not a list. */
        fun maintenanceSync(body: String): String? = null

        companion object {
            val NONE = object : Provider {
                override fun items(): List<UnitItem> = emptyList()
                override fun fileFor(id: String): File? = null
            }
        }
    }

    /** The unit's audio player, for the phone's remote: what is playing, and playing / controlling it. Called from the server's threads. */
    interface Player {
        fun nowPlaying(): NowPlaying
        /** Plays the audio file at [path]; with [enqueue] adds it to the queue instead. */
        fun playPath(path: String, enqueue: Boolean)
        /** Null when the link is being played; otherwise why not ("link"). */
        fun playUrl(url: String, title: String): String?
        fun control(cmd: String, positionMs: Long)
        /** Starts navigation to a place shared from the phone (a maps link, a geo: link, coordinates). False when the text is no place. */
        fun navigate(text: String): Boolean = false

        companion object {
            val NONE = object : Player {
                override fun nowPlaying() = NowPlaying(false)
                override fun playPath(path: String, enqueue: Boolean) {}
                override fun playUrl(url: String, title: String): String? = "link"
                override fun control(cmd: String, positionMs: Long) {}
            }
        }
    }

    /** The theme licence side: the unit's id and state, and taking or removing a licence the owner's phone sends. */
    interface Licensing {
        fun status(): DeviceStatus
        /** Null when installed; otherwise why not: "bad", "device" or "nokey". */
        fun install(license: String, from: String): String?
        fun remove(from: String)

        companion object {
            val NONE = object : Licensing {
                override fun status() = DeviceStatus("", DeviceStatus.OPEN, 0, "")
                override fun install(license: String, from: String): String? = "nokey"
                override fun remove(from: String) {}
            }
        }
    }

    var port: Int = 0
        private set
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "receive").apply { isDaemon = true } }
    @Volatile private var wrongAttempts = 0

    /** Starts listening on [preferredPort] or the next free one; returns the port. */
    fun start(preferredPort: Int = Protocol.DEFAULT_PORT): Int {
        var last: IOException? = null
        for (p in preferredPort..preferredPort + 20) {
            try {
                val s = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(p)) }
                server = s
                port = s.localPort
                pool.execute { acceptLoop(s) }
                return port
            } catch (e: IOException) { last = e }
        }
        throw last ?: IOException("no free port")
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        pool.shutdownNow()
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val c = try { s.accept() } catch (_: IOException) { return }
            runCatching { pool.execute { runCatching { handle(c) }; runCatching { c.close() } } }.onFailure { runCatching { c.close() } }
        }
    }

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>)

    private fun readRequest(input: InputStream): Request? {
        val head = StringBuilder()
        while (head.length < 16 * 1024) {
            val b = input.read()
            if (b < 0) return null
            head.append(b.toChar())
            if (head.endsWith("\r\n\r\n")) break
        }
        val lines = head.toString().split("\r\n")
        val parts = lines.firstOrNull()?.split(' ') ?: return null
        if (parts.size < 2) return null
        val target = parts[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate {
            val k = it.substringBefore('=')
            val v = it.substringAfter('=', "")
            decode(k) to decode(v)
        }
        val headers = lines.drop(1).filter { ':' in it }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        return Request(parts[0].uppercase(), path, query, headers)
    }

    private fun decode(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun handle(socket: Socket) {
        socket.soTimeout = 30_000
        val input = BufferedInputStream(socket.getInputStream(), 64 * 1024)
        val out = socket.getOutputStream()
        val req = readRequest(input) ?: return
        when {
            req.method == "GET" && (req.path == "/" || req.path == "/index.html") -> reply(out, 200, "text/html; charset=utf-8", pageHtml)
            req.method == "GET" && req.path == "/api/info" ->
                reply(out, 200, JSON, JSONObject().put("app", "CarLauncher").put("unit", unitName).put("v", Protocol.VERSION).toString())
            req.method == "POST" && req.path == "/api/pair" -> pair(req, out)
            req.method == "POST" && req.path == "/upload" -> upload(req, input, out)
            req.method == "GET" && req.path == "/api/files" -> files(req, out)
            req.method == "GET" && req.path == "/api/download" -> download(req, out)
            req.method == "GET" && req.path == "/api/outbox" -> { authorize(req, out)?.let { reply(out, 200, JSON, Protocol.itemsToJson(provider.outbox())) } }
            req.method == "POST" && req.path == "/api/delivered" -> { authorize(req, out)?.let { provider.delivered(req.query["id"].orEmpty()); reply(out, 200, JSON, """{"ok":true}""") } }
            req.method == "POST" && req.path == "/api/navigate" -> { authorize(req, out)?.let { if (player.navigate(req.query["text"].orEmpty().take(1500))) reply(out, 200, JSON, """{"ok":true}""") else reply(out, 400, JSON, """{"error":"place"}""") } }
            req.method == "GET" && req.path == "/api/car/location" -> { authorize(req, out)?.let { carLocation(out) } }
            req.method == "GET" && req.path == "/api/trip/route" -> { authorize(req, out)?.let { tripRoute(req, out) } }
            req.method == "GET" && req.path == "/api/trip/track" -> { authorize(req, out)?.let { tripTrack(req, out) } }
            req.method == "POST" && req.path == "/api/fuel" -> fuel(req, input, out)
            req.method == "GET" && req.path == "/api/carsettings" -> { authorize(req, out)?.let { provider.carSettings(null)?.let { reply(out, 200, JSON, it) } ?: reply(out, 404, JSON, """{"error":"none"}""") } }
            req.method == "POST" && req.path == "/api/carsettings" -> carSettings(req, input, out)
            req.method == "GET" && req.path == "/api/carimage" -> { authorize(req, out)?.let { provider.carImage()?.let { replyBytes(out, "image/png", it) } ?: reply(out, 404, JSON, """{"error":"none"}""") } }
            req.method == "POST" && req.path == "/api/carimage" -> carImage(req, input, out)
            req.method == "GET" && req.path == "/api/screenshot" -> { authorize(req, out)?.let { runCatching { provider.screenshot() }.getOrNull()?.let { replyBytes(out, "image/jpeg", it) } ?: reply(out, 409, JSON, """{"error":"away"}""") } }
            req.method == "GET" && req.path == "/api/fuel" -> { authorize(req, out)?.let { provider.fuelList()?.let { reply(out, 200, JSON, it) } ?: reply(out, 404, JSON, """{"error":"none"}""") } }
            req.method == "GET" && req.path == "/api/nowplaying" -> { authorize(req, out)?.let { reply(out, 200, JSON, NowPlaying.toJson(player.nowPlaying())) } }
            req.method == "POST" && req.path == "/api/control" -> { authorize(req, out)?.let { player.control(req.query["cmd"].orEmpty(), req.query["pos"]?.toLongOrNull() ?: 0); reply(out, 200, JSON, """{"ok":true}""") } }
            req.method == "POST" && req.path == "/api/maintenance" -> maintenance(req, input, out)
            req.method == "POST" && req.path == "/api/playurl" -> playUrl(req, out)
            req.method == "POST" && req.path == "/api/play" -> playItem(req, out)
            req.method == "GET" && req.path == "/api/device" -> { authorize(req, out)?.let { reply(out, 200, JSON, DeviceStatus.toJson(licensing.status())) } }
            req.method == "POST" && req.path == "/api/license" -> license(req, input, out)
            req.method == "POST" && req.path == "/api/license/remove" -> { authorize(req, out)?.let { licensing.remove(it); reply(out, 200, JSON, """{"ok":true}""") } }
            else -> reply(out, 404, "text/plain; charset=utf-8", "Not found")
        }
    }

    private fun pinOk(given: String): Boolean = MessageDigest.isEqual(given.toByteArray(), pin.toByteArray())

    /** Who is asking: the phone's name, or null (and the reply already sent) when neither a token nor the PIN is right. */
    private fun authorize(req: Request, out: OutputStream): String? {
        if (wrongAttempts >= MAX_WRONG_PINS) { reply(out, 429, JSON, """{"error":"locked"}"""); return null }
        val token = req.query["token"]
        if (token != null) tokens.nameOf(token)?.let { return it }
        val given = req.query["pin"]
        if (given != null && pinOk(given)) return req.query["device"]?.let { ReceiveRules.safeName(it) } ?: "browser"
        if (token != null || given != null) wrongAttempts++
        reply(out, 403, JSON, """{"error":"pin"}""")
        return null
    }

    private fun pair(req: Request, out: OutputStream) {
        if (wrongAttempts >= MAX_WRONG_PINS) return reply(out, 429, JSON, """{"error":"locked"}""")
        if (!pinOk(req.query["pin"].orEmpty())) { wrongAttempts++; return reply(out, 403, JSON, """{"error":"pin"}""") }
        val device = ReceiveRules.safeName(req.query["device"].orEmpty().ifEmpty { "phone" })
        val token = tokens.issue(device)
        if (token.isEmpty()) return reply(out, 500, JSON, """{"error":"pairing"}""")
        reply(out, 200, JSON, JSONObject().put("token", token).put("unit", unitName).toString())
    }

    private fun license(req: Request, input: InputStream, out: OutputStream) {
        val device = authorize(req, out) ?: return
        val length = req.headers["content-length"]?.toIntOrNull() ?: return reply(out, 411, JSON, """{"error":"length"}""")
        if (length !in 1..MAX_LICENSE_BYTES) return reply(out, 413, JSON, """{"error":"size"}""")
        val body = ByteArray(length)
        var read = 0
        while (read < length) { val n = input.read(body, read, length - read); if (n < 0) return; read += n }
        val why = licensing.install(String(body, Charsets.UTF_8).trim(), device)
        if (why == null) reply(out, 200, JSON, """{"ok":true}""") else reply(out, 400, JSON, """{"error":"$why"}""")
    }

    /** The phone's service list in the body; the answer is the merged list (see MaintSync). Small, so it is read like a licence. */
    private fun maintenance(req: Request, input: InputStream, out: OutputStream) {
        authorize(req, out) ?: return
        val length = req.headers["content-length"]?.toIntOrNull() ?: return reply(out, 411, JSON, """{"error":"length"}""")
        if (length !in 2..MAX_LICENSE_BYTES) return reply(out, 413, JSON, """{"error":"size"}""")
        val body = ByteArray(length)
        var read = 0
        while (read < length) { val n = input.read(body, read, length - read); if (n < 0) return; read += n }
        val merged = runCatching { provider.maintenanceSync(String(body, Charsets.UTF_8)) }.getOrNull()
        if (merged == null) reply(out, 400, JSON, """{"error":"bad"}""") else reply(out, 200, JSON, merged)
    }

    private fun playUrl(req: Request, out: OutputStream) {
        authorize(req, out) ?: return
        val url = req.query["url"].orEmpty().trim()
        if (!StreamLinks.isStreamUrl(url)) return reply(out, 400, JSON, """{"error":"link"}""")
        val why = player.playUrl(url, req.query["title"].orEmpty().ifBlank { StreamLinks.titleOf(url) })
        if (why == null) reply(out, 200, JSON, """{"ok":true}""") else reply(out, 400, JSON, """{"error":"$why"}""")
    }

    /** Plays one of the files the provider offered, if it is audio: nothing else the provider lists (a backup, a video) is ever played or opened here. */
    private fun carLocation(out: OutputStream) {
        val spot = provider.carSpot() ?: return reply(out, 404, JSON, """{"error":"nofix"}""")
        reply(out, 200, JSON, JSONObject().put("url", spot.url).put("when", spot.whenMs).put("parked", spot.parked).toString())
    }

    private fun tripTrack(req: Request, out: OutputStream) {
        val json = provider.tripTrack(req.query["start"].orEmpty()) ?: return reply(out, 404, JSON, """{"error":"noroute"}""")
        reply(out, 200, JSON, json)
    }
    private fun fuel(req: Request, input: InputStream, out: OutputStream) {
        authorize(req, out) ?: return
        val length = req.headers["content-length"]?.toIntOrNull() ?: return reply(out, 411, JSON, """{"error":"length"}""")
        if (length !in 2..4096) return reply(out, 413, JSON, """{"error":"size"}""")
        val body = ByteArray(length)
        var read = 0
        while (read < length) { val n = input.read(body, read, length - read); if (n < 0) return; read += n }
        if (runCatching { provider.addFuel(String(body, Charsets.UTF_8)) }.getOrDefault(false)) reply(out, 200, JSON, """{"ok":true}""") else reply(out, 400, JSON, """{"error":"bad"}""")
    }
    private fun carSettings(req: Request, input: InputStream, out: OutputStream) {
        authorize(req, out) ?: return
        val length = req.headers["content-length"]?.toIntOrNull() ?: return reply(out, 411, JSON, """{"error":"length"}""")
        if (length !in 2..2048) return reply(out, 413, JSON, """{"error":"size"}""")
        val body = ByteArray(length)
        var read = 0
        while (read < length) { val n = input.read(body, read, length - read); if (n < 0) return; read += n }
        val res = runCatching { provider.carSettings(String(body, Charsets.UTF_8)) }.getOrNull()
        if (res != null) reply(out, 200, JSON, res) else reply(out, 400, JSON, """{"error":"bad"}""")
    }
    /** The phone sends the car's picture (a PNG with a see-through background), or ?reset=1 to go back to the app's own. */
    private fun carImage(req: Request, input: InputStream, out: OutputStream) {
        authorize(req, out) ?: return
        if (req.query["reset"] == "1") {
            val why = runCatching { provider.setCarImage(null) }.getOrElse { it.message ?: "failed" }
            return if (why == null) reply(out, 200, JSON, """{"ok":true}""") else reply(out, 400, JSON, JSONObject().put("error", why).toString())
        }
        val length = req.headers["content-length"]?.toIntOrNull() ?: return reply(out, 411, JSON, """{"error":"length"}""")
        if (length !in 34..MAX_CAR_IMAGE_BYTES) return reply(out, 413, JSON, """{"error":"size"}""")
        val body = ByteArray(length)
        var read = 0
        while (read < length) { val n = input.read(body, read, length - read); if (n < 0) return; read += n }
        val why = runCatching { provider.setCarImage(body) }.getOrElse { it.message ?: "failed" }
        if (why == null) reply(out, 200, JSON, """{"ok":true}""") else reply(out, 400, JSON, JSONObject().put("error", why).toString())
    }

    private fun replyBytes(out: OutputStream, type: String, bytes: ByteArray) {
        out.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun tripRoute(req: Request, out: OutputStream) {
        val url = provider.tripRoute(req.query["start"].orEmpty())
            ?: return reply(out, 404, JSON, """{"error":"noroute"}""")
        reply(out, 200, JSON, JSONObject().put("url", url).toString())
    }

    private fun playItem(req: Request, out: OutputStream) {
        authorize(req, out) ?: return
        val file = provider.fileFor(req.query["id"].orEmpty())?.takeIf { it.isFile && Audio.isAudio(it.name) }
            ?: return reply(out, 404, JSON, """{"error":"gone"}""")
        player.playPath(file.absolutePath, enqueue = false)
        reply(out, 200, JSON, """{"ok":true}""")
    }

    private fun files(req: Request, out: OutputStream) {
        authorize(req, out) ?: return
        reply(out, 200, JSON, Protocol.itemsToJson(provider.items()))
    }

    private fun download(req: Request, out: OutputStream) {
        val device = authorize(req, out) ?: return
        val file = provider.fileFor(req.query["id"].orEmpty())?.takeIf { it.isFile }
            ?: return reply(out, 404, JSON, """{"error":"gone"}""")
        val length = file.length()
        var sent = 0L
        var ok = false
        try {
            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: $length\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                var lastReport = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    sent += n
                    val now = System.currentTimeMillis()
                    if (now - lastReport > 250) { lastReport = now; listener.onProgress(file.name, sent, length) }
                }
            }
            out.flush()
            ok = sent == length
        } catch (_: Exception) {
        } finally {
            listener.onServed(file.name, sent, device, ok)
        }
    }

    private fun upload(req: Request, input: InputStream, out: OutputStream) {
        val device = authorize(req, out) ?: return
        val length = req.headers["content-length"]?.toLongOrNull() ?: return reply(out, 411, JSON, """{"error":"length"}""")
        val name = ReceiveRules.safeName(req.query["name"].orEmpty())
        if (length < 0 || length > maxFileBytes) return reply(out, 413, JSON, """{"error":"size"}""")
        val kind = ReceiveRules.kindOf(name)
        val dir = dirFor(kind).also { it.mkdirs() }
        if (!dir.isDirectory) return fail(out, name, 500, "folder", device)
        if (dir.usableSpace < length + MIN_FREE_BYTES) return fail(out, name, 507, "space", device)
        val finalName = ReceiveRules.uniqueName(dir, name)
        val part = File(dir, ".$finalName.part")
        try {
            part.outputStream().use { file ->
                val buf = ByteArray(64 * 1024)
                var left = length
                var done = 0L
                var lastReport = 0L
                while (left > 0) {
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) throw IOException("connection closed")
                    file.write(buf, 0, n)
                    left -= n; done += n
                    val now = System.currentTimeMillis()
                    if (now - lastReport > 250) { lastReport = now; listener.onProgress(finalName, done, length) }
                }
            }
            val target = File(dir, finalName)
            if (!part.renameTo(target)) throw IOException("cannot save")
            listener.onProgress(finalName, length, length)
            listener.onSaved(target, kind, device)
            // "play=1" starts it on the unit's player, "play=queue" adds it to what is playing (a phone sending several songs).
            val mode = req.query["play"]
            if (kind == ReceiveKind.AUDIO && (mode == "1" || mode == "queue")) player.playPath(target.absolutePath, enqueue = mode == "queue")
            reply(out, 200, "application/json; charset=utf-8", """{"ok":true,"kind":"${kind.name}"}""")
        } catch (e: Exception) {
            part.delete()
            listener.onFailed(finalName, e.message ?: e.javaClass.simpleName, device)
            runCatching { reply(out, 500, JSON, """{"error":"write"}""") }
        }
    }

    private fun fail(out: OutputStream, name: String, status: Int, why: String, device: String) {
        listener.onFailed(name, why, device)
        reply(out, status, JSON, """{"error":"$why"}""")
    }

    private fun reply(out: OutputStream, status: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val text = when (status) { 200 -> "OK"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 411 -> "Length Required"; 413 -> "Payload Too Large"; 429 -> "Too Many Requests"; 507 -> "Insufficient Storage"; else -> "Error" }
        out.write("HTTP/1.1 $status $text\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    companion object {
        const val MAX_WRONG_PINS = 8
        const val MAX_LICENSE_BYTES = 8 * 1024
        const val MAX_CAR_IMAGE_BYTES = 8 * 1024 * 1024
        const val MIN_FREE_BYTES = 50L * 1024 * 1024
        private const val JSON = "application/json; charset=utf-8"
    }
}

/** The page the phone opens. Arabic when the phone's language is Arabic, English otherwise. */
const val RECEIVE_PAGE = """<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Car Launcher</title>
<style>
body{font-family:sans-serif;background:#0a0e14;color:#fff;margin:0;padding:18px;max-width:560px;margin-inline:auto}
h2{margin:0 0 6px}p{color:#cfd6ee;margin:6px 0 14px}
input[type=text]{font-size:28px;letter-spacing:8px;text-align:center;width:100%;box-sizing:border-box;padding:10px;border-radius:12px;border:2px solid #4a6;background:#111826;color:#fff}
input[type=file]{width:100%;margin:14px 0;color:#fff}
button{width:100%;font-size:20px;padding:14px;border:0;border-radius:14px;background:#ff9230;color:#1a0e00;font-weight:bold}
.row{background:#111826;border-radius:12px;padding:10px;margin-top:10px;word-break:break-all}
.bar{height:8px;background:#26304a;border-radius:4px;margin-top:6px;overflow:hidden}.bar i{display:block;height:100%;width:0;background:#69f0ae}
.err{color:#ffd740}.ok{color:#69f0ae}
</style></head><body>
<h2 id="t"></h2><p id="h"></p>
<input id="pin" type="text" inputmode="numeric" maxlength="4" autocomplete="off">
<input id="f" type="file" multiple>
<button id="go"></button>
<div id="list"></div>
<script>
var ar=(navigator.language||'').toLowerCase().indexOf('ar')==0;
var T=ar?{t:'ارسال ملفات للشاشة',h:'اكتب الرقم السري الظاهر على الشاشة، واختار الملفات.',go:'ارسال',pick:'اختار ملفات اولا',pin:'اكتب الرقم السري (4 ارقام)',bad:'الرقم السري غلط',lock:'محاولات كتير غلط. اقفل الصفحة على الشاشة وافتحها تاني.',space:'مفيش مساحة كفاية على الشاشة',done:'تم',fail:'فشل'}
:{t:'Send files to the unit',h:'Type the PIN shown on the unit, then choose files.',go:'Send',pick:'Choose files first',pin:'Type the 4-digit PIN',bad:'Wrong PIN',lock:'Too many wrong tries. Close and reopen the receiver on the unit.',space:'Not enough space on the unit',done:'Done',fail:'Failed'};
if(ar){document.body.dir='rtl'}
document.getElementById('t').textContent=T.t;document.getElementById('h').textContent=T.h;document.getElementById('go').textContent=T.go;
var busy=false;
function row(name){var d=document.createElement('div');d.className='row';d.innerHTML='<div></div><div class="bar"><i></i></div><div class="s"></div>';d.firstChild.textContent=name;document.getElementById('list').appendChild(d);return d}
function send(file,pin,next){
 var d=row(file.name),bar=d.querySelector('i'),s=d.querySelector('.s');
 var x=new XMLHttpRequest();
 x.open('POST','/upload?pin='+encodeURIComponent(pin)+'&name='+encodeURIComponent(file.name));
 x.upload.onprogress=function(e){if(e.lengthComputable){var p=Math.round(e.loaded*100/e.total);bar.style.width=p+'%';s.textContent=p+'%'}};
 x.onload=function(){
  if(x.status==200){bar.style.width='100%';s.className='s ok';s.textContent=T.done;next(true)}
  else{var m=T.fail;if(x.status==403)m=T.bad;if(x.status==429)m=T.lock;if(x.status==507)m=T.space;s.className='s err';s.textContent=m;next(x.status!=403&&x.status!=429)}
 };
 x.onerror=function(){s.className='s err';s.textContent=T.fail;next(true)};
 x.send(file);
}
var hp=(location.hash.match(/pin=(\d{4})/)||[])[1];if(hp)document.getElementById('pin').value=hp;
document.getElementById('go').onclick=function(){
 if(busy)return;var fs=document.getElementById('f').files,pin=document.getElementById('pin').value.trim();
 if(!fs.length){alert(T.pick);return}
 if(pin.length!=4){alert(T.pin);return}
 busy=true;var i=0;
 (function loop(){ if(i>=fs.length){busy=false;return} send(fs[i++],pin,function(cont){ if(cont)loop(); else busy=false }) })();
};
</script></body></html>"""

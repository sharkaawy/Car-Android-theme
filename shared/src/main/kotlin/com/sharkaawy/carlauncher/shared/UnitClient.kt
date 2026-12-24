package com.sharkaawy.carlauncher.shared

import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The server said no (or something else went wrong): [code] is its short reason ("pin", "locked", "space", "size", "folder", "write"…). */
class UnitException(val status: Int, val code: String) : IOException("HTTP $status $code")

/** The phone's side of the conversation with the unit; plain Java networking so it is tested against the real server on a normal JVM. */
object UnitClient {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun open(host: String, port: Int, path: String, method: String, timeoutMs: Int = 8_000): HttpURLConnection =
        (URL("http://$host:$port$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = timeoutMs
            readTimeout = 30_000
            useCaches = false
        }

    private fun fail(c: HttpURLConnection): Nothing {
        val body = runCatching { (c.errorStream ?: c.inputStream).readBytes().toString(Charsets.UTF_8) }.getOrDefault("")
        val code = runCatching { JSONObject(body).optString("error") }.getOrDefault("").ifEmpty { "http" }
        throw UnitException(c.responseCode, code)
    }

    private fun json(c: HttpURLConnection): String {
        if (c.responseCode != 200) fail(c)
        return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** Is there a Car Launcher unit at this address? Null if not (or it does not answer in time). */
    fun info(host: String, port: Int, timeoutMs: Int = 3_000): UnitInfo? = runCatching {
        val c = open(host, port, "/api/info", "GET", timeoutMs)
        try {
            val o = JSONObject(json(c))
            if (o.optString("app") != "CarLauncher") null else UnitInfo(o.optString("unit"), o.optInt("v", 1))
        } finally { c.disconnect() }
    }.getOrNull()

    /** Trades the PIN shown on the unit for a token that lets this phone in later without the PIN. */
    fun pair(host: String, port: Int, pin: String, device: String): String {
        val c = open(host, port, "/api/pair?pin=${enc(pin)}&device=${enc(device)}", "POST")
        try {
            c.doOutput = true; c.setFixedLengthStreamingMode(0); c.outputStream.close()
            return JSONObject(json(c)).getString("token")
        } finally { c.disconnect() }
    }

    /** Sends one file ([size] bytes read from [input]) to the unit; [onProgress] gets the bytes sent so far. */
    /** [play] = "1" starts it on the unit's player as soon as it has arrived, "queue" adds it to what is playing, "" only saves it. */
    fun upload(host: String, port: Int, token: String, name: String, input: InputStream, size: Long, cancelled: () -> Boolean = { false }, play: String = "", onProgress: (Long) -> Unit = {}) {
        val c = open(host, port, "/upload?token=${enc(token)}&name=${enc(name)}" + (if (play.isNotEmpty()) "&play=${enc(play)}" else ""), "POST")
        try {
            c.doOutput = true
            c.setFixedLengthStreamingMode(size)
            c.connectTimeout = 8_000
            c.outputStream.use { out ->
                val buf = ByteArray(64 * 1024)
                var sent = 0L
                var lastReport = 0L
                while (sent < size) {
                    if (cancelled()) throw IOException("cancelled")
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), size - sent).toInt())
                    if (n < 0) throw IOException("file ended early")
                    out.write(buf, 0, n)
                    sent += n
                    val now = System.currentTimeMillis()
                    if (now - lastReport > 200) { lastReport = now; onProgress(sent) }
                }
            }
            if (c.responseCode != 200) fail(c)
            onProgress(size)
        } finally { c.disconnect() }
    }

    fun list(host: String, port: Int, token: String): List<UnitItem> {
        val c = open(host, port, "/api/files?token=${enc(token)}", "GET")
        c.readTimeout = 60_000
        try { return Protocol.itemsFromJson(json(c)) } finally { c.disconnect() }
    }

    /** Fetches item [id] into [out]; returns the byte count. */
    fun download(host: String, port: Int, token: String, id: String, out: OutputStream, cancelled: () -> Boolean = { false }, onProgress: (done: Long, total: Long) -> Unit = { _, _ -> }): Long {
        val c = open(host, port, "/api/download?token=${enc(token)}&id=${enc(id)}", "GET")
        try {
            if (c.responseCode != 200) fail(c)
            val total = c.contentLengthLong
            var done = 0L
            var lastReport = 0L
            c.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    if (cancelled()) throw IOException("cancelled")
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    val now = System.currentTimeMillis()
                    if (now - lastReport > 200) { lastReport = now; onProgress(done, total) }
                }
            }
            if (total >= 0 && done != total) throw IOException("connection closed early")
            onProgress(done, total)
            return done
        } finally { c.disconnect() }
    }

    /** The unit's device id and theme state. */
    fun device(host: String, port: Int, token: String): DeviceStatus {
        val c = open(host, port, "/api/device?token=${enc(token)}", "GET")
        try { return DeviceStatus.fromJson(json(c)) } finally { c.disconnect() }
    }

    /** Gives the unit a licence; throws [UnitException] with "bad", "device" (made for another unit) or "nokey". */
    fun installLicense(host: String, port: Int, token: String, license: String) {
        val body = license.toByteArray()
        val c = open(host, port, "/api/license?token=${enc(token)}", "POST")
        try {
            c.doOutput = true; c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            if (c.responseCode != 200) fail(c)
        } finally { c.disconnect() }
    }

    fun removeLicense(host: String, port: Int, token: String) {
        val c = open(host, port, "/api/license/remove?token=${enc(token)}", "POST")
        try {
            c.doOutput = true; c.setFixedLengthStreamingMode(0); c.outputStream.close()
            if (c.responseCode != 200) fail(c)
        } finally { c.disconnect() }
    }

    /** Sends the phone's service list ([body], see [MaintSync.body]) and returns the unit's merged answer: the list and the odometer. */
    fun syncMaintenance(host: String, port: Int, token: String, body: String): String {
        val bytes = body.toByteArray()
        val c = open(host, port, "/api/maintenance?token=${enc(token)}", "POST")
        try {
            c.doOutput = true; c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            return json(c)
        } finally { c.disconnect() }
    }

    private fun post(host: String, port: Int, path: String) {
        val c = open(host, port, path, "POST")
        try {
            c.doOutput = true; c.setFixedLengthStreamingMode(0); c.outputStream.close()
            if (c.responseCode != 200) fail(c)
        } finally { c.disconnect() }
    }

    /** Only what the user sent to the phone from the unit's screen (cheap: no reports are built). */
    fun outbox(host: String, port: Int, token: String): List<UnitItem> {
        val c = open(host, port, "/api/outbox?token=${enc(token)}", "GET")
        try { return Protocol.itemsFromJson(json(c)) } finally { c.disconnect() }
    }

    /** Tells the unit that an outbox file arrived, so it stops offering it. */
    fun delivered(host: String, port: Int, token: String, id: String) = post(host, port, "/api/delivered?token=${enc(token)}&id=${enc(id)}")

    fun nowPlaying(host: String, port: Int, token: String): NowPlaying {
        val c = open(host, port, "/api/nowplaying?token=${enc(token)}", "GET")
        try { return NowPlaying.fromJson(json(c)) } finally { c.disconnect() }
    }

    /** cmd: "toggle", "play", "pause", "next", "prev" or "seek" (with [positionMs]). */
    fun control(host: String, port: Int, token: String, cmd: String, positionMs: Long = 0) =
        post(host, port, "/api/control?token=${enc(token)}&cmd=${enc(cmd)}&pos=$positionMs")

    /** Streams [url] (a direct audio link or a radio) on the unit's player. */
    fun playUrl(host: String, port: Int, token: String, url: String, title: String = "") =
        post(host, port, "/api/playurl?token=${enc(token)}&url=${enc(url)}&title=${enc(title)}")

    /** Sends a place shared from a maps app ([text]) to the unit, which starts navigating. Throws [UnitException] "place" when the unit cannot read a place from it. */
    fun navigate(host: String, port: Int, token: String, text: String) = post(host, port, "/api/navigate?token=${enc(token)}&text=${enc(text.take(1500))}")

    /** Where the car is: the link to open, when it was noted (ms) and whether it is the parked spot. Throws [UnitException] "nofix" when the unit has no position yet. */
    fun carSpot(host: String, port: Int, token: String): CarSpotInfo {
        val c = open(host, port, "/api/car/location?token=${enc(token)}", "GET")
        try { val o = JSONObject(json(c)); return CarSpotInfo(o.getString("url"), o.optLong("when"), o.optBoolean("parked")) } finally { c.disconnect() }
    }

    /** The Google Maps link for the unit's trip that started at [start] ("2026-11-22 07:38"). Throws [UnitException] "noroute" when that trip has no route. */
    fun tripRoute(host: String, port: Int, token: String, start: String): String {
        val c = open(host, port, "/api/trip/route?token=${enc(token)}&start=${enc(start)}", "GET")
        try { return JSONObject(json(c)).getString("url") } finally { c.disconnect() }
    }

    /** The route of the unit's trip that started at [start] (any trip, archived too), about 60 points. Throws [UnitException] "noroute" when it has none. */
    fun tripTrack(host: String, port: Int, token: String, start: String): List<RoutePoint> {
        val c = open(host, port, "/api/trip/track?token=${enc(token)}&start=${enc(start)}", "GET")
        try {
            val a = JSONObject(json(c)).getJSONArray("pts")
            return (0 until a.length()).map { val p = a.getJSONArray(it); RoutePoint(p.getDouble(0), p.getDouble(1)) }
        } finally { c.disconnect() }
    }

    /** Adds a fuel entry from the phone's car log to the unit's fuel log ([body] = JSON liters, price, odo, full, date). */
    fun postFuel(host: String, port: Int, token: String, body: String) {
        val bytes = body.toByteArray()
        val c = open(host, port, "/api/fuel?token=${enc(token)}", "POST")
        try {
            c.doOutput = true; c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            if (c.responseCode != 200) fail(c)
        } finally { c.disconnect() }
    }

    /** The unit's fuel log (fill-ups typed on the unit), newest first. A unit too old to have it answers 404. */
    fun fuelList(host: String, port: Int, token: String): List<UnitFuel> {
        val c = open(host, port, "/api/fuel?token=${enc(token)}", "GET")
        try {
            val a = JSONObject(json(c)).getJSONArray("entries")
            return (0 until a.length()).map { val o = a.getJSONObject(it)
                UnitFuel(o.getLong("date"), o.getDouble("liters"), o.optDouble("price", 0.0).takeIf { p -> p > 0.0 }, o.optDouble("odo", 0.0), o.optBoolean("full", true))
            }
        } finally { c.disconnect() }
    }

    /** Reads the car settings shared with the unit, or (with [body], the changed fields as JSON) changes them first. A unit too old to have them answers 404. */
    fun carSettings(host: String, port: Int, token: String, body: String?): CarSettings {
        val c = open(host, port, "/api/carsettings?token=${enc(token)}", if (body == null) "GET" else "POST")
        try {
            if (body != null) {
                val bytes = body.toByteArray()
                c.doOutput = true; c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
            }
            val o = JSONObject(json(c))
            return CarSettings(
                o.optDouble("odoStart", 0.0), o.optDouble("odoNow", 0.0), o.optInt("tank", 0), o.optDouble("price", 0.0),
                o.optDouble("fuelPct", -1.0), o.optInt("rangeKm", -1), o.optBoolean("moving", false),
                o.optInt("faults", -1), o.optLong("scanAt", 0L),
                look = if (o.has("look")) o.optInt("look") else null, accent = if (o.has("accent")) o.optInt("accent") else null,
                carName = if (o.has("carName")) o.optString("carName") else null, carPlate = if (o.has("carPlate")) o.optString("carPlate") else null,
                carImage = o.optBoolean("carImage", false),
                carPct = if (o.has("carPct")) o.optInt("carPct") else null, gauge = if (o.has("gauge")) o.optInt("gauge") else null,
                font = if (o.has("font")) o.optInt("font") else null, ui = if (o.has("ui")) o.optInt("ui") else null,
                railSide = if (o.has("railSide")) o.optInt("railSide") else null, lang = if (o.has("lang")) o.optString("lang") else null,
                tiles = o.optJSONArray("tiles")?.let { a -> (0 until a.length()).map { a.optString(it) } },
                tileOptions = o.optJSONArray("tileOptions")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { t -> t.optString("id") to t.optString("name") } } },
            )
        } finally { c.disconnect() }
    }

    /** The car's own picture on the unit's dashboard (PNG), or null when it shows the app's picture (or the unit is too old to say). */
    fun carImage(host: String, port: Int, token: String): ByteArray? {
        val c = open(host, port, "/api/carimage?token=${enc(token)}", "GET")
        try {
            if (c.responseCode == 404) return null
            if (c.responseCode != 200) fail(c)
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    /** Sets the car's picture on the unit ([png] with a see-through background), or with null goes back to the app's picture. */
    fun setCarImage(host: String, port: Int, token: String, png: ByteArray?) {
        val c = open(host, port, "/api/carimage?token=${enc(token)}" + if (png == null) "&reset=1" else "", "POST")
        try {
            val bytes = png ?: ByteArray(0)
            c.doOutput = true; c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            json(c)
        } finally { c.disconnect() }
    }

    /** A picture of the unit's screen (JPEG). Throws [UnitException] 409 when another app is in front, 404 from an older unit. */
    fun screenshot(host: String, port: Int, token: String): ByteArray {
        val c = open(host, port, "/api/screenshot?token=${enc(token)}", "GET", 8_000)
        try {
            if (c.responseCode != 200) fail(c)
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    /** Plays one of the audio files the unit listed (see [list]). */
    fun playItem(host: String, port: Int, token: String, id: String) = post(host, port, "/api/play?token=${enc(token)}&id=${enc(id)}")
}

/**
 * The car settings both sides edit: the odometer at the start of counting and now (km), the tank (litres) and a litre's price (0 = not set).
 * Read-only from the unit: its fuel level (%) and range (km), -1 when unknown (or an older unit), and whether the car is driving.
 */
data class CarSettings(
    val odoStart: Double, val odoNow: Double, val tank: Int, val price: Double,
    val fuelPct: Double = -1.0, val rangeKm: Int = -1, val moving: Boolean = false,
    /** Trouble codes stored at the last OBD scan (-1 = no scan yet, or an older unit) and when that scan was made (ms, 0 = none). */
    val faults: Int = -1, val scanAt: Long = 0L,
    /** The unit's look (0-3) and accent colour (0-4), the car's name and plate under its picture, and whether it has its own picture. Null: an older unit. */
    val look: Int? = null, val accent: Int? = null, val carName: String? = null, val carPlate: String? = null, val carImage: Boolean = false,
    /** More of the unit's look (null: an older unit): the car picture's size (%), the gauge style (0-5), text size (%), screen size (%, 0 = auto),
     *  side bar (0 left, 1 right, 2 the language's side), language ("" the unit's own, "ar", "en"), the six bottom tiles and what they can show (id, name). */
    val carPct: Int? = null, val gauge: Int? = null, val font: Int? = null, val ui: Int? = null, val railSide: Int? = null, val lang: String? = null,
    val tiles: List<String>? = null, val tileOptions: List<Pair<String, String>>? = null,
)

/** One fill-up in the unit's fuel log. */
data class UnitFuel(val date: Long, val liters: Double, val price: Double?, val odo: Double, val full: Boolean)

data class CarSpotInfo(val url: String, val whenMs: Long, val parked: Boolean)

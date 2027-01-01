package com.sharkaawy.carlauncher.shared

import org.json.JSONArray
import org.json.JSONObject

/**
 * The make and model year from a VIN. Only these two are kept: the VIN itself stays on the unit and is never sent anywhere.
 * Makes by the first three characters (the maker's code); the year by the 10th character (the later 30-year cycle when it is not in the future).
 */
object Vin {
    private val HYUNDAI = setOf("KMH", "KM8", "KMF", "KMJ", "5NM", "5NP", "5NT", "MAL", "TMA", "NLH", "X7M", "LBE", "9BH")
    private val KIA = setOf("KNA", "KNB", "KNC", "KND", "KNE", "KNH", "KNJ", "5XX", "U5Y", "U6Y", "LJD", "MZB")
    private val TOYOTA_PREFIX = listOf("JT", "4T", "5T", "2T", "MR0", "MR1", "MR2", "AHT", "SB1", "NMT", "6T1", "VNK", "MHF", "8AJ", "9BR", "LTV", "LFM", "LVG", "MBJ", "JTH", "JTJ")
    private val NISSAN = setOf("JN1", "JN3", "JN6", "JN8", "JNA", "JNK", "JNR", "JNX", "1N4", "1N6", "3N1", "3N6", "3N8", "5N1", "5N3", "MDH", "MNT", "SJN", "VSK", "ADN", "LGB", "VNV")
    // GMC, Chevrolet, Cadillac and the other GM makes: the same computers and requests
    private val GM_PREFIX = listOf("1GT", "2GT", "3GT", "1GK", "1GD", "1GC", "2GC", "3GC", "1GN", "2GN", "3GN", "1G1", "2G1", "3G1", "1G6", "1GY", "1G4", "1G8", "KL1", "KL7", "KL8", "6G1", "8AG", "9BG")
    private const val YEARS = "ABCDEFGHJKLMNPRSTVWXY123456789"

    fun make(vin: String?): String? {
        val v = clean(vin) ?: return null
        val w = v.take(3)
        return when {
            w in HYUNDAI -> "hyundai"
            w in KIA -> "kia"
            // Kia's and Hyundai's shared US plant: both are the same family here
            w == "5XY" -> if (v[3] == 'K' || v[3] == 'P') "kia" else "hyundai"
            TOYOTA_PREFIX.any { v.startsWith(it) } -> "toyota"
            w in NISSAN -> "nissan"
            GM_PREFIX.any { v.startsWith(it) } -> "gm"
            else -> null
        }
    }

    fun year(vin: String?, nowYear: Int): Int? {
        val v = clean(vin) ?: return null
        val i = YEARS.indexOf(v[9]).takeIf { it >= 0 } ?: return null
        val base = 1980 + i
        return if (base + 30 <= nowYear + 1) base + 30 else base
    }

    private fun clean(vin: String?): String? = vin?.trim()?.uppercase()?.filter { it.isLetterOrDigit() }?.takeIf { it.length == 17 }
}

/** One figure inside a block: which byte(s), the scale, and the limits it must keep to. Ids starting with "_" only check the block. */
data class ProfileField(
    val id: String, val byte: Int, val len: Int = 1, val scale: Float = 1f, val offset: Float = 0f, val mask: Int = 0,
    val min: Float = -1e9f, val max: Float = 1e9f,
    /** Outside the limits the figure is simply missing (a gear in park), instead of the whole block being refused. */
    val optional: Boolean = false,
    /** A standard reading (PID) this figure must agree with, within [tol] or [pct] of it, or the block is not this car's. */
    val near: Int = -1, val tol: Float = 0f, val pct: Float = 0f,
)

/** One request to a computer of the car, and the figures in its answer. */
data class ProfileBlock(
    /** The computer's address ("7E0" engine, "7E1" gearbox); the answer comes from the address + 8. */
    val header: String,
    /** A session to open first ("1081"), or empty. */
    val session: String,
    /** "2101", "21A0", "22xxxx". */
    val request: String,
    /** Bytes the data must start with. */
    val lead: List<Int>,
    /** Read on every n-th pass. */
    val every: Int,
    val fields: List<ProfileField>,
) {
    val rx: String get() = String.format(java.util.Locale.US, "%03X", (header.toIntOrNull(16) ?: 0x7E0) + 8)

    /** The data after the answer's header ("61 01"), when [payload] answers this request. */
    fun data(payload: IntArray): IntArray? {
        val req = request.chunked(2).mapNotNull { it.toIntOrNull(16) }
        if (req.isEmpty() || payload.size < req.size) return null
        if (payload[0] != req[0] + 0x40) return null
        for (i in 1 until req.size) if (payload[i] != req[i]) return null
        val d = payload.copyOfRange(req.size, payload.size)
        if (d.size < lead.size || lead.indices.any { d[it] != lead[it] }) return null
        return d
    }

    /**
     * The figures in [data], or null when the block is not what this profile expects (too short, a figure out of its limits,
     * or not agreeing with the standard reading it is checked against: then this car lays it out differently).
     */
    fun decode(data: IntArray, std: (Int) -> Float?): Map<String, Float>? {
        val out = LinkedHashMap<String, Float>()
        for (f in fields) {
            if (f.byte + f.len > data.size) return null
            var raw = 0
            for (k in 0 until f.len) raw = raw * 256 + data[f.byte + k]
            val v = if (f.mask != 0) (if (raw and f.mask != 0) 1f else 0f) else raw * f.scale + f.offset
            if (v < f.min || v > f.max) { if (f.optional) continue else return null }
            if (f.near >= 0) {
                val s = std(f.near) ?: return null
                if (kotlin.math.abs(v - s) > maxOf(f.tol, f.pct * kotlin.math.abs(s))) return null
            }
            if (!f.id.startsWith("_")) out[f.id] = v
        }
        return out
    }
}

/** What the recording tool asks one computer while driving, to find new readings for this kind of car. */
data class RecordGroup(val header: String, val session: String, val requests: List<String>)

data class CarProfile(
    val id: String,
    /** A name to show ("Hyundai / Kia, 6-speed automatic"). */
    val name: String,
    val makes: Set<String>,
    val yearFrom: Int, val yearTo: Int,
    /** Tried when the make is not known (no VIN and nothing chosen); only for blocks checked well enough to refuse another car. */
    val fallback: Boolean,
    val blocks: List<ProfileBlock>,
    val record: List<RecordGroup>,
) {
    /** The ids of the figures this profile gives ("oil", "atf", "gear" …). */
    val gives: Set<String> get() = blocks.flatMap { b -> b.fields.map { it.id } }.filter { !it.startsWith("_") }.toSet()
}

/**
 * The car profiles: how to read the readings a maker keeps to itself (engine oil, gearbox fluid, the gear …). A set is built in,
 * and the server can send a newer one inside its signed reply, so a new car is added without a new version of the app.
 */
data class ProfileSet(val version: Int, val profiles: List<CarProfile>) {
    /** The profile for this make and year; with no make, the one to try on any car (its checks refuse a car it does not fit). */
    fun pick(make: String?, year: Int?): CarProfile? =
        if (make == null) profiles.firstOrNull { it.fallback }
        else profiles.filter { make in it.makes }.let { list -> list.firstOrNull { year == null || year in it.yearFrom..it.yearTo } ?: list.firstOrNull() }

    companion object {
        fun parse(json: String?): ProfileSet? = runCatching {
            val o = JSONObject(json ?: return null)
            val list = o.getJSONArray("profiles")
            ProfileSet(o.getInt("v"), (0 until list.length()).map { profile(list.getJSONObject(it)) })
        }.getOrNull()

        private fun strings(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }

        private fun profile(p: JSONObject) = CarProfile(
            p.getString("id"), p.optString("name"), strings(p.optJSONArray("makes")).toSet(),
            p.optInt("from", 0), p.optInt("to", 9999), p.optBoolean("fallback"),
            p.optJSONArray("blocks")?.let { a -> (0 until a.length()).map { block(a.getJSONObject(it)) } } ?: emptyList(),
            p.optJSONArray("record")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { RecordGroup(it.getString("header"), it.optString("session"), strings(it.optJSONArray("requests"))) }
            } ?: emptyList(),
        )

        private fun block(b: JSONObject): ProfileBlock {
            val header = b.getString("header")
            val request = b.getString("request")
            require(Regex("^[0-9A-F]{3}$").matches(header) && Regex("^(21[0-9A-F]{2}|22[0-9A-F]{4})$").matches(request)) { "not a read request" }
            val session = b.optString("session")
            // only the normal and extended diagnostic sessions: nothing that could program a computer
            require(session.isEmpty() || session in setOf("1081", "1003", "1001", "1092", "1090")) { "session" }
            return ProfileBlock(header, session, request, (b.optJSONArray("lead")?.let { a -> (0 until a.length()).map { a.getInt(it) } }) ?: emptyList(),
                b.optInt("every", 1).coerceAtLeast(1),
                b.getJSONArray("fields").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { f ->
                    ProfileField(
                        f.getString("id"), f.getInt("byte"), f.optInt("len", 1).coerceIn(1, 4), f.optDouble("scale", 1.0).toFloat(), f.optDouble("offset", 0.0).toFloat(),
                        f.optInt("mask", 0), f.optDouble("min", -1e9).toFloat(), f.optDouble("max", 1e9).toFloat(), f.optBoolean("optional"),
                        f.optInt("near", -1), f.optDouble("tol", 0.0).toFloat(), f.optDouble("pct", 0.0).toFloat(),
                    )
                })
        }

        /** The set built into the app (the server's copy in server/src/profiles.js must start from the same). */
        val BUILTIN: ProfileSet by lazy { parse(BUILTIN_JSON)!! }

        const val BUILTIN_JSON = """{"v":2,"profiles":[
{"id":"hkmc-6at","name":"Hyundai / Kia","makes":["hyundai","kia"],"from":2008,"to":2021,"fallback":true,
 "blocks":[
  {"header":"7E0","request":"2101","every":10,"fields":[
    {"id":"oil","byte":34,"scale":0.75,"offset":-48,"min":-30,"max":170},
    {"id":"_coolant","byte":25,"scale":0.75,"offset":-48,"near":5,"tol":4}]},
  {"header":"7E1","session":"1081","request":"21A0","lead":[255],"every":1,"fields":[
    {"id":"atf","byte":13,"offset":-40,"min":-40,"max":160},
    {"id":"gear","byte":21,"min":1,"max":8,"optional":true},
    {"id":"lock","byte":22,"mask":16},
    {"id":"eng_rpm","byte":4,"len":2,"scale":0.25,"min":0,"max":8000,"near":12,"tol":300,"pct":0.25},
    {"id":"turb_rpm","byte":9,"len":2,"scale":0.25,"min":0,"max":8000},
    {"id":"out_rpm","byte":11,"len":2,"scale":0.25,"min":0,"max":8000}]}],
 "record":[{"header":"7E0","requests":["2101","2102","2106","2107","2127","21F1","21F2"]},
           {"header":"7E1","session":"1081","requests":["21A0","21A1"]}]},
{"id":"toyota","name":"Toyota","makes":["toyota"],"from":2005,"to":2030,
 "blocks":[],
 "record":[{"header":"7E0","requests":["2101","2103","2104","2106","2107","2147","2149"]},
           {"header":"7E1","requests":["2101","2182","2183","2185","2187","2189"]}]}
,
{"id":"nissan","name":"Nissan / Infiniti","makes":["nissan"],"from":2005,"to":2030,
 "blocks":[],
 "record":[{"header":"7E0","requests":["2101","2102","2103","221103","221104","221110","22110E"]},
           {"header":"7E1","requests":["2101","2102","2103","221103","221104","221110","22110E","221201"]}]},
{"id":"gm","name":"GMC / Chevrolet","makes":["gm"],"from":2005,"to":2030,
 "blocks":[],
 "record":[{"header":"7E0","requests":["221154","22119C","221131","221310","22132A","221940"]},
           {"header":"7E2","requests":["221940","221941","221942","22197E","221124","22199A"]}]}
]}"""
    }
}

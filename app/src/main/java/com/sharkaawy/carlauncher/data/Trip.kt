package com.sharkaawy.carlauncher.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Trip(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val distanceKm: Float = 0f,
    val maxSpeed: Float = 0f,
    val movingSeconds: Int = 0,
    val maxCoolant: Float? = null,
    val maxRpm: Float? = null,
    val fuelStart: Float? = null,
    val fuelEnd: Float? = null,
    /** Fuel burnt during the trip, added up from the engine's fuel flow once a second; 0 when the car gives no data. */
    val usedLiters: Float = 0f,
) {
    val avgSpeed: Float get() = if (movingSeconds > 0) distanceKm / (movingSeconds / 3600f) else 0f
    val durationMs: Long get() = endMs - startMs

    /** Fuel-level drop in percentage points, or null when the car doesn't report fuel. */
    val fuelUsedPct: Float? get() {
        val s = fuelStart ?: return null
        val e = fuelEnd ?: return null
        return (s - e).takeIf { it > 0f }
    }

    /**
     * L/100 km for the trip: from the measured fuel flow when there is one (needs half a kilometre to mean anything),
     * otherwise from the fuel-level drop.
     */
    fun avgConsumptionL100(tankLiters: Int): Float? =
        if (usedLiters > 0f && distanceKm >= 0.5f) usedLiters / distanceKm * 100f else consumptionL100(tankLiters)

    /** Rough L/100km from the fuel-level drop; too noisy on short trips so it needs ≥2% and ≥3km. */
    fun consumptionL100(tankLiters: Int): Float? {
        val used = fuelUsedPct ?: return null
        if (used < 2f || distanceKm < 3f) return null
        return used / 100f * tankLiters / distanceKm * 100f
    }
}

/** Where the recorder keeps the trips of the list (the JSON file [TripStore] here, the database on the unit) and the archived months. */
interface TripStorage {
    fun load(): List<Trip>
    fun save(trips: List<Trip>): Boolean
}

interface TripArchiveStore {
    fun add(trips: List<Trip>): Boolean
    fun months(): List<String>
    fun load(month: String): List<Trip>
    fun all(): List<Trip>
    fun clear()
}

/** Trips as a small JSON file: the plain-Java version, used by the tests and to read what older versions wrote. */
class TripStore(private val file: File) : TripStorage {
    constructor(context: Context) : this(File(context.filesDir, "trips.json"))

    @Synchronized
    override fun load(): List<Trip> = runCatching {
        val arr = JSONArray(file.readText())
        List(arr.length()) { fromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    @Synchronized
    override fun save(trips: List<Trip>): Boolean = runCatching { file.parentFile?.mkdirs(); file.writeText(JSONArray(trips.map(::toJson)).toString()) }.isSuccess

    companion object {
        fun encode(trips: List<Trip>): String = JSONArray(trips.map(::toJson)).toString()
        fun decode(text: String): List<Trip> = runCatching { JSONArray(text).let { a -> List(a.length()) { fromJson(a.getJSONObject(it)) } } }.getOrDefault(emptyList())

    private fun toJson(t: Trip) = JSONObject().apply {
        put("id", t.id); put("start", t.startMs); put("end", t.endMs)
        put("km", t.distanceKm.toDouble()); put("maxSpeed", t.maxSpeed.toDouble()); put("moving", t.movingSeconds)
        t.maxCoolant?.let { put("maxCoolant", it.toDouble()) }
        t.maxRpm?.let { put("maxRpm", it.toDouble()) }
        t.fuelStart?.let { put("fuelStart", it.toDouble()) }
        t.fuelEnd?.let { put("fuelEnd", it.toDouble()) }
        if (t.usedLiters > 0f) put("liters", t.usedLiters.toDouble())
    }

    private fun fromJson(o: JSONObject) = Trip(
        id = o.getLong("id"), startMs = o.getLong("start"), endMs = o.getLong("end"),
        distanceKm = o.getDouble("km").toFloat(), maxSpeed = o.getDouble("maxSpeed").toFloat(),
        movingSeconds = o.getInt("moving"),
        maxCoolant = o.optF("maxCoolant"), maxRpm = o.optF("maxRpm"),
        fuelStart = o.optF("fuelStart"), fuelEnd = o.optF("fuelEnd"),
        usedLiters = o.optF("liters") ?: 0f,
    )

    private fun JSONObject.optF(key: String) = if (has(key)) getDouble(key).toFloat() else null
    }
}

/**
 * Finished months. The trip list on the screen keeps the current and the previous month; older trips move here by themselves, one file per
 * month ("2026-09"), so the list stays small and fast while no trip is ever deleted. They are read only when someone opens a month.
 */
class TripArchive(context: Context) : TripArchiveStore {
    private val dir = File(context.filesDir, "trip-archive")
    private fun store(month: String) = TripStore(File(dir, "$month.json"))

    /** Adds [trips] to the files of their months (a trip that starts in the same minute as one already there is the same trip). False when something could not be written. */
    @Synchronized
    override fun add(trips: List<Trip>): Boolean {
        var ok = true
        for ((month, group) in trips.groupBy { monthOf(it.startMs) }) {
            val st = store(month)
            val merged = (st.load() + group).associateBy { it.startMs / 60_000 }.values.sortedByDescending { it.startMs }
            if (!st.save(merged)) ok = false
        }
        return ok
    }

    /** The months that have trips, newest first ("2026-09"). */
    @Synchronized
    override fun months(): List<String> = dir.listFiles().orEmpty().map { it.name.removeSuffix(".json") }.filter { MONTH.matches(it) }.sortedDescending()

    @Synchronized
    override fun load(month: String): List<Trip> = if (MONTH.matches(month)) store(month).load().sortedByDescending { it.startMs } else emptyList()

    override fun all(): List<Trip> = months().flatMap { load(it) }

    @Synchronized
    override fun clear() { dir.listFiles()?.forEach { runCatching { it.delete() } } }

    companion object {
        private val MONTH = Regex("^\\d{4}-\\d{2}$")
        fun monthOf(ms: Long): String = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US).format(java.util.Date(ms))
    }
}

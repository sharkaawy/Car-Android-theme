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
) {
    val avgSpeed: Float get() = if (movingSeconds > 0) distanceKm / (movingSeconds / 3600f) else 0f
    val durationMs: Long get() = endMs - startMs

    /** Fuel-level drop in percentage points, or null when the car doesn't report fuel. */
    val fuelUsedPct: Float? get() {
        val s = fuelStart ?: return null
        val e = fuelEnd ?: return null
        return (s - e).takeIf { it > 0f }
    }

    /** Rough L/100km from the fuel-level drop; too noisy on short trips so it needs ≥2% and ≥3km. */
    fun consumptionL100(tankLiters: Int): Float? {
        val used = fuelUsedPct ?: return null
        if (used < 2f || distanceKm < 3f) return null
        return used / 100f * tankLiters / distanceKm * 100f
    }
}

/** Trips are kept as a small JSON file — no database needed for a few hundred rows. */
class TripStore(context: Context) {
    private val file = File(context.filesDir, "trips.json")

    @Synchronized
    fun load(): List<Trip> = runCatching {
        val arr = JSONArray(file.readText())
        List(arr.length()) { fromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun save(trips: List<Trip>) {
        runCatching { file.writeText(JSONArray(trips.map(::toJson)).toString()) }
    }

    private fun toJson(t: Trip) = JSONObject().apply {
        put("id", t.id); put("start", t.startMs); put("end", t.endMs)
        put("km", t.distanceKm.toDouble()); put("maxSpeed", t.maxSpeed.toDouble()); put("moving", t.movingSeconds)
        t.maxCoolant?.let { put("maxCoolant", it.toDouble()) }
        t.maxRpm?.let { put("maxRpm", it.toDouble()) }
        t.fuelStart?.let { put("fuelStart", it.toDouble()) }
        t.fuelEnd?.let { put("fuelEnd", it.toDouble()) }
    }

    private fun fromJson(o: JSONObject) = Trip(
        id = o.getLong("id"), startMs = o.getLong("start"), endMs = o.getLong("end"),
        distanceKm = o.getDouble("km").toFloat(), maxSpeed = o.getDouble("maxSpeed").toFloat(),
        movingSeconds = o.getInt("moving"),
        maxCoolant = o.optF("maxCoolant"), maxRpm = o.optF("maxRpm"),
        fuelStart = o.optF("fuelStart"), fuelEnd = o.optF("fuelEnd"),
    )

    private fun JSONObject.optF(key: String) = if (has(key)) getDouble(key).toFloat() else null
}

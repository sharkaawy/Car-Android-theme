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

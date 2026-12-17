package com.sharkaawy.carlauncher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One fill-up. [full] = the tank was filled to the brim (needed to measure consumption between two fill-ups). */
data class FuelEntry(
    val id: Long,
    val dateMs: Long,
    val odometerKm: Double,
    val liters: Float,
    val pricePerLiter: Float?,
    val full: Boolean,
)

data class FuelSummary(
    /** Average L/100km over every measured stretch, or null until there are two full fill-ups. */
    val averageL100: Float?,
    val lastL100: Float?,
    /** Money per km (same currency as the price you typed), or null if a price is missing. */
    val costPerKm: Float?,
    /** L/100km for the entry that *closed* a measured stretch (a full fill-up after another full one). */
    val perEntryL100: Map<Long, Float>,
)

object FuelStats {
    /**
     * The standard "full-to-full" method: fuel added at a full fill-up (plus any part fill-ups since the
     * previous full one) is what the car burned over the distance between the two full fill-ups.
     */
    fun summarize(entries: List<FuelEntry>): FuelSummary {
        val sorted = entries.sortedBy { it.odometerKm }
        val perEntry = LinkedHashMap<Long, Float>()
        var totalLiters = 0f
        var totalKm = 0.0
        var totalCost = 0f
        var costKnown = true
        var lastL100: Float? = null

        var baseline: FuelEntry? = null // previous full fill-up
        var litersSince = 0f
        var costSince = 0f
        var costSinceKnown = true
        for (e in sorted) {
            if (baseline == null) {
                if (e.full) baseline = e // part fill-ups before the first full one cannot be measured
                continue
            }
            litersSince += e.liters
            if (e.pricePerLiter != null) costSince += e.liters * e.pricePerLiter else costSinceKnown = false
            if (!e.full) continue
            val km = e.odometerKm - baseline.odometerKm
            if (km > 0 && litersSince > 0) {
                val l100 = litersSince / km.toFloat() * 100f
                perEntry[e.id] = l100
                lastL100 = l100
                totalLiters += litersSince
                totalKm += km
                if (costSinceKnown) totalCost += costSince else costKnown = false
            }
            baseline = e
            litersSince = 0f
            costSince = 0f
            costSinceKnown = true
        }
        return FuelSummary(
            averageL100 = if (totalKm > 0) totalLiters / totalKm.toFloat() * 100f else null,
            lastL100 = lastL100,
            costPerKm = if (totalKm > 0 && costKnown) totalCost / totalKm.toFloat() else null,
            perEntryL100 = perEntry,
        )
    }
}

/** "٣٠٫٥", "30,5" and "30.5" all mean 30.5; null if it is not a positive number. */
fun parseDecimal(text: String): Float? {
    val normalized = buildString {
        for (c in text.trim()) append(
            when (c) {
                in '٠'..'٩' -> '0' + (c - '٠')
                in '۰'..'۹' -> '0' + (c - '۰')
                '٫', ',', '،' -> '.'
                else -> c
            }
        )
    }
    return normalized.toFloatOrNull()?.takeIf { it > 0f && it.isFinite() }
}

/** Where the fuel log is kept: a JSON file ([FileFuelStorage], the plain-Java version used by tests) or the database. */
interface FuelStorage {
    fun load(): List<FuelEntry>
    fun save(entries: List<FuelEntry>): Boolean
}

class FileFuelStorage(context: Context) : FuelStorage {
    private val file = File(context.filesDir, "fuel.json")
    override fun load(): List<FuelEntry> = runCatching { decode(file.readText()) }.getOrDefault(emptyList())
    override fun save(entries: List<FuelEntry>): Boolean = runCatching { file.writeText(encode(entries)) }.isSuccess

    companion object {
        fun decode(text: String): List<FuelEntry> = runCatching {
            val arr = JSONArray(text)
            List(arr.length()) {
                val o = arr.getJSONObject(it)
                FuelEntry(
                    o.getLong("id"), o.getLong("date"), o.getDouble("odo"), o.getDouble("liters").toFloat(),
                    if (o.has("price")) o.getDouble("price").toFloat() else null, o.getBoolean("full"),
                )
            }
        }.getOrDefault(emptyList())

        fun encode(entries: List<FuelEntry>): String = JSONArray(entries.map {
            JSONObject().put("id", it.id).put("date", it.dateMs).put("odo", it.odometerKm)
                .put("liters", it.liters.toDouble()).put("full", it.full)
                .also { o -> it.pricePerLiter?.let { p -> o.put("price", p.toDouble()) } }
        }).toString()
    }
}

class FuelRepository(private val storage: FuelStorage) {
    constructor(context: Context) : this(FileFuelStorage(context))
    private val _entries = MutableStateFlow(storage.load())
    val entries: StateFlow<List<FuelEntry>> = _entries.asStateFlow()

    @Synchronized
    fun add(odometerKm: Double, liters: Float, pricePerLiter: Float?, full: Boolean, now: Long) {
        val id = (_entries.value.maxOfOrNull { it.id } ?: 0L) + 1
        _entries.value = (_entries.value + FuelEntry(id, now, odometerKm, liters, pricePerLiter, full)).takeLast(MAX_ENTRIES)
        storage.save(_entries.value)
    }

    /** The odometer start was corrected by [deltaKm]: every reading was start + driven, so each fill-up moves by the same amount and the distances between them stay. */
    @Synchronized
    fun shiftOdometer(deltaKm: Double) {
        if (deltaKm == 0.0 || _entries.value.isEmpty()) return
        _entries.value = _entries.value.map { it.copy(odometerKm = it.odometerKm + deltaKm) }
        storage.save(_entries.value)
    }

    @Synchronized
    fun remove(id: Long) {
        _entries.value = _entries.value.filter { it.id != id }
        storage.save(_entries.value)
    }

    private companion object { const val MAX_ENTRIES = 500 }
}

package com.sharkaawy.carlauncher.data

import android.content.Context
import com.sharkaawy.carlauncher.obd.MilStatus
import com.sharkaawy.carlauncher.obd.Monitor
import com.sharkaawy.carlauncher.obd.PidReading
import com.sharkaawy.carlauncher.obd.PidTable
import com.sharkaawy.carlauncher.obd.Readiness
import com.sharkaawy.carlauncher.obd.ScanData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A scan kept in the history. [id] is when it was made. */
data class SavedScan(val id: Long, val data: ScanData)

/** Where the scan history is kept: a JSON file ([ScanStore], used by tests) or the database. */
interface ScanStorage {
    fun load(): List<SavedScan>
    fun save(scans: List<SavedScan>): Boolean
}

/** Past scans, newest first, in one small JSON file (a scan is a few KB; the last [MAX] are kept). */
class ScanStore(context: Context) : ScanStorage {
    private val file = File(context.filesDir, "scans.json")

    @Synchronized
    override fun load(): List<SavedScan> = runCatching { decode(file.readText()) }.getOrDefault(emptyList())

    @Synchronized
    override fun save(scans: List<SavedScan>): Boolean = runCatching { file.writeText(encode(scans)) }.isSuccess

    companion object {
        const val MAX = 30

        fun decode(text: String): List<SavedScan> = runCatching {
            val arr = JSONArray(text)
            List(arr.length()) { fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())

        fun encode(scans: List<SavedScan>): String = JSONArray(scans.take(MAX).map(::toJson)).toString()

        private fun strings(list: List<String>) = JSONArray(list)
        private fun readStrings(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.getString(it) }

        private fun readingsJson(list: List<PidReading>) = JSONArray(list.map { r ->
            JSONObject().put("pid", r.spec.pid).put("d", JSONArray(r.data.toList()))
        })

        private fun readReadings(a: JSONArray?): List<PidReading> {
            if (a == null) return emptyList()
            return (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val spec = PidTable.byPid(o.getInt("pid")) ?: return@mapNotNull null
                val d = o.getJSONArray("d")
                // A PID whose layout changed between versions is dropped rather than shown wrongly.
                if (d.length() != spec.bytes) null else PidReading(spec, IntArray(d.length()) { d.getInt(it) })
            }
        }

        fun toJson(s: SavedScan) = JSONObject().apply {
            val d = s.data
            put("id", s.id)
            d.mil?.let { put("mil", JSONObject().put("on", it.on).put("n", it.count)) }
            put("stored", strings(d.stored)); put("pending", strings(d.pending)); put("permanent", strings(d.permanent))
            d.freezeCode?.let { put("freezeCode", it) }
            put("freeze", readingsJson(d.freeze))
            d.readiness?.let { r ->
                put("readiness", JSONArray(r.monitors.map { JSONObject().put("ar", it.ar).put("en", it.en).put("ok", it.ready) }))
            }
            put("readings", readingsJson(d.readings))
            put("supported", JSONArray(d.supported.toList()))
            d.vin?.let { put("vin", it) }; d.calibration?.let { put("cal", it) }; d.ecuName?.let { put("ecu", it) }
            d.protocol?.let { put("proto", it) }; d.adapter?.let { put("adapter", it) }; d.adapterVolts?.let { put("volts", it) }
        }

        fun fromJson(o: JSONObject): SavedScan {
            val mil = o.optJSONObject("mil")?.let { MilStatus(it.getBoolean("on"), it.getInt("n")) }
            val readiness = o.optJSONArray("readiness")?.let { a ->
                Readiness(mil ?: MilStatus(false, 0), List(a.length()) { i ->
                    val m = a.getJSONObject(i); Monitor(m.getString("ar"), m.getString("en"), m.getBoolean("ok"))
                })
            }
            val supported = o.optJSONArray("supported")?.let { a -> List(a.length()) { a.getInt(it) }.toSet() } ?: emptySet()
            return SavedScan(
                o.getLong("id"),
                ScanData(
                    mil = mil, stored = readStrings(o.optJSONArray("stored")), pending = readStrings(o.optJSONArray("pending")),
                    permanent = readStrings(o.optJSONArray("permanent")),
                    freezeCode = o.optString("freezeCode").ifEmpty { null }, freeze = readReadings(o.optJSONArray("freeze")),
                    readiness = readiness, readings = readReadings(o.optJSONArray("readings")), supported = supported,
                    vin = o.optString("vin").ifEmpty { null }, calibration = o.optString("cal").ifEmpty { null },
                    ecuName = o.optString("ecu").ifEmpty { null }, protocol = o.optString("proto").ifEmpty { null },
                    adapter = o.optString("adapter").ifEmpty { null }, adapterVolts = o.optString("volts").ifEmpty { null },
                ),
            )
        }
    }
}

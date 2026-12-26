package com.sharkaawy.carlauncher.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A service interval. [id] maps to a display name in the UI. An item can be due by distance, by
 * time, or both — whichever comes first. [lastKm]/[lastMs] are null until the user records a service.
 */
data class MaintenanceItem(
    val id: String,
    val intervalKm: Int?,
    val intervalMonths: Int?,
    val lastKm: Double? = null,
    val lastMs: Long? = null,
    val snoozedUntilMs: Long = 0L,
    /** When this item was last changed (on the unit or on the phone): the newer change wins when the two sync. */
    val modMs: Long = 0L,
)

enum class DueState { UNKNOWN, OK, SOON, OVERDUE }

data class MaintenanceStatus(
    val item: MaintenanceItem,
    val state: DueState,
    val kmLeft: Int?,
    val daysLeft: Int?,
    /** 0..1+ — how much of the interval is used up, for the progress bar. */
    val usedFraction: Float,
)

object Maintenance {
    const val SOON_KM = 500
    const val SOON_DAYS = 14
    const val DAY_MS = 86_400_000L
    const val DAYS_PER_MONTH = 30.44

    /** Generic intervals — manufacturers differ, so every one is editable in the UI. */
    val defaults = listOf(
        MaintenanceItem("oil", 10_000, 6),
        MaintenanceItem("tires", 10_000, null),
        MaintenanceItem("air_filter", 30_000, null),
        MaintenanceItem("cabin_filter", 15_000, 12),
        MaintenanceItem("brakes", 20_000, null),
        MaintenanceItem("brake_fluid", null, 24),
        MaintenanceItem("coolant", 60_000, 36),
        MaintenanceItem("inspection", null, 12),
    )

    fun status(item: MaintenanceItem, odometerKm: Double, now: Long): MaintenanceStatus {
        val intervalKm = item.intervalKm
        val lastKm = item.lastKm
        val intervalMonths = item.intervalMonths
        val lastMs = item.lastMs

        val kmLeft = if (intervalKm != null && lastKm != null) {
            (intervalKm - (odometerKm - lastKm)).roundToInt()
        } else null
        val daysLeft = if (intervalMonths != null && lastMs != null) {
            ceil((lastMs + intervalMonths * DAYS_PER_MONTH * DAY_MS - now) / DAY_MS).toInt()
        } else null

        val state = when {
            kmLeft == null && daysLeft == null -> DueState.UNKNOWN
            (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0) -> DueState.OVERDUE
            (kmLeft != null && kmLeft <= SOON_KM) || (daysLeft != null && daysLeft <= SOON_DAYS) -> DueState.SOON
            else -> DueState.OK
        }

        val usedKm = if (intervalKm != null && lastKm != null) ((odometerKm - lastKm) / intervalKm).toFloat() else 0f
        val usedTime = if (intervalMonths != null && lastMs != null) {
            ((now - lastMs) / (intervalMonths * DAYS_PER_MONTH * DAY_MS)).toFloat()
        } else 0f
        val used = (max(usedKm, usedTime).coerceIn(0f, 1f) * 1000).roundToInt() / 1000f
        return MaintenanceStatus(item, state, kmLeft, daysLeft, used)
    }
}

/** Where the service list is kept: a JSON file ([FileMaintenanceStorage], used by tests) or the database. */
interface MaintenanceStorage {
    fun load(): List<MaintenanceItem>
    fun save(items: List<MaintenanceItem>): Boolean
}

class FileMaintenanceStorage(context: Context) : MaintenanceStorage {
    private val file = File(context.filesDir, "maintenance.json")
    override fun load(): List<MaintenanceItem> = runCatching { decode(file.readText()) }.getOrDefault(emptyList())
    override fun save(items: List<MaintenanceItem>): Boolean = runCatching { file.writeText(encode(items)) }.isSuccess

    companion object {
        fun decode(text: String): List<MaintenanceItem> = runCatching {
            val arr = JSONArray(text)
            List(arr.length()) { fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())

        fun encode(items: List<MaintenanceItem>): String = JSONArray(items.map(::toJson)).toString()

        private fun toJson(i: MaintenanceItem) = JSONObject().apply {
            put("id", i.id)
            i.intervalKm?.let { put("km", it) }
            i.intervalMonths?.let { put("months", it) }
            i.lastKm?.let { put("lastKm", it) }
            i.lastMs?.let { put("lastMs", it) }
            put("snooze", i.snoozedUntilMs)
            put("mod", i.modMs)
        }

        private fun fromJson(o: JSONObject) = MaintenanceItem(
            id = o.getString("id"),
            intervalKm = if (o.has("km")) o.getInt("km") else null,
            intervalMonths = if (o.has("months")) o.getInt("months") else null,
            lastKm = if (o.has("lastKm")) o.getDouble("lastKm") else null,
            lastMs = if (o.has("lastMs")) o.getLong("lastMs") else null,
            snoozedUntilMs = o.optLong("snooze", 0L),
            modMs = o.optLong("mod", 0L),
        )
    }
}

class MaintenanceRepository(private val storage: MaintenanceStorage) {
    constructor(context: Context) : this(FileMaintenanceStorage(context))
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<MaintenanceItem>> = _items.asStateFlow()

    fun markDone(id: String, odometerKm: Double, now: Long) =
        update(id) { it.copy(lastKm = odometerKm, lastMs = now, snoozedUntilMs = 0L) }

    /** The odometer start was corrected by [deltaKm]: the readings services were recorded at move with it (and count as changed, so the phone takes them). */
    fun shiftKm(deltaKm: Double) {
        if (deltaKm == 0.0 || _items.value.none { it.lastKm != null }) return
        val now = System.currentTimeMillis()
        _items.value = _items.value.map { i -> i.lastKm?.let { i.copy(lastKm = it + deltaKm, modMs = maxOf(now, i.modMs + 1)) } ?: i }
        save()
    }

    fun snooze(id: String, until: Long) = update(id) { it.copy(snoozedUntilMs = until) }

    fun update(id: String, change: (MaintenanceItem) -> MaintenanceItem) {
        val now = System.currentTimeMillis()
        _items.value = _items.value.map { if (it.id == id) change(it).copy(modMs = maxOf(now, it.modMs + 1)) else it }
        save()
    }

    /** Merges the phone's list into this one (the newer change of each item wins), keeps the result and returns it for the phone to take over. */
    fun mergeFrom(remote: JSONArray): JSONArray {
        val merged = com.sharkaawy.carlauncher.shared.MaintSync.merge(
            _items.value.map { rowOf(it) }, com.sharkaawy.carlauncher.shared.MaintSync.parse(remote),
        )
        _items.value = Maintenance.defaults.map { d -> merged.firstOrNull { it.id == d.id }?.let(::itemOf) ?: d }
        save()
        return com.sharkaawy.carlauncher.shared.MaintSync.toJson(merged)
    }

    private fun rowOf(i: MaintenanceItem) = com.sharkaawy.carlauncher.shared.MaintRow(i.id, i.intervalKm, i.intervalMonths, i.lastKm, i.lastMs, i.snoozedUntilMs, i.modMs)
    private fun itemOf(r: com.sharkaawy.carlauncher.shared.MaintRow) = MaintenanceItem(r.id, r.km, r.months, r.lastKm, r.lastMs, r.snoozedUntilMs, r.mod)

    /** Saved items win; any default the store doesn't know yet (e.g. added in an update) is appended. */
    private fun load(): List<MaintenanceItem> {
        val saved = storage.load()
        return Maintenance.defaults.map { d -> saved.firstOrNull { it.id == d.id } ?: d }
    }

    private fun save() = storage.save(_items.value)
}

/**
 * The car's odometer as the app sees it. Standard OBD has no odometer PID on most cars, so the
 * user enters the dashboard reading once and the app keeps counting from speed. Kept as a Double:
 * at 100,000 km a Float can't represent a 10 km/h second (0.0028 km) and would drop it.
 */
class Odometer(
    private val prefs: Prefs,
    private val speed: StateFlow<Float?>,
) {
    // The reading is always start + driven: the start is fixed in the settings, the driven part is counted from speed.
    // A unit that only had a saved reading (older versions) takes it as its start.
    private var start: Double = prefs.odometerStartKm ?: prefs.odometerKm.also { prefs.odometerStartKm = it; prefs.odometerDrivenKm = 0.0 }
    private var driven: Double = prefs.odometerDrivenKm
    private val _km = MutableStateFlow(start + driven)
    val km: StateFlow<Double> = _km.asStateFlow()
    private val _start = MutableStateFlow(start)
    /** The reading the car had when counting began (editable in the settings). */
    val startKm: StateFlow<Double> = _start.asStateFlow()
    private var sinceSave = 0

    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.Default) {
            while (isActive) {
                tick()
                delay(1000)
            }
        }
    }

    private var lastTickMs = 0L
    internal fun tick() {
        val now = System.currentTimeMillis()
        val secs = TripRecorder.tickSeconds(lastTickMs, now)
        lastTickMs = now
        val v = speed.value ?: 0f
        if (v >= 3f) {
            driven += v * secs / 3600.0
            _km.value = start + driven
            if (++sinceSave >= 15) flush()
        }
    }

    /** The dashboard now shows [km]: the start is moved so that start + driven equals it. */
    fun set(km: Double) {
        start = km - driven
        _start.value = start
        _km.value = km
        flush()
    }

    /** The reading at the beginning is [km]; the reading now follows (start + driven). */
    fun setStart(km: Double) {
        start = km
        _start.value = km
        _km.value = start + driven
        flush()
    }

    fun flush() {
        sinceSave = 0
        prefs.odometerStartKm = start
        prefs.odometerDrivenKm = driven
        prefs.odometerKm = _km.value
    }
}

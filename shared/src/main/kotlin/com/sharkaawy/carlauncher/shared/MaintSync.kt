package com.sharkaawy.carlauncher.shared

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** One service interval as the phone and the unit exchange it ("mod" is when it was last changed, on whichever side). */
data class MaintRow(
    val id: String,
    val km: Int?,
    val months: Int?,
    val lastKm: Double? = null,
    val lastMs: Long? = null,
    val snoozedUntilMs: Long = 0L,
    val mod: Long = 0L,
)

enum class MaintState { UNKNOWN, OK, SOON, OVERDUE }

/** How a [MaintRow] stands: the distance and days left (negative = overdue), and its state. */
data class MaintStanding(val state: MaintState, val kmLeft: Int?, val daysLeft: Int?)

/**
 * Keeping the service list the same on the phone and the unit. Both sides hold the same eight items; every change stamps the item with
 * the time ("mod"), and when the two lists meet the newer change of each item wins. Nothing is ever deleted, so there is nothing to lose.
 */
object MaintSync {
    val IDS = listOf("oil", "tires", "air_filter", "cabin_filter", "brakes", "brake_fluid", "coolant", "inspection")

    fun defaults(): List<MaintRow> = listOf(
        MaintRow("oil", 10_000, 6), MaintRow("tires", 10_000, null), MaintRow("air_filter", 30_000, null), MaintRow("cabin_filter", 15_000, 12),
        MaintRow("brakes", 20_000, null), MaintRow("brake_fluid", null, 24), MaintRow("coolant", 60_000, 36), MaintRow("inspection", null, 12),
    )

    fun toJson(r: MaintRow): JSONObject = JSONObject().apply {
        put("id", r.id)
        r.km?.let { put("km", it) }
        r.months?.let { put("months", it) }
        r.lastKm?.let { put("lastKm", it) }
        r.lastMs?.let { put("lastMs", it) }
        put("snooze", r.snoozedUntilMs)
        put("mod", r.mod)
    }

    fun toJson(rows: List<MaintRow>): JSONArray = JSONArray().also { a -> rows.forEach { a.put(toJson(it)) } }

    /** Reads one item; the numbers are clamped to sensible limits so a damaged or hostile list cannot put nonsense on either side. Null for an unknown id. */
    fun fromJson(o: JSONObject): MaintRow? {
        val id = o.optString("id")
        if (id !in IDS) return null
        return MaintRow(
            id,
            if (o.has("km")) o.optInt("km").coerceIn(1, 1_000_000) else null,
            if (o.has("months")) o.optInt("months").coerceIn(1, 240) else null,
            if (o.has("lastKm")) o.optDouble("lastKm", 0.0).coerceIn(0.0, 10_000_000.0) else null,
            if (o.has("lastMs")) o.optLong("lastMs").coerceAtLeast(0L) else null,
            o.optLong("snooze", 0L).coerceAtLeast(0L),
            o.optLong("mod", 0L).coerceAtLeast(0L),
        )
    }

    fun parse(a: JSONArray?): List<MaintRow> {
        if (a == null) return emptyList()
        val out = ArrayList<MaintRow>()
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { fromJson(it) }?.let { out += it }
        return out
    }

    /** The two lists as one list of the eight items: per item the later change wins; on a tie the one that has a service date (the one with data) wins, then [local]. */
    fun merge(local: List<MaintRow>, remote: List<MaintRow>): List<MaintRow> = IDS.map { id ->
        val l = local.firstOrNull { it.id == id }
        val r = remote.firstOrNull { it.id == id }
        when {
            l == null -> r ?: defaults().first { it.id == id }
            r == null -> l
            r.mod > l.mod -> r
            r.mod < l.mod -> l
            (r.lastMs ?: 0L) > (l.lastMs ?: 0L) -> r
            else -> l
        }
    }

    /** What is sent in a sync: the list and the car's odometer (the unit counts it; the phone only shows it and uses it for "done now"). */
    fun body(rows: List<MaintRow>, odometerKm: Double): String = JSONObject().put("items", toJson(rows)).put("odo", odometerKm).toString()

    fun standing(r: MaintRow, odometerKm: Double, now: Long): MaintStanding {
        val kmLeft = if (r.km != null && r.lastKm != null) (r.km - (odometerKm - r.lastKm)).roundToInt() else null
        val daysLeft = if (r.months != null && r.lastMs != null) ceil((r.lastMs + r.months * 30.44 * 86_400_000L - now) / 86_400_000.0).toInt() else null
        val state = when {
            kmLeft == null && daysLeft == null -> MaintState.UNKNOWN
            (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0) -> MaintState.OVERDUE
            (kmLeft != null && kmLeft <= 500) || (daysLeft != null && daysLeft <= 14) -> MaintState.SOON
            else -> MaintState.OK
        }
        return MaintStanding(state, kmLeft, daysLeft)
    }

    /** "Done now": the service happened at [odometerKm] at time [now]. */
    fun done(r: MaintRow, odometerKm: Double, now: Long) = r.copy(lastKm = odometerKm, lastMs = now, snoozedUntilMs = 0L, mod = max(now, r.mod + 1))
}

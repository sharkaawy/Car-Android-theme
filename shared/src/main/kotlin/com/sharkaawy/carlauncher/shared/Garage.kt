package com.sharkaawy.carlauncher.shared

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/** One spending on the car: fuel (with litres), a service, a repair, a part bought with its invoice photo and warranty… "photo" is a file name kept on the phone only. */
data class GEntry(
    val id: String,
    val ts: Long,
    val cat: String,
    val amount: Double,
    val odo: Int? = null,
    val liters: Double? = null,
    val note: String = "",
    val photo: String? = null,
    val warrantyEnd: Long? = null,
)

/** A paper with an end date: insurance, registration, driving licence, technical inspection… */
data class GDoc(
    val id: String,
    val kind: String,
    val title: String,
    val expiry: Long,
    val photo: String? = null,
    val remindDays: Int = 30,
)

data class GData(val entries: List<GEntry> = emptyList(), val docs: List<GDoc> = emptyList())

enum class GState { OK, SOON, EXPIRED }

/** Something that needs attention: a document ending (or ended), or a warranty ending soon. [days] is negative once it has ended. */
data class GReminder(val key: String, val doc: Boolean, val kind: String, val title: String, val days: Int, val state: GState)

/** The car's own book: spendings, documents and the reminders worked out of them. Pure logic, kept on the phone as JSON. */
object Garage {
    const val DAY = 86_400_000L

    /** Spending categories: id and the colour of its slice (ARGB). */
    val CATS: List<Pair<String, Long>> = listOf(
        "fuel" to 0xFFE53935, "maint" to 0xFFFB8C00, "repair" to 0xFFFFB300, "tires" to 0xFFFDD835, "oil" to 0xFF00E676,
        "parts" to 0xFFAB47BC, "insurance" to 0xFF26A69A, "fees" to 0xFF29B6F6, "wash" to 0xFF1E88E5, "other" to 0xFF8D6E63,
    )
    val DOC_KINDS = listOf("insurance", "registration", "license", "inspection", "other")

    fun catColor(id: String): Long = CATS.firstOrNull { it.first == id }?.second ?: 0xFF8D6E63

    fun entryToJson(e: GEntry): JSONObject = JSONObject().apply {
        put("id", e.id); put("ts", e.ts); put("cat", e.cat); put("amount", e.amount)
        e.odo?.let { put("odo", it) }
        e.liters?.let { put("liters", it) }
        if (e.note.isNotBlank()) put("note", e.note)
        e.photo?.let { put("photo", it) }
        e.warrantyEnd?.let { put("war", it) }
    }

    fun docToJson(d: GDoc): JSONObject = JSONObject().apply {
        put("id", d.id); put("kind", d.kind); put("title", d.title); put("expiry", d.expiry); put("remind", d.remindDays)
        d.photo?.let { put("photo", it) }
    }

    fun toJson(d: GData): String = JSONObject().apply {
        put("entries", JSONArray().also { a -> d.entries.forEach { a.put(entryToJson(it)) } })
        put("docs", JSONArray().also { a -> d.docs.forEach { a.put(docToJson(it)) } })
    }.toString()

    /** A photo name must be a plain file name: nothing that could point out of the photo folder. */
    private fun cleanPhoto(s: String?): String? = s?.takeIf { it.isNotEmpty() && it.length <= 80 && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '_' || c == '-' } && !it.startsWith(".") }

    fun parse(text: String?): GData {
        if (text.isNullOrBlank()) return GData()
        return try {
            val o = JSONObject(text)
            val es = ArrayList<GEntry>(); val ds = ArrayList<GDoc>()
            o.optJSONArray("entries")?.let { a ->
                for (i in 0 until minOf(a.length(), 5000)) {
                    val x = a.optJSONObject(i) ?: continue
                    val id = x.optString("id").take(40)
                    if (id.isEmpty()) continue
                    es.add(GEntry(
                        id, x.optLong("ts").coerceAtLeast(0L), x.optString("cat", "other").takeIf { c -> CATS.any { it.first == c } } ?: "other",
                        x.optDouble("amount", 0.0).takeIf { it.isFinite() }?.coerceIn(0.0, 100_000_000.0) ?: 0.0,
                        if (x.has("odo")) x.optInt("odo").coerceIn(0, 10_000_000) else null,
                        if (x.has("liters")) x.optDouble("liters", 0.0).takeIf { it.isFinite() }?.coerceIn(0.0, 100_000.0) else null,
                        x.optString("note").take(200), cleanPhoto(x.optString("photo", "")),
                        if (x.has("war")) x.optLong("war").coerceAtLeast(0L) else null,
                    ))
                }
            }
            o.optJSONArray("docs")?.let { a ->
                for (i in 0 until minOf(a.length(), 500)) {
                    val x = a.optJSONObject(i) ?: continue
                    val id = x.optString("id").take(40)
                    if (id.isEmpty()) continue
                    ds.add(GDoc(
                        id, x.optString("kind", "other").takeIf { it in DOC_KINDS } ?: "other", x.optString("title").take(80),
                        x.optLong("expiry").coerceAtLeast(0L), cleanPhoto(x.optString("photo", "")), x.optInt("remind", 30).coerceIn(0, 365),
                    ))
                }
            }
            GData(es, ds)
        } catch (_: Exception) { GData() }
    }

    private fun dayStart(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Whole calendar days from today to [expiry]: 0 on the day itself, negative after it. */
    fun daysLeft(expiry: Long, now: Long): Int = Math.floorDiv(dayStart(expiry) - dayStart(now) + DAY / 2, DAY).toInt()

    fun state(days: Int, remindDays: Int): GState = when { days < 0 -> GState.EXPIRED; days <= remindDays -> GState.SOON; else -> GState.OK }

    /** Spending per category inside [from, to] (to exclusive), biggest first; categories with nothing are left out. */
    fun byCategory(entries: List<GEntry>, from: Long = 0L, to: Long = Long.MAX_VALUE): List<Pair<String, Double>> =
        entries.filter { it.ts in from until to }.groupBy { it.cat }.map { (c, l) -> c to l.sumOf { it.amount } }.filter { it.second > 0 }.sortedByDescending { it.second }

    fun total(entries: List<GEntry>, from: Long = 0L, to: Long = Long.MAX_VALUE): Double = entries.filter { it.ts in from until to }.sumOf { it.amount }

    /** Fuel use from the fill-ups that carry litres and an odometer: the litres put in after the first fill, over the distance since it. Null with fewer than two. */
    fun litersPer100(entries: List<GEntry>): Double? {
        val f = entries.filter { it.cat == "fuel" && it.odo != null && (it.liters ?: 0.0) > 0.0 }.sortedBy { it.odo }
        if (f.size < 2) return null
        val km = f.last().odo!! - f.first().odo!!
        if (km <= 0) return null
        return f.drop(1).sumOf { it.liters ?: 0.0 } / km * 100.0
    }

    /** Money paid for fuel per km: what the fill-ups after the first cost (the first one's fuel was burned before the readings start) over the km between the first and the last. */
    fun fuelCostPerKm(entries: List<GEntry>): Double? {
        val f = entries.filter { it.cat == "fuel" && it.odo != null && it.amount > 0.0 }.sortedBy { it.odo }
        if (f.size < 2) return null
        val km = f.last().odo!! - f.first().odo!!
        return if (km <= 0) null else f.drop(1).sumOf { it.amount } / km
    }

    /** Money spent per km between the lowest and the highest odometer reading in the book. Null without enough readings. */
    fun costPerKm(entries: List<GEntry>): Double? {
        val odos = entries.mapNotNull { it.odo }
        if (odos.size < 2) return null
        val km = odos.max() - odos.min()
        return if (km <= 0) null else total(entries) / km
    }

    /** Documents ending within their reminder window (or already ended) and warranties ending within 30 days, soonest first. */
    fun reminders(d: GData, now: Long): List<GReminder> {
        val out = ArrayList<GReminder>()
        for (x in d.docs) {
            val days = daysLeft(x.expiry, now); val st = state(days, x.remindDays)
            if (st != GState.OK) out.add(GReminder("d" + x.id, true, x.kind, x.title, days, st))
        }
        for (e in d.entries) {
            val w = e.warrantyEnd ?: continue
            val days = daysLeft(w, now)
            if (days in 0..30) out.add(GReminder("w" + e.id, false, e.cat, e.note, days, GState.SOON))
        }
        return out.sortedBy { it.days }
    }

    /**
     * Which of [rs] to notify today: a reminder not shown yet, then daily during its last week and every 7 days before that or after it has ended.
     * [last] holds the day number each was last notified on.
     */
    fun dueNow(rs: List<GReminder>, last: Map<String, Long>, today: Long): List<GReminder> = rs.filter {
        val l = last[it.key] ?: return@filter true
        val gap = if (it.days in 0..7) 1L else 7L
        today - l >= gap
    }

    /** 12.5 → "12.50", 290.75 → "290.75", 3.125 → "3.125": two decimals, a third only when it matters (the Omani rial has three). */
    fun money(v: Double): String {
        val s = String.format(Locale.US, "%.3f", v)
        return if (s.endsWith("0")) s.dropLast(1) else s
    }
}

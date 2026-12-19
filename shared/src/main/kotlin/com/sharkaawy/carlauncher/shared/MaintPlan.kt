package com.sharkaawy.carlauncher.shared

import kotlin.math.ceil
import kotlin.math.max

/**
 * The smarter side of the service list: how far along each item is, when it is likely due from the way the car is driven,
 * a week's snooze for an overdue item, and the order the page shows them in (most urgent first).
 */
object MaintPlan {
    const val SNOOZE_DAYS = 7
    private const val DAY = 86_400_000L

    /** The state the page shows: an overdue item snoozed until later counts as "soon" until the snooze ends. */
    fun state(r: MaintRow, odo: Double, now: Long): MaintStanding {
        val st = MaintSync.standing(r, odo, now)
        return if (st.state == MaintState.OVERDUE && r.snoozedUntilMs > now) st.copy(state = MaintState.SOON) else st
    }

    /** How much of the interval is used, 0..1 (the larger of distance and time); null when it is not known. */
    fun progress(r: MaintRow, odo: Double, now: Long): Float? {
        val byKm = if (r.km != null && r.lastKm != null) ((odo - r.lastKm) / r.km).toFloat() else null
        val byTime = if (r.months != null && r.lastMs != null) ((now - r.lastMs) / (r.months * 30.44 * DAY)).toFloat() else null
        val p = listOfNotNull(byKm, byTime).maxOrNull() ?: return null
        return p.coerceIn(0f, 1f)
    }

    /** Average km a day from the trips of the last [window] days, counted from the first trip day in that window (at least a week). Null without trips. */
    fun kmPerDay(trips: List<PhoneTrip>, today: String, window: Int = 30): Double? {
        val end = runCatching { java.time.LocalDate.parse(today) }.getOrNull() ?: return null
        val from = end.minusDays(window.toLong() - 1)
        val inside = trips.mapNotNull { t -> runCatching { java.time.LocalDate.parse(t.day) }.getOrNull()?.let { it to t.km } }
            .filter { !it.first.isBefore(from) && !it.first.isAfter(end) }
        val km = inside.sumOf { it.second.toDouble() }
        if (km <= 0.0) return null
        val first = inside.minOf { it.first }
        val days = max(7L, java.time.temporal.ChronoUnit.DAYS.between(first, end) + 1)
        return km / days
    }

    /** Days until due: the sooner of the time left and the distance left at [kmPerDay]. Null when neither is known. */
    fun etaDays(st: MaintStanding, kmPerDay: Double?): Int? {
        val byKm = if (st.kmLeft != null && kmPerDay != null && kmPerDay > 0.0) ceil(st.kmLeft / kmPerDay).toInt() else null
        return listOfNotNull(st.daysLeft, byKm).minOrNull()
    }

    /** "Snooze a week": the item stops counting as overdue for [SNOOZE_DAYS] days. */
    fun snooze(r: MaintRow, now: Long) = r.copy(snoozedUntilMs = now + SNOOZE_DAYS * DAY, mod = max(now, r.mod + 1))

    /** "Done" with the reading and the day it was actually done (may be earlier than today). */
    fun doneAt(r: MaintRow, odoKm: Double, atMs: Long, now: Long) =
        r.copy(lastKm = odoKm.coerceAtLeast(0.0), lastMs = atMs.coerceAtMost(now), snoozedUntilMs = 0L, mod = max(now, r.mod + 1))

    data class Group(val state: MaintState, val rows: List<Pair<MaintRow, MaintStanding>>)

    /** The items grouped overdue → soon → ok → not set, each group most urgent first (least distance or days left). */
    fun groups(rows: List<MaintRow>, odo: Double, now: Long, kmPerDay: Double?): List<Group> {
        val all = rows.map { it to state(it, odo, now) }
        fun urgency(p: Pair<MaintRow, MaintStanding>): Double =
            etaDays(p.second, kmPerDay)?.toDouble() ?: listOfNotNull(p.second.kmLeft?.div(50.0), p.second.daysLeft?.toDouble()).minOrNull() ?: Double.MAX_VALUE
        return listOf(MaintState.OVERDUE, MaintState.SOON, MaintState.OK, MaintState.UNKNOWN).map { s ->
            Group(s, all.filter { it.second.state == s }.sortedBy { urgency(it) })
        }
    }
}

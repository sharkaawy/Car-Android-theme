package com.sharkaawy.carlauncher.shared

/**
 * When the phone tells its owner about the car on its own: a service item that comes due, and last month's report.
 * Pure decisions (what to say, and whether it was said already), so they are tested without a phone.
 */
object MaintAlert {
    /** How often an overdue item is mentioned again while it stays overdue (and is not snoozed). */
    const val REPEAT_DAYS = 7

    private fun rank(s: MaintState) = when (s) { MaintState.SOON -> 1; MaintState.OVERDUE -> 2; else -> 0 }

    /** "OVERDUE:20450": the state last told and the day it was told. */
    fun mark(state: MaintState, day: Long) = "${state.name}:$day"

    /**
     * The items to tell about now: one that has just become "coming up" or "overdue", or one still overdue a week after the last word.
     * [last] holds [mark] per item id; items in good shape or not set never come out.
     */
    fun due(states: Map<String, MaintState>, last: Map<String, String>, today: Long): List<String> = states.mapNotNull { (id, s) ->
        if (rank(s) == 0) return@mapNotNull null
        val prev = last[id]?.split(':')
        val prevState = prev?.getOrNull(0)?.let { n -> MaintState.values().firstOrNull { it.name == n } }
        val prevDay = prev?.getOrNull(1)?.toLongOrNull()
        when {
            prevState == null || prevDay == null -> id
            rank(s) > rank(prevState) -> id
            s == MaintState.OVERDUE && today - prevDay >= REPEAT_DAYS -> id
            else -> null
        }
    }.sorted()

    /** Ids whose mark should go: back in good shape (done, or the interval changed), so the next cycle is told again. */
    fun cleared(states: Map<String, MaintState>, last: Map<String, String>): List<String> =
        last.keys.filter { id -> states[id].let { it == null || rank(it) == 0 } }.sorted()
}

object MonthReport {
    data class Summary(
        val month: String, val trips: Int, val km: Float, val minutes: Int,
        /** l/100 km over the trips that measured fuel; null when none did. */
        val l100: Float?,
        val liters: Float,
        /** the fuel the trips burned at the price per litre; null without a price. */
        val fuelCost: Double?,
        /** what the car log holds for the month (fuel fill-ups, service, ...). */
        val spent: Double,
        /** the driving score, weighted by distance; null when no trip has one. */
        val score: Int?,
    )

    /** The month to report on [today] ("yyyy-MM-dd"): the one before, unless it was reported already ([lastSent] "yyyy-MM"). */
    fun dueMonth(today: String, lastSent: String?): String? {
        val y = today.take(4).toIntOrNull() ?: return null
        val m = today.drop(5).take(2).toIntOrNull() ?: return null
        val prev = if (m == 1) String.format(java.util.Locale.US, "%04d-12", y - 1) else String.format(java.util.Locale.US, "%04d-%02d", y, m - 1)
        return prev.takeIf { it != lastSent && (lastSent == null || it > lastSent) }
    }

    /** The month before [month] ("yyyy-MM"). */
    fun before(month: String): String {
        val y = month.take(4).toInt(); val m = month.drop(5).take(2).toInt()
        return if (m == 1) String.format(java.util.Locale.US, "%04d-12", y - 1) else String.format(java.util.Locale.US, "%04d-%02d", y, m - 1)
    }

    fun summary(trips: List<PhoneTrip>, month: String, spent: Double, pricePerLitre: Float?): Summary {
        val l = trips.filter { it.start.startsWith(month) }
        val km = l.sumOf { it.km.toDouble() }.toFloat()
        val withFuel = l.filter { it.liters != null && it.km > 0f }
        val fkm = withFuel.sumOf { it.km.toDouble() }
        val liters = withFuel.sumOf { it.liters!!.toDouble() }.toFloat()
        val scored = l.filter { it.ecoScore != null && it.km > 0f }
        val skm = scored.sumOf { it.km.toDouble() }
        return Summary(
            month, l.size, km, l.sumOf { it.minutes },
            if (fkm >= 1.0) (liters / fkm * 100).toFloat() else null, liters,
            pricePerLitre?.takeIf { it > 0f && liters > 0f }?.let { liters.toDouble() * it },
            spent,
            if (skm > 0) Math.round(scored.sumOf { it.ecoScore!! * it.km.toDouble() } / skm).toInt() else null,
        )
    }

    /** The change from [before] to [now] in whole percent; null when there is nothing to set against. */
    fun changePct(now: Float, before: Float): Int? = if (before <= 0f) null else Math.round((now - before) / before * 100f)
}

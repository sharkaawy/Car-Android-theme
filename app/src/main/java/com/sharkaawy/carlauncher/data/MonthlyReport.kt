package com.sharkaawy.carlauncher.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** A calendar month. [month] is 1–12. */
data class MonthKey(val year: Int, val month: Int) {
    fun previous() = if (month == 1) MonthKey(year - 1, 12) else MonthKey(year, month - 1)
    fun next() = if (month == 12) MonthKey(year + 1, 1) else MonthKey(year, month + 1)

    companion object {
        fun of(ms: Long, zone: TimeZone = TimeZone.getDefault()): MonthKey {
            val c = Calendar.getInstance(zone).apply { timeInMillis = ms }
            return MonthKey(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
        }
    }
}

/** What a month of driving and fuel adds up to. Anything that cannot be worked out (no fuel data, no prices) is null. */
data class MonthReport(
    val key: MonthKey,
    val trips: Int,
    val km: Float,
    val movingHours: Float,
    val avgSpeed: Float,
    val maxSpeed: Float,
    /** Litres the trips burned, from the engine's fuel flow (trips without it are left out of this and of [avgL100]). */
    val litersBurned: Float,
    val avgL100: Float?,
    val refills: Int,
    val refillLiters: Float,
    /** Money spent on the fill-ups that have a price; [unpriced] says how many had none. */
    val spend: Float?,
    val unpriced: Int,
    val costPerKm: Float?,
) {
    val isEmpty: Boolean get() = trips == 0 && refills == 0
}

fun monthlyReport(trips: List<Trip>, fuel: List<FuelEntry>, key: MonthKey, zone: TimeZone = TimeZone.getDefault()): MonthReport {
    val ts = trips.filter { MonthKey.of(it.startMs, zone) == key }
    val fs = fuel.filter { MonthKey.of(it.dateMs, zone) == key }
    val km = ts.sumOf { it.distanceKm.toDouble() }.toFloat()
    val seconds = ts.sumOf { it.movingSeconds }
    val measured = ts.filter { it.usedLiters > 0f && it.distanceKm >= 0.5f }
    val measuredKm = measured.sumOf { it.distanceKm.toDouble() }.toFloat()
    val burned = measured.sumOf { it.usedLiters.toDouble() }.toFloat()
    val priced = fs.filter { it.pricePerLiter != null }
    val spend = if (priced.isEmpty()) null else priced.sumOf { (it.liters * it.pricePerLiter!!).toDouble() }.toFloat()
    return MonthReport(
        key = key, trips = ts.size, km = km, movingHours = seconds / 3600f,
        avgSpeed = if (seconds > 0) km / (seconds / 3600f) else 0f,
        maxSpeed = ts.maxOfOrNull { it.maxSpeed } ?: 0f,
        litersBurned = burned,
        avgL100 = if (measuredKm > 0f && burned > 0f) burned / measuredKm * 100f else null,
        refills = fs.size, refillLiters = fs.sumOf { it.liters.toDouble() }.toFloat(),
        spend = spend, unpriced = fs.size - priced.size,
        costPerKm = if (spend != null && km > 0f) spend / km else null,
    )
}

/** Change from [before] to [now] in percent, or null when there is nothing to compare with. */
fun percentChange(before: Float?, now: Float?): Int? {
    if (before == null || now == null || before <= 0f) return null
    return ((now - before) / before * 100f).let { Math.round(it) }
}

private fun f(v: Float?, decimals: Int) = if (v == null) "-" else String.format(Locale.US, "%.${decimals}f", v)

/** The month as plain text, to keep or send. Numbers are always Latin digits so it reads the same everywhere. */
fun reportToText(r: MonthReport, previous: MonthReport?, arabic: Boolean): String = buildString {
    fun t(ar: String, en: String) = if (arabic) ar else en
    fun change(now: Float?, before: Float?): String =
        percentChange(before, now)?.let { "  (" + (if (it > 0) "+" else "") + it + "%)" } ?: ""
    val title = SimpleDateFormat("MMMM yyyy", if (arabic) Locale("ar") else Locale.ENGLISH).format(Date(Calendar.getInstance().apply { clear(); set(r.key.year, r.key.month - 1, 1) }.timeInMillis))
    appendLine(t("تقرير شهر $title", "Report for $title"))
    appendLine()
    appendLine(t("الرحلات: ", "Trips: ") + r.trips + change(r.trips.toFloat(), previous?.trips?.toFloat()))
    appendLine(t("المسافة: ", "Distance: ") + f(r.km, 1) + " km" + change(r.km, previous?.km))
    appendLine(t("وقت القيادة: ", "Driving time: ") + f(r.movingHours, 1) + " h" + change(r.movingHours, previous?.movingHours))
    appendLine(t("متوسط السرعة: ", "Average speed: ") + f(r.avgSpeed, 0) + " km/h")
    appendLine(t("أقصى سرعة: ", "Top speed: ") + f(r.maxSpeed, 0) + " km/h")
    appendLine(t("الاستهلاك: ", "Consumption: ") + f(r.avgL100, 1) + " L/100 km" + change(r.avgL100, previous?.avgL100))
    appendLine(t("البنزين المحروق (من الرحلات): ", "Fuel burnt (from the trips): ") + f(r.litersBurned, 1) + " L")
    appendLine(t("تعبئات: ", "Fill-ups: ") + r.refills + "  (" + f(r.refillLiters, 1) + " L)")
    appendLine(t("المصروف: ", "Spent: ") + f(r.spend, 2) + (if (r.unpriced > 0) t("  (فيه ${r.unpriced} تعبئة بدون سعر)", "  (${r.unpriced} fill-up(s) without a price)") else "") + change(r.spend, previous?.spend))
    appendLine(t("التكلفة لكل كم: ", "Cost per km: ") + f(r.costPerKm, 3))
}

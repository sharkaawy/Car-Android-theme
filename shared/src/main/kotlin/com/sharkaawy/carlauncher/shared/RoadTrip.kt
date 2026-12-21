package com.sharkaawy.carlauncher.shared

import org.json.JSONArray
import org.json.JSONObject

/** One thing paid for on a road trip, in the currency it was paid in. [liters] only for fuel. */
data class TripExpense(
    val id: Long,
    /** "2026-12-18": the day it belongs to. */
    val day: String,
    val cat: Int,
    val amount: Double,
    val currency: String,
    val liters: Double? = null,
    val note: String = "",
) {
    companion object {
        const val FUEL = 0
        const val HOTEL = 1
        const val FOOD = 2
        const val ROAD = 3
        const val OTHER = 4
        const val CAR = 5
        const val PERSONAL = 6
        const val SHOP = 7
        const val MAX_CAT = 7
        /** In the order they are offered ("other" last; the numbers stay as they were stored). */
        val CATS = listOf(FUEL, HOTEL, FOOD, ROAD, CAR, PERSONAL, SHOP, OTHER)
    }
}

/**
 * A trip of several days the driver starts and ends by hand on the phone. Everything driven between [start] and [end]
 * ("2026-12-17 06:10", in the unit's clock as trips.csv writes it) belongs to it. [rates]: how much of each foreign currency
 * one unit of the home currency buys, typed by the driver.
 */
data class RoadTrip(
    val id: Long,
    val name: String,
    val start: String,
    val end: String? = null,
    val expenses: List<TripExpense> = emptyList(),
    val rates: Map<String, Double> = emptyMap(),
) {
    val active: Boolean get() = end == null
}

data class RoadDay(
    /** 1 for the day the trip started. */
    val index: Int,
    val day: String,
    val trips: List<PhoneTrip>,
    val km: Float,
    val driveMin: Int,
    /** Stops of 10 minutes or more between two drives of the day. */
    val rests: Int,
    /** The longest drive without such a stop, in minutes. */
    val longestStretch: Int,
    val liters: Float?,
    val maxCoolant: Int?,
    /** The countries of the day, in the order driven through. */
    val countries: List<String>,
    /** Each border crossed that day: (from, to). */
    val crossings: List<Pair<String, String>>,
)

data class RoadSummary(
    val days: Int,
    val km: Float,
    val driveMin: Int,
    val liters: Float,
    val lPer100: Float?,
    val countries: List<String>,
    val crossings: Int,
    /** Spending in the home currency per [TripExpense] category; expenses whose currency has no rate are left out (see [unrated]). */
    val byCat: Map<Int, Double>,
    val total: Double,
    val unrated: Set<String>,
    /** Kilometres and spending (home currency) per country code. */
    val kmByCountry: Map<String, Float>,
    val costByCountry: Map<String, Double>,
    val longestDay: RoadDay?,
    /** The cheapest fuel per litre in the home currency: (expense, price). */
    val cheapestFuel: Pair<TripExpense, Double>?,
)

object RoadTrips {
    const val REST_MIN = 10

    fun toJson(list: List<RoadTrip>): String {
        val arr = JSONArray()
        list.forEach { t ->
            val ex = JSONArray()
            t.expenses.forEach { e ->
                ex.put(JSONObject().put("id", e.id).put("day", e.day).put("cat", e.cat).put("amount", e.amount).put("cur", e.currency)
                    .put("note", e.note).apply { e.liters?.let { put("liters", it) } })
            }
            val rates = JSONObject()
            t.rates.forEach { (k, v) -> rates.put(k, v) }
            arr.put(JSONObject().put("id", t.id).put("name", t.name).put("start", t.start).put("end", t.end ?: "").put("expenses", ex).put("rates", rates))
        }
        return arr.toString()
    }

    fun fromJson(text: String?): List<RoadTrip> {
        if (text.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val start = o.optString("start").takeIf { it.length >= 16 } ?: return@mapNotNull null
            val ex = o.optJSONArray("expenses") ?: JSONArray()
            val expenses = (0 until ex.length()).mapNotNull { j ->
                val e = ex.optJSONObject(j) ?: return@mapNotNull null
                val amount = e.optDouble("amount", Double.NaN).takeIf { !it.isNaN() && it > 0 } ?: return@mapNotNull null
                TripExpense(
                    e.optLong("id"), e.optString("day").take(10), e.optInt("cat", TripExpense.OTHER).let { if (it in 0..TripExpense.MAX_CAT) it else TripExpense.OTHER }, amount,
                    e.optString("cur").lowercase(), e.optDouble("liters", Double.NaN).takeIf { !it.isNaN() && it > 0 }, e.optString("note"),
                )
            }
            val r = o.optJSONObject("rates")
            val rates = r?.keys()?.asSequence()?.mapNotNull { k -> r.optDouble(k, Double.NaN).takeIf { !it.isNaN() && it > 0 }?.let { k.lowercase() to it } }?.toMap().orEmpty()
            RoadTrip(o.optLong("id"), o.optString("name"), start, o.optString("end").takeIf { it.length >= 16 }, expenses, rates)
        }
    }

    /** The trips driven during [rt], oldest first. */
    fun tripsOf(rt: RoadTrip, all: List<PhoneTrip>): List<PhoneTrip> =
        all.filter { it.start >= rt.start && (rt.end == null || it.start <= rt.end) }.sortedBy { it.start }

    /** [amount] in [currency] in the home currency; null when that currency has no rate. */
    fun toHome(amount: Double, currency: String, home: String, rates: Map<String, Double>): Double? {
        if (currency.equals(home, ignoreCase = true) || currency.isBlank()) return amount
        val r = rates[currency.lowercase()] ?: return null
        return if (r > 0) amount / r else null
    }

    /** Every calendar day from the start to [today] (or the end), with what was driven on it. */
    fun days(rt: RoadTrip, all: List<PhoneTrip>, today: String): List<RoadDay> {
        val trips = tripsOf(rt, all)
        val first = Days.of(rt.start.take(10)) ?: return emptyList()
        val lastDay = (rt.end?.take(10) ?: today).let { Days.of(it) } ?: first
        val byDay = trips.groupBy { it.day }
        var lastCc: String? = null
        return (first..maxOf(first, lastDay)).map { d ->
            val day = Days.text(d)
            val list = byDay[day].orEmpty()
            var rests = 0
            var stretch = 0
            var longest = 0
            list.forEachIndexed { i, t ->
                val gap = if (i == 0) null else Journeys.minutes(t.start)?.let { s -> Journeys.minutes(list[i - 1].end)?.let { s - it } }
                if (gap != null && gap >= REST_MIN) { rests++; stretch = 0 }
                stretch += t.minutes
                longest = maxOf(longest, stretch)
            }
            val countries = ArrayList<String>()
            val crossings = ArrayList<Pair<String, String>>()
            fun see(cc: String?) {
                if (cc == null) return
                if (lastCc != null && lastCc != cc) crossings += lastCc!! to cc
                lastCc = cc
                if (countries.lastOrNull() != cc) countries += cc
            }
            list.forEach { see(it.startCc); see(it.endCc) }
            val withFuel = list.filter { it.liters != null }
            RoadDay(
                (d - first + 1).toInt(), day, list, list.sumOf { it.km.toDouble() }.toFloat(), list.sumOf { it.minutes }, rests, longest,
                if (withFuel.isEmpty()) null else withFuel.sumOf { it.liters!!.toDouble() }.toFloat(), list.mapNotNull { it.maxCoolantC }.maxOrNull(),
                countries.distinct(), crossings,
            )
        }
    }

    fun summary(rt: RoadTrip, all: List<PhoneTrip>, today: String, home: String): RoadSummary {
        val days = days(rt, all, today)
        val trips = days.flatMap { it.trips }
        val km = trips.sumOf { it.km.toDouble() }.toFloat()
        val withFuel = trips.filter { (it.liters ?: 0f) > 0f && it.km >= 0.5f }
        val fuelKm = withFuel.sumOf { it.km.toDouble() }
        val fuelL = withFuel.sumOf { it.liters!!.toDouble() }
        val byCat = HashMap<Int, Double>()
        val costByCountry = HashMap<String, Double>()
        val unrated = HashSet<String>()
        val homeCc = GccCountry.ofCurrency(home)?.code
        var cheapest: Pair<TripExpense, Double>? = null
        for (e in rt.expenses) {
            val v = toHome(e.amount, e.currency, home, rt.rates)
            if (v == null) { unrated += e.currency; continue }
            byCat[e.cat] = (byCat[e.cat] ?: 0.0) + v
            val cc = GccCountry.ofCurrency(e.currency)?.code ?: homeCc
            if (cc != null) costByCountry[cc] = (costByCountry[cc] ?: 0.0) + v
            val l = e.liters
            if (e.cat == TripExpense.FUEL && l != null && l > 0) {
                val p = v / l
                if (cheapest == null || p < cheapest.second) cheapest = e to p
            }
        }
        val kmByCountry = LinkedHashMap<String, Float>()
        trips.forEach { t -> (t.startCc ?: t.endCc)?.let { kmByCountry[it] = (kmByCountry[it] ?: 0f) + t.km } }
        val countries = days.flatMap { it.countries }.distinct()
        return RoadSummary(
            days.size, km, trips.sumOf { it.minutes }, trips.sumOf { (it.liters ?: 0f).toDouble() }.toFloat(),
            if (fuelKm > 0) (fuelL / fuelKm * 100).toFloat() else null,
            countries, days.sumOf { it.crossings.size }, byCat, byCat.values.sum(), unrated, kmByCountry, costByCountry,
            days.filter { it.km > 0f }.maxByOrNull { it.km }, cheapest,
        )
    }

    /** The currencies of the countries the trip went through and of its expenses, the home one left out: the ones that need a rate. */
    fun currenciesNeeded(rt: RoadTrip, days: List<RoadDay>, home: String): List<String> =
        (days.flatMap { it.countries }.mapNotNull { GccCountry.of(it)?.currency } + rt.expenses.map { it.currency })
            .map { it.lowercase() }.filter { it.isNotBlank() && !it.equals(home, ignoreCase = true) }.distinct()
}

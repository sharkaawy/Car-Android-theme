package com.sharkaawy.carlauncher.shared

/**
 * The six Gulf countries the road-trip features know: worked out offline from where the car is, by rough outlines
 * (a few kilometres off near a border is fine: the border card waits for several readings in a row anyway).
 */
enum class GccCountry(val code: String, val utcMinutes: Int, val currency: String) {
    OM("OM", 240, "omr"),
    AE("AE", 240, "aed"),
    SA("SA", 180, "sar"),
    QA("QA", 180, "qar"),
    BH("BH", 180, "bhd"),
    KW("KW", 180, "kwd");

    companion object {
        fun of(code: String?): GccCountry? = entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
        fun ofCurrency(cur: String?): GccCountry? = entries.firstOrNull { it.currency.equals(cur?.trim(), ignoreCase = true) }
    }
}

object Gcc {
    // Outlines as (lat, lon) pairs. Checked in this order, so the small ones that touch a big one come first.
    private val BAHRAIN = listOf(25.75 to 50.35, 26.35 to 50.35, 26.35 to 50.85, 25.75 to 50.85)
    private val QATAR = listOf(24.55 to 50.8, 24.75 to 51.6, 25.3 to 51.65, 26.2 to 51.35, 26.2 to 51.0, 25.7 to 50.72, 24.95 to 50.78)
    private val KUWAIT = listOf(28.53 to 46.55, 29.1 to 46.55, 30.1 to 47.15, 30.05 to 47.95, 29.6 to 48.55, 28.53 to 48.45)
    private val MUSANDAM = listOf(26.45 to 56.1, 26.45 to 56.5, 26.0 to 56.55, 25.62 to 56.3, 25.6 to 56.15, 25.95 to 56.03, 26.05 to 56.05)
    private val UAE = listOf(
        24.25 to 51.58, 24.15 to 52.5, 24.3 to 53.55, 24.65 to 54.3, 25.3 to 55.15, 25.6 to 55.45, 25.9 to 55.9, 26.05 to 56.08,
        25.62 to 56.27, 25.0 to 56.37, 24.95 to 56.38, 24.75 to 56.05, 24.4 to 55.95, 24.25 to 55.82, 24.0 to 55.85, 23.5 to 55.55,
        22.7 to 55.2, 22.6 to 55.15, 22.95 to 52.58, 24.0 to 51.58,
    )
    private val OMAN = listOf(
        24.95 to 56.38, 24.75 to 56.05, 24.4 to 55.95, 24.25 to 55.82, 24.0 to 55.85, 23.5 to 55.55, 22.7 to 55.2, 19.0 to 52.0,
        16.6 to 53.1, 16.9 to 54.1, 17.4 to 55.3, 18.4 to 56.6, 19.9 to 57.7, 20.5 to 58.8, 22.5 to 59.9, 23.6 to 58.7, 24.4 to 56.8,
    )
    private val SAUDI = listOf(
        28.0 to 34.6, 29.4 to 34.95, 29.4 to 36.0, 31.5 to 37.0, 32.15 to 39.2, 31.3 to 41.4, 29.1 to 44.7, 29.1 to 46.55,
        28.53 to 46.55, 28.53 to 48.45, 27.5 to 49.45, 27.0 to 49.85, 26.2 to 50.32, 25.6 to 50.55, 24.95 to 50.78, 24.55 to 50.8,
        24.25 to 51.58, 24.0 to 51.58, 22.95 to 52.58, 22.6 to 55.15, 22.7 to 55.2, 19.0 to 52.0, 17.4 to 47.5, 17.3 to 44.0,
        16.4 to 43.2, 16.4 to 42.75, 18.2 to 41.6, 20.0 to 40.2, 21.5 to 39.1, 23.8 to 38.3, 25.6 to 36.8, 27.9 to 35.2,
    )
    private val ORDER = listOf(
        GccCountry.BH to BAHRAIN, GccCountry.QA to QATAR, GccCountry.KW to KUWAIT, GccCountry.OM to MUSANDAM,
        GccCountry.AE to UAE, GccCountry.OM to OMAN, GccCountry.SA to SAUDI,
    )

    private fun inside(lat: Double, lon: Double, poly: List<Pair<Double, Double>>): Boolean {
        var c = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val (yi, xi) = poly[i]
            val (yj, xj) = poly[j]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    /** The Gulf country at this point, or null outside them (or at sea). */
    fun countryAt(lat: Double, lon: Double): GccCountry? = ORDER.firstOrNull { inside(lat, lon, it.second) }?.first
}

/**
 * Says when the car has really entered another country: the new one has to come back [READINGS] times in a row
 * over at least [MIN_MS], so a road along the border or a bad GPS fix does not flip it. [settled] starts from what was
 * saved last time, so turning the engine off at night and starting again across the border still counts as a crossing.
 */
class BorderWatch(var settled: GccCountry? = null) {
    private var seen: GccCountry? = null
    private var count = 0
    private var firstMs = 0L

    /** Feeds one reading; returns (from, to) once, when the car has settled in another country. Null readings (no fix, at sea) are ignored. */
    fun feed(country: GccCountry?, nowMs: Long): Pair<GccCountry, GccCountry>? {
        if (country == null) return null
        if (country == settled) { seen = null; count = 0; return null }
        if (country != seen) { seen = country; count = 1; firstMs = nowMs; return null }
        count++
        if (count < READINGS || nowMs - firstMs < MIN_MS) return null
        val from = settled
        settled = country
        seen = null; count = 0
        return from?.let { it to country }
    }

    companion object {
        const val READINGS = 4
        const val MIN_MS = 30_000L
    }
}

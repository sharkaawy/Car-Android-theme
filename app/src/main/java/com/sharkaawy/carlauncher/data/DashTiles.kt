package com.sharkaawy.carlauncher.data

/** The stat tiles along the bottom of the dashboard: six slots, each showing one of [ids]. */
object DashTiles {
    const val SLOTS = 6
    val ids = listOf("range", "coolant", "instant", "tripavg", "load", "trip", "oil", "intake", "fuel", "voltage", "map", "ltft", "maf", "gearbox")
    val DEFAULT = listOf("range", "coolant", "instant", "tripavg", "trip", "oil")

    /** Always [SLOTS] valid ids: a missing or unknown entry falls back to that slot's default. */
    fun parse(s: String?): List<String> {
        val parts = (s ?: "").split(',').map { it.trim() }
        return List(SLOTS) { i -> parts.getOrNull(i)?.takeIf { it in ids } ?: DEFAULT[i] }
    }

    fun encode(list: List<String>) = list.joinToString(",")

    fun with(list: List<String>, slot: Int, id: String): List<String> =
        if (slot !in 0 until SLOTS || id !in ids) list else list.toMutableList().also { it[slot] = id }
}

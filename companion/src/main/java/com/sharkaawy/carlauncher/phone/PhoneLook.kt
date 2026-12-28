package com.sharkaawy.carlauncher.phone

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * The look shared by the phone and the unit: one of the unit's four backgrounds and one of its five accent colours.
 * Changed on the phone's "Look and car" page or on the unit; read in composition, so the whole app takes a change at once.
 */
object PhoneLook {
    var look by mutableIntStateOf(0)
        private set
    var accentIndex by mutableIntStateOf(0)
        private set
    /** The phone app's own background: false = the unit's background (dark), true = light (white). Kept on this phone only. */
    var light by androidx.compose.runtime.mutableStateOf(false)
        private set
    fun setLight(c: Context, on: Boolean) { light = on; prefs(c).edit().putBoolean("phone_light", on).apply() }

    /** The unit's accent colours, a little softer for the phone's glass (orange is the phone's own original). */
    val Accents = listOf(Color(0xFFE3A55C), Color(0xFF5CC8D9), Color(0xFF6CCB98), Color(0xFFE87CA0), Color(0xFFE8C25E))
    /** The accent each background comes with on the unit (picking a background picks it; it can be changed after). */
    val LookAccent = listOf(0, 2, 0, 1)

    private val Night = Color(0xFF0A0E14)
    private fun steps(from: Long, to: Long, n: Int = 9) = List(n) { i -> lerp(Color(from), Color(to), i / (n - 1f)) }
    /** The unit's four backgrounds: plum → blue (the original), neon night, graphite, midnight blue. */
    val Bands: List<List<Color>> = listOf(
        listOf(0xFF7A3070, 0xFF673072, 0xFF543074, 0xFF422F76, 0xFF2F2F78, 0xFF2B3A7E, 0xFF274485, 0xFF234F8C, 0xFF1F5A92).map { Color(it) },
        steps(0xFF050A08, 0xFF0C1F17),
        steps(0xFF16191E, 0xFF2B3038),
        steps(0xFF081428, 0xFF11406A),
    ).map { l -> l.map { lerp(it, Night, 0.14f) } }
    private val stops = Bands.map { c -> Array(c.size) { i -> (i + 0.5f) / c.size to c[i] } }

    /** The accent; a little deeper on the light background so text in it stays readable. */
    val accent: Color get() = Accents[accentIndex.coerceIn(0, Accents.size - 1)].let { if (light) lerp(it, Color.Black, 0.32f) else it }
    val bandStops: Array<Pair<Float, Color>> get() = stops[look.coerceIn(0, stops.size - 1)]

    private fun prefs(c: Context) = c.getSharedPreferences("carset", 0)

    fun load(c: Context) {
        val p = prefs(c)
        look = p.getInt("look", 0).coerceIn(0, Bands.size - 1)
        accentIndex = p.getInt("accent", 0).coerceIn(0, Accents.size - 1)
        light = p.getBoolean("phone_light", false)
    }

    /** Set here (from the phone or what the unit answered); [dirty] marks it to be sent to the unit. */
    fun set(c: Context, newLook: Int, newAccent: Int, dirty: Boolean) {
        look = newLook.coerceIn(0, Bands.size - 1)
        accentIndex = newAccent.coerceIn(0, Accents.size - 1)
        val e = prefs(c).edit().putInt("look", look).putInt("accent", accentIndex)
        if (dirty) e.putBoolean("d_look", true).putBoolean("d_accent", true)
        e.apply()
    }
}

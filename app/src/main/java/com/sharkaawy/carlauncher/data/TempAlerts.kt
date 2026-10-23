package com.sharkaawy.carlauncher.data

import android.media.AudioManager
import android.media.ToneGenerator
import com.sharkaawy.carlauncher.obd.ObdData

enum class AlertLevel { NORMAL, WARN, DANGER }
enum class AlertSource { COOLANT, OIL }

data class TempAlert(val source: AlertSource, val level: AlertLevel, val value: Float)

data class Thresholds(
    val coolantWarn: Int = 98,
    val coolantDanger: Int = 105,
    val oilWarn: Int = 130,
    val oilDanger: Int = 145,
)

/**
 * Turns temperatures into an alert level. Levels have 3°C of hysteresis on the way down so a reading
 * hovering around a threshold doesn't make the banner and the beeps flap on and off.
 */
class TempAlertMonitor {
    private var coolant = AlertLevel.NORMAL
    private var oil = AlertLevel.NORMAL

    fun evaluate(d: ObdData, t: Thresholds): TempAlert? {
        coolant = step(d.coolant, coolant, t.coolantWarn, t.coolantDanger)
        oil = step(d.oil, oil, t.oilWarn, t.oilDanger)
        val c = d.coolant
        val o = d.oil
        return when {
            c != null && coolant != AlertLevel.NORMAL && (coolant >= oil || o == null) ->
                TempAlert(AlertSource.COOLANT, coolant, c)
            o != null && oil != AlertLevel.NORMAL -> TempAlert(AlertSource.OIL, oil, o)
            else -> null
        }
    }

    private fun step(v: Float?, prev: AlertLevel, warn: Int, danger: Int): AlertLevel {
        if (v == null) return AlertLevel.NORMAL
        val rising = when {
            v >= danger -> AlertLevel.DANGER
            v >= warn -> AlertLevel.WARN
            else -> AlertLevel.NORMAL
        }
        if (rising >= prev) return rising
        val falling = when {
            v >= danger - HYSTERESIS -> AlertLevel.DANGER
            v >= warn - HYSTERESIS -> AlertLevel.WARN
            else -> AlertLevel.NORMAL
        }
        return minOf(falling, prev)
    }

    private companion object { const val HYSTERESIS = 3f }
}

/** Beeps on the alarm stream so it is audible even when the media volume is low. */
class AlertSound {
    private var tone: ToneGenerator? = null

    fun beep(urgent: Boolean) {
        runCatching {
            val g = tone ?: ToneGenerator(AudioManager.STREAM_ALARM, 100).also { tone = it }
            if (urgent) g.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700)
            else g.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
        }
    }

    fun release() {
        runCatching { tone?.release() }
        tone = null
    }
}

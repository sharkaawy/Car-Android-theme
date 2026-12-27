package com.sharkaawy.carlauncher.data

import android.media.AudioManager
import android.media.ToneGenerator
import com.sharkaawy.carlauncher.obd.ObdData

enum class AlertLevel { NORMAL, WARN, DANGER }

/** Declaration order is also the priority when several alerts are active at once. */
enum class AlertSource { COOLANT, OIL, BATTERY, FUEL, CHECK_ENGINE, FUEL_TRIM, SPEED, GEARBOX }

/** Gearbox fluid: hot from this (long climbs, towing, sand), too hot from [GEARBOX_DANGER_C]. */
const val GEARBOX_WARN_C = 115
const val GEARBOX_DANGER_C = 125

/** [limit] is the speed limit the reading is judged against (speed alerts only), so the card can show how far over you are. */
/** Alerts that share a sound setting. */
enum class AlertGroup { TEMP, BATTERY, FUEL, SPEED, ENGINE }

fun AlertSource.group() = when (this) {
    AlertSource.COOLANT, AlertSource.OIL, AlertSource.GEARBOX -> AlertGroup.TEMP
    AlertSource.BATTERY -> AlertGroup.BATTERY
    AlertSource.FUEL -> AlertGroup.FUEL
    AlertSource.SPEED -> AlertGroup.SPEED
    AlertSource.CHECK_ENGINE, AlertSource.FUEL_TRIM -> AlertGroup.ENGINE
}

/** The sound an alert group uses: its own choice, or the general one when [own] is -1. */
fun resolveTone(own: Int, general: Int) = if (own in 0 until ALERT_TONE_COUNT) own else general

data class CarAlert(val source: AlertSource, val level: AlertLevel, val value: Float, val limit: Float? = null)

/**
 * User-adjustable limits. Temperatures are °C, fuel is %, battery is in tenths of a volt
 * (118 = 11.8 V) so every setting can be a plain Int stepper.
 */
data class Thresholds(
    val coolantWarn: Int = 98,
    val coolantDanger: Int = 105,
    val oilWarn: Int = 130,
    val oilDanger: Int = 145,
    val batteryWarn: Int = 118,
    val batteryDanger: Int = 110,
    val fuelWarn: Int = 15,
    val fuelDanger: Int = 8,
    /** km/h; 0 = off. */
    val speedLimit: Int = 0,
    /** km/h of the second, stronger speed warning; 0 = 30 above the limit. */
    val speedDanger: Int = 0,
    /** The alerts that come from the engine computer's own findings: check-engine lamp, fuel trim far from zero. */
    val smart: Boolean = true,
    /** Long-term fuel trim, in % away from zero. */
    val trimWarn: Int = 15,
    val trimDanger: Int = 25,
    /**
     * Also judge the battery while the engine is off. Off by default: with the key off (or on without the engine) the voltage
     * simply shows what the battery rests at and drops with every load, so it warned each time the engine stopped.
     */
    val batteryEngineOff: Boolean = false,
) {
    /** With the engine running the alternator should be charging, so a healthy car reads ~0.8 V higher. */
    /** The speed at which the warning turns into the stronger one (always above the limit). */
    fun speedDangerAt() = if (speedDanger > speedLimit) speedDanger else speedLimit + 30

    fun batteryWarnV(running: Boolean) = batteryWarn / 10f + if (running) RUNNING_OFFSET_V else 0f
    fun batteryDangerV(running: Boolean) = batteryDanger / 10f + if (running) RUNNING_OFFSET_V else 0f

    companion object {
        const val RUNNING_OFFSET_V = 0.8f
        const val RUNNING_RPM = 600f
        /** After the engine starts the alternator needs a few seconds before the voltage means anything (cranking pulls it down). */
        const val SETTLE_MS = 8_000L
    }
}

/**
 * Turns OBD readings into alerts. Levels have hysteresis on the way back down so a reading hovering
 * around a limit doesn't make the banner and the beeps flap on and off. (The fuel reading itself is
 * smoothed where it is sampled, see [smooth], because the tank sensor sloshes in corners.)
 */
class CarAlertMonitor {
    private val levels = mutableMapOf<AlertSource, AlertLevel>()
    private var runningSince: Long? = null

    /** Active alerts, most severe first. */
    fun evaluate(d: ObdData, t: Thresholds, speed: Float? = null, nowMs: Long = System.currentTimeMillis()): List<CarAlert> {
        val running = (d.rpm ?: 0f) >= Thresholds.RUNNING_RPM
        if (!running) runningSince = null else if (runningSince == null) runningSince = nowMs
        val settled = running && nowMs - (runningSince ?: nowMs) >= Thresholds.SETTLE_MS
        // The charging system is judged once the engine has run a few seconds; the resting battery only if asked for.
        val batteryVolts = when {
            settled -> d.voltage
            !running && t.batteryEngineOff -> d.voltage
            else -> null
        }
        return listOfNotNull(
            check(AlertSource.COOLANT, d.coolant, t.coolantWarn.toFloat(), t.coolantDanger.toFloat(), 3f, lowIsBad = false),
            check(AlertSource.OIL, d.oil, t.oilWarn.toFloat(), t.oilDanger.toFloat(), 3f, lowIsBad = false),
            check(AlertSource.GEARBOX, d.gearboxC, GEARBOX_WARN_C.toFloat(), GEARBOX_DANGER_C.toFloat(), 3f, lowIsBad = false),
            check(AlertSource.BATTERY, batteryVolts, t.batteryWarnV(running), t.batteryDangerV(running), 0.2f, lowIsBad = true),
            check(AlertSource.FUEL, d.fuel, t.fuelWarn.toFloat(), t.fuelDanger.toFloat(), 2f, lowIsBad = true),
            if (!t.smart) null else check(AlertSource.CHECK_ENGINE, d.milOn?.let { if (it) 1f else 0f }, 1f, 2f, 0.5f, lowIsBad = false),
            if (!t.smart) null else check(AlertSource.FUEL_TRIM, d.ltft?.let { kotlin.math.abs(it) }, t.trimWarn.toFloat(), t.trimDanger.toFloat(), 2f, lowIsBad = false),
            // 5 km/h of hysteresis so hovering around the limit does not make it beep on and off.
            check(AlertSource.SPEED, speed.takeIf { t.speedLimit > 0 }, t.speedLimit.toFloat(), t.speedDangerAt().toFloat(), 5f, lowIsBad = false)?.copy(limit = t.speedLimit.toFloat()),
        ).sortedWith(compareByDescending<CarAlert> { it.level }.thenBy { it.source })
    }

    private fun check(
        source: AlertSource, v: Float?, warn: Float, danger: Float, hysteresis: Float, lowIsBad: Boolean,
    ): CarAlert? {
        val prev = levels[source] ?: AlertLevel.NORMAL
        val level = if (v == null) AlertLevel.NORMAL else levelFor(v, prev, warn, danger, hysteresis, lowIsBad)
        levels[source] = level
        return if (v == null || level == AlertLevel.NORMAL) null else CarAlert(source, level, v)
    }

    private fun levelFor(
        v: Float, prev: AlertLevel, warn: Float, danger: Float, hysteresis: Float, lowIsBad: Boolean,
    ): AlertLevel {
        // Mirror "low is bad" signals so the same "higher = worse" logic covers both directions.
        val sign = if (lowIsBad) -1f else 1f
        val x = v * sign
        val w = warn * sign
        val d = danger * sign
        val rising = when {
            x >= d -> AlertLevel.DANGER
            x >= w -> AlertLevel.WARN
            else -> AlertLevel.NORMAL
        }
        if (rising >= prev) return rising
        val falling = when {
            x >= d - hysteresis -> AlertLevel.DANGER
            x >= w - hysteresis -> AlertLevel.WARN
            else -> AlertLevel.NORMAL
        }
        return minOf(falling, prev)
    }
}

/** Beeps on the alarm stream so it is audible even when the media volume is low. */
class AlertSound {
    private var tone: ToneGenerator? = null

    fun beep(urgent: Boolean, style: Int = 0) {
        runCatching {
            val g = tone ?: ToneGenerator(AudioManager.STREAM_ALARM, 100).also { tone = it }
            val (soft, hard) = toneFor(style)
            if (urgent) g.startTone(hard, 700) else g.startTone(soft, 300)
        }
    }

    fun release() {
        runCatching { tone?.release() }
        tone = null
    }
}

/** The sounds an alert can use, as (warning, danger) tone pairs; the index is what the settings store. */
fun toneFor(style: Int): Pair<Int, Int> = when (style) {
    1 -> ToneGenerator.TONE_PROP_ACK to ToneGenerator.TONE_CDMA_ABBR_ALERT
    2 -> ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK to ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK
    3 -> ToneGenerator.TONE_SUP_ERROR to ToneGenerator.TONE_SUP_ERROR
    else -> ToneGenerator.TONE_PROP_BEEP2 to ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
}

const val ALERT_TONE_COUNT = 4

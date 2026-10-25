package com.sharkaawy.carlauncher.obd

/** Standard OBD-II mode 01 PIDs we read — only ones the UI shows. [slow] PIDs are polled less often. */
enum class Pid(val code: String, val bytes: Int, val slow: Boolean, val decode: (IntArray) -> Float) {
    SPEED("0D", 1, false, { it[0].toFloat() }),
    RPM("0C", 2, false, { (it[0] * 256 + it[1]) / 4f }),
    LOAD("04", 1, true, { it[0] * 100f / 255f }),
    COOLANT("05", 1, true, { it[0] - 40f }),
    INTAKE("0F", 1, true, { it[0] - 40f }),
    FUEL("2F", 1, true, { it[0] * 100f / 255f }),
    VOLTAGE("42", 2, true, { (it[0] * 256 + it[1]) / 1000f }),
    OIL("5C", 1, true, { it[0] - 40f }),
    /** Mass air flow in g/s: with the speed it gives the live fuel consumption. */
    MAF("10", 2, false, { (it[0] * 256 + it[1]) / 100f }),
    /** Intake manifold pressure in kPa: lets cars without an air-flow sensor estimate fuel use. */
    MAP("0B", 1, false, { it[0].toFloat() }),
}

data class ObdData(
    val speed: Float? = null,
    val rpm: Float? = null,
    val load: Float? = null,
    val coolant: Float? = null,
    val intake: Float? = null,
    val fuel: Float? = null,
    val voltage: Float? = null,
    val oil: Float? = null,
    val maf: Float? = null,
    val map: Float? = null,
) {
    fun with(pid: Pid, v: Float?) = when (pid) {
        Pid.SPEED -> copy(speed = v)
        Pid.RPM -> copy(rpm = v)
        Pid.LOAD -> copy(load = v)
        Pid.COOLANT -> copy(coolant = v)
        Pid.INTAKE -> copy(intake = v)
        Pid.FUEL -> copy(fuel = v)
        Pid.VOLTAGE -> copy(voltage = v)
        Pid.OIL -> copy(oil = v)
        Pid.MAF -> copy(maf = v)
        Pid.MAP -> copy(map = v)
    }
}

sealed interface ObdStatus {
    data object Disconnected : ObdStatus
    data object Connecting : ObdStatus
    data object Connected : ObdStatus
    data class Error(val message: String) : ObdStatus
}

/** Exponential moving average step: the first sample is taken as-is. */
fun smooth(previous: Float?, sample: Float, alpha: Float): Float =
    if (previous == null) sample else previous + alpha * (sample - previous)

private val OBD_NAME = Regex("obd|konnwei|elm\\s*327|elm-?327|kw90|vlink|v-link|vgate|veepeak", RegexOption.IGNORE_CASE)

/** True if a paired Bluetooth device's name looks like an OBD-II adapter. */
fun looksLikeObdAdapter(name: String?): Boolean = name != null && OBD_NAME.containsMatchIn(name)

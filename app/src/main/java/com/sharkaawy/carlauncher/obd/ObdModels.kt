package com.sharkaawy.carlauncher.obd

/** Standard OBD-II mode 01 PIDs we read. [slow] PIDs are polled less often. */
enum class Pid(val code: String, val bytes: Int, val slow: Boolean, val decode: (IntArray) -> Float) {
    SPEED("0D", 1, false, { it[0].toFloat() }),
    RPM("0C", 2, false, { (it[0] * 256 + it[1]) / 4f }),
    THROTTLE("11", 1, false, { it[0] * 100f / 255f }),
    LOAD("04", 1, true, { it[0] * 100f / 255f }),
    COOLANT("05", 1, true, { it[0] - 40f }),
    INTAKE("0F", 1, true, { it[0] - 40f }),
    FUEL("2F", 1, true, { it[0] * 100f / 255f }),
    VOLTAGE("42", 2, true, { (it[0] * 256 + it[1]) / 1000f }),
    OIL("5C", 1, true, { it[0] - 40f }),
}

data class ObdData(
    val speed: Float? = null,
    val rpm: Float? = null,
    val throttle: Float? = null,
    val load: Float? = null,
    val coolant: Float? = null,
    val intake: Float? = null,
    val fuel: Float? = null,
    val voltage: Float? = null,
    val oil: Float? = null,
) {
    fun with(pid: Pid, v: Float?) = when (pid) {
        Pid.SPEED -> copy(speed = v)
        Pid.RPM -> copy(rpm = v)
        Pid.THROTTLE -> copy(throttle = v)
        Pid.LOAD -> copy(load = v)
        Pid.COOLANT -> copy(coolant = v)
        Pid.INTAKE -> copy(intake = v)
        Pid.FUEL -> copy(fuel = v)
        Pid.VOLTAGE -> copy(voltage = v)
        Pid.OIL -> copy(oil = v)
    }
}

sealed interface ObdStatus {
    data object Disconnected : ObdStatus
    data object Connecting : ObdStatus
    data object Connected : ObdStatus
    data class Error(val message: String) : ObdStatus
}

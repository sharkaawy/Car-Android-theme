package com.sharkaawy.carlauncher.ui

import androidx.annotation.StringRes
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.AlertLevel
import com.sharkaawy.carlauncher.data.AlertSource
import com.sharkaawy.carlauncher.data.CarAlert
import kotlin.math.roundToInt

/** Shared by the in-app banner and the over-other-apps banner so both always say the same thing. */
@StringRes
fun alertMessageRes(alert: CarAlert): Int {
    val danger = alert.level == AlertLevel.DANGER
    return when (alert.source) {
        AlertSource.COOLANT -> if (danger) R.string.alert_coolant_danger else R.string.alert_coolant_warn
        AlertSource.OIL -> if (danger) R.string.alert_oil_danger else R.string.alert_oil_warn
        AlertSource.BATTERY -> if (danger) R.string.alert_battery_danger else R.string.alert_battery_warn
        AlertSource.FUEL -> if (danger) R.string.alert_fuel_danger else R.string.alert_fuel_warn
        AlertSource.CHECK_ENGINE -> R.string.alert_mil
        AlertSource.FUEL_TRIM -> if (danger) R.string.alert_trim_danger else R.string.alert_trim_warn
        AlertSource.SPEED -> if (danger) R.string.alert_speed_danger else R.string.alert_speed_warn
    }
}

/** Battery is shown with one decimal (12.4 V); everything else as a whole number. */
fun alertMessageArg(alert: CarAlert): Any =
    if (alert.source == AlertSource.BATTERY) alert.value else alert.value.roundToInt()

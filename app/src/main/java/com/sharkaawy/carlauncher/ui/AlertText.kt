package com.sharkaawy.carlauncher.ui

import androidx.annotation.StringRes
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.AlertLevel
import com.sharkaawy.carlauncher.data.AlertSource
import com.sharkaawy.carlauncher.data.CarAlert
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What an alert card says, in three parts: what it is about ([title]), the number that matters ([number] with its unit)
 * and one short line on what to do ([advice]). Shared by the in-app card and the one over other apps so they match.
 */
data class AlertParts(
    @StringRes val title: Int,
    val number: String,
    /** A fixed unit like "°C", used when [unitRes] is null. */
    val unit: String,
    @StringRes val unitRes: Int?,
    @StringRes val advice: Int,
)

/** For speed alerts: "Limit 100 km/h · 16 over"; null for every other alert (and when no limit is known). */
fun alertDetail(context: android.content.Context, alert: CarAlert): String? {
    val limit = alert.limit?.roundToInt() ?: return null
    if (alert.source != AlertSource.SPEED) return null
    return context.getString(R.string.alert_speed_detail, limit, (alert.value.roundToInt() - limit).coerceAtLeast(0))
}

fun alertParts(alert: CarAlert): AlertParts {
    val danger = alert.level == AlertLevel.DANGER
    val whole = alert.value.roundToInt().toString()
    return when (alert.source) {
        AlertSource.COOLANT -> AlertParts(R.string.alert_title_coolant, whole, "°C", null, if (danger) R.string.alert_adv_coolant_danger else R.string.alert_adv_coolant_warn)
        AlertSource.GEARBOX -> AlertParts(R.string.alert_title_gearbox, whole, "°C", null, if (danger) R.string.alert_adv_gearbox_danger else R.string.alert_adv_gearbox_warn)
        AlertSource.OIL -> AlertParts(R.string.alert_title_oil, whole, "°C", null, if (danger) R.string.alert_adv_oil_danger else R.string.alert_adv_oil_warn)
        AlertSource.BATTERY -> AlertParts(R.string.alert_title_battery, String.format(Locale.US, "%.1f", alert.value), "V", null, if (danger) R.string.alert_adv_battery_danger else R.string.alert_adv_battery_warn)
        AlertSource.FUEL -> AlertParts(R.string.alert_title_fuel, whole, "%", null, if (danger) R.string.alert_adv_fuel_danger else R.string.alert_adv_fuel_warn)
        AlertSource.CHECK_ENGINE -> AlertParts(R.string.alert_title_mil, "", "", null, R.string.alert_adv_mil)
        AlertSource.FUEL_TRIM -> AlertParts(R.string.alert_title_trim, whole, "%", null, if (danger) R.string.alert_adv_trim_danger else R.string.alert_adv_trim_warn)
        AlertSource.SPEED -> AlertParts(R.string.alert_title_speed, whole, "", R.string.unit_kmh, if (danger) R.string.alert_adv_speed_danger else R.string.alert_adv_speed_warn)
    }
}

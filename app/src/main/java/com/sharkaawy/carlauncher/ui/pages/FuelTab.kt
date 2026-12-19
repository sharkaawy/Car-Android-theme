package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.FuelEntry
import com.sharkaawy.carlauncher.data.parseDecimal
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.ui.components.StatTile
import com.sharkaawy.carlauncher.ui.components.Stepper
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun FuelTab(vm: CarCore) {
    val entries by vm.fuelEntries.collectAsStateWithLifecycle()
    val summary by vm.fuelSummary.collectAsStateWithLifecycle()
    val odo by vm.odometerKm.collectAsStateWithLifecycle()
    var liters by rememberSaveable { mutableStateOf("") }
    val price by vm.fuelPrice.collectAsStateWithLifecycle() // set once in the settings
    var full by rememberSaveable { mutableStateOf(true) }
    var invalid by remember { mutableStateOf(false) }

    fun fmt(v: Float?, decimals: Int) = if (v == null) "--" else String.format(java.util.Locale.US, "%.${decimals}f", v)

    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().height(112.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val tile = Modifier.weight(1f).fillMaxHeight()
                StatTile(stringResource(R.string.fuel_avg), fmt(summary.averageL100, 1), "L/100", tile)
                StatTile(stringResource(R.string.fuel_last), fmt(summary.lastL100, 1), "L/100", tile)
                StatTile(stringResource(R.string.fuel_cost_km), fmt(summary.costPerKm, 3), "/km", tile)
            }
            if (entries.isEmpty()) {
                Text(stringResource(R.string.fuel_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(entries.sortedByDescending { it.odometerKm }, key = { it.id }) { e ->
                        FuelCard(e, summary.perEntryL100[e.id]) { vm.deleteFuelEntry(e.id) }
                    }
                }
            }
        }

        Glass(Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(24.dp)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.fuel_form_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                OutlinedTextField(
                    liters, { liters = it; invalid = false }, label = { Text(stringResource(R.string.fuel_liters)) },
                    singleLine = true, keyboardOptions = decimal, modifier = Modifier.fillMaxWidth(),
                )
                // The price comes from the settings and the odometer from the app's own count (what the trips add up to): nothing to type.
                Text(
                    if (price > 0f) stringResource(R.string.fuel_price_saved, String.format(java.util.Locale.US, "%.3f", price)) else stringResource(R.string.fuel_price_unset),
                    fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.fuel_odo_auto, odo.roundToInt()), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(full, { full = it })
                    Text(stringResource(R.string.fuel_full), fontSize = 16.sp)
                }
                if (invalid) Text(stringResource(R.string.fuel_invalid), color = Danger, fontSize = 14.sp)
                GlassChip(true, {
                    val l = parseDecimal(liters)
                    if (l == null || l <= 0f) {
                        invalid = true
                    } else {
                        vm.addFuelEntry(l, price.takeIf { it > 0f }, odo, full)
                        liters = ""; invalid = false
                    }
                }, Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.fuel_add), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(vertical = 14.dp),
                    )
                }
                Text(stringResource(R.string.fuel_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The fuel settings on a page of their own: the price per litre, the odometer reading when the count began (typed once: every distance after it is worked out) and the tank size, the same on the phone. */
@Composable
fun FuelSettingsTab(vm: CarCore) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
        Glass(Modifier.fillMaxWidth(0.7f).fillMaxHeight(), RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FuelSettings(vm)
            }
        }
    }
}

@Composable
private fun FuelSettings(vm: CarCore) {
    val price by vm.fuelPrice.collectAsStateWithLifecycle()
    var priceText by remember { mutableStateOf(if (price > 0f) price.toString().removeSuffix(".0") else "") }
    // A price that arrives from the phone replaces the box unless it already says the same.
    androidx.compose.runtime.LaunchedEffect(price) { if ((parseDecimal(priceText) ?: 0f) != price) priceText = if (price > 0f) price.toString().removeSuffix(".0") else "" }
    OutlinedTextField(
        priceText, { priceText = it; vm.setFuelPrice(parseDecimal(it)) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.settings_fuel_price)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
    val odoStart by vm.odometerStartKm.collectAsStateWithLifecycle()
    val odoNow by vm.odometerKm.collectAsStateWithLifecycle()
    var odoStartText by remember(odoStart) { mutableStateOf(odoStart.toLong().toString()) }
    OutlinedTextField(
        odoStartText, { t -> odoStartText = t.filter(Char::isDigit).take(7); odoStartText.toLongOrNull()?.let { vm.setOdometerStart(it.toDouble()) } },
        Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.settings_odo_start)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Text(stringResource(R.string.settings_odo_start_hint, (odoNow - odoStart).toLong(), odoNow.toLong()), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    val tank by vm.tankLiters.collectAsStateWithLifecycle()
    Stepper(stringResource(R.string.settings_tank), tank, " L") { vm.setTankLiters(it) }
    // The size learnt from fill-ups, when two of them agree; the range uses it instead of the typed one.
    val learnt by vm.calibratedTank.collectAsStateWithLifecycle()
    Text(
        learnt?.let { stringResource(R.string.range_tank_learnt, it) } ?: stringResource(R.string.range_tank_learning),
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // Where the fuel level comes from: some cars always answer 100 %, then it is worked out from the fill-ups.
    val source by vm.fuelSource.collectAsStateWithLifecycle()
    val stuck by vm.fuelSensorStuck.collectAsStateWithLifecycle()
    Text(stringResource(R.string.fuel_source), fontSize = 18.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(R.string.fuel_source_auto, R.string.fuel_source_car, R.string.fuel_source_fills).forEachIndexed { i, label ->
            androidx.compose.material3.FilterChip(source == i, { vm.setFuelSource(i) }, label = { Text(stringResource(label)) })
        }
    }
    Text(
        stringResource(when (stuck) { true -> R.string.fuel_sensor_stuck; false -> R.string.fuel_sensor_ok; null -> R.string.fuel_sensor_watching }),
        fontSize = 13.sp, color = if (stuck == true) com.sharkaawy.carlauncher.ui.Warn else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (stuck != null) androidx.compose.material3.TextButton({ vm.resetFuelWatch() }) { Text(stringResource(R.string.fuel_sensor_recheck)) }
    Text(stringResource(R.string.fuel_source_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val reserve by vm.fuelReserve.collectAsStateWithLifecycle()
    Stepper(stringResource(R.string.range_reserve), reserve, " L") { vm.setFuelReserve(it) }
    Text(stringResource(R.string.fuel_odo_once), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(stringResource(R.string.fuel_settings_sync), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun FuelCard(e: FuelEntry, l100: Float?, onDelete: () -> Unit) {
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.dateMs)) +
                        if (e.full) "  •  " + stringResource(R.string.fuel_full_badge) else "",
                    fontSize = 18.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    String.format(java.util.Locale.US, "%.1f L", e.liters) +
                        (e.pricePerLiter?.let { String.format(java.util.Locale.US, "  ×  %.3f", it) } ?: "") +
                        "  •  " + e.odometerKm.roundToInt() + " " + stringResource(R.string.unit_km),
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (l100 != null) {
                Text(
                    String.format(java.util.Locale.US, "%.1f L/100", l100),
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                )
            }
            Box(Modifier.size(52.dp).clip(CircleShape).clickable(onClick = onDelete), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Delete, stringResource(R.string.maps_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

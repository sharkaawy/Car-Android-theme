package com.sharkaawy.carlauncher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.parseDecimal
import com.sharkaawy.carlauncher.ui.Danger
import kotlin.math.roundToInt

/**
 * A fill-up form over the dashboard (opened by tapping the fuel-use tile): litres only: the price per litre comes from the settings and the odometer from the app's own count and whether the tank was filled to the top, which is what makes the consumption exact.
 * It is drawn inside the app rather than as a dialog window so the unit's hidden bars stay hidden.
 */
@Composable
fun FuelFillPopup(vm: CarCore, onDismiss: () -> Unit) {
    val odo by vm.odometerKm.collectAsStateWithLifecycle()
    var liters by remember { mutableStateOf("") }
    val price by vm.fuelPrice.collectAsStateWithLifecycle() // set once in the settings
    var full by remember { mutableStateOf(true) }
    var invalid by remember { mutableStateOf(false) }
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    // The dimmed backdrop closes the form when tapped; the card itself swallows its own taps.
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Glass(
            Modifier.width(560.dp).padding(16.dp).imePadding().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            RoundedCornerShape(28.dp),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.fuel_popup_title), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    liters, { liters = it; invalid = false }, Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = decimal,
                    label = { Text(stringResource(R.string.fuel_liters)) },
                )
                // The price comes from the settings and the odometer from the app's own count (what the trips add up to): nothing to type.
                Text(
                    if (price > 0f) stringResource(R.string.fuel_price_saved, String.format(java.util.Locale.US, "%.3f", price)) else stringResource(R.string.fuel_price_unset),
                    fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.fuel_odo_auto, odo.roundToInt()), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(full, { full = it })
                    Text(stringResource(R.string.fuel_full), fontSize = 17.sp)
                }
                if (invalid) Text(stringResource(R.string.fuel_invalid), color = Danger, fontSize = 15.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassChip(true, {
                        val l = parseDecimal(liters)
                        if (l == null || l <= 0f) invalid = true
                        else { vm.addFuelEntry(l, price.takeIf { it > 0f }, odo, full); onDismiss() }
                    }, Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.fuel_add), fontSize = 19.sp, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(vertical = 14.dp),
                        )
                    }
                    GlassChip(false, onDismiss, Modifier.weight(0.6f)) {
                        Text(stringResource(R.string.texts_cancel), fontSize = 19.sp, modifier = Modifier.padding(vertical = 14.dp))
                    }
                }
                // The range does not match the car's own display: say what the car shows, and the level starts again from there.
                Text(stringResource(R.string.fix_title), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                Text(stringResource(R.string.fix_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                var carKm by remember { mutableStateOf("") }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        carKm, { carKm = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(stringResource(R.string.fix_car_km)) },
                    )
                    GlassChip(true, { carKm.toIntOrNull()?.let { vm.setFuelFromCarRange(it); onDismiss() } }, Modifier.width(140.dp)) {
                        Text(stringResource(R.string.fix_apply), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(vertical = 12.dp))
                    }
                }
                Text(stringResource(R.string.fix_gauge), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("¼" to 0.25f, "½" to 0.5f, "¾" to 0.75f, stringResource(R.string.fix_full) to 1f).forEach { (label, f) ->
                        GlassChip(false, { vm.setFuelFraction(f); onDismiss() }, Modifier.weight(1f)) {
                            Text(label, fontSize = 18.sp, modifier = Modifier.padding(vertical = 10.dp))
                        }
                    }
                }
            }
        }
    }
}

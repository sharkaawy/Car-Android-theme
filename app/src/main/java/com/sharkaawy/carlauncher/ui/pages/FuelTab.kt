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
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun FuelTab(vm: CarCore) {
    val entries by vm.fuelEntries.collectAsStateWithLifecycle()
    val summary by vm.fuelSummary.collectAsStateWithLifecycle()
    val odo by vm.odometerKm.collectAsStateWithLifecycle()
    var liters by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var odoText by rememberSaveable { mutableStateOf("") } // empty = use the app's current odometer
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
                OutlinedTextField(
                    price, { price = it; invalid = false }, label = { Text(stringResource(R.string.fuel_price)) },
                    singleLine = true, keyboardOptions = decimal, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    odoText, { odoText = it; invalid = false }, label = { Text(stringResource(R.string.fuel_odometer)) },
                    placeholder = { Text(odo.roundToInt().toString()) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(full, { full = it })
                    Text(stringResource(R.string.fuel_full), fontSize = 16.sp)
                }
                if (invalid) Text(stringResource(R.string.fuel_invalid), color = Danger, fontSize = 14.sp)
                GlassChip(true, {
                    val l = parseDecimal(liters)
                    val p = if (price.isBlank()) null else parseDecimal(price)
                    val km = if (odoText.isBlank()) odo else parseDecimal(odoText)?.toDouble()
                    if (l == null || (price.isNotBlank() && p == null) || km == null) {
                        invalid = true
                    } else {
                        vm.addFuelEntry(l, p, km, full)
                        liters = ""; price = ""; odoText = ""; invalid = false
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

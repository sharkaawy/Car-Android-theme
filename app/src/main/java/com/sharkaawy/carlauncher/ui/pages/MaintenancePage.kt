package com.sharkaawy.carlauncher.ui.pages

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarViewModel
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.DueState
import com.sharkaawy.carlauncher.data.Maintenance
import com.sharkaawy.carlauncher.data.MaintenanceStatus
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.ui.components.Stepper
import kotlin.math.roundToInt

@StringRes
fun maintenanceName(id: String): Int = when (id) {
    "oil" -> R.string.maint_oil
    "tires" -> R.string.maint_tires
    "air_filter" -> R.string.maint_air_filter
    "cabin_filter" -> R.string.maint_cabin_filter
    "brakes" -> R.string.maint_brakes
    "brake_fluid" -> R.string.maint_brake_fluid
    "coolant" -> R.string.maint_coolant
    "inspection" -> R.string.maint_inspection
    else -> R.string.nav_maintenance
}

private val Ok = Color(0xFF69F0AE)

private fun DueState.rank() = when (this) {
    DueState.OVERDUE -> 0
    DueState.SOON -> 1
    DueState.OK -> 2
    DueState.UNKNOWN -> 3
}

@Composable
fun MaintenancePage(vm: CarViewModel) {
    val odo by vm.odometerKm.collectAsStateWithLifecycle()
    val statuses by vm.maintenanceStatuses.collectAsStateWithLifecycle()
    var odoText by remember { mutableStateOf(odo.roundToInt().toString()) }
    val focus = LocalFocusManager.current
    // Applied on Done / when the field loses focus. Applying every keystroke would briefly set the
    // odometer to "8", "84", … and could flash wrong service reminders.
    fun commitOdometer() {
        val km = odoText.toIntOrNull()
        if (km != null) vm.setOdometer(km.toDouble()) else odoText = odo.roundToInt().toString()
    }
    var expandedId by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.maint_odometer), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.maint_odometer_hint),
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = odoText,
                    onValueChange = { t -> odoText = t.filter(Char::isDigit).take(7) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commitOdometer(); focus.clearFocus() }),
                    suffix = { Text(stringResource(R.string.unit_km)) },
                    modifier = Modifier.width(220.dp).onFocusChanged { if (!it.isFocused) commitOdometer() },
                )
            }
        }

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(statuses.sortedBy { it.state.rank() }, key = { it.item.id }) { s ->
                MaintenanceCard(
                    s, odo, expanded = expandedId == s.item.id,
                    onToggle = { expandedId = if (expandedId == s.item.id) null else s.item.id },
                    vm = vm,
                )
            }
            item {
                Text(
                    stringResource(R.string.maint_defaults_hint),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun MaintenanceCard(s: MaintenanceStatus, odo: Double, expanded: Boolean, onToggle: () -> Unit, vm: CarViewModel) {
    val item = s.item
    val color = when (s.state) {
        DueState.OVERDUE -> Danger
        DueState.SOON -> Warn
        DueState.OK -> Ok
        DueState.UNKNOWN -> Color.White.copy(alpha = 0.45f)
    }
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(color))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(maintenanceName(item.id)), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(statusText(s), fontSize = 15.sp, color = if (s.state == DueState.UNKNOWN || s.state == DueState.OK) MaterialTheme.colorScheme.onSurfaceVariant else color)
                }
                GlassChip(s.state == DueState.OVERDUE || s.state == DueState.SOON, { vm.markMaintenanceDone(item.id) }) {
                    Text(stringResource(R.string.maint_done_now), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                }
                GlassChip(false, onToggle) {
                    Text(
                        stringResource(if (expanded) R.string.maint_close else R.string.maint_edit),
                        fontSize = 16.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
            if (s.state != DueState.UNKNOWN) {
                LinearProgressIndicator(
                    progress = { s.usedFraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = color,
                    trackColor = Color.White.copy(alpha = 0.15f),
                )
            }
            if (expanded) EditPanel(s, odo, vm)
        }
    }
}

@Composable
private fun EditPanel(s: MaintenanceStatus, odo: Double, vm: CarViewModel) {
    val item = s.item
    val now = System.currentTimeMillis()
    val kmUnit = stringResource(R.string.unit_km)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
        item.intervalKm?.let { km ->
            Stepper(stringResource(R.string.maint_every_km), km, "", { "%,d %s".format(it, kmUnit) }, step = 500) { v ->
                vm.updateMaintenance(item.id) { it.copy(intervalKm = v.coerceIn(500, 200_000)) }
            }
        }
        item.intervalMonths?.let { months ->
            Stepper(stringResource(R.string.maint_every_months), months, "") { v ->
                vm.updateMaintenance(item.id) { it.copy(intervalMonths = v.coerceIn(1, 120)) }
            }
        }
        if (item.intervalKm != null) {
            val kmAgo = item.lastKm?.let { (odo - it).roundToInt().coerceAtLeast(0) } ?: 0
            Stepper(stringResource(R.string.maint_last_km_ago), kmAgo, "", { "%,d %s".format(it, kmUnit) }, step = 500) { v ->
                vm.updateMaintenance(item.id) { it.copy(lastKm = odo - v.coerceAtLeast(0), snoozedUntilMs = 0L) }
            }
        }
        if (item.intervalMonths != null) {
            val monthsAgo = item.lastMs?.let { ((now - it) / (Maintenance.DAYS_PER_MONTH * Maintenance.DAY_MS)).roundToInt().coerceAtLeast(0) } ?: 0
            Stepper(stringResource(R.string.maint_last_months_ago), monthsAgo, "") { v ->
                val ms = now - (v.coerceAtLeast(0) * Maintenance.DAYS_PER_MONTH * Maintenance.DAY_MS).toLong()
                vm.updateMaintenance(item.id) { it.copy(lastMs = ms, snoozedUntilMs = 0L) }
            }
        }
    }
}

/** "Due in 2,300 km / 45 days", "Overdue by 400 km", or the not-set hint. */
@Composable
private fun statusText(s: MaintenanceStatus): String {
    val km = s.kmLeft
    val days = s.daysLeft
    return when (s.state) {
        DueState.UNKNOWN -> stringResource(R.string.maint_unknown)
        DueState.OVERDUE -> {
            val parts = buildList {
                if (km != null && km <= 0) add(stringResource(R.string.maint_km_fmt, -km))
                if (days != null && days <= 0) add(stringResource(R.string.maint_days_fmt, -days))
            }
            stringResource(R.string.maint_overdue, parts.joinToString(" / "))
        }
        else -> {
            val parts = buildList {
                if (km != null) add(stringResource(R.string.maint_km_fmt, km))
                if (days != null) add(stringResource(R.string.maint_days_fmt, days))
            }
            stringResource(R.string.maint_left, parts.joinToString(" / "))
        }
    }
}

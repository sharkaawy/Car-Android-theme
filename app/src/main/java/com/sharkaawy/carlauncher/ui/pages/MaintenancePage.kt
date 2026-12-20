package com.sharkaawy.carlauncher.ui.pages

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.sharkaawy.carlauncher.CarCore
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


private fun rowOf(i: com.sharkaawy.carlauncher.data.MaintenanceItem) =
    com.sharkaawy.carlauncher.shared.MaintRow(i.id, i.intervalKm, i.intervalMonths, i.lastKm, i.lastMs, i.snoozedUntilMs, i.modMs)

private fun stateColor(s: com.sharkaawy.carlauncher.shared.MaintState) = when (s) {
    com.sharkaawy.carlauncher.shared.MaintState.OVERDUE -> Danger
    com.sharkaawy.carlauncher.shared.MaintState.SOON -> Warn
    com.sharkaawy.carlauncher.shared.MaintState.OK -> Ok
    else -> Color.White.copy(alpha = 0.45f)
}

private fun sectionName(s: com.sharkaawy.carlauncher.shared.MaintState) = when (s) {
    com.sharkaawy.carlauncher.shared.MaintState.OVERDUE -> R.string.maint_sec_overdue
    com.sharkaawy.carlauncher.shared.MaintState.SOON -> R.string.maint_sec_soon
    com.sharkaawy.carlauncher.shared.MaintState.OK -> R.string.maint_sec_ok
    else -> R.string.maint_sec_unset
}

private fun dayText(ms: Long): String = java.text.SimpleDateFormat("d MMMM", java.util.Locale.getDefault()).format(java.util.Date(ms))

/** Km a day over the trips of the last 30 days, counted from the first of them (at least a week). Null without trips. */
private fun kmPerDay(trips: List<com.sharkaawy.carlauncher.data.Trip>, now: Long): Double? {
    val from = now - 30 * Maintenance.DAY_MS
    val inside = trips.filter { it.startMs in from..now }
    val km = inside.sumOf { it.distanceKm.toDouble() }
    if (km <= 0.0) return null
    val days = maxOf(7.0, (now - inside.minOf { it.startMs }) / Maintenance.DAY_MS.toDouble())
    return km / days
}

/**
 * The service list, as on the phone: a summary (odometer, km a day, how many items stand where), then overdue, coming up, in good shape
 * and not set yet. The likely due date comes from how much the car is driven; an overdue item can be snoozed a week.
 */
@Composable
fun MaintenancePage(vm: CarCore) {
    val odo by vm.odometerKm.collectAsStateWithLifecycle()
    val statuses by vm.maintenanceStatuses.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<String?>(null) }
    var doing by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()
    val kmDay = remember(trips, now / 3_600_000L) { kmPerDay(trips, now) }
    val groups = com.sharkaawy.carlauncher.shared.MaintPlan.groups(statuses.map { rowOf(it.item) }, odo, now, kmDay)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Summary(odo, kmDay, groups) }
            groups.filter { it.rows.isNotEmpty() }.forEach { g ->
                item(key = "h" + g.state) {
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(stateColor(g.state)))
                        Text(stringResource(sectionName(g.state)) + "  (" + g.rows.size + ")", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                }
                when (g.state) {
                    com.sharkaawy.carlauncher.shared.MaintState.OVERDUE, com.sharkaawy.carlauncher.shared.MaintState.SOON ->
                        items(g.rows, key = { it.first.id }) { (r, st) -> UrgentCard(r, st, odo, now, kmDay, vm, { doing = r.id }, { editing = r.id }) }
                    com.sharkaawy.carlauncher.shared.MaintState.OK -> item(key = "ok") {
                        // Two columns: the screen is wide, and these only need a glance.
                        Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                g.rows.chunked(2).forEach { pair ->
                                    Row(Modifier.fillMaxWidth()) {
                                        pair.forEach { (r, st) -> OkCell(r, st, odo, now, kmDay, Modifier.weight(1f), { doing = r.id }, { editing = r.id }) }
                                        if (pair.size == 1) Box(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    else -> item(key = "unset") {
                        Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(stringResource(R.string.maint_unset_hint), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    g.rows.forEach { (r, _) ->
                                        GlassChip(false, { editing = r.id }) {
                                            Text(stringResource(maintenanceName(r.id)) + "  ·  " + stringResource(R.string.maint_set), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(stringResource(R.string.maint_defaults_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
            }
        }
        editing?.let { id -> statuses.firstOrNull { it.item.id == id }?.let { s -> Overlay({ editing = null }) { EditBody(s, odo, vm) { editing = null } } } }
        doing?.let { id -> Overlay({ doing = null }) { DoneBody(id, odo, vm) { doing = null } } }
    }
}

/** The odometer, km a day, and a count per state. */
@Composable
private fun Summary(odo: Double, kmDay: Double?, groups: List<com.sharkaawy.carlauncher.shared.MaintPlan.Group>) {
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column {
                Text(stringResource(R.string.maint_odometer), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.maint_odo_value, odo.roundToInt()), fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            Column {
                Text(stringResource(R.string.maint_avg), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(kmDay?.let { stringResource(R.string.maint_avg_fmt, it.roundToInt()) } ?: "—", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEach { g ->
                    val c = stateColor(g.state)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.14f)).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(g.rows.size.toString(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c)
                        Text(stringResource(sectionName(g.state)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** "1,200 km / 15 days" without signs (the words around it say left or overdue). */
@Composable
private fun parts(st: com.sharkaawy.carlauncher.shared.MaintStanding) = listOfNotNull(
    st.kmLeft?.let { stringResource(R.string.maint_km_fmt, kotlin.math.abs(it)) },
    st.daysLeft?.let { stringResource(R.string.maint_days_fmt, kotlin.math.abs(it)) },
).joinToString(" · ")

@Composable
private fun UrgentCard(
    r: com.sharkaawy.carlauncher.shared.MaintRow, st: com.sharkaawy.carlauncher.shared.MaintStanding, odo: Double, now: Long, kmDay: Double?,
    vm: CarCore, onDone: () -> Unit, onEdit: () -> Unit,
) {
    val overdue = st.state == com.sharkaawy.carlauncher.shared.MaintState.OVERDUE
    val c = stateColor(st.state)
    val realOverdue = (st.kmLeft ?: 1) <= 0 || (st.daysLeft ?: 1) <= 0
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.width(5.dp).height(64.dp).clip(RoundedCornerShape(3.dp)).background(c))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(stringResource(maintenanceName(r.id)), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(if (realOverdue) R.string.maint_overdue else R.string.maint_left, parts(st)), fontSize = 16.sp, color = c)
                val extra = when {
                    realOverdue && r.snoozedUntilMs > now -> stringResource(R.string.maint_snoozed, dayText(r.snoozedUntilMs))
                    !realOverdue -> com.sharkaawy.carlauncher.shared.MaintPlan.etaDays(st, kmDay)?.let { stringResource(R.string.maint_eta, dayText(now + it * Maintenance.DAY_MS)) }
                    else -> null
                }
                extra?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                LinearProgressIndicator(
                    progress = { com.sharkaawy.carlauncher.shared.MaintPlan.progress(r, odo, now) ?: 0f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = c, trackColor = Color.White.copy(alpha = 0.15f),
                )
            }
            GlassChip(true, onDone) { Text(stringResource(R.string.maint_done_now), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) }
            if (overdue) GlassChip(false, { vm.updateMaintenance(r.id) { it.copy(snoozedUntilMs = System.currentTimeMillis() + com.sharkaawy.carlauncher.shared.MaintPlan.SNOOZE_DAYS * Maintenance.DAY_MS) } }) {
                Text(stringResource(R.string.maint_snooze), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
            GlassChip(false, onEdit) { Text(stringResource(R.string.maint_edit), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
        }
    }
}

@Composable
private fun OkCell(
    r: com.sharkaawy.carlauncher.shared.MaintRow, st: com.sharkaawy.carlauncher.shared.MaintStanding, odo: Double, now: Long, kmDay: Double?,
    modifier: Modifier, onDone: () -> Unit, onEdit: () -> Unit,
) {
    Row(modifier.clickable(onClick = onEdit).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(maintenanceName(r.id)), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            val eta = com.sharkaawy.carlauncher.shared.MaintPlan.etaDays(st, kmDay)
            Text(
                stringResource(R.string.maint_left, parts(st)) + (eta?.let { " · " + stringResource(R.string.maint_eta, dayText(now + it * Maintenance.DAY_MS)) } ?: ""),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
            LinearProgressIndicator(
                progress = { com.sharkaawy.carlauncher.shared.MaintPlan.progress(r, odo, now) ?: 0f },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)), color = Ok, trackColor = Color.White.copy(alpha = 0.15f),
            )
        }
        GlassChip(false, onDone) { Text("✓", fontSize = 20.sp, color = Ok, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) }
    }
}

/** A form over the page, drawn inside the app (not a dialog window) so the unit's hidden bars stay hidden. */
@Composable
private fun Overlay(onClose: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Glass(
            Modifier.width(600.dp).padding(16.dp).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {},
            RoundedCornerShape(26.dp),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.EditBody(s: MaintenanceStatus, odo: Double, vm: CarCore, onClose: () -> Unit) {
    Text(stringResource(maintenanceName(s.item.id)), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    EditPanel(s, odo, vm)
    GlassChip(false, onClose, Modifier.fillMaxWidth()) { Text(stringResource(R.string.maint_close), fontSize = 17.sp, modifier = Modifier.padding(vertical = 12.dp)) }
}

/** "Done": the reading (the app's own count unless changed) and the day (today, yesterday, a week ago). */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.DoneBody(id: String, odo: Double, vm: CarCore, onClose: () -> Unit) {
    var reading by remember { mutableStateOf(odo.roundToInt().toString()) }
    var daysAgo by remember { mutableStateOf(0) }
    Text(stringResource(maintenanceName(id)), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    OutlinedTextField(
        reading, { reading = it.filter(Char::isDigit).take(7) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.maint_done_odo)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Text(stringResource(R.string.maint_done_when), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(0 to R.string.maint_today, 1 to R.string.maint_yesterday, 7 to R.string.maint_week_ago).forEach { (d, label) ->
            GlassChip(daysAgo == d, { daysAgo = d }, Modifier.weight(1f)) {
                Text(stringResource(label), fontSize = 16.sp, color = if (daysAgo == d) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(vertical = 10.dp))
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassChip(true, {
            val km = reading.toDoubleOrNull() ?: odo
            val at = System.currentTimeMillis() - daysAgo * Maintenance.DAY_MS
            vm.updateMaintenance(id) { it.copy(lastKm = km, lastMs = at, snoozedUntilMs = 0L) }
            onClose()
        }, Modifier.weight(1f)) {
            Text(stringResource(R.string.maint_save), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(vertical = 12.dp))
        }
        GlassChip(false, onClose, Modifier.weight(0.6f)) { Text(stringResource(R.string.texts_cancel), fontSize = 18.sp, modifier = Modifier.padding(vertical = 12.dp)) }
    }
}

@Composable
private fun EditPanel(s: MaintenanceStatus, odo: Double, vm: CarCore) {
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

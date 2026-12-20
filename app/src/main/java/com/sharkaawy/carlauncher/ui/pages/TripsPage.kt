package com.sharkaawy.carlauncher.ui.pages

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.Trip
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.ui.components.StatTile
import androidx.compose.ui.draw.clip
import java.text.DateFormat
import java.util.Date

@Composable
fun TripsPage(vm: CarCore) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(R.string.trips_tab_trips, R.string.trips_tab_fuel, R.string.trips_tab_report, R.string.fuel_settings_title).forEachIndexed { i, label ->
                GlassChip(tab == i, { tab = i }) {
                    Text(
                        stringResource(label), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = if (tab == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                    )
                }
            }
        }
        Box(Modifier.weight(1f)) { when (tab) { 0 -> TripsTab(vm); 1 -> FuelTab(vm); 2 -> ReportTab(vm); else -> FuelSettingsTab(vm) } }
    }
}

@Composable
private fun TripsTab(vm: CarCore) {
    val saved by vm.trips.collectAsStateWithLifecycle()
    val live by vm.liveTrip.collectAsStateWithLifecycle()
    val tank by vm.tankLiters.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var openTrip by remember { mutableStateOf<Long?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Saves through the system file picker, so it works with a USB stick without any storage permission.
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) exportMessage = context.getString(if (vm.exportTrips(uri)) R.string.trips_export_done else R.string.trips_export_failed)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val n = vm.importTrips(uri)
            exportMessage = if (n < 0) context.getString(R.string.trips_import_failed) else context.getString(R.string.trips_import_done, n)
        }
    }

    val all = listOfNotNull(live) + saved.filter { it.id != live?.id }
    // The archived months (older than the previous month): their totals count in the figures above, and a tapped month opens its trips.
    val archived by androidx.compose.runtime.produceState<List<ArchivedMonth>>(emptyList(), saved.size) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            vm.archiveMonths().map { m -> vm.archiveTrips(m).let { l -> ArchivedMonth(m, l.size, l.sumOf { it.distanceKm.toDouble() }.toFloat(), l.sumOf { it.movingSeconds }) } }
        }
    }
    var openMonth by remember { mutableStateOf<String?>(null) }
    var monthTrips by remember { mutableStateOf<List<Trip>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(openMonth) {
        val m = openMonth
        monthTrips = if (m == null) emptyList() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.archiveTrips(m) }
    }
    // A tapped trip shows its route instead of the list.
    val shownTrip = (all + monthTrips).firstOrNull { it.id == openTrip }
    if (shownTrip != null) {
        val points by androidx.compose.runtime.produceState<List<com.sharkaawy.carlauncher.data.TrackPoint>?>(null, shownTrip.id) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.loadTrack(shownTrip.id) }
        }
        // Only a finished trip of the list that has an earlier one can be joined to it (one drive split in two).
        val canMerge = shownTrip.id != live?.id && saved.any { it.id == shownTrip.id } && saved.any { it.startMs < shownTrip.startMs && it.id != live?.id }
        TripRoute(shownTrip, points, onMerge = if (canMerge) ({ val prev = vm.mergeTripWithPrevious(shownTrip.id); if (prev != null) openTrip = prev }) else null) { openTrip = null }
        return
    }
    val totalKm = all.sumOf { it.distanceKm.toDouble() }.toFloat() + archived.sumOf { it.km.toDouble() }.toFloat()
    val totalSeconds = all.sumOf { it.movingSeconds } + archived.sumOf { it.seconds }
    val totalCount = all.size + archived.sumOf { it.count }

    // The totals and the buttons are the first things of the list, so they scroll away and the trips get the whole screen.
    val stats: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val tile = Modifier.weight(1f).fillMaxHeight()
            StatTile(stringResource(R.string.trips_count), totalCount.toString(), "", tile)
            StatTile(stringResource(R.string.trips_total_distance), "%.0f".format(totalKm), stringResource(R.string.unit_km), tile)
            StatTile(stringResource(R.string.trips_total_time), "%.1f".format(totalSeconds / 3600f), stringResource(R.string.unit_h), tile)
        }
    }
    val importAction = { runCatching { importLauncher.launch(arrayOf("*/*")) }.onFailure { exportMessage = context.getString(R.string.trips_import_failed) }; Unit }
    if (all.isEmpty() && archived.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            stats()
            Text(
                stringResource(R.string.trips_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 20.sp,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ImportChip(importAction)
                exportMessage?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { stats() }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassChip(false, {
                    if (confirmClear) { vm.clearTrips(); confirmClear = false } else confirmClear = true
                }) {
                    Text(
                        stringResource(if (confirmClear) R.string.trips_clear_confirm else R.string.trips_clear),
                        fontSize = 17.sp,
                        color = if (confirmClear) Danger else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                    )
                }
                GlassChip(false, { runCatching { exportLauncher.launch("trips.csv") }.onFailure { exportMessage = context.getString(R.string.trips_export_failed) } }) {
                    Text(
                        stringResource(R.string.trips_export), fontSize = 17.sp,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                    )
                }
                ImportChip(importAction)
                exportMessage?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        items(all, key = { it.id }) { TripCard(it, isLive = it.id == live?.id, tank = tank) { openTrip = it.id } }
        if (archived.isNotEmpty()) {
            item(key = "archive-title") {
                Column(Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.trips_archive), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.trips_archive_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            for (m in archived) {
                item(key = "am" + m.month) {
                    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), onClick = { openMonth = if (openMonth == m.month) null else m.month }) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(m.month, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(stringResource(R.string.trips_archive_line, m.count, m.km.toInt()), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (openMonth == m.month) "  ▲" else "  ▼", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (openMonth == m.month) items(monthTrips, key = { "at" + it.id }) { TripCard(it, isLive = false, tank = tank) { openTrip = it.id } }
            }
        }
    }
}

private data class ArchivedMonth(val month: String, val count: Int, val km: Float, val seconds: Int)

@Composable
private fun ImportChip(onClick: () -> Unit) {
    GlassChip(false, onClick) {
        Text(stringResource(R.string.trips_import), fontSize = 17.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp))
    }
}

@Composable
private fun TripCard(t: Trip, isLive: Boolean, tank: Int, onClick: () -> Unit) {
    val minutes = (t.durationMs / 60_000).toInt()
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1.8f)) {
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t.startMs)),
                    fontSize = 18.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.trip_duration_fmt, minutes / 60, minutes % 60) +
                        if (isLive) "  •  " + stringResource(R.string.trip_live) else "",
                    fontSize = 15.sp,
                    color = if (isLive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Metric(R.string.trip_distance, "%.1f".format(t.distanceKm) + " " + stringResource(R.string.unit_km), Modifier.weight(1f))
            Metric(R.string.trip_avg, "%.0f".format(t.avgSpeed), Modifier.weight(1f))
            Metric(R.string.trip_max, "%.0f".format(t.maxSpeed), Modifier.weight(1f))
            Metric(R.string.trip_max_coolant, t.maxCoolant?.let { "%.0f°".format(it) } ?: "--", Modifier.weight(1f))
            Metric(R.string.trip_consumption, t.avgConsumptionL100(tank)?.let { "≈%.1f".format(it) } ?: "--", Modifier.weight(1f))
        }
    }
}

@Composable
private fun Metric(label: Int, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(stringResource(label), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

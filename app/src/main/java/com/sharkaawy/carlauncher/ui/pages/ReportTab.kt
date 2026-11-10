package com.sharkaawy.carlauncher.ui.pages

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.MonthKey
import com.sharkaawy.carlauncher.data.MonthReport
import com.sharkaawy.carlauncher.data.percentChange
import com.sharkaawy.carlauncher.data.reportToText
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.ui.components.StatTile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One month of driving and fuel in tiles, each with its change from the month before, and an export of the same as text. */
@Composable
fun ReportTab(vm: CarCore) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    val fuel by vm.fuelEntries.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var year by rememberSaveable { mutableStateOf(MonthKey.of(System.currentTimeMillis()).year) }
    var month by rememberSaveable { mutableStateOf(MonthKey.of(System.currentTimeMillis()).month) }
    val key = MonthKey(year, month)
    val report = remember(trips, fuel, key) { com.sharkaawy.carlauncher.data.monthlyReport(trips, fuel, key) }
    val before = remember(trips, fuel, key) { com.sharkaawy.carlauncher.data.monthlyReport(trips, fuel, key.previous()) }
    var message by remember { mutableStateOf<String?>(null) }
    val arabic = Locale.getDefault().language == "ar"
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) message = context.getString(if (vm.exportText(uri, reportToText(report, before.takeUnless { it.isEmpty }, arabic))) R.string.trips_export_done else R.string.trips_export_failed)
    }
    fun go(k: MonthKey) { year = k.year; month = k.month }
    val label = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(Calendar.getInstance().apply { clear(); set(year, month - 1, 1) }.timeInMillis))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassChip(false, { go(key.previous()) }) { Text("‹", fontSize = 26.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)) }
            Text(label, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            GlassChip(false, { go(key.next()) }) { Text("›", fontSize = 26.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)) }
            GlassChip(false, { runCatching { export.launch("report-%04d-%02d.txt".format(year, month)) }.onFailure { message = context.getString(R.string.trips_export_failed) } }) {
                Text(stringResource(R.string.report_export), fontSize = 17.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            }
            message?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (report.isEmpty) {
            Text(stringResource(R.string.report_empty), fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            fun delta(now: Float?, was: Float?) = percentChange(was, now)?.let { context.getString(R.string.report_vs_before, (if (it > 0) "+" else "") + it) }
            fun f(v: Float?, d: Int) = if (v == null) "--" else String.format(Locale.US, "%.${d}f", v)
            val row = Modifier.fillMaxWidth().height(112.dp)
            val tile = Modifier.weight(1f).fillMaxHeight()
            Row(row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(stringResource(R.string.trips_count), report.trips.toString(), "", tile, sub = delta(report.trips.toFloat(), before.trips.toFloat().takeIf { before.trips > 0 }))
                StatTile(stringResource(R.string.trips_total_distance), f(report.km, 0), stringResource(R.string.unit_km), tile, sub = delta(report.km, before.km.takeIf { before.trips > 0 }))
                StatTile(stringResource(R.string.trips_total_time), f(report.movingHours, 1), stringResource(R.string.unit_h), tile, sub = delta(report.movingHours, before.movingHours.takeIf { before.trips > 0 }))
            }
            Row(row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(stringResource(R.string.report_avg_speed), f(report.avgSpeed, 0), "km/h", tile)
                StatTile(stringResource(R.string.report_top_speed), f(report.maxSpeed, 0), "km/h", tile)
                StatTile(stringResource(R.string.report_consumption), f(report.avgL100, 1), "L/100", tile, sub = delta(report.avgL100, before.avgL100))
            }
            Row(row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(stringResource(R.string.report_refills), report.refills.toString(), "", tile, sub = f(report.refillLiters, 0) + " L")
                StatTile(stringResource(R.string.report_spent), f(report.spend, 0), "", tile, sub = if (report.unpriced > 0) stringResource(R.string.report_unpriced, report.unpriced) else delta(report.spend, before.spend))
                StatTile(stringResource(R.string.report_cost_km), f(report.costPerKm, 3), "", tile)
            }
        }
    }
}

package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import com.sharkaawy.carlauncher.obd.DtcInfo
import com.sharkaawy.carlauncher.obd.ReadingGroup
import com.sharkaawy.carlauncher.obd.SCAN_STEP_CODES
import com.sharkaawy.carlauncher.obd.SCAN_STEP_FREEZE
import com.sharkaawy.carlauncher.obd.SCAN_STEP_INFO
import com.sharkaawy.carlauncher.obd.SCAN_STEP_LIVE
import com.sharkaawy.carlauncher.obd.SCAN_STEP_READINESS
import com.sharkaawy.carlauncher.obd.PidReading
import com.sharkaawy.carlauncher.obd.ScanData
import com.sharkaawy.carlauncher.obd.ScanAnalysis
import com.sharkaawy.carlauncher.obd.compareScans
import com.sharkaawy.carlauncher.data.SavedScan
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.text.DateFormat
import java.util.Date
import com.sharkaawy.carlauncher.obd.ScanState
import com.sharkaawy.carlauncher.obd.ObdStatus
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import java.util.Locale

private val TABS = listOf(
    R.string.scan_tab_summary, R.string.scan_tab_codes, R.string.scan_tab_ready, R.string.scan_tab_engine,
    R.string.scan_tab_fuel, R.string.scan_tab_emissions, R.string.scan_tab_car, R.string.scan_tab_history,
)

/** Every check the OBD adapter can do, sorted into tabs: codes, emissions tests, sensor groups and the car's identity. */
@Composable
fun FaultsPage(vm: CarCore) {
    val state by vm.scan.collectAsStateWithLifecycle()
    val obdStatus by vm.obdStatus.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val busy = state is ScanState.Busy
    val history by vm.scanHistory.collectAsStateWithLifecycle()
    // An old scan picked from the history; a new scan replaces it.
    var viewing by remember { mutableStateOf<SavedScan?>(null) }
    LaunchedEffect((state as? ScanState.Done)?.timeMs) { viewing = null }
    val shown: SavedScan? = viewing ?: (state as? ScanState.Done)?.let { SavedScan(it.timeMs, it.data) } ?: history.firstOrNull()
    val justCleared = viewing == null && (state as? ScanState.Done)?.justCleared == true

    Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The buttons and the tabs share one line (it scrolls sideways), so the list below gets the height.
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassChip(true, { if (!busy) { confirmClear = false; vm.runScan() } }) {
                Text(
                    stringResource(R.string.faults_read), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                )
            }
            GlassChip(false, {
                if (busy) return@GlassChip
                if (confirmClear) { confirmClear = false; vm.clearFaults() } else confirmClear = true
            }) {
                Text(
                    stringResource(if (confirmClear) R.string.faults_clear_confirm else R.string.faults_clear),
                    fontSize = 18.sp, color = if (confirmClear) Danger else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                )
            }
            if (state is ScanState.Busy) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                Text(stringResource(stepText((state as ScanState.Busy).step)), fontSize = 18.sp)
            }
            Box(Modifier.width(1.dp).height(28.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)))
            TABS.forEachIndexed { i, label ->
                GlassChip(tab == i, { tab = i }) {
                    Text(
                        stringResource(label), fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        color = if (tab == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }
        }
        if (obdStatus != ObdStatus.Connected) {
            Text(stringResource(R.string.faults_not_connected), color = Warn, fontSize = 16.sp)
        }

        (state as? ScanState.Failed)?.let { Text(it.message, color = Danger, fontSize = 16.sp) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                tab == 7 -> HistoryTab(vm, history, shown?.id) { viewing = it; tab = 0 }
                shown == null -> if (!busy) Text(stringResource(R.string.faults_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
                else -> {
                    val d = shown.data
                    when (tab) {
                        0 -> SummaryTab(vm, shown, history.firstOrNull { it.id < shown.id }, old = viewing != null)
                        1 -> CodesTab(d, justCleared)
                        2 -> ReadinessTab(d)
                        3 -> ReadingsTab(d, ReadingGroup.ENGINE)
                        4 -> ReadingsTab(d, ReadingGroup.FUEL_AIR)
                        5 -> ReadingsTab(d, ReadingGroup.EMISSIONS)
                        else -> CarInfoTab(d)
                    }
                }
            }
        }

    }
}

private fun stepText(step: Int) = when (step) {
    SCAN_STEP_CODES -> R.string.scan_step_codes
    SCAN_STEP_READINESS -> R.string.scan_step_ready
    SCAN_STEP_FREEZE -> R.string.scan_step_freeze
    SCAN_STEP_LIVE -> R.string.scan_step_live
    SCAN_STEP_INFO -> R.string.scan_step_info
    else -> R.string.faults_reading
}

private fun isArabic() = Locale.getDefault().language == "ar"

@Composable
private fun CodesTab(d: ScanData, justCleared: Boolean) {
    val arabic = isArabic()
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                d.mil?.let { mil ->
                    Text(
                        stringResource(if (mil.on) R.string.faults_mil_on else R.string.faults_mil_off) +
                            "  •  " + stringResource(R.string.faults_count, d.stored.size),
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (mil.on) Danger else MaterialTheme.colorScheme.primary,
                    )
                }
                if (justCleared) Text(stringResource(R.string.faults_cleared), color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
            }
        }
        codeSection(R.string.scan_stored, d.stored, arabic)
        codeSection(R.string.scan_pending, d.pending, arabic)
        codeSection(R.string.scan_permanent, d.permanent, arabic)
        if (d.freezeCode != null) {
            item { SectionTitle(stringResource(R.string.scan_freeze, d.freezeCode)) }
            readingRows(d.freeze, arabic)
        }
        item { Disclaimer() }
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))

private fun LazyListScope.codeSection(title: Int, codes: List<String>, arabic: Boolean) {
    item { SectionTitle(stringResource(title)) }
    if (codes.isEmpty()) {
        item { Text(stringResource(R.string.scan_none_here), fontSize = 18.sp) }
        return
    }
    items(codes, key = { title.toString() + it }) { code ->
        Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(code, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(
                    DtcInfo.describe(code, arabic)
                        ?: stringResource(if (DtcInfo.isManufacturerSpecific(code)) R.string.faults_maker_code else R.string.faults_unknown_code),
                    fontSize = 18.sp, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Readings as name / value cards, two to a row. */
private fun LazyListScope.readingRows(readings: List<PidReading>, arabic: Boolean) {
    items(readings.chunked(2), key = { it.first().spec.pid.toString() + "-" + it.first().spec.group }) { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (r in pair) ReadingCard(r.spec.name(arabic), r.text(arabic), Modifier.weight(1f))
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ReadingCard(name: String, value: String, modifier: Modifier) {
    Glass(modifier, RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(name, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        }
    }
}

@Composable
private fun ReadingsTab(d: ScanData, group: ReadingGroup) {
    val arabic = isArabic()
    val list = d.readings.filter { it.spec.group == group }
    if (list.isEmpty()) {
        Text(stringResource(R.string.scan_no_readings), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 18.sp)
        return
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) { readingRows(list, arabic) }
}

@Composable
private fun ReadinessTab(d: ScanData) {
    val arabic = isArabic()
    val monitors = d.readiness?.monitors.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.scan_ready_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp) }
        if (monitors.isEmpty()) item { Text(stringResource(R.string.scan_unknown), fontSize = 18.sp) }
        items(monitors, key = { it.en }) { m ->
            Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(m.name(arabic), fontSize = 20.sp, modifier = Modifier.weight(1f))
                    Text(
                        stringResource(if (m.ready) R.string.scan_ready_yes else R.string.scan_ready_no),
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (m.ready) MaterialTheme.colorScheme.primary else Warn,
                    )
                }
            }
        }
        item { Disclaimer() }
    }
}

/** The reminder that a code is a clue and that clearing codes resets the car's readiness tests: at the end of the lists it matters for. */
@Composable
private fun Disclaimer() =
    Text(stringResource(R.string.faults_disclaimer), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))

@Composable
private fun CarInfoTab(d: ScanData) {
    val arabic = isArabic()
    val unknown = stringResource(R.string.scan_unknown)
    val rows = listOf(
        stringResource(R.string.scan_vin) to (d.vin ?: unknown),
        stringResource(R.string.scan_ecu) to (d.ecuName ?: unknown),
        stringResource(R.string.scan_calibration) to (d.calibration ?: unknown),
        stringResource(R.string.scan_protocol) to (d.protocol ?: unknown),
        stringResource(R.string.scan_adapter) to (d.adapter ?: unknown),
        stringResource(R.string.scan_adapter_volts) to (d.adapterVolts ?: unknown),
        stringResource(R.string.scan_supported) to d.supported.size.toString(),
    )
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(rows.chunked(2), key = { it.first().first }) { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((name, value) in pair) ReadingCard(name, value, Modifier.weight(1f))
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        readingRows(d.readings.filter { it.spec.group == ReadingGroup.VEHICLE }, arabic)
    }
}

private fun dateText(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

@Composable
private fun SummaryTab(vm: CarCore, scan: SavedScan, previous: SavedScan?, old: Boolean) {
    val arabic = isArabic()
    val context = androidx.compose.ui.platform.LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) message = context.getString(if (vm.exportScan(uri, scan)) R.string.trips_export_done else R.string.trips_export_failed)
    }
    val findings = ScanAnalysis.findings(scan.data)
    val diff = previous?.let { compareScans(it.data, scan.data) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (old) R.string.scan_old_from else R.string.scan_from, dateText(scan.id)),
                    fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GlassChip(false, { runCatching { export.launch("car-scan-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(scan.id)) + ".txt") }.onFailure { message = context.getString(R.string.trips_export_failed) } }) {
                    Text(stringResource(R.string.scan_export), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                }
                message?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        item { SectionTitle(stringResource(R.string.scan_findings)) }
        items(findings, key = { it.en }) { f ->
            Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Text(
                        when (f.level) { 2 -> "●"; 1 -> "●"; else -> "○" }, fontSize = 20.sp,
                        color = when (f.level) { 2 -> Danger; 1 -> Warn; else -> MaterialTheme.colorScheme.primary },
                    )
                    Text(f.text(arabic), fontSize = 18.sp, modifier = Modifier.weight(1f))
                }
            }
        }
        if (previous != null && diff != null) {
            item { SectionTitle(stringResource(R.string.scan_vs_previous, dateText(previous.id))) }
            if (diff.isEmpty) item { Text(stringResource(R.string.scan_no_change), fontSize = 18.sp) }
            if (diff.newCodes.isNotEmpty()) item { Text(stringResource(R.string.scan_codes_new, diff.newCodes.joinToString()), fontSize = 18.sp, color = Danger) }
            if (diff.goneCodes.isNotEmpty()) item { Text(stringResource(R.string.scan_codes_gone, diff.goneCodes.joinToString()), fontSize = 18.sp, color = MaterialTheme.colorScheme.primary) }
            for ((m, ready) in diff.readiness) item(key = "r" + m.en) {
                Text(m.name(arabic) + ": " + stringResource(if (ready) R.string.scan_ready_yes else R.string.scan_ready_no), fontSize = 18.sp)
            }
            for (c in diff.changes) item(key = "c" + c.after.spec.pid) {
                Text(c.after.spec.name(arabic) + ": " + c.before.text(arabic) + "  →  " + c.after.text(arabic), fontSize = 18.sp)
            }
        }
    }
}

@Composable
private fun HistoryTab(vm: CarCore, history: List<SavedScan>, shownId: Long?, onOpen: (SavedScan) -> Unit) {
    if (history.isEmpty()) {
        Text(stringResource(R.string.scan_history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 18.sp)
        return
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(history, key = { it.id }) { s ->
            Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), onClick = { onOpen(s) }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(dateText(s.id), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (s.id == shownId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(
                            stringResource(R.string.scan_history_line, s.data.stored.size, s.data.pending.size, s.data.readings.size),
                            fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (s.data.mil?.on == true) Text(stringResource(R.string.faults_mil_on), fontSize = 16.sp, color = Danger)
                    GlassChip(false, { vm.deleteScan(s.id) }) {
                        Text(stringResource(R.string.scan_delete), fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}

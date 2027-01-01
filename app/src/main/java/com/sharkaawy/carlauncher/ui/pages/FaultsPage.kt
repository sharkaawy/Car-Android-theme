package com.sharkaawy.carlauncher.ui.pages

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.SavedScan
import com.sharkaawy.carlauncher.obd.CodeAdvice
import com.sharkaawy.carlauncher.obd.DtcInfo
import com.sharkaawy.carlauncher.obd.ObdStatus
import com.sharkaawy.carlauncher.obd.PidReading
import com.sharkaawy.carlauncher.obd.ReadingGroup
import com.sharkaawy.carlauncher.obd.SCAN_STEP_CODES
import com.sharkaawy.carlauncher.obd.SCAN_STEP_FREEZE
import com.sharkaawy.carlauncher.obd.SCAN_STEP_INFO
import com.sharkaawy.carlauncher.obd.SCAN_STEP_LIVE
import com.sharkaawy.carlauncher.obd.SCAN_STEP_READINESS
import com.sharkaawy.carlauncher.obd.ScanAnalysis
import com.sharkaawy.carlauncher.obd.ScanData
import com.sharkaawy.carlauncher.obd.ScanState
import com.sharkaawy.carlauncher.obd.compareScans
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val Good = Color(0xFF69F0AE)
private val Info = Color(0xFF82B1FF)
private val Grey = Color(0xFF9E9E9E)

/** The colour of a level: -1 unknown, 0 fine, 1 look at it, 2 act on it, 3 stop. */
private fun tone(level: Int) = when (level) { -1 -> Grey; 0 -> Good; 1 -> Warn; else -> Danger }

// What the page shows: the result, or one of the detail views behind it.
private const val VIEW_RESULT = 0
private const val VIEW_SENSORS = 1
private const val VIEW_TESTS = 2
private const val VIEW_CAR = 3
private const val VIEW_HISTORY = 4
private const val VIEW_GEARBOX = 5
private const val VIEW_LIVE = 6

/**
 * The car check: one button runs the full scan; the result comes first (a verdict with what to do), then the six parts of
 * the car at a glance, then each fault in plain words with how serious it is. The raw sensor values, the emissions tests
 * and the car's identity stay one tap away, for the mechanic.
 */
@Composable
fun FaultsPage(vm: CarCore) {
    val state by vm.scan.collectAsStateWithLifecycle()
    val obdStatus by vm.obdStatus.collectAsStateWithLifecycle()
    val history by vm.scanHistory.collectAsStateWithLifecycle()
    var view by rememberSaveable { mutableIntStateOf(VIEW_RESULT) }
    val liveAllowed by vm.liveAllowed.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshToolsIfStale() }
    // the owner switched the live readings off for this licence while the page was open
    val recAllowed by vm.recAllowed.collectAsStateWithLifecycle()
    LaunchedEffect(liveAllowed, recAllowed) { if ((!liveAllowed && view == VIEW_LIVE) || (!recAllowed && view == VIEW_GEARBOX)) view = VIEW_RESULT }
    var askClear by remember { mutableStateOf(false) }
    val busy = state is ScanState.Busy
    // An old scan picked from the history; a new scan replaces it.
    var viewing by remember { mutableStateOf<SavedScan?>(null) }
    LaunchedEffect((state as? ScanState.Done)?.timeMs) { viewing = null; view = VIEW_RESULT }
    val shown: SavedScan? = viewing ?: (state as? ScanState.Done)?.let { SavedScan(it.timeMs, it.data) } ?: history.firstOrNull()
    val justCleared = viewing == null && (state as? ScanState.Done)?.justCleared == true
    val arabic = Locale.getDefault().language == "ar"

    if (askClear) AlertDialog(
        onDismissRequest = { askClear = false },
        title = { Text(stringResource(R.string.faults_clear_title)) },
        text = { Text(stringResource(R.string.faults_disclaimer), fontSize = 17.sp) },
        confirmButton = { TextButton({ askClear = false; vm.clearFaults() }) { Text(stringResource(R.string.faults_clear_do), color = Danger, fontSize = 17.sp) } },
        dismissButton = { TextButton({ askClear = false }) { Text(stringResource(R.string.faults_cancel), fontSize = 17.sp) } },
    )

    Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.faults_title), fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                shown?.let { s ->
                    val engine = when (ScanAnalysis.running(s.data)) { true -> " · " + stringResource(R.string.faults_engine_on); false -> " · " + stringResource(R.string.faults_engine_off); null -> "" }
                    Text(
                        stringResource(if (viewing != null) R.string.scan_old_from else R.string.faults_last, dateText(s.id)) + engine,
                        fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
            }
            if (viewing != null) TopChip(stringResource(R.string.faults_back_latest), false) { viewing = null }
            if (liveAllowed) TopChip(stringResource(R.string.live_title), view == VIEW_LIVE) { view = if (view == VIEW_LIVE) VIEW_RESULT else VIEW_LIVE }
            if (recAllowed) TopChip(stringResource(R.string.gearbox_title), view == VIEW_GEARBOX) { view = if (view == VIEW_GEARBOX) VIEW_RESULT else VIEW_GEARBOX }
            TopChip(stringResource(R.string.scan_tab_history), view == VIEW_HISTORY) { view = if (view == VIEW_HISTORY) VIEW_RESULT else VIEW_HISTORY }
            TopChip(stringResource(R.string.faults_clear), false) { if (!busy) askClear = true }
            GlassChip(true, { if (!busy) vm.runScan() }) {
                Text(
                    stringResource(R.string.faults_read), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                )
            }
        }
        if (obdStatus != ObdStatus.Connected && !busy) Text(stringResource(R.string.faults_not_connected), color = Warn, fontSize = 16.sp)
        (state as? ScanState.Failed)?.let { Text(it.message, color = Danger, fontSize = 16.sp) }
        if (justCleared && view == VIEW_RESULT) Text(stringResource(R.string.faults_cleared), color = Good, fontSize = 16.sp)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val s = state
            when {
                s is ScanState.Busy -> ScanProgress(s.step)
                view == VIEW_GEARBOX -> DetailFrame({ view = VIEW_RESULT }) { GearboxView(vm) }
                view == VIEW_LIVE -> DetailFrame({ view = VIEW_RESULT }) { LiveView(vm, arabic) }
                view == VIEW_HISTORY -> HistoryView(vm, history, shown?.id) { viewing = it; view = VIEW_RESULT }
                shown == null -> Text(stringResource(R.string.faults_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 18.sp)
                view == VIEW_SENSORS -> DetailFrame({ view = VIEW_RESULT }) { SensorsView(shown.data, arabic) }
                view == VIEW_TESTS -> DetailFrame({ view = VIEW_RESULT }) { TestsView(shown.data, arabic) }
                view == VIEW_CAR -> DetailFrame({ view = VIEW_RESULT }) { CarView(shown.data, arabic) }
                else -> ResultView(vm, shown, history.firstOrNull { it.id < shown.id }, arabic) { view = it }
            }
        }
    }
}

@Composable
private fun TopChip(text: String, on: Boolean, onClick: () -> Unit) {
    GlassChip(on, onClick) {
        Text(
            text, fontSize = 17.sp, maxLines = 1,
            color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
        )
    }
}

private fun dateText(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

/** While the scan runs: a bar and the steps, each ticked when done, so it is clear the unit is working and what is left. */
@Composable
private fun ScanProgress(step: Int) {
    val steps = listOf(SCAN_STEP_CODES, SCAN_STEP_READINESS, SCAN_STEP_FREEZE, SCAN_STEP_LIVE, SCAN_STEP_INFO)
    val names = LocalContext.current.resources.getStringArray(R.array.faults_steps)
    val at = steps.indexOf(step).coerceAtLeast(0)
    Glass(Modifier.fillMaxWidth(0.62f), RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                Text(stringResource(R.string.faults_scanning), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Text(stringResource(R.string.faults_progress_hint), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator({ (at + 0.5f) / steps.size }, Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)))
            steps.forEachIndexed { i, _ ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Dot(if (i < at) 0 else if (i == at) 1 else -1, if (i < at) "✓" else "${i + 1}")
                    Text(
                        names.getOrElse(i) { "" }, fontSize = 18.sp,
                        fontWeight = if (i == at) FontWeight.Bold else FontWeight.Normal,
                        color = if (i > at) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** A small rounded square with a mark in the colour of [level]. */
@Composable
private fun Dot(level: Int, mark: String) {
    val c = tone(level)
    Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(c.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
        Text(mark, color = c, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ResultView(vm: CarCore, scan: SavedScan, previous: SavedScan?, arabic: Boolean, open: (Int) -> Unit) {
    val d = scan.data
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) message = context.getString(if (vm.exportScan(uri, scan)) R.string.trips_export_done else R.string.trips_export_failed)
    }
    val verdict = remember(d) { ScanAnalysis.verdict(d) }
    val systems = remember(d) { ScanAnalysis.systems(d) }
    val codes = remember(d) { ScanAnalysis.codes(d) }
    val notes = remember(d) { ScanAnalysis.findings(d).filter { it.level > 0 || codes.isEmpty() } }
    val diff = remember(d, previous) { previous?.let { compareScans(it.data, d) } }
    val sysNames = context.resources.getStringArray(R.array.faults_systems)

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1.05f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The verdict.
            val vt = tone(verdict.level)
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(vt.copy(alpha = 0.14f))
                    .border(1.5.dp, vt.copy(alpha = 0.6f), RoundedCornerShape(22.dp)).padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(70.dp).clip(CircleShape).border(7.dp, vt, CircleShape), contentAlignment = Alignment.Center) {
                        Text(if (verdict.level == 0) "✓" else "!", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = vt)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(verdict.title(arabic), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = vt)
                        Text(verdict.body(arabic), fontSize = 17.sp)
                    }
                }
            }
            // The six parts of the car.
            systems.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { sys ->
                        Glass(Modifier.weight(1f), RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Dot(sys.level, when (sys.level) { 0 -> "✓"; -1 -> "?"; else -> "!" })
                                    Text(sysNames.getOrElse(sys.id) { "" }, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                Text(sys.text(arabic), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                            }
                        }
                    }
                }
            }
            // Against the scan before.
            if (previous != null && diff != null) {
                val parts = buildList {
                    if (diff.newCodes.isNotEmpty()) add(stringResource(R.string.scan_codes_new, diff.newCodes.joinToString()))
                    if (diff.goneCodes.isNotEmpty()) add(stringResource(R.string.scan_codes_gone, diff.goneCodes.joinToString()))
                    diff.changes.take(2).forEach { c -> add(c.after.spec.name(arabic) + ": " + c.before.text(arabic) + " → " + c.after.text(arabic)) }
                }
                Text(
                    stringResource(R.string.scan_vs_previous, dateText(previous.id)) + ": " + if (parts.isEmpty()) stringResource(R.string.scan_no_change) else parts.joinToString(" · "),
                    fontSize = 15.sp, color = if (diff.newCodes.isNotEmpty()) Danger else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // The details, for the mechanic.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TopChip(stringResource(R.string.faults_sensors) + " ›", false) { open(VIEW_SENSORS) }
                TopChip(stringResource(R.string.scan_tab_ready) + " ›", false) { open(VIEW_TESTS) }
                TopChip(stringResource(R.string.scan_tab_car) + " ›", false) { open(VIEW_CAR) }
                TopChip(stringResource(R.string.scan_export), false) {
                    runCatching { export.launch("car-scan-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(scan.id)) + ".txt") }
                        .onFailure { message = context.getString(R.string.trips_export_failed) }
                }
            }
            message?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        // The faults, then anything else the scan noticed.
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text(stringResource(R.string.faults_codes_n, codes.size), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
            if (codes.isEmpty()) item {
                Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Dot(0, "✓"); Text(stringResource(R.string.faults_no_codes), fontSize = 17.sp)
                    }
                }
            }
            items(codes, key = { it.first.code }) { (a, kind) -> CodeCard(a, kind, arabic) }
            if (notes.isNotEmpty()) item { Text(stringResource(R.string.faults_notes), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
            items(notes, key = { "n" + it.en }) { f ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    Dot(if (f.level == 0) 0 else f.level, if (f.level == 0) "i" else "!")
                    Text(f.text(arabic), fontSize = 16.sp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** One fault: the code and its meaning, how serious it is, whether it is confirmed, its usual causes and whether the car can be driven. */
@Composable
private fun CodeCard(a: CodeAdvice, kind: Int, arabic: Boolean) {
    val res = LocalContext.current.resources
    val sevTone = when (a.severity) { 0 -> Info; 1 -> Warn; else -> Danger }
    val meaning = DtcInfo.describe(a.code, arabic)
        ?: stringResource(if (DtcInfo.isManufacturerSpecific(a.code)) R.string.faults_maker_code else R.string.faults_unknown_code)
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(sevTone))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(a.code, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = sevTone)
                    Spacer(Modifier.weight(1f))
                    Tag(res.getStringArray(R.array.faults_severity).getOrElse(a.severity) { "" }, sevTone)
                    Tag(res.getStringArray(R.array.faults_kind).getOrElse(kind) { "" }, MaterialTheme.colorScheme.onSurface)
                }
                Text(meaning, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                a.causes(arabic)?.let { Text(stringResource(R.string.faults_causes) + " " + it, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(if (a.severity == 0 || kind == 1) 0 else if (a.severity == 1) 1 else 2, if (a.severity == 0) "✓" else "!")
                    Text(a.drive(arabic, kind == 1), fontSize = 15.sp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Tag(text: String, c: Color) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(c.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c)
    }
}

/** A detail view with the way back to the result above it. */
@Composable
private fun DetailFrame(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TopChip(stringResource(R.string.faults_back), false, onBack)
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))

/** Readings as name / value cards, three to a row. */
private fun LazyListScope.readingRows(readings: List<PidReading>, arabic: Boolean, prefix: String) {
    items(readings.chunked(3), key = { prefix + it.first().spec.pid }) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (r in row) ReadingCard(r.spec.name(arabic), r.text(arabic), Modifier.weight(1f))
            repeat(3 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ReadingCard(name: String, value: String, modifier: Modifier) {
    Glass(modifier, RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(name, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        }
    }
}

/** Every sensor value, by group, with the freeze frame first when there is one. */
@Composable
private fun SensorsView(d: ScanData, arabic: Boolean) {
    val groups = listOf(R.string.scan_tab_engine to ReadingGroup.ENGINE, R.string.scan_tab_fuel to ReadingGroup.FUEL_AIR, R.string.scan_tab_emissions to ReadingGroup.EMISSIONS)
    val titles = groups.map { stringResource(it.first) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (d.freezeCode != null) {
            item { SectionTitle(stringResource(R.string.scan_freeze, d.freezeCode)) }
            readingRows(d.freeze, arabic, "f")
        }
        groups.forEachIndexed { i, (_, g) ->
            val list = d.readings.filter { it.spec.group == g }
            if (list.isNotEmpty()) {
                item { SectionTitle(titles[i]) }
                readingRows(list, arabic, "g$i")
            }
        }
        if (d.readings.none { it.spec.group != ReadingGroup.VEHICLE }) item { Text(stringResource(R.string.scan_no_readings), fontSize = 18.sp) }
    }
}

@Composable
private fun TestsView(d: ScanData, arabic: Boolean) {
    val monitors = d.readiness?.monitors.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.scan_ready_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp) }
        if (monitors.isEmpty()) item { Text(stringResource(R.string.scan_unknown), fontSize = 18.sp) }
        items(monitors.chunked(2), key = { it.first().en }) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { m ->
                    Glass(Modifier.weight(1f), RoundedCornerShape(18.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Dot(if (m.ready) 0 else 1, if (m.ready) "✓" else "…")
                            Text(m.name(arabic), fontSize = 17.sp, modifier = Modifier.weight(1f))
                            Text(stringResource(if (m.ready) R.string.scan_ready_yes else R.string.scan_ready_no), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (m.ready) Good else Warn)
                        }
                    }
                }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CarView(d: ScanData, arabic: Boolean) {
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
        items(rows.chunked(3), key = { it.first().first }) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((name, value) in row) ReadingCard(name, value, Modifier.weight(1f))
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        readingRows(d.readings.filter { it.spec.group == ReadingGroup.VEHICLE }, arabic, "v")
    }
}

@Composable
private fun HistoryView(vm: CarCore, history: List<SavedScan>, shownId: Long?, onOpen: (SavedScan) -> Unit) {
    if (history.isEmpty()) {
        Text(stringResource(R.string.scan_history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 18.sp)
        return
    }
    val arabic = Locale.getDefault().language == "ar"
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(history, key = { it.id }) { s ->
            val v = remember(s.id) { ScanAnalysis.verdict(s.data) }
            Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), onClick = { onOpen(s) }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Dot(v.level, if (v.level == 0) "✓" else "!")
                    Column(Modifier.weight(1f)) {
                        Text(dateText(s.id), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (s.id == shownId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(
                            v.title(arabic) + "  ·  " + stringResource(R.string.scan_history_line, s.data.stored.size, s.data.pending.size, s.data.readings.size),
                            fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    GlassChip(false, { vm.deleteScan(s.id) }) {
                        Text(stringResource(R.string.scan_delete), fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}


/** The gearbox: the gear worked out now, and the raw answers of the gearbox computer, for finding where its readings sit. */
@Composable
private fun LiveView(vm: CarCore, arabic: Boolean) {
    // read only while this page is on screen: it keeps the adapter busy
    androidx.compose.runtime.DisposableEffect(Unit) { vm.setLive(true); onDispose { vm.setLive(false) } }
    val st by vm.live.collectAsStateWithLifecycle()
    val obdStatus by vm.obdStatus.collectAsStateWithLifecycle()
    val groups = listOf(R.string.scan_tab_engine to ReadingGroup.ENGINE, R.string.scan_tab_fuel to ReadingGroup.FUEL_AIR, R.string.scan_tab_emissions to ReadingGroup.EMISSIONS, R.string.live_car to ReadingGroup.VEHICLE)
    val titles = groups.map { stringResource(it.first) }
    val gbTitle = stringResource(R.string.gearbox_title)
    val gbNames = listOf(R.string.tile_gearbox, R.string.gearbox_gear_now, R.string.live_gb_lock, R.string.live_gb_engine, R.string.live_gb_turbine, R.string.live_gb_output, R.string.live_gb_slip).map { stringResource(it) }
    val yes = stringResource(R.string.gearbox_locked); val no = stringResource(R.string.live_gb_open)
    val hint = when {
        obdStatus != ObdStatus.Connected -> stringResource(R.string.live_no_obd)
        st.starting && st.readings.isEmpty() -> stringResource(R.string.live_starting)
        st.failed -> stringResource(R.string.live_failed)
        else -> stringResource(R.string.live_hint, st.readings.size + (st.gearbox?.let { g -> 3 + listOfNotNull(g.engineRpm, g.turbineRpm, g.outputRpm).size + (if (g.engineRpm != null && g.turbineRpm != null) 1 else 0) } ?: 0) + (if (st.oilC != null) 1 else 0), String.format(java.util.Locale.US, "%.1f", st.roundMs / 1000.0))
    }
    LiveBoard(st, hint, arabic, titles, gbTitle, gbNames, yes, no, groups.map { it.second })
}

/** One reading on the live page: the name, the figure and its unit apart (so the figure can be large). */
internal data class LiveCell(val name: String, val value: String, val unit: String = "") {
    /** Long names or values take two cells, short ones one, so every card fits what it shows. */
    val span get() = if (name.length > 18 || value.length + unit.length > 11) 2 else 1
}

/** "1076 rpm" -> ("1076", "rpm"); words (a status) stay whole. */
internal fun splitUnit(text: String): Pair<String, String> {
    val m = Regex("""^([-+]?[0-9][0-9.,]*)\s*(.*)$""").find(text.trim()) ?: return text.trim() to ""
    return m.groupValues[1] to m.groupValues[2]
}

/** The readings most looked at while driving, shown large at the top; they are left out of their groups below. */
private val KEY_PIDS = listOf(0x0C, 0x0D, 0x05, 0x42, 0x04)

/**
 * The live readings: the main figures large at the top, then each group as a grid of compact cards
 * (a card takes one or two cells after what it shows), so the page holds far more without crowding.
 */
@Composable
internal fun LiveBoard(
    st: CarCore.LiveState, hint: String, arabic: Boolean, titles: List<String>, gbTitle: String, gbNames: List<String>,
    yes: String, no: String, groups: List<ReadingGroup>,
) {
    val f = { v: Float -> String.format(java.util.Locale.US, "%.0f", v) }
    fun cell(r: PidReading) = splitUnit(r.text(arabic)).let { (v, u) -> LiveCell(r.spec.name(arabic), v, u) }
    val byPid = st.readings.associateBy { it.spec.pid }
    val oil = st.oilC ?: byPid[0x5C]?.value?.toFloat()
    // short names: the top row holds them all side by side
    fun keyCell(pid: Int, name: String) = byPid[pid]?.let { r -> splitUnit(r.text(arabic)).let { (v, u) -> LiveCell(name, v, u) } }
    val key = buildList {
        keyCell(0x0C, stringResource(R.string.live_k_rpm))?.let { add(it) }
        keyCell(0x0D, stringResource(R.string.live_k_speed))?.let { add(it) }
        keyCell(0x05, stringResource(R.string.tile_coolant))?.let { add(it) }
        oil?.let { add(LiveCell(stringResource(R.string.tile_oil), f(it), "°C")) }
        st.gearbox?.let { g ->
            add(LiveCell(gbNames[0], f(g.fluidC), "°C"))
            add(LiveCell(stringResource(R.string.live_k_gear), g.gear?.let { "D$it" } ?: "—"))
        }
        keyCell(0x42, stringResource(R.string.tile_battery))?.let { add(it) }
        keyCell(0x04, stringResource(R.string.tile_load))?.let { add(it) }
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(hint, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (key.isNotEmpty()) item(key = "key") {
            // the main figures share one row
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { for (c in key) LiveCard(c, true, Modifier.weight(1f)) }
        }
        st.gearbox?.let { g ->
            item(key = "gbt") { SectionTitle(gbTitle) }
            item(key = "gb") {
                CellGrid(listOfNotNull(
                    LiveCell(gbNames[2], if (g.lockedUp) yes else no),
                    g.engineRpm?.let { LiveCell(gbNames[3], f(it), "rpm") }, g.turbineRpm?.let { LiveCell(gbNames[4], f(it), "rpm") },
                    g.outputRpm?.let { LiveCell(gbNames[5], f(it), "rpm") },
                    if (g.engineRpm != null && g.turbineRpm != null) LiveCell(gbNames[6], f(g.engineRpm - g.turbineRpm), "rpm") else null,
                ))
            }
        }
        groups.forEachIndexed { i, g ->
            val list = st.readings.filter { it.spec.group == g && it.spec.pid !in KEY_PIDS && !(it.spec.pid == 0x5C && oil != null) }
            if (list.isNotEmpty()) {
                item(key = "t$i") { SectionTitle(titles[i]) }
                item(key = "g$i") { CellGrid(list.map { cell(it) }) }
            }
        }
    }
}

/** Cards on an even grid: as many columns as fit [minCell] dp, each card one or two cells wide. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CellGrid(cells: List<LiveCell>, minCell: Int = 150, big: Boolean = false) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 10.dp
        val cols = (maxWidth / minCell.dp).toInt().coerceIn(2, 8)
        val w = (maxWidth - gap * (cols - 1)) / cols
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            for (c in cells) {
                val n = if (big) 1 else c.span.coerceAtMost(cols)
                LiveCard(c, big, Modifier.width(w * n + gap * (n - 1)))
            }
        }
    }
}

@Composable
private fun LiveCard(c: LiveCell, big: Boolean, modifier: Modifier) {
    Glass(modifier, RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = if (big) 12.dp else 14.dp, vertical = if (big) 10.dp else 8.dp)) {
            Text(c.name, fontSize = if (big) 14.sp else 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("\u200E" + c.value, fontSize = if (big) 30.sp else 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, lineHeight = if (big) 36.sp else 28.sp)
                if (c.unit.isNotEmpty()) Text("\u200E" + c.unit, fontSize = if (big) 14.sp else 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    modifier = Modifier.padding(bottom = if (big) 5.dp else 3.dp))
            }
        }
    }
}

@Composable
private fun GearboxView(vm: CarCore) {
    val gear by vm.gear.collectAsStateWithLifecycle()
    val busy by vm.gearboxBusy.collectAsStateWithLifecycle()
    val progress by vm.gearboxProgress.collectAsStateWithLifecycle()
    val obdStatus by vm.obdStatus.collectAsStateWithLifecycle()
    val live by vm.obd.collectAsStateWithLifecycle()
    val count by vm.gearCount.collectAsStateWithLifecycle()
    val allowed by vm.recAllowed.collectAsStateWithLifecycle()
    val recOn by vm.gearboxRecOn.collectAsStateWithLifecycle()
    val recCount by vm.gearboxRecCount.collectAsStateWithLifecycle()
    val findings by vm.gearboxFindings.collectAsStateWithLifecycle()
    val logs by vm.obdLogs.collectAsStateWithLifecycle()
    var note by remember { mutableStateOf<Boolean?>(null) }
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GearboxStatus(gear, live.gearboxC, live.lockedUp, count) { vm.setGearCount(it) }
        // the probe and the drive recording are a tool the owner switches on (for everyone or per licence)
        if (allowed) {
            GearboxTools(busy, progress, obdStatus == ObdStatus.Connected, recOn, recCount, findings,
                onRead = { vm.probeGearbox() }, onRecord = { vm.recordGearbox(!recOn); note = null })
            SavedLogsTable(logs,
                onView = { n -> vm.readLog(n)?.let { viewing = n to it } },
                onSend = { n -> note = vm.sendLogToPhone(n) },
                onDelete = { n -> vm.deleteLog(n) })
            note?.let { Text(stringResource(if (it) R.string.share_queued else R.string.share_none), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    viewing?.let { (name, text) ->
        AlertDialog(
            onDismissRequest = { viewing = null },
            title = { Text(logTitle(name, logs.firstOrNull { it.name == name }?.recording ?: name.startsWith("recording")), fontSize = 18.sp) },
            text = {
                Text(
                    text, Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
                    fontSize = 12.sp, lineHeight = 16.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, softWrap = false,
                    style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
            },
            confirmButton = { TextButton({ note = vm.sendLogToPhone(name); viewing = null }) { Text(stringResource(R.string.gearbox_send)) } },
            dismissButton = { TextButton({ viewing = null }) { Text(stringResource(R.string.gb_close)) } },
        )
    }
}

@Composable
private fun logTitle(name: String, recording: Boolean) = stringResource(if (recording) R.string.gb_log_rec else R.string.gb_log_read)

/** The gear in use, the fluid temperature, the converter and the number of forward gears, as one row of cards. */
@Composable
internal fun GearboxStatus(gear: Int?, fluidC: Float?, lockedUp: Boolean?, count: Int, onCount: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard(stringResource(R.string.gearbox_gear_now), gear?.let { "D$it" } ?: "—", MaterialTheme.colorScheme.primary, Modifier.weight(1f).fillMaxHeight())
        if (fluidC != null) StatCard(stringResource(R.string.tile_gearbox), "${fluidC.toInt()}°C", when {
            fluidC >= com.sharkaawy.carlauncher.data.GEARBOX_DANGER_C -> MaterialTheme.colorScheme.error
            fluidC >= com.sharkaawy.carlauncher.data.GEARBOX_WARN_C -> Warn
            else -> MaterialTheme.colorScheme.primary
        }, Modifier.weight(1f).fillMaxHeight())
        if (lockedUp != null) StatCard(stringResource(R.string.live_gb_lock), stringResource(if (lockedUp) R.string.gearbox_locked else R.string.live_gb_open),
            MaterialTheme.colorScheme.onSurface, Modifier.weight(1f).fillMaxHeight())
        Glass(Modifier.weight(1.6f).fillMaxHeight(), RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.gearbox_count), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (n in listOf(4, 5, 6, 7, 8)) TopChip(n.toString(), count == n) { onCount(n) } }
            }
        }
    }
    Text(stringResource(R.string.gearbox_gear_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StatCard(label: String, value: String, color: Color, modifier: Modifier) {
    Glass(modifier, RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text("\u200E" + value, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        }
    }
}

/** The two tools side by side: one reading of the gearbox computer, and a recording while driving. */
@Composable
internal fun GearboxTools(
    busy: Boolean, progress: Int, connected: Boolean, recOn: Boolean, recCount: Int, findings: String,
    onRead: () -> Unit, onRecord: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ToolCard(stringResource(R.string.gearbox_read), stringResource(R.string.gb_read_short), Modifier.weight(1f).fillMaxHeight()) {
            GlassChip(true, onRead) {
                Text(if (busy) stringResource(R.string.gearbox_reading) + " $progress%" else stringResource(R.string.gearbox_read), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp))
            }
            if (!connected) Text(stringResource(R.string.faults_not_connected), color = Warn, fontSize = 14.sp)
        }
        ToolCard(stringResource(R.string.gearbox_rec_title), stringResource(R.string.gb_rec_short), Modifier.weight(1f).fillMaxHeight()) {
            GlassChip(!recOn, onRecord) {
                Text(stringResource(if (recOn) R.string.gearbox_rec_stop else R.string.gearbox_rec_start), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = if (!recOn) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp))
            }
            if (recCount > 0) Column {
                Text(stringResource(R.string.gearbox_rec_count, recCount), fontSize = 14.sp)
                if (findings.isNotEmpty()) Text("\u200E" + findings, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ToolCard(title: String, hint: String, modifier: Modifier, actions: @Composable () -> Unit) {
    Glass(modifier, RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(hint, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f, fill = true))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { actions() }
        }
    }
}

/** Every saved reading and recording as a table, each with view, send to the phone and delete. */
@Composable
internal fun SavedLogsTable(logs: List<CarCore.SavedLog>, onView: (String) -> Unit, onSend: (String) -> Unit, onDelete: (String) -> Unit) {
    SectionTitle(stringResource(R.string.gb_logs_title))
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (logs.isEmpty()) {
                Text(stringResource(R.string.gb_logs_empty), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp))
                return@Column
            }
            val dim = MaterialTheme.colorScheme.onSurfaceVariant
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(stringResource(R.string.gb_col_date), Modifier.weight(1.2f), fontSize = 13.sp, color = dim)
                Text(stringResource(R.string.gb_col_type), Modifier.weight(1.4f), fontSize = 13.sp, color = dim)
                Text(stringResource(R.string.gb_col_size), Modifier.weight(1f), fontSize = 13.sp, color = dim)
                Spacer(Modifier.weight(2.2f))
            }
            val fmt = remember { java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm", java.util.Locale.US) }
            for (l in logs) {
                androidx.compose.material3.HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("\u200E" + fmt.format(java.util.Date(l.ms)), Modifier.weight(1.2f), fontSize = 15.sp)
                    Text(logTitle(l.name, l.recording), Modifier.weight(1.4f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (l.recording) stringResource(R.string.gearbox_rec_count, l.rows) else "\u200E" + String.format(java.util.Locale.US, "%.1f KB", l.bytes / 1024.0),
                        Modifier.weight(1f), fontSize = 14.sp, color = dim)
                    Row(Modifier.weight(2.2f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        TopChip(stringResource(R.string.gb_view), false) { onView(l.name) }
                        TopChip(stringResource(R.string.gearbox_send), false) { onSend(l.name) }
                        TopChip(stringResource(R.string.gb_delete), false) { onDelete(l.name) }
                    }
                }
            }
        }
    }
}

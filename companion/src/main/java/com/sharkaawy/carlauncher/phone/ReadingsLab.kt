package com.sharkaawy.carlauncher.phone

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.shared.RecordingFile
import com.sharkaawy.carlauncher.shared.UnitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The owner's library of drive recordings from customers' cars (Toyota, Nissan, GMC …): each one analysed on the phone to find
 * where that kind of car keeps its own readings, so they can be added to its car profile. Recordings carry the make and year only.
 */
internal object ReadingsLab {
    data class Entry(val file: File, val make: String, val year: Int, val profile: String, val rows: Int, val seconds: Long, val addedMs: Long)

    private fun dir(ctx: Context) = File(ctx.filesDir, "recordings").apply { mkdirs() }

    fun list(ctx: Context): List<Entry> = (dir(ctx).listFiles() ?: emptyArray()).filter { it.isFile && it.name.endsWith(".csv") }.mapNotNull { f ->
        val p = runCatching { RecordingFile.parse(f.readText()) }.getOrNull() ?: return@mapNotNull null
        Entry(f, p.make, p.year, p.profile, p.samples.size, p.seconds, f.lastModified())
    }.sortedByDescending { it.addedMs }

    /** Keeps [text] in the library when it is a recording; false when it is not. */
    fun add(ctx: Context, text: String): Boolean {
        val p = RecordingFile.parse(text) ?: return false
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        var f = File(dir(ctx), "${p.make}-${p.year}-$stamp.csv")
        var n = 1
        while (f.exists()) f = File(dir(ctx), "${p.make}-${p.year}-$stamp-${n++}.csv")
        return runCatching { f.writeText(text) }.isSuccess
    }

    /** The recordings the paired screen offers (car-recording.csv, recording-….csv), added to the library; the number added. */
    fun fetchFromUnit(ctx: Context, u: SavedUnit): Int {
        var added = 0
        for (item in UnitClient.list(u.host, u.port, u.token).filter { it.name.endsWith(".csv") && (it.name.startsWith("car-recording") || it.name.startsWith("recording")) }) {
            val out = java.io.ByteArrayOutputStream()
            UnitClient.download(u.host, u.port, u.token, item.id, out)
            val text = out.toString("UTF-8")
            // the same recording fetched twice is kept once
            if (list(ctx).none { runCatching { it.file.readText() == text }.getOrDefault(false) } && add(ctx, text)) added++
        }
        return added
    }

    /** The analysis as plain text, to send on (it holds no VIN, no place and no name). */
    fun report(e: Entry, a: RecordingFile.Analysis): String = buildString {
        append("Car: ").append(e.make).append(' ').append(e.year).append("  profile: ").append(e.profile.ifEmpty { "-" }).append('\n')
        append("Readings: ").append(e.rows).append("  minutes: ").append(e.seconds / 60).append("\n\n")
        append("Likely meaning:\n")
        for (f in a.findings) append("  ").append(f.what).append("  ").append(f.where).append("  score ").append(String.format(java.util.Locale.US, "%.2f", f.score)).append("  ").append(f.sample).append('\n')
        append("\nFollows a standard reading:\n")
        for (m in a.matches.take(60)) append("  ").append(m.where).append(" ~ ").append(m.pid).append("  r=").append(String.format(java.util.Locale.US, "%.2f", m.r)).append("  ").append(m.range).append('\n')
        append("\nChanging, not matched (").append(a.unknown.size).append("):\n")
        for (u in a.unknown.take(80)) append("  ").append(u).append('\n')
    }
}

@Composable
private fun makeName(m: String) = when (m) {
    "hyundai" -> stringResource(R.string.lab_make_hyundai); "kia" -> stringResource(R.string.lab_make_kia)
    "toyota" -> stringResource(R.string.lab_make_toyota); "nissan" -> stringResource(R.string.lab_make_nissan)
    "gm" -> stringResource(R.string.lab_make_gm); "unknown" -> stringResource(R.string.lab_make_unknown)
    else -> stringResource(R.string.lab_make_other)
}

/** "E2101[34]" -> "Engine computer · 2101 · byte 34". */
@Composable
private fun whereName(w: String): String {
    val block = w.substringBefore('[')
    val byte = w.substringAfter('[').removeSuffix("]")
    val (who, req) = when {
        block.startsWith("E") -> stringResource(R.string.lab_ecu_engine) to block.drop(1)
        block.startsWith("G") -> stringResource(R.string.lab_ecu_gearbox) to block.drop(1)
        ':' in block -> stringResource(R.string.lab_ecu_other, block.substringBefore(':')) to block.substringAfter(':')
        else -> "" to block
    }
    return "\u200E$who · $req · " + stringResource(R.string.lab_byte, byte)
}

@Composable
private fun pidName(p: String) = when (p.take(3)) {
    "P05" -> stringResource(R.string.lab_pid_coolant); "P0C" -> stringResource(R.string.lab_pid_rpm); "P0D" -> stringResource(R.string.lab_pid_speed)
    "P04" -> stringResource(R.string.lab_pid_load); "P11" -> stringResource(R.string.lab_pid_throttle); "P0F" -> stringResource(R.string.lab_pid_intake)
    "P42" -> stringResource(R.string.lab_pid_volt); "P5C" -> stringResource(R.string.lab_pid_oil); "P46" -> stringResource(R.string.lab_pid_ambient)
    else -> p
}

@Composable
private fun findingName(what: String) = when {
    what.startsWith("gear") -> stringResource(R.string.lab_f_gear)
    what.startsWith("engine") -> stringResource(R.string.lab_f_input)
    what.startsWith("output") -> stringResource(R.string.lab_f_output)
    what.startsWith("fluid") -> stringResource(R.string.lab_f_temp)
    else -> what
}

/** The owner's page: recordings from customers' cars, grouped by make, each analysed on the phone. */
@Composable
internal fun ReadingsLabTab() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<ReadingsLab.Entry?>(null) }
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val entries by produceState<List<ReadingsLab.Entry>?>(null, version) { value = withContext(Dispatchers.IO) { ReadingsLab.list(ctx) } }
    val msgAdded = stringResource(R.string.lab_added); val msgNot = stringResource(R.string.lab_not_recording)
    val msgNone = stringResource(R.string.lab_none_on_unit); val msgFail = stringResource(R.string.lab_unit_failed)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()?.let { ReadingsLab.add(ctx, it) } ?: false }
            note = if (ok) msgAdded else msgNot
            version++
        }
    }

    open?.let { e -> LabDetail(e, onBack = { open = null }, onDelete = { e.file.delete(); open = null; version++ }); return }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.lab_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button({ note = null; pick.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }) { Text(stringResource(R.string.lab_open_file)) }
                        OutlinedButton({
                            val u = unit ?: run { note = ctx.getString(R.string.files_not_paired); return@OutlinedButton }
                            busy = true; note = null
                            scope.launch {
                                val n = withContext(Dispatchers.IO) { runCatching { ReadingsLab.fetchFromUnit(ctx, u) }.getOrNull() }
                                note = when { n == null -> msgFail; n == 0 -> msgNone; else -> msgAdded }
                                busy = false; version++
                            }
                        }, enabled = !busy) { Text(stringResource(R.string.lab_from_unit)) }
                    }
                    if (busy) CircularProgressIndicator(Modifier.padding(4.dp))
                    note?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary) }
                }
            }
        }
        val list = entries
        if (list == null) { item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }; return@LazyColumn }
        if (list.isEmpty()) { item { Text(stringResource(R.string.lab_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }; return@LazyColumn }
        // the library by make: how many recordings of each kind of car
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == null, { filter = null }, { Text(stringResource(R.string.lab_all) + " (${list.size})") })
                for ((m, n) in list.groupingBy { it.make }.eachCount().toList().sortedByDescending { it.second }) {
                    FilterChip(filter == m, { filter = if (filter == m) null else m }, { Text(makeName(m) + " ($n)") })
                }
            }
        }
        val fmt = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.US)
        items(list.filter { filter == null || it.make == filter }, key = { it.file.name }) { e ->
            Card(Modifier.fillMaxWidth().clickable { open = e }) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(makeName(e.make) + if (e.year > 0) " ${e.year}" else "", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.lab_row_info, e.rows, e.seconds / 60) + " · \u200E" + fmt.format(java.util.Date(e.addedMs)),
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LabDetail(e: ReadingsLab.Entry, onBack: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var askDelete by remember { mutableStateOf(false) }
    val analysis by produceState<RecordingFile.Analysis?>(null, e.file) {
        value = withContext(Dispatchers.Default) { runCatching { RecordingFile.parse(e.file.readText())?.let { RecordingFile.analyse(it) } }.getOrNull() }
    }
    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false },
        title = { Text(stringResource(R.string.lab_delete_q)) },
        confirmButton = { TextButton({ askDelete = false; onDelete() }) { Text(stringResource(R.string.lab_delete)) } },
        dismissButton = { TextButton({ askDelete = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onBack) { Text(stringResource(R.string.lab_back)) }
                Text(makeName(e.make) + if (e.year > 0) " ${e.year}" else "", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        item { Text(stringResource(R.string.lab_row_info, e.rows, e.seconds / 60), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val a = analysis
        if (a == null) { item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }; return@LazyColumn }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button({
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, ReadingsLab.report(e, a))
                        .putExtra(Intent.EXTRA_SUBJECT, "Car readings ${e.make} ${e.year}")
                    ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text(stringResource(R.string.lab_share)) }
                OutlinedButton({ askDelete = true }) { Text(stringResource(R.string.lab_delete)) }
            }
        }
        item { SectionTitle(stringResource(R.string.lab_found_title)) }
        if (a.findings.isEmpty()) item { Text(stringResource(R.string.lab_found_none), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(a.findings) { f ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(findingName(f.what), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text(whereName(f.where), fontSize = 14.sp)
                    Text(stringResource(R.string.lab_score, String.format(java.util.Locale.US, "%.0f", f.score * 100), "\u200E" + f.sample), fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { SectionTitle(stringResource(R.string.lab_match_title)) }
        if (a.matches.isEmpty()) item { Text(stringResource(R.string.lab_found_none), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(a.matches.take(40)) { m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(whereName(m.where), Modifier.weight(1.4f), fontSize = 13.sp)
                Text(pidName(m.pid), Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("\u200E" + String.format(java.util.Locale.US, "%.2f", m.r), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { SectionTitle(stringResource(R.string.lab_unknown_title, a.unknown.size)) }
        item {
            Text(stringResource(R.string.lab_unknown_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Text("\u200E" + a.unknown.take(40).joinToString("\n"), fontSize = 12.sp, fontFamily = FontFamily.Monospace, lineHeight = 16.sp)
        }
    }
}

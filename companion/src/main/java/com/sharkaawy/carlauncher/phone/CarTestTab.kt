package com.sharkaawy.carlauncher.phone

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File

@Composable
private fun carMakeName(m: String) = when (m) {
    "hyundai" -> stringResource(R.string.lab_make_hyundai); "kia" -> stringResource(R.string.lab_make_kia)
    "toyota" -> stringResource(R.string.lab_make_toyota); "nissan" -> stringResource(R.string.lab_make_nissan)
    "gm" -> stringResource(R.string.lab_make_gm); "", "unknown" -> stringResource(R.string.lab_make_unknown)
    else -> stringResource(R.string.lab_make_other)
}

private fun share(ctx: android.content.Context, files: List<File>) {
    if (files.isEmpty()) return
    val uris = ArrayList(files.map { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", it) })
    val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).setType("text/plain").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    ctx.startActivity(Intent.createChooser(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The owner's car test: the phone and an OBD adapter, taken from car to car to collect data (read only). */
@Composable
internal fun CarTestTab() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { CarTester.init(ctx) }
    val s by CarTester.state.collectAsStateWithLifecycle()
    val scanner = remember { CarTester.scanner(ctx) }
    val found by scanner.found.collectAsStateWithLifecycle()
    val scanning by scanner.scanning.collectAsStateWithLifecycle()
    var permNote by remember { mutableStateOf(false) }
    val perms = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        permNote = !r.values.all { it }
        if (!permNote) scanner.start(12)
    }
    // the screen stays on while a test runs (a recording lasts a whole drive)
    val view = LocalView.current
    DisposableEffect(s.busy) { view.keepScreenOn = s.busy != null; onDispose { view.keepScreenOn = false } }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.busy) { while (s.busy == CarTester.Step.RECORDING) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.ct_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        // 1. the adapter
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ct_adapter), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    when (s.link) {
                        2 -> {
                            Text(stringResource(R.string.ct_connected, s.device) + if (s.protocol.isNotEmpty()) " · \u200E${s.protocol}" else "", color = PhoneColors.green, fontSize = 15.sp)
                            OutlinedButton({ CarTester.disconnect() }) { Text(stringResource(R.string.ct_disconnect)) }
                        }
                        1 -> { Text(stringResource(R.string.ct_connecting, s.device), fontSize = 15.sp); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        else -> {
                            Button({ permNote = false; ask.launch(perms) }, enabled = !scanning) { Text(stringResource(if (scanning) R.string.ct_searching else R.string.ct_search)) }
                            if (permNote) Text(stringResource(R.string.ct_perm), color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
                            for (d in found) Row(Modifier.fillMaxWidth().clickable { CarTester.connect(ctx, d.address, d.name ?: d.address, true) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(d.name ?: stringResource(R.string.ct_no_name), Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text("\u200E${d.rssi} dBm", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            val paired = remember(scanning) { runCatching { CarTester.paired(ctx) }.getOrDefault(emptyList()) }
                            if (paired.isNotEmpty()) {
                                Text(stringResource(R.string.ct_paired), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                for ((name, addr) in paired) TextButton({ CarTester.connect(ctx, addr, name, false) }) { Text(name) }
                            }
                        }
                    }
                    s.error?.let { Text(stringResource(R.string.ct_failed, it), color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
                }
            }
        }
        // 2. the car
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ct_car), Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        TextButton({ CarTester.newCar() }) { Text(stringResource(R.string.ct_new_car)) }
                    }
                    Text(carMakeName(s.make) + (if (s.year > 0) " ${s.year}" else "") + " · " +
                        stringResource(if (s.vinFound) R.string.ct_from_vin else R.string.ct_choose), fontSize = 15.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (m in listOf("hyundai", "kia", "toyota", "nissan", "gm", "other")) FilterChip(s.make == m, { CarTester.setCar(m, s.year) }, { Text(carMakeName(m)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ct_year), fontSize = 15.sp)
                        val y = if (s.year > 0) s.year else 2015
                        OutlinedButton({ CarTester.setCar(s.make, y - 1) }) { Text("−") }
                        Text(if (s.year > 0) s.year.toString() else "—", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        OutlinedButton({ CarTester.setCar(s.make, y + 1) }) { Text("+") }
                    }
                    Text(stringResource(R.string.ct_vin_note), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        // 3. the tests
        val ready = s.link == 2
        item {
            StepCard(stringResource(R.string.ct_s1), stringResource(R.string.ct_s1_hint), CarTester.Step.DETAILS in s.done, s.busy == CarTester.Step.DETAILS, null) {
                Button({ CarTester.details() }, enabled = ready && s.busy == null) { Text(stringResource(R.string.ct_start)) }
            }
        }
        item {
            StepCard(stringResource(R.string.ct_s2), stringResource(R.string.ct_s2_hint), CarTester.Step.COMPUTERS in s.done, s.busy == CarTester.Step.COMPUTERS,
                if (s.busy == CarTester.Step.COMPUTERS) s.progress else null) {
                Button({ CarTester.computers() }, enabled = ready && s.busy == null) { Text(stringResource(R.string.ct_start)) }
            }
        }
        item {
            val rec = s.busy == CarTester.Step.RECORDING
            StepCard(stringResource(R.string.ct_s3), stringResource(R.string.ct_s3_hint), CarTester.Step.RECORDING in s.done, rec, null) {
                if (rec) {
                    Button({ CarTester.stopRecording() }) { Text(stringResource(R.string.ct_stop)) }
                    val sec = (now - s.recStartMs) / 1000
                    Text(stringResource(R.string.ct_rec_now, s.recRows, String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60)), fontSize = 14.sp)
                } else Button({ CarTester.startRecording() }, enabled = ready && s.busy == null) { Text(stringResource(R.string.ct_rec_start)) }
            }
        }
        // 4. the files, to send on
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.ct_files), Modifier.weight(1f))
                if (s.files.isNotEmpty()) TextButton({ share(ctx, s.files.take(30)) }) { Text(stringResource(R.string.ct_share_all)) }
            }
        }
        if (s.files.isEmpty()) item { Text(stringResource(R.string.ct_no_files), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(s.files, key = { it.absolutePath }) { f ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("\u200E" + f.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("\u200E" + String.format(java.util.Locale.US, "%.1f KB", f.length() / 1024.0), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton({ share(ctx, listOf(f)) }) { Text(stringResource(R.string.ct_share)) }
                    TextButton({ CarTester.delete(f) }) { Text(stringResource(R.string.lab_delete)) }
                }
            }
        }
    }
}

@Composable
private fun StepCard(title: String, hint: String, done: Boolean, busy: Boolean, progress: Int?, actions: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (done) Text("✓", color = PhoneColors.green, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Text(hint, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (busy) { if (progress != null) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth()) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
        }
    }
}

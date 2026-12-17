package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.shared.Direction
import com.sharkaawy.carlauncher.shared.TransferLog
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.GlassChip
import java.text.DateFormat
import java.util.Date

/**
 * Link with the phone: while this is open (or always, if chosen in Settings) the unit can be reached by the phone app, which finds it by
 * itself and asks for the PIN shown here once. A browser works too (address + PIN). Everything exchanged is listed in the log below.
 * It stops when this panel is closed unless "always on" is chosen.
 */
@Composable
fun ReceivePanel(vm: CarCore, onFinished: () -> Unit = {}) {
    val receiver = vm.phoneReceiver
    val state by receiver.state.collectAsStateWithLifecycle()
    val history by receiver.history.collectAsStateWithLifecycle()
    val always by vm.receiverAlways.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        receiver.start()
        onDispose { if (!vm.receiverAlways.value) receiver.stop(); onFinished() }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.recv_steps), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SharePanel(vm)
        state.error?.let { Text(stringResource(R.string.recv_error, it), color = Warn, fontSize = 16.sp) }
        if (state.running) {
            // The address and PIN beside a QR code holding both: the phone app scans it and pairs without typing.
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.urls.isEmpty()) {
                        Text(stringResource(R.string.recv_no_network), color = Warn, fontSize = 17.sp)
                    } else {
                        Text(stringResource(R.string.recv_address), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.urls.forEach { Text(it, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                    }
                    Text(stringResource(R.string.recv_pin), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(state.pin, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                }
                state.urls.firstOrNull()?.let { url ->
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.sharkaawy.carlauncher.ui.components.QrCode(com.sharkaawy.carlauncher.shared.PairQr.build(url, state.pin), 180.dp)
                        Text(stringResource(R.string.recv_qr), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            state.current?.let { c ->
                Text(c.name, fontSize = 16.sp, maxLines = 1)
                LinearProgressIndicator(progress = { if (c.total > 0) (c.done.toFloat() / c.total).coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
                Text("%.0f / %.0f MB".format(c.done / 1_048_576.0, c.total / 1_048_576.0), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.failed?.let { Text(stringResource(R.string.recv_failed, it), color = Warn, fontSize = 15.sp) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassChip(always, { vm.setReceiverAlways(!always) }) {
                Text(stringResource(R.string.recv_always), fontSize = 16.sp, color = if (always) MaterialTheme.colorScheme.onPrimary else androidx.compose.ui.graphics.Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), maxLines = 1)
            }
            if (state.paired.isNotEmpty()) GlassChip(false, { receiver.forgetPhones() }) {
                Text(stringResource(R.string.recv_forget, state.paired.size), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), maxLines = 1)
            }
        }
        if (state.paired.isNotEmpty()) Text(stringResource(R.string.recv_paired, state.paired.joinToString(", ")), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.recv_log), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (history.isNotEmpty()) GlassChip(false, { receiver.clearHistory() }) {
                Text(stringResource(R.string.recv_log_clear), fontSize = 15.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), maxLines = 1)
            }
        }
        if (history.isEmpty()) Text(stringResource(R.string.recv_log_empty), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        history.take(30).forEach {
            val arrow = if (it.direction == Direction.RECEIVED) "⬇" else "⬆"
            Text(
                "$arrow ${it.name}" + if (it.ok) "" else "  ✗ ${it.note}",
                fontSize = 16.sp, maxLines = 1, color = if (it.ok) androidx.compose.ui.graphics.Color.Unspecified else Warn,
            )
            Text(
                "${format.format(Date(it.timeMs))} · ${TransferLog.size(it.bytes)} · ${it.peer}",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp),
            )
        }
    }
}

/**
 * Share from the screen to the phone: the unit's reports, the car's position, the song that is playing, photos and any files.
 * Each one opens the share sheet (Bluetooth, chat apps, Nearby…); the chosen files also wait in the unit's list that the phone app shows.
 */
@Composable
private fun SharePanel(vm: CarCore) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val outbox by vm.outbox.collectAsStateWithLifecycle()
    val noteState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    var note by noteState
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.addToOutbox(uris) }
            note = if (n > 0) R.string.share_queued else R.string.share_none
        }
    }
    Text(stringResource(R.string.share_title), fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
    Text(stringResource(R.string.share_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        @Composable fun Chip(label: Int, onClick: () -> Unit) = GlassChip(false, onClick) {
            Text(stringResource(label), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), maxLines = 1)
        }
        Chip(R.string.share_trips) { note = if (vm.sendReportToPhone("trips.csv")) R.string.share_queued else R.string.share_none }
        Chip(R.string.share_report) { note = if (vm.sendReportToPhone("monthly-report.txt")) R.string.share_queued else R.string.share_none }
        Chip(R.string.share_scan) { note = if (vm.sendReportToPhone("last-scan.txt")) R.string.share_queued else R.string.share_no_scan }
        Chip(R.string.share_location) { val l = vm.carLocationLink(); note = if (l != null && vm.queueText("car-location.txt", l)) R.string.share_queued else R.string.share_no_fix }
        Chip(R.string.share_song) { val t = vm.nowPlayingText(); note = if (t != null && vm.queueText("current-song.txt", t)) R.string.share_queued else R.string.share_no_song }
        Chip(R.string.share_files) { picker.launch(arrayOf("*/*")) }
    }
    note?.let { Text(stringResource(it), fontSize = 14.sp, color = if (it == R.string.share_queued) MaterialTheme.colorScheme.primary else Warn) }
    if (outbox.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.share_waiting, outbox.size), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            GlassChip(false, { vm.clearOutbox() }) { Text(stringResource(R.string.share_clear), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), maxLines = 1) }
        }
        outbox.take(12).forEach { f ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(f.name, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1)
                GlassChip(false, { vm.shareOutboxFile(f) }) { Text(stringResource(R.string.share_send), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), maxLines = 1) }
                GlassChip(false, { vm.removeFromOutbox(f) }) { Text("✕", fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
            }
        }
    }
}

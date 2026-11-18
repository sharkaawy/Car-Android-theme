package com.sharkaawy.carlauncher.phone

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.shared.Direction
import com.sharkaawy.carlauncher.shared.Protocol
import com.sharkaawy.carlauncher.shared.TransferLog
import com.sharkaawy.carlauncher.shared.UnitItem
import java.text.DateFormat
import java.util.Date

@Composable
fun PhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFFF9230), onPrimary = Color(0xFF1A0E00),
            background = Color(0xFF0A0E14), onBackground = Color.White,
            surface = Color(0xFF141B27), onSurface = Color.White,
            surfaceVariant = Color(0xFF1E2838), onSurfaceVariant = Color(0xFFD3D9EE),
        ),
        content = content,
    )
}

@Composable
fun PhoneScreens(tab: Int, onTab: (Int) -> Unit) {
    val message by Hub.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // A short message (done, failed, paired…) is shown under the tabs until it is read: it clears itself after a moment.
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(5000); Hub.clearMessage() } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { onTab(0) }, { Icon(Icons.Rounded.DirectionsCar, null) }, label = { Text(stringResource(R.string.tab_unit)) })
                NavigationBarItem(tab == 1, { onTab(1) }, { Icon(Icons.Rounded.CloudUpload, null) }, label = { Text(stringResource(R.string.tab_files)) })
                NavigationBarItem(tab == 2, { onTab(2) }, { Icon(Icons.Rounded.History, null) }, label = { Text(stringResource(R.string.tab_log)) })
                NavigationBarItem(tab == 3, { onTab(3) }, { Icon(Icons.Rounded.VpnKey, null) }, label = { Text(stringResource(R.string.tab_licenses)) })
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).statusBarsPadding().fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            message?.let {
                Card(Modifier.fillMaxWidth()) { Text(stringResource(it.res, *it.args.toTypedArray()), Modifier.padding(12.dp), fontSize = 16.sp) }
            }
            when (tab) {
                0 -> UnitTab()
                1 -> FilesTab()
                2 -> LogTab(context)
                else -> LicensesTab(context)
            }
        }
    }
}

@Composable
private fun UnitTab() {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val reachable by Hub.reachable.collectAsStateWithLifecycle()
    val found by Hub.found.collectAsStateWithLifecycle()
    var address by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val u = unit
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.unit_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        if (u != null) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.unit_connected, u.name), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("${u.host}:${u.port}", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            stringResource(when (reachable) { true -> R.string.unit_reachable; false -> R.string.unit_unreachable; null -> R.string.unit_checking }),
                            color = if (reachable == false) Color(0xFFFFD740) else Color(0xFF69F0AE), fontSize = 15.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ Hub.ping() }) { Text(stringResource(R.string.files_refresh)) }
                            TextButton({ Hub.forget() }) { Text(stringResource(R.string.unit_forget)) }
                        }
                    }
                }
            }
        } else {
            item { Text(stringResource(R.string.unit_search), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { Text(stringResource(R.string.unit_found), fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
            if (found.isEmpty()) item { Text(stringResource(R.string.unit_none), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(found, key = { it.serviceName }) { f ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(f.serviceName.removePrefix("CarLauncher-"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text("${f.host}:${f.port}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton({ address = "${f.host}:${f.port}" }) { Text(stringResource(R.string.unit_pair)) }
                    }
                }
            }
            item { Text(stringResource(R.string.unit_manual), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.unit_address)) }) }
            item {
                OutlinedTextField(
                    pin, { if (it.length <= 4) pin = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.unit_pin)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
            }
            item { Button({ Hub.pair(address, pin) }, enabled = address.isNotBlank() && pin.length == 4) { Text(stringResource(R.string.unit_pair)) } }
        }
    }
}

@Composable
private fun FilesTab() {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val items by Hub.items.collectAsStateWithLifecycle()
    val loading by Hub.loading.collectAsStateWithLifecycle()
    val active by Hub.active.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) Hub.send(uris) }
    LaunchedEffect(unit?.host) { if (unit != null) Hub.refreshItems() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button({ if (unit == null) Hub.send(emptyList()) else pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.files_send), fontSize = 18.sp)
            }
        }
        if (unit == null) item { Text(stringResource(R.string.files_not_paired), color = Color(0xFFFFD740)) }
        if (active.isNotEmpty()) {
            item { Text(stringResource(R.string.files_active), fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
            items(active, key = { it.id }) { a ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text((if (a.up) "⬆ " else "⬇ ") + a.name, maxLines = 1)
                        LinearProgressIndicator(progress = { if (a.total > 0) (a.done.toFloat() / a.total).coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
                        Text(TransferLog.size(a.done) + if (a.total > 0) " / " + TransferLog.size(a.total) else "", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.files_on_unit), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                TextButton({ Hub.refreshItems() }, enabled = unit != null) { Text(stringResource(R.string.files_refresh)) }
            }
        }
        if (loading) item { Text(stringResource(R.string.files_loading), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else if (items.isEmpty() && unit != null) item { Text(stringResource(R.string.files_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        for ((group, label) in listOf(Protocol.GROUP_EXPORT to R.string.group_export, Protocol.GROUP_VIDEOS to R.string.group_videos, Protocol.GROUP_FILES to R.string.group_files)) {
            val inGroup = items.filter { it.group == group }
            if (inGroup.isEmpty()) continue
            item { Text(stringResource(label), fontSize = 15.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
            items(inGroup, key = { it.id }) { ItemRow(it) }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun ItemRow(item: UnitItem) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(item.name, fontSize = 16.sp, maxLines = 2)
            if (item.size >= 0) Text(TransferLog.size(item.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton({ Hub.download(item) }) { Text(stringResource(R.string.files_download)) }
    }
    HorizontalDivider()
}

@Composable
private fun LogTab(context: android.content.Context) {
    val history by Hub.history.collectAsStateWithLifecycle()
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val arabic = java.util.Locale.getDefault().language == "ar"
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text(stringResource(R.string.log_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, TransferLog.toText(history, arabic))
                    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, enabled = history.isNotEmpty()) { Text(stringResource(R.string.log_share)) }
                TextButton({ Hub.clearHistory() }, enabled = history.isNotEmpty()) { Text(stringResource(R.string.log_clear)) }
            }
        }
        if (history.isEmpty()) item { Text(stringResource(R.string.log_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(history, key = { "${it.timeMs}-${it.name}-${it.direction}" }) { e ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                val dir = stringResource(if (e.direction == Direction.SENT) R.string.dir_sent else R.string.dir_received)
                Text((if (e.direction == Direction.SENT) "⬆ " else "⬇ ") + e.name + if (e.ok) "" else "  ✗ ${e.note}", fontSize = 16.sp, maxLines = 2, color = if (e.ok) Color.Unspecified else Color(0xFFFFD740))
                Text("$dir · ${format.format(Date(e.timeMs))} · ${TransferLog.size(e.bytes)} · ${e.peer}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
        }
    }
}

private sealed interface KeyDialog {
    data object Backup : KeyDialog
    data object Restore : KeyDialog
}

/** Puts [text] on the clipboard. */
private fun copyText(context: android.content.Context, label: String, text: String) {
    (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
        ?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
    Hub.say(Msg(R.string.msg_copied))
}

private fun shareText(context: android.content.Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * Theme licences. The owner key is made here once; the unit app has its public half built in and only accepts licences signed by it,
 * each one for a single unit. The private half stays on this phone (and in a password-protected backup).
 */
@Composable
private fun LicensesTab(context: android.content.Context) {
    val owner by Hub.owner.collectAsStateWithLifecycle()
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val device by Hub.device.collectAsStateWithLifecycle()
    val screens by Hub.screens.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<KeyDialog?>(null) }
    var typedId by remember { mutableStateOf("") }
    var typedName by remember { mutableStateOf("") }
    var typedAdapter by remember { mutableStateOf("") }
    var tieAdapter by remember { mutableStateOf(false) }
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    LaunchedEffect(unit?.host) { Hub.refreshDevice() }
    val mine = owner?.let { com.sharkaawy.carlauncher.shared.License.fingerprint(it.publicHex) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.lic_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item { Text(stringResource(R.string.lic_intro), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        // 1. the owner key
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.lic_key), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    if (owner == null) {
                        Text(stringResource(R.string.lic_key_none), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ Hub.createOwnerKey() }) { Text(stringResource(R.string.lic_key_create)) }
                            OutlinedButton({ dialog = KeyDialog.Restore }) { Text(stringResource(R.string.lic_key_restore)) }
                        }
                    } else {
                        Text(mine.orEmpty(), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ copyText(context, "Key code", mine.orEmpty()) }) { Text(stringResource(R.string.lic_copy_code)) }
                            OutlinedButton({ shareText(context, "CarLauncher key code: $mine") }) { Text(stringResource(R.string.lic_share_code)) }
                        }
                        Text(stringResource(R.string.lic_key_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ shareText(context, "CarLauncher owner public key ($mine)\n" + owner!!.publicHex) }) { Text(stringResource(R.string.lic_key_share)) }
                            OutlinedButton({ copyText(context, "Public key", owner!!.publicHex) }) { Text(stringResource(R.string.lic_key_copy)) }
                            OutlinedButton({ dialog = KeyDialog.Backup }) { Text(stringResource(R.string.lic_key_backup)) }
                        }
                    }
                }
            }
        }

        // 2. the paired unit
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.lic_unit), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    val d = device
                    if (unit == null) {
                        Text(stringResource(R.string.files_not_paired), color = Color(0xFFFFD740))
                    } else if (d == null) {
                        Text(stringResource(R.string.unit_unreachable), color = Color(0xFFFFD740), fontSize = 14.sp)
                        OutlinedButton({ Hub.refreshDevice() }) { Text(stringResource(R.string.files_refresh)) }
                    } else {
                        Text(d.deviceId, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ copyText(context, "Unit ID", d.deviceId) }) { Text(stringResource(R.string.lic_copy_id)) }
                            OutlinedButton({ shareText(context, "Car Launcher unit ID: ${d.deviceId}") }) { Text(stringResource(R.string.lic_share_id)) }
                        }
                        Text(
                            when (d.status) {
                                com.sharkaawy.carlauncher.shared.DeviceStatus.LICENSED -> stringResource(R.string.lic_state_licensed)
                                com.sharkaawy.carlauncher.shared.DeviceStatus.TRIAL -> stringResource(R.string.lic_state_trial, d.daysLeft)
                                com.sharkaawy.carlauncher.shared.DeviceStatus.OPEN -> stringResource(R.string.lic_state_open)
                                com.sharkaawy.carlauncher.shared.DeviceStatus.NEEDS_ADAPTER -> stringResource(R.string.lic_state_adapter_short)
                                else -> stringResource(R.string.lic_state_locked)
                            },
                            fontSize = 15.sp, color = if (d.status == com.sharkaawy.carlauncher.shared.DeviceStatus.LOCKED) Color(0xFFFFD740) else Color(0xFF69F0AE),
                        )
                        if (d.keyFingerprint.isNotEmpty() && mine != null && d.keyFingerprint != mine) {
                            Text(stringResource(R.string.lic_other_key, d.keyFingerprint), fontSize = 14.sp, color = Color(0xFFFFD740))
                        }
                        if (d.adapter.isNotEmpty()) Text(
                            stringResource(if (d.adapterConnected) R.string.lic_adapter_on else R.string.lic_adapter_off, d.adapter),
                            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) else Text(stringResource(R.string.lic_adapter_none), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (d.status == com.sharkaawy.carlauncher.shared.DeviceStatus.NEEDS_ADAPTER) Text(stringResource(R.string.lic_state_adapter), fontSize = 15.sp, color = Color(0xFFFFD740))
                        if (d.adapter.isNotEmpty() && d.status != com.sharkaawy.carlauncher.shared.DeviceStatus.OPEN) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.Switch(tieAdapter, { tieAdapter = it })
                            Text(stringResource(R.string.lic_tie_adapter), fontSize = 14.sp, modifier = Modifier.weight(1f))
                        }
                        if (d.status != com.sharkaawy.carlauncher.shared.DeviceStatus.OPEN) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ Hub.activateUnit(tieAdapter && d.adapter.isNotEmpty()) }, enabled = owner != null && (d.status != com.sharkaawy.carlauncher.shared.DeviceStatus.LICENSED || tieAdapter)) { Text(stringResource(R.string.lic_activate)) }
                            if (d.status == com.sharkaawy.carlauncher.shared.DeviceStatus.LICENSED) OutlinedButton({ Hub.removeUnitLicense() }) { Text(stringResource(R.string.lic_remove)) }
                        }
                    }
                }
            }
        }

        // 3. a unit that is not on the Wi-Fi
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.lic_file), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.lic_file_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(typedId, { typedId = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.lic_file_id)) })
                    OutlinedTextField(typedName, { typedName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.lic_file_name)) })
                    OutlinedTextField(typedAdapter, { typedAdapter = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.lic_file_adapter)) })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({
                            Hub.licenseFileToShare(typedId, typedName, typedAdapter)?.let { uri ->
                                val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }, enabled = owner != null && typedId.isNotBlank()) { Text(stringResource(R.string.lic_file_share)) }
                        OutlinedButton({ Hub.saveLicenseFile(typedId, typedName, typedAdapter) }, enabled = owner != null && typedId.isNotBlank()) { Text(stringResource(R.string.lic_file_make)) }
                    }
                }
            }
        }

        // 4. the screens activated so far
        item { Text(stringResource(R.string.lic_screens), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp)) }
        if (screens.isEmpty()) item { Text(stringResource(R.string.lic_screens_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(screens, key = { it.deviceId }) { sc ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(sc.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("${sc.deviceId} · ${format.format(Date(sc.issuedMs))}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton({ Hub.forgetScreen(sc.deviceId) }) { Text(stringResource(R.string.lic_forget)) }
            }
            HorizontalDivider()
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    when (dialog) {
        KeyDialog.Backup -> {
            var pw by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.lic_key_backup)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.lic_backup_hint), fontSize = 14.sp)
                        OutlinedTextField(pw, { pw = it }, singleLine = true, label = { Text(stringResource(R.string.lic_password)) })
                    }
                },
                confirmButton = {
                    Row {
                        TextButton({
                            Hub.exportKeyBackup(pw)?.let { copyText(context, "Key backup", "CarLauncher owner key backup\n$it") }
                            dialog = null
                        }, enabled = pw.length >= 6) { Text(stringResource(R.string.lic_copy)) }
                        TextButton({
                            Hub.exportKeyBackup(pw)?.let { shareText(context, "CarLauncher owner key backup\n$it") }
                            dialog = null
                        }, enabled = pw.length >= 6) { Text(stringResource(R.string.lic_share)) }
                    }
                },
                dismissButton = { TextButton({ dialog = null }) { Text(stringResource(R.string.lic_cancel)) } },
            )
        }
        KeyDialog.Restore -> {
            var text by remember { mutableStateOf("") }
            var pw by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.lic_key_restore)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.lic_backup_text)) })
                        OutlinedTextField(pw, { pw = it }, singleLine = true, label = { Text(stringResource(R.string.lic_password)) })
                    }
                },
                confirmButton = {
                    TextButton({ Hub.restoreOwnerKey(text.lines().last { it.isNotBlank() }.trim(), pw); dialog = null }, enabled = text.isNotBlank() && pw.isNotEmpty()) { Text(stringResource(R.string.lic_key_restore)) }
                },
                dismissButton = { TextButton({ dialog = null }) { Text(stringResource(R.string.lic_cancel)) } },
            )
        }
        null -> {}
    }
}

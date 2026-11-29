package com.sharkaawy.carlauncher.phone

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.shared.DeviceStatus
import com.sharkaawy.carlauncher.shared.License
import java.text.DateFormat
import java.util.Date

private val Good = Color(0xFF69F0AE)
private val Warning = Color(0xFFFFD740)

private sealed interface KeyDialog {
    data object Backup : KeyDialog
    data object Restore : KeyDialog
}

/** Puts [text] on the clipboard. */
internal fun copyText(context: android.content.Context, label: String, text: String) {
    (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
        ?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
    Hub.say(Msg(R.string.msg_copied))
}

internal fun shareText(context: android.content.Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** A card with a numbered title, so the page reads as steps. */
@Composable
private fun StepCard(number: Int?, title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (number != null) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Text("$number", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text, color = Color(0xFF10151D), fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/**
 * Theme licences, in two tabs. "Screens": your paired screen (step 1), a customer's screen that is not on your Wi-Fi (step 2) and the
 * list of what you activated (step 3). "Key": the owner key every licence is signed with (made once; the private half never leaves this phone).
 * A banner at the top always says what to do next.
 */
@Composable
internal fun LicensesTab(context: android.content.Context) {
    val owner by Hub.owner.collectAsStateWithLifecycle()
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val device by Hub.device.collectAsStateWithLifecycle()
    val screens by Hub.screens.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<KeyDialog?>(null) }
    var typedId by remember { mutableStateOf("") }
    var typedName by remember { mutableStateOf("") }
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    LaunchedEffect(unit?.host) { Hub.refreshDevice() }
    val code = owner?.let { License.fingerprint(it.publicHex) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.lic_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }

        // What to do next, always on top.
        item {
            val d = device
            val (text, color) = when {
                owner == null -> stringResource(R.string.lic_next_key) to Warning
                unit == null -> stringResource(R.string.lic_next_pair) to Warning
                d != null && d.status == DeviceStatus.LICENSED -> stringResource(R.string.lic_next_ok) to Good
                d != null && d.status == DeviceStatus.OPEN -> stringResource(R.string.lic_state_open) to Good
                d != null -> stringResource(R.string.lic_next_activate) to Warning
                else -> stringResource(R.string.lic_next_reach) to Warning
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.16f))) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (owner == null && tab != 1) TextButton({ tab = 1 }) { Text(stringResource(R.string.lic_go_key)) }
                }
            }
        }

        item {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.lic_tab_screens)) })
                Tab(tab == 2, { tab = 2 }, text = { Text(stringResource(R.string.lic_tab_customers)) })
                Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.lic_tab_key)) })
            }
        }

        if (tab == 0) {
            // ---- 1. the paired screen ----
            item {
                StepCard(1, stringResource(R.string.lic_step_paired)) {
                    val d = device
                    if (unit == null) {
                        Hint(stringResource(R.string.files_not_paired))
                    } else if (d == null) {
                        Text(stringResource(R.string.unit_unreachable), color = Warning, fontSize = 14.sp)
                        OutlinedButton({ Hub.refreshDevice() }) { Text(stringResource(R.string.files_refresh)) }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(unit!!.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            when (d.status) {
                                DeviceStatus.LICENSED -> LicensedBadge(d)
                                DeviceStatus.TRIAL -> Badge(stringResource(R.string.lic_badge_trial, d.daysLeft), Warning)
                                DeviceStatus.OPEN -> Badge(stringResource(R.string.lic_badge_open), Good)
                                else -> Badge(stringResource(R.string.lic_badge_off), Warning)
                            }
                        }
                        Hint(stringResource(R.string.lic_unit_id))
                        Text(d.deviceId, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ copyText(context, "Unit ID", d.deviceId) }) { Text(stringResource(R.string.lic_copy)) }
                            OutlinedButton({ shareText(context, "Car Launcher unit ID: ${d.deviceId}") }) { Text(stringResource(R.string.lic_share)) }
                        }
                        if (d.keyFingerprint.isNotEmpty() && code != null && d.keyFingerprint != code) {
                            Text(stringResource(R.string.lic_other_key, d.keyFingerprint), fontSize = 14.sp, color = Warning)
                        }
                        if (d.status != DeviceStatus.OPEN) {
                            val on = d.status == DeviceStatus.LICENSED
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button({ Hub.activateUnit() }, enabled = owner != null && !on) { Text(stringResource(R.string.lic_activate)) }
                                if (on) OutlinedButton({ Hub.removeUnitLicense() }) { Text(stringResource(R.string.lic_remove)) }
                            }
                            if (owner == null) Hint(stringResource(R.string.msg_no_owner_key))
                        }
                    }
                }
            }

            // ---- 2. a screen that is not on your Wi-Fi ----
            item {
                StepCard(2, stringResource(R.string.lic_step_remote)) {
                    Hint(stringResource(R.string.lic_remote_1))
                    OutlinedTextField(typedId, { typedId = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.lic_file_id)) })
                    OutlinedTextField(typedName, { typedName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.lic_file_name)) })
                    Hint(stringResource(R.string.lic_remote_2))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({
                            Hub.licenseFileToShare(typedId, typedName)?.let { uri ->
                                val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }, enabled = owner != null && typedId.isNotBlank()) { Text(stringResource(R.string.lic_file_share)) }
                        OutlinedButton({ Hub.saveLicenseFile(typedId, typedName) }, enabled = owner != null && typedId.isNotBlank()) { Text(stringResource(R.string.lic_file_make)) }
                    }
                }
            }

            // ---- 3. what was activated ----
            item {
                StepCard(3, stringResource(R.string.lic_screens)) {
                    if (screens.isEmpty()) Hint(stringResource(R.string.lic_screens_none))
                    screens.forEachIndexed { i, sc ->
                        if (i > 0) Spacer(Modifier.height(2.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(sc.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("${sc.deviceId} · ${format.format(Date(sc.issuedMs))}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton({ copyText(context, "Unit ID", sc.deviceId) }) { Text(stringResource(R.string.lic_copy)) }
                            TextButton({ Hub.forgetScreen(sc.deviceId) }) { Text(stringResource(R.string.lic_forget)) }
                        }
                    }
                    if (screens.isNotEmpty()) Hint(stringResource(R.string.lic_list_note))
                }
            }
        } else if (tab == 2) {
            customersTab(context, device?.deviceId, owner != null)
        } else {
            // ---- the owner key ----
            item {
                StepCard(null, stringResource(R.string.lic_key)) {
                    if (owner == null) {
                        Hint(stringResource(R.string.lic_key_none))
                        Button({ Hub.createOwnerKey() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.lic_key_create)) }
                        OutlinedButton({ dialog = KeyDialog.Restore }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.lic_key_restore)) }
                    } else {
                        Badge(stringResource(R.string.lic_key_ready), Good)
                        Hint(stringResource(R.string.lic_key_code))
                        Text(code.orEmpty(), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ copyText(context, "Key code", code.orEmpty()) }) { Text(stringResource(R.string.lic_copy)) }
                            OutlinedButton({ shareText(context, "CarLauncher key code: $code") }) { Text(stringResource(R.string.lic_share)) }
                        }
                    }
                }
            }
            if (owner != null) {
                item {
                    StepCard(null, stringResource(R.string.lic_public_title)) {
                        Hint(stringResource(R.string.lic_public_hint))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ shareText(context, "CarLauncher owner public key ($code)\n" + owner!!.publicHex) }) { Text(stringResource(R.string.lic_key_share)) }
                            OutlinedButton({ copyText(context, "Public key", owner!!.publicHex) }) { Text(stringResource(R.string.lic_key_copy)) }
                        }
                    }
                }
                item {
                    StepCard(null, stringResource(R.string.lic_key_backup)) {
                        Text(stringResource(R.string.lic_backup_warn), fontSize = 14.sp, color = Warning)
                        Hint(stringResource(R.string.lic_backup_hint))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ dialog = KeyDialog.Backup }) { Text(stringResource(R.string.lic_backup_make)) }
                            OutlinedButton({ dialog = KeyDialog.Restore }) { Text(stringResource(R.string.lic_key_restore)) }
                        }
                    }
                }
            }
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

/**
 * The customer's edition: what state the paired screen is in, its id to send to the owner, and the button that takes the licence file the owner
 * sent back (it can also be shared straight to this app from a chat). The customer cannot make a licence; the screen only accepts the owner's.
 */
@Composable
internal fun ActivationTab(context: android.content.Context) {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val device by Hub.device.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) Hub.installLicenseUri(uri) }
    LaunchedEffect(unit?.host) { Hub.refreshDevice() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.act_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item {
            StepCard(null, stringResource(R.string.act_screen)) {
                val d = device
                if (unit == null) {
                    Hint(stringResource(R.string.files_not_paired))
                } else if (d == null) {
                    Text(stringResource(R.string.unit_unreachable), color = Warning, fontSize = 14.sp)
                    OutlinedButton({ Hub.refreshDevice() }) { Text(stringResource(R.string.files_refresh)) }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(unit!!.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        when (d.status) {
                            DeviceStatus.LICENSED -> LicensedBadge(d)
                            DeviceStatus.TRIAL -> Badge(stringResource(R.string.lic_badge_trial, d.daysLeft), Warning)
                            DeviceStatus.OPEN -> Badge(stringResource(R.string.lic_badge_open), Good)
                            else -> Badge(stringResource(R.string.lic_badge_off), Warning)
                        }
                    }
                    if (d.status == DeviceStatus.OPEN) {
                        Hint(stringResource(R.string.lic_state_open))
                    } else {
                        Hint(stringResource(R.string.lic_unit_id))
                        Text(d.deviceId, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ copyText(context, "Unit ID", d.deviceId) }) { Text(stringResource(R.string.lic_copy)) }
                            OutlinedButton({ shareText(context, "Car Launcher unit ID: ${d.deviceId}") }) { Text(stringResource(R.string.lic_share)) }
                        }
                    }
                }
            }
        }
        item {
            StepCard(null, stringResource(R.string.act_how)) {
                Hint(stringResource(R.string.act_step1))
                Hint(stringResource(R.string.act_step2))
                Hint(stringResource(R.string.act_step3))
                Button({ if (unit == null) Hub.say(Msg(R.string.files_not_paired)) else runCatching { pick.launch(arrayOf("*/*")) } }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.act_choose), fontSize = 17.sp)
                }
            }
        }
    }
}

/** "Activated", or the end date of a yearly licence, or the days of grace left after a cancel or an expiry. */
@Composable
private fun LicensedBadge(d: DeviceStatus) {
    when {
        d.graceDaysLeft >= 0 -> Badge(stringResource(if (d.graceReason == "revoked") R.string.lic_badge_grace_revoked else R.string.lic_badge_grace_expired, d.graceDaysLeft), Warning)
        d.expiresMs > 0 -> Badge(stringResource(R.string.lic_badge_until, java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(d.expiresMs))), Good)
        else -> Badge(stringResource(R.string.lic_badge_on), Good)
    }
}

// ---------------------------------------------------------------------------------------------------------------------------------
// Customers: licences recorded on the licence server (server/README.md). Everything sent is signed here with the owner key.
// ---------------------------------------------------------------------------------------------------------------------------------

private fun LazyListScope.customersTab(context: android.content.Context, pairedId: String?, hasKey: Boolean) {
    item { CustomersHeader(hasKey) }
    item { NewLicenseCard(context, pairedId, hasKey) }
    item { CustomersList(hasKey) }
}

@Composable
private fun CustomersHeader(hasKey: Boolean) {
    val total by Hub.customersTotal.collectAsStateWithLifecycle()
    val busy by Hub.customersBusy.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    LaunchedEffect(hasKey) { if (hasKey) Hub.refreshCustomers() }
    StepCard(null, stringResource(R.string.cust_title, total)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.cust_search)) })
        OutlinedButton({ Hub.refreshCustomers(query) }, enabled = hasKey && !busy) { Text(stringResource(R.string.cust_refresh)) }
        Hint(stringResource(R.string.cust_note))
    }
}

@Composable
private fun NewLicenseCard(context: android.content.Context, pairedId: String?, hasKey: Boolean) {
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var annual by remember { mutableStateOf(false) }
    var years by remember { mutableStateOf("1") }
    var grace by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val shareFile by Hub.shareFile.collectAsStateWithLifecycle()
    LaunchedEffect(shareFile) {
        shareFile?.let { uri ->
            val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Hub.consumeShare()
        }
    }
    StepCard(null, stringResource(R.string.cust_new)) {
        OutlinedTextField(id, { id = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.lic_file_id)) })
        if (pairedId != null) OutlinedButton({ id = pairedId }) { Text(stringResource(R.string.cust_use_paired)) }
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.lic_file_name)) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!annual) Button({ annual = false }) { Text(stringResource(R.string.cust_type_open)) } else OutlinedButton({ annual = false }) { Text(stringResource(R.string.cust_type_open)) }
            if (annual) Button({ annual = true }) { Text(stringResource(R.string.cust_type_annual)) } else OutlinedButton({ annual = true }) { Text(stringResource(R.string.cust_type_annual)) }
        }
        if (annual) OutlinedTextField(
            years, { years = it.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(stringResource(R.string.cust_years)) },
        )
        OutlinedTextField(
            grace, { grace = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(stringResource(R.string.cust_grace)) },
        )
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.cust_message)) })
        val ready = hasKey && id.isNotBlank()
        Button({ Hub.createCustomerLicense(id, name, annual, years.toIntOrNull() ?: 1, grace.toIntOrNull(), note, true) }, Modifier.fillMaxWidth(), enabled = ready && pairedId != null) {
            Text(stringResource(R.string.cust_send_paired))
        }
        OutlinedButton({ Hub.createCustomerLicense(id, name, annual, years.toIntOrNull() ?: 1, grace.toIntOrNull(), note, false) }, Modifier.fillMaxWidth(), enabled = ready) {
            Text(stringResource(R.string.cust_share_file))
        }
    }
}

@Composable
private fun CustomersList(hasKey: Boolean) {
    val rows by Hub.customers.collectAsStateWithLifecycle()
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    if (hasKey && rows.isEmpty()) Hint(stringResource(R.string.cust_none))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { r -> CustomerRow(r, format) }
    }
}

@Composable
private fun CustomerRow(r: com.sharkaawy.carlauncher.shared.LicenseRow, format: DateFormat) {
    var confirmDelete by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(r.name.ifBlank { r.device }, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                when {
                    r.revoked -> Badge(stringResource(R.string.cust_badge_revoked), Warning)
                    r.annual && r.expMs < now -> Badge(stringResource(R.string.cust_badge_expired, format.format(Date(r.expMs))), Warning)
                    r.annual -> Badge(stringResource(R.string.cust_badge_until, format.format(Date(r.expMs))), Good)
                    else -> Badge(stringResource(R.string.cust_badge_open), Good)
                }
            }
            Text("${r.device} · ${r.id}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (r.lastSeenMs > 0) stringResource(R.string.cust_seen, format.format(Date(r.lastSeenMs)), r.ver) else stringResource(R.string.cust_never),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (r.annual) TextButton({ Hub.customerAction("renew", r.id, mapOf("exp" to maxOf(now, r.expMs) + 365L * 24 * 60 * 60 * 1000)) }) { Text(stringResource(R.string.cust_renew)) }
                TextButton({ Hub.customerAction(if (r.revoked) "reinstate" else "revoke", r.id) }) { Text(stringResource(if (r.revoked) R.string.cust_reinstate else R.string.cust_revoke)) }
                TextButton({ confirmDelete = true }) { Text(stringResource(R.string.cust_delete)) }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.cust_delete_title)) },
        text = { Text(stringResource(R.string.cust_delete_text), fontSize = 14.sp) },
        confirmButton = { TextButton({ confirmDelete = false; Hub.customerAction("delete", r.id) }) { Text(stringResource(R.string.cust_delete)) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.lic_cancel)) } },
    )
}

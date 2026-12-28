package com.sharkaawy.carlauncher.phone

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Sync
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

private val Good: Color get() = PhoneColors.green
private val Warning: Color get() = PhoneColors.amber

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
    Card(Modifier.fillMaxWidth()) {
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
            Card(Modifier.fillMaxWidth(), tint = color) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (owner == null && tab != 1) TextButton({ tab = 1 }) { Text(stringResource(R.string.lic_go_key)) }
                }
            }
        }

        item {
            // The tabs show Screens, Customers, My key, but `tab` numbers them 0, 2, 1: the underline follows the position on screen.
            TabRow(selectedTabIndex = when (tab) { 0 -> 0; 2 -> 1; else -> 2 }) {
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
internal fun ActivationTab(context: android.content.Context, onTab: (Int) -> Unit = {}) {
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
        item { device?.let { LicenceRequestCard(it, onTab) } }
        item { AccountCard(unit?.name) }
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
    item { CustomersPanel(context, pairedId, hasKey) }
}


@Composable
private fun NewLicenseForm(context: android.content.Context, pairedId: String?, hasKey: Boolean, onDone: () -> Unit) {
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var annual by remember { mutableStateOf(false) }
    var years by remember { mutableStateOf("1") }
    var grace by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    val shareFile by Hub.shareFile.collectAsStateWithLifecycle()
    LaunchedEffect(shareFile) {
        shareFile?.let { uri ->
            val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Hub.consumeShare()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
        OutlinedTextField(account, { account = it.lowercase().filter { c -> c.isLetterOrDigit() || c in "._-" }.take(24) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.acct_assign_new)) })
        Button({ Hub.createCustomerLicense(id, name, annual, years.toIntOrNull() ?: 1, grace.toIntOrNull(), note, true, account); onDone() }, Modifier.fillMaxWidth(), enabled = ready && pairedId != null) {
            Text(stringResource(R.string.cust_send_paired))
        }
        OutlinedButton({ Hub.createCustomerLicense(id, name, annual, years.toIntOrNull() ?: 1, grace.toIntOrNull(), note, false, account); onDone() }, Modifier.fillMaxWidth(), enabled = ready) {
            Text(stringResource(R.string.cust_share_file))
        }
    }
}



/** The owner's customer accounts: make one (user name + a first password), give a new password, delete. Licences are put in an account from their own row. */
@Composable
private fun AccountsForm(hasKey: Boolean) {
    val accounts by Hub.accounts.collectAsStateWithLifecycle()
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var reset by remember { mutableStateOf<String?>(null) }
    var resetPass by remember { mutableStateOf("") }
    var del by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(hasKey) { if (hasKey) Hub.refreshAccounts() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Hint(stringResource(R.string.acct_owner_hint))
        OutlinedTextField(user, { user = it.lowercase().filter { c -> c.isLetterOrDigit() || c in "._-" }.take(24) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.acct_user)) })
        OutlinedTextField(
            pass, { pass = it.take(64) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.acct_pass)) },
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Button({ Hub.accountAction("userCreate", user, pass); user = ""; pass = "" }, enabled = hasKey && user.length >= 3 && pass.length >= 6) { Text(stringResource(R.string.acct_create)) }
        accounts.forEach { a ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.user, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.acct_licenses_n, a.licenses), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton({ reset = a.user; resetPass = "" }) { Text(stringResource(R.string.acct_new_pass)) }
                TextButton({ del = a.user }) { Text(stringResource(R.string.cust_delete)) }
            }
        }
    }
    reset?.let { u ->
        AlertDialog(
            onDismissRequest = { reset = null },
            title = { Text(stringResource(R.string.acct_new_pass_title, u)) },
            text = {
                OutlinedTextField(
                    resetPass, { resetPass = it.take(64) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.acct_pass)) },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            },
            confirmButton = { TextButton({ reset = null; Hub.accountAction("userPass", u, resetPass) }, enabled = resetPass.length >= 6) { Text(stringResource(R.string.acct_new_pass)) } },
            dismissButton = { TextButton({ reset = null }) { Text(stringResource(R.string.lic_cancel)) } },
        )
    }
    del?.let { u ->
        AlertDialog(
            onDismissRequest = { del = null },
            title = { Text(stringResource(R.string.acct_delete_title, u)) },
            text = { Text(stringResource(R.string.acct_delete_text), fontSize = 14.sp) },
            confirmButton = { TextButton({ del = null; Hub.accountAction("userDelete", u) }) { Text(stringResource(R.string.cust_delete)) } },
            dismissButton = { TextButton({ del = null }) { Text(stringResource(R.string.lic_cancel)) } },
        )
    }
}

/** The customer's account: log in with the user name and password the owner gave, and the licences made for it appear and go to the screen. */
@Composable
private fun AccountCard(unitName: String?) {
    val acct by Hub.account.collectAsStateWithLifecycle()
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    LaunchedEffect(acct.user) { if (acct.user != null) Hub.refreshAccount() }
    StepCard(null, stringResource(R.string.acct_title)) {
        if (acct.user == null) {
            Hint(stringResource(R.string.acct_login_hint))
            OutlinedTextField(user, { user = it.lowercase().trim().take(24) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.acct_user)) })
            OutlinedTextField(
                pass, { pass = it.take(64) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.acct_pass)) },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Button({ Hub.login(user, pass); pass = "" }, enabled = !acct.busy && user.length >= 3 && pass.length >= 6) { Text(stringResource(R.string.acct_login)) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.acct_signed_in, acct.user ?: ""), Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                OutlinedButton({ Hub.refreshAccount() }, enabled = !acct.busy) { Text(stringResource(R.string.files_refresh)) }
                TextButton({ Hub.logout() }) { Text(stringResource(R.string.acct_logout)) }
            }
            if (acct.licenses.isEmpty() && !acct.busy) Hint(stringResource(R.string.acct_none))
            acct.licenses.forEach { l ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(l.name.ifBlank { l.device }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(l.device, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        when {
                            !l.active -> stringResource(R.string.cust_badge_revoked)
                            l.annual -> stringResource(R.string.cust_badge_until, format.format(Date(l.expMs)))
                            else -> stringResource(R.string.cust_badge_open)
                        },
                        fontSize = 13.sp, color = if (l.active) Good else Warning,
                    )
                    if (l.active && l.file.isNotBlank()) OutlinedButton({ Hub.sendAccountLicense(l) }, enabled = unitName != null) { Text(stringResource(R.string.acct_send, unitName ?: "…")) }
                }
            }
            Hint(stringResource(R.string.acct_screen_auto))
        }
    }
}

/** A popup with an opaque panel (so nothing shows through), a title and a close button; the content scrolls. */
@Composable
private fun FormDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.material3.Surface(Modifier.padding(14.dp).fillMaxWidth().heightIn(max = 640.dp), shape = RoundedCornerShape(24.dp), color = SheetColor) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClose) { Text(stringResource(R.string.cust_close)) }
                }
                Column(Modifier.verticalScroll(rememberScrollState())) { content() }
            }
        }
    }
}

internal enum class CustFilter { All, Soon, Ended, Open }

private const val DAY_MS = 24L * 60 * 60 * 1000

/** Days from now to [ms], rounded up (0 = ends today, negative = already over). */
private fun daysTo(ms: Long, now: Long): Int = Math.floorDiv(ms - now + DAY_MS - 1, DAY_MS).toInt()

/** The customers: a toolbar (add, accounts, search, filters) and one card per customer with how long their licence still runs. */
@Composable
private fun CustomersPanel(context: android.content.Context, pairedId: String?, hasKey: Boolean) {
    val rows by Hub.customers.collectAsStateWithLifecycle()
    val total by Hub.customersTotal.collectAsStateWithLifecycle()
    val busy by Hub.customersBusy.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(CustFilter.All) }
    var adding by remember { mutableStateOf(false) }
    var accounts by remember { mutableStateOf(false) }
    var openId by remember { mutableStateOf<String?>(null) }
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val now = System.currentTimeMillis()
    LaunchedEffect(hasKey) { if (hasKey) Hub.refreshCustomers() }

    fun ended(r: com.sharkaawy.carlauncher.shared.LicenseRow) = r.revoked || (r.annual && r.expMs < now)
    fun soon(r: com.sharkaawy.carlauncher.shared.LicenseRow) = !r.revoked && r.annual && r.expMs >= now && daysTo(r.expMs, now) <= 30
    val q = query.trim().lowercase()
    val shown = rows
        .filter { q.isEmpty() || listOf(it.name, it.device, it.id, it.user).any { f -> f.lowercase().contains(q) } }
        .filter {
            when (filter) {
                CustFilter.All -> true
                CustFilter.Soon -> soon(it)
                CustFilter.Ended -> ended(it)
                CustFilter.Open -> !it.annual && !it.revoked
            }
        }
        // Needs attention first: ended, then the ones ending soonest, then the open ones.
        .sortedWith(compareBy({ if (ended(it)) 0 else if (it.annual) 1 else 2 }, { if (it.annual) it.expMs else 0L }, { it.name.lowercase() }))

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.cust_title, total), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            androidx.compose.material3.IconButton({ Hub.refreshCustomers() }, enabled = hasKey && !busy) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Refresh, stringResource(R.string.cust_refresh))
            }
            androidx.compose.material3.IconButton({ accounts = true }, enabled = hasKey) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Group, stringResource(R.string.cust_accounts))
            }
            Button({ adding = true }, enabled = hasKey) { Text(stringResource(R.string.cust_add)) }
        }
        if (hasKey) Hub.ownerStats.collectAsStateWithLifecycle().value?.let { OwnerStatsCard(it) { f -> filter = f } }
        // the extra tools for every activated screen; a licence's own choice (in its sheet) wins over these
        if (hasKey) {
            val all by Hub.featuresAll.collectAsStateWithLifecycle()
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(stringResource(R.string.cust_tools_all), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    for ((tool, label) in listOf("live" to R.string.cust_tool_live, "rec" to R.string.cust_tool_rec)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(label), Modifier.weight(1f), fontSize = 15.sp)
                            androidx.compose.material3.Switch(tool in all, { Hub.setFeatureAll(tool, it) })
                        }
                    }
                    Text(stringResource(R.string.cust_tools_all_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(stringResource(R.string.cust_search)) },
            leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Search, null) },
            shape = RoundedCornerShape(16.dp),
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((f, label) in listOf(
                CustFilter.All to R.string.cust_f_all, CustFilter.Soon to R.string.cust_f_soon,
                CustFilter.Ended to R.string.cust_f_ended, CustFilter.Open to R.string.cust_f_open,
            )) {
                val n = rows.count { when (f) { CustFilter.All -> true; CustFilter.Soon -> soon(it); CustFilter.Ended -> ended(it); CustFilter.Open -> !it.annual && !it.revoked } }
                androidx.compose.material3.FilterChip(filter == f, { filter = f }, label = { Text(stringResource(label) + "  " + n) })
            }
        }
        if (hasKey && rows.isEmpty()) Hint(stringResource(R.string.cust_none))
        else if (shown.isEmpty()) Hint(stringResource(R.string.cust_no_match))
        shown.forEach { r -> CustomerCard(r, format, now) { openId = r.id } }
    }
    if (adding) FormDialog(stringResource(R.string.cust_new), { adding = false }) { NewLicenseForm(context, pairedId, hasKey) { adding = false } }
    if (accounts) FormDialog(stringResource(R.string.acct_owner_title), { accounts = false }) { AccountsForm(hasKey) }
    // The open customer follows the list, so a renewal or a cancellation shows in the sheet as soon as the list is back.
    rows.firstOrNull { it.id == openId }?.let { r -> CustomerSheet(r, format, now) { openId = null } }
}

/** One customer in the list: name, state, how long it still runs and a thin bar; a tap opens the details and the actions. */
@Composable
private fun CustomerCard(r: com.sharkaawy.carlauncher.shared.LicenseRow, format: DateFormat, now: Long, onOpen: () -> Unit) {
    val days = if (r.annual) daysTo(r.expMs, now) else Int.MAX_VALUE
    val over = r.annual && r.expMs < now
    val tone = custTone(r, now)
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(r.name.ifBlank { r.device }, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    StatePill(custState(r, now), tone)
                }
                Text(custTerm(r, now, format, days, over), fontSize = 13.sp, color = tone, maxLines = 1)
                if (r.annual && !r.revoked) {
                    val span = (r.expMs - r.createdMs).coerceAtLeast(DAY_MS)
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { ((r.expMs - now).toFloat() / span).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), color = tone, trackColor = tone.copy(alpha = 0.18f),
                    )
                }
                Text(
                    listOfNotNull(r.user.takeIf { it.isNotBlank() }?.let { "@$it" }, if (r.lastSeenMs > 0) android.text.format.DateUtils.getRelativeTimeSpanString(r.lastSeenMs).toString() else stringResource(R.string.cust_never)).joinToString("  ·  "),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun custTone(r: com.sharkaawy.carlauncher.shared.LicenseRow, now: Long): Color = when {
    r.revoked || (r.annual && r.expMs < now) -> PhoneColors.red
    r.annual && daysTo(r.expMs, now) <= 30 -> Warning
    else -> Good
}

@Composable
private fun custState(r: com.sharkaawy.carlauncher.shared.LicenseRow, now: Long) = when {
    r.revoked -> stringResource(R.string.cust_state_revoked)
    r.annual && r.expMs < now -> stringResource(R.string.cust_state_expired)
    r.annual -> stringResource(R.string.cust_state_annual)
    else -> stringResource(R.string.cust_state_open)
}

@Composable
private fun custTerm(r: com.sharkaawy.carlauncher.shared.LicenseRow, now: Long, format: DateFormat, days: Int, over: Boolean) = when {
    r.revoked -> stringResource(R.string.cust_term_revoked)
    over -> stringResource(R.string.cust_term_over, -days, format.format(Date(r.expMs)))
    r.annual -> stringResource(R.string.cust_term_left, days, format.format(Date(r.expMs)))
    else -> stringResource(R.string.cust_term_open)
}

/** A customer in full: the term, the screen, licence and account, and the actions, each asked once more before it is done. */
@Composable
private fun CustomerSheet(r: com.sharkaawy.carlauncher.shared.LicenseRow, format: DateFormat, now: Long, onClose: () -> Unit) {
    var ask by remember { mutableStateOf<String?>(null) }
    var assigning by remember { mutableStateOf(false) }
    var assignTo by remember { mutableStateOf(r.user) }
    val context = LocalContext.current
    val days = if (r.annual) daysTo(r.expMs, now) else Int.MAX_VALUE
    val over = r.annual && r.expMs < now
    val tone = custTone(r, now)
    val name = r.name.ifBlank { r.device }
    val renewTo = maxOf(now, r.expMs) + 365L * DAY_MS
    fun copy(v: String) {
        (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("id", v))
        android.widget.Toast.makeText(context, R.string.cust_copied, android.widget.Toast.LENGTH_SHORT).show()
    }
    DetailSheet(onClose) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(name, Modifier.weight(1f), fontSize = 21.sp, fontWeight = FontWeight.Bold)
            StatePill(custState(r, now), tone)
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(custTerm(r, now, format, days, over), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = tone)
                if (r.annual && !r.revoked) {
                    val span = (r.expMs - r.createdMs).coerceAtLeast(DAY_MS)
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { ((r.expMs - now).toFloat() / span).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = tone, trackColor = tone.copy(alpha = 0.18f),
                    )
                }
            }
        }
        SheetTitle(stringResource(R.string.cust_details))
        Column {
            InfoLine(androidx.compose.material.icons.Icons.Rounded.PhoneAndroid, stringResource(R.string.cust_screen_id), r.device) { copy(r.device) }
            InfoLine(androidx.compose.material.icons.Icons.Rounded.Key, stringResource(R.string.cust_licence_id), r.id) { copy(r.id) }
            InfoLine(androidx.compose.material.icons.Icons.Rounded.Person, stringResource(R.string.acct_assign), r.user)
            InfoLine(androidx.compose.material.icons.Icons.Rounded.Event, stringResource(R.string.cust_created), if (r.createdMs > 0) format.format(Date(r.createdMs)) else "")
            InfoLine(
                androidx.compose.material.icons.Icons.Rounded.Sync, stringResource(R.string.cust_last_seen),
                if (r.lastSeenMs > 0) stringResource(R.string.cust_seen, format.format(Date(r.lastSeenMs)), r.ver) else stringResource(R.string.cust_never),
            )
        }
        SheetTitle(stringResource(R.string.cust_tools))
        val all by Hub.featuresAll.collectAsStateWithLifecycle()
        var feats by remember(r.id, r.features) { mutableStateOf(r) }
        for ((tool, label) in listOf("live" to R.string.cust_tool_live, "rec" to R.string.cust_tool_rec)) {
            val own = feats.own(tool)
            Text(stringResource(label), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            ChipFlow {
                val general = stringResource(R.string.cust_tool_general, stringResource(if (tool in all) R.string.cust_tool_on else R.string.cust_tool_off))
                for ((choice, text) in listOf(null to general, true to stringResource(R.string.cust_tool_on), false to stringResource(R.string.cust_tool_off))) {
                    androidx.compose.material3.FilterChip(own == choice, {
                        val list = feats.withOwn(tool, choice)
                        feats = feats.copy(features = list.joinToString(","))
                        Hub.customerAction("features", r.id, mapOf("features" to org.json.JSONArray(list)))
                    }, label = { Text(text) })
                }
            }
        }
        Text(stringResource(R.string.cust_tool_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SheetTitle(stringResource(R.string.cust_actions))
        if (r.annual && !r.revoked) Button({ ask = "renew" }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cust_renew)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ assigning = true }, Modifier.weight(1f)) { Text(stringResource(R.string.acct_assign)) }
            OutlinedButton({ ask = if (r.revoked) "reinstate" else "revoke" }, Modifier.weight(1f)) {
                Text(stringResource(if (r.revoked) R.string.cust_reinstate else R.string.cust_revoke), color = if (r.revoked) Good else Warning)
            }
        }
        TextButton({ ask = "delete" }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cust_delete), color = DangerColor) }
        Text(stringResource(R.string.cust_note), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    when (ask) {
        "renew" -> ConfirmDialog(stringResource(R.string.cust_renew_title), stringResource(R.string.cust_renew_body, name, format.format(Date(renewTo))), stringResource(R.string.cust_renew),
            onConfirm = { Hub.customerAction("renew", r.id, mapOf("exp" to renewTo)) }, onClose = { ask = null })
        "revoke" -> ConfirmDialog(stringResource(R.string.cust_revoke_title), stringResource(R.string.cust_revoke_body, name), stringResource(R.string.cust_revoke), danger = true,
            onConfirm = { Hub.customerAction("revoke", r.id) }, onClose = { ask = null })
        "reinstate" -> ConfirmDialog(stringResource(R.string.cust_reinstate_title), stringResource(R.string.cust_reinstate_body, name), stringResource(R.string.cust_reinstate),
            onConfirm = { Hub.customerAction("reinstate", r.id) }, onClose = { ask = null })
        "delete" -> ConfirmDialog(stringResource(R.string.cust_delete_title), stringResource(R.string.cust_delete_text), stringResource(R.string.cust_delete), danger = true,
            onConfirm = { Hub.customerAction("delete", r.id); onClose() }, onClose = { ask = null })
    }
    if (assigning) AlertDialog(
        onDismissRequest = { assigning = false },
        containerColor = SheetColor,
        title = { Text(stringResource(R.string.acct_assign_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.acct_assign_text), fontSize = 14.sp)
                OutlinedTextField(assignTo, { assignTo = it.lowercase().filter { c -> c.isLetterOrDigit() || c in "._-" }.take(24) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.acct_user)) })
            }
        },
        confirmButton = { TextButton({ assigning = false; Hub.assignLicense(r, assignTo) }) { Text(stringResource(R.string.acct_assign_ok)) } },
        dismissButton = { TextButton({ assigning = false }) { Text(stringResource(R.string.lic_cancel)) } },
    )
}

/** The owner's figures at a glance: income this month (against the month before), screens working, ending soon, ended, waiting requests. */
@Composable
internal fun OwnerStatsCard(st: com.sharkaawy.carlauncher.shared.OwnerStats, onFilter: (CustFilter) -> Unit) {
    val cur = st.mainCurrency("OMR")
    val money = st.month[cur] ?: 0.0
    val pct = st.changePct(cur)
    fun amount(v: Double) = String.format(java.util.Locale.US, if (v % 1.0 == 0.0) "%,.0f" else "%,.3f", v)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.own_income), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(amount(money) + " " + curSign(cur), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
                if (pct != null) Text("\u200E" + (if (pct >= 0) "+" else "") + pct + "%", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    color = if (pct >= 0) PhoneColors.green else DangerColor)
            }
            val others = st.month.filterKeys { it != cur }.filterValues { it > 0 }
            val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
            if (others.isNotEmpty()) Text(others.entries.joinToString("  ·  ") { amount(it.value) + " " + curSignOf(it.key, rtl) }, fontSize = 13.sp)
            Text(stringResource(R.string.own_prev, amount(st.prev[cur] ?: 0.0) + " " + curSign(cur)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OwnStat(st.active, R.string.own_active, PhoneColors.green, Modifier.weight(1f)) { onFilter(CustFilter.All) }
                OwnStat(st.soon, R.string.own_soon, PhoneColors.amber, Modifier.weight(1f)) { onFilter(CustFilter.Soon) }
                OwnStat(st.ended, R.string.own_ended, DangerColor, Modifier.weight(1f)) { onFilter(CustFilter.Ended) }
            }
            Text(stringResource(R.string.own_line, st.seen7, st.newMonth, st.waiting), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OwnStat(n: Int, label: Int, color: androidx.compose.ui.graphics.Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = color)
        Text(stringResource(label), fontSize = 12.sp, maxLines = 1)
    }
}


package com.sharkaawy.carlauncher.phone

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.shared.DeviceStatus
import java.text.DateFormat
import java.util.Date

/** True when the licence of this screen has ended (or the screen is locked), so the customer can ask for a renewal. */
internal fun needsRenewal(d: DeviceStatus): Boolean =
    d.status != DeviceStatus.OPEN && (d.graceReason == "expired" || (d.expiresMs in 1 until System.currentTimeMillis()) || d.status == DeviceStatus.LOCKED)

/** The customer's card: choose a plan, attach the payment receipt, send. It shows the answer once the owner has decided. */
@Composable
internal fun RenewCard(d: DeviceStatus) {
    val ui by Hub.renew.collectAsStateWithLifecycle()
    LaunchedEffect(d.deviceId) { Hub.loadRenew(d.deviceId) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) Hub.pickReceipt(uri) }
    var plan by remember { mutableStateOf("annual") }
    var phone by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val arabic = java.util.Locale.getDefault().language == "ar"
    val st = ui.state
    val waiting = st != null && st.status == "new"
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.renew_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            when {
                waiting -> Text(stringResource(R.string.renew_waiting), fontSize = 15.sp, color = Color(0xFFFFD740))
                st != null && st.status == "approved" -> Text(stringResource(R.string.renew_done), fontSize = 15.sp, color = Color(0xFF69F0AE))
                st != null && st.status == "rejected" -> Text(stringResource(R.string.renew_rejected_note, st.reply.ifBlank { "-" }), fontSize = 15.sp, color = Color(0xFFFF8A80))
            }
            if (!waiting) {
                Text(stringResource(R.string.renew_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val plans = ui.plans
                if (plans == null) Text(stringResource(R.string.renew_offline), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in plans.plans) {
                        val cur = if (arabic) plans.currencyAr else plans.currencyEn
                        val price = if (p.price % 1.0 == 0.0) p.price.toLong().toString() else p.price.toString()
                        FilterChip(plan == p.id, { plan = p.id }, label = { Text("${if (arabic) p.ar else p.en}: $price $cur") })
                    }
                }
                OutlinedButton({ runCatching { pick.launch("image/*") } }, Modifier.fillMaxWidth(), enabled = !ui.busy) {
                    Text(if (ui.receipt == null) stringResource(R.string.renew_attach) else stringResource(R.string.renew_attached, ui.receiptName.ifBlank { "✓" }))
                }
                OutlinedTextField(phone, { phone = it.take(20) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.renew_phone)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.renew_note)) }, minLines = 2, maxLines = 4)
                Button({ Hub.submitRenew(d.deviceId, plan, phone, note) }, Modifier.fillMaxWidth(), enabled = !ui.busy && ui.receipt != null && ui.plans != null) { Text(stringResource(R.string.renew_send)) }
                if (ui.receipt == null) Text(stringResource(R.string.renew_need_receipt), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val RENEW_STATUSES = listOf("new" to R.string.renew_s_new, "approved" to R.string.renew_s_approved, "rejected" to R.string.renew_s_rejected)

/** The owner's list of renewal requests: open the receipt, then renew with one tap or reject with a reason. */
@Composable
internal fun RenewalsPanel() {
    val list by Hub.renewals.collectAsStateWithLifecycle()
    val busy by Hub.siteBusy.collectAsStateWithLifecycle()
    val pic by Hub.receiptPic.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf<String?>("new") }
    var rejecting by remember { mutableStateOf<RenewalRow?>(null) }
    var reason by remember { mutableStateOf("") }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    LaunchedEffect(filter) { Hub.loadRenewals(filter) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == null, { filter = null }, label = { Text(stringResource(R.string.order_all)) })
            for ((code, label) in RENEW_STATUSES) FilterChip(filter == code, { filter = code }, label = { Text(stringResource(label)) })
            TextButton({ Hub.loadRenewals(filter) }, enabled = !busy) { Text(stringResource(R.string.site_refresh)) }
        }
        val rows = list
        if (rows == null) Text(stringResource(R.string.site_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (rows.isEmpty()) Text(stringResource(R.string.renew_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows ?: emptyList(), key = { it.id }) { r ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("#${r.id}  ${r.name.ifBlank { r.licence }}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("${r.device}  ·  ${r.licence}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${r.plan}  ·  ${if (r.price % 1.0 == 0.0) r.price.toLong().toString() else r.price.toString()} ${r.currency}", fontSize = 15.sp)
                        listOf(r.phone, r.note).filter { it.isNotBlank() }.forEach { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text(format.format(Date(r.created)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.status != "new") Text(stringResource(RENEW_STATUSES.first { it.first == r.status }.second) + if (r.reply.isNotBlank()) ": ${r.reply}" else "", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ Hub.viewReceipt(r.id) }, enabled = r.hasReceipt) { Text(stringResource(R.string.renew_view_receipt)) }
                            if (r.status == "new") {
                                Button({ Hub.decideRenewal(r.id, true, "", filter) }) { Text(stringResource(R.string.renew_approve)) }
                                OutlinedButton({ reason = ""; rejecting = r }) { Text(stringResource(R.string.renew_reject)) }
                            }
                        }
                    }
                }
            }
        }
    }
    pic?.let { bmp ->
        AlertDialog(onDismissRequest = { Hub.closeReceipt() }, confirmButton = { TextButton({ Hub.closeReceipt() }) { Text(stringResource(R.string.cust_close)) } },
            text = { Image(bmp.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) })
    }
    rejecting?.let { r ->
        AlertDialog(onDismissRequest = { rejecting = null },
            title = { Text(stringResource(R.string.renew_reject)) },
            text = { OutlinedTextField(reason, { reason = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.renew_reason)) }, minLines = 2) },
            confirmButton = { TextButton({ Hub.decideRenewal(r.id, false, reason, filter); rejecting = null }) { Text(stringResource(R.string.renew_reject)) } },
            dismissButton = { TextButton({ rejecting = null }) { Text(stringResource(R.string.cust_close)) } })
    }
}

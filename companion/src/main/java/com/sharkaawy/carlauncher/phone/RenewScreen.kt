package com.sharkaawy.carlauncher.phone

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.BuildCircle
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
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
/** How many days before an annual licence ends a renewal can be asked for. */
private const val RENEW_WINDOW_DAYS = 30

internal fun needsRenewal(d: DeviceStatus): Boolean =
    d.status != DeviceStatus.OPEN && (d.graceReason == "expired" || (d.expiresMs in 1 until System.currentTimeMillis()) || d.status == DeviceStatus.LOCKED)

/** A short card on the activation page when the licence has ended: it points to the contact page where the renewal is asked for. */
@Composable
internal fun RenewHint(onTab: (Int) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.renew_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.renew_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({ onTab(9) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.req_open)) }
        }
    }
}

/**
 * On the activation page: one tap to ask for a licence. When this screen's licence has ended or was cancelled, a renewal request is sent
 * from here (plan, name, optional phone); when it never had one, the request form opens on the contact page with the screen ID filled in.
 */
@Composable
internal fun LicenceRequestCard(d: DeviceStatus, onTab: (Int) -> Unit) {
    val ui by Hub.renew.collectAsStateWithLifecycle()
    val acct by Hub.account.collectAsStateWithLifecycle()
    LaunchedEffect(d.deviceId) { Hub.loadRenew(d.deviceId) }
    val now = System.currentTimeMillis()
    val mine = acct.licenses.filter { it.device.equals(d.deviceId, ignoreCase = true) }
    val stillGood = mine.any { it.active && (!it.annual || it.expMs > now) }
    val hadOne = mine.isNotEmpty() || d.status == DeviceStatus.LICENSED || d.graceDaysLeft >= 0 || ui.state != null
    val ended = !stillGood && (needsRenewal(d) || d.graceDaysLeft >= 0 || mine.isNotEmpty())
    if (d.status == DeviceStatus.OPEN || stillGood || (!ended && d.status == DeviceStatus.LICENSED)) return
    val arabic = java.util.Locale.getDefault().language == "ar"
    val st = ui.state
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ended || hadOne) {
                var plan by remember { mutableStateOf("annual") }
                var name by remember(mine.firstOrNull()?.name) { mutableStateOf(mine.firstOrNull()?.name.orEmpty()) }
                var phone by remember { mutableStateOf("") }
                Text(stringResource(R.string.renew_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(if (mine.any { !it.active }) R.string.lic_req_cancelled else R.string.lic_req_ended), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (st?.status) {
                    "new" -> Text(stringResource(R.string.renew_waiting), fontSize = 15.sp, color = PhoneColors.amber)
                    "approved" -> Text(stringResource(R.string.renew_done), fontSize = 15.sp, color = PhoneColors.green)
                    "rejected" -> Text(stringResource(R.string.renew_rejected_note, st.reply.ifBlank { "-" }), fontSize = 15.sp, color = PhoneColors.red)
                }
                if (st?.status != "new") {
                    ui.plans?.let { plans ->
                        ChipFlow {
                            for (p in plans.plans) {
                                val cur = if (arabic) plans.currencyAr else plans.currencyEn
                                val price = if (p.price % 1.0 == 0.0) p.price.toLong().toString() else p.price.toString()
                                FilterChip(plan == p.id, { plan = p.id }, label = { Text("${if (arabic) p.ar else p.en}: $price $cur") })
                            }
                        }
                    } ?: Text(stringResource(R.string.renew_offline), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // The name the licence is registered under (the server checks it); filled in from the account when signed in.
                    OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.renew_name)) }, singleLine = true)
                    OutlinedTextField(phone, { phone = it.filter { c -> c in "+0123456789 ()-" }.take(20) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.renew_phone)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    val phoneOk = phone.isBlank() || Regex("^[+0-9 ()-]{7,20}$").matches(phone.trim())
                    Button({ Hub.submitRenew(d.deviceId, plan, name, phone, "") }, Modifier.fillMaxWidth(), enabled = !ui.busy && ui.plans != null && name.trim().length >= 2 && phoneOk) {
                        Text(stringResource(R.string.lic_req_renew_btn))
                    }
                }
            } else if (!BuildConfig.OWNER_TOOLS) {
                Text(stringResource(R.string.req_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.lic_req_new_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ Hub.contactPreset.value = false; onTab(9) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.lic_req_new_btn)) }
            }
        }
    }
}

/**
 * The customer's contact page: ask for a new licence or a renewal (plan, name, phone), or reach the owner by WhatsApp / e-mail.
 * No payment and no picture is sent here: the owner answers by contact and agrees the payment with the customer.
 */
@Composable
internal fun ContactTab(context: android.content.Context, onTab: (Int) -> Unit = {}) {
    val ui by Hub.renew.collectAsStateWithLifecycle()
    val device by Hub.device.collectAsStateWithLifecycle()
    val unit by Hub.unit.collectAsStateWithLifecycle()
    LaunchedEffect(unit?.host) { Hub.refreshDevice() }
    // Opened from the activation page's "request a licence" button: the new-licence form is already chosen.
    var renew by remember { mutableStateOf(Hub.contactPreset.value.also { Hub.contactPreset.value = null }) }
    var plan by remember { mutableStateOf("annual") }
    var part by remember { mutableStateOf(0) }
    var unitId by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var gov by remember { mutableStateOf(-1) }
    var wil by remember { mutableStateOf(-1) }
    var address by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val d = device
    val account by Hub.account.collectAsStateWithLifecycle()
    // What the app already knows: the paired screen's number, else the licence on the account; the name on that licence, else the account's.
    val known = account.licenses.firstOrNull { d != null && it.device.equals(d.deviceId, true) } ?: account.licenses.firstOrNull { it.active }
    LaunchedEffect(d?.deviceId, known?.id) {
        val id = d?.deviceId ?: known?.device.orEmpty()
        if (unitId.isBlank() && id.isNotBlank()) unitId = com.sharkaawy.carlauncher.shared.License.maskId(id)
        if (name.isBlank()) (known?.name?.takeIf { it.isNotBlank() } ?: account.user)?.let { name = it.take(80) }
        Hub.loadRenew(id)
    }
    val isRenew = renew ?: (d != null && needsRenewal(d))
    // A renewal is asked for only in the last 30 days of an annual licence (or after it ended); a lifetime licence needs none.
    val sameUnit = d != null && unitId.filter { it.isLetterOrDigit() }.equals(d.deviceId.filter { it.isLetterOrDigit() }, true)
    val ownLicence = account.licenses.firstOrNull { it.device.filter { c -> c.isLetterOrDigit() }.equals(unitId.filter { c -> c.isLetterOrDigit() }, true) }
    val endsMs = (if (sameUnit) d?.expiresMs?.takeIf { it > 0 } else null) ?: ownLicence?.takeIf { it.annual && it.active }?.expMs ?: 0L
    val lifetime = ownLicence != null && ownLicence.active && !ownLicence.annual
    val daysLeft = if (endsMs > 0) ((endsMs - System.currentTimeMillis()) / 86_400_000L).toInt() else -1
    // moving up to lifetime can be asked for at any time
    val tooEarly = isRenew && (lifetime || (plan != "life" && daysLeft > RENEW_WINDOW_DAYS))
    val arabic = java.util.Locale.getDefault().language == "ar"
    val st = ui.state
    val plans = ui.plans
    fun open(uri: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    val unitOk = com.sharkaawy.carlauncher.shared.License.isValidId(unitId)
    val phoneOk = Regex("^[+0-9 ()-]{7,20}$").matches(phone.trim())
    val shipping = !isRenew && part != 0
    val shipOk = !shipping || (gov >= 0 && wil >= 0 && address.trim().length >= 5)
    val canSend = !ui.busy && plans != null && !tooEarly && (if (isRenew) unitOk && name.trim().length >= 2 && (phone.isBlank() || phoneOk) else (unitId.isEmpty() || unitOk) && name.trim().length >= 2 && city.trim().length >= 2 && phoneOk && shipOk)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.contact_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        // The quickest way to reach the owner: a question or a technical problem goes as the first message of the chat,
        // tagged with its kind (a problem also carries the app and phone versions); the answer comes back there.
        item { AskCard(onTab, plans?.whatsapp.orEmpty().filter { it.isDigit() }, plans?.email.orEmpty().trim(), ::open) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.req_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!isRenew, { renew = false }, label = { Text(stringResource(R.string.req_new)) })
                        FilterChip(isRenew, { renew = true }, label = { Text(stringResource(R.string.req_renew)) })
                    }
                    if (isRenew && st != null) when (st.status) {
                        "new" -> Text(stringResource(R.string.renew_waiting), fontSize = 15.sp, color = PhoneColors.amber)
                        "approved" -> Text(stringResource(R.string.renew_done), fontSize = 15.sp, color = PhoneColors.green)
                        "rejected" -> Text(stringResource(R.string.renew_rejected_note, st.reply.ifBlank { "-" }), fontSize = 15.sp, color = PhoneColors.red)
                    }
                    Text(stringResource(if (isRenew) R.string.req_hint_renew else R.string.req_hint_new), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (isRenew && lifetime) Text(stringResource(R.string.renew_lifetime), fontSize = 15.sp, color = PhoneColors.green)
                    else if (tooEarly) Text(stringResource(R.string.renew_too_early, daysLeft, daysLeft - RENEW_WINDOW_DAYS), fontSize = 15.sp, color = PhoneColors.amber)
                    else if (isRenew && daysLeft >= 0) Text(stringResource(R.string.renew_days_left, daysLeft), fontSize = 14.sp, color = PhoneColors.amber)
                    if (plans == null) Text(stringResource(R.string.renew_offline), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else ChipFlow {
                        for (p in plans.plans) {
                            val cur = if (arabic) plans.currencyAr else plans.currencyEn
                            val price = if (p.price % 1.0 == 0.0) p.price.toLong().toString() else p.price.toString()
                            FilterChip(plan == p.id, { plan = p.id }, label = { Text("${if (arabic) p.ar else p.en}: $price $cur") })
                        }
                    }
                    if (!isRenew && plans != null && plans.parts.isNotEmpty()) {
                        Text(stringResource(R.string.contact_part), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        ChipFlow {
                            FilterChip(part == 0, { part = 0 }, label = { Text(stringResource(R.string.contact_no_part)) })
                            for (x in plans.parts) {
                                val cur = if (arabic) plans.currencyAr else plans.currencyEn
                                val price = if (x.price % 1.0 == 0.0) x.price.toLong().toString() else x.price.toString()
                                FilterChip(part == x.id, { part = x.id }, label = { Text("${if (arabic) x.ar else x.en} +$price $cur") })
                            }
                        }
                        plans.parts.firstOrNull { it.id == part }?.let { x ->
                            if (x.inStock) Text(stringResource(R.string.part_in_stock), fontSize = 13.sp, color = PhoneColors.green)
                            else Text(stringResource(R.string.part_wait, x.lead), fontSize = 13.sp, color = PhoneColors.amber)
                        }
                    }
                    OutlinedTextField(unitId, { unitId = com.sharkaawy.carlauncher.shared.License.maskId(it) }, Modifier.fillMaxWidth(), label = { Text(stringResource(if (isRenew) R.string.req_unit else R.string.req_unit_opt)) }, singleLine = true, isError = unitId.isNotEmpty() && !unitOk, keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters))
                    OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text(stringResource(if (isRenew) R.string.renew_name else R.string.req_name)) }, singleLine = true)
                    if (!isRenew) OutlinedTextField(city, { city = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.req_city)) }, singleLine = true)
                    if (shipping && plans != null && plans.places.isNotEmpty()) {
                        Text(stringResource(R.string.req_ship), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        PickBox(stringResource(R.string.req_gov), plans.places.getOrNull(gov)?.let { if (arabic) it.ar else it.en }.orEmpty(), plans.places.map { if (arabic) it.ar else it.en }) { gov = it; wil = -1 }
                        PickBox(stringResource(R.string.req_wil), plans.places.getOrNull(gov)?.wilayats?.getOrNull(wil)?.let { if (arabic) it.first else it.second }.orEmpty(),
                            plans.places.getOrNull(gov)?.wilayats?.map { if (arabic) it.first else it.second }.orEmpty()) { wil = it }
                        OutlinedTextField(address, { address = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.req_address)) }, minLines = 2, maxLines = 4)
                    }
                    OutlinedTextField(phone, { phone = it.filter { c -> c in "+0123456789 ()-" }.take(20) }, Modifier.fillMaxWidth(), label = { Text(stringResource(if (isRenew) R.string.renew_phone else R.string.req_phone)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.renew_note)) }, minLines = 2, maxLines = 4)
                    Button({ if (isRenew) Hub.submitRenew(unitId.trim(), plan, name, phone, note) else Hub.submitNewLicence(unitId, plan, name, phone, note, part, city, gov, wil, address) }, Modifier.fillMaxWidth(), enabled = canSend) {
                        Text(stringResource(if (isRenew) R.string.renew_send else R.string.req_send_new))
                    }
                    Text(stringResource(R.string.req_agree), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ open(Hub.siteUrl(if (arabic) "/policies" else "/en/policies")) }) { Text(stringResource(R.string.req_policies)) }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.contact_us), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    val digits = plans?.whatsapp.orEmpty().filter { it.isDigit() }
                    val mail = plans?.email.orEmpty().trim()
                    if (digits.length < 8 && mail.isBlank()) Text(stringResource(R.string.contact_none), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (digits.length >= 8) Button({ open("https://wa.me/$digits") }) { Text(stringResource(R.string.order_whatsapp)) }
                        if (mail.isNotBlank()) OutlinedButton({ open("mailto:$mail") }) { Text(stringResource(R.string.contact_email)) }
                    }
                    OutlinedButton({ open(Hub.siteUrl("/")) }) { Text(stringResource(R.string.contact_site)) }
                }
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
        FilterBar(busy, { Hub.loadRenewals(filter) }) {
            FilterChip(filter == null, { filter = null }, label = { Text(stringResource(R.string.order_all)) })
            for ((code, label) in RENEW_STATUSES) FilterChip(filter == code, { filter = code }, label = { Text(stringResource(label)) })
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
                            if (r.hasReceipt) OutlinedButton({ Hub.viewReceipt(r.id) }) { Text(stringResource(R.string.renew_view_receipt)) }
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

/** A question or a technical problem: its kind, the words, and send; it opens the chat where the message goes and the answer comes. */
@Composable
private fun AskCard(onTab: (Int) -> Unit, whatsapp: String, mail: String, open: (String) -> Unit) {
    var tech by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    val ask by ChatHub.ask.collectAsStateWithLifecycle()
    val tagQ = stringResource(R.string.ask_tag_question)
    val tagT = stringResource(R.string.ask_tag_tech)
    val appV = stringResource(R.string.ask_app_v, BuildConfig.VERSION_NAME)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.ask_title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!tech, { tech = false }, label = { Text(stringResource(R.string.ask_question)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, Modifier.size(18.dp)) })
                FilterChip(tech, { tech = true }, label = { Text(stringResource(R.string.ask_tech)) },
                    leadingIcon = { Icon(Icons.Rounded.BuildCircle, null, Modifier.size(18.dp)) })
            }
            Text(stringResource(if (tech) R.string.ask_hint_tech else R.string.ask_hint_question), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                text, { text = it.take(1000); ChatHub.clearAsk() }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(if (tech) R.string.ask_field_tech else R.string.ask_field_question)) }, minLines = 3, maxLines = 6,
            )
            val sending = ask is ChatHub.Ask.Sending
            Button(
                {
                    val tail = if (tech) "\n—\n$appV · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}" else ""
                    ChatHub.askFromContact("【" + (if (tech) tagT else tagQ) + "】\n" + text.trim() + tail)
                },
                Modifier.fillMaxWidth(), enabled = text.trim().length >= 3 && !sending,
            ) { Text(stringResource(if (sending) R.string.ask_sending else R.string.ask_send)) }
            // the text is cleared only once it has really gone
            LaunchedEffect(ask) { if (ask is ChatHub.Ask.Sent) text = "" }
            when (val a = ask) {
                is ChatHub.Ask.Sent -> Text(stringResource(R.string.ask_sent), fontSize = 15.sp, color = PhoneColors.green)
                is ChatHub.Ask.Off -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.ask_off), fontSize = 15.sp, color = PhoneColors.amber)
                    if (a.note.isNotBlank()) Text(a.note, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (whatsapp.length >= 8) Button({ open("https://wa.me/$whatsapp?text=" + android.net.Uri.encode(text.trim())) }) { Text(stringResource(R.string.order_whatsapp)) }
                        if (mail.isNotBlank()) OutlinedButton({ open("mailto:$mail?body=" + android.net.Uri.encode(text.trim())) }) { Text(stringResource(R.string.contact_email)) }
                    }
                }
                is ChatHub.Ask.Blocked -> Text(stringResource(R.string.chat_blocked), fontSize = 15.sp, color = PhoneColors.red)
                is ChatHub.Ask.Slow -> Text(stringResource(R.string.chat_slow), fontSize = 15.sp, color = PhoneColors.amber)
                is ChatHub.Ask.Offline -> Text(stringResource(R.string.ask_failed), fontSize = 15.sp, color = PhoneColors.red)
                else -> {}
            }
            if (ask !is ChatHub.Ask.Off) TextButton({ onTab(15) }, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.chat_open)) }
        }
    }
}

package com.sharkaawy.carlauncher.phone

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

/** One editable page text, as the server describes it: the section it belongs to, the path that names it, a label, and whether it is a long text. */
data class SiteField(val section: String, val path: String, val label: String, val long: Boolean)

/** A plan's two prices (kept as text while they are typed). */
data class SitePlan(val id: String, val name: String, val software: String, val withPart: String)

/** A part that can be ordered with a licence, as typed in the owner's form (numbers kept as text while typed). id 0 = a new one the server will number. */
data class SitePart(val id: Int, val ar: String, val en: String, val price: String, val stock: String, val lead: String)

/** The website's settings now: the prices and contact, every editable text per language, and which of them were changed from the default. */
data class SiteState(
    val demo: Boolean, val curAr: String, val curEn: String, val whatsapp: String, val email: String, val plans: List<SitePlan>, val parts: List<SitePart>,
    val fields: List<SiteField>, val texts: Map<String, Map<String, String>>, val custom: Map<String, Set<String>>,
) {
    companion object {
        private fun num(d: Double): String = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()

        fun parse(j: JSONObject): SiteState {
            val s = j.getJSONObject("site")
            val pa = s.getJSONArray("plans")
            val plans = (0 until pa.length()).map { val p = pa.getJSONObject(it); SitePlan(p.getString("id"), p.optString("name"), num(p.optDouble("software")), num(p.optDouble("withPart"))) }
            val pta = s.optJSONArray("parts")
            val parts = if (pta == null) emptyList() else (0 until pta.length()).map { val p = pta.getJSONObject(it); SitePart(p.optInt("id"), p.optString("ar"), p.optString("en"), num(p.optDouble("price")), p.optInt("stock").toString(), p.optInt("lead").toString()) }
            val fa = j.getJSONArray("fields")
            val fields = (0 until fa.length()).map { val f = fa.getJSONObject(it); SiteField(f.getString("section"), f.getString("path"), f.getString("label"), f.optBoolean("long")) }
            val texts = HashMap<String, Map<String, String>>()
            val custom = HashMap<String, Set<String>>()
            for (lang in listOf("ar", "en")) {
                val t = j.getJSONObject("texts").getJSONObject(lang)
                texts[lang] = fields.associate { it.path to t.optString(it.path) }
                val c = j.getJSONObject("custom").getJSONArray(lang)
                custom[lang] = (0 until c.length()).map { c.getString(it) }.toSet()
            }
            val cur = s.getJSONObject("currency")
            return SiteState(s.optBoolean("demo"), cur.optString("ar"), cur.optString("en"), s.optString("whatsapp"), s.optString("email"), plans, parts, fields, texts, custom)
        }
    }
}

/** An order that came in from the website. */
data class OrderRow(val id: Long, val created: Long, val name: String, val phone: String, val email: String, val city: String, val plan: String, val partName: String, val price: Double, val currency: String, val device: String, val note: String, val status: String) {
    companion object {
        fun parseAll(j: JSONObject): List<OrderRow> {
            val a = j.getJSONArray("orders")
            return (0 until a.length()).map {
                val o = a.getJSONObject(it)
                OrderRow(o.getLong("id"), o.optLong("created"), o.optString("name"), o.optString("phone"), o.optString("email"), o.optString("city"), o.optString("plan"),
                    o.optString("partName"), o.optDouble("price"), o.optString("currency"), o.optString("device"), o.optString("note"), o.optString("status", "new"))
            }
        }
    }
}

/** A renewal request from a customer's screen (the receipt picture is fetched separately when opened). */
data class RenewalRow(val id: Long, val created: Long, val device: String, val licence: String, val name: String, val plan: String, val price: Double, val currency: String, val phone: String, val note: String, val status: String, val reply: String, val hasReceipt: Boolean) {
    companion object {
        fun parseAll(j: JSONObject): List<RenewalRow> {
            val a = j.getJSONArray("requests")
            return (0 until a.length()).map {
                val o = a.getJSONObject(it)
                RenewalRow(o.getLong("id"), o.optLong("created"), o.optString("device"), o.optString("licence"), o.optString("name"), o.optString("plan"), o.optDouble("price"), o.optString("currency"),
                    o.optString("phone"), o.optString("note"), o.optString("status", "new"), o.optString("reply"), o.optInt("rsize") > 0)
            }
        }
    }
}

private val ORDER_STATUSES = listOf("new" to R.string.order_new, "contacted" to R.string.order_contacted, "confirmed" to R.string.order_confirmed, "done" to R.string.order_done, "cancelled" to R.string.order_cancelled)

/** One of the owner's website pages, chosen in the side menu: 0 orders, 1 renewals, 2 prices and contact, 3 page texts. */
@Composable
internal fun SiteTab(part: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val failure by Hub.siteError.collectAsStateWithLifecycle()
        failure?.let { Text(stringResource(R.string.site_load_failed, it), color = MaterialTheme.colorScheme.error) }
        when (part) {
            0 -> OrdersPanel()
            1 -> RenewalsPanel()
            2 -> PricesPanel()
            else -> TextsPanel()
        }
    }
}

private fun orderColor(status: String) = when (status) {
    "new" -> Color(0xFF64B5F6); "contacted" -> Color(0xFFFFD740); "confirmed" -> Color(0xFFB388FF)
    "done" -> Color(0xFF69F0AE); else -> Color(0xFFFF8A80)
}

@Composable
private fun orderStatusName(status: String) = stringResource(ORDER_STATUSES.firstOrNull { it.first == status }?.second ?: R.string.order_new)

@Composable
private fun orderPlan(o: OrderRow): String {
    val plan = when (o.plan) { "annual" -> stringResource(R.string.cust_type_annual); "life" -> stringResource(R.string.order_plan_life); else -> o.plan }
    return if (o.partName.isNotBlank()) "$plan + ${o.partName}" else plan
}

private fun orderPrice(o: OrderRow) = String.format(java.util.Locale.US, "%.3f", o.price).trimEnd('0').trimEnd('.') + " " + o.currency

/** The orders from the website: a short card each (who, what, how much, its state); a tap opens the details with the actions. */
@Composable
private fun OrdersPanel() {
    val orders by Hub.orders.collectAsStateWithLifecycle()
    val busy by Hub.siteBusy.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<OrderRow?>(null) }
    LaunchedEffect(filter) { Hub.loadOrders(filter) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == null, { filter = null }, label = { Text(stringResource(R.string.order_all)) })
                for ((code, label) in ORDER_STATUSES) FilterChip(filter == code, { filter = code }, label = { Text(stringResource(label)) })
            }
            androidx.compose.material3.IconButton({ Hub.loadOrders(filter) }, enabled = !busy) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Refresh, stringResource(R.string.site_refresh))
            }
        }
        val list = orders
        if (list == null) Text(stringResource(R.string.site_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (list.isEmpty()) Text(stringResource(R.string.order_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list ?: emptyList(), key = { it.id }) { o -> OrderCard(o) { opened = o } }
        }
    }
    opened?.let { o -> OrderSheet(o, onStatus = { code -> Hub.setOrderStatus(o.id, code, filter); opened = o.copy(status = code) }) { opened = null } }
}

@Composable
private fun OrderCard(o: OrderRow, onOpen: () -> Unit) {
    val c = orderColor(o.status)
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(start = 0.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            // The state's colour as a strip on the leading edge, readable at a glance down the list.
            androidx.compose.foundation.layout.Box(Modifier.padding(vertical = 14.dp).size(width = 4.dp, height = 56.dp).clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(c))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("#${o.id}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(o.name.ifBlank { o.phone }, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    StatePill(orderStatusName(o.status), c)
                }
                Text(orderPlan(o) + "  ·  " + orderPrice(o), fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    listOf(o.city, android.text.format.DateUtils.getRelativeTimeSpanString(o.created).toString()).filter { it.isNotBlank() }.joinToString("  ·  "),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One order in full: the customer's details (phone and e-mail open the dialer and mail), call / WhatsApp, and its state, changed after a confirm. */
@Composable
private fun OrderSheet(o: OrderRow, onStatus: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    var pending by remember { mutableStateOf<String?>(null) }
    val digits = o.phone.filter { it.isDigit() }
    fun open(i: Intent) { runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    val dial: () -> Unit = { open(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + o.phone.filter { it.isDigit() || it == '+' }))) }
    DetailSheet(onClose) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.order_number, o.id), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(o.name.ifBlank { o.phone }, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            StatePill(orderStatusName(o.status), orderColor(o.status))
        }
        // What was ordered and what it costs.
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(orderPlan(o), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(format.format(Date(o.created)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(orderPrice(o), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Orange1)
            }
        }
        SheetTitle(stringResource(R.string.order_customer))
        Column {
            InfoLine(androidx.compose.material.icons.Icons.Rounded.Call, stringResource(R.string.order_phone), o.phone, dial)
            InfoLine(androidx.compose.material.icons.Icons.Rounded.Email, stringResource(R.string.order_email), o.email) { open(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:" + o.email))); Unit }
            InfoLine(androidx.compose.material.icons.Icons.Rounded.Place, stringResource(R.string.order_city), o.city)
            InfoLine(androidx.compose.material.icons.Icons.Rounded.PhoneAndroid, stringResource(R.string.order_device), o.device)
            InfoLine(androidx.compose.material.icons.Icons.Rounded.Notes, stringResource(R.string.order_note), o.note)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(dial, Modifier.weight(1f)) { Text(stringResource(R.string.order_call)) }
            Button({ open(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/$digits"))) }, Modifier.weight(1f), enabled = digits.length >= 8) { Text(stringResource(R.string.order_whatsapp)) }
        }
        SheetTitle(stringResource(R.string.order_state))
        ChipFlow {
            for ((code, label) in ORDER_STATUSES) FilterChip(o.status == code, { if (o.status != code) pending = code }, label = { Text(stringResource(label)) })
        }
        Spacer(Modifier.height(4.dp))
    }
    pending?.let { code ->
        ConfirmDialog(
            stringResource(R.string.order_change_title),
            stringResource(R.string.order_change_body, o.id, orderStatusName(o.status), orderStatusName(code)),
            stringResource(R.string.inst_confirm), danger = code == "cancelled",
            onConfirm = { onStatus(code) }, onClose = { pending = null },
        )
    }
}

@Composable
private fun PricesPanel() {
    val site by Hub.site.collectAsStateWithLifecycle()
    val busy by Hub.siteBusy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { Hub.loadSite() }
    val s = site
    if (s == null) { Text(stringResource(R.string.site_loading), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    var demo by remember(s) { mutableStateOf(s.demo) }
    var curAr by remember(s) { mutableStateOf(s.curAr) }
    var curEn by remember(s) { mutableStateOf(s.curEn) }
    var wa by remember(s) { mutableStateOf(s.whatsapp) }
    var mail by remember(s) { mutableStateOf(s.email) }
    val prices = remember(s) { mutableStateMapOf<String, String>().also { m -> s.plans.forEach { m[it.id + ".s"] = it.software } } }
    val parts = remember(s) { mutableStateListOf<SitePart>().also { it.addAll(s.parts) } }
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.site_demo), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.site_demo_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(demo, { demo = it })
                }
            }
        }
        items(s.plans, key = { it.id }) { p ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(p.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(prices[p.id + ".s"].orEmpty(), { prices[p.id + ".s"] = it.take(10) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.site_price_without)) }, keyboardOptions = decimal, singleLine = true)
                }
            }
        }
        item { Text(stringResource(R.string.parts_title), fontSize = 18.sp, fontWeight = FontWeight.Bold); Text(stringResource(R.string.parts_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        itemsIndexed(parts) { i, x ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(x.ar, { parts[i] = x.copy(ar = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.part_name_ar)) }, singleLine = true)
                    OutlinedTextField(x.en, { parts[i] = x.copy(en = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.part_name_en)) }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(x.price, { parts[i] = x.copy(price = it.take(10)) }, Modifier.weight(1f), label = { Text(stringResource(R.string.part_price)) }, keyboardOptions = decimal, singleLine = true)
                        OutlinedTextField(x.stock, { parts[i] = x.copy(stock = it.take(6)) }, Modifier.weight(1f), label = { Text(stringResource(R.string.part_stock)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        OutlinedTextField(x.lead, { parts[i] = x.copy(lead = it.take(3)) }, Modifier.weight(1f), label = { Text(stringResource(R.string.part_lead)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    }
                    val n = x.stock.toIntOrNull()
                    if (n != null) Text(stringResource(if (n > 0) R.string.part_state_in else R.string.part_state_out, if (n > 0) n else -n), fontSize = 13.sp,
                        color = if (n > 0) Color(0xFF69F0AE) else Color(0xFFFFD740))
                    TextButton({ parts.removeAt(i) }) { Text(stringResource(R.string.part_remove)) }
                }
            }
        }
        item { OutlinedButton({ if (parts.size < 12) parts.add(SitePart(0, "", "", "0", "0", "7")) }, Modifier.fillMaxWidth(), enabled = parts.size < 12) { Text(stringResource(R.string.part_add)) } }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(curAr, { curAr = it.take(12) }, Modifier.weight(1f), label = { Text(stringResource(R.string.site_cur_ar)) }, singleLine = true)
                        OutlinedTextField(curEn, { curEn = it.take(12) }, Modifier.weight(1f), label = { Text(stringResource(R.string.site_cur_en)) }, singleLine = true)
                    }
                    OutlinedTextField(wa, { wa = it.take(20) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.site_whatsapp)) }, supportingText = { Text(stringResource(R.string.site_whatsapp_hint)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    OutlinedTextField(mail, { mail = it.take(120) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.site_email)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true)
                }
            }
        }
        item {
            val badParts = parts.any { x -> (x.ar.isBlank() && x.en.isBlank()) || x.price.toDoubleOrNull()?.let { it < 0 } != false || x.stock.toIntOrNull() == null || x.lead.toIntOrNull()?.let { it in 0..365 } != true }
            val bad = badParts || s.plans.any { p -> prices[p.id + ".s"]?.toDoubleOrNull()?.let { v -> v < 0 } != false }
            Button({
                val o = JSONObject().put("demo", demo).put("whatsapp", wa.trim()).put("email", mail.trim())
                    .put("currency", JSONObject().put("ar", curAr.trim()).put("en", curEn.trim()))
                val arr = org.json.JSONArray()
                s.plans.forEach { p -> arr.put(JSONObject().put("id", p.id).put("software", prices[p.id + ".s"]!!.toDouble())) }
                o.put("plans", arr)
                val pa = org.json.JSONArray()
                parts.forEach { x -> pa.put(JSONObject().put("id", x.id).put("ar", x.ar.trim()).put("en", x.en.trim()).put("price", x.price.toDouble()).put("stock", x.stock.toInt()).put("lead", x.lead.toInt())) }
                o.put("parts", pa)
                Hub.saveSite(o, emptyMap())
            }, Modifier.fillMaxWidth(), enabled = !busy && !bad) { Text(stringResource(R.string.site_save)) }
            if (bad) Text(stringResource(R.string.site_bad_prices), fontSize = 13.sp, color = Color(0xFFFFD740))
        }
    }
}

@Composable
private fun TextsPanel() {
    val site by Hub.site.collectAsStateWithLifecycle()
    val busy by Hub.siteBusy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { Hub.loadSite() }
    val s = site
    if (s == null) { Text(stringResource(R.string.site_loading), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    var lang by remember { mutableStateOf("ar") }
    var section by remember { mutableStateOf(s.fields.first().section) }
    val sections = remember(s) { s.fields.map { it.section }.distinct() }
    // What was typed and not saved yet: "ar|hero1" -> text. A box that matches what the server has is not a change.
    val edits = remember(s) { mutableStateMapOf<String, String>() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipFlow {
            for ((code, label) in listOf("ar" to "العربية", "en" to "English")) FilterChip(lang == code, { lang = code }, label = { Text(label) })
        }
        ChipFlow {
            for (sec in sections) FilterChip(section == sec, { section = sec }, label = { Text(sec) })
        }
        val changed = edits.filter { (k, v) -> s.texts[k.substringBefore('|')]?.get(k.substringAfter('|')) != v }
        Button({
            val by = HashMap<String, MutableMap<String, String>>()
            for ((k, v) in changed) by.getOrPut(k.substringBefore('|')) { HashMap() }[k.substringAfter('|')] = v
            Hub.saveSite(null, by)
        }, Modifier.fillMaxWidth(), enabled = !busy && changed.isNotEmpty()) { Text(stringResource(R.string.site_save_texts, changed.size)) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(s.fields.filter { it.section == section }, key = { lang + it.path }) { f ->
                val key = lang + "|" + f.path
                val shown = edits[key] ?: s.texts[lang]?.get(f.path).orEmpty()
                val custom = s.custom[lang]?.contains(f.path) == true
                Column {
                    OutlinedTextField(shown, { edits[key] = it.take(600) }, Modifier.fillMaxWidth(), label = { Text(f.label) }, minLines = if (f.long) 3 else 1, maxLines = if (f.long) 8 else 2,
                        supportingText = if (custom) ({ Text(stringResource(R.string.site_edited)) }) else null)
                    if (custom || edits.containsKey(key)) TextButton({ if (custom) edits[key] = "" else edits.remove(key) }) { Text(stringResource(R.string.site_default)) }
                }
            }
        }
    }
}

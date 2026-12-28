package com.sharkaawy.carlauncher.phone

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.LocalCarWash
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.shared.GDoc
import com.sharkaawy.carlauncher.shared.GEntry
import com.sharkaawy.carlauncher.shared.GReminder
import com.sharkaawy.carlauncher.shared.GState
import com.sharkaawy.carlauncher.shared.Garage
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

private val GBad: Color get() = PhoneColors.red
private val GWarn = Color(0xFFFFB74D)
private val GGood: Color get() = PhoneColors.green

private fun catIcon(id: String): ImageVector = when (id) {
    "fuel" -> Icons.Rounded.LocalGasStation; "maint" -> Icons.Rounded.Build; "repair" -> Icons.Rounded.Handyman; "tires" -> Icons.Rounded.RadioButtonUnchecked
    "oil" -> Icons.Rounded.WaterDrop; "parts" -> Icons.Rounded.Settings; "insurance" -> Icons.Rounded.Shield; "fees" -> Icons.Rounded.Receipt
    "wash" -> Icons.Rounded.LocalCarWash; else -> Icons.Rounded.MoreHoriz
}

private fun docIcon(kind: String): ImageVector = when (kind) {
    "insurance" -> Icons.Rounded.Shield; "registration" -> Icons.Rounded.Description; "license" -> Icons.Rounded.Badge; "inspection" -> Icons.Rounded.VerifiedUser
    else -> Icons.Rounded.Description
}

private fun fmtDate(ms: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

/** The number of reminders waiting, for the badge in the side menu. */
@Composable
internal fun garageReminderCount(): Int {
    val data by GarageStore.data.collectAsStateWithLifecycle()
    return Garage.reminders(data, System.currentTimeMillis()).size
}

/** The car's book: spending by category with a ring chart, the expense list, the documents with their end dates and the invoices with warranties. Kept on the phone only. */
@Composable
internal fun GarageTab() {
    val data by GarageStore.data.collectAsStateWithLifecycle()
    val curSetting by Hub.currency.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    // The pages, swiped right and left or picked from the tabs. The fuel page (4) sits second: its id comes after the others so the older ones keep theirs.
    val order = listOf(0 to R.string.garage_sub_overview, 4 to R.string.garage_sub_fuel, 1 to R.string.garage_sub_log, 2 to R.string.garage_sub_docs, 3 to R.string.garage_sub_war)
    val pager = androidx.compose.foundation.pager.rememberPagerState { order.size }
    val pagerScope = androidx.compose.runtime.rememberCoroutineScope()
    val sub = order[pager.currentPage].first
    var period by remember { mutableStateOf(0) }
    var entry by remember { mutableStateOf<GEntry?>(null) }
    var doc by remember { mutableStateOf<GDoc?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val cur = curSetting.ifBlank { stringResource(R.string.garage_cur_default) }
    val reminders = Garage.reminders(data, now)
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    entry?.let { e ->
        EntryDialog(e, data.entries.any { it.id == e.id }, cur, onView = { viewing = it }) { entry = null }
    }
    doc?.let { d ->
        DocDialog(d, data.docs.any { it.id == d.id }, onView = { viewing = it }, onSaved = {
            // The first date saved is the moment to ask for the permission to remind (Android 13 and later).
            if (Build.VERSION.SDK_INT >= 33) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }) { doc = null }
    }
    viewing?.let { PhotoViewer(it) { viewing = null } }

    if (settingsOpen) {
        CarSettingsPage { settingsOpen = false }
        return
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Scrollable so every name shows in full; a small number beside the papers that need a look.
            androidx.compose.material3.ScrollableTabRow(pager.currentPage, containerColor = Color.Transparent, edgePadding = 0.dp) {
                order.forEachIndexed { i, (id, r) ->
                    Tab(pager.currentPage == i, { pagerScope.launch { pager.animateScrollToPage(i) } }, text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(r), fontSize = 14.sp, maxLines = 1)
                            val n = if (id == 2) reminders.count { it.doc } else if (id == 3) reminders.count { !it.doc } else 0
                            if (n > 0) Box(Modifier.padding(start = 6.dp).size(18.dp).background(PhoneColors.amber, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                                Text(n.toString(), fontSize = 11.sp, color = Color(0xFF1A1A2E), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                            }
                        }
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            // Without an activated screen the log can be read and browsed, but nothing new is added.
            val licensed by Hub.licensed.collectAsStateWithLifecycle()
            if (!licensed) { LockedNote(R.string.lock_garage_note); Spacer(Modifier.height(8.dp)) }
            androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 0, verticalAlignment = Alignment.Top) { page ->
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (order[page].first) {
                    0 -> {
                        item { Reminders(reminders, data.docs.isEmpty()) }
                        item { Text(stringResource(R.string.garage_privacy), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        item {
                            ChipFlow {
                                listOf(R.string.garage_period_all, R.string.garage_period_year, R.string.garage_period_month).forEachIndexed { i, r ->
                                    FilterChip(period == i, { period = i }, { Text(stringResource(r)) })
                                }
                            }
                        }
                        val cal = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
                        val from = when (period) {
                            1 -> cal.apply { set(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
                            2 -> cal.apply { set(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
                            else -> 0L
                        }
                        val parts = Garage.byCategory(data.entries, from)
                        val total = parts.sumOf { it.second }
                        if (parts.isEmpty()) item { Text(stringResource(R.string.garage_empty_exp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        else {
                            item { Card(Modifier.fillMaxWidth()) { Donut(parts, total, cur, Modifier.fillMaxWidth().padding(16.dp)) } }
                            item { Card(Modifier.fillMaxWidth()) { Column { parts.forEach { (c, v) -> CategoryRow(c, v, total, cur) }; TotalRow(total, cur) } } }
                            val l100 = Garage.litersPer100(data.entries)
                            val cpk = Garage.costPerKm(data.entries)
                            if (l100 != null || cpk != null) item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (l100 != null) StatCard(R.string.garage_l100, stringResource(R.string.garage_l100_fmt, String.format(java.util.Locale.US, "%.1f", l100)), Modifier.weight(1f))
                                    if (cpk != null) StatCard(R.string.garage_cpk, Garage.money(cpk) + " " + cur, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    4 -> {
                        // Everything about fuel in one place: the settings shared with the unit, a fill-up, and the fill-ups so far.
                        item {
                            // The settings live on their own page; here only what they are, and a tap to change them.
                            val cs by Hub.carSet.collectAsStateWithLifecycle()
                            val price by Hub.fuelPrice.collectAsStateWithLifecycle()
                            Card(Modifier.fillMaxWidth().clickable { settingsOpen = true }) {
                                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Rounded.Settings, null, tint = OnOrange)
                                    Column(Modifier.weight(1f)) {
                                        Text(stringResource(R.string.car_settings_title), fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                        Text(
                                            listOfNotNull(
                                                price?.let { Garage.money(it.toDouble()) + " " + cur + "/L" },
                                                cs.odoNow?.let { stringResource(R.string.garage_odo_short, it.toLong()) },
                                                cs.tank?.let { "$it L" },
                                            ).joinToString("  ·  ").ifEmpty { stringResource(R.string.garage_settings_unset) },
                                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                        )
                                    }
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        item {
                            Button({ if (Hub.requireLicence()) entry = GEntry(GarageStore.newId(), now, "fuel", 0.0) }, Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.LocalGasStation, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.garage_add_fuel))
                            }
                        }
                        val fills = data.entries.filter { it.cat == "fuel" }
                        val l100 = Garage.litersPer100(data.entries)
                        // Fuel only here: the overview's cost per km counts every expense.
                        val cpk = Garage.fuelCostPerKm(data.entries)
                        if (l100 != null || cpk != null) item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (l100 != null) StatCard(R.string.garage_l100, stringResource(R.string.garage_l100_fmt, String.format(java.util.Locale.US, "%.1f", l100)), Modifier.weight(1f))
                                if (cpk != null) StatCard(R.string.garage_fuel_cpk, Garage.money(cpk) + " " + cur, Modifier.weight(1f))
                            }
                        }
                        if (fills.isEmpty()) item { Text(stringResource(R.string.garage_empty_fuel), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(fills, key = { it.id }) { e -> EntryRow(e, cur, { entry = e }, { viewing = it }) }
                    }
                    1 -> {
                        if (data.entries.isEmpty()) item { Text(stringResource(R.string.garage_empty_exp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(data.entries, key = { it.id }) { e -> EntryRow(e, cur, { entry = e }, { viewing = it }) }
                    }
                    2 -> {
                        if (data.docs.isEmpty()) item { Text(stringResource(R.string.garage_empty_docs), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(data.docs, key = { it.id }) { d -> DocRow(d, now, { doc = d }, { viewing = it }) }
                        // The usual papers that are not there yet, one tap to add each.
                        val missing = Garage.DOC_KINDS.filter { k -> k != "other" && data.docs.none { it.kind == k } }
                        if (missing.isNotEmpty()) item {
                            ChipFlow {
                                missing.forEach { k ->
                                    androidx.compose.material3.AssistChip({ if (Hub.requireLicence()) doc = GDoc(GarageStore.newId(), k, "", now + 30 * Garage.DAY) }, { Text("+ " + docLabel(ctx, k, "")) })
                                }
                            }
                        }
                    }
                    else -> {
                        val inv = data.entries.filter { it.photo != null || it.warrantyEnd != null || it.cat == "parts" }
                        if (inv.isEmpty()) item { Text(stringResource(R.string.garage_empty_war), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(inv, key = { it.id }) { e -> EntryRow(e, cur, { entry = e }, { viewing = it }, showWarranty = true) }
                    }
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
            }
        }
        FloatingActionButton(
            {
                if (!Hub.requireLicence()) Unit
                else if (sub == 2) doc = GDoc(GarageStore.newId(), "insurance", "", now + 365 * Garage.DAY)
                else entry = GEntry(GarageStore.newId(), now, if (sub == 3) "parts" else "fuel", 0.0)
            },
            Modifier.align(Alignment.BottomEnd).padding(bottom = 16.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            containerColor = if (PhoneLook.light) androidx.compose.ui.graphics.Color(0xFFFFFFFF) else androidx.compose.ui.graphics.Color(0xFF4A3F78), contentColor = OnOrange,
        ) { Icon(Icons.Rounded.Add, stringResource(if (sub == 2) R.string.garage_add_doc else R.string.garage_add_exp)) }
    }
}

/** The car settings on a page of their own: the odometer reading when the count began (typed once; every distance after it is worked out), the tank and the fuel price. */
@Composable
private fun CarSettingsPage(onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.garage_back)) }
            Text(stringResource(R.string.car_settings_title), fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { CarSettingsBox() } }
        Text(stringResource(R.string.car_odo_once), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun Reminders(rs: List<GReminder>, noDocs: Boolean) {
    val ctx = LocalContext.current
    if (rs.isEmpty() && noDocs) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.NotificationsActive, null, tint = if (rs.isEmpty()) GGood else GWarn)
                Text(stringResource(R.string.garage_remind_title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            if (rs.isEmpty()) Text(stringResource(R.string.garage_all_ok), fontSize = 14.sp, color = GGood)
            rs.forEach { r -> Text("• " + reminderText(ctx, r), fontSize = 14.sp, color = if (r.state == GState.EXPIRED) GBad else GWarn) }
        }
    }
}

@Composable
private fun StatCard(label: Int, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(stringResource(label), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The ring of the spending: one slice for each category, the total in the middle. */
@Composable
private fun Donut(parts: List<Pair<String, Double>>, total: Double, cur: String, modifier: Modifier) {
    Box(modifier.height(200.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val side = size.minDimension
            val stroke = side * 0.2f
            val d = side - stroke
            val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
            var start = -90f
            for ((c, v) in parts) {
                val sweep = (v / total * 360.0).toFloat()
                drawArc(Color(Garage.catColor(c)), start, (sweep - 1.5f).coerceAtLeast(0.5f), false, topLeft, Size(d, d), style = Stroke(stroke))
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Garage.money(total), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(cur, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One line of the legend, in the colour of its slice, like a spending statement. */
@Composable
private fun CategoryRow(cat: String, v: Double, total: Double, cur: String) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(10.dp).fillMaxSize().background(Color(Garage.catColor(cat))))
        Text(catLabel(ctx, cat), Modifier.padding(horizontal = 12.dp).weight(1f), fontSize = 15.sp, maxLines = 1)
        Text((v / total * 100).toInt().toString() + "%", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Garage.money(v) + " " + cur, Modifier.padding(horizontal = 12.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun TotalRow(total: Double, cur: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(R.string.garage_total), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(Garage.money(total) + " " + cur, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Thumb(name: String, onClick: () -> Unit) {
    val bmp = remember(name) { GarageStore.bitmap(name, 240) }
    if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick), contentScale = ContentScale.Crop)
}

@Composable
private fun EntryRow(e: GEntry, cur: String, onClick: () -> Unit, onView: (String) -> Unit, showWarranty: Boolean = false) {
    val ctx = LocalContext.current
    val now = System.currentTimeMillis()
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(Color(Garage.catColor(e.cat)), CircleShape), contentAlignment = Alignment.Center) { Icon(catIcon(e.cat), null, tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(catLabel(ctx, e.cat), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    listOfNotNull(fmtDate(e.ts), e.liters?.let { Garage.money(it) + " L" }, e.odo?.let { "$it km" }, e.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                )
                val w = e.warrantyEnd
                if (w != null && (showWarranty || w >= now)) {
                    val days = Garage.daysLeft(w, now)
                    Text(
                        stringResource(R.string.garage_war_ends, fmtDate(w)),
                        fontSize = 12.sp, color = if (days < 0) GBad else if (days <= 30) GWarn else GGood,
                    )
                }
            }
            e.photo?.let { Thumb(it) { onView(it) } }
            Text(Garage.money(e.amount) + " " + cur, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun DocRow(d: GDoc, now: Long, onClick: () -> Unit, onView: (String) -> Unit) {
    val ctx = LocalContext.current
    val days = Garage.daysLeft(d.expiry, now)
    val st = Garage.state(days, d.remindDays)
    val color = when (st) { GState.EXPIRED -> GBad; GState.SOON -> GWarn; GState.OK -> GGood }
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(color.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) { Icon(docIcon(d.kind), null, tint = color) }
            Column(Modifier.weight(1f)) {
                Text(docLabel(ctx, d.kind, d.title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(fmtDate(d.expiry), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    when { days > 0 -> stringResource(R.string.garage_days_left, days); days == 0 -> stringResource(R.string.garage_ends_today); else -> stringResource(R.string.garage_expired_ago, -days) },
                    fontSize = 13.sp, color = color, fontWeight = FontWeight.Medium,
                )
            }
            d.photo?.let { Thumb(it) { onView(it) } }
        }
    }
}

/** A date to pick from the system calendar; [onChange] gets noon of the chosen day (so no time-zone shift can move it to another day). */
@Composable
internal fun DateField(label: String, ms: Long?, clearable: Boolean, onChange: (Long?) -> Unit) {
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            {
                val c = Calendar.getInstance().apply { timeInMillis = ms ?: System.currentTimeMillis() }
                android.app.DatePickerDialog(
                    ctx,
                    { _, y, m, d -> onChange(Calendar.getInstance().apply { clear(); set(y, m, d, 12, 0, 0) }.timeInMillis) },
                    c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH),
                ).show()
            },
            Modifier.weight(1f),
        ) { Text(label + ": " + (ms?.let { fmtDate(it) } ?: "—"), maxLines = 1) }
        if (clearable && ms != null) IconButton({ onChange(null) }) { Icon(Icons.Rounded.Close, null) }
    }
}

/** Takes a photo with the camera app or picks one from the gallery; the picture is copied into the app's private folder. [onAdded] reports each new file so a cancelled dialog can remove it. */
@Composable
private fun PhotoField(photo: String?, onChange: (String?) -> Unit, onAdded: (String) -> Unit, onView: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun take(uri: android.net.Uri?) {
        if (uri == null) return
        scope.launch {
            val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { GarageStore.savePhoto(uri) }
            if (n != null) { onAdded(n); onChange(n) }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { take(it) }
    val camUri = remember { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", GarageStore.cameraFile()) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) take(camUri) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.garage_photo_add), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (photo != null) {
            val bmp = remember(photo) { GarageStore.bitmap(photo, 640) }
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(10.dp)).clickable { onView(photo) }, contentScale = ContentScale.Crop)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ camera.launch(camUri) }, Modifier.weight(1f)) { Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.garage_photo_cam), maxLines = 1) }
            OutlinedButton({ gallery.launch("image/*") }, Modifier.weight(1f)) { Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.garage_photo_gal), maxLines = 1) }
        }
        if (photo != null) TextButton({ onChange(null) }) { Text(stringResource(R.string.garage_photo_remove)) }
    }
}

private fun parseAmount(s: String): Double? = s.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

@Composable
private fun EntryDialog(start: GEntry, existing: Boolean, cur: String, onView: (String) -> Unit, onClose: () -> Unit) {
    var cat by remember { mutableStateOf(start.cat) }
    var ts by remember { mutableStateOf(start.ts) }
    var amount by remember { mutableStateOf(if (existing) Garage.money(start.amount) else "") }
    var liters by remember { mutableStateOf(start.liters?.let { Garage.money(it) } ?: "") }
    // The odometer is never typed: the reading kept with an entry, or today's (the start reading plus what the trips add up to).
    // A new entry asks the unit for its reading now (the one kept from the last connection may be some km old).
    LaunchedEffect(Unit) { if (!existing) Hub.syncCarSettings() }
    val cs by Hub.carSet.collectAsStateWithLifecycle()
    val odo = start.odo ?: if (!existing) (cs.odoNow ?: Hub.maint.value.odo).toLong().takeIf { it > 0 }?.toInt() else null
    var note by remember { mutableStateOf(start.note) }
    var photo by remember { mutableStateOf(start.photo) }
    var war by remember { mutableStateOf(start.warrantyEnd) }
    val added = remember { mutableListOf<String>() }
    val ctx = LocalContext.current
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val cancel = { added.forEach { GarageStore.deletePhoto(it) }; onClose() }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(if (existing) R.string.garage_edit_exp else R.string.garage_add_exp)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipFlow { Garage.CATS.forEach { (id, _) -> FilterChip(cat == id, { cat = id }, { Text(catLabel(ctx, id)) }, leadingIcon = { Icon(catIcon(id), null, Modifier.size(16.dp)) }) } }
                DateField(stringResource(R.string.garage_f_date), ts, false) { ts = it ?: ts }
                OutlinedTextField(amount, { amount = it.take(12) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.garage_f_amount)) }, suffix = { Text(cur) }, keyboardOptions = dec)
                if (cat == "fuel") OutlinedTextField(liters, { liters = it.take(8) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.garage_f_liters)) }, keyboardOptions = dec)
                if (odo != null) Text(stringResource(R.string.garage_odo_auto, odo), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.garage_f_note)) }, maxLines = 2)
                if (cat != "fuel" && cat != "insurance" && cat != "fees" && cat != "wash") DateField(stringResource(R.string.garage_f_war), war, true) { war = it }
                PhotoField(photo, { photo = it }, { added.add(it) }, onView)
            }
        },
        confirmButton = {
            TextButton({
                val keep = photo
                // Pictures added and then replaced or removed in this dialog are not needed any more.
                added.filter { it != keep }.forEach { GarageStore.deletePhoto(it) }
                GarageStore.upsert(GEntry(start.id, ts, cat, parseAmount(amount) ?: 0.0, odo, if (cat == "fuel") parseAmount(liters)?.takeIf { it > 0 } else null, note.trim(), keep, if (cat == "fuel") null else war))
                onClose()
            }) { Text(stringResource(R.string.site_save)) }
        },
        dismissButton = {
            Row {
                if (existing) TextButton({ GarageStore.remove(start); added.forEach { GarageStore.deletePhoto(it) }; onClose() }) { Text(stringResource(R.string.garage_delete), color = GBad) }
                TextButton(cancel) { Text(stringResource(R.string.lic_cancel)) }
            }
        },
    )
}

@Composable
private fun DocDialog(start: GDoc, existing: Boolean, onView: (String) -> Unit, onSaved: () -> Unit, onClose: () -> Unit) {
    var kind by remember { mutableStateOf(start.kind) }
    var title by remember { mutableStateOf(start.title) }
    var expiry by remember { mutableStateOf(start.expiry) }
    var remind by remember { mutableStateOf(start.remindDays.toString()) }
    var photo by remember { mutableStateOf(start.photo) }
    val added = remember { mutableListOf<String>() }
    val ctx = LocalContext.current
    val cancel = { added.forEach { GarageStore.deletePhoto(it) }; onClose() }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(if (existing) R.string.garage_edit_doc else R.string.garage_add_doc)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipFlow { Garage.DOC_KINDS.forEach { k -> FilterChip(kind == k, { kind = k }, { Text(docLabel(ctx, k, "")) }, leadingIcon = { Icon(docIcon(k), null, Modifier.size(16.dp)) }) } }
                OutlinedTextField(title, { title = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.garage_f_title)) })
                DateField(stringResource(R.string.garage_f_expiry), expiry, false) { expiry = it ?: expiry }
                OutlinedTextField(remind, { remind = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.garage_f_remind)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                PhotoField(photo, { photo = it }, { added.add(it) }, onView)
            }
        },
        confirmButton = {
            TextButton({
                val keep = photo
                added.filter { it != keep }.forEach { GarageStore.deletePhoto(it) }
                GarageStore.upsert(GDoc(start.id, kind, title.trim(), expiry, keep, (remind.toIntOrNull() ?: 30).coerceIn(0, 365)))
                onSaved()
                onClose()
            }) { Text(stringResource(R.string.site_save)) }
        },
        dismissButton = {
            Row {
                if (existing) TextButton({ GarageStore.remove(start); added.forEach { GarageStore.deletePhoto(it) }; onClose() }) { Text(stringResource(R.string.garage_delete), color = GBad) }
                TextButton(cancel) { Text(stringResource(R.string.lic_cancel)) }
            }
        },
    )
}

/** The whole picture on a black page; a tap closes it. */
@Composable
private fun PhotoViewer(name: String, onClose: () -> Unit) {
    val bmp = remember(name) { GarageStore.bitmap(name, 1600) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            IconButton(onClose, Modifier.align(Alignment.TopEnd).padding(16.dp)) { Icon(Icons.Rounded.Close, null, tint = Color.White) }
        }
    }
}

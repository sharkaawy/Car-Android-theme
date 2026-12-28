package com.sharkaawy.carlauncher.phone

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.CarRepair
import androidx.compose.material.icons.rounded.Toll
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.shared.Days
import com.sharkaawy.carlauncher.shared.GccCountry
import com.sharkaawy.carlauncher.shared.PhoneTrip
import com.sharkaawy.carlauncher.shared.RoadDay
import com.sharkaawy.carlauncher.shared.RoadSummary
import com.sharkaawy.carlauncher.shared.RoadTrip
import com.sharkaawy.carlauncher.shared.RoadTrips
import com.sharkaawy.carlauncher.shared.TripExpense
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** The road trips the driver started on the phone, kept in its own preferences file. */
object RoadTripStore {
    private var sp: android.content.SharedPreferences? = null
    private val _trips = MutableStateFlow<List<RoadTrip>>(emptyList())
    val trips: StateFlow<List<RoadTrip>> = _trips.asStateFlow()

    fun ensure(ctx: Context) {
        if (sp != null) return
        val p = ctx.applicationContext.getSharedPreferences("road_trips", Context.MODE_PRIVATE)
        sp = p
        _trips.value = RoadTrips.fromJson(p.getString("list", null))
    }

    private fun save(list: List<RoadTrip>) {
        _trips.value = list
        sp?.edit()?.putString("list", RoadTrips.toJson(list))?.apply()
    }

    val active: RoadTrip? get() = _trips.value.firstOrNull { it.active }

    fun start(name: String, start: String) {
        if (active != null) return
        save(listOf(RoadTrip(System.currentTimeMillis(), name, start)) + _trips.value)
    }

    fun update(rt: RoadTrip) = save(_trips.value.map { if (it.id == rt.id) rt else it })
    fun remove(id: Long) = save(_trips.value.filter { it.id != id })
}

internal fun nowStamp(): String = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(java.util.Date())
private fun todayStamp(): String = nowStamp().take(10)
private fun f1(v: Float) = String.format(Locale.US, "%.1f", v).removeSuffix(".0")
private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)
private fun km(v: Float) = String.format(Locale.US, "%,d", v.toInt())
private fun hm(min: Int) = "%d:%02d".format(Locale.US, min / 60, min % 60)
private fun parseNum(s: String): Double? = s.trim().replace('٫', '.').replace(',', '.')
    .map { c -> if (c in '٠'..'٩') '0' + (c - '٠') else c }.joinToString("").toDoubleOrNull()

private fun roadDayName(day: String, pattern: String): String {
    val e = Days.of(day) ?: return day
    val (y, m, d) = Days.ymd(e)
    val c = java.util.Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0) }
    return java.text.SimpleDateFormat(pattern, Locale.getDefault()).format(c.time)
}

private val CountryTone = mapOf(
    "OM" to Color(0xFFEF5350), "AE" to Color(0xFF66BB6A), "SA" to Color(0xFF2E7D32),
    "QA" to Color(0xFF8D3B5A), "BH" to Color(0xFFE57373), "KW" to Color(0xFF26A69A),
)

@Composable
private fun countryName(code: String): String = countryNameOf(LocalContext.current, code)
private fun countryNameOf(ctx: Context, code: String): String {
    val c = GccCountry.of(code) ?: return code
    return ctx.resources.getStringArray(R.array.gcc_names).getOrElse(c.ordinal) { code }
}

@Composable
private fun CountryTag(code: String) {
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(CountryTone[code] ?: Color.Gray).padding(horizontal = 6.dp, vertical = 1.dp)) {
        Text(code, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

/** The page of the road trip: start one, follow it day by day with its spending, end it and look back at it. */
@Composable
internal fun RoadTripTab() {
    val ctx = LocalContext.current
    remember { RoadTripStore.ensure(ctx); 0 }
    val list by RoadTripStore.trips.collectAsStateWithLifecycle()
    val data by Hub.trips.collectAsStateWithLifecycle()
    val loading by Hub.tripsLoading.collectAsStateWithLifecycle()
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val curSetting by Hub.currency.collectAsStateWithLifecycle()
    val home = curSetting.trim().lowercase().ifBlank { "omr" }
    val active = list.firstOrNull { it.active }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val opened = list.firstOrNull { it.id == openId && !it.active }
    // With a trip running, opening the page brings the latest drives from the screen.
    LaunchedEffect(unit?.host, active?.id) { if (unit != null && active != null) Hub.loadTripsFromUnit() }
    val all = data?.trips.orEmpty()
    when {
        opened != null -> RoadTripDone(opened, all, home, onBack = { openId = null })
        active != null -> RoadTripLive(active, all, home, loading, refresh = { Hub.loadTripsFromUnit() }, canRefresh = unit != null && !loading, onEnded = { openId = it })
        else -> RoadTripStart(list, all, onOpen = { openId = it })
    }
}

@Composable
private fun RoadTripStart(list: List<RoadTrip>, all: List<PhoneTrip>, onOpen: (Long) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var fromToday by rememberSaveable { mutableStateOf(true) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.rt_intro_title), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.rt_intro), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.rt_name)) }, placeholder = { Text(stringResource(R.string.rt_name_hint)) })
                    ChipFlow {
                        FilterChip(fromToday, { fromToday = true }, { Text(stringResource(R.string.rt_from_today)) })
                        FilterChip(!fromToday, { fromToday = false }, { Text(stringResource(R.string.rt_from_now)) })
                    }
                    val defName = stringResource(R.string.rt_default_name)
                    Button({ RoadTripStore.start(name.trim().ifBlank { defName }, if (fromToday) todayStamp() + " 00:00" else nowStamp()) }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.rt_start))
                    }
                }
            }
        }
        val past = list.filter { !it.active }
        if (past.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.rt_past)) }
            past.forEach { rt ->
                item(key = rt.id) {
                    val trips = RoadTrips.tripsOf(rt, all)
                    Card(Modifier.fillMaxWidth().clickable { onOpen(rt.id) }) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(rt.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    roadDayName(rt.start.take(10), "d MMM") + " – " + roadDayName(rt.end!!.take(10), "d MMM yyyy") + "  ·  " +
                                        stringResource(R.string.trips_row_km, km(trips.sumOf { it.km.toDouble() }.toFloat())),
                                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                trips.flatMap { listOfNotNull(it.startCc, it.endCc) }.distinct().forEach { CountryTag(it) }
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoadTripLive(rt: RoadTrip, all: List<PhoneTrip>, home: String, loading: Boolean, refresh: () -> Unit, canRefresh: Boolean, onEnded: (Long) -> Unit) {
    val today = todayStamp()
    val days = remember(rt, all, today) { RoadTrips.days(rt, all, today) }
    val s = remember(rt, all, today, home) { RoadTrips.summary(rt, all, today, home) }
    var addFor by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<TripExpense?>(null) }
    var dayOpen by remember { mutableStateOf<RoadDay?>(null) }
    var rates by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf(false) }
    addFor?.let { d -> ExpenseDialog(rt, days, d, home) { addFor = null } }
    editing?.let { e -> ExpenseDialog(rt, days, e.day, home, e) { editing = null } }
    dayOpen?.let { d -> DayDialog(rt, d, home) { dayOpen = null } }
    if (rates) RatesDialog(rt, days, home) { rates = false }
    if (ending) AlertDialog(
        onDismissRequest = { ending = false },
        title = { Text(stringResource(R.string.rt_end_q, rt.name)) },
        text = { Text(stringResource(R.string.rt_end_body)) },
        confirmButton = { TextButton({ RoadTripStore.update(rt.copy(end = nowStamp())); ending = false; onEnded(rt.id) }) { Text(stringResource(R.string.rt_end)) } },
        dismissButton = { TextButton({ ending = false }) { Text(stringResource(R.string.lic_cancel)) } },
    )
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rt.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.rt_started, roadDayName(rt.start.take(10), "EEEE d MMMM"), days.size), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(refresh, enabled = canRefresh) { Icon(Icons.Rounded.Refresh, stringResource(R.string.trips_from_unit)) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.rt_so_far), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(km(s.km), fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.unit_km), fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Text(
                        stringResource(R.string.rt_drive) + " " + hm(s.driveMin) + (if (s.total > 0) "  ·  " + f1(s.total) + " " + curSign(home) else ""),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (s.countries.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { s.countries.forEach { CountryTag(it) } }
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ addFor = today }, Modifier.weight(1f)) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Text(stringResource(R.string.rt_add_expense)) }
                        TextButton({ ending = true }, Modifier.weight(1f)) { Text(stringResource(R.string.rt_end)) }
                    }
                }
            }
        }
        if (all.isEmpty()) item { Text(stringResource(R.string.rt_no_trips), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { TripExpenses(rt, s, home) { editing = it } }
        item { SectionTitle(stringResource(R.string.rt_days)) }
        days.forEach { d -> item(key = "d" + d.day) { DayRow(d, d.day == today, rt, home) { dayOpen = d } } }
        item { RatesCard(rt, days, s, home) { rates = true } }
    }
}

@Composable
private fun rtl() = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
private fun numText(v: Double) = String.format(Locale.US, "%.3f", v).trimEnd('0').trimEnd('.')
private fun rateText(v: Double) = String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')

@Composable
private fun RatesCard(rt: RoadTrip, days: List<RoadDay>, s: RoadSummary, home: String, onClick: () -> Unit) {
    val need = RoadTrips.currenciesNeeded(rt, days, home)
    if (need.isEmpty()) return
    val r = rtl()
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), tint = if (s.unrated.isNotEmpty()) PhoneColors.amber else null) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.rt_rates), fontWeight = FontWeight.SemiBold)
                Text(
                    if (s.unrated.isNotEmpty()) stringResource(R.string.rt_rates_missing, s.unrated.joinToString("، ") { curSignOf(it, r) })
                    else need.joinToString("  ·  ") { c -> rt.rates[c]?.let { "1 ${curSignOf(home, r)} = ${rateText(it)} ${curSignOf(c, r)}" } ?: (curSignOf(c, r) + " ?") },
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun DayRow(d: RoadDay, now: Boolean, rt: RoadTrip, home: String, onClick: () -> Unit) {
    val spent = rt.expenses.filter { it.day == d.day }.mapNotNull { RoadTrips.toHome(it.amount, it.currency, home, rt.rates) }.sum()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(18.dp).padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(if (now) PhoneColors.green else if (d.trips.isEmpty()) Color(0xFF777777) else Orange1))
        }
        Card(Modifier.weight(1f).clickable(onClick = onClick).then(if (now) Modifier.border(1.dp, Color(0x8069F0AE), CardShape) else Modifier)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.rt_day, d.index) + if (now) "  ·  " + stringResource(R.string.rt_now) else "", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    Text(roadDayName(d.day, "EEEE d/M"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (d.countries.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    d.countries.forEachIndexed { i, c ->
                        if (i > 0) Text("←", fontSize = 13.sp)
                        CountryTag(c); Text(countryName(c), fontSize = 14.sp)
                    }
                }
                if (d.trips.isEmpty()) Text(stringResource(R.string.rt_no_drive), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Text(
                    stringResource(R.string.trips_row_km, km(d.km)) + "  ·  " + hm(d.driveMin) + "  ·  " + pluralStringResource(R.plurals.jr_rests, d.rests, d.rests) +
                        (if (spent > 0) "  ·  " + f1(spent) + " " + curSign(home) else ""),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                d.crossings.forEach { (a, b) -> Text("⇄ " + stringResource(R.string.rt_border, countryName(a), countryName(b)), fontSize = 12.sp, color = Color(0xFF80D8FF)) }
            }
        }
    }
}

@Composable
private fun catName(cat: Int): String = LocalContext.current.resources.getStringArray(R.array.rt_cats).getOrElse(cat) { "" }

private val CatTone = listOf(
    PhoneColors.amber, Color(0xFFB388FF), PhoneColors.green, Color(0xFF40C4FF), Color(0xFFB0BEC5),
    Color(0xFFFF9E80), Color(0xFFF48FB1), Color(0xFF80CBC4),
)

private fun catIcon(cat: Int) = when (cat) {
    TripExpense.FUEL -> Icons.Rounded.LocalGasStation
    TripExpense.HOTEL -> Icons.Rounded.Hotel
    TripExpense.FOOD -> Icons.Rounded.Restaurant
    TripExpense.ROAD -> Icons.Rounded.Toll
    TripExpense.CAR -> Icons.Rounded.CarRepair
    TripExpense.PERSONAL -> Icons.Rounded.Person
    TripExpense.SHOP -> Icons.Rounded.ShoppingBag
    else -> Icons.Rounded.MoreHoriz
}

/**
 * The trip's spending so far: the share of each kind, then every expense (newest first, the last few until "show all"); a tap edits one.
 */
@Composable
private fun TripExpenses(rt: RoadTrip, s: RoadSummary, home: String, onEdit: (TripExpense) -> Unit) {
    if (rt.expenses.isEmpty()) return
    var all by remember { mutableStateOf(false) }
    val sign = curSign(home)
    val list = rt.expenses.sortedWith(compareByDescending<TripExpense> { it.day }.thenByDescending { it.id })
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rt_expenses), Modifier.weight(1f), fontWeight = FontWeight.Bold, color = Orange1)
                if (s.total > 0) Text(f1(s.total) + " " + sign, fontWeight = FontWeight.Bold)
            }
            if (s.total > 0) {
                Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
                    s.byCat.entries.sortedBy { TripExpense.CATS.indexOf(it.key) }.forEach { (c, v) ->
                        Box(Modifier.weight((v / s.total).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(CatTone.getOrElse(c) { Color.Gray }))
                    }
                }
                ChipFlow {
                    s.byCat.entries.sortedByDescending { it.value }.forEach { (c, v) ->
                        Text("● " + catName(c) + " " + f1(v), color = CatTone.getOrElse(c) { Color.Gray }, fontSize = 13.sp)
                    }
                }
            }
            (if (all) list else list.take(5)).forEachIndexed { i, e ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ExpenseRow(e, rt, home) { onEdit(e) }
            }
            if (list.size > 5) TextButton({ all = !all }) { Text(if (all) stringResource(R.string.rt_show_less) else stringResource(R.string.rt_show_all, list.size)) }
        }
    }
}

/** One expense: its kind (icon and name), note, day, the amount paid and in the home currency; a tap edits it. */
@Composable
private fun ExpenseRow(e: TripExpense, rt: RoadTrip, home: String, onClick: () -> Unit) {
    val inHome = RoadTrips.toHome(e.amount, e.currency, home, rt.rates)
    val tone = CatTone.getOrElse(e.cat) { Color.Gray }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(tone.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(catIcon(e.cat), null, Modifier.size(18.dp), tint = tone)
        }
        Column(Modifier.weight(1f)) {
            Text(catName(e.cat) + if (e.note.isNotBlank()) " · " + e.note else "", fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(
                roadDayName(e.day, "EEEE d/M") + "  ·  " + f1(e.amount) + " " + curSign(e.currency) +
                    (e.liters?.let { "  ·  " + f1(it) + " " + stringResource(R.string.home_m_liters) } ?: ""),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(inHome?.let { f1(it) + " " + curSign(home) } ?: stringResource(R.string.rt_no_rate), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

/** One day in full: its figures, what was paid that day (and in the home currency), and a text to share. */
@Composable
private fun DayDialog(rt: RoadTrip, d: RoadDay, home: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var add by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TripExpense?>(null) }
    if (add) { ExpenseDialog(rt, listOf(d), d.day, home) { add = false }; return }
    editing?.let { e -> ExpenseDialog(rt, listOf(d), d.day, home, e) { editing = null }; return }
    val live = RoadTripStore.trips.collectAsStateWithLifecycle().value.firstOrNull { it.id == rt.id } ?: rt
    val ex = live.expenses.filter { it.day == d.day }
    val withFuel = d.trips.filter { (it.liters ?: 0f) > 0f && it.km >= 0.5f }
    val l100 = withFuel.sumOf { it.km.toDouble() }.takeIf { it > 0 }?.let { withFuel.sumOf { t -> t.liters!!.toDouble() } / it * 100 }
    val avg = if (d.driveMin > 0) (d.km / (d.driveMin / 60f)).toInt() else null
    val figures = listOfNotNull(
        stringResource(R.string.rt_distance) to stringResource(R.string.trips_row_km, km(d.km)),
        stringResource(R.string.rt_drive) to hm(d.driveMin),
        avg?.let { stringResource(R.string.rt_avg) to "$it" },
        l100?.let { stringResource(R.string.rt_cons) to f1(it) },
        d.maxCoolant?.let { stringResource(R.string.rt_hot) to "$it°" },
        (stringResource(R.string.rt_stretch) to hm(d.longestStretch)).takeIf { d.longestStretch > 0 },
    )
    val total = ex.mapNotNull { RoadTrips.toHome(it.amount, it.currency, home, live.rates) }.sum()
    val title = stringResource(R.string.rt_day_title, d.index)
    val route = d.countries.joinToString(" ← ") { countryNameOf(ctx, it) }
    val dayName = roadDayName(d.day, "EEEE d MMMM")
    val sign = curSign(home)
    val cats = ex.map { catName(it.cat) }
    val share = buildString {
        append(live.name).append(" · ").append(title).append('\n').append(dayName)
        if (route.isNotEmpty()) append('\n').append(route)
        figures.forEach { append('\n').append(it.first).append(": ").append(it.second) }
        if (total > 0) append('\n').append(stringResource(R.string.rt_spend_day)).append(": ").append(f1(total)).append(' ').append(sign)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Column { Text(title); Text(dayName + if (route.isNotEmpty()) "  ·  $route" else "", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FigureGrid(figures)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.rt_spend_day), Modifier.weight(1f), fontWeight = FontWeight.Bold, color = Orange1)
                    TextButton({ add = true }) { Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)); Text(stringResource(R.string.rt_add_expense)) }
                }
                ex.forEachIndexed { i, e ->
                    val inHome = RoadTrips.toHome(e.amount, e.currency, home, live.rates)
                    Row(Modifier.clickable { editing = e }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cats[i] + if (e.note.isNotBlank()) " · " + e.note else "", fontSize = 14.sp)
                            Text(f1(e.amount) + " " + curSign(e.currency) + (e.liters?.let { "  ·  " + f1(it) + " " + stringResource(R.string.home_m_liters) } ?: ""), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(inHome?.let { f1(it) + " " + sign } ?: stringResource(R.string.rt_no_rate), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        IconButton({ RoadTripStore.update(live.copy(expenses = live.expenses.filter { it.id != e.id })) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.rt_delete), Modifier.size(18.dp)) }
                    }
                }
                if (ex.isNotEmpty()) Row {
                    Text(stringResource(R.string.rt_total), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    Text(f1(total) + " " + sign, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = { Button({ roadShare(ctx, share) }) { Text(stringResource(R.string.rt_share_day)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.trips_settings_done)) } },
    )
}

@Composable
private fun FigureGrid(figures: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        figures.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f).background(PhoneColors.veil(0x14), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun roadShare(ctx: Context, text: String) {
    runCatching {
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Adds something paid for on [day]: its kind, the amount in the currency it was paid in (the country's by default), litres for fuel. */
@Composable
private fun ExpenseDialog(rt: RoadTrip, days: List<RoadDay>, day: String, home: String, editing: TripExpense? = null, onClose: () -> Unit) {
    val here = days.firstOrNull { it.day == day }?.countries?.lastOrNull() ?: days.lastOrNull { it.countries.isNotEmpty() }?.countries?.lastOrNull()
    val choices = (listOf(home) + listOfNotNull(GccCountry.of(here)?.currency) + rt.expenses.map { it.currency } + GccCountry.entries.map { it.currency }).distinct()
    var cat by remember { mutableStateOf(editing?.cat ?: TripExpense.FUEL) }
    var cur by remember { mutableStateOf(editing?.currency ?: GccCountry.of(here)?.currency ?: rt.expenses.lastOrNull()?.currency ?: home) }
    var amount by remember { mutableStateOf(editing?.amount?.let { numText(it) } ?: "") }
    var liters by remember { mutableStateOf(editing?.liters?.let { numText(it) } ?: "") }
    var note by remember { mutableStateOf(editing?.note ?: "") }
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val value = parseNum(amount)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(if (editing != null) R.string.rt_edit_expense else R.string.rt_add_expense)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipFlow {
                    TripExpense.CATS.forEach { c ->
                        FilterChip(cat == c, { cat = c }, { Text(catName(c)) }, leadingIcon = { Icon(catIcon(c), null, Modifier.size(16.dp), tint = CatTone.getOrElse(c) { Color.Gray }) })
                    }
                }
                OutlinedTextField(amount, { amount = it.take(12) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.rt_e_amount)) }, suffix = { Text(curSign(cur)) }, keyboardOptions = dec)
                ChipFlow { choices.forEach { c -> FilterChip(cur == c, { cur = c }, { Text(curSign(c)) }) } }
                if (cat == TripExpense.FUEL) OutlinedTextField(liters, { liters = it.take(8) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.rt_e_liters)) }, keyboardOptions = dec)
                OutlinedTextField(note, { note = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.rt_e_note)) })
                Text(roadDayName(day, "EEEE d MMMM"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton({
                val v = value ?: return@TextButton
                val live = RoadTripStore.trips.value.firstOrNull { it.id == rt.id } ?: rt
                val e = TripExpense(editing?.id ?: System.currentTimeMillis(), editing?.day ?: day, cat, v, cur, if (cat == TripExpense.FUEL) parseNum(liters)?.takeIf { it > 0 } else null, note.trim())
                RoadTripStore.update(live.copy(expenses = if (editing != null) live.expenses.map { if (it.id == editing.id) e else it } else live.expenses + e))
                onClose()
            }, enabled = value != null) { Text(stringResource(R.string.site_save)) }
        },
        dismissButton = {
            Row {
                if (editing != null) TextButton({
                    val live = RoadTripStore.trips.value.firstOrNull { it.id == rt.id } ?: rt
                    RoadTripStore.update(live.copy(expenses = live.expenses.filter { it.id != editing.id }))
                    onClose()
                }) { Text(stringResource(R.string.rt_delete), color = DangerColor) }
                TextButton(onClose) { Text(stringResource(R.string.lic_cancel)) }
            }
        },
    )
}

/** The exchange rates, typed by the driver: how much of each currency one unit of the home currency buys. */
@Composable
private fun RatesDialog(rt: RoadTrip, days: List<RoadDay>, home: String, onClose: () -> Unit) {
    val need = RoadTrips.currenciesNeeded(rt, days, home)
    var texts by remember { mutableStateOf(need.associateWith { c -> rt.rates[c]?.let { rateText(it) } ?: "" }) }
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.rt_rates)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rt_rates_hint, curSign(home)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                need.forEach { c ->
                    OutlinedTextField(
                        texts[c].orEmpty(), { v -> texts = texts + (c to v.take(10)) }, Modifier.fillMaxWidth(), singleLine = true,
                        prefix = { Text("1 " + curSign(home) + " = ") }, suffix = { Text(curSign(c)) }, keyboardOptions = dec,
                    )
                }
            }
        },
        confirmButton = {
            TextButton({
                val live = RoadTripStore.trips.value.firstOrNull { it.id == rt.id } ?: rt
                val r = live.rates.toMutableMap()
                texts.forEach { (c, t) -> val v = parseNum(t); if (v != null && v > 0) r[c] = v else r.remove(c) }
                RoadTripStore.update(live.copy(rates = r))
                onClose()
            }) { Text(stringResource(R.string.site_save)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.lic_cancel)) } },
    )
}

/** A finished trip: the totals, where the money went, each country, a few highlights, and the days; to share or delete. */
@Composable
private fun RoadTripDone(rt: RoadTrip, all: List<PhoneTrip>, home: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val today = todayStamp()
    val days = remember(rt, all) { RoadTrips.days(rt, all, today) }
    val s: RoadSummary = remember(rt, all, home) { RoadTrips.summary(rt, all, today, home) }
    var dayOpen by remember { mutableStateOf<RoadDay?>(null) }
    var rates by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    dayOpen?.let { d -> DayDialog(rt, d, home) { dayOpen = null } }
    if (rates) RatesDialog(rt, days, home) { rates = false }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.rt_delete_q)) },
        confirmButton = { TextButton({ RoadTripStore.remove(rt.id); deleting = false; onBack() }) { Text(stringResource(R.string.rt_delete), color = DangerColor) } },
        dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.lic_cancel)) } },
    )
    val sign = curSign(home)
    val figures = listOfNotNull(
        stringResource(R.string.rt_distance) to stringResource(R.string.trips_row_km, km(s.km)),
        stringResource(R.string.rt_drive) to hm(s.driveMin),
        (stringResource(R.string.rt_fuel_l) to f1(s.liters)).takeIf { s.liters > 0f },
        s.lPer100?.let { stringResource(R.string.rt_cons) to f1(it) },
    )
    val sub = stringResource(R.string.rt_summary_sub, s.days, s.countries.size, s.crossings)
    val catNames = TripExpense.CATS.associateWith { catName(it) }
    val countryNames = s.countries.associateWith { countryName(it) }
    val share = buildString {
        append(rt.name).append('\n').append(roadDayName(rt.start.take(10), "d MMMM")).append(" – ").append(roadDayName(rt.end!!.take(10), "d MMMM yyyy")).append('\n').append(sub)
        if (s.countries.isNotEmpty()) append('\n').append(s.countries.joinToString(" ← ") { countryNames[it] ?: it })
        figures.forEach { append('\n').append(it.first).append(": ").append(it.second) }
        if (s.total > 0) {
            append('\n').append(ctx.getString(R.string.rt_cost_total)).append(": ").append(f1(s.total)).append(' ').append(sign)
            s.byCat.entries.sortedByDescending { it.value }.forEach { (c, v) -> append("\n• ").append(catNames[c]).append(": ").append(f1(v)).append(' ').append(sign) }
        }
    }
    val r = rtl()
    val highlights = listOfNotNull(
        s.longestDay?.let { stringResource(R.string.rt_longest_day) to stringResource(R.string.rt_day, it.index) + " · " + stringResource(R.string.trips_row_km, km(it.km)) },
        s.cheapestFuel?.let { (e, p) -> stringResource(R.string.rt_cheapest) to roadDayName(e.day, "d/M") + " · " + String.format(Locale.US, "%.3f", p) + " " + sign + "/" + stringResource(R.string.rt_liter) },
    )
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onBack) { Text("‹ " + stringResource(R.string.rt_back)) }
                Spacer(Modifier.weight(1f))
                IconButton({ deleting = true }) { Icon(Icons.Rounded.Delete, stringResource(R.string.rt_delete)) }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Text(stringResource(R.string.rt_ended, rt.name), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FigureGrid(figures)
                }
            }
        }
        if (s.total > 0 || s.unrated.isNotEmpty()) item {
            Card(Modifier.fillMaxWidth().clickable { rates = true }) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row {
                        Text(stringResource(R.string.rt_cost_total), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text(f1(s.total) + " " + sign, fontWeight = FontWeight.Bold)
                    }
                    if (s.total > 0) Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
                        s.byCat.entries.sortedBy { it.key }.forEach { (c, v) -> Box(Modifier.weight((v / s.total).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(CatTone[c])) }
                    }
                    ChipFlow {
                        s.byCat.entries.sortedBy { it.key }.forEach { (c, v) -> Text("● " + catNames[c] + " " + f1(v), color = CatTone[c], fontSize = 13.sp) }
                    }
                    if (s.unrated.isNotEmpty()) Text(stringResource(R.string.rt_rates_missing, s.unrated.joinToString("، ") { curSignOf(it, r) }), color = PhoneColors.amber, fontSize = 13.sp)
                }
            }
        }
        if (s.kmByCountry.isNotEmpty()) item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(stringResource(R.string.rt_by_country), fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                    (s.kmByCountry.keys + s.costByCountry.keys).distinct().forEachIndexed { i, c ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CountryTag(c); Text(countryName(c), Modifier.weight(1f))
                            Text(
                                listOfNotNull(s.kmByCountry[c]?.let { stringResource(R.string.trips_row_km, km(it)) }, s.costByCountry[c]?.let { f1(it) + " " + sign }).joinToString("  ·  "),
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
            }
        }
        if (highlights.isNotEmpty()) item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(stringResource(R.string.rt_highlights), fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                    highlights.forEach { (a, b) -> Row(Modifier.padding(vertical = 6.dp)) { Text(a, Modifier.weight(1f)); Text(b, fontSize = 14.sp) } }
                }
            }
        }
        item { Button({ roadShare(ctx, share) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rt_share)) } }
        item { SectionTitle(stringResource(R.string.rt_days)) }
        days.forEach { d -> item(key = "d" + d.day) { DayRow(d, false, rt, home) { dayOpen = d } } }
    }
}

/** The home page's card while a road trip is running. */
@Composable
internal fun HomeRoadTrip(onTab: (Int) -> Unit) {
    val ctx = LocalContext.current
    remember { RoadTripStore.ensure(ctx); 0 }
    val list by RoadTripStore.trips.collectAsStateWithLifecycle()
    val rt = list.firstOrNull { it.active } ?: return
    val data by Hub.trips.collectAsStateWithLifecycle()
    val today = todayStamp()
    val days = remember(rt, data, today) { RoadTrips.days(rt, data?.trips.orEmpty(), today) }
    val total = days.sumOf { it.km.toDouble() }.toFloat()
    Card(Modifier.fillMaxWidth().clickable { onTab(20) }, tint = Color(0xFF40C4FF)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(rt.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.rt_day, days.size) + "  ·  " + stringResource(R.string.trips_row_km, km(total)), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { days.flatMap { it.countries }.distinct().forEach { CountryTag(it) } }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

package com.sharkaawy.carlauncher.phone

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val LookNames = listOf(R.string.look_plum, R.string.look_neon, R.string.look_graphite, R.string.look_midnight)
private val GaugeNames = listOf(R.string.gauge_arc, R.string.gauge_segments, R.string.gauge_needle, R.string.gauge_bar, R.string.gauge_digital, R.string.gauge_ring)

/** A ready look: background, accent and gauge style together. */
private class Preset(val name: Int, val look: Int, val accent: Int, val gauge: Int)
private val Presets = listOf(
    Preset(R.string.preset_classic, 0, 0, 0), Preset(R.string.preset_calm, 3, 1, 5),
    Preset(R.string.preset_sport, 2, 3, 1), Preset(R.string.preset_neon, 1, 2, 4),
)

/**
 * The look and the car, set from the phone: a live view of the screen, ready looks, the background and accent (this app takes
 * them at once, the screen when reached), the gauges and the six bottom tiles, text and screen size, the side bar and language,
 * and the car's picture (and its size), name and plate. Every change can be undone for a few seconds.
 */
@Composable
internal fun LookTab() {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val reachable by Hub.reachable.collectAsStateWithLifecycle()
    val car by Hub.carLook.collectAsStateWithLifecycle()
    val picture by Hub.carPicture.collectAsStateWithLifecycle()
    val busy by Hub.pictureBusy.collectAsStateWithLifecycle()
    val shot by Hub.shot.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    LaunchedEffect(unit?.host) { if (unit != null) { Hub.ping(); Hub.syncCarSettings(); Hub.loadCarPicture() } }
    // the small live view: a new picture every few seconds while the page is open (paused while the big view is open)
    var thumb by remember { mutableStateOf<ByteArray?>(null) }
    var thumbAt by remember { mutableStateOf(0L) }
    LaunchedEffect(unit?.host, shot == null) {
        while (unit != null && shot == null) {
            Hub.thumb()?.let { thumb = it; thumbAt = System.currentTimeMillis() }
            kotlinx.coroutines.delay(2500)
        }
    }
    // undo: what the last change replaced, offered for a few seconds
    var undo by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    LaunchedEffect(undo) { if (undo != null) { kotlinx.coroutines.delay(6000); undo = null } }
    fun change(label: String, restore: () -> Unit, apply: () -> Unit) { apply(); undo = label to restore }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes == null) Hub.say(Msg(R.string.look_pic_failed)) else Hub.setCarPicture(bytes)
        }
    }
    // the accent that suits the car picture's colour
    val suggested = remember(picture) {
        picture?.let { b ->
            runCatching {
                val bmp = android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) ?: return@runCatching null
                val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
                com.sharkaawy.carlauncher.shared.LookPick.mainHue(px)?.let { com.sharkaawy.carlauncher.shared.LookPick.nearestAccent(it) }
            }.getOrNull()
        }
    }
    val canMore = car.gauge != null
    Box(Modifier.fillMaxSize()) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 70.dp)) {
        item { Text(stringResource(R.string.look_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }

        // ① the screen now
        item {
            LookCard(R.string.look_live, R.string.look_live_sub) {
                val bmp = remember(thumb) { thumb?.let { runCatching { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } }
                val fresh = thumb != null && System.currentTimeMillis() - thumbAt < 8000
                Box(
                    Modifier.fillMaxWidth().aspectRatio(if (bmp != null) bmp.width.toFloat() / bmp.height else 2f).clip(RoundedCornerShape(12.dp)).background(Color(0x33000000))
                        .clickable(enabled = thumb != null) { thumb?.let { Hub.showShot(it) } },
                    contentAlignment = Alignment.Center,
                ) {
                    if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val away = reachable == false
                        Text(
                            stringResource(when { unit == null -> R.string.look_state_nounit; away -> R.string.look_away; else -> R.string.look_live_wait }),
                            fontSize = 12.5.sp, color = if (away) PhoneColors.amber else muted, textAlign = TextAlign.Center, lineHeight = 18.sp,
                        )
                        if (unit != null && away) OutlinedButton({ Hub.ping() }) { Text(stringResource(R.string.look_retry)) }
                    }
                    if (bmp != null) Text(
                        stringResource(if (fresh) R.string.look_live_ok else R.string.look_live_old),
                        Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 2.dp),
                        fontSize = 11.sp, color = if (fresh) Color(0xFF7CF0B0) else PhoneColors.amber,
                    )
                }
                val note = when {
                    unit == null || (thumb == null && reachable == false) -> null
                    reachable == true && !car.supported -> R.string.look_unit_old
                    else -> null
                }
                if (note != null) Text(stringResource(note), fontSize = 12.5.sp, color = PhoneColors.amber, lineHeight = 18.sp)
                if (unit != null) ScreenshotButton(Modifier.fillMaxWidth())
            }
        }

        // ② ready looks, the background and accent
        item {
            LookCard(R.string.look_presets, R.string.look_presets_sub) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Presets.forEach { p ->
                        val on = PhoneLook.look == p.look && PhoneLook.accentIndex == p.accent && (car.gauge == null || car.gauge == p.gauge)
                        val shape = RoundedCornerShape(14.dp)
                        Box(
                            Modifier.size(width = 104.dp, height = 70.dp).clip(shape).background(Brush.linearGradient(PhoneLook.Bands[p.look]))
                                .border(if (on) 2.dp else 1.dp, if (on) Orange1 else PhoneColors.veil(0x33), shape)
                                .clickable {
                                    val l = PhoneLook.look; val a = PhoneLook.accentIndex; val g = car.gauge
                                    change(ctx.getString(R.string.look_changed, ctx.getString(p.name)), { Hub.setLook(l); Hub.setAccent(a); if (g != null) Hub.setGauge(g) }) {
                                        Hub.setLook(p.look); Hub.setAccent(p.accent); if (canMore) Hub.setGauge(p.gauge)
                                    }
                                }.padding(8.dp),
                        ) {
                            Box(Modifier.size(12.dp).background(PhoneLook.Accents[p.accent], CircleShape).align(Alignment.TopStart))
                            Text(stringResource(p.name), Modifier.align(Alignment.BottomStart), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
                if (suggested != null && suggested != PhoneLook.accentIndex) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(PhoneLook.Accents[suggested].copy(alpha = 0.12f))
                        .border(1.dp, PhoneLook.Accents[suggested].copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .clickable { val a = PhoneLook.accentIndex; change(ctx.getString(R.string.look_changed_accent), { Hub.setAccent(a) }) { Hub.setAccent(suggested) } }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(18.dp).background(PhoneLook.Accents[suggested], CircleShape))
                    Text(stringResource(R.string.look_suggest), Modifier.weight(1f), fontSize = 12.5.sp)
                    Text(stringResource(R.string.look_apply), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Orange1)
                }
                Text(stringResource(R.string.look_bg), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in 0..3) {
                        val on = PhoneLook.look == i
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier.weight(1f).height(54.dp).clip(shape).background(Brush.linearGradient(PhoneLook.Bands[i]))
                                .border(if (on) 2.dp else 1.dp, if (on) Orange1 else PhoneColors.veil(0x33), shape)
                                .clickable { val l = PhoneLook.look; val a = PhoneLook.accentIndex; change(ctx.getString(R.string.look_changed, ctx.getString(LookNames[i])), { Hub.setLook(l); Hub.setAccent(a) }) { Hub.setLook(i) } }
                                .padding(6.dp),
                        ) { Text(stringResource(LookNames[i]), Modifier.align(Alignment.BottomStart), fontSize = 11.sp, color = Color.White, maxLines = 1) }
                    }
                }
                Text(stringResource(R.string.look_accent), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PhoneLook.Accents.forEachIndexed { i, c ->
                        val on = PhoneLook.accentIndex == i
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(c).border(if (on) 3.dp else 0.dp, Color.White, CircleShape)
                                .clickable { val a = PhoneLook.accentIndex; change(ctx.getString(R.string.look_changed_accent), { Hub.setAccent(a) }) { Hub.setAccent(i) } },
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color(0xFF1A1A2E)) }
                    }
                }
                Text(stringResource(R.string.look_bg_hint), fontSize = 12.sp, color = muted, lineHeight = 17.sp)
            }
        }

        // ③ the gauges and the bottom tiles
        if (canMore) item {
            LookCard(R.string.look_gauges, null) {
                for (row in listOf(0..2, 3..5)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in row) {
                        val on = car.gauge == i
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(PhoneColors.veil(0x12))
                                .border(if (on) 2.dp else 1.dp, if (on) Orange1 else PhoneColors.veil(0x14), RoundedCornerShape(12.dp))
                                .clickable { val g = car.gauge ?: 0; change(ctx.getString(R.string.look_changed, ctx.getString(GaugeNames[i])), { Hub.setGauge(g) }) { Hub.setGauge(i) } }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            GaugeIcon(i, Orange1, Modifier.size(40.dp))
                            Text(stringResource(GaugeNames[i]), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                val tiles = car.tiles
                if (tiles != null && car.tileOptions.isNotEmpty()) {
                    Text(stringResource(R.string.look_tiles), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.look_tiles_hint), fontSize = 12.sp, color = muted)
                    for (row in tiles.indices.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (slot in row) {
                            var open by remember { mutableStateOf(false) }
                            Box(Modifier.weight(1f)) {
                                Text(
                                    car.tileOptions.firstOrNull { it.first == tiles[slot] }?.second ?: tiles[slot],
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(PhoneColors.veil(0x14)).clickable { open = true }.padding(horizontal = 6.dp, vertical = 9.dp),
                                    fontSize = 11.5.sp, textAlign = TextAlign.Center, maxLines = 1,
                                )
                                androidx.compose.material3.DropdownMenu(open, { open = false }) {
                                    car.tileOptions.forEach { (id, name) ->
                                        androidx.compose.material3.DropdownMenuItem({ Text(name) }, {
                                            open = false
                                            val old = tiles[slot]
                                            change(ctx.getString(R.string.look_changed, name), { Hub.setTile(slot, old) }) { Hub.setTile(slot, id) }
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!canMore && unit != null) item {
            Card(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.look_more_wait), Modifier.padding(14.dp), fontSize = 12.5.sp, color = muted, lineHeight = 18.sp)
            }
        }

        // ④ text, size, side bar and language
        if (canMore) item {
            LookCard(R.string.look_size, null) {
                val font = car.font ?: 100
                var f by remember(font) { mutableStateOf(font.toFloat()) }
                SliderRow(stringResource(R.string.look_font), "${f.toInt()}%")
                androidx.compose.material3.Slider(f, { f = it }, valueRange = 80f..130f, steps = 9, onValueChangeFinished = {
                    val old = font; change(ctx.getString(R.string.look_changed_font), { Hub.setFont(old) }) { Hub.setFont(f.toInt()) }
                })
                val ui = car.ui ?: 0
                var u by remember(ui) { mutableStateOf(if (ui == 0) 100f else ui.toFloat()) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SliderRow(stringResource(R.string.look_ui), if (ui == 0) stringResource(R.string.look_auto) else "${u.toInt()}%", Modifier.weight(1f))
                    androidx.compose.material3.Switch(ui == 0, { auto -> val old = ui; change(ctx.getString(R.string.look_changed_ui), { Hub.setUiScale(old) }) { Hub.setUiScale(if (auto) 0 else 100) } })
                    Text(" " + stringResource(R.string.look_auto), fontSize = 12.sp)
                }
                if (ui != 0) androidx.compose.material3.Slider(u, { u = it }, valueRange = 60f..150f, steps = 17, onValueChangeFinished = {
                    val old = ui; change(ctx.getString(R.string.look_changed_ui), { Hub.setUiScale(old) }) { Hub.setUiScale(u.toInt()) }
                })
                Text(stringResource(R.string.look_rail), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Segments(listOf(R.string.look_rail_left, R.string.look_rail_lang, R.string.look_rail_right), listOf(0, 2, 1).indexOf(car.railSide ?: 0)) { i ->
                    val old = car.railSide ?: 0; change(ctx.getString(R.string.look_changed_rail), { Hub.setRailSide(old) }) { Hub.setRailSide(listOf(0, 2, 1)[i]) }
                }
                Text(stringResource(R.string.look_lang), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Segments(listOf(R.string.look_lang_unit, R.string.look_lang_ar, R.string.look_lang_en), listOf("", "ar", "en").indexOf(car.lang ?: "")) { i ->
                    Hub.setUnitLang(listOf("", "ar", "en")[i])
                }
                Text(stringResource(R.string.look_lang_hint), fontSize = 12.sp, color = muted)
            }
        }

        // ⑤ the car on the screen
        item {
            LookCard(R.string.look_car, null) {
                val pct = car.carPct ?: 100
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brush.verticalGradient(PhoneLook.Bands[PhoneLook.look]))
                        .border(1.dp, PhoneColors.veil(0x22), RoundedCornerShape(16.dp)).padding(vertical = 14.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val bmp = remember(picture) { picture?.let { runCatching { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } }
                    // drawn at the size chosen for the speedometer
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        val w = (0.58f * pct / 100f).coerceIn(0.3f, 0.9f) / 0.9f
                        if (bmp != null) Image(bmp, null, Modifier.fillMaxWidth(w), contentScale = ContentScale.Fit)
                        else Image(androidx.compose.ui.res.painterResource(R.drawable.car), null, Modifier.fillMaxWidth(w), contentScale = ContentScale.Fit)
                    }
                    Text(car.name.ifBlank { stringResource(R.string.look_name_empty) }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (car.name.isBlank()) muted else PhoneColors.text, textAlign = TextAlign.Center, maxLines = 1)
                    if (car.plate.isNotBlank()) Text(
                        car.plate, Modifier.clip(RoundedCornerShape(6.dp)).background(PhoneColors.veil(0x26)).padding(horizontal = 10.dp, vertical = 1.dp),
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = PhoneColors.text, maxLines = 1,
                    )
                }
                if (car.carPct != null) {
                    var p by remember(pct) { mutableStateOf(pct.toFloat()) }
                    SliderRow(stringResource(R.string.look_pic_size), "${p.toInt()}%")
                    androidx.compose.material3.Slider(p, { p = it }, valueRange = 60f..150f, steps = 8, onValueChangeFinished = {
                        val old = pct; change(ctx.getString(R.string.look_changed_pic), { Hub.setCarPct(old) }) { Hub.setCarPct(p.toInt()) }
                    })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ pick.launch(arrayOf("image/png")) }, Modifier.weight(1f), enabled = unit != null && !busy) {
                        Text(stringResource(if (busy) R.string.look_pic_sending else R.string.look_pic_pick), maxLines = 1)
                    }
                    if (car.hasPicture) OutlinedButton({ Hub.setCarPicture(null) }, enabled = !busy) { Text(stringResource(R.string.look_pic_reset), maxLines = 1) }
                }
                Text(stringResource(R.string.look_pic_hint), fontSize = 12.sp, color = muted, lineHeight = 17.sp)
                var name by remember { mutableStateOf(car.name) }
                var plate by remember { mutableStateOf(car.plate) }
                LaunchedEffect(car.name) { if (car.name != name.take(40)) name = car.name }
                LaunchedEffect(car.plate) { if (car.plate != plate.take(20)) plate = car.plate }
                OutlinedTextField(name, { name = it.take(40); Hub.setCarName(name) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.look_name)) }, singleLine = true)
                OutlinedTextField(plate, { plate = it.take(20); Hub.setCarPlate(plate) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.look_plate)) }, singleLine = true)
            }
        }
    }
    // the undo bar
    undo?.let { (label, restore) ->
        Row(
            Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xF01F2B45))
                .border(1.dp, PhoneColors.veil(0x22), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1)
            Text(stringResource(R.string.look_undo), Modifier.clickable { restore(); undo = null }.padding(start = 12.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Orange1)
        }
    }
    }
}

@Composable
private fun LookCard(title: Int, sub: Int?, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(title), Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (sub != null) Text(stringResource(sub), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

@Composable
private fun SliderRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Orange1)
    }
}

/** Three choices side by side, the chosen one filled. */
@Composable
private fun Segments(labels: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x33000000)).padding(3.dp)) {
        labels.forEachIndexed { i, l ->
            val on = i == selected
            Text(
                stringResource(l), Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (on) Orange1 else Color.Transparent).clickable { onPick(i) }.padding(vertical = 7.dp),
                fontSize = 12.5.sp, textAlign = TextAlign.Center, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                color = if (on) Color(0xFF111827) else PhoneColors.text,
            )
        }
    }
}

/** A small drawing of each gauge style, as on the screen's settings. */
@Composable
private fun GaugeIcon(style: Int, c: Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val sw = size.minDimension * 0.11f
        val inset = sw
        val tl = androidx.compose.ui.geometry.Offset(inset, inset)
        val sz = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
        val track = PhoneColors.veil(0x33)
        when (style) {
            0 -> { drawArc(track, 135f, 270f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                   drawArc(c, 135f, 170f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)) }
            1 -> for (k in 0 until 12) drawArc(if (k < 7) c else track, 135f + k * 22.5f, 15f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
            2 -> { drawArc(track, 135f, 270f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(sw * 0.4f))
                   val a = Math.toRadians(135.0 + 170.0); val r = size.minDimension / 2 - inset * 1.6f
                   drawLine(c, center, androidx.compose.ui.geometry.Offset(center.x + (r * Math.cos(a)).toFloat(), center.y + (r * Math.sin(a)).toFloat()), sw * 0.8f, androidx.compose.ui.graphics.StrokeCap.Round)
                   drawCircle(c, sw * 0.7f, center) }
            3 -> { val y = size.height * 0.5f; val h = sw * 1.4f
                   drawRoundRect(track, androidx.compose.ui.geometry.Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
                   drawRoundRect(c, androidx.compose.ui.geometry.Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width * 0.62f, h), androidx.compose.ui.geometry.CornerRadius(h / 2)) }
            4 -> { val p = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = size.height * 0.5f; isFakeBoldText = true; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
                   drawContext.canvas.nativeCanvas.drawText("88", center.x, center.y + p.textSize * 0.35f, p) }
            else -> { drawCircle(track, sz.width / 2, center, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                      drawArc(c, -90f, 230f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)) }
        }
    }
}

/** "Picture of the screen": asks the unit for a picture of what it shows, then shows it with a share button. */
@Composable
internal fun ScreenshotButton(modifier: Modifier = Modifier) {
    val busy by Hub.shotBusy.collectAsStateWithLifecycle()
    val shot by Hub.shot.collectAsStateWithLifecycle()
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val live by Hub.live.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    OutlinedButton({ Hub.takeScreenshot() }, modifier, enabled = unit != null && !busy) {
        Icon(Icons.Rounded.Screenshot, null, Modifier.size(18.dp))
        Text("  " + stringResource(if (busy) R.string.shot_taking else R.string.shot_take), maxLines = 1)
    }
    val b = shot ?: return
    val recording by Hub.recording.collectAsStateWithLifecycle()
    val recStart by Hub.recordStart.collectAsStateWithLifecycle()
    val bmp = remember(b) { runCatching { android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() }
    androidx.compose.ui.window.Dialog({ Hub.closeShot() }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF231F44))
                .border(1.dp, PhoneColors.veil(0x22), RoundedCornerShape(22.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.shot_title), Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                if (recording) {
                    // the recording's length, ticking every second
                    var now by remember { mutableStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); now = System.currentTimeMillis() } }
                    val sec = ((now - recStart) / 1000).coerceAtLeast(0)
                    Text(
                        "● " + stringResource(R.string.shot_rec_on) + String.format(java.util.Locale.US, " %02d:%02d", sec / 60, sec % 60),
                        Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFE53935)).padding(horizontal = 8.dp, vertical = 2.dp),
                        fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                    )
                } else if (live) Text(
                    stringResource(R.string.shot_live_on), Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFE53935)).padding(horizontal = 8.dp, vertical = 2.dp),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                )
            }
            if (bmp != null) Image(bmp, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.FillWidth)
            // picture: save, share, take again | video: live, record
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShotAction(Icons.Rounded.Download, R.string.shot_save, Modifier.weight(1f)) { Hub.saveShot() }
                ShotAction(Icons.Rounded.Share, R.string.shot_share, Modifier.weight(1f)) {
                    Hub.shotUri()?.let { uri ->
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/jpeg")
                            .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { ctx.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
                ShotAction(Icons.Rounded.Refresh, R.string.shot_again, Modifier.weight(1f), enabled = !busy && !live) { Hub.takeScreenshot() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShotAction(if (live) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (live) R.string.shot_live_stop else R.string.shot_live, Modifier.weight(1f), enabled = !recording) {
                    if (live) Hub.stopLive() else Hub.startLive()
                }
                ShotAction(if (recording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord, if (recording) R.string.shot_rec_stop else R.string.shot_rec, Modifier.weight(1f), tint = Color(0xFFFF6E66)) {
                    if (recording) Hub.stopRecording() else Hub.startRecording()
                }
            }
            Text(stringResource(R.string.shot_note), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 17.sp)
            androidx.compose.material3.TextButton({ Hub.closeShot() }, Modifier.align(Alignment.End)) { Text(stringResource(R.string.shot_close)) }
        }
    }
}

/** One action under the picture: an icon over its name. */
@Composable
private fun ShotAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, modifier: Modifier, enabled: Boolean = true, tint: Color = Orange1, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(PhoneColors.veil(0x14)).border(1.dp, PhoneColors.veil(0x1A), RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (enabled) tint else tint.copy(alpha = 0.35f))
        Text(stringResource(label), fontSize = 12.sp, maxLines = 1, color = if (enabled) PhoneColors.text else PhoneColors.text.copy(alpha = 0.4f))
    }
}

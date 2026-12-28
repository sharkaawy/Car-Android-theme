package com.sharkaawy.carlauncher.phone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** Ready colours to start from: whites and greys, the dark blues of the original look, and a few soft tints. */
private val Presets = listOf(
    0xFFFFFFFF, 0xFFF4F5F9, 0xFFE9EBF2, 0xFFCFD2E6, 0xFF9DA2C2, 0xFF5B6075, 0xFF1D2030, 0xFF000000,
    0xFF0A0E14, 0xFF161C2C, 0xFF1F2B45, 0xFF11406A, 0xFF3F2E6C, 0xFF7A3070, 0xFF0C1F17, 0xFF2B3038,
    0xFFFFF4E5, 0xFFE8F5E9, 0xFFE3F2FD, 0xFFFCE4EC, 0xFFE3A55C, 0xFF5CC8D9, 0xFF6CCB98, 0xFFE87CA0,
).map { Color(it) }

/** The colours the user can set, in the order they are listed, with their names. */
internal val ColourParts = listOf(
    PhoneLook.Part.ACCENT to R.string.colour_accent, PhoneLook.Part.PAGE to R.string.colour_page, PhoneLook.Part.CARD to R.string.colour_card, PhoneLook.Part.TEXT to R.string.colour_text,
    PhoneLook.Part.MENU to R.string.colour_menu, PhoneLook.Part.ITEM to R.string.colour_item, PhoneLook.Part.EDGE to R.string.colour_edge,
)

/** The colour a part has now (the picked one, or what the background gives it), for the swatch beside its name. */
internal fun currentColour(part: PhoneLook.Part): Color = PhoneLook.picked(part) ?: when (part) {
    PhoneLook.Part.ACCENT -> PhoneLook.accent
    PhoneLook.Part.PAGE -> if (PhoneLook.light) Color.White else PhoneLook.Bands[PhoneLook.look.coerceIn(0, PhoneLook.Bands.size - 1)][4]
    PhoneLook.Part.CARD -> if (PhoneLook.light) Color(0xFFF4F5F9) else Color(0xFF2A3150)
    PhoneLook.Part.TEXT -> PhoneColors.ink
    PhoneLook.Part.MENU -> if (PhoneLook.light) Color.White else Color(0xFF3F2E6C)
    PhoneLook.Part.ITEM -> if (PhoneLook.light) Color(0xFFF0F1F5) else Color(0xFF34305A)
    PhoneLook.Part.EDGE -> Color.Transparent
}

/** A small square of the colour on a checked ground, so a see-through colour shows as one. */
@Composable
internal fun Swatch(c: Color, size: Int = 34, picked: Boolean = true) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)
            .border(1.dp, if (picked) PhoneColors.veil(0x55) else PhoneColors.veil(0x26), RoundedCornerShape(10.dp)),
    ) {
        Canvas(Modifier.size(size.dp)) {
            val cell = this.size.width / 4
            for (x in 0 until 4) for (y in 0 until 4) if ((x + y) % 2 == 0) drawRect(Color(0xFFDDDDDD), Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell, cell))
            drawRect(c)
        }
    }
}

/** The "colours" settings: each part with its colour; a tap opens the picker. */
@Composable
internal fun ColourSettings() {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<PhoneLook.Part?>(null) }
    Text(stringResource(R.string.colour_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    for ((part, name) in ColourParts) {
        val own = PhoneLook.picked(part) != null
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { editing = part }.padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Swatch(currentColour(part), picked = own)
            Column(Modifier.weight(1f)) {
                Text(stringResource(name), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(stringResource(if (own) R.string.colour_own else R.string.colour_default), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if (own) hex(PhoneLook.picked(part)!!) else "", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (PhoneLook.anyPicked) TextButton({ PhoneLook.resetColours(ctx) }) { Text(stringResource(R.string.colour_reset_all)) }
    editing?.let { part ->
        ColourPicker(stringResource(ColourParts.first { it.first == part }.second), currentColour(part).takeIf { it.alpha > 0f } ?: Color(0xFF5CC8D9),
            onDone = { PhoneLook.pick(ctx, part, it); editing = null }, onDefault = { PhoneLook.pick(ctx, part, null); editing = null }, onClose = { editing = null })
    }
}

private fun hex(c: Color): String {
    val v = c.toArgb()
    return if ((v ushr 24) == 0xFF) String.format(java.util.Locale.US, "#%06X", v and 0xFFFFFF) else String.format(java.util.Locale.US, "#%08X", v)
}

private fun parseHex(t: String): Color? {
    val h = t.trim().removePrefix("#")
    val v = h.toLongOrNull(16) ?: return null
    return when (h.length) { 6 -> Color((0xFF000000 or v).toInt()); 8 -> Color(v.toInt()); else -> null }
}

/** Picks a colour: hue, strength, brightness and see-through bars, ready colours, and the code (#RRGGBB) for an exact one. */
@Composable
private fun ColourPicker(title: String, start: Color, onDone: (Color) -> Unit, onDefault: () -> Unit, onClose: () -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(start.copy(alpha = 1f).toArgb(), it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var bri by remember { mutableFloatStateOf(hsv[2]) }
    var alpha by remember { mutableFloatStateOf(start.alpha) }
    fun colour() = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, bri))).copy(alpha = alpha)
    var code by remember { mutableStateOf(hex(start)) }
    fun set(c: Color) {
        val a = FloatArray(3); android.graphics.Color.colorToHSV(c.copy(alpha = 1f).toArgb(), a)
        hue = a[0]; sat = a[1]; bri = a[2]; alpha = c.alpha; code = hex(c)
    }
    fun moved() { code = hex(colour()) }
    Dialog(onClose) {
        androidx.compose.material3.Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = SheetColor) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Swatch(colour(), 48)
                    Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                val pure = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                Label(R.string.colour_hue)
                Bar(Brush.horizontalGradient((0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }), hue / 360f) { hue = it * 360f; moved() }
                Label(R.string.colour_sat)
                Bar(Brush.horizontalGradient(listOf(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0f, bri))), Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, bri))))), sat) { sat = it; moved() }
                Label(R.string.colour_bri)
                Bar(Brush.horizontalGradient(listOf(Color.Black, Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, 1f))))), bri) { bri = it; moved() }
                Label(R.string.colour_alpha)
                Bar(Brush.horizontalGradient(listOf(pure.copy(alpha = 0f), colour().copy(alpha = 1f))), alpha, checked = true) { alpha = it; moved() }
                Label(R.string.colour_ready)
                Presets.chunked(8).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { c -> Box(Modifier.clickable { set(c) }) { Swatch(c, 30) } }
                    }
                }
                OutlinedTextField(code, { t -> code = t.take(9); parseHex(t)?.let { c -> set(c); code = t.take(9) } }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.colour_code)) }, singleLine = true, isError = parseHex(code) == null)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onDefault) { Text(stringResource(R.string.colour_default_btn)) }
                    Box(Modifier.weight(1f))
                    TextButton(onClose) { Text(stringResource(android.R.string.cancel)) }
                    Button({ onDone(colour()) }) { Text(stringResource(R.string.colour_save)) }
                }
            }
        }
    }
}

@Composable
private fun Label(res: Int) = Text(stringResource(res), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A bar to slide along: [brush] is drawn under it, [value] (0..1) is where the knob sits. Works the same in both reading directions. */
@Composable
private fun Bar(brush: Brush, value: Float, checked: Boolean = false, onChange: (Float) -> Unit) {
    val change by androidx.compose.runtime.rememberUpdatedState(onChange)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        Box(Modifier.fillMaxWidth().height(32.dp)) {
            Canvas(
                Modifier.fillMaxWidth().height(32.dp)
                    .pointerInput(Unit) { detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)) } }
                    .pointerInput(Unit) { detectDragGestures { ch, _ -> change((ch.position.x / size.width).coerceIn(0f, 1f)) } },
            ) {
                val r = size.height / 2
                val top = size.height * 0.2f; val h = size.height * 0.6f
                if (checked) {
                    val cell = h / 2
                    var x = 0f; var i = 0
                    while (x < size.width) {
                        drawRect(if (i % 2 == 0) Color(0xFFDDDDDD) else Color.White, Offset(x, top), androidx.compose.ui.geometry.Size(cell, cell))
                        drawRect(if (i % 2 == 0) Color.White else Color(0xFFDDDDDD), Offset(x, top + cell), androidx.compose.ui.geometry.Size(cell, cell))
                        x += cell; i++
                    }
                }
                drawRoundRect(brush, Offset(0f, top), androidx.compose.ui.geometry.Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
                val cx = (value.coerceIn(0f, 1f) * (size.width - 2 * r)) + r
                drawCircle(Color.White, r * 0.85f, Offset(cx, size.height / 2))
                drawCircle(Color(0x66000000), r * 0.85f, Offset(cx, size.height / 2), style = Stroke(2.dp.toPx()))
            }
        }
    }
}

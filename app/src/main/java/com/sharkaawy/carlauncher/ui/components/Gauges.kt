package com.sharkaawy.carlauncher.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.Warn

/** How the speed and RPM gauges are drawn; chosen in the settings. */
enum class GaugeStyle { Arc, Segments, Needle, Bar,
    /** Electronic: the number in seven-segment digits (with the unlit segments faintly behind, like an LCD) over a segmented bar. */
    Digital,
    /** Electronic: a ring of thin glowing ticks around a large number. */
    Ring,
}

/**
 * The speed / RPM gauge in one of several designs ([GaugeStyle]). Text scales with the available width so it works on any head-unit resolution.
 * Arc, Segments and Needle share the 270° sweep with its open gap at the bottom (where the car picture of the speed gauge sits).
 */
@Composable
fun ArcGauge(
    value: Float?,
    max: Float,
    valueText: String,
    unit: String,
    color: Color,
    modifier: Modifier = Modifier,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    style: GaugeStyle = GaugeStyle.Arc,
    /** A short second figure under the unit, large and in the gauge's colour (the gear under the RPM: "D5"). */
    badge: String? = null,
) {
    val target = ((value ?: 0f) / max).coerceIn(0f, 1f)
    val animated by animateFloatAsState(target, tween(350), label = "gauge")
    val fraction = if (LocalLite.current) target else animated
    val track = Color.White.copy(alpha = 0.16f)
    val tick = Color.White.copy(alpha = 0.55f)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.07f
            val d = size.minDimension - stroke
            val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
            val center = Offset(size.width / 2f, size.height / 2f)
            when (style) {
                GaugeStyle.Arc -> {
                    val st = Stroke(stroke, cap = StrokeCap.Round)
                    drawArc(track, 135f, 270f, false, topLeft, Size(d, d), style = st)
                    if (fraction > 0f) drawArc(color, 135f, 270f * fraction, false, topLeft, Size(d, d), style = st)
                }
                GaugeStyle.Segments -> {
                    val n = 36
                    val step = 270f / n
                    val lit = (fraction * n).let { if (it > 0f && it < 1f) 1 else it.toInt() }.coerceAtLeast(if (fraction > 0f) 1 else 0)
                    val st = Stroke(stroke * 1.15f)
                    for (i in 0 until n) drawArc(if (i < lit) color else track, 135f + i * step + step * 0.12f, step * 0.76f, false, topLeft, Size(d, d), style = st)
                }
                GaugeStyle.Needle -> {
                    val thin = Stroke(stroke * 0.35f, cap = StrokeCap.Round)
                    drawArc(track, 135f, 270f, false, topLeft, Size(d, d), style = thin)
                    if (fraction > 0f) drawArc(color.copy(alpha = 0.55f), 135f, 270f * fraction, false, topLeft, Size(d, d), style = thin)
                    val r = d / 2f
                    for (i in 0..16) {
                        val major = i % 2 == 0
                        val ang = Math.toRadians((135f + 270f * i / 16f).toDouble())
                        val c = kotlin.math.cos(ang).toFloat(); val sn = kotlin.math.sin(ang).toFloat()
                        val len = stroke * (if (major) 1.5f else 0.8f)
                        drawLine(tick, Offset(center.x + c * (r - stroke * 0.6f), center.y + sn * (r - stroke * 0.6f)), Offset(center.x + c * (r - stroke * 0.6f - len), center.y + sn * (r - stroke * 0.6f - len)), strokeWidth = stroke * (if (major) 0.22f else 0.13f), cap = StrokeCap.Round)
                    }
                    val ang = Math.toRadians((135f + 270f * fraction).toDouble())
                    val tip = Offset(center.x + kotlin.math.cos(ang).toFloat() * r * 0.8f, center.y + kotlin.math.sin(ang).toFloat() * r * 0.8f)
                    drawLine(color, center, tip, strokeWidth = stroke * 0.42f, cap = StrokeCap.Round)
                    drawCircle(color, stroke * 0.55f, center)
                    drawCircle(Color.Black.copy(alpha = 0.55f), stroke * 0.22f, center)
                }
                GaugeStyle.Ring -> {
                    val n = 60
                    val r = d / 2f
                    val lit = (fraction * n).let { if (it > 0f && it < 1f) 1 else it.toInt() }
                    for (i in 0 until n) {
                        val ang = Math.toRadians((135f + 270f * i / (n - 1)).toDouble())
                        val c = kotlin.math.cos(ang).toFloat(); val sn = kotlin.math.sin(ang).toFloat()
                        val on = i < lit
                        val len = stroke * (if (on) 1.25f else 0.9f)
                        val a = Offset(center.x + c * r, center.y + sn * r)
                        val b = Offset(center.x + c * (r - len), center.y + sn * (r - len))
                        // A soft wider line under the lit ticks reads as a glow.
                        if (on) drawLine(color.copy(alpha = 0.25f), a, b, strokeWidth = stroke * 0.42f, cap = StrokeCap.Round)
                        drawLine(if (on) color else track, a, b, strokeWidth = stroke * 0.16f, cap = StrokeCap.Round)
                    }
                }
                GaugeStyle.Bar, GaugeStyle.Digital -> Unit
            }
        }
        if (style == GaugeStyle.Bar || style == GaugeStyle.Digital) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = if (overlay != null) Modifier.offset(y = -(side * 0.16f)) else Modifier,
            ) {
                if (style == GaugeStyle.Digital) SevenSegment(valueText, side * 0.26f, MaterialTheme.colorScheme.onSurface, color)
                else Text(valueText, fontSize = (side.value * 0.30f).sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(unit, fontSize = (side.value * 0.095f).sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (badge != null) GaugeBadge(badge, side, color)
                Canvas(Modifier.padding(top = (side.value * 0.05f).dp).width(side * 0.82f).height(side * 0.075f)) {
                    val n = 20
                    val gap = size.width * 0.012f
                    val w = (size.width - gap * (n - 1)) / n
                    val lit = (fraction * n).let { if (it > 0f && it < 1f) 1 else it.toInt() }
                    for (i in 0 until n) drawRoundRect(
                        if (i < lit) color else track, Offset(i * (w + gap), 0f), Size(w, size.height),
                        androidx.compose.ui.geometry.CornerRadius(w * 0.3f),
                    )
                }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                // Lift the number a bit when a car image occupies the gap at the bottom of the arc; the needle's number sits below the hub.
                modifier = when {
                    style == GaugeStyle.Needle -> Modifier.offset(y = side * 0.2f)
                    overlay != null -> Modifier.offset(y = -(side * 0.10f))
                    else -> Modifier
                },
            ) {
                Text(
                    valueText,
                    fontSize = (side.value * (if (style == GaugeStyle.Needle) 0.21f else 0.31f)).sp,
                    lineHeight = (side.value * (if (style == GaugeStyle.Needle) 0.24f else 0.34f)).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(unit, fontSize = (side.value * 0.095f).sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (badge != null) GaugeBadge(badge, side, color)
            }
        }
        overlay?.invoke(this)
    }
}

/** The gear (or another short figure) in a soft pill under the gauge's unit, sized with the gauge. */
@Composable
private fun GaugeBadge(text: String, side: androidx.compose.ui.unit.Dp, color: Color) {
    Text(
        "\u200E" + text,
        Modifier.padding(top = side * 0.025f)
            .background(color.copy(alpha = 0.18f), androidx.compose.foundation.shape.RoundedCornerShape(side * 0.06f))
            .padding(horizontal = side * 0.05f, vertical = side * 0.008f),
        fontSize = (side.value * 0.13f).sp, fontWeight = FontWeight.Bold, color = color,
    )
}

@Composable
fun StatTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    level: Level = Level.Normal,
    /** A smaller second line, e.g. the range under the fuel level. */
    sub: String? = null,
    /** Makes the whole tile a button. */
    onClick: (() -> Unit)? = null,
    /** Long press (e.g. to choose what the tile shows). */
    onLongClick: (() -> Unit)? = null,
    /** A segmented level bar under the number: how many of [BAR_SEGMENTS] blocks are lit, in [barColor]. */
    segments: Int? = null,
    barColor: Color = Color.Unspecified,
) {
    val tint = when (level) {
        Level.Normal -> MaterialTheme.colorScheme.onSurface
        Level.Cold -> Color(0xFF64B5F6)
        Level.Warn -> Warn
        Level.Danger -> Danger
    }
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    Glass(modifier, RoundedCornerShape(22.dp), onClick = onClick ?: onLongClick?.let { {} }, onLongClick = onLongClick) {
        BoxWithConstraints(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
            // The number shrinks when it and its unit would not fit the tile (long unit like L/100, big font setting).
            // as large as the tile allows (up to 56 sp), so the figure reads at a glance while driving
            // a long unit (L/100) is set smaller, so it takes less room from the figure
            val unitSp = if (unit.length > 3) 14f else 17f
            val valueSp = minOf(fitValueSp(maxWidth.value, value.length, unit.length, fontScale, maxSp = 56f, unitSp = unitSp),
                fitTileValueSp(maxHeight.value, fontScale, sub != null, segments != null))
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Text(label, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(value, fontSize = valueSp.sp, lineHeight = (valueSp * 1.15f).sp, fontWeight = FontWeight.ExtraBold, color = tint, maxLines = 1, softWrap = false)
                    Text(unit, fontSize = unitSp.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = 8.dp))
                }
                if (segments != null) {
                    val off = Color.White.copy(alpha = 0.18f)
                    val on = if (barColor == Color.Unspecified) MaterialTheme.colorScheme.primary else barColor
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in 0 until BAR_SEGMENTS) Box(Modifier.weight(1f).height(10.dp).background(if (i < segments) on else off, RoundedCornerShape(3.dp)))
                    }
                    // A short note under the bar (e.g. how far until the reserve).
                    if (sub != null) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                } else if (sub != null) Text(sub, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

enum class Level { Normal, Cold, Warn, Danger }

const val BAR_SEGMENTS = 10


/**
 * A number drawn in seven-segment digits, [height] tall: the lit segments in [color] with a faint [glow] behind them, the unlit ones barely
 * visible (as on an LCD). Digits, "-" and "." are drawn; anything else is skipped.
 */
@Composable
fun SevenSegment(text: String, height: androidx.compose.ui.unit.Dp, color: Color, glow: Color) {
    val chars = text.filter { it.isDigit() || it == '-' || it == '.' }.ifEmpty { "-" }
    val digitW = height * 0.56f
    val gap = height * 0.12f
    val dotW = height * 0.16f
    val width = chars.fold(0f) { acc, ch -> acc + (if (ch == '.') dotW.value else digitW.value + gap.value) }
    Canvas(Modifier.width(width.dp).height(height)) {
        val h = size.height
        val w = digitW.toPx()
        val t = w * 0.18f
        val off = color.copy(alpha = 0.07f)
        var x = 0f
        fun seg(on: Boolean, l: Float, top: Float, sw: Float, sh: Float) {
            val cr = androidx.compose.ui.geometry.CornerRadius(t / 2f)
            if (on) drawRoundRect(glow.copy(alpha = 0.30f), Offset(l - t * 0.25f, top - t * 0.25f), Size(sw + t * 0.5f, sh + t * 0.5f), cr)
            drawRoundRect(if (on) color else off, Offset(l, top), Size(sw, sh), cr)
        }
        for (ch in chars) {
            if (ch == '.') {
                drawCircle(color, t * 0.6f, Offset(x + dotW.toPx() / 2f, h - t * 0.6f))
                x += dotW.toPx(); continue
            }
            val on = SEGMENTS[ch] ?: ""
            val half = (h - 3 * t) / 2f
            seg('a' in on, x + t, 0f, w - 2 * t, t)                       // top
            seg('b' in on, x + w - t, t, t, half)                          // upper right
            seg('c' in on, x + w - t, 2 * t + half, t, half)               // lower right
            seg('d' in on, x + t, h - t, w - 2 * t, t)                     // bottom
            seg('e' in on, x, 2 * t + half, t, half)                       // lower left
            seg('f' in on, x, t, t, half)                                  // upper left
            seg('g' in on, x + t, t + half, w - 2 * t, t)                  // middle
            x += w + gap.toPx()
        }
    }
}

private val SEGMENTS = mapOf(
    '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc",
    '5' to "afgcd", '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg", '-' to "g",
)

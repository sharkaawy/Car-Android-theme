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
enum class GaugeStyle { Arc, Segments, Needle, Bar }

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
                GaugeStyle.Bar -> Unit
            }
        }
        if (style == GaugeStyle.Bar) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = if (overlay != null) Modifier.offset(y = -(side * 0.16f)) else Modifier,
            ) {
                Text(valueText, fontSize = (side.value * 0.30f).sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(unit, fontSize = (side.value * 0.08f).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    fontSize = (side.value * (if (style == GaugeStyle.Needle) 0.19f else 0.28f)).sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(unit, fontSize = (side.value * 0.08f).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        overlay?.invoke(this)
    }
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
            val valueSp = minOf(fitValueSp(maxWidth.value, value.length, unit.length, fontScale), fitValueHeightSp(maxHeight.value, fontScale, sub != null || segments != null))
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Text(label, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(value, fontSize = valueSp.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1, softWrap = false)
                    Text(unit, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = 8.dp))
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

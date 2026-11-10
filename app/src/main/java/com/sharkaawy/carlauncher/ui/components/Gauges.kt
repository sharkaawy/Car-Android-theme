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
import androidx.compose.foundation.layout.padding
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

/** 270° arc gauge. Text scales with the available width so it works on any head-unit resolution. */
@Composable
fun ArcGauge(
    value: Float?,
    max: Float,
    valueText: String,
    unit: String,
    color: Color,
    modifier: Modifier = Modifier,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val target = ((value ?: 0f) / max).coerceIn(0f, 1f)
    val animated by animateFloatAsState(target, tween(350), label = "gauge")
    val fraction = if (LocalLite.current) target else animated
    val track = Color.White.copy(alpha = 0.16f)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.07f
            val d = size.minDimension - stroke
            val topLeft = Offset(
                (size.width - d) / 2f,
                (size.height - d) / 2f,
            )
            val style = Stroke(stroke, cap = StrokeCap.Round)
            drawArc(track, 135f, 270f, false, topLeft, Size(d, d), style = style)
            if (fraction > 0f) drawArc(color, 135f, 270f * fraction, false, topLeft, Size(d, d), style = style)
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            // Lift the number a bit when a car image occupies the gap at the bottom of the arc.
            modifier = if (overlay != null) Modifier.offset(y = -(side * 0.10f)) else Modifier,
        ) {
            Text(
                valueText,
                fontSize = (side.value * 0.28f).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                unit,
                fontSize = (side.value * 0.08f).sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
) {
    val tint = when (level) {
        Level.Normal -> MaterialTheme.colorScheme.onSurface
        Level.Cold -> Color(0xFF64B5F6)
        Level.Warn -> Warn
        Level.Danger -> Danger
    }
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    Glass(modifier, RoundedCornerShape(22.dp), onClick = onClick) {
        BoxWithConstraints(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
            // The number shrinks when it and its unit would not fit the tile (long unit like L/100, big font setting).
            val valueSp = minOf(fitValueSp(maxWidth.value, value.length, unit.length, fontScale), fitValueHeightSp(maxHeight.value, fontScale, sub != null))
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Text(label, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(value, fontSize = valueSp.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1, softWrap = false)
                    Text(unit, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = 8.dp))
                }
                if (sub != null) Text(sub, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

enum class Level { Normal, Cold, Warn, Danger }

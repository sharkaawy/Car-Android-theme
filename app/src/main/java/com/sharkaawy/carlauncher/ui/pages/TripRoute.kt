package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.GeoPoint
import com.sharkaawy.carlauncher.data.TrackPoint
import com.sharkaawy.carlauncher.data.Trip
import com.sharkaawy.carlauncher.data.offsetMeters
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import java.text.DateFormat
import java.util.Date

/** Slow blue, through green and yellow, to red at 130 km/h and more. */
private fun speedColor(kmh: Float): Color {
    val t = (kmh / 130f).coerceIn(0f, 1f)
    val stops = listOf(Color(0xFF4FC3F7), Color(0xFF69F0AE), Color(0xFFFFD740), Color(0xFFFF5252))
    val x = t * (stops.size - 1)
    val i = x.toInt().coerceAtMost(stops.size - 2)
    return androidx.compose.ui.graphics.lerp(stops[i], stops[i + 1], x - i)
}

/** The route of one trip drawn from its recorded points, coloured by speed, with the hard-braking and heavy-fuel-use spots marked. */
@Composable
fun TripRoute(trip: Trip, points: List<TrackPoint>?, onMerge: (() -> Unit)? = null, onBack: () -> Unit) {
    var confirmMerge by androidx.compose.runtime.remember(trip.id) { androidx.compose.runtime.mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassChip(false, onBack) { Text(stringResource(R.string.texts_back), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) }
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(trip.startMs)),
                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
            )
            Text(String.format(java.util.Locale.US, "%.1f km", trip.distanceKm), fontSize = 20.sp, modifier = Modifier.weight(1f))
            // Two taps: the first asks, the second joins (no dialog, so the system bars stay hidden).
            if (onMerge != null) GlassChip(confirmMerge, { if (confirmMerge) onMerge() else confirmMerge = true }) {
                Text(
                    stringResource(if (confirmMerge) R.string.trip_merge_confirm else R.string.trip_merge), fontSize = 17.sp,
                    color = if (confirmMerge) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
        when {
            points == null -> Text(stringResource(R.string.route_loading), fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            points.size < 2 -> Text(stringResource(R.string.route_none), fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> {
                val brakes = points.count { it.hardBrake }
                val thirsty = points.count { it.thirsty }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Glass(Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(24.dp)) { RouteCanvas(points) }
                    Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Legend(Color(0xFF4FC3F7), stringResource(R.string.route_slow))
                        Legend(Color(0xFFFFD740), stringResource(R.string.route_medium))
                        Legend(Color(0xFFFF5252), stringResource(R.string.route_fast))
                        Legend(Danger, stringResource(R.string.route_brakes, brakes), big = true)
                        Legend(Color(0xFFFF9230), stringResource(R.string.route_thirsty, thirsty), big = true)
                        Text(stringResource(R.string.route_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, text: String, big: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(if (big) 18.dp else 12.dp).clip(CircleShape).background(color))
        Text(text, fontSize = 16.sp)
    }
}

@Composable
fun RouteCanvas(points: List<TrackPoint>) {
    Canvas(Modifier.fillMaxSize().padding(20.dp)) {
        // Metres east/north of the first point, then scaled to fit the box with north up.
        val origin = GeoPoint(points.first().lat, points.first().lon)
        val xy = points.map { offsetMeters(origin, GeoPoint(it.lat, it.lon)) }
        val minX = xy.minOf { it.first }; val maxX = xy.maxOf { it.first }
        val minY = xy.minOf { it.second }; val maxY = xy.maxOf { it.second }
        val spanX = (maxX - minX).coerceAtLeast(50.0)
        val spanY = (maxY - minY).coerceAtLeast(50.0)
        val scale = minOf(size.width / spanX, size.height / spanY)
        val offX = (size.width - spanX * scale) / 2
        val offY = (size.height - spanY * scale) / 2
        fun at(i: Int) = Offset((offX + (xy[i].first - minX) * scale).toFloat(), (size.height - offY - (xy[i].second - minY) * scale).toFloat())
        for (i in 1 until points.size) {
            drawLine(speedColor(points[i].speedKmh), at(i - 1), at(i), strokeWidth = 7f, cap = StrokeCap.Round)
        }
        for (i in points.indices) {
            val p = points[i]
            if (p.thirsty) drawCircle(Color(0xFFFF9230), 7f, at(i))
            if (p.hardBrake) { drawCircle(Color.White, 14f, at(i)); drawCircle(Danger, 10f, at(i)) }
        }
        drawCircle(Color.White, 15f, at(0)); drawCircle(Color(0xFF69F0AE), 11f, at(0))               // start
        drawCircle(Color.White, 15f, at(points.lastIndex)); drawCircle(Color(0xFF40C4FF), 11f, at(points.lastIndex)) // end
    }
}

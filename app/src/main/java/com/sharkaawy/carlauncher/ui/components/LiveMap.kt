package com.sharkaawy.carlauncher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.sharkaawy.carlauncher.data.TileMath
import com.sharkaawy.carlauncher.data.TileStore
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.GeoPoint
import com.sharkaawy.carlauncher.data.TrackState
import com.sharkaawy.carlauncher.data.toHeadingUp

/** The light street map is dimmed so it does not glare against the dark theme. */
private val TILE_DIM = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    0.62f, 0f, 0f, 0f, 0f,
    0f, 0.62f, 0f, 0f, 0f,
    0f, 0f, 0.7f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)))

private val RANGES_M = listOf(100, 200, 500, 1000, 2000)


/** How many metres from the car to the top edge: closer when slow, wider when fast so you see what is coming. */
private fun viewRadiusM(speedKmh: Float?): Float = (150f + (speedKmh ?: 0f) * 7f).coerceIn(150f, 1000f)

/**
 * A live heading-up view of where the car is going: the route just driven, range rings, saved places and the
 * parked car. It is drawn from GPS only (no map tiles), so it works with no internet and costs almost nothing.
 */
@Composable
fun LiveMap(
    track: TrackState,
    speedKmh: Float?,
    pins: List<Pair<GeoPoint, Boolean>>, // position, isParkedCar
    modifier: Modifier = Modifier,
    tiles: TileStore? = null,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val here = track.points.lastOrNull()
    val radius = viewRadiusM(speedKmh)
    val tileVersion = tiles?.version?.collectAsState()
    val ring = RANGES_M.lastOrNull { it <= radius * 0.9f } ?: RANGES_M.first()

    Glass(modifier, RoundedCornerShape(24.dp), onClick = onClick) {
        Canvas(Modifier.fillMaxSize()) {
            // The car sits low on the map so most of the space shows the road ahead.
            val cx = size.width / 2f
            val cy = size.height * 0.74f
            val pxPerM = size.height * 0.68f / radius
            fun at(p: GeoPoint): Offset? {
                val o = here ?: return null
                val (x, y) = toHeadingUp(o, p, track.headingDeg)
                return Offset(cx + x * pxPerM, cy - y * pxPerM)
            }

            // The street map, turned so the way you are heading points up. Missing tiles are fetched and appear as they arrive.
            if (tiles != null && here != null) {
                tileVersion?.value
                val z = TileMath.zoomFor(pxPerM.toDouble(), here.lat)
                val s = (pxPerM / TileMath.pxPerMeter(here.lat, z)).toFloat()
                val cwx = TileMath.worldX(here.lon, z)
                val cwy = TileMath.worldY(here.lat, z)
                val reach = hypot(size.width, size.height) / s
                val max = (1 shl z) - 1
                val x0 = floor((cwx - reach) / TileMath.SIZE).toInt().coerceIn(0, max)
                val x1 = floor((cwx + reach) / TileMath.SIZE).toInt().coerceIn(0, max)
                val y0 = floor((cwy - reach) / TileMath.SIZE).toInt().coerceIn(0, max)
                val y1 = floor((cwy + reach) / TileMath.SIZE).toInt().coerceIn(0, max)
                if ((x1 - x0 + 1) * (y1 - y0 + 1) <= 100) {
                    withTransform({ translate(cx, cy); rotate(-track.headingDeg.toFloat(), Offset.Zero) }) {
                        val side = ceil(TileMath.SIZE * s).toInt() + 1
                        for (ty in y0..y1) for (tx in x0..x1) {
                            val img = tiles.peek(z, tx, ty)
                            if (img == null) { tiles.want(z, tx, ty); continue }
                            drawImage(
                                img, dstOffset = IntOffset(((tx * TileMath.SIZE - cwx) * s).roundToInt(), ((ty * TileMath.SIZE - cwy) * s).roundToInt()),
                                dstSize = IntSize(side, side), colorFilter = TILE_DIM,
                            )
                        }
                    }
                }
            }
            for (m in RANGES_M) {
                if (m > radius * 1.6f) break
                drawCircle(Color.White.copy(alpha = if (m == ring) 0.22f else 0.08f), m * pxPerM, Offset(cx, cy), style = Stroke(if (m == ring) 2.5f else 1.5f))
            }
            drawLine(Color.White.copy(alpha = 0.08f), Offset(cx, 0f), Offset(cx, size.height), 1.5f)

            if (here != null && track.points.size > 1) {
                // Older stretches fade out, so the newest part of the route is the clear one.
                val pts = track.points.mapNotNull(::at)
                val n = pts.size
                for (i in 1 until n) {
                    val a = (0.15f + 0.85f * i / n)
                    drawLine(Color.Black.copy(alpha = a * 0.6f), pts[i - 1], pts[i], size.minDimension * 0.05f, StrokeCap.Round)
                    drawLine(primary.copy(alpha = a), pts[i - 1], pts[i], size.minDimension * 0.035f, StrokeCap.Round)
                }
            }

            for ((p, parked) in pins) {
                val o = at(p) ?: continue
                if (o.x < 0 || o.x > size.width || o.y < 0 || o.y > size.height) continue
                drawCircle(if (parked) Color(0xFFFFB300) else Color.White, size.minDimension * 0.035f, o)
                drawCircle(Color.Black.copy(alpha = 0.5f), size.minDimension * 0.015f, o)
            }

            // The car: an arrow that always points up.
            val s = size.minDimension * 0.07f
            val arrow = Path().apply {
                moveTo(cx, cy - s * 1.3f)
                lineTo(cx + s, cy + s)
                lineTo(cx, cy + s * 0.45f)
                lineTo(cx - s, cy + s)
                close()
            }
            drawPath(arrow, Color.White)
            drawPath(arrow, primary, style = Stroke(3f, join = StrokeJoin.Round))
        }

        if (tiles != null && here != null) {
            Text("© OpenStreetMap", fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        if (here == null) {
            Text(
                stringResource(R.string.map_waiting_gps), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center).padding(16.dp),
            )
        } else {
            Text(
                if (ring >= 1000) "${ring / 1000} km" else "$ring m",
                fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
            )
        }
        // Compass: the N turns as the map turns, so north is always shown.
        Box(Modifier.align(Alignment.TopStart).padding(10.dp).rotate(-track.headingDeg.toFloat())) {
            Text("N", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

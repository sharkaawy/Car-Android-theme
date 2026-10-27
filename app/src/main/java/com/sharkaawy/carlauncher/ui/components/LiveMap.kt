package com.sharkaawy.carlauncher.ui.components

import androidx.compose.foundation.Canvas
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
import com.sharkaawy.carlauncher.data.offsetMeters
import com.sharkaawy.carlauncher.map.TileLayer
import com.sharkaawy.carlauncher.map.bestZoom
import com.sharkaawy.carlauncher.map.tileNorthLat
import com.sharkaawy.carlauncher.map.tileWestLon
import com.sharkaawy.carlauncher.map.visibleTiles
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlin.math.hypot
import com.sharkaawy.carlauncher.data.GeoPoint
import com.sharkaawy.carlauncher.data.TrackState
import com.sharkaawy.carlauncher.data.toHeadingUp
import kotlin.math.roundToInt

private val RANGES_M = listOf(100, 200, 500, 1000, 2000)

/** Map tiles are bright; this takes the glare off at night without changing the colours. */
private val DIM_MAP = ColorFilter.colorMatrix(
    ColorMatrix(floatArrayOf(0.62f, 0f, 0f, 0f, 0f, 0f, 0.62f, 0f, 0f, 0f, 0f, 0f, 0.68f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
)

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
    tiles: TileLayer?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val here = track.points.lastOrNull()
    val radius = viewRadiusM(speedKmh)
    val ring = RANGES_M.lastOrNull { it <= radius * 0.9f } ?: RANGES_M.first()

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    // The map keeps the car at (50 %, 74 %) and rotates around it, so the farthest corner decides how much to load.
    val pxPerM = if (canvasSize.height > 0) canvasSize.height * 0.68f / radius else 1f
    val zoom = if (here != null && tiles != null) bestZoom(here.lat, pxPerM.toDouble(), tiles.minZoom, tiles.maxZoom) else 0
    val wanted = remember(here, zoom, canvasSize, tiles) {
        if (here == null || tiles == null || canvasSize.height == 0) {
            emptyList()
        } else {
            val reach = hypot(canvasSize.width * 0.5f, canvasSize.height * 0.74f) / pxPerM
            visibleTiles(here, reach.toDouble(), zoom)
        }
    }
    if (tiles != null) {
        // Asks again every so often: a connection that was missing a minute ago may be back (phone hotspot).
        LaunchedEffect(wanted) {
            while (true) {
                tiles.request(wanted)
                delay(15_000)
            }
        }
    }

    Glass(modifier, RoundedCornerShape(24.dp), onClick = onClick) {
        Canvas(Modifier.fillMaxSize().onSizeChanged { canvasSize = it }) {
            // The car sits low on the map so most of the space shows the road ahead.
            val cx = size.width / 2f
            val cy = size.height * 0.74f
            val pxPerM = size.height * 0.68f / radius
            fun at(p: GeoPoint): Offset? {
                val o = here ?: return null
                val (x, y) = toHeadingUp(o, p, track.headingDeg)
                return Offset(cx + x * pxPerM, cy - y * pxPerM)
            }

            if (here != null && tiles != null) {
                rotate(-track.headingDeg.toFloat(), Offset(cx, cy)) {
                    for (t in wanted) {
                        val own = tiles.images[t]
                        val stand = if (own == null) tiles.standInFor(t) else null
                        val image = own ?: stand?.first ?: continue
                        val (e1, n1) = offsetMeters(here, GeoPoint(tileNorthLat(t.y, t.z), tileWestLon(t.x, t.z)))
                        val (e2, n2) = offsetMeters(here, GeoPoint(tileNorthLat(t.y + 1, t.z), tileWestLon(t.x + 1, t.z)))
                        val left = (cx + e1 * pxPerM).roundToInt()
                        val top = (cy - n1 * pxPerM).roundToInt()
                        drawImage(
                            image, if (stand != null) IntOffset(stand.second.x, stand.second.y) else IntOffset.Zero,
                            if (stand != null) IntSize(stand.second.size, stand.second.size) else IntSize(image.width, image.height),
                            IntOffset(left, top), IntSize(((e2 - e1) * pxPerM).roundToInt() + 1, ((n1 - n2) * pxPerM).roundToInt() + 1),
                            colorFilter = DIM_MAP,
                        )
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
                    // A dark edge keeps the route readable on top of the map tiles.
                    if (tiles != null) drawLine(Color.Black.copy(alpha = a * 0.6f), pts[i - 1], pts[i], size.minDimension * 0.05f, StrokeCap.Round)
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
        if (tiles != null && tiles.images.isNotEmpty()) {
            Text(
                "© OpenStreetMap", fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            )
        }
        // Compass: the N turns as the map turns, so north is always shown.
        Box(Modifier.align(Alignment.TopStart).padding(10.dp).rotate(-track.headingDeg.toFloat())) {
            Text("N", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

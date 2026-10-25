package com.sharkaawy.carlauncher.map

import com.sharkaawy.carlauncher.data.GeoPoint
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

/** One 256×256 map tile in the usual web-map ("slippy map") numbering. */
data class TileId(val z: Int, val x: Int, val y: Int)

private const val EARTH_CIRCUMFERENCE_M = 40_075_016.686
private const val MAX_LAT = 85.0511

private fun tilesAcross(z: Int) = 1 shl z

fun tileX(lon: Double, z: Int): Int = floor((lon + 180.0) / 360.0 * tilesAcross(z)).toInt().coerceIn(0, tilesAcross(z) - 1)

fun tileY(lat: Double, z: Int): Int {
    val r = Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT))
    return floor((1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * tilesAcross(z)).toInt().coerceIn(0, tilesAcross(z) - 1)
}

/** Longitude of the tile's west edge. */
fun tileWestLon(x: Int, z: Int): Double = x.toDouble() / tilesAcross(z) * 360.0 - 180.0

/** Latitude of the tile's north edge. */
fun tileNorthLat(y: Int, z: Int): Double = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * y.toDouble() / tilesAcross(z)))))

/** Metres covered by one pixel of a 256 px tile at [lat]. */
fun metersPerPixel(lat: Double, z: Int): Double = EARTH_CIRCUMFERENCE_M * cos(Math.toRadians(lat)) / (256.0 * tilesAcross(z))

/**
 * The zoom level whose pixels are about as big as the screen's: [pxPerMeter] screen pixels per metre.
 * Clamped to what the tile source has; looking closer than that just enlarges its sharpest level.
 */
fun bestZoom(lat: Double, pxPerMeter: Double, minZoom: Int, maxZoom: Int): Int {
    val ideal = ln(EARTH_CIRCUMFERENCE_M * cos(Math.toRadians(lat)) * pxPerMeter / 256.0) / ln(2.0)
    return ideal.roundToInt().coerceIn(minZoom, max(minZoom, maxZoom))
}

/** Every tile that touches the square of half-side [radiusM] around [center]. */
fun visibleTiles(center: GeoPoint, radiusM: Double, z: Int): List<TileId> {
    val dLat = radiusM / 110_540.0
    val dLon = radiusM / (111_320.0 * max(0.05, cos(Math.toRadians(center.lat))))
    val x0 = tileX(center.lon - dLon, z)
    val x1 = tileX(center.lon + dLon, z)
    val y0 = tileY(center.lat + dLat, z)
    val y1 = tileY(center.lat - dLat, z)
    return buildList {
        for (y in min(y0, y1)..max(y0, y1)) for (x in min(x0, x1)..max(x0, x1)) add(TileId(z, x, y))
    }
}

/** MBTiles stores rows from the south (TMS); web maps count from the north. */
fun tmsRow(z: Int, y: Int): Int = tilesAcross(z) - 1 - y

fun tileUrl(template: String, t: TileId): String = template.replace("{z}", t.z.toString()).replace("{x}", t.x.toString()).replace("{y}", t.y.toString())

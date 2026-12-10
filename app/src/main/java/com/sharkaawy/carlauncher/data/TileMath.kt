package com.sharkaawy.carlauncher.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.tan

/** The arithmetic of web-map tiles (the 256-px squares OpenStreetMap serves), kept apart from Android so it can be tested. */
object TileMath {
    const val SIZE = 256
    private const val EARTH_M = 40_075_016.686

    /** Where [lon] is on the world map at zoom [z], in tile pixels from the left edge. */
    fun worldX(lon: Double, z: Int): Double = (lon + 180.0) / 360.0 * (1L shl z) * SIZE

    /** Where [lat] is on the world map at zoom [z], in tile pixels from the top edge. */
    fun worldY(lat: Double, z: Int): Double {
        val r = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        return (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * (1L shl z) * SIZE
    }

    /** Tile pixels per metre at [lat] and zoom [z]. */
    fun pxPerMeter(lat: Double, z: Int): Double = (1L shl z) * SIZE / (EARTH_M * cos(Math.toRadians(lat)))

    /** The zoom whose tiles are closest to the size the screen wants: [screenPxPerM] pixels for each metre. */
    fun zoomFor(screenPxPerM: Double, lat: Double): Int {
        if (screenPxPerM <= 0.0) return MIN_ZOOM
        return log2(screenPxPerM * EARTH_M * cos(Math.toRadians(lat)) / SIZE).roundToInt().coerceIn(MIN_ZOOM, MAX_ZOOM)
    }

    /** A tile's identity packed in one Long (zoom, x, y). */
    fun key(z: Int, x: Int, y: Int): Long = (z.toLong() shl 56) or (x.toLong() shl 28) or y.toLong()

    /** Every tile at zoom [z] that touches the circle of [radiusM] metres around the point. */
    fun tilesAround(lat: Double, lon: Double, radiusM: Double, z: Int): List<Pair<Int, Int>> {
        val max = (1 shl z) - 1
        val cx = worldX(lon, z)
        val cy = worldY(lat, z)
        val r = radiusM * pxPerMeter(lat, z)
        val x0 = floor((cx - r) / SIZE).toInt().coerceIn(0, max)
        val x1 = floor((cx + r) / SIZE).toInt().coerceIn(0, max)
        val y0 = floor((cy - r) / SIZE).toInt().coerceIn(0, max)
        val y1 = floor((cy + r) / SIZE).toInt().coerceIn(0, max)
        return (y0..y1).flatMap { y -> (x0..x1).map { x -> x to y } }
    }

    const val MIN_ZOOM = 3
    const val MAX_ZOOM = 17
}

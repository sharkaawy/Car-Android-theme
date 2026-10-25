package com.sharkaawy.carlauncher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class GeoPoint(val lat: Double, val lon: Double)

private const val M_PER_DEG_LAT = 110_540.0
private const val M_PER_DEG_LON = 111_320.0

/** East/north offset in metres of [p] from [origin]. Flat-earth maths is exact enough within a few km. */
fun offsetMeters(origin: GeoPoint, p: GeoPoint): Pair<Double, Double> =
    (p.lon - origin.lon) * M_PER_DEG_LON * cos(Math.toRadians(origin.lat)) to (p.lat - origin.lat) * M_PER_DEG_LAT

fun distanceMeters(a: GeoPoint, b: GeoPoint): Double = offsetMeters(a, b).let { hypot(it.first, it.second) }

/** Compass bearing from [a] to [b], 0 = north, clockwise, in [0, 360). */
fun bearingDegrees(a: GeoPoint, b: GeoPoint): Double {
    val (e, n) = offsetMeters(a, b)
    return (Math.toDegrees(atan2(e, n)) + 360.0) % 360.0
}

/**
 * Where [p] appears on a heading-up map centred on [origin]: x to the right, y forward (both in metres),
 * so a point straight ahead of the car has x = 0 and y > 0.
 */
fun toHeadingUp(origin: GeoPoint, p: GeoPoint, headingDeg: Double): Pair<Float, Float> {
    val (e, n) = offsetMeters(origin, p)
    val t = Math.toRadians(headingDeg)
    return (e * cos(t) - n * sin(t)).toFloat() to (e * sin(t) + n * cos(t)).toFloat()
}

data class TrackState(val points: List<GeoPoint> = emptyList(), val headingDeg: Double = 0.0)

/**
 * The last stretch of the route, kept in memory for the dashboard's live map. A point is only added after the car
 * has moved [minStepM] (GPS jitter while standing still would otherwise draw a scribble), and the heading is the
 * direction of the last real movement.
 */
class LiveTrack(private val maxPoints: Int = 300, private val minStepM: Double = 8.0) {
    private val _state = MutableStateFlow(TrackState())
    val state: StateFlow<TrackState> = _state.asStateFlow()

    fun add(p: GeoPoint) {
        val cur = _state.value
        val last = cur.points.lastOrNull()
        if (last == null) {
            _state.value = TrackState(listOf(p), cur.headingDeg)
            return
        }
        if (distanceMeters(last, p) < minStepM) return
        _state.value = TrackState((cur.points + p).takeLast(maxPoints), bearingDegrees(last, p))
    }
}

/** Live fuel use: litres per 100 km while moving, litres per hour while standing. */
sealed interface Consumption {
    data class PerHundredKm(val value: Float) : Consumption
    data class PerHour(val value: Float) : Consumption
}

private const val AIR_FUEL_RATIO = 14.7f   // petrol, stoichiometric
private const val PETROL_G_PER_L = 745f
private const val MOVING_KMH = 5f

/** Petrol burnt per hour for [airGs] grams of air per second, at the ideal air/fuel ratio. */
fun airToFuelLph(airGs: Float): Float = airGs * 3600f / (AIR_FUEL_RATIO * PETROL_G_PER_L)

/**
 * Air entering the engine in g/s from the manifold pressure (speed-density), for cars that have no air-flow sensor:
 * each intake fills the cylinders with air at the manifold's density, scaled by how well the engine breathes.
 * Good to roughly ±20 %, which is enough to see how heavy-footed a drive was.
 */
fun estimateAirflowGs(mapKpa: Float, rpm: Float, intakeC: Float, displacementL: Float, volumetricEfficiency: Float = 0.85f): Float {
    val densityGPerL = mapKpa * 1000f / (287.05f * (intakeC + 273.15f)) // kg/m³ is g/L
    return densityGPerL * displacementL * volumetricEfficiency * (rpm / 120f) // one full intake every two turns
}

/** Fuel flow in litres per hour: from the air-flow sensor if the car has one, else estimated from manifold pressure. */
fun fuelFlowLph(maf: Float?, map: Float?, rpm: Float?, intakeC: Float?, displacementL: Float): Float? {
    if (maf != null && maf >= 0f) return airToFuelLph(maf)
    if (map == null || rpm == null || intakeC == null) return null
    return airToFuelLph(estimateAirflowGs(map, rpm, intakeC, displacementL))
}

/** Litres per 100 km while moving, litres per hour while standing. */
fun consumptionFromFlow(flowLph: Float?, speedKmh: Float?): Consumption? {
    if (flowLph == null) return null
    val v = speedKmh ?: 0f
    return if (v >= MOVING_KMH) Consumption.PerHundredKm((flowLph / v * 100f).coerceAtMost(99f)) else Consumption.PerHour(flowLph)
}

/** From the mass air flow (g/s) and speed; null when the car has no MAF sensor or the reading is nonsense. */
fun liveConsumption(mafGs: Float?, speedKmh: Float?): Consumption? {
    if (mafGs == null || mafGs < 0f) return null
    return consumptionFromFlow(airToFuelLph(mafGs), speedKmh)
}

/** Distance the fuel left in the tank should cover, or null when something is unknown. */
fun estimatedRangeKm(fuelPct: Float?, tankLiters: Int, averageL100: Float?): Int? {
    if (fuelPct == null || averageL100 == null || averageL100 <= 0f) return null
    return (fuelPct / 100f * tankLiters / averageL100 * 100f).toInt().takeIf { it > 0 }
}

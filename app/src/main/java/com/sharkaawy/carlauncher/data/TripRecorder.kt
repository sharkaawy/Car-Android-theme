package com.sharkaawy.carlauncher.data

import com.sharkaawy.carlauncher.obd.ObdData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max

private fun Float?.maxWith(other: Float?): Float? = when {
    this == null -> other
    other == null -> this
    else -> max(this, other)
}

/**
 * Records trips automatically: a trip starts when the car moves and ends after
 * [END_IDLE_SECONDS] of standing still. Distance is integrated from speed once a second.
 */
class TripRecorder(
    private val store: TripStorage,
    private val speed: StateFlow<Float?>,
    private val obd: StateFlow<ObdData>,
    /** Litres per hour the engine is burning right now, or null when the car gives nothing to work it out from. */
    private val fuelFlowLph: (ObdData) -> Float? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
    /** Where the car is now (latitude, longitude), or null without a GPS fix; with [tracks] it gives each trip a route. */
    private val position: () -> Pair<Double, Double>? = { null },
    private val tracks: TrackStore? = null,
    /** Where trips older than the previous month go (kept for good, opened on demand); without it the list is simply cut at [MAX_TRIPS]. */
    private val archive: TripArchiveStore? = null,
) {
    private val _trips = MutableStateFlow(store.load().let { l -> rollover(l).also { if (it.size != l.size) store.save(it) } })
    val trips: StateFlow<List<Trip>> = _trips.asStateFlow()

    private val _live = MutableStateFlow<Trip?>(null)
    val live: StateFlow<Trip?> = _live.asStateFlow()

    /** Called when a trip ends (the car has stood still for a few minutes), i.e. most likely: parked. */
    var onTripEnded: ((Trip) -> Unit)? = null

    private var idleSeconds = 0
    private var sinceSave = 0
    private var lastTickMs = 0L
    private var lastSpeed = 0f
    private var lastPoint: GeoPoint? = null
    private val pendingPoints = ArrayList<TrackPoint>()

    fun start(scope: CoroutineScope) {
        tracks?.keepOnly((_trips.value.map { it.id } + archive?.all().orEmpty().map { it.id }).toSet())
        scope.launch(Dispatchers.Default) {
            while (isActive) {
                tick()
                delay(1000)
            }
        }
    }

    /** One second of driving. Separate from [start] so the logic can be tested without waiting. */
    internal fun tick() {
        val v = speed.value ?: 0f
        val o = obd.value
        val moving = v >= MOVING_KMH
        val now = clock()

        // The head unit sleeps with the ignition. The timer stops with it, so the stop never counts up to "trip
        // over" and the next drive would be glued to the last one. A long gap between two ticks is such a stop.
        if (lastTickMs != 0L && now - lastTickMs > SLEEP_GAP_MS) _live.value?.let(::finish)
        lastTickMs = now

        var t = _live.value
        if (t == null) {
            if (!moving) return
            t = Trip(id = now, startMs = now, endMs = now, fuelStart = o.fuel, fuelEnd = o.fuel)
        }

        if (moving) {
            recordPoint(t.id, v, o)
            idleSeconds = 0
            t = t.copy(
                endMs = now,
                distanceKm = t.distanceKm + v / 3600f,
                movingSeconds = t.movingSeconds + 1,
                maxSpeed = max(t.maxSpeed, v),
            )
        } else {
            idleSeconds++
        }
        t = t.copy(
            maxCoolant = t.maxCoolant.maxWith(o.coolant),
            maxRpm = t.maxRpm.maxWith(o.rpm),
            fuelEnd = o.fuel ?: t.fuelEnd,
            usedLiters = t.usedLiters + (fuelFlowLph(o) ?: 0f) / 3600f,
        )
        lastSpeed = v
        _live.value = t

        when {
            idleSeconds >= END_IDLE_SECONDS -> finish(t)
            ++sinceSave >= SAVE_EVERY_SECONDS -> { sinceSave = 0; persist(t) }
        }
    }

    /** Notes where the car is, but only after it moved a few tens of metres or when something happened (hard braking, heavy fuel use). */
    private fun recordPoint(tripId: Long, v: Float, o: ObdData) {
        if (tracks == null) return
        val here = position()?.let { GeoPoint(it.first, it.second) } ?: return
        val flag = (if (TrackRules.hardBrake(lastSpeed, v, 1f)) TrackPoint.FLAG_BRAKE else 0) or
            (if (TrackRules.thirsty(fuelFlowLph(o), v)) TrackPoint.FLAG_THIRSTY else 0)
        val last = lastPoint
        val moved = if (last == null) Double.MAX_VALUE else distanceMeters(last, here)
        if (moved >= TrackRules.STEP_METERS || (flag != 0 && moved >= 5.0)) {
            pendingPoints += TrackPoint(here.lat, here.lon, v, flag)
            lastPoint = here
            if (pendingPoints.size >= WRITE_EVERY_POINTS) writePoints(tripId)
        }
    }

    private fun writePoints(tripId: Long) {
        if (pendingPoints.isEmpty()) return
        tracks?.append(tripId, pendingPoints.toList())
        pendingPoints.clear()
    }

    private fun finish(t: Trip) {
        _live.value = null
        idleSeconds = 0
        sinceSave = 0
        writePoints(t.id)
        lastPoint = null
        if (t.distanceKm >= MIN_TRIP_KM) {
            persist(t)
            onTripEnded?.invoke(t)
        } else {
            remove(t.id)
        }
    }

    /** Save the trip in progress (called when the app goes to the background / is destroyed). */
    fun flush() {
        _live.value?.let { writePoints(it.id) }
        _live.value?.takeIf { it.distanceKm >= MIN_TRIP_KM }?.let(::persist)
    }

    /** Adds trips from a backup; one that starts within a minute of a trip already here is taken as the same trip. Returns how many were new. */
    fun import(incoming: List<Trip>): Int {
        val known = _trips.value
        val fresh = incoming.filter { n -> known.none { kotlin.math.abs(it.startMs - n.startMs) < 60_000 } }.distinctBy { it.startMs }
        if (fresh.isEmpty()) return 0
        val list = rollover((known + fresh).sortedByDescending { it.startMs })
        _trips.value = list
        store.save(list)
        return fresh.size
    }

    /**
     * Trips from before the start of the previous month go to the archive (the list keeps this month and the last). They are dropped from the
     * list only once the archive has them safely written.
     */
    private fun rollover(list: List<Trip>): List<Trip> {
        val a = archive ?: return list.take(MAX_TRIPS)
        val cut = java.util.Calendar.getInstance().apply {
            timeInMillis = clock(); set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0); add(java.util.Calendar.MONTH, -1)
        }.timeInMillis
        val old = list.filter { it.startMs < cut }
        if (old.isEmpty() || !a.add(old)) return list
        return list.filter { it.startMs >= cut }
    }

    /** Every trip, the archived months too (reads files: not for the main thread). */
    fun allTrips(): List<Trip> = (_trips.value + archive?.all().orEmpty()).distinctBy { it.id }.sortedByDescending { it.startMs }

    /** Puts exactly [list] in place of everything recorded (a restored backup); the older ones move to the archive when the app starts again. */
    fun replaceAll(list: List<Trip>) {
        archive?.clear()
        val sorted = list.sortedByDescending { it.startMs }
        store.save(sorted)
        _trips.value = sorted
    }

    fun clear() {
        archive?.clear()
        _trips.value = emptyList()
        store.save(emptyList())
        tracks?.keepOnly(emptySet())
    }

    private fun persist(t: Trip) {
        val list = rollover((_trips.value.filter { it.id != t.id } + t).sortedByDescending { it.startMs })
        _trips.value = list
        store.save(list)
    }

    private fun remove(id: Long) {
        if (_trips.value.none { it.id == id }) return
        val list = _trips.value.filter { it.id != id }
        _trips.value = list
        store.save(list)
        tracks?.delete(id)
    }

    private companion object {
        const val MOVING_KMH = 3f
        const val END_IDLE_SECONDS = 180
        const val SLEEP_GAP_MS = 60_000L
        const val SAVE_EVERY_SECONDS = 15
        const val MIN_TRIP_KM = 0.3f
        const val MAX_TRIPS = 1000
        const val WRITE_EVERY_POINTS = 10
    }
}

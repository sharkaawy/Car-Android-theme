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
 * Records trips automatically: a trip starts when the car moves and ends when the drive is over. How long a stop may last depends on the
 * engine: running (traffic, a drive-through) keeps the trip for [END_IDLE_ENGINE_ON] seconds, off ends it after [END_IDLE_ENGINE_OFF],
 * and with no OBD to tell, [END_IDLE_NO_OBD]. Seconds with no speed at all (no GPS, no OBD) are not counted as standing still.
 * Distance is integrated from speed once a second. A trip cut short by the app being restarted is carried on.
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
    /** When the unit last booted (ms); a trip that ended before that is over (the ignition was off), one after it was cut by an app restart. */
    private val bootTimeMs: () -> Long = { 0L },
    /** The id of the trip being recorded, kept across app restarts (0 = none). */
    private val loadLiveId: () -> Long = { 0L },
    private val saveLiveId: (Long) -> Unit = {},
) {
    private val _trips = MutableStateFlow(store.load().let { l -> rollover(l).also { if (it.size != l.size) store.save(it) } })
    val trips: StateFlow<List<Trip>> = _trips.asStateFlow()

    private val _live = MutableStateFlow<Trip?>(null)
    val live: StateFlow<Trip?> = _live.asStateFlow()

    /** Called when a trip ends (the car has stood still for a few minutes), i.e. most likely: parked. */
    var onTripEnded: ((Trip) -> Unit)? = null

    private var idleSeconds = 0
    private var unknownSeconds = 0
    /** OBD gave the engine speed during this trip: losing it while standing then means the engine (and the adapter) went off. */
    private var obdSeen = false
    private var sinceSave = 0
    private var lastTickMs = 0L
    private var lastSpeed = 0f
    private var movingCarry = 0f
    private var lastPoint: GeoPoint? = null
    private val pendingPoints = ArrayList<TrackPoint>()

    fun start(scope: CoroutineScope) {
        resumeCutTrip()
        tracks?.keepOnly((_trips.value.map { it.id } + archive?.all().orEmpty().map { it.id }).toSet())
        scope.launch(Dispatchers.Default) {
            while (isActive) {
                tick()
                delay(1000)
            }
        }
    }

    /** After an app restart: the trip that was being recorded goes on, when it was saved minutes ago and the unit did not reboot since. */
    internal fun resumeCutTrip() {
        val id = loadLiveId()
        if (id == 0L || _live.value != null) return
        val t = _trips.value.firstOrNull { it.id == id }
        if (t != null && clock() - t.endMs in 0..RESUME_MS && bootTimeMs() < t.endMs) {
            _live.value = t
            idleSeconds = 0
            unknownSeconds = 0
        } else saveLiveId(0L)
    }

    /** One second of driving. Separate from [start] so the logic can be tested without waiting. */
    internal fun tick() {
        val known = speed.value
        val v = known ?: 0f
        val o = obd.value
        val moving = v >= MOVING_KMH
        val now = clock()

        // The head unit sleeps with the ignition. The timer stops with it, so the stop never counts up to "trip
        // over" and the next drive would be glued to the last one. A long gap between two ticks is such a stop.
        if (lastTickMs != 0L && now - lastTickMs > SLEEP_GAP_MS) _live.value?.let(::finish)
        val secs = tickSeconds(lastTickMs, now)
        lastTickMs = now

        var t = _live.value
        if (t == null) {
            if (!moving) return
            t = Trip(id = now, startMs = now, endMs = now, fuelStart = o.fuel, fuelEnd = o.fuel)
            obdSeen = false
            saveLiveId(t.id)
        }
        if (o.rpm != null) obdSeen = true

        // Engine off: it says 0 rpm, or the OBD adapter (powered by the car) went quiet after having talked during this trip.
        val engineOff = (o.rpm != null && o.rpm < ENGINE_RUNNING_RPM) || (o.rpm == null && obdSeen)
        val engineOn = o.rpm != null && o.rpm >= ENGINE_RUNNING_RPM
        if (moving) {
            recordPoint(t.id, v, o)
            idleSeconds = 0
            unknownSeconds = 0
            movingCarry += secs
            val whole = movingCarry.toInt(); movingCarry -= whole
            t = t.copy(
                endMs = now,
                distanceKm = t.distanceKm + v * secs / 3600f,
                movingSeconds = t.movingSeconds + whole,
                maxSpeed = max(t.maxSpeed, v),
            )
        } else if (known == null && !engineOff) {
            // No speed from anywhere (a tunnel, the adapter reconnecting): not a stop. Only a very long silence ends the trip.
            unknownSeconds++
        } else {
            idleSeconds++
        }
        t = t.copy(
            maxCoolant = t.maxCoolant.maxWith(o.coolant),
            maxRpm = t.maxRpm.maxWith(o.rpm),
            fuelEnd = o.fuel ?: t.fuelEnd,
            usedLiters = t.usedLiters + (fuelFlowLph(o) ?: 0f) * secs / 3600f,
        )
        lastSpeed = v
        _live.value = t

        val idleLimit = when {
            engineOn -> END_IDLE_ENGINE_ON
            engineOff -> END_IDLE_ENGINE_OFF
            else -> END_IDLE_NO_OBD
        }
        when {
            idleSeconds >= idleLimit || unknownSeconds >= END_UNKNOWN_SECONDS -> finish(t)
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
        saveLiveId(0L)
        idleSeconds = 0
        unknownSeconds = 0
        sinceSave = 0
        writePoints(t.id)
        lastPoint = null
        movingCarry = 0f
        val fixed = tracks?.let { checkedByRoute(t, it.load(t.id)) } ?: t
        if (fixed.distanceKm >= MIN_TRIP_KM) {
            persist(fixed)
            onTripEnded?.invoke(fixed)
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

    /** Joins trip [id] to the one just before it (one drive split in two); its route is moved over. False when there is no earlier trip. */
    fun mergeWithPrevious(id: Long): Boolean {
        val sorted = _trips.value.sortedBy { it.startMs }
        val i = sorted.indexOfFirst { it.id == id }
        if (i <= 0 || _live.value?.id == id || _live.value?.id == sorted[i - 1].id) return false
        joinInto(sorted[i - 1], sorted[i])
        return true
    }

    /**
     * Joins trips that follow each other with at most [maxGapMs] between the end of one and the start of the next: drives that the
     * older rules split at a short stop. Returns how many joins were made.
     */
    fun mergeShortGaps(maxGapMs: Long = MERGE_GAP_MS): Int {
        var joins = 0
        while (true) {
            val sorted = _trips.value.filter { it.id != _live.value?.id }.sortedBy { it.startMs }
            val pair = sorted.zipWithNext().firstOrNull { (a, b) -> b.startMs - a.endMs in 0..maxGapMs } ?: return joins
            joinInto(pair.first, pair.second)
            joins++
        }
    }

    private fun joinInto(first: Trip, second: Trip) {
        val joined = joinTrips(first, second)
        tracks?.let { tr -> tr.load(second.id).takeIf { it.isNotEmpty() }?.let { tr.append(first.id, it) }; tr.delete(second.id) }
        val list = rollover((_trips.value.filter { it.id != first.id && it.id != second.id } + joined).sortedByDescending { it.startMs })
        _trips.value = list
        store.save(list)
    }

    /**
     * Trips recorded before the distance was counted by the real time between readings: where the trip's route says it was longer,
     * its distance (and the moving time, in step) is set from the route. Returns how many trips were corrected.
     */
    fun repairFromRoutes(): Int {
        val tr = tracks ?: return 0
        var n = 0
        val list = _trips.value.map { t ->
            if (t.id == _live.value?.id) t else checkedByRoute(t, tr.load(t.id)).also { if (it !== t) n++ }
        }
        if (n > 0) { _trips.value = list; store.save(list) }
        return n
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

    companion object {
        /** One drive from two pieces: [first] then [second]. */
        fun joinTrips(first: Trip, second: Trip): Trip = first.copy(
            endMs = maxOf(first.endMs, second.endMs),
            distanceKm = first.distanceKm + second.distanceKm,
            maxSpeed = max(first.maxSpeed, second.maxSpeed),
            movingSeconds = first.movingSeconds + second.movingSeconds,
            maxCoolant = first.maxCoolant.maxWith(second.maxCoolant),
            maxRpm = first.maxRpm.maxWith(second.maxRpm),
            fuelStart = first.fuelStart ?: second.fuelStart,
            fuelEnd = second.fuelEnd ?: first.fuelEnd,
            usedLiters = first.usedLiters + second.usedLiters,
        )

        /**
         * How long the last reading stands for. The timer asks every second, but a busy unit can be late; a late tick counts its
         * real length (up to [MAX_TICK_S]) so no distance is lost. Ticks on time (or a clock that does not move) count one second.
         */
        fun tickSeconds(lastMs: Long, nowMs: Long): Float {
            val d = (nowMs - lastMs) / 1000f
            // a gap longer than a sleep is the unit waking up, not driving
            return if (lastMs == 0L || d < 1.5f || nowMs - lastMs > SLEEP_GAP_MS) 1f else d.coerceAtMost(MAX_TICK_S)
        }

        /** The length of a route: the steps between its points, leaving out jumps too long to be one step (a lost fix). */
        fun routeKm(points: List<TrackPoint>): Float =
            (points.zipWithNext().sumOf { (a, b) -> distanceMeters(GeoPoint(a.lat, a.lon), GeoPoint(b.lat, b.lon)).takeIf { it < MAX_STEP_M } ?: 0.0 } / 1000.0).toFloat()

        /** [t] with its distance set from its route when the route is clearly longer (the counted distance missed some driving). */
        fun checkedByRoute(t: Trip, points: List<TrackPoint>): Trip {
            if (points.size < 10) return t
            val km = routeKm(points)
            if (km < MIN_TRIP_KM || km <= t.distanceKm * ROUTE_LONGER) return t
            val scale = if (t.distanceKm > 0f) km / t.distanceKm else 1f
            val span = ((t.endMs - t.startMs) / 1000).toInt()
            val moving = (t.movingSeconds * scale).toInt().coerceAtMost(span.coerceAtLeast(t.movingSeconds))
            return t.copy(distanceKm = km, movingSeconds = moving)
        }

        const val MAX_TICK_S = 10f
        const val MAX_STEP_M = 2000.0
        const val ROUTE_LONGER = 1.08f
        const val MOVING_KMH = 3f
        const val ENGINE_RUNNING_RPM = 300f
        const val END_IDLE_ENGINE_ON = 15 * 60
        const val END_IDLE_ENGINE_OFF = 120
        const val END_IDLE_NO_OBD = 5 * 60
        const val END_UNKNOWN_SECONDS = 15 * 60
        const val RESUME_MS = 10 * 60_000L
        const val MERGE_GAP_MS = 5 * 60_000L
        const val SLEEP_GAP_MS = 60_000L
        const val SAVE_EVERY_SECONDS = 15
        const val MIN_TRIP_KM = 0.3f
        const val MAX_TRIPS = 1000
        const val WRITE_EVERY_POINTS = 10
    }
}

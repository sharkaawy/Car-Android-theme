package com.sharkaawy.carlauncher.data

import android.content.Context
import java.io.File
import java.util.Locale

/** One recorded spot of a trip: where, how fast, and whether something happened there ([FLAG_BRAKE], [FLAG_THIRSTY]). */
data class TrackPoint(val lat: Double, val lon: Double, val speedKmh: Float, val flag: Int = 0) {
    val hardBrake get() = flag and FLAG_BRAKE != 0
    val thirsty get() = flag and FLAG_THIRSTY != 0

    companion object {
        const val FLAG_BRAKE = 1
        const val FLAG_THIRSTY = 2
    }
}

/** The two events worth marking on the route, and the text form of a point. All pure. */
object TrackRules {
    /** Braking harder than about 0.3 g (3 m/s²) from at least 20 km/h: the speed drop in [dtSeconds] is what is measured. */
    fun hardBrake(previousKmh: Float, nowKmh: Float, dtSeconds: Float, limitMs2: Float = 3f): Boolean =
        previousKmh >= 20f && dtSeconds > 0f && (previousKmh - nowKmh) / 3.6f / dtSeconds >= limitMs2

    /** Burning more than [limitL100] litres per 100 km right now (only judged above 20 km/h, where the figure means something). */
    fun thirsty(flowLph: Float?, speedKmh: Float, limitL100: Float = 18f): Boolean =
        flowLph != null && speedKmh >= 20f && flowLph / speedKmh * 100f >= limitL100

    /** Points are only written down after the car has moved this far, which keeps a long trip small. */
    const val STEP_METERS = 25.0

    fun encode(p: TrackPoint): String = String.format(Locale.US, "%.6f,%.6f,%.0f,%d", p.lat, p.lon, p.speedKmh, p.flag)

    fun decode(line: String): TrackPoint? {
        val c = line.split(',')
        if (c.size < 3) return null
        return TrackPoint(
            c[0].toDoubleOrNull() ?: return null, c[1].toDoubleOrNull() ?: return null,
            c[2].toFloatOrNull() ?: return null, c.getOrNull(3)?.toIntOrNull() ?: 0,
        )
    }
}

/** Routes of the trips: one small text file per trip, written as the trip goes on. */
class TrackStore(context: Context) {
    private val dir = File(context.filesDir, "tracks")

    private fun file(tripId: Long) = File(dir, "$tripId.csv")

    @Synchronized
    fun append(tripId: Long, points: List<TrackPoint>) {
        if (points.isEmpty()) return
        runCatching {
            dir.mkdirs()
            file(tripId).appendText(points.joinToString("") { TrackRules.encode(it) + "\n" })
        }
    }

    @Synchronized
    fun load(tripId: Long): List<TrackPoint> =
        runCatching { file(tripId).readLines().mapNotNull(TrackRules::decode) }.getOrDefault(emptyList())

    @Synchronized
    fun delete(tripId: Long) { runCatching { file(tripId).delete() } }

    /** Removes the routes of trips that are no longer in the list (the list keeps only the newest 1000). */
    @Synchronized
    fun keepOnly(tripIds: Set<Long>) {
        dir.listFiles()?.forEach { f ->
            val id = f.name.removeSuffix(".csv").toLongOrNull()
            if (id == null || id !in tripIds) runCatching { f.delete() }
        }
    }
}

package com.sharkaawy.carlauncher.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** GPS speed in km/h, used when no OBD adapter is connected. */
class GpsSpeed(private val context: Context) {
    private val _speed = MutableStateFlow<Float?>(null)
    val speedKmh: StateFlow<Float?> = _speed.asStateFlow()

    /** Last known (latitude, longitude). Deliberately not cleared when the fix is lost. */
    private val _fix = MutableStateFlow<Pair<Double, Double>?>(null)
    val lastFix: StateFlow<Pair<Double, Double>?> = _fix.asStateFlow()
    private var started = false

    private val handler = Handler(Looper.getMainLooper())
    private val clearStale = Runnable { _speed.value = null }

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            _fix.value = location.latitude to location.longitude
            _speed.value = if (location.hasSpeed()) location.speed * 3.6f else null
            // No fix for a few seconds (tunnel, parking garage) means "unknown", not "still doing 60".
            handler.removeCallbacks(clearStale)
            handler.postDelayed(clearStale, STALE_MS)
        }
        @Deprecated("Required on API < 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) { handler.removeCallbacks(clearStale); _speed.value = null }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (started) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val lm = context.getSystemService(LocationManager::class.java)
        // Asked for even while the GPS provider is switched off: the listener then starts receiving as soon as it is switched on
        // (for example by a maps app asking to turn location on), instead of staying deaf until the next time the app opens.
        started = runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener) }.isSuccess
    }


    fun stop() {
        handler.removeCallbacks(clearStale)
        context.getSystemService(LocationManager::class.java).removeUpdates(listener)
        started = false
    }

    private companion object { const val STALE_MS = 4_000L }
}

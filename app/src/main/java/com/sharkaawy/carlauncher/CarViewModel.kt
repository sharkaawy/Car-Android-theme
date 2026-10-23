package com.sharkaawy.carlauncher

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sharkaawy.carlauncher.data.AlertLevel
import com.sharkaawy.carlauncher.data.AlertSound
import com.sharkaawy.carlauncher.data.AlertSource
import com.sharkaawy.carlauncher.data.GpsSpeed
import com.sharkaawy.carlauncher.data.ObdMode
import com.sharkaawy.carlauncher.data.Prefs
import com.sharkaawy.carlauncher.data.TempAlert
import com.sharkaawy.carlauncher.data.TempAlertMonitor
import com.sharkaawy.carlauncher.data.Thresholds
import com.sharkaawy.carlauncher.data.TripRecorder
import com.sharkaawy.carlauncher.data.TripStore
import com.sharkaawy.carlauncher.media.MediaHub
import com.sharkaawy.carlauncher.obd.ObdRepository
import com.sharkaawy.carlauncher.obd.ObdStatus
import com.sharkaawy.carlauncher.radio.RadioController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CarViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    private val obdRepo = ObdRepository(app, viewModelScope)
    private val gps = GpsSpeed(app)

    val obd = obdRepo.data
    val obdStatus = obdRepo.status
    val media = MediaHub.state
    val radio = RadioController(app, prefs)

    /** OBD speed when available, GPS speed otherwise. Eager so the trip recorder can read `.value`. */
    val speedKmh: StateFlow<Float?> = combine(obd, gps.speedKmh) { o, g -> o.speed ?: g }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // ---- Trips ----
    private val recorder = TripRecorder(TripStore(app), viewModelScope, speedKmh, obd)
    val trips = recorder.trips
    val liveTrip = recorder.live
    fun clearTrips() = recorder.clear()
    fun flushTrip() = recorder.flush()

    private val _tankLiters = MutableStateFlow(prefs.tankLiters)
    val tankLiters: StateFlow<Int> = _tankLiters.asStateFlow()
    fun setTankLiters(v: Int) { val c = v.coerceIn(20, 120); prefs.tankLiters = c; _tankLiters.value = c }

    // ---- Temperature alerts ----
    private val monitor = TempAlertMonitor()
    private val sound = AlertSound()

    private val _thresholds = MutableStateFlow(prefs.thresholds())
    val thresholds: StateFlow<Thresholds> = _thresholds.asStateFlow()

    private val _alertSound = MutableStateFlow(prefs.alertSound)
    val alertSound: StateFlow<Boolean> = _alertSound.asStateFlow()

    /** (level that was dismissed, until-when). Dismissing hides the banner for 2 min unless it gets worse. */
    private val snooze = MutableStateFlow<Pair<AlertLevel, Long>?>(null)
    private val testAlert = MutableStateFlow<TempAlert?>(null)

    private val rawAlert = combine(obd, _thresholds) { d, t -> monitor.evaluate(d, t) }

    val alert: StateFlow<TempAlert?> = combine(rawAlert, snooze, testAlert) { a, s, test ->
        when {
            test != null -> test
            a == null -> null
            s != null && a.level <= s.first && System.currentTimeMillis() < s.second -> null
            else -> a
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch { rawAlert.collect { if (it == null) snooze.value = null } }
        viewModelScope.launch {
            // Warn: one beep. Danger: repeat every 4s until it cools down or is dismissed.
            alert.map { it?.level }.distinctUntilChanged().collectLatest { level ->
                if (!_alertSound.value) return@collectLatest
                when (level) {
                    AlertLevel.WARN -> sound.beep(urgent = false)
                    AlertLevel.DANGER -> while (true) { sound.beep(urgent = true); delay(4000) }
                    else -> Unit
                }
            }
        }
    }

    fun dismissAlert() {
        val a = alert.value ?: return
        if (testAlert.value != null) { testAlert.value = null; return }
        snooze.value = a.level to System.currentTimeMillis() + SNOOZE_MS
        viewModelScope.launch { delay(SNOOZE_MS); snooze.value = null }
    }

    fun previewAlert() {
        viewModelScope.launch {
            testAlert.value = TempAlert(AlertSource.COOLANT, AlertLevel.DANGER, _thresholds.value.coolantDanger + 3f)
            delay(6000)
            testAlert.value = null
        }
    }

    fun setThresholds(t: Thresholds) {
        prefs.coolantWarn = t.coolantWarn; prefs.coolantDanger = t.coolantDanger
        prefs.oilWarn = t.oilWarn; prefs.oilDanger = t.oilDanger
        _thresholds.value = t
    }

    fun setAlertSound(on: Boolean) { prefs.alertSound = on; _alertSound.value = on }

    // ---- UI settings ----
    private val _accent = MutableStateFlow(prefs.accentIndex)
    val accentIndex: StateFlow<Int> = _accent.asStateFlow()

    private val _obdMode = MutableStateFlow(prefs.obdMode)
    val obdMode: StateFlow<ObdMode> = _obdMode.asStateFlow()

    private val _btAddress = MutableStateFlow(prefs.btAddress)
    val btAddress: StateFlow<String?> = _btAddress.asStateFlow()

    fun pairedDevices() = obdRepo.pairedDevices()

    /** Called once runtime permissions have been answered (and whenever the app resumes). */
    fun onPermissionsReady() {
        gps.start()
        MediaHub.start(getApplication())
        if (prefs.autoConnect && obdStatus.value is ObdStatus.Disconnected && canConnect()) {
            connectObd()
        }
    }

    private fun canConnect() = when (prefs.obdMode) {
        ObdMode.BLUETOOTH -> prefs.btAddress != null
        ObdMode.WIFI -> true
    }

    fun connectObd() = obdRepo.connect(prefs.obdConfig())
    fun disconnectObd() = obdRepo.disconnect()

    fun setObdMode(m: ObdMode) { prefs.obdMode = m; _obdMode.value = m }
    fun setBtAddress(a: String) { prefs.btAddress = a; _btAddress.value = a }
    fun setAccent(i: Int) { prefs.accentIndex = i; _accent.value = i }

    override fun onCleared() {
        recorder.flush()
        sound.release()
        gps.stop()
    }

    private companion object { const val SNOOZE_MS = 120_000L }
}

package com.sharkaawy.carlauncher

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sharkaawy.carlauncher.data.AlertLevel
import com.sharkaawy.carlauncher.data.AppsRepository
import com.sharkaawy.carlauncher.data.Navigation
import com.sharkaawy.carlauncher.data.PlacesRepository
import com.sharkaawy.carlauncher.data.formatCoordinates
import com.sharkaawy.carlauncher.data.collectDeviceInfo
import com.sharkaawy.carlauncher.data.radioApps
import com.sharkaawy.carlauncher.data.AlertSound
import com.sharkaawy.carlauncher.data.AlertSource
import com.sharkaawy.carlauncher.data.DueState
import com.sharkaawy.carlauncher.data.GpsSpeed
import com.sharkaawy.carlauncher.data.Maintenance
import com.sharkaawy.carlauncher.data.MaintenanceItem
import com.sharkaawy.carlauncher.data.MaintenanceRepository
import com.sharkaawy.carlauncher.data.MaintenanceStatus
import com.sharkaawy.carlauncher.data.Odometer
import com.sharkaawy.carlauncher.data.ObdMode
import com.sharkaawy.carlauncher.data.Prefs
import com.sharkaawy.carlauncher.data.CarAlert
import com.sharkaawy.carlauncher.data.CarAlertMonitor
import com.sharkaawy.carlauncher.data.Thresholds
import com.sharkaawy.carlauncher.data.TripRecorder
import com.sharkaawy.carlauncher.data.TripStore
import com.sharkaawy.carlauncher.media.MediaHub
import com.sharkaawy.carlauncher.obd.looksLikeObdAdapter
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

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

    // ---- Maps ----
    private val placesRepo = PlacesRepository(app)
    val places = placesRepo.places
    val lastFix = gps.lastFix
    fun mapsInstalled() = Navigation.isMapsInstalled(getApplication())
    fun openMaps() = Navigation.openMaps(getApplication())
    fun navigate(query: String) = Navigation.navigate(getApplication(), query)
    fun savePlace(name: String, query: String) = placesRepo.add(name.ifBlank { query.take(40) }, query)
    fun deletePlace(id: Long) = placesRepo.remove(id)

    /** Saves the last GPS position as a place — handy for "where did I park". False if there is no fix yet. */
    fun saveCurrentLocation(name: String): Boolean {
        val fix = lastFix.value ?: return false
        val label = name.ifBlank {
            getApplication<Application>().getString(R.string.maps_here_default) + " " +
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
        }
        placesRepo.add(label, formatCoordinates(fix.first, fix.second))
        return true
    }

    // ---- Apps ----
    private val appsRepo = AppsRepository(app)
    val apps = appsRepo.apps
    fun refreshApps() { viewModelScope.launch { appsRepo.refresh() } }
    fun launchApp(packageName: String) = appsRepo.launch(packageName)

    // ---- Trips ----
    private val recorder = TripRecorder(TripStore(app), speedKmh, obd).also { it.start(viewModelScope) }
    val trips = recorder.trips
    val liveTrip = recorder.live
    fun clearTrips() = recorder.clear()
    fun flushTrip() { recorder.flush(); odometer.flush() }

    // ---- Odometer & maintenance ----
    private val odometer = Odometer(prefs, speedKmh).also { it.start(viewModelScope) }
    val odometerKm: StateFlow<Double> = odometer.km
    fun setOdometer(km: Double) = odometer.set(km)

    private val maintenance = MaintenanceRepository(app)
    private val minuteClock = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }

    val maintenanceStatuses: StateFlow<List<MaintenanceStatus>> =
        combine(maintenance.items, odometer.km, minuteClock) { items, odo, now ->
            items.map { Maintenance.status(it, odo, now) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun markMaintenanceDone(id: String) =
        maintenance.markDone(id, odometer.km.value, System.currentTimeMillis())
    fun updateMaintenance(id: String, change: (MaintenanceItem) -> MaintenanceItem) = maintenance.update(id, change)

    /**
     * Banner for the most urgent due item. It only appears while the car is stopped (never distracts
     * while driving), and each (item, state) is shown at most once per app session.
     */
    private val shownBanners = mutableSetOf<Pair<String, DueState>>()
    private var currentBanner: Pair<String, DueState>? = null
    private val bannerTick = MutableStateFlow(0)

    val maintenanceBanner: StateFlow<MaintenanceStatus?> =
        combine(maintenanceStatuses, speedKmh, bannerTick) { list, v, _ ->
            if ((v ?: 0f) >= 3f) {
                currentBanner?.let(shownBanners::add)
                currentBanner = null
                null
            } else {
                val now = System.currentTimeMillis()
                val next = list
                    .filter { (it.state == DueState.SOON || it.state == DueState.OVERDUE) && it.item.snoozedUntilMs <= now }
                    .filter { (it.item.id to it.state) !in shownBanners }
                    .maxByOrNull { it.state }
                currentBanner = next?.let { it.item.id to it.state }
                next
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Hide the banner for good this session; [snoozeDay] also keeps it quiet for 24 h. */
    fun dismissMaintenanceBanner(id: String, snoozeDay: Boolean) {
        currentBanner?.let(shownBanners::add)
        currentBanner = null
        if (snoozeDay) maintenance.snooze(id, System.currentTimeMillis() + Maintenance.DAY_MS)
        bannerTick.update { it + 1 }
    }

    private val _tankLiters = MutableStateFlow(prefs.tankLiters)
    val tankLiters: StateFlow<Int> = _tankLiters.asStateFlow()
    fun setTankLiters(v: Int) { val c = v.coerceIn(20, 120); prefs.tankLiters = c; _tankLiters.value = c }

    // ---- Alerts (temperature, battery, fuel) ----
    private val monitor = CarAlertMonitor()
    private val sound = AlertSound()

    private val _thresholds = MutableStateFlow(prefs.thresholds())
    val thresholds: StateFlow<Thresholds> = _thresholds.asStateFlow()

    private val _alertSound = MutableStateFlow(prefs.alertSound)
    val alertSound: StateFlow<Boolean> = _alertSound.asStateFlow()

    /** Per source: (level that was dismissed, until-when). A worse level breaks through the snooze. */
    private val snooze = MutableStateFlow<Map<AlertSource, Pair<AlertLevel, Long>>>(emptyMap())
    private val testAlert = MutableStateFlow<CarAlert?>(null)
    private var previewIndex = 0

    /** Evaluated once and shared: the monitor is stateful (hysteresis), so it must not run per collector. */
    private val rawAlerts: StateFlow<List<CarAlert>> =
        combine(obd, _thresholds) { d, t -> monitor.evaluate(d, t) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The single most severe alert that hasn't been snoozed, or null. */
    val alert: StateFlow<CarAlert?> = combine(rawAlerts, snooze, testAlert) { list, snoozed, test ->
        test ?: list.firstOrNull { a ->
            val z = snoozed[a.source]
            z == null || a.level > z.first || System.currentTimeMillis() >= z.second
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Once a problem is gone, forget its snooze so it alerts again if it comes back.
        viewModelScope.launch {
            rawAlerts.collect { list ->
                snooze.update { m -> m.filterKeys { k -> list.any { it.source == k } } }
            }
        }
        viewModelScope.launch {
            // Warn: one beep. Danger: repeat until it clears or is dismissed — every 4s for
            // engine/battery, only every 30s for low fuel (it's a nag, not an emergency).
            alert.map { a -> a?.let { it.source to it.level } }.distinctUntilChanged().collectLatest { key ->
                if (key == null || !_alertSound.value) return@collectLatest
                val (source, level) = key
                when (level) {
                    AlertLevel.WARN -> sound.beep(urgent = false)
                    AlertLevel.DANGER -> {
                        val every = if (source == AlertSource.FUEL) 30_000L else 4_000L
                        while (true) { sound.beep(urgent = true); delay(every) }
                    }
                    else -> Unit
                }
            }
        }
    }

    init {
        // A soft single beep when a service reminder shows up.
        viewModelScope.launch {
            maintenanceBanner.map { b -> b?.let { it.item.id to it.state } }.distinctUntilChanged().collect { key ->
                if (key != null && _alertSound.value) sound.beep(urgent = false)
            }
        }
    }

    fun dismissAlert() {
        val a = alert.value ?: return
        if (testAlert.value != null) { testAlert.value = null; return }
        val ms = if (a.source == AlertSource.FUEL) FUEL_SNOOZE_MS else SNOOZE_MS
        snooze.update { it + (a.source to (a.level to System.currentTimeMillis() + ms)) }
    }

    /** Each press previews the next alert type: coolant → battery → fuel. */
    fun previewAlert() {
        val t = _thresholds.value
        val a = when (previewIndex++ % 3) {
            0 -> CarAlert(AlertSource.COOLANT, AlertLevel.DANGER, t.coolantDanger + 3f)
            1 -> CarAlert(AlertSource.BATTERY, AlertLevel.DANGER, t.batteryDanger / 10f - 0.3f)
            else -> CarAlert(AlertSource.FUEL, AlertLevel.WARN, t.fuelWarn - 2f)
        }
        viewModelScope.launch {
            testAlert.value = a
            delay(6000)
            testAlert.value = null
        }
    }

    fun setThresholds(t: Thresholds) {
        prefs.coolantWarn = t.coolantWarn; prefs.coolantDanger = t.coolantDanger
        prefs.oilWarn = t.oilWarn; prefs.oilDanger = t.oilDanger
        prefs.batteryWarn = t.batteryWarn; prefs.batteryDanger = t.batteryDanger
        prefs.fuelWarn = t.fuelWarn; prefs.fuelDanger = t.fuelDanger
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
    fun bluetoothAvailable() = obdRepo.bluetoothAvailable()
    fun deviceInfo() = collectDeviceInfo(getApplication(), apps.value.radioApps())

    /** Called once runtime permissions have been answered (and whenever the app resumes). */
    fun onPermissionsReady() {
        _resumes.update { it + 1 }
        gps.start()
        MediaHub.start(getApplication())
        autoPickObdAdapter()
        if (prefs.autoConnect && !disconnectedByUser && obdStatus.value is ObdStatus.Disconnected && canConnect()) {
            connectObd()
        }
    }

    /** Bumped on every resume, so screens can refresh things that change outside the app (e.g. pairing). */
    private val _resumes = MutableStateFlow(0)
    val resumes: StateFlow<Int> = _resumes.asStateFlow()

    /** Nothing chosen yet and exactly one paired device looks like an OBD adapter: just use it. */
    private fun autoPickObdAdapter() {
        if (prefs.btAddress != null) return
        val candidates = obdRepo.pairedDevices().filter { looksLikeObdAdapter(runCatching { it.name }.getOrNull()) }
        candidates.singleOrNull()?.let { setBtAddress(it.address) }
    }

    private fun canConnect() = when (prefs.obdMode) {
        ObdMode.BLUETOOTH -> prefs.btAddress != null
        ObdMode.WIFI -> true
    }

    /** If the user pressed Disconnect, don't silently reconnect the next time the app resumes. */
    private var disconnectedByUser = false

    fun connectObd() { disconnectedByUser = false; obdRepo.connect(prefs.obdConfig()) }
    fun disconnectObd() { disconnectedByUser = true; obdRepo.disconnect() }

    fun setObdMode(m: ObdMode) { prefs.obdMode = m; _obdMode.value = m }
    fun setBtAddress(a: String) { prefs.btAddress = a; _btAddress.value = a }
    fun setAccent(i: Int) { prefs.accentIndex = i; _accent.value = i }

    override fun onCleared() {
        recorder.flush()
        odometer.flush()
        sound.release()
        gps.stop()
    }

    private companion object {
        const val SNOOZE_MS = 120_000L
        const val FUEL_SNOOZE_MS = 15 * 60_000L
    }
}

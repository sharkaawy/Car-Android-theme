package com.sharkaawy.carlauncher

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sharkaawy.carlauncher.data.GpsSpeed
import com.sharkaawy.carlauncher.data.ObdMode
import com.sharkaawy.carlauncher.data.Prefs
import com.sharkaawy.carlauncher.media.MediaHub
import com.sharkaawy.carlauncher.obd.ObdRepository
import com.sharkaawy.carlauncher.radio.RadioController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class CarViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    private val obdRepo = ObdRepository(app, viewModelScope)
    private val gps = GpsSpeed(app)

    val obd = obdRepo.data
    val obdStatus = obdRepo.status
    val media = MediaHub.state
    val radio = RadioController(app, prefs)

    /** OBD speed when available, GPS speed otherwise. */
    val speedKmh: StateFlow<Float?> = combine(obd, gps.speedKmh) { o, g -> o.speed ?: g }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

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
        if (prefs.autoConnect && obdStatus.value is com.sharkaawy.carlauncher.obd.ObdStatus.Disconnected && canConnect()) {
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

    override fun onCleared() = gps.stop()
}

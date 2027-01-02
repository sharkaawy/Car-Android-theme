package com.sharkaawy.carlauncher.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FoundDevice(val address: String, val name: String?, val rssi: Int)

/** Lists nearby BLE devices for a few seconds. BLE adapters are usually not paired, so they cannot come from the bonded list. */
class BleScanner(private val context: Context, private val scope: CoroutineScope) {
    private val _found = MutableStateFlow<List<FoundDevice>>(emptyList())
    val found: StateFlow<List<FoundDevice>> = _found.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    private val seen = LinkedHashMap<String, FoundDevice>()
    private var stopJob: Job? = null

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val d = result.device
            val name = runCatching { d.name }.getOrNull()
            // Keep the name from an earlier advertisement: many adapters only send it in the scan response.
            val known = seen[d.address]?.name
            seen[d.address] = FoundDevice(d.address, name ?: known, result.rssi)
            _found.value = seen.values.sortedWith(compareByDescending<FoundDevice> { looksLikeObdAdapter(it.name) }
                .thenByDescending { it.name != null }.thenByDescending { it.rssi })
        }

        override fun onScanFailed(errorCode: Int) {
            _failed.value = true
            _scanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    fun start(seconds: Long = 10) {
        if (_scanning.value) return
        val scanner = runCatching { context.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner }.getOrNull()
        _failed.value = scanner == null
        if (scanner == null) return
        seen.clear()
        _found.value = emptyList()
        val started = runCatching { scanner.startScan(callback) }.isSuccess
        _failed.value = !started
        _scanning.value = started
        if (!started) return
        stopJob?.cancel()
        stopJob = scope.launch {
            delay(seconds * 1000)
            stop()
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        stopJob?.cancel()
        runCatching {
            context.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner?.stopScan(callback)
        }
        _scanning.value = false
    }
}

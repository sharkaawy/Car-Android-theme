package com.sharkaawy.carlauncher.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import com.sharkaawy.carlauncher.data.ObdConfig
import com.sharkaawy.carlauncher.data.ObdMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ObdRepository(private val context: Context, private val scope: CoroutineScope) {
    private val _data = MutableStateFlow(ObdData())
    val data: StateFlow<ObdData> = _data.asStateFlow()

    private val _status = MutableStateFlow<ObdStatus>(ObdStatus.Disconnected)
    val status: StateFlow<ObdStatus> = _status.asStateFlow()

    private var job: Job? = null

    @SuppressLint("MissingPermission")
    fun pairedDevices() = runCatching {
        context.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices?.toList()
    }.getOrNull().orEmpty()

    fun connect(config: ObdConfig) {
        disconnect()
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                _status.value = ObdStatus.Connecting
                try {
                    runSession(config)
                } catch (e: Exception) {
                    if (!isActive) break
                    _status.value = ObdStatus.Error(e.message ?: e.javaClass.simpleName)
                }
                _data.value = ObdData()
                delay(3000) // retry
            }
        }
    }

    fun disconnect() {
        job?.cancel()
        job = null
        _status.value = ObdStatus.Disconnected
        _data.value = ObdData()
    }

    private suspend fun runSession(config: ObdConfig) {
        val transport = when (config.mode) {
            ObdMode.BLUETOOTH -> {
                val address = config.btAddress ?: throw IllegalStateException("No Bluetooth device selected")
                val device = pairedDevices().firstOrNull { it.address == address }
                    ?: throw IllegalStateException("Device not paired")
                BluetoothTransport(device)
            }
            ObdMode.WIFI -> WifiTransport(config.host, config.port)
        }
        Elm327(transport).use { client ->
            client.open()
            _status.value = ObdStatus.Connected
            val misses = mutableMapOf<Pid, Int>()
            val unsupported = mutableSetOf<Pid>()
            var tick = 0
            var ecuAnswered = false
            while (currentCoroutineContext().isActive) {
                var cycleOk = false
                for (pid in Pid.entries) {
                    currentCoroutineContext().ensureActive()
                    if (pid in unsupported || (pid.slow && tick % 10 != 0)) continue
                    val v = client.read(pid)
                    if (v == null) {
                        // Only blacklist a PID once the ECU has answered something, otherwise an engine-off
                        // "UNABLE TO CONNECT" would disable everything for the rest of the session.
                        if (ecuAnswered) {
                            val n = (misses[pid] ?: 0) + 1
                            misses[pid] = n
                            if (n >= 3) unsupported += pid
                        }
                    } else {
                        ecuAnswered = true
                        cycleOk = true
                        misses[pid] = 0
                        _data.update { it.with(pid, v) }
                    }
                }
                tick++
                if (!cycleOk) delay(1000)
            }
        }
    }
}

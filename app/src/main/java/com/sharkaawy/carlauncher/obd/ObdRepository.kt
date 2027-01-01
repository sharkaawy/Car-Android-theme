package com.sharkaawy.carlauncher.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.ObdConfig
import com.sharkaawy.carlauncher.data.ObdMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ObdRepository(private val context: Context, private val scope: CoroutineScope) {
    private val _data = MutableStateFlow(ObdData())
    val data: StateFlow<ObdData> = _data.asStateFlow()

    private val _status = MutableStateFlow<ObdStatus>(ObdStatus.Disconnected)
    val status: StateFlow<ObdStatus> = _status.asStateFlow()

    private val _mil = MutableStateFlow<MilStatus?>(null)
    /** The check-engine lamp and how many codes are stored, read every half minute (null = not read yet / not connected). */
    val mil: StateFlow<MilStatus?> = _mil.asStateFlow()

    private var job: Job? = null

    /** Smallest gap between two updates of [data]; 0 = after every pass over the PIDs. Slower units set it higher to save work. */
    @Volatile var publishIntervalMs = 0L

    /**
     * True while the unit is not activated (trial over, licence ended): only the speed and the engine speed are read, nothing else is
     * polled, and the adapter can no longer be used for scans or code reading ([withClient] refuses).
     */
    @Volatile var basicOnly = false
    /** How to read this car's own readings (engine oil, gearbox …); null: standard readings only. */
    @Volatile var profile: com.sharkaawy.carlauncher.shared.CarProfile? = null
        set(v) { field = v; profileChanged = true }
    @Volatile private var profileChanged = false

    private class Request(val block: (Elm327) -> Any?, val result: CompletableDeferred<Any?>)
    private val requests = Channel<Request>(Channel.UNLIMITED)

    /**
     * Runs [block] on the live adapter connection (between two polling passes, so it never interleaves with
     * the dashboard's own requests). Throws if the adapter is not connected or drops while waiting.
     */
    suspend fun <T> withClient(block: (Elm327) -> T): T {
        if (basicOnly) throw IOException("Locked: activate the unit to use this")
        if (_status.value != ObdStatus.Connected) throw IOException("OBD adapter is not connected")
        val result = CompletableDeferred<Any?>()
        requests.send(Request(block, result))
        @Suppress("UNCHECKED_CAST")
        return result.await() as T
    }

    @SuppressLint("MissingPermission")
    fun pairedDevices() = runCatching {
        context.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices?.toList()
    }.getOrNull().orEmpty()

    /** A paired device, or (BLE adapters are usually not paired) any device by its address. */
    @SuppressLint("MissingPermission")
    fun remoteDevice(address: String) = pairedDevices().firstOrNull { it.address == address }
        ?: runCatching { context.getSystemService(BluetoothManager::class.java).adapter?.getRemoteDevice(address) }.getOrNull()

    /** False on head units that keep Bluetooth inside the car's MCU instead of exposing it to Android. */
    fun bluetoothAvailable(): Boolean =
        runCatching { context.getSystemService(BluetoothManager::class.java).adapter != null }.getOrDefault(false)

    fun connect(config: ObdConfig) {
        disconnect()
        job = scope.launch(Dispatchers.IO) {
            var wait = RETRY_MIN_MS
            while (isActive) {
                _status.value = ObdStatus.Connecting
                try {
                    runSession(config) { wait = RETRY_MIN_MS }
                } catch (e: ConfigException) {
                    // Nothing to retry: the user has to pick a device first.
                    _status.value = ObdStatus.Error(e.message ?: "Not configured")
                    return@launch
                } catch (e: Exception) {
                    if (!isActive) break
                    _status.value = ObdStatus.Error(e.message ?: e.javaClass.simpleName)
                }
                _data.value = ObdData()
                _mil.value = null
                // Back off while the adapter is out of range, so we don't hammer Bluetooth every 3 s.
                delay(wait)
                wait = minOf(wait * 2, RETRY_MAX_MS)
            }
        }
    }

    fun disconnect() {
        job?.cancel()
        job = null
        _status.value = ObdStatus.Disconnected
        _data.value = ObdData()
        _mil.value = null
    }

    private suspend fun runSession(config: ObdConfig, onConnected: () -> Unit) {
        val transport = when (config.mode) {
            ObdMode.BLUETOOTH -> {
                val address = config.btAddress ?: throw ConfigException("No Bluetooth device selected")
                val device = pairedDevices().firstOrNull { it.address == address }
                    ?: throw ConfigException("Device not paired")
                BluetoothTransport(device)
            }
            ObdMode.BLE -> {
                val address = config.btAddress ?: throw ConfigException("No Bluetooth device selected")
                BleTransport(context, remoteDevice(address) ?: throw ConfigException("Device not found"))
            }
            ObdMode.WIFI -> WifiTransport(config.host, config.port)
        }
        Elm327(transport).use { client ->
            try {
                client.open()
            } catch (e: AdapterUnreachable) {
                // The raw Android message ("read failed, socket might closed…") means nothing to a driver.
                throw IOException(context.getString(R.string.obd_unreachable) + " [" + e.message + "]", e)
            }
            _status.value = ObdStatus.Connected
            onConnected()
            var snapshot = ObdData()
            val misses = mutableMapOf<Pid, Int>()
            val unsupported = mutableSetOf<Pid>()
            var tick = 0
            var lastPublish = 0L
            var ecuAnswered = false
            var silentSince = 0L // when the car stopped answering (0 = it answers)
            var resets = 0
            // a block that does not answer as the profile expects is not asked again until reconnecting
            val blockMisses = HashMap<String, Int>()
            try {
            while (currentCoroutineContext().isActive) {
                runPendingRequests(client)
                var cycleOk = false
                val missed = mutableListOf<Pid>()
                for (pid in Pid.entries) {
                    currentCoroutineContext().ensureActive()
                    if (pid in unsupported || (pid.slow && tick % 10 != 0)) continue
                    if (basicOnly && pid != Pid.SPEED && pid != Pid.RPM) continue
                    val v = client.read(pid)
                    if (v == null) {
                        missed += pid
                    } else {
                        ecuAnswered = true
                        cycleOk = true
                        misses[pid] = 0
                        // The tank sensor sloshes in corners, so fuel gets an EMA; everything else is raw.
                        val value = when (pid) {
                            Pid.FUEL -> smooth(snapshot.fuel, v, FUEL_ALPHA)
                            Pid.MAF -> smooth(snapshot.maf, v, MAF_ALPHA)
                            Pid.MAP -> smooth(snapshot.map, v, MAF_ALPHA)
                            else -> v
                        }
                        snapshot = snapshot.with(pid, value)
                    }
                }
                val now0 = android.os.SystemClock.elapsedRealtime()
                if (cycleOk) {
                    // A PID counts as unsupported only when it alone stays silent while the car answers others; a pass where
                    // nothing answered means the car was switched off, and must not disable every PID for the rest of the session.
                    for (pid in missed) {
                        val n = (misses[pid] ?: 0) + 1
                        misses[pid] = n
                        if (n >= 3) unsupported += pid
                    }
                    silentSince = 0L; resets = 0
                } else if (ecuAnswered || unsupported.isNotEmpty() || resets > 0) {
                    // The car went quiet (switched off, or the adapter stuck on the old bus after a restart).
                    if (silentSince == 0L) silentSince = now0
                    val quietMs = now0 - silentSince
                    if (quietMs >= SILENT_RESET_MS * (resets + 1)) {
                        // Forget what was learnt on the old bus and reset the adapter, as unplugging it would.
                        _data.value = ObdData(); _mil.value = null
                        snapshot = ObdData(); misses.clear(); unsupported.clear(); ecuAnswered = false; blockMisses.clear()
                        resets++
                        if (resets > RESETS_BEFORE_RECONNECT) throw IOException("The car stopped answering; reconnecting the adapter")
                        runCatching { client.init() }
                    }
                }
                // One publish per pass over the PIDs (~5 Hz) instead of one per PID: far fewer recompositions.
                currentCoroutineContext().ensureActive() // a late result must not overwrite the reset after disconnect()
                val now = android.os.SystemClock.elapsedRealtime()
                if (cycleOk && now - lastPublish >= publishIntervalMs) {
                    _data.value = if (basicOnly) ObdData(speed = snapshot.speed, rpm = snapshot.rpm) else snapshot
                    lastPublish = now
                }
                // The car's own readings from its profile: gearbox fluid, gear and lock-up every few passes, engine oil (where the
                // standard reading is missing) now and then. Every figure is checked against the standard readings first.
                if (profileChanged) { profileChanged = false; blockMisses.clear() }
                val prof = profile
                if (!basicOnly && ecuAnswered && prof != null) for (b in prof.blocks) {
                    val key = b.header + b.request
                    val every = if (b.every <= 1) GEARBOX_EVERY else b.every
                    if ((blockMisses[key] ?: 0) >= BLOCK_MAX_MISSES || tick % every != 0) continue
                    val onlyOil = b.fields.all { it.id == "oil" || it.id.startsWith("_") }
                    if (onlyOil && Pid.OIL !in unsupported) continue
                    val m = runCatching { client.readBlocks(b.header, b.session, listOf(b.request))[b.request] }.getOrNull()
                        ?.let { com.sharkaawy.carlauncher.shared.IsoTp.payload(it, b.rx) }
                        ?.let { b.data(it) }
                        ?.let { d -> b.decode(d) { pid -> when (pid) { 0x05 -> snapshot.coolant; 0x0C -> snapshot.rpm; 0x0D -> snapshot.speed; else -> null } } }
                    if (m == null) { blockMisses[key] = (blockMisses[key] ?: 0) + 1; continue }
                    blockMisses[key] = 0
                    m["oil"]?.let { if (Pid.OIL in unsupported) snapshot = snapshot.copy(oil = it) }
                    m["atf"]?.let { snapshot = snapshot.copy(gearboxC = it, gearboxGear = m["gear"]?.toInt(), lockedUp = m["lock"]?.let { l -> l > 0f }) }
                }
                // The lamp and the number of stored codes, for the "no faults" sign on the top bar (one short request every ~30 s).
                if (!basicOnly && ecuAnswered && tick % MIL_EVERY == 0) runCatching { client.readMil() }.getOrNull()?.let { _mil.value = it }
                tick++
                if (!cycleOk) delay(1000)
            }
            } finally {
                // Anyone still waiting for the adapter must not wait forever.
                while (true) {
                    val r = requests.tryReceive().getOrNull() ?: break
                    r.result.completeExceptionally(IOException("OBD adapter disconnected"))
                }
            }
        }
    }

    private fun runPendingRequests(client: Elm327) {
        while (true) {
            val r = requests.tryReceive().getOrNull() ?: return
            try {
                r.result.complete(r.block(client))
            } catch (e: Exception) {
                r.result.completeExceptionally(e)
            }
        }
    }

    private class ConfigException(message: String) : Exception(message)

    private companion object {
        /** Read the gearbox computer every this many passes (a few seconds). */
        const val GEARBOX_EVERY = 2
        /** After this many answers that do not fit the profile, that block is not asked again until reconnecting. */
        const val BLOCK_MAX_MISSES = 3
        const val RETRY_MIN_MS = 3_000L
        const val RETRY_MAX_MS = 15_000L
        const val FUEL_ALPHA = 0.25f
        const val MAF_ALPHA = 0.4f
        const val MIL_EVERY = 150
        /** Quiet time before the adapter is reset (then twice, three times as long…); after a few resets the link is opened again. */
        const val SILENT_RESET_MS = 15_000L
        const val RESETS_BEFORE_RECONNECT = 3
    }
}

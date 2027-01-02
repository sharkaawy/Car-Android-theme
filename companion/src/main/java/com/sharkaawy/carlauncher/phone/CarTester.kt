package com.sharkaawy.carlauncher.phone

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import com.sharkaawy.carlauncher.obd.BleScanner
import com.sharkaawy.carlauncher.obd.BleTransport
import com.sharkaawy.carlauncher.obd.BluetoothTransport
import com.sharkaawy.carlauncher.obd.Elm327
import com.sharkaawy.carlauncher.obd.PidTable
import com.sharkaawy.carlauncher.obd.fullScan
import com.sharkaawy.carlauncher.obd.readSupportedPids
import com.sharkaawy.carlauncher.shared.GearboxSample
import com.sharkaawy.carlauncher.shared.IsoTp
import com.sharkaawy.carlauncher.shared.PidSupport
import com.sharkaawy.carlauncher.shared.ProfileSet
import com.sharkaawy.carlauncher.shared.RecordGroup
import com.sharkaawy.carlauncher.shared.RecordingFile
import com.sharkaawy.carlauncher.shared.Vin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * The owner's car test: the phone talks to an OBD adapter itself, so data can be collected from many cars without a screen.
 * Everything is read only (standard readings, fault codes without clearing, the computers' "read data" services and the
 * normal or extended diagnostic sessions). Files hold the make and year, never the VIN.
 */
@SuppressLint("MissingPermission")
internal object CarTester {
    enum class Step { DETAILS, COMPUTERS, RECORDING }
    data class State(
        /** 0 not connected, 1 connecting, 2 connected. */
        val link: Int = 0,
        val device: String = "",
        val error: String? = null,
        /** From the VIN (the VIN is not kept), or chosen by hand. */
        val make: String = "", val year: Int = 0, val vinFound: Boolean = false,
        val protocol: String = "",
        val busy: Step? = null, val progress: Int = 0,
        val done: Set<Step> = emptySet(),
        val recRows: Int = 0, val recStartMs: Long = 0L,
        val files: List<File> = emptyList(),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var scanner: BleScanner? = null
    private var client: Elm327? = null
    private val lock = Mutex()
    private var recJob: Job? = null
    private lateinit var ctx: Context

    fun init(c: Context) { if (!::ctx.isInitialized) { ctx = c.applicationContext; refreshFiles() } }
    fun scanner(c: Context): BleScanner { init(c); return scanner ?: BleScanner(ctx, scope).also { scanner = it } }

    /** Adapters paired in the phone's Bluetooth settings (the older, non-BLE kind). */
    fun paired(c: Context): List<Pair<String, String>> = runCatching {
        c.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().map { (it.name ?: it.address) to it.address }
    }.getOrDefault(emptyList())

    fun connect(c: Context, address: String, name: String, ble: Boolean) {
        init(c)
        scanner?.stop()
        disconnect()
        _state.update { State(link = 1, device = name, files = it.files, make = it.make, year = it.year) }
        scope.launch {
            try {
                val dev = ctx.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address)
                val cl = Elm327(if (ble) BleTransport(ctx, dev) else BluetoothTransport(dev))
                cl.open()
                client = cl
                val proto = runCatching { cl.send("ATDP", 3000).trim() }.getOrDefault("")
                _state.update { it.copy(link = 2, protocol = proto) }
                // the make and year from the VIN straight away (most cars since about 2005 give it)
                val vin = lock.withLock { runCatching { cl.readVin() }.getOrNull() }
                learnVin(vin)
            } catch (e: Exception) {
                client = null
                _state.update { it.copy(link = 0, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    fun disconnect() {
        recJob?.cancel(); recJob = null
        runCatching { client?.close() }
        client = null
        _state.update { it.copy(link = 0, busy = null) }
    }

    private fun learnVin(vin: String?) {
        val make = Vin.make(vin)
        val year = Vin.year(vin, java.util.Calendar.getInstance().get(java.util.Calendar.YEAR))
        if (!vin.isNullOrBlank()) _state.update { it.copy(make = make ?: "other", year = year ?: it.year, vinFound = true) }
    }

    fun setCar(make: String, year: Int) = _state.update { it.copy(make = make, year = year) }

    /** A new car: forget what the last one gave. */
    fun newCar() = _state.update { it.copy(make = "", year = 0, vinFound = false, done = emptySet(), error = null) }

    private val dir get() = File(ctx.filesDir, "cartests").apply { mkdirs() }
    private fun stamp() = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
    private fun carTag() = _state.value.let { (it.make.ifEmpty { "unknown" }) + "-" + (if (it.year > 0) it.year.toString() else "0") }

    fun refreshFiles() {
        if (!::ctx.isInitialized) return
        val tests = dir.listFiles().orEmpty().toList()
        val recs = File(ctx.filesDir, "recordings").listFiles().orEmpty().toList()
        _state.update { it.copy(files = (tests + recs).filter { f -> f.isFile }.sortedByDescending { f -> f.lastModified() }) }
    }

    fun delete(f: File) { f.delete(); refreshFiles() }

    private fun header() = "# car," + _state.value.make.ifEmpty { "unknown" } + "," + _state.value.year + "\n# protocol " + _state.value.protocol + "\n"

    private fun run(step: Step, block: suspend (Elm327) -> Unit) {
        val cl = client ?: return
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = step, progress = 0, error = null) }
        scope.launch {
            try {
                lock.withLock { block(cl) }
                _state.update { it.copy(done = it.done + step) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: e.javaClass.simpleName) }
            } finally {
                _state.update { it.copy(busy = null) }
                refreshFiles()
            }
        }
    }

    /** The car's details, the readings it supports and its fault codes (read only, nothing is cleared). About a minute. */
    fun details() = run(Step.DETAILS) { cl ->
        val d = cl.fullScan { s -> _state.update { it.copy(progress = s) } }
        learnVin(d.vin)
        val sb = StringBuilder(header())
        sb.append("adapter ").append(d.adapter.orEmpty()).append("  volts ").append(d.adapterVolts.orEmpty()).append('\n')
        sb.append("protocol ").append(d.protocol.orEmpty()).append("  ecu ").append(d.ecuName.orEmpty()).append("  calibration ").append(d.calibration.orEmpty()).append('\n')
        sb.append("lamp ").append(d.mil?.toString().orEmpty()).append('\n')
        sb.append("stored ").append(d.stored.joinToString(" ").ifEmpty { "-" }).append('\n')
        sb.append("pending ").append(d.pending.joinToString(" ").ifEmpty { "-" }).append('\n')
        sb.append("permanent ").append(d.permanent.joinToString(" ").ifEmpty { "-" }).append('\n')
        sb.append("freeze ").append(d.freezeCode ?: "-").append("  ").append(d.freeze.joinToString("; ") { it.spec.name(false) + " " + it.text(false) }).append('\n')
        sb.append("readiness ").append(d.readiness?.toString().orEmpty()).append('\n')
        sb.append("supported ").append(d.supported.sorted().joinToString(" ") { String.format(java.util.Locale.US, "%02X", it) }).append('\n')
        sb.append("\nreadings:\n")
        for (r in d.readings) sb.append(String.format(java.util.Locale.US, "  %02X ", r.spec.pid)).append(r.spec.name(false)).append(" = ").append(r.text(false)).append('\n')
        File(dir, "details-${carTag()}-${stamp()}.txt").writeText(sb.toString())
    }

    /** Both computers' data, read only (about five minutes, the car parked with the engine running). */
    fun computers() = run(Step.COMPUTERS) { cl ->
        val gearbox = if (_state.value.make == "gm") "7E2" else "7E1"
        val raw = cl.probeGearbox({ d, t -> _state.update { it.copy(progress = d * 100 / t) } }, gearbox)
        File(dir, "computers-${carTag()}-${stamp()}.txt").writeText(header() + raw)
    }

    /** What to ask while driving: this make's list, or every make's when it is not known. */
    private fun groups(): List<RecordGroup> {
        val set = ProfileSet.BUILTIN
        val make = _state.value.make
        val p = if (make.isEmpty() || make == "unknown") null else set.profiles.firstOrNull { make in it.makes }
        return p?.record?.takeIf { it.isNotEmpty() } ?: set.profiles.flatMap { it.record }
            .groupBy { it.header to it.session }.map { (k, v) -> RecordGroup(k.first, k.second, v.flatMap { it.requests }.distinct()) }
    }

    /** Records every reading about once a second while driving, until [stopRecording] (at most an hour). */
    fun startRecording() {
        val cl = client ?: return
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = Step.RECORDING, recRows = 0, recStartMs = System.currentTimeMillis(), error = null) }
        recJob = scope.launch {
            val samples = ArrayList<GearboxSample>()
            try {
                val pids = lock.withLock { PidSupport.live(cl.readSupportedPids().sorted()) }
                val gr = groups()
                val started = System.currentTimeMillis()
                while (isActive && System.currentTimeMillis() - started < 60 * 60_000L) {
                    val raw = lock.withLock { runCatching { cl.readEverything(pids, gr) }.getOrDefault(emptyMap()) }
                    val blocks = raw.mapNotNull { (key, r) ->
                        val header = when { key.startsWith("G") -> "7E1"; key.startsWith("E") || key.startsWith("P") -> "7E0"; else -> key.substringBefore(':') }
                        val req = when { key.startsWith("P") -> "01" + key.drop(1); ':' in key -> key.substringAfter(':'); else -> key.drop(1) }
                        val rx = String.format(java.util.Locale.US, "%03X", (header.toIntOrNull(16) ?: 0x7E0) + 8)
                        val p = IsoTp.payload(r, rx) ?: return@mapNotNull null
                        val n = req.length / 2
                        if (p.size > n && p[0] == (req.take(2).toIntOrNull(16) ?: 0) + 0x40) key to p.copyOfRange(n, p.size) else null
                    }.toMap()
                    if (blocks.isNotEmpty()) {
                        fun b(k: String) = blocks[k]
                        val rpm = b("P0C")?.takeIf { it.size >= 2 }?.let { (it[0] * 256 + it[1]) / 4f }
                        samples += GearboxSample(System.currentTimeMillis(), rpm, b("P0D")?.firstOrNull()?.toFloat(), b("P05")?.firstOrNull()?.let { it - 40f }, null, blocks)
                        _state.update { it.copy(recRows = samples.size) }
                    }
                    delay(700)
                }
            } finally {
                if (samples.size >= 10) {
                    val s = _state.value
                    val text = RecordingFile.write(samples, s.make.ifEmpty { "unknown" }, s.year, "", "phone " + BuildConfig.VERSION_NAME)
                    ReadingsLab.add(ctx, text)
                    _state.update { it.copy(done = it.done + Step.RECORDING) }
                }
                _state.update { it.copy(busy = null) }
                refreshFiles()
            }
        }
    }

    fun stopRecording() { recJob?.cancel(); recJob = null }

    /** Readings named for the report ("0C Engine speed"). */
    fun pidName(pid: Int) = PidTable.byPid(pid)?.name(false).orEmpty()
}

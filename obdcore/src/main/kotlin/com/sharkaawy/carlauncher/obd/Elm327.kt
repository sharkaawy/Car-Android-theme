package com.sharkaawy.carlauncher.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

interface ObdTransport : Closeable {
    val input: InputStream
    val output: OutputStream
    fun connect()
}

/** The adapter could not be reached at all: unplugged, no power, out of range, or busy with another device. */
class AdapterUnreachable(message: String) : IOException(message)

/**
 * Tries each way of opening a connection in turn and returns the first that works. Every attempt must
 * clean up after itself when it fails. If none works, the failures are reported together.
 */
fun <T : Closeable> connectFirstWorking(
    attempts: List<Pair<String, () -> T>>,
    pauseMs: Long,
    pause: (Long) -> Unit = { Thread.sleep(it) },
): T {
    val errors = ArrayList<String>()
    for ((i, attempt) in attempts.withIndex()) {
        try {
            return attempt.second()
        } catch (e: IOException) {
            errors += "${attempt.first}: ${e.message}"
        }
        if (i < attempts.lastIndex) pause(pauseMs)
    }
    throw AdapterUnreachable(errors.joinToString("; "))
}

/**
 * Waits for the ELM327 prompt ('>'). A socket can "connect" and still be dead (the adapter hangs up at once, or the
 * head unit's Bluetooth stack opened a channel nobody serves), so a connection only counts once it answers.
 */
fun awaitPrompt(input: InputStream, timeoutMs: Long) {
    val end = SystemClock.elapsedRealtime() + timeoutMs
    while (SystemClock.elapsedRealtime() < end) {
        if (input.available() > 0) {
            val c = input.read()
            if (c < 0) throw IOException("the adapter hung up")
            if (c.toChar() == '>') return
        } else {
            Thread.sleep(20)
        }
    }
    throw IOException("no answer from the adapter")
}

class BluetoothTransport(private val device: BluetoothDevice) : ObdTransport {
    private var socket: BluetoothSocket? = null
    override val input get() = socket!!.inputStream
    override val output get() = socket!!.outputStream

    @SuppressLint("MissingPermission")
    override fun connect() {
        BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
        Thread.sleep(300) // let a running discovery actually stop, it makes connecting fail otherwise
        val spp = SPP
        // ELM327 clones are fussy: some only answer the insecure socket, some don't publish the SPP record at all
        // and only accept RFCOMM channel 1 directly (hidden API).
        try {
            socket = connectFirstWorking(
                listOf(
                    open("secure") { device.createRfcommSocketToServiceRecord(spp) },
                    open("insecure") { device.createInsecureRfcommSocketToServiceRecord(spp) },
                    open("channel 1") {
                        device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType).invoke(device, 1) as BluetoothSocket
                    },
                ),
                pauseMs = 700,
            )
        } catch (e: AdapterUnreachable) {
            throw AdapterUnreachable(e.message + " | " + describe())
        }
    }

    /** What the phone's Bluetooth stack knows about the adapter; tells a classic dongle from a BLE-only one. */
    @SuppressLint("MissingPermission")
    private fun describe(): String = runCatching {
        val type = when (device.type) {
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> "classic"
            BluetoothDevice.DEVICE_TYPE_LE -> "LE only"
            BluetoothDevice.DEVICE_TYPE_DUAL -> "dual"
            else -> "unknown"
        }
        val spp = device.uuids?.any { it.uuid == SPP } ?: false
        "type=$type, SPP record=${if (spp) "yes" else "no"}"
    }.getOrDefault("type=?")

    private fun open(name: String, create: () -> BluetoothSocket): Pair<String, () -> BluetoothSocket> = name to {
        val s = try { create() } catch (e: ReflectiveOperationException) { throw IOException("not supported (${e.javaClass.simpleName})") }
        var stage = "connect"
        try {
            s.connect()
            stage = "hello"
            Thread.sleep(SETTLE_MS)
            s.outputStream.write("ATZ\r".toByteArray())
            s.outputStream.flush()
            awaitPrompt(s.inputStream, HELLO_MS)
            s
        } catch (e: IOException) {
            runCatching { s.close() }
            throw IOException("$stage: ${e.message}")
        }
    }

    override fun close() { runCatching { socket?.close() } }

    private companion object {
        val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val SETTLE_MS = 500L
        const val HELLO_MS = 4_000L
    }
}

class WifiTransport(private val host: String, private val port: Int) : ObdTransport {
    private var socket: Socket? = null
    override val input get() = socket!!.getInputStream()
    override val output get() = socket!!.getOutputStream()

    override fun connect() {
        socket = Socket().also { it.connect(InetSocketAddress(host, port), 5000) }
    }

    override fun close() { runCatching { socket?.close() } }
}

/** Minimal blocking ELM327 client. Call from a background dispatcher only. */
class Elm327(private val transport: ObdTransport) : Closeable {

    fun open() {
        transport.connect()
        init()
    }

    /**
     * Resets the adapter and sets it up again on the open link. After the car was switched off and on, many adapters stay
     * stuck on the dead bus ("STOPPED", "UNABLE TO CONNECT") until reset: the same as unplugging and reconnecting it.
     */
    fun init() {
        send("ATZ", 3000)
        send("ATE0")   // no echo
        send("ATL0")   // no linefeeds
        send("ATS0")   // no spaces
        send("ATH0")   // no headers
        send("ATSP0")  // auto protocol
    }

    /**
     * Asks the gearbox computer (CAN address 7E1, answers from 7E9) for its data blocks, read-only (the manufacturer's
     * "read data" services 21 and 22 only), and returns every question with the raw answer, for working out where the
     * fluid temperature, the gear and the shaft speeds sit. The adapter is reset to its normal setup afterwards.
     */
    fun probeGearbox(gearbox: String = "7E1", progress: (done: Int, total: Int) -> Unit = { _, _ -> }): String {
        val out = StringBuilder()
        val refused = sortedMapOf<String, Int>()
        val lids = (0x00..0xFF).map { String.format(java.util.Locale.US, "21%02X", it) }
        // Gearbox computer, "read data by id" (22): it knows the service (it says "out of range", not "not supported"),
        // so every page's first ids are tried to find where its data sits, then the low pages in full. F1xx (identity) is left out.
        val dids = buildList {
            for (hi in 0x00..0xFF) if (hi != 0xF1) { add(hi * 256); add(hi * 256 + 1) }
            for (i in 0x0002..0x02FF) if (i and 0xFF > 1) add(i)
        }.distinct().map { String.format(java.util.Locale.US, "22%04X", it) }
        val total = lids.size * 2 + dids.size + 12
        var done = 0
        fun step() { done++; if (done % 8 == 0) progress(done, total) }
        fun raw(cmd: String, ms: Long = 1500) = runCatching { send(cmd, ms).replace('\r', ' ').trim() }.getOrElse { "(" + (it.message ?: "no answer") + ")" }
        fun ask(cmd: String, ms: Long = 3000) { out.append(cmd).append(" → ").append(raw(cmd, ms).ifEmpty { "-" }).append('\n'); step() }
        // Only answers with data are listed; refusals are counted by their reason code.
        fun sweep(cmds: List<String>, tag: String) {
            for (c in cmds) {
                val r = raw(c)
                val flat = r.filter { !it.isWhitespace() }.uppercase()
                val nrc = Regex("7F" + c.take(2) + "([0-9A-F]{2})").find(flat)?.groupValues?.get(1)
                when {
                    nrc != null -> refused["$tag 7F " + c.take(2) + " " + nrc] = (refused["$tag 7F " + c.take(2) + " " + nrc] ?: 0) + 1
                    "NODATA" in flat || flat.startsWith("(") || flat.isEmpty() -> refused["$tag no answer"] = (refused["$tag no answer"] ?: 0) + 1
                    else -> out.append(c).append(" → ").append(r).append('\n')
                }
                step()
            }
        }
        try {
            ask("0100", 6000)
            ask("ATDP")
            ask("ATH1")
            // the engine computer first: it answers the 21 blocks (the car calls it "ECM/TCM")
            ask("ATSH7E0"); out.append("— 7E0 engine, 21 —\n")
            sweep(lids, "7E0")
            // the gearbox computer: 7E1 on most cars, 7E2 on GM
            ask("ATSH$gearbox"); out.append("— $gearbox gearbox, 22 —\n")
            sweep(dids, gearbox)
            // diagnostic sessions only (never programming), then the main block again
            out.append("— $gearbox gearbox, sessions —\n")
            for (sess in listOf("1081", "1090", "1092", "10C0")) { ask(sess); ask("2101") }
            sweep(lids, gearbox)
            ask("1081")
        } finally {
            runCatching { init() }
        }
        out.append("refused: ").append(refused.entries.joinToString(" · ") { "${it.key} ×${it.value}" }.ifEmpty { "-" }).append('\n')
        return out.toString()
    }

    /**
     * One reading of the gearbox computer's live blocks (read only), for a recording while driving: raw answer per block.
     * The adapter is put back to talking to every module, without headers, so the dashboard's reading goes on as before.
     */
    /**
     * A run of requests to the engine computer (the live readings): [block] gets ask(cmd), which answers raw with headers or null.
     * The headers are set once for the whole run, and put back afterwards.
     */
    fun engineSession(block: (ask: (String) -> String?) -> Unit) {
        try {
            send("ATH1", 1500); send("ATSH7E0", 1500)
            block { cmd -> runCatching { send(cmd, 1500).replace('\r', ' ').trim() }.getOrNull() }
        } finally {
            runCatching { send("ATSH7DF", 1500); send("ATH0", 1500) }
        }
    }

    /**
     * Read-only requests ([requests], "2101", "21A0", "22xxxx") to one computer of the car ([header], "7E0" engine, "7E1" gearbox),
     * after opening [session] when one is given; raw answers with headers. The adapter is put back to its normal setup afterwards.
     */
    fun readBlocks(header: String, session: String, requests: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        try {
            send("ATH1", 1500); send("ATSH$header", 1500)
            if (session.isNotEmpty()) send(session, 1500)
            for (b in requests) runCatching { send(b, 1500).replace('\r', ' ').trim() }.getOrNull()?.let { out[b] = it }
        } finally {
            runCatching { send("ATSH7DF", 1500); send("ATH0", 1500) }
        }
        return out
    }

    /** The VIN (only to know the make and year; it is not kept), or null. */
    fun readVin(): String? = runCatching { Diagnostics.parseInfoText(send("0902", 8000), 0x02) }.getOrNull()

    /**
     * One reading of everything, for a recording while driving (read only): the engine computer's standard readings [pids]
     * ("P0C"…), then what the car's profile asks each computer ([groups]): keys "E2101" for the engine computer, "G21A0" for the
     * gearbox computer, "7E2:2101" for any other. Raw answers with headers. The adapter is put back to its normal setup afterwards.
     */
    fun readEverything(pids: List<Int>, groups: List<com.sharkaawy.carlauncher.shared.RecordGroup>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        fun ask(key: String, cmd: String) { runCatching { send(cmd, 1500).replace('\r', ' ').trim() }.getOrNull()?.let { out[key] = it } }
        try {
            send("ATH1", 1500); send("ATSH7E0", 1500)
            for (p in pids) String.format(java.util.Locale.US, "%02X", p).let { ask("P$it", "01$it") }
            for (g in groups) {
                send("ATSH" + g.header, 1500)
                if (g.session.isNotEmpty()) send(g.session, 1500)
                val tag = when (g.header) { "7E0" -> "E"; "7E1" -> "G"; else -> g.header + ":" }
                for (r in g.requests) ask(tag + r, r)
            }
        } finally {
            runCatching { send("ATSH7DF", 1500); send("ATH0", 1500) }
        }
        return out
    }

    /** The engine computer's answers to 0100, 0120, … (which standard readings it has), raw with headers. */
    fun supportedPidsRaw(): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        try {
            send("ATH1", 1500); send("ATSH7E0", 1500)
            for (base in 0x00..0xC0 step 0x20) {
                val r = runCatching { send(String.format(java.util.Locale.US, "01%02X", base), 2000).replace('\r', ' ').trim() }.getOrNull() ?: break
                out[base] = r
                if ("NO DATA" in r || "7F" in r.replace(" ", "").take(12)) break
            }
        } finally {
            runCatching { send("ATSH7DF", 1500); send("ATH0", 1500) }
        }
        return out
    }

    /** Returns the decoded value, or null when the car doesn't answer this PID. */
    fun read(pid: Pid): Float? {
        val resp = send("01${pid.code}", 5000).replace("\\s".toRegex(), "").uppercase()
        val marker = "41${pid.code}"
        val idx = resp.indexOf(marker)
        if (idx < 0) return null
        val hex = resp.substring(idx + marker.length)
        if (hex.length < pid.bytes * 2) return null
        val data = IntArray(pid.bytes)
        for (i in data.indices) data[i] = hex.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
        return pid.decode(data)
    }

    /** True when the car talks CAN (protocols 6–9): the stored-code reply then starts with a count byte. */
    fun isCan(): Boolean {
        val reply = send("ATDPN").filter { !it.isWhitespace() }.uppercase().removePrefix("A")
        return reply.firstOrNull()?.let { it in '6'..'9' } == true
    }

    fun readMil(): MilStatus? = Dtc.parseMil(send("0101", 5000))

    /** Stored (confirmed) trouble codes. "NO DATA" means the car has none. */
    fun readStoredDtcs(): List<String> {
        val raw = send("03", 10_000)
        failIfCarSilent(raw)
        return Dtc.parseStored(raw, isCan())
    }

    /** Clears stored codes and turns the check-engine lamp off. True if the car confirmed (reply 44). */
    fun clearDtcs(): Boolean {
        val raw = send("04", 10_000)
        failIfCarSilent(raw)
        return raw.filter { !it.isWhitespace() }.uppercase().contains("44")
    }

    private fun failIfCarSilent(raw: String) {
        val up = raw.uppercase().filter { !it.isWhitespace() }
        if ("UNABLE" in up || "ERROR" in up || "BUSBUSY" in up) throw IOException("The car did not answer (${raw.trim().replace('\r', ' ')})")
    }

    internal fun send(cmd: String, timeoutMs: Long = 2000): String {
        val input = transport.input
        while (input.available() > 0) input.read() // drop stale bytes
        transport.output.write("$cmd\r".toByteArray())
        transport.output.flush()
        val sb = StringBuilder()
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (input.available() > 0) {
                val c = input.read()
                if (c < 0) throw IOException("Adapter closed the connection")
                if (c.toChar() == '>') return sb.toString()
                sb.append(c.toChar())
            } else {
                Thread.sleep(5)
            }
        }
        throw IOException("Adapter timeout")
    }

    override fun close() = transport.close()
}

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

class BluetoothTransport(private val device: BluetoothDevice) : ObdTransport {
    private var socket: BluetoothSocket? = null
    override val input get() = socket!!.inputStream
    override val output get() = socket!!.outputStream

    @SuppressLint("MissingPermission")
    override fun connect() {
        BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
        Thread.sleep(300) // let a running discovery actually stop, it makes connecting fail otherwise
        val spp = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        // ELM327 clones are fussy: some only answer the insecure socket, some don't publish the SPP record at all
        // and only accept RFCOMM channel 1 directly (hidden API).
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
    }

    private fun open(name: String, create: () -> BluetoothSocket): Pair<String, () -> BluetoothSocket> = name to {
        val s = try { create() } catch (e: ReflectiveOperationException) { throw IOException("not supported (${e.javaClass.simpleName})") }
        try {
            s.connect()
            s
        } catch (e: IOException) {
            runCatching { s.close() }
            throw e
        }
    }

    override fun close() { runCatching { socket?.close() } }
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
        send("ATZ", 3000)
        send("ATE0")   // no echo
        send("ATL0")   // no linefeeds
        send("ATS0")   // no spaces
        send("ATH0")   // no headers
        send("ATSP0")  // auto protocol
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

    private fun send(cmd: String, timeoutMs: Long = 2000): String {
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

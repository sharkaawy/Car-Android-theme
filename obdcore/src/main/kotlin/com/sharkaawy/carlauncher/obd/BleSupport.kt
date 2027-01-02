package com.sharkaawy.carlauncher.obd

import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

/** What kind of Bluetooth radio an adapter speaks, from [android.bluetooth.BluetoothDevice.getType]. */
enum class BtKind { CLASSIC, LE, DUAL, UNKNOWN }

fun btKind(type: Int): BtKind = when (type) {
    1 -> BtKind.CLASSIC
    2 -> BtKind.LE
    3 -> BtKind.DUAL
    else -> BtKind.UNKNOWN
}

/** One GATT characteristic, reduced to what picking a serial channel needs. */
data class GattChannel(val service: UUID, val uuid: UUID, val canNotify: Boolean, val canWrite: Boolean)

private fun short(id: Int) = UUID.fromString(String.format("0000%04x-0000-1000-8000-00805f9b34fb", id))

/** Services that BLE ELM327 adapters use for their serial pipe, most common first. */
private val KNOWN_SERIAL_SERVICES = listOf(
    short(0xFFF0), short(0xFFE0), short(0x18F0),
    UUID.fromString("e7810a71-73ae-499d-8c15-faa9aef0c3f2"),
    UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e"), // Nordic UART
)

private val GENERIC_SERVICES = listOf(0x1800, 0x1801, 0x180A).map(::short)

/**
 * Finds the characteristic to listen on and the one to write to. Known adapter services come first; for an
 * unknown adapter the first non-standard service that can both notify and be written is used.
 */
fun pickUartChannel(chars: List<GattChannel>): Pair<GattChannel, GattChannel>? {
    val services = chars.map { it.service }.distinct()
    val order = KNOWN_SERIAL_SERVICES.filter { it in services } + services.filter { it !in KNOWN_SERIAL_SERVICES && it !in GENERIC_SERVICES }
    for (svc in order) {
        val own = chars.filter { it.service == svc }
        val notify = own.firstOrNull { it.canNotify } ?: continue
        // Adapters with a separate write characteristic (FFF2, 2AF1, Nordic TX) want writes there.
        val write = own.firstOrNull { it.canWrite && it.uuid != notify.uuid } ?: own.firstOrNull { it.canWrite } ?: continue
        return notify to write
    }
    return null
}

/** BLE writes are limited by the MTU; 20 bytes is what every device accepts without negotiating. */
fun chunks(data: ByteArray, size: Int): List<ByteArray> =
    if (data.isEmpty()) emptyList() else data.toList().chunked(size).map { it.toByteArray() }

/**
 * Bytes pushed by GATT notifications, read the way [Elm327] reads a socket. Once closed and drained, [read] returns
 * -1 (and [available] reports one byte so a polling reader notices) — the same way a hung-up socket behaves.
 */
class ByteQueueInputStream : InputStream() {
    private val queue = ConcurrentLinkedQueue<Byte>()
    @Volatile var closed = false
        private set

    fun push(bytes: ByteArray) { bytes.forEach { queue.add(it) } }

    override fun read(): Int = queue.poll()?.let { it.toInt() and 0xFF } ?: -1
    override fun available(): Int = if (queue.isEmpty() && closed) 1 else queue.size
    override fun close() { closed = true }
}

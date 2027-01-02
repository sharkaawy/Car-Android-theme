package com.sharkaawy.carlauncher.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * ELM327 over Bluetooth Low Energy: many newer dongles (and every "iPhone compatible" one) have no classic serial
 * profile at all, only a GATT service with a notify characteristic (adapter → us) and a write characteristic.
 * [connect] blocks until the pipe is ready, so call it from a background thread like the other transports.
 */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class BleTransport(private val context: Context, private val device: BluetoothDevice) : ObdTransport {
    private val rx = ByteQueueInputStream()
    private var gatt: BluetoothGatt? = null
    private var tx: BluetoothGattCharacteristic? = null
    private var writeWithoutResponse = false

    private val connectedSig = Semaphore(0)
    private val servicesSig = Semaphore(0)
    private val descriptorSig = Semaphore(0)
    private val writeSig = Semaphore(0)
    @Volatile private var failure: String? = null

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connectedSig.release()
            } else {
                if (failure == null) failure = "disconnected (status $status)"
                rx.close()
                // Wake whoever is waiting so the failure is reported now instead of after a timeout.
                connectedSig.release(); servicesSig.release(); descriptorSig.release(); writeSig.release()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS && failure == null) failure = "service discovery failed ($status)"
            servicesSig.release()
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS && failure == null) failure = "could not enable notifications ($status)"
            descriptorSig.release()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = writeSig.release()

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            c.value?.let(rx::push)
        }
    }

    override val input: InputStream get() = rx

    override val output = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            val g = gatt
            val t = tx
            if (g == null || t == null) throw IOException("not connected")
            for (part in chunks(b.copyOfRange(off, off + len), CHUNK)) {
                if (rx.closed) throw IOException("the adapter hung up")
                t.writeType = if (writeWithoutResponse) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                t.value = part
                writeSig.drainPermits()
                if (!g.writeCharacteristic(t)) throw IOException("the adapter refused the write")
                // Some stacks never confirm write-without-response; do not stall on those.
                writeSig.tryAcquire(WRITE_MS, TimeUnit.MILLISECONDS)
            }
        }
    }

    override fun connect() {
        try {
            open()
        } catch (e: IOException) {
            close()
            throw AdapterUnreachable("BLE ${e.message}")
        }
    }

    private fun await(sig: Semaphore, ms: Long, what: String) {
        if (!sig.tryAcquire(ms, TimeUnit.MILLISECONDS)) throw IOException("$what: timed out")
        failure?.let { throw IOException("$what: $it") }
    }

    private fun open() {
        val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) ?: throw IOException("connect: BLE is not available")
        gatt = g
        await(connectedSig, CONNECT_MS, "connect")
        if (!g.discoverServices()) throw IOException("services: could not start discovery")
        await(servicesSig, CONNECT_MS, "services")

        val chars = g.services.flatMap { s ->
            s.characteristics.map {
                val p = it.properties
                GattChannel(
                    s.uuid, it.uuid,
                    canNotify = p and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0,
                    canWrite = p and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0,
                )
            }
        }
        val (notify, write) = pickUartChannel(chars)
            ?: throw IOException("channel: no serial service (found ${g.services.joinToString { it.uuid.toString().take(8) }})")
        val notifyChar = g.services.first { it.uuid == notify.service }.characteristics.first { it.uuid == notify.uuid }
        val writeChar = g.services.first { it.uuid == write.service }.characteristics.first { it.uuid == write.uuid }

        g.setCharacteristicNotification(notifyChar, true)
        val cccd = notifyChar.getDescriptor(CCCD) ?: throw IOException("channel: no notification descriptor")
        cccd.value = if (notifyChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        } else {
            BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        }
        if (!g.writeDescriptor(cccd)) throw IOException("channel: could not enable notifications")
        await(descriptorSig, WRITE_MS * 3, "notifications")

        writeWithoutResponse = writeChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0
        tx = writeChar
    }

    override fun close() {
        rx.close()
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        tx = null
    }

    private companion object {
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val CHUNK = 20
        const val CONNECT_MS = 10_000L
        const val WRITE_MS = 1_500L
    }
}

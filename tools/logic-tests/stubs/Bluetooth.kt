@file:Suppress("unused", "UNUSED_PARAMETER")

package android.bluetooth

import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class BluetoothSocket : java.io.Closeable {
    val inputStream: InputStream get() = throw UnsupportedOperationException()
    val outputStream: OutputStream get() = throw UnsupportedOperationException()
    fun connect() {}
    override fun close() {}
}

class ParcelUuid { val uuid: UUID = UUID.randomUUID() }

class BluetoothDevice {
    val type: Int = 0
    val uuids: Array<ParcelUuid>? = null
    companion object { const val DEVICE_TYPE_CLASSIC = 1; const val DEVICE_TYPE_LE = 2; const val DEVICE_TYPE_DUAL = 3 }
    fun createRfcommSocketToServiceRecord(uuid: UUID): BluetoothSocket = BluetoothSocket()
    fun createInsecureRfcommSocketToServiceRecord(uuid: UUID): BluetoothSocket = BluetoothSocket()
}

class BluetoothAdapter {
    fun cancelDiscovery(): Boolean = true
    companion object { fun getDefaultAdapter(): BluetoothAdapter? = null }
}

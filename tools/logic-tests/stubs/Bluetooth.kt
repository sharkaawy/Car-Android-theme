@file:Suppress("unused", "UNUSED_PARAMETER")

package android.bluetooth

import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

class BluetoothSocket {
    val inputStream: InputStream get() = throw UnsupportedOperationException()
    val outputStream: OutputStream get() = throw UnsupportedOperationException()
    fun connect() {}
    fun close() {}
}

class BluetoothDevice {
    fun createRfcommSocketToServiceRecord(uuid: UUID): BluetoothSocket = BluetoothSocket()
}

class BluetoothAdapter {
    fun cancelDiscovery(): Boolean = true
    companion object { fun getDefaultAdapter(): BluetoothAdapter? = null }
}

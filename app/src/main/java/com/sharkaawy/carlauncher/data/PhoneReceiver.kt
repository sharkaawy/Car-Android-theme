package com.sharkaawy.carlauncher.data

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Receive files from the phone: starts a small web server (see [HttpReceiver]); the phone opens the address shown here,
 * types the PIN and sends files. It runs only while the receive panel is open.
 */
class PhoneReceiver(private val app: Context) {
    data class Received(val name: String, val kind: ReceiveKind, val folder: String)
    data class Current(val name: String, val done: Long, val total: Long)
    data class State(
        val running: Boolean = false,
        val urls: List<String> = emptyList(),
        val pin: String = "",
        val received: List<Received> = emptyList(),
        val current: Current? = null,
        val failed: String? = null,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var server: HttpReceiver? = null

    /** The shared folder when the app may write there (Movies/Music/Download → "CarLauncher"), otherwise the app's own storage. */
    fun folderFor(kind: ReceiveKind): File {
        val type = when (kind) {
            ReceiveKind.VIDEO -> Environment.DIRECTORY_MOVIES
            ReceiveKind.AUDIO -> Environment.DIRECTORY_MUSIC
            ReceiveKind.OTHER -> Environment.DIRECTORY_DOWNLOADS
        }
        val shared = File(Environment.getExternalStoragePublicDirectory(type), "CarLauncher")
        if (writable(shared)) return shared
        return app.getExternalFilesDir(type) ?: File(app.filesDir, type)
    }

    private fun writable(dir: File): Boolean = runCatching {
        dir.mkdirs()
        val probe = File(dir, ".probe")
        probe.writeText("x"); probe.delete()
    }.isSuccess

    fun start() {
        if (server != null) return
        val pin = ReceiveRules.newPin()
        val r = HttpReceiver(pin, ::folderFor, object : HttpReceiver.Listener {
            override fun onProgress(name: String, done: Long, total: Long) = _state.update { it.copy(current = Current(name, done, total)) }
            override fun onSaved(file: File, kind: ReceiveKind) = _state.update {
                it.copy(received = (listOf(Received(file.name, kind, file.parentFile?.absolutePath.orEmpty())) + it.received).take(20), current = null, failed = null)
            }
            override fun onFailed(name: String, reason: String) = _state.update { it.copy(current = null, failed = "$name: $reason") }
        })
        try {
            val port = r.start()
            server = r
            _state.value = State(running = true, urls = localAddresses().map { "http://$it:$port" }, pin = pin)
        } catch (e: Exception) {
            _state.value = State(error = e.message ?: e.javaClass.simpleName)
        }
    }

    fun stop() {
        server?.stop()
        server = null
        _state.update { it.copy(running = false, current = null) }
    }

    /** The unit's addresses on the local network (Wi-Fi first), such as 192.168.43.20. */
    private fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else if (it.name.startsWith("ap") || it.name.startsWith("swlan")) 1 else 2 }
            .flatMap { n -> n.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }.mapNotNull { it.hostAddress } }
            .distinct()
    }.getOrDefault(emptyList())
}

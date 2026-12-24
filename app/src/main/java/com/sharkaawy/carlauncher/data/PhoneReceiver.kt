package com.sharkaawy.carlauncher.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Environment
import com.sharkaawy.carlauncher.media.LocalVideos
import com.sharkaawy.carlauncher.shared.Direction
import com.sharkaawy.carlauncher.shared.Protocol
import com.sharkaawy.carlauncher.shared.TransferEntry
import com.sharkaawy.carlauncher.shared.TransferLog
import com.sharkaawy.carlauncher.shared.UnitItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Exchange files with the phone: starts a small web server (see [HttpReceiver]) and announces it on the network, so the phone
 * app finds the unit by itself (a phone browser can use the address and PIN instead). Phones that enter the PIN once are
 * remembered with a token. Everything that goes either way is written to the transfer log.
 *
 * [exports] gives the reports the unit offers (file name -> text), [videoRoots] where video clips (a dash-cam's, for one) are looked for,
 * [unitName] what the phone shows for this unit.
 */
class PhoneReceiver(
    private val app: Context,
    private val exports: () -> Map<String, String>,
    /** Files chosen on the unit to hand to the phone. */
    private val outbox: () -> List<File> = { emptyList() },
    /** The phone took this outbox file. */
    private val onDelivered: (File) -> Unit = {},
    private val videoRoots: () -> List<File>,
    private val unitName: () -> String,
    private val player: HttpReceiver.Player,
    private val licensing: (record: (name: String, ok: Boolean, note: String, from: String) -> Unit) -> HttpReceiver.Licensing,
    private val routeFor: (start: String) -> String? = { null },
    private val spotFor: () -> CarSpot? = { null },
    /** Merges the phone's service list in and answers with the merged one (JSON), or null when it is not a list. */
    private val maintSync: (String) -> String? = { null },
    private val trackFor: (start: String) -> String? = { null },
    private val fuelFrom: (String) -> Boolean = { false },
    private val fuelJson: () -> String? = { null },
    private val carSettingsFor: (String?) -> String? = { null },
    private val carImageBytes: () -> ByteArray? = { null },
    private val carImageSet: (ByteArray?) -> String? = { "unsupported" },
    private val screenshot: () -> ByteArray? = { null },
) {
    data class Current(val name: String, val done: Long, val total: Long)
    data class State(
        val running: Boolean = false,
        val urls: List<String> = emptyList(),
        val pin: String = "",
        val current: Current? = null,
        val failed: String? = null,
        val error: String? = null,
        val paired: List<String> = emptyList(),
    )

    private val log = TransferLog(TransferDbStore(app))
    private val _log = MutableStateFlow(log.entries())
    /** Every file that went between the unit and a phone, newest first. */
    val history: StateFlow<List<TransferEntry>> = _log.asStateFlow()

    private val pairedFile = File(app.filesDir, "paired_phones.json")
    private val paired = ConcurrentHashMap<String, String>().also { map ->
        runCatching {
            val o = JSONObject(pairedFile.readText())
            o.keys().forEach { map[it] = o.getString(it) }
        }
    }

    private val _state = MutableStateFlow(State(paired = paired.values.sorted()))
    val state: StateFlow<State> = _state.asStateFlow()
    private var server: HttpReceiver? = null
    private var registration: NsdManager.RegistrationListener? = null

    private val tokens = object : HttpReceiver.Tokens {
        override fun issue(device: String): String {
            val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val token = bytes.joinToString("") { "%02x".format(it) }
            paired[token] = device
            savePaired()
            return token
        }
        override fun nameOf(token: String): String? = paired[token]
    }

    private fun savePaired() {
        runCatching { pairedFile.writeText(JSONObject(paired.toMap()).toString()) }
        _state.update { it.copy(paired = paired.values.sorted()) }
    }

    /** Forgets every phone: they have to enter the PIN again. */
    fun forgetPhones() { paired.clear(); savePaired() }

    fun clearHistory() { log.clear(); _log.value = emptyList() }

    /** Theme licence traffic goes in the log too, so everything the phone did to the unit is listed. */
    private fun recordLicense(name: String, ok: Boolean, note: String, from: String) =
        record(TransferEntry(System.currentTimeMillis(), Direction.RECEIVED, name, 0, from, ok, note))

    private fun record(e: TransferEntry) { _log.value = log.add(e) }

    // What the unit offers to the phone. The ids are only valid until the next listing; the server never serves a path it did not name here.
    private val offered = ConcurrentHashMap<String, File>()
    private val provider = object : HttpReceiver.Provider {
        override fun items(): List<UnitItem> {
            val items = ArrayList<UnitItem>()
            val map = HashMap<String, File>()
            val dir = File(app.cacheDir, "share").apply { mkdirs() }
            exports().forEach { (name, text) ->
                runCatching {
                    val f = File(dir, name).apply { writeText(text) }
                    val id = "e${map.size}"
                    map[id] = f; items += UnitItem(id, name, f.length(), Protocol.GROUP_EXPORT)
                }
            }
            val shown = HashSet<String>()
            for (kind in ReceiveKind.entries) {
                val folder = folderFor(kind)
                folder.listFiles { f -> f.isFile && !f.name.startsWith(".") }?.sortedBy { it.name.lowercase() }?.forEach { f ->
                    if (shown.add(f.absolutePath)) { val id = "f${map.size}"; map[id] = f; items += UnitItem(id, f.name, f.length(), Protocol.GROUP_FILES) }
                }
            }
            LocalVideos.scan(videoRoots()).forEach { f ->
                if (shown.add(f.absolutePath)) { val id = "v${map.size}"; map[id] = f; items += UnitItem(id, f.name, f.length(), Protocol.GROUP_VIDEOS) }
            }
            offered.clear(); offered.putAll(map)
            return items
        }
        override fun fileFor(id: String): File? = offered[id] ?: outboxFile(id)
        // The outbox is listed by itself with ids made of the file name, so a phone can fetch a file without the whole listing first.
        private fun outboxFile(id: String): File? = if (id.startsWith("o:")) this@PhoneReceiver.outbox().firstOrNull { it.isFile && it.name == id.substring(2) } else null
        override fun outbox(): List<UnitItem> = this@PhoneReceiver.outbox().filter { it.isFile }.map { UnitItem("o:" + it.name, it.name, it.length(), Protocol.GROUP_OUTBOX) }
        override fun delivered(id: String) { outboxFile(id)?.let(onDelivered) }
        override fun tripRoute(start: String): String? = routeFor(start)
        override fun carSpot(): CarSpot? = spotFor()
        override fun maintenanceSync(body: String): String? = maintSync(body)
        override fun tripTrack(start: String): String? = trackFor(start)
        override fun addFuel(body: String): Boolean = fuelFrom(body)
        override fun fuelList(): String? = fuelJson()
        override fun carSettings(body: String?): String? = carSettingsFor(body)
        override fun carImage(): ByteArray? = carImageBytes()
        override fun setCarImage(png: ByteArray?): String? = carImageSet(png)
        override fun screenshot(): ByteArray? = this@PhoneReceiver.screenshot()
    }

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
            override fun onSaved(file: File, kind: ReceiveKind, device: String) {
                record(TransferEntry(System.currentTimeMillis(), Direction.RECEIVED, file.name, file.length(), device, true))
                _state.update { it.copy(current = null, failed = null) }
            }
            override fun onFailed(name: String, reason: String, device: String) {
                record(TransferEntry(System.currentTimeMillis(), Direction.RECEIVED, name, 0, device, false, reason))
                _state.update { it.copy(current = null, failed = "$name: $reason") }
            }
            override fun onServed(name: String, bytes: Long, device: String, ok: Boolean) {
                record(TransferEntry(System.currentTimeMillis(), Direction.SENT, name, bytes, device, ok, if (ok) "" else "interrupted"))
                _state.update { it.copy(current = null) }
            }
        }, tokens, provider, licensing(::recordLicense), player, unitName())
        try {
            val port = r.start()
            server = r
            this.port = port
            announce(port)
            watchNetwork()
            _state.update { State(running = true, urls = localAddresses().map { "http://$it:$port" }, pin = pin, paired = paired.values.sorted()) }
        } catch (e: Exception) {
            _state.update { State(error = e.message ?: e.javaClass.simpleName, paired = paired.values.sorted()) }
        }
    }

    fun stop() {
        unwatchNetwork()
        unannounce()
        server?.stop()
        server = null
        _state.update { it.copy(running = false, current = null) }
    }

    private var port = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var netCallback: android.net.ConnectivityManager.NetworkCallback? = null
    private val refresh = Runnable { networkChanged() }

    /**
     * The unit joined (or left) a Wi-Fi network after the server started, as at every ignition: the announcement is made again on the
     * new network so the phone finds the unit by itself, and the address shown is brought up to date. Settles 2 s after the last change.
     */
    private fun watchNetwork() {
        if (netCallback != null) return
        runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val cb = object : android.net.ConnectivityManager.NetworkCallback() {
                private fun later() { main.removeCallbacks(refresh); main.postDelayed(refresh, 2_000) }
                override fun onAvailable(network: android.net.Network) = later()
                override fun onLost(network: android.net.Network) = later()
                override fun onLinkPropertiesChanged(network: android.net.Network, lp: android.net.LinkProperties) = later()
            }
            // every network, not only Wi-Fi: a unit on the phone's hotspot, or with Ethernet, is found the same way
            cm.registerNetworkCallback(android.net.NetworkRequest.Builder().build(), cb)
            netCallback = cb
        }
    }

    private fun unwatchNetwork() {
        main.removeCallbacks(refresh)
        val cb = netCallback ?: return
        netCallback = null
        runCatching { (app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).unregisterNetworkCallback(cb) }
    }

    private fun networkChanged() {
        if (server == null) return
        val urls = localAddresses().map { "http://$it:$port" }
        // announced again even at the same address: after the network dropped, the old announcement no longer reaches anyone
        unannounce()
        if (urls.isNotEmpty()) main.postDelayed({ if (server != null && registration == null) announce(port) }, 500)
        _state.update { it.copy(urls = urls) }
    }

    /** Lets phones on the same network find the unit by name (no address to type). */
    private fun announce(port: Int) {
        runCatching {
            val nsd = app.getSystemService(Context.NSD_SERVICE) as NsdManager
            val info = NsdServiceInfo().apply {
                serviceName = "CarLauncher-" + ReceiveRules.safeName(unitName()).take(30)
                serviceType = Protocol.SERVICE_TYPE
                setPort(port)
            }
            val l = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(i: NsdServiceInfo) {}
                override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) {}
                override fun onServiceUnregistered(i: NsdServiceInfo) {}
                override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
            }
            registration = l
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l)
        }
    }

    private fun unannounce() {
        val l = registration ?: return
        registration = null
        runCatching { (app.getSystemService(Context.NSD_SERVICE) as NsdManager).unregisterService(l) }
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

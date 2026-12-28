package com.sharkaawy.carlauncher.phone

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.sharkaawy.carlauncher.shared.DeviceStatus
import com.sharkaawy.carlauncher.shared.Direction
import com.sharkaawy.carlauncher.shared.AdminApi
import com.sharkaawy.carlauncher.shared.AdminError
import com.sharkaawy.carlauncher.shared.License
import com.sharkaawy.carlauncher.shared.LicenseRow
import com.sharkaawy.carlauncher.shared.NowPlaying
import com.sharkaawy.carlauncher.shared.StreamLinks
import com.sharkaawy.carlauncher.shared.TransferEntry
import com.sharkaawy.carlauncher.shared.PhoneTrip
import com.sharkaawy.carlauncher.shared.TransferLog
import com.sharkaawy.carlauncher.shared.TripsCsv
import com.sharkaawy.carlauncher.shared.UnitClient
import com.sharkaawy.carlauncher.shared.UnitException
import com.sharkaawy.carlauncher.shared.UnitItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** The unit this phone is paired with. [token] is what the unit gave when the PIN was typed. */
data class SavedUnit(val name: String, val host: String, val port: Int, val token: String)

/** The owner's signing key pair, as hex. The private half never leaves this phone except as a password-protected backup. */
data class OwnerKeys(val privateHex: String, val publicHex: String)

/** A unit this phone has activated (kept in the owner's own list). */
data class ActivatedScreen(val deviceId: String, val name: String, val issuedMs: Long)

/** One transfer going on right now. */
data class Active(val id: Long, val name: String, val up: Boolean, val done: Long, val total: Long)

/** A message for the screen: a string resource and its arguments. */
data class Msg(val res: Int, val args: List<Any> = emptyList())

/** Everything the phone app does, in one place: pairing, finding the unit, sending, downloading, the log. */
object Hub {
    private lateinit var app: Application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var log: TransferLog
    private lateinit var discovery: Discovery
    private var nextId = 1L

    private val _unit = MutableStateFlow<SavedUnit?>(null)
    val unit: StateFlow<SavedUnit?> = _unit.asStateFlow()
    /** Null = being checked, true/false = the unit answered / did not. */
    private val _reachable = MutableStateFlow<Boolean?>(null)
    val reachable: StateFlow<Boolean?> = _reachable.asStateFlow()
    val found: StateFlow<List<FoundUnit>> get() = discovery.found

    private val _items = MutableStateFlow<List<UnitItem>>(emptyList())
    val items: StateFlow<List<UnitItem>> = _items.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _active = MutableStateFlow<List<Active>>(emptyList())
    val active: StateFlow<List<Active>> = _active.asStateFlow()
    private val _message = MutableStateFlow<Msg?>(null)
    val message: StateFlow<Msg?> = _message.asStateFlow()
    private val _history = MutableStateFlow<List<TransferEntry>>(emptyList())
    val history: StateFlow<List<TransferEntry>> = _history.asStateFlow()

    // ---- theme licences ----
    private val _owner = MutableStateFlow<OwnerKeys?>(null)
    val owner: StateFlow<OwnerKeys?> = _owner.asStateFlow()
    private val _device = MutableStateFlow<DeviceStatus?>(null)
    /** The paired unit's id and theme state, as it last said. */
    val device: StateFlow<DeviceStatus?> = _device.asStateFlow()
    private val _screens = MutableStateFlow<List<ActivatedScreen>>(emptyList())
    val screens: StateFlow<List<ActivatedScreen>> = _screens.asStateFlow()

    private fun loadLicenseState() {
        val sp = app.getSharedPreferences("owner", 0)
        val priv = sp.getString("private", null)
        val pub = sp.getString("public", null)
        if (priv != null && pub != null) _owner.value = OwnerKeys(priv, pub)
        runCatching {
            val arr = org.json.JSONArray(sp.getString("screens", "[]"))
            _screens.value = (0 until arr.length()).map { arr.getJSONObject(it).let { o -> ActivatedScreen(o.getString("id"), o.optString("name"), o.optLong("t")) } }
        }
    }

    private fun saveOwner(k: OwnerKeys) {
        _owner.value = k
        app.getSharedPreferences("owner", 0).edit().putString("private", k.privateHex).putString("public", k.publicHex).apply()
    }

    private fun saveScreens(list: List<ActivatedScreen>) {
        _screens.value = list
        val arr = org.json.JSONArray(list.map { org.json.JSONObject().put("id", it.deviceId).put("name", it.name).put("t", it.issuedMs) })
        app.getSharedPreferences("owner", 0).edit().putString("screens", arr.toString()).apply()
    }

    /** Makes the owner key once. Keep the backup safe: a lost key means a new key and a new version of the unit app. */
    fun createOwnerKey() {
        if (_owner.value != null) return
        scope.launch {
            val pair = License.generateKeyPair()
            saveOwner(OwnerKeys(License.privateHex(pair), License.publicHex(pair)))
            _message.value = Msg(R.string.msg_key_created)
        }
    }

    /** The key pair locked with [password], as text to save somewhere safe. Null when there is no key. */
    fun exportKeyBackup(password: String): String? = _owner.value?.let { License.encryptKeys(it.privateHex, it.publicHex, password) }

    fun restoreOwnerKey(backup: String, password: String) {
        scope.launch {
            val keys = License.decryptKeys(backup, password)
            if (keys == null) { _message.value = Msg(R.string.msg_key_wrong_password); return@launch }
            saveOwner(OwnerKeys(keys.first, keys.second))
            _message.value = Msg(R.string.msg_key_restored)
        }
    }

    fun refreshDevice() {
        val u = _unit.value ?: run { _device.value = null; return }
        scope.launch {
            try {
                val d = UnitClient.device(u.host, u.port, u.token)
                _device.value = d
                // the end of a yearly licence, kept for the renewal notice (0 = open, ended or not licensed)
                CarNotes.setLicenceEnd(app, if (d.status == DeviceStatus.LICENSED && d.graceDaysLeft < 0) d.expiresMs else 0L)
            } catch (e: Exception) { _device.value = null }
        }
    }

    /** Signs the paired unit's id with the owner key and sends the licence over Wi-Fi. */
    fun activateUnit() {
        val u = _unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        scope.launch {
            try {
                val dev = UnitClient.device(u.host, u.port, u.token)
                val license = License.sign(keys.privateHex, dev.deviceId, System.currentTimeMillis(), u.name)
                UnitClient.installLicense(u.host, u.port, u.token, license)
                saveScreens(_screens.value.filter { it.deviceId != dev.deviceId } + ActivatedScreen(dev.deviceId, u.name, System.currentTimeMillis()))
                _message.value = Msg(R.string.msg_license_sent, listOf(u.name))
                refreshDevice()
            } catch (e: Exception) { _message.value = explainLicense(e) }
        }
    }

    fun removeUnitLicense() {
        val u = _unit.value ?: return
        scope.launch {
            try {
                val dev = UnitClient.device(u.host, u.port, u.token)
                UnitClient.removeLicense(u.host, u.port, u.token)
                saveScreens(_screens.value.filter { it.deviceId != dev.deviceId })
                _message.value = Msg(R.string.msg_license_removed, listOf(u.name))
                refreshDevice()
            } catch (e: Exception) { _message.value = explain(e) }
        }
    }

    // ---- customers: the licence server (see server/README.md) ----
    private val _customers = MutableStateFlow<List<LicenseRow>>(emptyList())
    val customers: StateFlow<List<LicenseRow>> = _customers.asStateFlow()
    private val _customersTotal = MutableStateFlow(0)
    val customersTotal: StateFlow<Int> = _customersTotal.asStateFlow()
    private val _customersBusy = MutableStateFlow(false)
    val customersBusy: StateFlow<Boolean> = _customersBusy.asStateFlow()
    /** A licence file just made for a customer, waiting for the screen to open the share sheet with it. */
    private val _shareFile = MutableStateFlow<Uri?>(null)
    val shareFile: StateFlow<Uri?> = _shareFile.asStateFlow()
    fun consumeShare() { _shareFile.value = null }

    /** An address set by hand wins; one of the built-in ones follows whichever of them answers. */
    internal fun serverBase(): String = app.getSharedPreferences("owner", 0).getString("server", null)
        ?.takeIf { it.startsWith("https://") && !com.sharkaawy.carlauncher.shared.ServerBase.isBuiltIn(it) } ?: AdminApi.DEFAULT_BASE

    private fun serverError(e: AdminError) { _message.value = Msg(R.string.msg_cust_error, listOf(e.message ?: "?")) }

    fun refreshCustomers(query: String = "") {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        if (_customersBusy.value) return
        _customersBusy.value = true
        scope.launch {
            try {
                val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
                val monthFrom = c.timeInMillis
                c.add(java.util.Calendar.MONTH, -1)
                val l = AdminApi.list(serverBase(), keys.privateHex, query.trim(), monthFrom, c.timeInMillis)
                _customers.value = l.rows; _customersTotal.value = l.total; _featuresAll.value = l.featuresAll
                l.stats?.let { _ownerStats.value = it }
            } catch (e: AdminError) { serverError(e) } finally { _customersBusy.value = false }
        }
    }

    /** The owner's figures at a glance, with the last customers list. */
    private val _ownerStats = MutableStateFlow<com.sharkaawy.carlauncher.shared.OwnerStats?>(null)
    val ownerStats: StateFlow<com.sharkaawy.carlauncher.shared.OwnerStats?> = _ownerStats.asStateFlow()

    /** The extra tools switched on for every activated screen ("live", "rec"); a licence's own choice wins over this. */
    private val _featuresAll = MutableStateFlow<Set<String>>(emptySet())
    val featuresAll: StateFlow<Set<String>> = _featuresAll.asStateFlow()
    fun setFeatureAll(tool: String, on: Boolean) {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        val next = if (on) _featuresAll.value + tool else _featuresAll.value - tool
        _featuresAll.value = next
        scope.launch {
            try {
                val o = AdminApi.call(serverBase(), keys.privateHex, "featuresAll", mapOf("features" to org.json.JSONArray(next.toList())))
                _featuresAll.value = o.optJSONArray("features")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: next
                _message.value = Msg(R.string.msg_cust_done)
            } catch (e: AdminError) { serverError(e) }
        }
    }

    /** Revoke, reinstate, renew (field "exp") or delete one licence on the server, then reload the list. */
    fun customerAction(action: String, id: String, extra: Map<String, Any?> = emptyMap(), query: String = "") {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        scope.launch {
            try {
                AdminApi.call(serverBase(), keys.privateHex, action, mapOf("id" to id) + extra)
                _message.value = Msg(R.string.msg_cust_done)
                _customersBusy.value = false
                refreshCustomers(query)
            } catch (e: AdminError) { serverError(e) }
        }
    }

    /**
     * Makes a licence for a customer's screen: records it on the server, signs the file (with type, end date, grace and number) and then either
     * sends it to the paired screen over Wi-Fi or hands the file to the share sheet. If the server cannot be reached the licence is still made
     * (a yearly one still ends on its own date) and the owner is told it was not recorded.
     */
    fun createCustomerLicense(typedId: String, name: String, annual: Boolean, years: Int, graceDays: Int?, message: String, toPairedUnit: Boolean, account: String = "") {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        val id = License.normalizeId(typedId)
        if (!Regex("[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}").matches(id)) { _message.value = Msg(R.string.msg_bad_id); return }
        val unit = if (toPairedUnit) (_unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }) else null
        scope.launch {
            val now = System.currentTimeMillis()
            val exp = if (annual) now + years.coerceIn(1, 20) * 365L * 24 * 60 * 60 * 1000 else 0L
            val label = name.ifBlank { id }
            val lid = AdminApi.newLicenseId()
            var recorded: String? = null
            try {
                AdminApi.call(serverBase(), keys.privateHex, "create", mapOf(
                    "id" to lid, "device" to id, "name" to label, "type" to if (annual) "annual" else "open", "exp" to exp, "grace" to graceDays, "message" to message.trim().ifEmpty { null },
                ))
            } catch (e: AdminError) { recorded = e.message ?: "?" }
            try {
                val text = License.sign(keys.privateHex, id, now, label, annual, exp, graceDays ?: -1, lid)
                // Kept on the server too: the screen installs it by itself on its next online check, and the customer's app can fetch it.
                if (recorded == null) try {
                    AdminApi.call(serverBase(), keys.privateHex, "setFile", mapOf("id" to lid, "file" to text))
                    if (account.isNotBlank()) AdminApi.call(serverBase(), keys.privateHex, "assign", mapOf("id" to lid, "user" to account.trim()))
                } catch (e: AdminError) { recorded = e.message ?: "?" }
                if (unit != null) {
                    UnitClient.installLicense(unit.host, unit.port, unit.token, text)
                    refreshDevice()
                } else {
                    val dir = File(app.cacheDir, "share").apply { mkdirs() }
                    val file = File(dir, "carlauncher.license").apply { writeText(text) }
                    _shareFile.value = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
                }
                saveScreens(_screens.value.filter { it.deviceId != id } + ActivatedScreen(id, label, now))
                _message.value = if (recorded == null) Msg(R.string.msg_cust_saved, listOf(lid)) else Msg(R.string.msg_cust_offline, listOf(recorded))
                if (recorded == null) { _customersBusy.value = false; refreshCustomers() }
            } catch (e: Exception) { _message.value = explainLicense(e) }
        }
    }

    fun forgetScreen(deviceId: String) = saveScreens(_screens.value.filter { it.deviceId != deviceId })

    /** For a unit that is not on the Wi-Fi: a carlauncher.license file for the id typed in, saved in Download/CarLauncher to copy to a USB stick. */
    fun saveLicenseFile(typedId: String, name: String) {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        val id = License.normalizeId(typedId)
        if (!Regex("[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}").matches(id)) { _message.value = Msg(R.string.msg_bad_id); return }
        scope.launch {
            try {
                val text = License.sign(keys.privateHex, id, System.currentTimeMillis(), name.ifBlank { id })
                saveToDownloads("carlauncher.license") { out -> out.write(text.toByteArray()); text.length.toLong() }
                saveScreens(_screens.value.filter { it.deviceId != id } + ActivatedScreen(id, name.ifBlank { id }, System.currentTimeMillis()))
                _message.value = Msg(R.string.msg_license_saved)
            } catch (e: Exception) { _message.value = explain(e) }
        }
    }

    /**
     * Makes carlauncher.license for the unit id typed in and returns a link to it that a chat app can send as a file (null, with a message, when
     * there is no key or the id is wrong). The customer puts the file on a USB stick and presses Import on the unit.
     */
    fun licenseFileToShare(typedId: String, name: String): Uri? {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return null }
        val id = License.normalizeId(typedId)
        if (!Regex("[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}").matches(id)) { _message.value = Msg(R.string.msg_bad_id); return null }
        return try {
            val text = License.sign(keys.privateHex, id, System.currentTimeMillis(), name.ifBlank { id })
            val dir = File(app.cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "carlauncher.license").apply { writeText(text) }
            saveScreens(_screens.value.filter { it.deviceId != id } + ActivatedScreen(id, name.ifBlank { id }, System.currentTimeMillis()))
            androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
        } catch (e: Exception) { _message.value = explain(e); null }
    }

    /** The name of a shared or picked file ("carlauncher.license"). */
    fun displayName(uri: Uri): String = nameAndSize(uri).first

    /** True for a licence file, the kind the owner sends. */
    fun isLicenseFile(uri: Uri): Boolean = displayName(uri).endsWith(".license", ignoreCase = true)

    /**
     * A customer's activation: the licence file the owner sent (picked, or shared to this app from a chat) goes to the paired screen, which checks
     * it against the owner's key and its own id (a file made for another screen, or not by the owner, is refused there).
     */
    fun installLicenseUri(uri: Uri) {
        val u = _unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }
        scope.launch {
            try {
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("cannot read")
                if (bytes.isEmpty() || bytes.size > 8 * 1024) { _message.value = Msg(R.string.msg_license_bad); return@launch }
                UnitClient.installLicense(u.host, u.port, u.token, bytes.toString(Charsets.UTF_8))
                _message.value = Msg(R.string.msg_license_sent, listOf(u.name))
                refreshDevice()
            } catch (e: Exception) { _message.value = explainLicense(e) }
        }
    }

    private fun explainLicense(e: Exception): Msg = when {
        e is UnitException && e.code == "nokey" -> Msg(R.string.msg_license_nokey)
        e is UnitException && e.code == "device" -> Msg(R.string.msg_license_device)
        e is UnitException && e.code == "bad" -> Msg(R.string.msg_license_bad)
        else -> explain(e)
    }

    private val deviceName: String get() = (Build.MODEL ?: "phone").trim().ifEmpty { "phone" }

    fun init(a: Application) {
        if (this::app.isInitialized) return
        app = a
        // the server's own domain, or the old address when that does not answer
        scope.launch { com.sharkaawy.carlauncher.shared.ServerBase.probe() }
        log = TransferLog(TransferDbStore(PhoneDb.get(a)))
        discovery = Discovery(a)
        _history.value = log.entries()
        loadLicenseState()
        loadSavedTrips()
        loadMaint()
        loadCarSet()
        loadMusicSets()
        _account.value = AccountState(acctPrefs.getString("user", null)?.takeIf { acctPrefs.getString("token", null) != null })
        startLicenceGate()
        _fuelPrice.value = tripPrefs.getString("price", "")?.replace(',', '.')?.toFloatOrNull()?.takeIf { it > 0f }
        _currency.value = tripPrefs.getString("currency", "") ?: ""
        // An earlier version had an on/off switch (0.3 km): off becomes 0, on stays 0.3.
        _minKm.value = tripPrefs.getString("minKm", null)?.replace(',', '.')?.toFloatOrNull()?.coerceIn(0f, 1000f)
            ?: if (tripPrefs.getBoolean("hideTiny", true)) 0.3f else 0f
        val sp = a.getSharedPreferences("unit", 0)
        val token = sp.getString("token", null)
        if (token != null) _unit.value = SavedUnit(sp.getString("name", "") ?: "", sp.getString("host", "") ?: "", sp.getInt("port", 8765), token)
        watchWifi()
    }

    fun clearMessage() { _message.value = null }
    fun say(m: Msg) { _message.value = m }

    // ---- finding the unit ----
    fun startDiscovery() {
        onScreen = true
        discovery.start()
        startInbox()
        followUnit()
        ping(resync = true)
    }

    fun stopDiscovery() { onScreen = false; discovery.stop() }

    @Volatile private var onScreen = false
    private var followJob: kotlinx.coroutines.Job? = null

    /** The unit's address changes between networks (a hotspot hands out new ones): it is followed by name when it shows up. */
    private fun followUnit() {
        followJob?.cancel()
        followJob = scope.launch {
            repeat(20) {
                delay(1500)
                if (followByName()) ping(silent = true)
            }
        }
    }

    /** True when the saved unit was found at a new address (which is saved). */
    private fun followByName(): Boolean {
        val saved = _unit.value ?: return false
        for (f in discovery.found.value) {
            if (f.host == saved.host && f.port == saved.port) continue
            val info = UnitClient.info(f.host, f.port) ?: continue
            if (info.unitName == saved.name) { save(saved.copy(host = f.host, port = f.port)); return true }
        }
        return false
    }

    /**
     * The phone joined a Wi-Fi network (the car's, or home): the unit is looked for again and connected to straight away, with no need to
     * reopen the app. The search is restarted because Android's stops finding anything once the network under it changes.
     */
    private fun watchWifi() {
        runCatching {
            val cm = app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val req = android.net.NetworkRequest.Builder().addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI).build()
            cm.registerNetworkCallback(req, object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) { scope.launch { delay(2_000); wifiChanged() } }
                // the unit may still be reachable another way (the phone's own hotspot): checked rather than assumed gone
                override fun onLost(network: android.net.Network) { scope.launch { delay(1_500); ping(silent = true) } }
            })
        }
    }

    private fun wifiChanged() {
        if (_unit.value == null) return
        if (onScreen) { discovery.stop(); discovery.start(); followUnit() }
        ping(silent = true)
    }

    /** [silent]: check in the background without showing "connecting" (used by the home page's periodic check). */
    /** [resync]: the app came back to the front; when the unit is still connected the service list and car settings are caught up anyway (what changed on the screen meanwhile). */
    fun ping(silent: Boolean = false, resync: Boolean = false) {
        val u = _unit.value ?: run { _reachable.value = null; return }
        if (!silent) _reachable.value = null
        scope.launch {
            // not at the saved address: maybe at a new one on this network (found by name)
            val ok = UnitClient.info(u.host, u.port) != null || (followByName() && _unit.value?.let { UnitClient.info(it.host, it.port) } != null)
            _reachable.value = ok
            // The first time the unit answers (after the app opens or the connection comes back) the phone and the unit catch up with each other.
            if (ok && !syncedThisConnection) { syncedThisConnection = true; syncOnConnect() }
            else if (ok && resync) { syncMaintenance(); syncCarSettings() }
            else if (!ok) syncedThisConnection = false
        }
    }

    private var syncedThisConnection = false

    /** Everything that should happen by itself the moment the unit is reachable. */
    private fun syncOnConnect() {
        refreshDevice()
        loadTripsFromUnit(quiet = true)
        syncMaintenance()
        flushMusicQueue()
        flushFuelQueue()
        fetchUnitFuel()
        syncCarSettings()
    }

    // ---- the service list, kept the same on the phone and the unit ----
    /** The eight service items as the phone has them and the car's odometer as the unit last told it (0 = not known yet). */
    data class MaintData(val rows: List<com.sharkaawy.carlauncher.shared.MaintRow>, val odo: Double)
    private val maintPrefs get() = app.getSharedPreferences("maint", 0)
    private val _maint = MutableStateFlow(MaintData(com.sharkaawy.carlauncher.shared.MaintSync.defaults(), 0.0))
    val maint: StateFlow<MaintData> = _maint.asStateFlow()

    private fun loadMaint() {
        runCatching {
            val saved = PhoneDb.get(app).maint()
            _maint.value = MaintData(
                com.sharkaawy.carlauncher.shared.MaintSync.merge(com.sharkaawy.carlauncher.shared.MaintSync.defaults(), saved),
                maintPrefs.getString("odo", "0")?.toDoubleOrNull() ?: 0.0,
            )
            _maintSync.value = MaintSyncState(maintPrefs.getLong("synced_at", 0L), null)
        }
    }

    private fun setMaint(d: MaintData) {
        _maint.value = d
        runCatching { PhoneDb.get(app).putMaint(d.rows) }
        maintPrefs.edit().putString("odo", d.odo.toString()).apply()
    }

    /** One item changed on the phone: it is stamped as the newest change and sent to the unit straight away when it is reachable (otherwise at the next connection). */
    fun maintChange(id: String, change: (com.sharkaawy.carlauncher.shared.MaintRow) -> com.sharkaawy.carlauncher.shared.MaintRow) {
        val now = System.currentTimeMillis()
        val cur = _maint.value
        setMaint(cur.copy(rows = cur.rows.map { if (it.id == id) change(it).copy(mod = maxOf(now, it.mod + 1)) else it }))
        syncMaintenance()
    }

    fun maintDone(id: String) { val odo = _maint.value.odo; maintChange(id) { com.sharkaawy.carlauncher.shared.MaintSync.done(it, odo, System.currentTimeMillis()) } }

    /** "Snooze a week" for an overdue item. */
    fun maintSnooze(id: String) = maintChange(id) { com.sharkaawy.carlauncher.shared.MaintPlan.snooze(it, System.currentTimeMillis()) }

    /**
     * "Done" with the reading and the day it was done; with a [cost] (and the car log open to this phone) it also goes into the car log,
     * as oil, tires or maintenance, with the item's [name] as its note.
     */
    fun maintDoneAt(id: String, odoKm: Double, atMs: Long, cost: Double?, name: String) {
        val now = System.currentTimeMillis()
        maintChange(id) { com.sharkaawy.carlauncher.shared.MaintPlan.doneAt(it, odoKm, atMs, now) }
        if (cost != null && cost > 0 && _licensed.value) {
            val cat = when (id) { "oil" -> "oil"; "tires" -> "tires"; else -> "maint" }
            runCatching { GarageStore.upsert(com.sharkaawy.carlauncher.shared.GEntry(GarageStore.newId(), atMs.coerceAtMost(now), cat, cost, Math.round(odoKm).toInt().takeIf { odoKm > 0 }, note = name)) }
        }
    }

    /** Sends the phone's list to the unit and takes over the merged answer (the newer change of each item wins on both sides). Silent when there is no unit. */
    fun syncMaintenance() {
        val u = _unit.value ?: return
        scope.launch {
            try {
                val cur = _maint.value
                val answer = org.json.JSONObject(UnitClient.syncMaintenance(u.host, u.port, u.token, com.sharkaawy.carlauncher.shared.MaintSync.body(cur.rows, cur.odo)))
                val remote = com.sharkaawy.carlauncher.shared.MaintSync.parse(answer.optJSONArray("items"))
                val now = _maint.value
                val next = MaintData(com.sharkaawy.carlauncher.shared.MaintSync.merge(now.rows, remote), answer.optDouble("odo", now.odo).takeIf { it >= 0 } ?: now.odo)
                if (next != now) setMaint(next)
                _maintSync.value = MaintSyncState(System.currentTimeMillis(), null)
                maintPrefs.edit().putLong("synced_at", System.currentTimeMillis()).apply()
            } catch (e: Exception) {
                // Kept (not shown as a pop-up) so the service page can say why the list did not reach the screen.
                val why = when ((e as? UnitException)?.status) { null -> "unreach"; 403 -> "pin"; 404 -> "old"; else -> "bad" }
                _maintSync.value = _maintSync.value.copy(error = why)
            }
        }
    }

    /** The last time the service list was exchanged with the unit (0 = never) and, when the latest try failed, why ("unreach", "pin", "old", "bad"). */
    data class MaintSyncState(val atMs: Long, val error: String?)
    private val _maintSync = MutableStateFlow(MaintSyncState(0L, null))
    val maintSync: StateFlow<MaintSyncState> = _maintSync.asStateFlow()

    private fun save(u: SavedUnit?) {
        _unit.value = u
        app.getSharedPreferences("unit", 0).edit().apply {
            if (u == null) clear() else putString("name", u.name).putString("host", u.host).putInt("port", u.port).putString("token", u.token)
        }.apply()
    }

    fun forget() { save(null); _items.value = emptyList(); _reachable.value = null; _device.value = null }

    /** [address] is "host" or "host:port". Pairs with the unit there using the PIN it shows. */
    fun pair(address: String, pin: String) {
        val host = address.substringBefore(':').trim()
        val port = address.substringAfter(':', "").trim().toIntOrNull() ?: 8765
        if (host.isEmpty()) return
        scope.launch {
            try {
                val info = UnitClient.info(host, port) ?: run { _message.value = Msg(R.string.msg_not_a_unit); return@launch }
                val token = UnitClient.pair(host, port, pin.trim(), deviceName)
                save(SavedUnit(info.unitName, host, port, token))
                _reachable.value = true
                _message.value = Msg(R.string.msg_paired, listOf(info.unitName))
                refreshItems()
                syncedThisConnection = true; syncOnConnect()
            } catch (e: Exception) { _message.value = explain(e) }
        }
    }

    private fun explain(e: Exception): Msg = when {
        e is UnitException && e.code == "pin" -> Msg(R.string.msg_bad_pin)
        e is UnitException && e.code == "locked" -> Msg(R.string.msg_locked)
        e is UnitException && e.code == "space" -> Msg(R.string.msg_space)
        e is UnitException -> Msg(R.string.msg_failed, listOf(e.code))
        e is IOException -> Msg(R.string.msg_unreachable)
        else -> Msg(R.string.msg_failed, listOf(e.message ?: e.javaClass.simpleName))
    }

    private fun record(e: TransferEntry) { _history.value = log.add(e) }
    fun clearHistory() { log.clear(); _history.value = emptyList() }

    private fun track(a: Active) = _active.update { list -> list.filter { it.id != a.id } + a }
    private fun untrack(id: Long) = _active.update { list -> list.filter { it.id != id } }

    // ---- the unit's audio player (remote) ----
    private val _now = MutableStateFlow<NowPlaying?>(null)
    /** What the unit's player is doing, as of the last refresh (null = not reachable). */
    val now: StateFlow<NowPlaying?> = _now.asStateFlow()

    fun refreshNow() {
        val u = _unit.value ?: run { _now.value = null; return }
        scope.launch { _now.value = try { UnitClient.nowPlaying(u.host, u.port, u.token) } catch (e: Exception) { null } }
    }

    fun control(cmd: String, positionMs: Long = 0) {
        val u = _unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }
        scope.launch {
            try { UnitClient.control(u.host, u.port, u.token, cmd, positionMs); delay(300); refreshNow() } catch (e: Exception) { _message.value = explain(e) }
        }
    }

    /** Plays a link on the unit: a direct audio address or an internet radio. [text] may be a whole shared message with the link inside. */
    fun playLink(text: String) {
        val u = _unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }
        val url = StreamLinks.firstUrl(text) ?: text.trim()
        when {
            StreamLinks.isUnsupportedPage(url) -> { _message.value = Msg(R.string.msg_page_unsupported); return }
            !StreamLinks.isStreamUrl(url) -> { _message.value = Msg(R.string.msg_bad_link); return }
        }
        scope.launch {
            try { UnitClient.playUrl(u.host, u.port, u.token, url, StreamLinks.titleOf(url)); _message.value = Msg(R.string.msg_playing_link); delay(1500); refreshNow() }
            catch (e: Exception) { _message.value = explain(e) }
        }
    }

    /** Plays one of the audio files the unit listed. */
    fun playOnUnit(item: UnitItem) {
        val u = _unit.value ?: return
        scope.launch {
            try { UnitClient.playItem(u.host, u.port, u.token, item.id); delay(800); refreshNow() } catch (e: Exception) { _message.value = explain(e) }
        }
    }

    // ---- phone -> unit ----
    /** Sends the files to the unit; with [play] the first one starts playing there as soon as it arrives and the rest join the queue. */
    fun send(uris: List<Uri>, play: Boolean = false) {
        if (!requireLicence()) return
        val u = _unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }
        scope.launch {
            uris.forEachIndexed { i, uri -> sendOne(u, uri, if (!play) "" else if (i == 0) "1" else "queue") }
            refreshItems()
            if (play) { delay(800); refreshNow() }
        }
    }

    private fun nameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = -1L
        runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        return name to size
    }

    /** True when the file reached the unit. */
    private fun sendOne(u: SavedUnit, uri: Uri, play: String = ""): Boolean {
        val id = nextId++
        val (name, knownSize) = nameAndSize(uri)
        try {
            // The size has to be known before sending; if the other app did not say, the file is first copied here to measure it.
            var temp: File? = null
            var size = knownSize
            var open: () -> java.io.InputStream = { app.contentResolver.openInputStream(uri) ?: throw IOException("cannot open") }
            if (size < 0) {
                val t = File(app.cacheDir, "send-$id.tmp")
                open().use { i -> t.outputStream().use { o -> i.copyTo(o) } }
                temp = t; size = t.length(); open = { t.inputStream() }
            }
            track(Active(id, name, true, 0, size))
            try {
                open().use { input -> UnitClient.upload(u.host, u.port, u.token, name, input, size, play = play, onProgress = { track(Active(id, name, true, it, size)) }) }
                record(TransferEntry(System.currentTimeMillis(), Direction.SENT, name, size, u.name, true))
                _message.value = Msg(R.string.msg_done, listOf(name))
            } finally { temp?.delete() }
            return true
        } catch (e: Exception) {
            record(TransferEntry(System.currentTimeMillis(), Direction.SENT, name, 0, u.name, false, (e as? UnitException)?.code ?: (e.message ?: "error")))
            _message.value = explain(e)
            return false
        } finally { untrack(id) }
    }

    // ---- the songs on this phone: a small player, and a "like" that sends the song to the screen (by itself when it is connected, otherwise at the next connection) ----
    data class PhoneSong(val id: Long, val uri: Uri, val title: String, val artist: String, val durationMs: Long, val album: String = "", val folder: String = "", val folderName: String = "")
    data class LocalPlay(val songId: Long? = null, val playing: Boolean = false, val posMs: Long = 0, val durMs: Long = 0)
    private val _songs = MutableStateFlow<List<PhoneSong>>(emptyList())
    /** The songs of the folders the user chose (nothing until a folder is chosen). */
    val songs: StateFlow<List<PhoneSong>> = _songs.asStateFlow()
    private val _allSongs = MutableStateFlow<List<PhoneSong>>(emptyList())
    /** Every song found on the phone: only used to list the folders to choose from. */
    val allSongs: StateFlow<List<PhoneSong>> = _allSongs.asStateFlow()
    private val _musicFolders = MutableStateFlow<Set<String>>(emptySet())
    /** The folders the player shows (their sub-folders too). */
    val musicFolders: StateFlow<Set<String>> = _musicFolders.asStateFlow()

    private fun applyFolders() {
        val chosen = _musicFolders.value
        _songs.value = _allSongs.value.filter { s -> chosen.any { s.folder == it || s.folder.startsWith("$it/") } }
    }

    fun setMusicFolders(folders: Set<String>) {
        _musicFolders.value = folders
        musicPrefs.edit().putStringSet("folders", folders).apply()
        applyFolders()
    }
    private val _local = MutableStateFlow(LocalPlay())
    val local: StateFlow<LocalPlay> = _local.asStateFlow()
    private val musicPrefs get() = app.getSharedPreferences("music", 0)
    private val _queued = MutableStateFlow<Set<String>>(emptySet())
    /** Songs liked and waiting to be sent to the screen. */
    val queued: StateFlow<Set<String>> = _queued.asStateFlow()
    private val _sent = MutableStateFlow<Set<String>>(emptySet())
    /** Songs already sent to the screen. */
    val sentSongs: StateFlow<Set<String>> = _sent.asStateFlow()
    private var player: android.media.MediaPlayer? = null
    /** The list the song being played came from (an album, a folder…): next and previous move inside it. */
    private var localQueue: List<PhoneSong> = emptyList()
    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()
    fun toggleShuffle() { _shuffle.value = !_shuffle.value }
    private val _repeat = MutableStateFlow(0)
    /** 0 = no repeat, 1 = repeat the whole list, 2 = repeat this song. */
    val repeat: StateFlow<Int> = _repeat.asStateFlow()
    private val _autoNext = MutableStateFlow(true)
    /** On: when a song ends the next one starts; off: it stops there. */
    val autoNext: StateFlow<Boolean> = _autoNext.asStateFlow()
    fun cycleRepeat() { _repeat.value = (_repeat.value + 1) % 3; musicPrefs.edit().putInt("repeat", _repeat.value).apply() }
    fun toggleAutoNext() { _autoNext.value = !_autoNext.value; musicPrefs.edit().putBoolean("autoNext", _autoNext.value).apply() }

    /** A song reached its end: repeat it, stop, or move on, as the repeat and auto-next buttons say. */
    private fun onLocalCompleted() {
        val list = localQueue.ifEmpty { _songs.value }
        val i = list.indexOfFirst { it.id == _local.value.songId }
        when {
            _repeat.value == 2 -> runCatching { player?.seekTo(0); player?.start(); refreshLocal() }
            !_autoNext.value -> runCatching { player?.pause(); player?.seekTo(0); refreshLocal() }
            _repeat.value == 0 && !_shuffle.value && i == list.lastIndex -> stopLocal()
            else -> nextLocal(1)
        }
    }

    private fun loadMusicSets() {
        runCatching { PhoneDb.get(app).let { _queued.value = it.musicSet("queued"); _sent.value = it.musicSet("sent") } }
        _repeat.value = musicPrefs.getInt("repeat", 0)
        _autoNext.value = musicPrefs.getBoolean("autoNext", true)
    }

    private fun saveMusicSets() { runCatching { PhoneDb.get(app).putMusicSets(_queued.value, _sent.value) } }

    /** Reads the audio on the phone (needs the audio permission). */
    fun loadSongs() {
        scope.launch {
            val list = ArrayList<PhoneSong>()
            runCatching {
                val coll = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                val cols = arrayOf(
                    android.provider.MediaStore.Audio.Media._ID, android.provider.MediaStore.Audio.Media.TITLE, android.provider.MediaStore.Audio.Media.ARTIST,
                    android.provider.MediaStore.Audio.Media.DURATION, android.provider.MediaStore.Audio.Media.ALBUM, android.provider.MediaStore.Audio.Media.DATA,
                )
                app.contentResolver.query(coll, cols, android.provider.MediaStore.Audio.Media.IS_MUSIC + " != 0", null, android.provider.MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC")?.use { c ->
                    while (c.moveToNext() && list.size < 3000) {
                        val id = c.getLong(0)
                        val artist = c.getString(2)?.takeIf { it != "<unknown>" } ?: ""
                        val album = c.getString(4)?.takeIf { it != "<unknown>" } ?: ""
                        val path = c.getString(5) ?: ""
                        val folder = path.substringBeforeLast('/', "")
                        list += PhoneSong(id, android.content.ContentUris.withAppendedId(coll, id), c.getString(1) ?: "?", artist, c.getLong(3), album, folder, folder.substringAfterLast('/'))
                    }
                }
            }
            _allSongs.value = list
            _musicFolders.value = musicPrefs.getStringSet("folders", emptySet()).orEmpty().toSet()
            applyFolders()
        }
    }

    /** Plays [song]; [queue] is the list it was chosen from, so next and previous stay inside it. */
    fun playLocal(song: PhoneSong, queue: List<PhoneSong> = _songs.value) {
        localQueue = queue
        stopLocal()
        runCatching {
            val p = android.media.MediaPlayer()
            p.setAudioAttributes(android.media.AudioAttributes.Builder().setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(android.media.AudioAttributes.USAGE_MEDIA).build())
            p.setDataSource(app, song.uri)
            p.setOnCompletionListener { onLocalCompleted() }
            p.setOnErrorListener { _, _, _ -> stopLocal(); true }
            p.prepare(); p.start()
            player = p
            _local.value = LocalPlay(song.id, true, 0, p.duration.toLong())
        }.onFailure { stopLocal() }
    }

    fun stopLocal() {
        runCatching { player?.release() }
        player = null
        _local.value = LocalPlay()
    }

    fun toggleLocal() {
        val p = player ?: return
        runCatching { if (p.isPlaying) p.pause() else p.start() }
        refreshLocal()
    }

    fun seekLocal(ms: Long) { runCatching { player?.seekTo(ms.toInt()) }; refreshLocal() }

    /** Called a few times a second while the player page is open: the position and whether it is playing. */
    fun refreshLocal() {
        val p = player ?: return
        runCatching { _local.value = _local.value.copy(playing = p.isPlaying, posMs = p.currentPosition.toLong(), durMs = p.duration.toLong()) }
    }

    fun nextLocal(step: Int = 1) {
        val list = localQueue.ifEmpty { _songs.value }
        val i = list.indexOfFirst { it.id == _local.value.songId }
        if (i < 0 || list.isEmpty()) { stopLocal(); return }
        val to = if (_shuffle.value && list.size > 1) list.indices.filter { it != i }.random() else (i + step + list.size) % list.size
        playLocal(list[to], list)
    }

    /** Sends [song] to the screen and plays it there at once; when the screen is not reachable it is queued instead and goes at the next connection. */
    fun sendAndPlay(song: PhoneSong) {
        if (!requireLicence()) return
        val u = _unit.value
        if (u == null || _reachable.value != true) { likeSong(song); return }
        scope.launch { if (sendOne(u, song.uri, "1")) { _sent.value = _sent.value + song.uri.toString(); saveMusicSets(); refreshItems(); delay(800); refreshNow() } }
    }

    /** Liking a song queues it for the screen: it is sent at once when connected, otherwise by itself at the next connection. */
    fun likeSong(song: PhoneSong) {
        if (!requireLicence()) return
        val key = song.uri.toString()
        if (key in _sent.value) return
        _queued.value = _queued.value + key
        saveMusicSets()
        if (_reachable.value == true) flushMusicQueue()
    }

    fun unlikeSong(song: PhoneSong) { _queued.value = _queued.value - song.uri.toString(); saveMusicSets() }

    private var flushing = false

    /** Sends every liked song that is still waiting, one after another. */
    fun flushMusicQueue() {
        if (!_licensed.value) return
        val u = _unit.value ?: return
        if (flushing || _queued.value.isEmpty()) return
        flushing = true
        scope.launch {
            try {
                for (key in _queued.value.toList()) {
                    if (key !in _queued.value) continue
                    val ok = sendOne(u, Uri.parse(key))
                    if (!ok) break
                    _queued.value = _queued.value - key
                    _sent.value = _sent.value + key
                    saveMusicSets()
                }
                refreshItems()
            } finally { flushing = false }
        }
    }

    // ---- a fuel entry in the car log: it sets the fuel price of the trips and is sent to the unit's fuel log ----
    /** A new fuel entry: the price per litre (amount ÷ litres) becomes the price the trips are costed with, and the entry waits to be sent to the unit. */
    fun onFuelEntry(e: com.sharkaawy.carlauncher.shared.GEntry) {
        val liters = e.liters ?: return
        if (liters <= 0.0 || e.amount <= 0.0) return
        val price = e.amount / liters
        setFuelPrice(com.sharkaawy.carlauncher.shared.Garage.money(price))
        val body = org.json.JSONObject().put("liters", liters).put("price", price).put("odo", (e.odo ?: 0).toDouble()).put("full", true).put("date", e.ts).toString()
        runCatching { PhoneDb.get(app).queueFuel(body) }
        flushFuelQueue()
    }

    // ---- the car settings, kept the same on the phone and the unit (odometer start, tank, fuel price) ----
    /** The odometer when counting began and now (as the unit last said; null = not known yet) and the tank in litres. */
    data class CarSet(val odoStart: Double?, val odoNow: Double?, val tank: Int?)
    private val carPrefs get() = app.getSharedPreferences("carset", 0)
    private val _carSet = MutableStateFlow(CarSet(null, null, null))
    val carSet: StateFlow<CarSet> = _carSet.asStateFlow()

    private fun loadCarSet() {
        loadCarLook()
        val p = carPrefs
        _carNow.value = p.getLong("now_at", 0L).takeIf { it > 0 }?.let { at ->
            CarNow(p.getFloat("now_fuel", -1f).takeIf { it >= 0f }, p.getInt("now_range", -1).takeIf { it >= 0 }, p.getBoolean("now_moving", false), at, p.getInt("now_faults", -1), p.getLong("now_scan", 0L))
        }
        _carSet.value = CarSet(
            p.getString("odoStart", null)?.toDoubleOrNull(), p.getString("odoNow", null)?.toDoubleOrNull(), p.getInt("tank", 0).takeIf { it > 0 },
        )
    }

    /** The odometer reading when counting began, typed on the phone: kept here and sent to the unit (now, or when it is next reachable). */
    fun setOdoStart(text: String) {
        val v = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..2_000_000.0 } ?: return
        val old = _carSet.value
        // The distance driven since the start stays the same, so the current reading moves with the start.
        val now = old.odoNow?.let { n -> old.odoStart?.let { s -> v + (n - s) } }
        carPrefs.edit().putString("odoStart", v.toString()).putString("odoNow", now?.toString()).putBoolean("d_odoStart", true).apply()
        _carSet.value = old.copy(odoStart = v, odoNow = now)
        // The readings kept with the car log's entries were start + driven too, so they move by the same amount.
        old.odoStart?.let { s -> runCatching { GarageStore.shiftOdo(v - s) } }
        pushCarSettings()
    }

    fun setTank(text: String) {
        val v = text.trim().toIntOrNull()?.takeIf { it in 20..120 } ?: return
        carPrefs.edit().putInt("tank", v).putBoolean("d_tank", true).apply()
        _carSet.value = _carSet.value.copy(tank = v)
        pushCarSettings()
    }

    // ---- The "Look and car" page: the look (see PhoneLook), and the car's name, plate and picture on the unit's dashboard ----
    /** [supported]: the unit answered with these (an older unit does not); [hasPicture]: it shows its own car picture. */
    data class CarLook(
        val name: String = "", val plate: String = "", val supported: Boolean = false, val hasPicture: Boolean = false,
        /** The rest of the unit's look, null until an up-to-date unit answered: picture size %, gauge style, text size %, screen size % (0 auto), side bar, language, tiles. */
        val carPct: Int? = null, val gauge: Int? = null, val font: Int? = null, val ui: Int? = null, val railSide: Int? = null, val lang: String? = null,
        val tiles: List<String>? = null, val tileOptions: List<Pair<String, String>> = emptyList(),
    )
    private val _carLook = MutableStateFlow(CarLook())
    val carLook: StateFlow<CarLook> = _carLook.asStateFlow()
    private val _carPicture = MutableStateFlow<ByteArray?>(null)
    /** The car picture the unit shows (fetched when the page opens), or null for the app's own. */
    val carPicture: StateFlow<ByteArray?> = _carPicture.asStateFlow()
    private val _pictureBusy = MutableStateFlow(false)
    val pictureBusy: StateFlow<Boolean> = _pictureBusy.asStateFlow()

    private fun loadCarLook() {
        val p = carPrefs
        // the rest as the unit last told it, with the changes still waiting to go on top
        val k = runCatching { org.json.JSONObject(p.getString("lk", "{}")!!) }.getOrDefault(org.json.JSONObject())
        val w = pending()
        fun int(key: String) = when { w.has(key) -> w.optInt(key); k.has(key) -> k.optInt(key); else -> null }
        fun list(a: org.json.JSONArray?) = a?.let { x -> (0 until x.length()).map { x.optString(it) } }
        _carLook.value = CarLook(
            p.getString("carName", "").orEmpty(), p.getString("carPlate", "").orEmpty(),
            supported = k.optBoolean("supported"), hasPicture = k.optBoolean("hasPicture"),
            carPct = int("carPct"), gauge = int("gauge"), font = int("font"), ui = int("ui"), railSide = int("railSide"),
            lang = if (w.has("lang")) w.optString("lang") else if (k.has("lang")) k.optString("lang") else null,
            tiles = list(w.optJSONArray("tiles")) ?: list(k.optJSONArray("tiles")),
            tileOptions = k.optJSONArray("tileOptions")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { t -> t.optString("id") to t.optString("name") } } }.orEmpty(),
        )
        // the car picture last seen, for when the unit is away
        if (_carPicture.value == null) runCatching { java.io.File(app.filesDir, "car-picture.png").takeIf { it.isFile }?.readBytes() }.getOrNull()?.let { _carPicture.value = it }
    }

    /** Keeps what the unit said about its look, for the page to show while the unit is away. */
    private fun saveCarLook(c: CarLook) {
        val o = org.json.JSONObject().put("supported", c.supported).put("hasPicture", c.hasPicture)
        c.carPct?.let { o.put("carPct", it) }; c.gauge?.let { o.put("gauge", it) }; c.font?.let { o.put("font", it) }
        c.ui?.let { o.put("ui", it) }; c.railSide?.let { o.put("railSide", it) }; c.lang?.let { o.put("lang", it) }
        c.tiles?.let { o.put("tiles", org.json.JSONArray(it)) }
        o.put("tileOptions", org.json.JSONArray().also { a -> c.tileOptions.forEach { (id, n) -> a.put(org.json.JSONObject().put("id", id).put("name", n)) } })
        carPrefs.edit().putString("lk", o.toString()).apply()
    }
    private fun keepPicture(b: ByteArray?) {
        runCatching { val f = java.io.File(app.filesDir, "car-picture.png"); if (b == null) f.delete() else f.writeBytes(b) }
    }

    // Changes to the rest of the unit's look wait here (and in prefs, for when the unit is offline) until the unit took them.
    private fun pending(): org.json.JSONObject = runCatching { org.json.JSONObject(carPrefs.getString("pend", "{}")!!) }.getOrDefault(org.json.JSONObject())
    private fun setPending(key: String, value: Any) {
        val p = pending().put(key, value); carPrefs.edit().putString("pend", p.toString()).apply(); pushCarSettings()
    }
    fun setCarPct(v: Int) { val c = v.coerceIn(60, 150); _carLook.value = _carLook.value.copy(carPct = c); setPending("carPct", c) }
    fun setGauge(v: Int) { _carLook.value = _carLook.value.copy(gauge = v); setPending("gauge", v) }
    fun setFont(v: Int) { val c = v.coerceIn(80, 130); _carLook.value = _carLook.value.copy(font = c); setPending("font", c) }
    fun setUiScale(v: Int) { val c = if (v == 0) 0 else v.coerceIn(60, 150); _carLook.value = _carLook.value.copy(ui = c); setPending("ui", c) }
    fun setRailSide(v: Int) { _carLook.value = _carLook.value.copy(railSide = v); setPending("railSide", v) }
    fun setUnitLang(v: String) { _carLook.value = _carLook.value.copy(lang = v); setPending("lang", v) }
    fun setTile(slot: Int, id: String) {
        val t = (_carLook.value.tiles ?: return).toMutableList().also { if (slot in it.indices) it[slot] = id }
        _carLook.value = _carLook.value.copy(tiles = t); setPending("tiles", org.json.JSONArray(t))
    }

    /** A picture of the unit's screen for the page's small live view, quietly (null when it cannot be had now). */
    suspend fun thumb(): ByteArray? {
        val u = _unit.value ?: return null
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { UnitClient.screenshot(u.host, u.port, u.token) }.onSuccess { _reachable.value = true }.getOrNull()
        }
    }
    /** Opens the big picture view with a picture already taken. */
    fun showShot(b: ByteArray) { _shot.value = b }

    fun setLook(look: Int) { PhoneLook.set(app, look, PhoneLook.LookAccent.getOrElse(look) { 0 }, dirty = true); pushCarSettings() }
    fun setAccent(accent: Int) { PhoneLook.set(app, PhoneLook.look, accent, dirty = true); pushCarSettings() }
    fun setCarName(v: String) {
        val t = v.take(40); carPrefs.edit().putString("carName", t).putBoolean("d_carName", true).apply()
        _carLook.value = _carLook.value.copy(name = t); pushCarSettings()
    }
    fun setCarPlate(v: String) {
        val t = v.take(20); carPrefs.edit().putString("carPlate", t).putBoolean("d_carPlate", true).apply()
        _carLook.value = _carLook.value.copy(plate = t); pushCarSettings()
    }

    /** Fetches the picture the unit shows, for the page's preview. */
    fun loadCarPicture() {
        val u = _unit.value ?: return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { UnitClient.carImage(u.host, u.port, u.token) }.onSuccess { _carPicture.value = it; keepPicture(it) }
        }
    }

    /** Sends a picture picked on the phone (a PNG with a see-through background) to the unit, or with null goes back to the app's own. */
    fun setCarPicture(png: ByteArray?) {
        val u = _unit.value ?: return say(Msg(R.string.home_offline))
        if (png != null) {
            if (png.size > 8 * 1024 * 1024) return say(Msg(R.string.look_pic_too_big))
            if (!com.sharkaawy.carlauncher.shared.PngCheck.isPng(png)) return say(Msg(R.string.look_pic_not_png))
            if (!com.sharkaawy.carlauncher.shared.PngCheck.hasTransparency(png)) return say(Msg(R.string.look_pic_not_clear))
        }
        _pictureBusy.value = true
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                UnitClient.setCarImage(u.host, u.port, u.token, png)
                _carPicture.value = png; keepPicture(png)
                _carLook.value = _carLook.value.copy(hasPicture = png != null)
                // back to the original: fetch the one the unit now shows
                if (png == null) loadCarPicture()
                say(Msg(R.string.look_pic_sent))
            } catch (e: Exception) {
                say(Msg(if (e is com.sharkaawy.carlauncher.shared.UnitException && e.status == 404) R.string.look_unit_old else R.string.look_pic_failed))
            } finally { _pictureBusy.value = false }
        }
    }

    // ---- A picture of the unit's screen ----
    private val _shot = MutableStateFlow<ByteArray?>(null)
    /** The last picture taken of the unit's screen, shown with a share button until closed. */
    val shot: StateFlow<ByteArray?> = _shot.asStateFlow()
    private val _shotBusy = MutableStateFlow(false)
    val shotBusy: StateFlow<Boolean> = _shotBusy.asStateFlow()
    fun closeShot() { stopRecording(); stopLive(); _shot.value = null }

    /** Keeps the shown picture in the phone's gallery (Pictures/Car Launcher). */
    fun saveShot() {
        val b = _shot.value ?: return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val f = File(File(app.cacheDir, "share").apply { mkdirs() }, "CarLauncher-screen-${System.currentTimeMillis()}.jpg").apply { writeBytes(b) }
            say(Msg(if (ScreenMedia.save(app, f, "image/jpeg", video = false)) R.string.shot_saved else R.string.shot_save_failed))
            f.delete()
        }
    }

    private var recorder: ScreenRecorder? = null
    private val _recording = MutableStateFlow(false)
    /** A video of the live view is being recorded. */
    val recording: StateFlow<Boolean> = _recording.asStateFlow()
    private val _recordStart = MutableStateFlow(0L)
    val recordStart: StateFlow<Long> = _recordStart.asStateFlow()

    /** Records the live view as a video (starts the live view if needed); stop with [stopRecording], which saves it in the gallery. */
    fun startRecording() {
        val first = _shot.value ?: return
        if (recorder != null) return
        val r = ScreenRecorder(File(app.cacheDir, "rec"))
        if (!r.start(first)) return say(Msg(R.string.shot_rec_failed))
        recorder = r; _recording.value = true; _recordStart.value = System.currentTimeMillis()
        startLive()
    }

    fun stopRecording() {
        val r = recorder ?: return
        recorder = null; _recording.value = false
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val f = r.stop()
            say(Msg(if (f != null && ScreenMedia.save(app, f, "video/mp4", video = true)) R.string.shot_rec_saved else R.string.shot_save_failed))
            f?.delete()
        }
    }

    private val _live = MutableStateFlow(false)
    /** Live view: a new picture of the screen about every second while the picture is open, like a video. */
    val live: StateFlow<Boolean> = _live.asStateFlow()
    private var liveJob: kotlinx.coroutines.Job? = null
    fun stopLive() { stopRecording(); liveJob?.cancel(); liveJob = null; _live.value = false }
    fun startLive() {
        val u = _unit.value ?: return
        if (liveJob != null) return
        _live.value = true
        liveJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            var misses = 0
            while (true) {
                try { val b = UnitClient.screenshot(u.host, u.port, u.token); _shot.value = b; recorder?.add(b); _reachable.value = true; misses = 0 }
                catch (e: Exception) {
                    val away = (e as? com.sharkaawy.carlauncher.shared.UnitException)?.status == 409
                    // another app in front: keep the last picture and wait; anything else three times running ends the live view
                    if (!away && ++misses >= 3) { say(Msg(R.string.shot_failed)); stopRecording(); break }
                }
                kotlinx.coroutines.delay(800)
            }
            liveJob = null; _live.value = false
        }
    }

    fun takeScreenshot() {
        val u = _unit.value ?: return say(Msg(R.string.home_offline))
        if (_shotBusy.value) return
        _shotBusy.value = true
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try { _shot.value = UnitClient.screenshot(u.host, u.port, u.token); _reachable.value = true }
            catch (e: Exception) {
                val st = (e as? com.sharkaawy.carlauncher.shared.UnitException)?.status
                say(Msg(when (st) { 409 -> R.string.shot_away; 404 -> R.string.look_unit_old; else -> R.string.shot_failed }))
            } finally { _shotBusy.value = false }
        }
    }

    /** The picture as a file other apps can take (WhatsApp, the gallery…). */
    fun shotUri(): Uri? {
        val b = _shot.value ?: return null
        val dir = File(app.cacheDir, "share").apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("screen-") }?.forEach { it.delete() }
        val f = File(dir, "screen-${System.currentTimeMillis()}.jpg").apply { writeBytes(b) }
        return androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", f)
    }

    private var carSetJob: kotlinx.coroutines.Job? = null
    /** Sends the changes after a short pause, so typing a number sends it once. */
    private fun pushCarSettings() {
        carSetJob?.cancel()
        carSetJob = scope.launch { kotlinx.coroutines.delay(1500); syncCarSettingsNow() }
    }

    /** How the car stood the last time the unit answered: its fuel level (%), range (km), driving or not, and when (ms). Kept for offline. */
    data class CarNow(val fuelPct: Float?, val rangeKm: Int?, val moving: Boolean, val atMs: Long, val faults: Int = -1, val scanAt: Long = 0L)
    private val _carNow = MutableStateFlow<CarNow?>(null)
    val carNow: StateFlow<CarNow?> = _carNow.asStateFlow()

    fun syncCarSettings() { scope.launch { syncCarSettingsNow() } }

    /** Sends what changed on the phone, then takes the unit's values (what was changed on the unit comes to the phone). */
    private suspend fun syncCarSettingsNow() {
        val u = _unit.value ?: return
        val p = carPrefs
        val body = org.json.JSONObject()
        if (p.getBoolean("d_odoStart", false)) p.getString("odoStart", null)?.toDoubleOrNull()?.let { body.put("odoStart", it) }
        if (p.getBoolean("d_tank", false)) p.getInt("tank", 0).takeIf { it > 0 }?.let { body.put("tank", it) }
        if (p.getBoolean("d_price", false)) body.put("price", (_fuelPrice.value ?: 0f).toDouble())
        // the look and the car's name and plate from the "Look and car" page
        if (p.getBoolean("d_look", false)) body.put("look", PhoneLook.look)
        if (p.getBoolean("d_accent", false)) body.put("accent", PhoneLook.accentIndex)
        if (p.getBoolean("d_carName", false)) body.put("carName", p.getString("carName", "").orEmpty())
        if (p.getBoolean("d_carPlate", false)) body.put("carPlate", p.getString("carPlate", "").orEmpty())
        val pend = pending()
        pend.keys().forEach { body.put(it, pend.get(it)) }
        val sent = body.keys().asSequence().toList()
        val s = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { UnitClient.carSettings(u.host, u.port, u.token, if (sent.isEmpty()) null else body.toString()) }
        } catch (_: Exception) { return }
        val e = carPrefs.edit()
        sent.forEach { e.putBoolean("d_$it", false) }
        // What was changed on the unit comes here, unless the phone has a newer change waiting to go
        val waiting = { k: String -> k !in sent && carPrefs.getBoolean("d_$k", false) }
        if (s.look != null && s.accent != null && !waiting("look") && !waiting("accent")) PhoneLook.set(app, s.look!!, s.accent!!, dirty = false)
        if (s.carName != null && !waiting("carName")) { e.putString("carName", s.carName); _carLook.value = _carLook.value.copy(name = s.carName!!) }
        if (s.carPlate != null && !waiting("carPlate")) { e.putString("carPlate", s.carPlate); _carLook.value = _carLook.value.copy(plate = s.carPlate!!) }
        if (s.look != null) _carLook.value = _carLook.value.copy(supported = true, hasPicture = s.carImage)
        // what was sent is no longer waiting (unless changed again meanwhile); the unit's values fill in the rest
        val left = pending()
        pend.keys().forEach { k -> if (left.opt(k)?.toString() == pend.opt(k)?.toString()) left.remove(k) }
        e.putString("pend", left.toString())
        val c = _carLook.value
        _carLook.value = c.copy(
            carPct = if (left.has("carPct")) c.carPct else s.carPct ?: c.carPct,
            gauge = if (left.has("gauge")) c.gauge else s.gauge ?: c.gauge,
            font = if (left.has("font")) c.font else s.font ?: c.font,
            ui = if (left.has("ui")) c.ui else s.ui ?: c.ui,
            railSide = if (left.has("railSide")) c.railSide else s.railSide ?: c.railSide,
            lang = if (left.has("lang")) c.lang else s.lang ?: c.lang,
            tiles = if (left.has("tiles")) c.tiles else s.tiles ?: c.tiles,
            tileOptions = s.tileOptions ?: c.tileOptions,
        )
        if (s.look != null) saveCarLook(_carLook.value)
        if (s.fuelPct >= 0.0 || s.rangeKm >= 0) {
            val n = CarNow(s.fuelPct.takeIf { it >= 0.0 }?.toFloat(), s.rangeKm.takeIf { it >= 0 }, s.moving, System.currentTimeMillis(), s.faults, s.scanAt)
            _carNow.value = n
            e.putFloat("now_fuel", n.fuelPct ?: -1f).putInt("now_range", n.rangeKm ?: -1).putBoolean("now_moving", n.moving).putLong("now_at", n.atMs)
                .putInt("now_faults", n.faults).putLong("now_scan", n.scanAt)
        }
        e.putString("odoStart", s.odoStart.toString()).putString("odoNow", s.odoNow.toString())
        if (s.tank > 0) e.putInt("tank", s.tank)
        e.apply()
        // A start corrected on the unit moves the car log's readings here as it moved them there.
        val before = _carSet.value.odoStart
        if (before != null && "odoStart" !in sent && !carPrefs.getBoolean("d_odoStart", false)) runCatching { GarageStore.shiftOdo(s.odoStart - before) }
        _carSet.value = CarSet(s.odoStart, s.odoNow, s.tank.takeIf { it > 0 } ?: _carSet.value.tank)
        // The reading is read every minute here, so "done now" on the service page uses today's reading rather than the one from the last sync.
        if (s.odoNow > 0 && s.odoNow != _maint.value.odo) setMaint(_maint.value.copy(odo = s.odoNow))
        // The unit's price comes to the phone unless the phone has a newer one waiting to go.
        if (s.price > 0.0 && !carPrefs.getBoolean("d_price", false)) {
            val t = com.sharkaawy.carlauncher.shared.Garage.money(s.price)
            _fuelPrice.value = t.toFloatOrNull() ?: s.price.toFloat()
            tripPrefs.edit().putString("price", t).apply()
        }
    }

    /** Brings the fill-ups typed on the unit (its trips page) into the car log, so both show the same fuel. */
    fun fetchUnitFuel() {
        val u = _unit.value ?: return
        scope.launch {
            val list = runCatching { UnitClient.fuelList(u.host, u.port, u.token) }.getOrNull() ?: return@launch
            val price = _fuelPrice.value?.toDouble()
            val entries = list.map { f ->
                val p = f.price ?: price
                com.sharkaawy.carlauncher.shared.GEntry(
                    id = "unit" + f.date, ts = f.date, cat = "fuel",
                    amount = if (p != null) Math.round(p * f.liters * 1000.0) / 1000.0 else 0.0,
                    odo = f.odo.takeIf { it > 0.0 }?.toInt(), liters = Math.round(f.liters * 100.0) / 100.0,
                )
            }
            runCatching { GarageStore.addFromUnit(entries) }
        }
    }

    private var fuelFlushing = false
    /** Sends the fuel entries that wait (offline or not yet sent); each leaves the queue only when the unit confirmed it. */
    fun flushFuelQueue() {
        val u = _unit.value ?: return
        if (fuelFlushing) return
        val db = runCatching { PhoneDb.get(app) }.getOrNull() ?: return
        if (db.queuedFuel().isEmpty()) return
        fuelFlushing = true
        scope.launch {
            try {
                for ((id, body) in db.queuedFuel()) {
                    try { UnitClient.postFuel(u.host, u.port, u.token, body); db.unqueueFuel(id) }
                    catch (e: UnitException) { if (e.status == 400) db.unqueueFuel(id) else if (e.status == 404) break else break }
                    catch (_: Exception) { break }
                }
            } finally { fuelFlushing = false }
        }
    }

    // ---- the unit's trips.csv, read on the phone ----
    /** Where the trips on screen came from (the unit's name, or the file's name) and the trips, newest first. */
    data class TripsData(val source: String, val trips: List<PhoneTrip>)
    private val _trips = MutableStateFlow<TripsData?>(null)
    val trips: StateFlow<TripsData?> = _trips.asStateFlow()
    private val _fuelPrice = MutableStateFlow<Float?>(null)
    /** What a litre of fuel costs, typed once on this phone; the trips show their cost with it. */
    val fuelPrice: StateFlow<Float?> = _fuelPrice.asStateFlow()
    private val _minKm = MutableStateFlow(0.3f)
    /** Trips shorter than this many kilometres (parking moves, engine start/stop) are left out of the lists and totals; 0 shows everything. Kept on this phone. */
    val minKm: StateFlow<Float> = _minKm.asStateFlow()
    fun setMinKm(text: String) {
        _minKm.value = text.trim().replace(',', '.').toFloatOrNull()?.coerceIn(0f, 1000f) ?: 0f
        tripPrefs.edit().putString("minKm", text.trim()).apply()
    }
    /** The distance as it was typed, so the box shows "0.5" again after a restart. */
    fun minKmText(): String = tripPrefs.getString("minKm", null) ?: _minKm.value.toString().removeSuffix(".0")
    private val _currency = MutableStateFlow("")
    val currency: StateFlow<String> = _currency.asStateFlow()
    private val tripPrefs get() = app.getSharedPreferences("trips", 0)
    fun setFuelPrice(text: String) {
        val v = text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it > 0f }
        _fuelPrice.value = v
        tripPrefs.edit().putString("price", text.trim()).apply()
        carPrefs.edit().putBoolean("d_price", true).apply()
        pushCarSettings()
    }
    fun setCurrency(text: String) { _currency.value = text.take(6); tripPrefs.edit().putString("currency", text.take(6)).apply() }
    /** The price as it was typed, so the box shows "2.50" again after a restart. */
    fun fuelPriceText(): String = tripPrefs.getString("price", "") ?: ""
    private val _tripsLoading = MutableStateFlow(false)
    val tripsLoading: StateFlow<Boolean> = _tripsLoading.asStateFlow()
    /** The trips kept on the phone (the database), so the tab has something to show with no unit around. */
    private fun loadSavedTrips() {
        runCatching {
            val saved = PhoneDb.get(app).trips()
            if (saved.isNotEmpty()) _trips.value = TripsData(app.getSharedPreferences("unit", 0).getString("tripsSource", "") ?: "", saved)
        }
    }

    private fun showTrips(text: String, source: String, quiet: Boolean = false): Boolean {
        val parsed = TripsCsv.parse(text)
        if (parsed.isEmpty()) { if (!quiet) _message.value = Msg(R.string.trips_bad_file); return false }
        // Trips are only ever added: the unit keeps its newest ones, the phone keeps every trip it has seen (same start minute = same trip).
        val all = try { PhoneDb.get(app).let { val before = it.trips(); it.deleteTrips(TripsCsv.absorbed(before, parsed))
                // A trip the unit made longer (joined pieces) gets its route fetched again.
                val ends = before.associate { b -> b.start to b.end }
                it.deleteRoutes(parsed.filter { f -> ends[f.start]?.let { e -> e != f.end } == true }.map { f -> f.start })
                it.putTrips(parsed); it.trips() } } catch (_: Exception) { TripsCsv.merge(_trips.value?.trips.orEmpty(), parsed) }
        _trips.value = TripsData(source, all)
        app.getSharedPreferences("unit", 0).edit().putString("tripsSource", source).apply()
        if (!quiet) _message.value = Msg(R.string.trips_loaded, listOf(all.size))
        return true
    }

    /** Downloads trips.csv from the paired unit (it is always among the files the unit offers) and shows it. */
    fun loadTripsFromUnit(quiet: Boolean = false) {
        val u = _unit.value ?: run { if (!quiet) _message.value = Msg(R.string.files_not_paired); return }
        _tripsLoading.value = true
        scope.launch {
            try {
                val item = UnitClient.list(u.host, u.port, u.token).firstOrNull { it.name.equals("trips.csv", ignoreCase = true) }
                    ?: run { if (!quiet) _message.value = Msg(R.string.trips_none_on_unit); return@launch }
                val out = java.io.ByteArrayOutputStream()
                UnitClient.download(u.host, u.port, u.token, item.id, out)
                _reachable.value = true
                showTrips(out.toString("UTF-8"), u.name, quiet)
                fetchRoutes(u)
                fetchUnitFuel()
            } catch (e: Exception) {
                if (!quiet) _message.value = explain(e)
                if (e is IOException && e !is UnitException) _reachable.value = false
            } finally { _tripsLoading.value = false }
        }
    }

    /** Opens a link in Google Maps, or in whatever opens maps links when Maps is not installed. */
    private fun openInMaps(url: String) {
        val view = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        try { app.startActivity(android.content.Intent(view).setPackage("com.google.android.apps.maps")) }
        catch (e: Exception) { app.startActivity(view) }
    }

    /** A place shared from a maps app: the unit starts navigating to it. */
    fun sendDestination(text: String) {
        val u = _unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }
        scope.launch {
            try {
                UnitClient.navigate(u.host, u.port, u.token, text)
                _reachable.value = true
                _message.value = Msg(R.string.nav_sent, listOf(u.name))
            } catch (e: UnitException) {
                _message.value = when {
                    e.code == "place" -> Msg(R.string.nav_unreadable)
                    e.status == 404 -> Msg(R.string.unit_update_needed)
                    else -> explain(e)
                }
            } catch (e: Exception) {
                _message.value = explain(e)
                if (e is IOException) _reachable.value = false
            }
        }
    }

    /** "Where is my car?": the unit says where it is (parked spot, or live while driving) and this phone opens it on the map. */
    fun findCar() {
        val u = _unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }
        scope.launch {
            try {
                val spot = UnitClient.carSpot(u.host, u.port, u.token)
                _reachable.value = true
                _message.value = Msg(if (spot.parked) R.string.car_parked else R.string.car_live)
                openInMaps(spot.url)
            } catch (e: UnitException) {
                _message.value = when {
                    e.code == "nofix" -> Msg(R.string.car_nofix)
                    e.status == 404 -> Msg(R.string.unit_update_needed)
                    else -> explain(e)
                }
            } catch (e: Exception) {
                _message.value = explain(e)
                if (e is IOException) _reachable.value = false
            }
        }
    }

    /** Takes the routes of the trips that have none on the phone yet (newest first, a batch at a time) so every trip can open on the map later without the screen. */
    private suspend fun fetchRoutes(u: SavedUnit, limit: Int = 40) {
        val db = runCatching { PhoneDb.get(app) }.getOrNull() ?: return
        for (start in db.tripsWithoutRoute(limit)) {
            try {
                val pts = UnitClient.tripTrack(u.host, u.port, u.token, start)
                db.putRoute(start, com.sharkaawy.carlauncher.shared.RouteLink.encode(pts))
            } catch (e: UnitException) {
                if (e.code == "noroute") db.putRoute(start, "") else return   // an older unit has no such request: the link comes from the unit at the tap
            } catch (_: Exception) { return }
        }
    }

    /** Opens the trip's route in Google Maps: from the route kept on the phone, so it works with no connection to the screen; otherwise the unit is asked. */
    fun openTripRoute(trip: PhoneTrip) {
        val stored = runCatching { PhoneDb.get(app).route(trip.start) }.getOrNull()
        if (stored != null) {
            val link = com.sharkaawy.carlauncher.shared.RouteLink.link(com.sharkaawy.carlauncher.shared.RouteLink.decode(stored))
            if (link != null) openInMaps(link) else _message.value = Msg(R.string.trips_no_route)
            return
        }
        val u = _unit.value ?: run { _message.value = Msg(R.string.trips_route_not_saved); return }
        scope.launch {
            try {
                val link = try {
                    val pts = UnitClient.tripTrack(u.host, u.port, u.token, trip.start)
                    runCatching { PhoneDb.get(app).putRoute(trip.start, com.sharkaawy.carlauncher.shared.RouteLink.encode(pts)) }
                    com.sharkaawy.carlauncher.shared.RouteLink.link(pts)
                } catch (e: UnitException) {
                    if (e.status == 404 && e.code != "noroute") UnitClient.tripRoute(u.host, u.port, u.token, trip.start) else throw e
                }
                _reachable.value = true
                if (link != null) openInMaps(link) else _message.value = Msg(R.string.trips_no_route)
            } catch (e: UnitException) {
                _message.value = when {
                    e.code == "noroute" -> Msg(R.string.trips_no_route)
                    e.status == 404 -> Msg(R.string.trips_update_unit)
                    else -> explain(e)
                }
            } catch (e: Exception) {
                _message.value = explain(e)
                if (e is IOException) _reachable.value = false
            }
        }
    }

    /** Opens a trips CSV the user picked (a copy of the unit's export, from Downloads, a mail attachment…). */
    fun openTripsFile(uri: Uri) {
        _tripsLoading.value = true
        scope.launch {
            try {
                val text = app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: throw IOException("cannot read")
                showTrips(text, nameAndSize(uri).first)
            } catch (e: Exception) { _message.value = Msg(R.string.trips_bad_file) }
            finally { _tripsLoading.value = false }
        }
    }

    // ---- unit -> phone ----
    fun refreshItems() {
        val u = _unit.value ?: return
        _loading.value = true
        scope.launch {
            try { _items.value = UnitClient.list(u.host, u.port, u.token); _reachable.value = true }
            catch (e: Exception) { _message.value = explain(e); if (e is IOException && e !is UnitException) _reachable.value = false }
            finally { _loading.value = false }
        }
    }

    fun download(item: UnitItem) {
        if (!requireLicence()) return
        val u = _unit.value ?: return
        scope.launch {
            val id = nextId++
            track(Active(id, item.name, false, 0, item.size))
            try {
                val bytes = saveToDownloads(item.name) { out ->
                    UnitClient.download(u.host, u.port, u.token, item.id, out, onProgress = { done, total -> track(Active(id, item.name, false, done, if (total >= 0) total else item.size)) })
                }
                record(TransferEntry(System.currentTimeMillis(), Direction.RECEIVED, item.name, bytes, u.name, true))
                _message.value = Msg(R.string.msg_done, listOf(item.name))
            } catch (e: Exception) {
                record(TransferEntry(System.currentTimeMillis(), Direction.RECEIVED, item.name, 0, u.name, false, (e as? UnitException)?.code ?: (e.message ?: "error")))
                _message.value = explain(e)
            } finally { untrack(id) }
        }
    }

    // ---- customer accounts: the owner makes them, the customer logs in with one ----
    private val _accounts = MutableStateFlow<List<com.sharkaawy.carlauncher.shared.AccountRow>>(emptyList())
    /** The accounts on the server (owner). */
    val accounts: StateFlow<List<com.sharkaawy.carlauncher.shared.AccountRow>> = _accounts.asStateFlow()

    fun refreshAccounts() {
        val keys = _owner.value ?: return
        scope.launch { try { _accounts.value = com.sharkaawy.carlauncher.shared.AccountApi.parseUsers(AdminApi.call(serverBase(), keys.privateHex, "userList")) } catch (e: AdminError) { serverError(e) } }
    }

    /** userCreate / userPass / userDelete for [user] (owner), then reload the accounts. */
    fun accountAction(action: String, user: String, pass: String? = null) {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        scope.launch {
            try {
                AdminApi.call(serverBase(), keys.privateHex, action, mapOf("user" to user.trim(), "pass" to pass))
                _message.value = Msg(R.string.msg_cust_done)
                refreshAccounts()
            } catch (e: AdminError) { serverError(e) }
        }
    }

    /** Puts a licence in a customer's account ("" = takes it out): signs its file again from the server's record and stores that on the server, so the screen and the customer's app can fetch it. */
    fun assignLicense(r: com.sharkaawy.carlauncher.shared.LicenseRow, user: String) {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        scope.launch {
            try {
                if (user.isNotBlank()) {
                    val text = License.sign(keys.privateHex, r.device, r.createdMs, r.name.ifBlank { r.device }, r.annual, r.expMs, r.grace, r.id)
                    AdminApi.call(serverBase(), keys.privateHex, "setFile", mapOf("id" to r.id, "file" to text))
                }
                AdminApi.call(serverBase(), keys.privateHex, "assign", mapOf("id" to r.id, "user" to user.trim()))
                _message.value = Msg(R.string.msg_cust_done)
                _customersBusy.value = false
                refreshCustomers()
                refreshAccounts()
            } catch (e: AdminError) { serverError(e) }
        }
    }

    /** What the customer's app knows about the logged-in account. */
    // ---- what an unlicensed customer can use ----
    private val gatePrefs get() = app.getSharedPreferences("licence_gate", 0)
    private val _licensed = MutableStateFlow(BuildConfig.OWNER_TOOLS)
    /** Files, trips, sending songs to the screen and adding to the car log need an activated screen (see LicenceGate). Always true in the owner app. */
    val licensed: StateFlow<Boolean> = _licensed.asStateFlow()
    private val _askActivation = MutableStateFlow(false)
    /** True while the "this needs activation" dialog should show (a locked action was tried). */
    val askActivation: StateFlow<Boolean> = _askActivation.asStateFlow()
    fun dismissActivation() { _askActivation.value = false }

    /** False (and the activation dialog opens) when the customer is not licensed; use before every locked action. */
    fun requireLicence(): Boolean {
        if (_licensed.value) return true
        _askActivation.value = true
        return false
    }

    private val _trialDaysLeft = MutableStateFlow(0)
    /** Days left of the customer app's free week (0 = over); shown while nothing else opens the app. */
    val trialDaysLeft: StateFlow<Int> = _trialDaysLeft.asStateFlow()
    private val _ownerLock = MutableStateFlow(0)
    /** The owner's choice for this app (LicenceGate.LOCK_*). */
    val ownerLock: StateFlow<Int> = _ownerLock.asStateFlow()

    /** Now, never earlier than the server's clock last said: turning the phone's date back does not stretch the free week. */
    private fun gateNow(): Long = maxOf(System.currentTimeMillis(), gatePrefs.getLong("server_now", 0L))

    /** Looks again (the free week may have just ended while the app was open). */
    fun updateLicensed() {
        val start = gatePrefs.getLong("trial_start", 0L)
        val now = gateNow()
        val lock = gatePrefs.getInt("lock", 0)
        _ownerLock.value = lock
        _trialDaysLeft.value = com.sharkaawy.carlauncher.shared.LicenceGate.trialDaysLeft(start, now)
        val unit = gatePrefs.getString("unit", null); val acct = gatePrefs.getBoolean("account", false)
        _licensed.value = com.sharkaawy.carlauncher.shared.LicenceGate.allowed(unit, acct, BuildConfig.OWNER_TOOLS, start, now, lock)
        // Open only thanks to the free week (the banner on the home page counts its days down).
        _onTrial.value = _licensed.value && !com.sharkaawy.carlauncher.shared.LicenceGate.allowed(unit, acct, BuildConfig.OWNER_TOOLS, 0L, now, lock)
    }
    private val _onTrial = MutableStateFlow(false)
    val onTrial: StateFlow<Boolean> = _onTrial.asStateFlow()

    /** The server's answer to the app's hello: its free week counts from when the server first saw this phone (a reinstall does not restart it). */
    fun applyInstall(info: com.sharkaawy.carlauncher.shared.InstallInfo) {
        if (!this::app.isInitialized) return
        val e = gatePrefs.edit()
        if (info.createdMs > 0) e.putLong("trial_start", info.createdMs)
        if (info.serverNowMs > 0) e.putLong("server_now", info.serverNowMs)
        e.putInt("lock", info.lock).apply()
        updateLicensed()
    }

    /** A push from the owner closing / opening this app. */
    fun applyLock(lock: Int) {
        if (!this::app.isInitialized) return
        gatePrefs.edit().putInt("lock", lock.coerceIn(0, 2)).apply()
        updateLicensed()
    }

    /** The screen's last answer and the account's licences are remembered, so the pages stay open (or closed) away from the car's Wi-Fi too. */
    private fun startLicenceGate() {
        // Until the server answers, the free week counts from the first start of the app on this phone.
        if (gatePrefs.getLong("trial_start", 0L) == 0L) gatePrefs.edit().putLong("trial_start", System.currentTimeMillis()).apply()
        updateLicensed()
        scope.launch { _device.collect { d -> if (d != null) { gatePrefs.edit().putString("unit", d.status).apply(); updateLicensed() } } }
        scope.launch {
            _account.collect { a ->
                if (a.user == null) gatePrefs.edit().putBoolean("account", false).apply()
                else if (a.loaded) gatePrefs.edit().putBoolean("account", a.licenses.any { it.active }).apply()
                updateLicensed()
            }
        }
    }

    data class AccountState(val user: String? = null, val licenses: List<com.sharkaawy.carlauncher.shared.AccountLicense> = emptyList(), val busy: Boolean = false, val loaded: Boolean = false)
    private val acctPrefs get() = app.getSharedPreferences("account", 0)
    // Filled in init(): `app` does not exist yet while this object is being built.
    private val _account = MutableStateFlow(AccountState())
    val account: StateFlow<AccountState> = _account.asStateFlow()

    private fun accountError(e: AdminError) {
        _message.value = when (e.message) {
            "wrong" -> Msg(R.string.msg_acct_wrong)
            "locked" -> Msg(R.string.msg_acct_locked)
            "login" -> { acctPrefs.edit().clear().apply(); _account.value = AccountState(); Msg(R.string.msg_acct_relogin) }
            else -> Msg(R.string.msg_cust_error, listOf(e.message ?: "?"))
        }
    }

    fun login(user: String, pass: String) {
        if (_account.value.busy) return
        _account.update { it.copy(busy = true) }
        scope.launch {
            try {
                val s = com.sharkaawy.carlauncher.shared.AccountApi.login(serverBase(), user, pass)
                acctPrefs.edit().putString("token", s.token).putString("user", s.user).apply()
                _account.value = AccountState(s.user, emptyList(), true)
                refreshAccount()
            } catch (e: AdminError) { _account.update { it.copy(busy = false) }; accountError(e) }
        }
    }

    fun logout() {
        val t = acctPrefs.getString("token", null)
        acctPrefs.edit().clear().apply()
        _account.value = AccountState()
        if (t != null) scope.launch { com.sharkaawy.carlauncher.shared.AccountApi.logout(serverBase(), t) }
    }

    /** Loads this customer's licences; when the paired screen is not activated and one of them is for it, sends it there by itself. */
    fun refreshAccount() {
        val t = acctPrefs.getString("token", null) ?: return
        _account.update { it.copy(busy = true) }
        scope.launch {
            try {
                val l = com.sharkaawy.carlauncher.shared.AccountApi.licenses(serverBase(), t)
                _account.update { it.copy(licenses = l, busy = false, loaded = true) }
                val d = _device.value
                if (d != null && d.status != DeviceStatus.LICENSED && d.status != DeviceStatus.OPEN) {
                    l.firstOrNull { it.active && it.file.isNotBlank() && it.device == d.deviceId }?.let { sendAccountLicense(it) }
                }
            } catch (e: AdminError) { _account.update { it.copy(busy = false) }; accountError(e) }
        }
    }

    /** Hands a licence from the account to the paired screen (which checks the owner's signature and its own id). */
    fun sendAccountLicense(l: com.sharkaawy.carlauncher.shared.AccountLicense) {
        val u = _unit.value ?: run { _message.value = Msg(R.string.files_not_paired); return }
        if (l.file.isBlank()) { _message.value = Msg(R.string.msg_acct_nofile); return }
        scope.launch {
            try {
                UnitClient.installLicense(u.host, u.port, u.token, l.file)
                _message.value = Msg(R.string.msg_license_sent, listOf(u.name))
                refreshDevice()
            } catch (e: Exception) { _message.value = explainLicense(e) }
        }
    }

    // ---- the release notes the owner types (shown next to "update" in every app) ----
    private val _notes = MutableStateFlow<String?>(null)
    /** The notes saved on the server (empty = those of the build); null until they are loaded. */
    val notes: StateFlow<String?> = _notes.asStateFlow()

    fun loadNotes() {
        val keys = _owner.value ?: return
        scope.launch { try { _notes.value = AdminApi.call(serverBase(), keys.privateHex, "getNotes").optString("notes") } catch (e: AdminError) { serverError(e) } }
    }

    fun saveNotes(text: String) {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        scope.launch {
            try {
                AdminApi.call(serverBase(), keys.privateHex, "setNotes", mapOf("notes" to text.trim()))
                _notes.value = text.trim()
                _message.value = Msg(R.string.notes_saved)
                checkLatest()
            } catch (e: AdminError) { serverError(e) }
        }
    }

    // ---- the website: prices, contact, page texts and the orders that come in from it (owner only) ----
    private val _site = MutableStateFlow<SiteState?>(null)
    /** The website's settings as the server has them now; null until loaded. */
    val site: StateFlow<SiteState?> = _site.asStateFlow()
    private val _orders = MutableStateFlow<List<OrderRow>?>(null)
    /** The orders sent from the website (newest first); null until loaded. */
    val orders: StateFlow<List<OrderRow>?> = _orders.asStateFlow()
    private val _siteBusy = MutableStateFlow(false)
    val siteBusy: StateFlow<Boolean> = _siteBusy.asStateFlow()
    private val _siteError = MutableStateFlow<String?>(null)
    /** Why the last load of the website page failed (stays until a load works), so the page can say it instead of loading forever. */
    val siteError: StateFlow<String?> = _siteError.asStateFlow()
    private fun siteFail(e: AdminError) { _siteError.value = e.message ?: "?"; serverError(e) }

    fun loadSite() {
        val keys = _owner.value ?: return
        scope.launch {
            _siteBusy.value = true; _siteError.value = null
            try { _site.value = SiteState.parse(AdminApi.call(serverBase(), keys.privateHex, "siteGet")) } catch (e: AdminError) { siteFail(e) } finally { _siteBusy.value = false }
        }
    }

    /** Saves what changed: [site] is the prices/contact part (or null), [texts] maps a language to the page texts that were edited (an empty text = back to the default). */
    fun saveSite(site: org.json.JSONObject?, texts: Map<String, Map<String, String>>) {
        val keys = _owner.value ?: run { _message.value = Msg(R.string.msg_no_owner_key); return }
        scope.launch {
            _siteBusy.value = true
            try {
                val t = org.json.JSONObject()
                for ((lang, m) in texts) { val o = org.json.JSONObject(); for ((path, v) in m) o.put(path, v); t.put(lang, o) }
                AdminApi.call(serverBase(), keys.privateHex, "siteSet", mapOf("site" to site, "texts" to t))
                _site.value = SiteState.parse(AdminApi.call(serverBase(), keys.privateHex, "siteGet"))
                _message.value = Msg(R.string.site_saved)
            } catch (e: AdminError) { serverError(e) } finally { _siteBusy.value = false }
        }
    }

    fun loadOrders(status: String? = null) {
        val keys = _owner.value ?: return
        scope.launch {
            _siteBusy.value = true; _siteError.value = null
            try {
                val j = AdminApi.call(serverBase(), keys.privateHex, "orderList", mapOf("status" to status, "limit" to 200))
                _orders.value = OrderRow.parseAll(j)
            } catch (e: AdminError) { siteFail(e) } finally { _siteBusy.value = false }
        }
    }

    fun setOrderStatus(id: Long, status: String, reload: String? = null) {
        val keys = _owner.value ?: return
        scope.launch {
            try {
                AdminApi.call(serverBase(), keys.privateHex, "orderSet", mapOf("oid" to id, "status" to status))
                _orders.value = OrderRow.parseAll(AdminApi.call(serverBase(), keys.privateHex, "orderList", mapOf("status" to reload, "limit" to 200)))
            } catch (e: AdminError) { serverError(e) }
        }
    }

    // ---- requests: the customer asks for a renewal or a new licence (the plan), the owner decides ----
    data class RenewUi(val plans: com.sharkaawy.carlauncher.shared.RenewPlans? = null, val state: com.sharkaawy.carlauncher.shared.RenewState? = null,
                       val busy: Boolean = false)
    /** Set by the activation page before it opens the contact page: false = a new licence, true = a renewal. Taken once. */
    val contactPreset = MutableStateFlow<Boolean?>(null)
    private val _renew = MutableStateFlow(RenewUi())
    /** What the customer's renewal card needs: the plans, the state of the last request, and whether a send is under way. */
    val renew: StateFlow<RenewUi> = _renew.asStateFlow()

    fun loadRenew(deviceId: String) {
        scope.launch {
            try {
                val p = com.sharkaawy.carlauncher.shared.RenewApi.plans(serverBase())
                val st = if (deviceId.isBlank()) null else runCatching { com.sharkaawy.carlauncher.shared.RenewApi.status(serverBase(), deviceId) }.getOrNull()
                _renew.update { it.copy(plans = p, state = st) }
            } catch (_: AdminError) { /* offline: the card says so when the customer tries to send */ }
        }
    }

    fun submitRenew(deviceId: String, plan: String, name: String, phone: String, note: String) {
        if (_renew.value.busy) return
        _renew.update { it.copy(busy = true) }
        scope.launch {
            try {
                val id = com.sharkaawy.carlauncher.shared.RenewApi.submit(serverBase(), deviceId, plan, name.trim(), phone.trim(), note.trim())
                _renew.update { it.copy(busy = false, state = com.sharkaawy.carlauncher.shared.RenewState(id, System.currentTimeMillis(), plan, "new", "")) }
                _message.value = Msg(R.string.renew_sent)
            } catch (e: AdminError) { requestFailed(e) }
        }
    }

    /** A request for a new licence (the screen has none yet): sent as an order the owner sees under "Orders". */
    fun submitNewLicence(deviceId: String, plan: String, name: String, phone: String, note: String, part: Int = 0, city: String = "", gov: Int = -1, wil: Int = -1, address: String = "") {
        if (_renew.value.busy) return
        _renew.update { it.copy(busy = true) }
        scope.launch {
            try {
                val r = com.sharkaawy.carlauncher.shared.RenewApi.order(serverBase(), deviceId.trim().uppercase(), plan, name.trim(), phone.trim(), note.trim(), java.util.Locale.getDefault().language, part, city.trim(), gov, wil, address.trim())
                _renew.update { it.copy(busy = false) }
                _message.value = if (r.wait > 0) Msg(R.string.req_sent_wait, listOf(r.wait)) else Msg(R.string.req_sent_new)
            } catch (e: AdminError) { requestFailed(e) }
        }
    }

    private fun requestFailed(e: AdminError) {
        _renew.update { it.copy(busy = false) }
        _message.value = when (e.message) {
            "pending" -> Msg(R.string.renew_pending)
            "no licence" -> Msg(R.string.renew_nolicence)
            "too early" -> Msg(R.string.renew_too_early_srv)
            "lifetime" -> Msg(R.string.renew_lifetime)
            "slow down" -> Msg(R.string.renew_slow)
            "name required", "name mismatch" -> Msg(R.string.renew_name_wrong)
            "bad request" -> Msg(R.string.req_check_data)
            else -> Msg(R.string.renew_failed, listOf(e.message ?: "?"))
        }
    }

    /** A page of the licence server's website (policies, home) for the customer to read. */
    fun siteUrl(path: String): String = com.sharkaawy.carlauncher.shared.ServerBase.site(serverBase()) + path

    // the owner's side
    private val _renewals = MutableStateFlow<List<RenewalRow>?>(null)
    val renewals: StateFlow<List<RenewalRow>?> = _renewals.asStateFlow()
    private val _receiptPic = MutableStateFlow<android.graphics.Bitmap?>(null)
    /** The receipt picture being looked at (owner); null = none open. */
    val receiptPic: StateFlow<android.graphics.Bitmap?> = _receiptPic.asStateFlow()

    fun loadRenewals(status: String? = null) {
        val keys = _owner.value ?: return
        scope.launch {
            _siteBusy.value = true; _siteError.value = null
            try { _renewals.value = RenewalRow.parseAll(AdminApi.call(serverBase(), keys.privateHex, "renewalList", mapOf("status" to status, "limit" to 100))) }
            catch (e: AdminError) { siteFail(e) } finally { _siteBusy.value = false }
        }
    }

    fun viewReceipt(id: Long) {
        val keys = _owner.value ?: return
        scope.launch {
            try {
                val b64 = AdminApi.call(serverBase(), keys.privateHex, "renewalReceipt", mapOf("oid" to id)).optString("receipt")
                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) _receiptPic.value = bmp else _message.value = Msg(R.string.renew_bad_picture)
            } catch (e: Exception) { if (e is AdminError) serverError(e) else _message.value = Msg(R.string.renew_bad_picture) }
        }
    }

    fun closeReceipt() { _receiptPic.value = null }

    fun decideRenewal(id: Long, approve: Boolean, reply: String, reload: String?) {
        val keys = _owner.value ?: return
        scope.launch {
            try {
                AdminApi.call(serverBase(), keys.privateHex, "renewalSet", mapOf("oid" to id, "status" to if (approve) "approved" else "rejected", "reply" to reply.trim()))
                _renewals.value = RenewalRow.parseAll(AdminApi.call(serverBase(), keys.privateHex, "renewalList", mapOf("status" to reload, "limit" to 100)))
                _message.value = Msg(if (approve) R.string.renew_approved else R.string.renew_rejected)
            } catch (e: AdminError) { serverError(e) }
        }
    }

    // ---- the newest version of this app ----
    data class VersionState(val busy: Boolean = false, val latest: com.sharkaawy.carlauncher.shared.AppRelease? = null, val status: com.sharkaawy.carlauncher.shared.VersionStatus = com.sharkaawy.carlauncher.shared.VersionStatus.UNKNOWN, val failed: Boolean = false)
    private val _version = MutableStateFlow(VersionState())
    /** What the last check found out about this app's newest version. */
    val version: StateFlow<VersionState> = _version.asStateFlow()

    /** Asks the licence server for the newest version of this app . */
    fun checkLatest() {
        if (_version.value.busy) return
        _version.update { it.copy(busy = true, failed = false) }
        scope.launch {
            val key = if (BuildConfig.OWNER_TOOLS) "owner" else "link"
            var latest: com.sharkaawy.carlauncher.shared.AppRelease? = null
            var reached = false
            try { latest = com.sharkaawy.carlauncher.shared.LatestVersions.fetch()[key]; reached = true } catch (_: Exception) { }
            val status = com.sharkaawy.carlauncher.shared.LatestVersions.compare(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, latest)
            _version.value = VersionState(false, latest, status, failed = !reached)
        }
    }

    // ---- what the user sent from the unit's screen: taken by itself, like a file sent from the phone ----
    private val pulling = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var inboxStarted = false

    /** While the app runs and a unit is paired, looks every few seconds for files sent from the unit's screen and saves them. */
    fun startInbox() {
        if (inboxStarted) return
        inboxStarted = true
        scope.launch {
            while (true) {
                delay(4000)
                val u = _unit.value ?: continue
                val waiting = try { UnitClient.outbox(u.host, u.port, u.token) } catch (e: Exception) { continue }
                for (item in waiting) if (pulling.add(item.id)) launch { takeFromUnit(u, item) }
            }
        }
    }

    private fun takeFromUnit(u: SavedUnit, item: UnitItem) {
        val id = nextId++
        track(Active(id, item.name, false, 0, item.size))
        try {
            val bytes = saveToDownloads(item.name) { out ->
                UnitClient.download(u.host, u.port, u.token, item.id, out, onProgress = { done, total -> track(Active(id, item.name, false, done, if (total >= 0) total else item.size)) })
            }
            record(TransferEntry(System.currentTimeMillis(), Direction.RECEIVED, item.name, bytes, u.name, true))
            _message.value = Msg(R.string.msg_from_screen, listOf(item.name))
            try { UnitClient.delivered(u.host, u.port, u.token, item.id) } catch (_: Exception) { }
        } catch (e: Exception) {
            record(TransferEntry(System.currentTimeMillis(), Direction.RECEIVED, item.name, 0, u.name, false, (e as? UnitException)?.code ?: (e.message ?: "error")))
        } finally { untrack(id); pulling.remove(item.id) }
    }

    /** Writes into Download/CarLauncher (media store on Android 10+, the app's own folder before that). Returns the bytes written. */
    private fun saveToDownloads(name: String, write: (java.io.OutputStream) -> Long): Long {
        val safe = name.substringAfterLast('/').ifEmpty { "file" }
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safe)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/CarLauncher")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = app.contentResolver
            val target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("cannot create file")
            try {
                val n = resolver.openOutputStream(target)?.use { write(it) } ?: throw IOException("cannot write")
                resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                return n
            } catch (e: Exception) { runCatching { resolver.delete(target, null, null) }; throw e }
        }
        val dir = File(app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "CarLauncher").apply { mkdirs() }
        val file = File(dir, safe)
        return try { file.outputStream().use { write(it) } } catch (e: Exception) { file.delete(); throw e }
    }
}

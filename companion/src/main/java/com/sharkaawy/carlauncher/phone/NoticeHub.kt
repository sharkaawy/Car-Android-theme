package com.sharkaawy.carlauncher.phone

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sharkaawy.carlauncher.shared.AdminError
import com.sharkaawy.carlauncher.shared.InstallList
import com.sharkaawy.carlauncher.shared.NoticeApi
import com.sharkaawy.carlauncher.shared.NoticeRead
import com.sharkaawy.carlauncher.shared.NoticeRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Notices from the owner. The customer app says hello to the server when it starts (with its push token, and joins the "all" topic),
 * so the owner's app can list who has it and send a notice to everyone or to one of them.
 */
internal object NoticeHub {
    private lateinit var app: Application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val CHANNEL = "notices"

    fun init(a: Application) {
        app = a
        if (!BuildConfig.OWNER_TOOLS) { hello(); loadMine() }
    }

    // ---- the customer app ----

    /** Tells the server this app is here: the push token (when Firebase is set up), the account name, the paired screen, the version. */
    fun hello(push: String? = null) {
        if (BuildConfig.OWNER_TOOLS || !::app.isInitialized) return
        scope.launch {
            val token = push ?: pushToken()
            // the paired screen is known a moment after start, when the app has reached it; not waiting long for it
            val dev = withTimeoutOrNull(20_000) { Hub.device.first { it != null } }
            runCatching {
                NoticeApi.hello(Hub.serverBase(), ChatHub.fingerprint(app), token.orEmpty(), Hub.account.value.user.orEmpty(), dev?.deviceId.orEmpty(), BuildConfig.VERSION_NAME)
            }.onSuccess { Hub.applyInstall(it) }
        }
    }

    /** This phone's Firebase token (and a place in the "all" topic), or null when the app was built without Firebase. */
    private suspend fun pushToken(): String? = try {
        if (com.google.firebase.FirebaseApp.getApps(app).isEmpty()) null else {
            val m = com.google.firebase.messaging.FirebaseMessaging.getInstance()
            m.subscribeToTopic("all")
            kotlinx.coroutines.suspendCancellableCoroutine { k ->
                m.token.addOnSuccessListener { k.resumeWith(Result.success(it)) }.addOnFailureListener { k.resumeWith(Result.success(null)) }
            }
        }
    } catch (_: Exception) { null }

    data class Inbox(val rows: List<NoticeRow>? = null, val busy: Boolean = false, val offline: Boolean = false)
    private val _inbox = MutableStateFlow(Inbox())
    val inbox: StateFlow<Inbox> = _inbox.asStateFlow()
    private val _unseen = MutableStateFlow(0)
    /** Notices not opened yet: the badge on the menu. */
    val unseen: StateFlow<Int> = _unseen.asStateFlow()
    private fun seenId() = app.getSharedPreferences("notices", 0).getLong("seen", 0L)

    /** Fetches this app's notices from the server. */
    fun loadMine() {
        if (BuildConfig.OWNER_TOOLS || !::app.isInitialized) return
        _inbox.update { it.copy(busy = true) }
        scope.launch {
            try {
                val rows = NoticeApi.mine(Hub.serverBase(), ChatHub.fingerprint(app))
                _inbox.value = Inbox(rows)
                _unseen.value = NoticeApi.unseen(rows, seenId())
            } catch (_: AdminError) { _inbox.update { it.copy(busy = false, offline = true) } }
        }
    }

    /** The notices page is open: everything in it counts as read. */
    fun markSeen() {
        val top = _inbox.value.rows?.maxOfOrNull { it.id } ?: return
        if (top > seenId()) app.getSharedPreferences("notices", 0).edit().putLong("seen", top).apply()
        _unseen.value = 0
    }

    /**
     * The notices page showed these: the server is told they are read, so they are gone the next time (the page keeps them while it is open).
     * A server without this (an older one) answers 404 and nothing changes.
     */
    fun markRead(ids: List<Long>) {
        if (BuildConfig.OWNER_TOOLS || !::app.isInitialized || ids.isEmpty()) return
        scope.launch {
            runCatching { NoticeApi.read(Hub.serverBase(), ChatHub.fingerprint(app), ids) }
                .onSuccess { _inbox.update { s -> s.copy(rows = s.rows?.filterNot { it.id in ids }) } }
        }
    }

    const val EXTRA_OPEN = "open_notices"

    /** A notice came: shown as a notification (each its own, so several stay). */
    fun show(c: Context, title: String, body: String) {
        runCatching {
            val nm = NotificationManagerCompat.from(c)
            if (!nm.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= 26) {
                (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.notice_channel), NotificationManager.IMPORTANCE_HIGH))
            }
            val open = PendingIntent.getActivity(c, 19, Intent(c, MainActivity::class.java).putExtra(EXTRA_OPEN, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title.ifBlank { c.getString(R.string.app_name) })
                .setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true).setContentIntent(open).build()
            loadMine()
            try { nm.notify((System.currentTimeMillis() and 0xFFFFFFF).toInt(), n) } catch (_: SecurityException) { }
        }
    }

    // ---- the owner app ----

    data class State(val installs: InstallList? = null, val sent: List<NoticeRow> = emptyList(), val busy: Boolean = false, val sending: Boolean = false, val error: String? = null, val done: Boolean = false)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private fun fail(e: AdminError) = when (e.message) {
        "push off" -> "push off"; "no push", "gone" -> "no push"; else -> if (e.http == 0) "offline" else e.message ?: "?"
    }

    fun load(q: String = "") {
        val k = Hub.owner.value ?: return
        _state.update { it.copy(busy = true) }
        scope.launch {
            try {
                val i = NoticeApi.installs(Hub.serverBase(), k.privateHex, q.trim())
                val n = NoticeApi.notices(Hub.serverBase(), k.privateHex)
                _state.update { it.copy(installs = i, sent = n, busy = false, error = null) }
            } catch (e: AdminError) { _state.update { it.copy(busy = false, error = fail(e), installs = it.installs ?: InstallList(emptyList(), 0, 0)) } }
        }
    }

    /** [to] = "all" or one install's fingerprint. */
    fun send(title: String, body: String, to: String) {
        val k = Hub.owner.value ?: return
        _state.update { it.copy(sending = true, done = false, error = null) }
        scope.launch {
            try {
                NoticeApi.send(Hub.serverBase(), k.privateHex, title.trim(), body.trim(), to)
                _state.update { it.copy(sending = false, done = true) }
                load()
            } catch (e: AdminError) { _state.update { it.copy(sending = false, error = fail(e)) } }
        }
    }

    fun clearDone() = _state.update { it.copy(done = false) }

    /** Who read one sent notice (null when the server could not be reached). */
    suspend fun readers(id: Long): List<NoticeRead>? {
        val k = Hub.owner.value ?: return null
        return kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { NoticeApi.readers(Hub.serverBase(), k.privateHex, id) }.getOrNull() }
    }

    /** The notice again to whoever has not read it: how many it went to, or null on a failure (the error is in the state). */
    suspend fun resend(id: Long): Int? {
        val k = Hub.owner.value ?: return null
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            try { NoticeApi.resend(Hub.serverBase(), k.privateHex, id) } catch (e: AdminError) { _state.update { it.copy(error = fail(e)) }; null }
        }
    }

    /** Deletes one sent notice; it leaves the list at once. */
    fun delete(id: Long) {
        val k = Hub.owner.value ?: return
        scope.launch {
            try {
                NoticeApi.delete(Hub.serverBase(), k.privateHex, id)
                _state.update { s -> s.copy(sent = s.sent.filterNot { it.id == id }, error = null) }
            } catch (e: AdminError) { _state.update { it.copy(error = fail(e)) } }
        }
    }

    /** Closes (1) or opens (2) one customer app, or gives it back to the licence (0); the list shows the new state. */
    fun setLock(fp: String, lock: Int, q: String = "") {
        val k = Hub.owner.value ?: return
        _state.update { it.copy(busy = true, error = null) }
        scope.launch {
            try {
                NoticeApi.setLock(Hub.serverBase(), k.privateHex, fp, lock)
                load(q)
            } catch (e: AdminError) { _state.update { it.copy(busy = false, error = fail(e)) } }
        }
    }
}

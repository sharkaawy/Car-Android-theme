package com.sharkaawy.carlauncher.phone

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sharkaawy.carlauncher.shared.AdminError
import com.sharkaawy.carlauncher.shared.ChatApi
import com.sharkaawy.carlauncher.shared.ChatFiles
import com.sharkaawy.carlauncher.shared.ChatList
import com.sharkaawy.carlauncher.shared.ChatMsg
import com.sharkaawy.carlauncher.shared.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The chat with the owner. The customer's app (Link) has one chat, found again by the phone's fingerprint after a reinstall;
 * the owner's app lists every chat and answers. Both ask the server for news every few seconds while the page is open,
 * and every 15 minutes in the background (a notification when something new came).
 */
internal object ChatHub {
    private lateinit var app: Application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val prefs get() = app.getSharedPreferences("chat", 0)
    private val owner get() = BuildConfig.OWNER_TOOLS

    /** The customer's chat: the messages, whether it is blocked, and what is going on. [error] = why the last call failed (stays until one works). */
    /** [off]: the owner turned messages off for every customer ([note]: why). */
    data class Mine(val messages: List<ChatMsg> = emptyList(), val status: String = "open", val loaded: Boolean = false, val sending: Boolean = false, val error: String? = null, val off: Boolean = false, val note: String = "")
    private val _mine = MutableStateFlow(Mine())
    val mine: StateFlow<Mine> = _mine.asStateFlow()

    /** The owner's chat list (null until loaded) and the chat open now. */
    private val _list = MutableStateFlow<ChatList?>(null)
    val list: StateFlow<ChatList?> = _list.asStateFlow()
    data class Thread(val id: Long, val messages: List<ChatMsg> = emptyList(), val loaded: Boolean = false, val sending: Boolean = false, val error: String? = null)
    private val _thread = MutableStateFlow<Thread?>(null)
    val thread: StateFlow<Thread?> = _thread.asStateFlow()

    /** Messages not read yet: from the owner (customer app), or from customers (owner app). For the menu badge. */
    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread.asStateFlow()

    fun init(a: Application) {
        app = a
        _unread.value = prefs.getInt("unread", 0)
        if (active()) ChatAlarm.schedule(a)
    }

    /** True when there is something to check in the background: a chat was opened on this phone, or the owner key is here. */
    fun active(): Boolean = if (owner) Hub.owner.value != null else prefs.getString("token", null) != null

    /** True while a chat page is on screen: a push then only refreshes it, with no notification. */
    @Volatile var onScreen = false

    // ---- push (Firebase): only when the app was built with google-services.json; otherwise these do nothing ----

    /** Asks Firebase for this phone's push token and gives it to the server. */
    fun registerPush() {
        try {
            if (com.google.firebase.FirebaseApp.getApps(app).isEmpty()) return
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnSuccessListener { t -> if (!t.isNullOrBlank()) sendPushToken(t) }
        } catch (_: Exception) { }
    }

    /** Hands [push] to the server: for the owner key's phone, or for this customer's chat (once it has been opened). */
    fun sendPushToken(push: String) {
        if (!::app.isInitialized) return
        scope.launch {
            try {
                if (owner) Hub.owner.value?.let { ChatApi.ownerPush(Hub.serverBase(), it.privateHex, push) }
                else prefs.getString("token", null)?.let { ChatApi.push(Hub.serverBase(), fingerprint(app), it, push) }
            } catch (_: AdminError) { }
        }
    }

    /** A push came: the open page refreshes at once; otherwise a notification (with who wrote, on the owner's phone). */
    fun onPush(c: Context, data: Map<String, String>) {
        val body = data["body"].orEmpty()
        // the 15-minute check must not announce the same message again
        val p = c.getSharedPreferences("chat", 0)
        if (owner) data["at"]?.toLongOrNull()?.let { if (it > p.getLong("notifiedAt", 0)) p.edit().putLong("notifiedAt", it).apply() }
        else data["id"]?.toLongOrNull()?.let { if (it > p.getLong("notified", 0)) p.edit().putLong("notified", it).apply() }
        if (onScreen) { if (owner) { pollThread(); loadList() } else pollMine(); return }
        if (::app.isInitialized) setUnread(_unread.value + 1)
        val who = data["who"].orEmpty()
        ChatAlarm.notify(c, if (owner && who.isNotBlank()) "$who: $body" else body)
        if (owner) loadList()
    }

    /** What a message says in a notification or the list: its text, or "picture" / the file's name. */
    fun preview(c: Context, body: String): String {
        if (!ChatFiles.isFile(body)) return body
        val f = ChatFiles.parse(body)
        return if (f?.isImage == true || (f == null && ChatFiles.looksLikeImage(body))) "📷 " + c.getString(R.string.chat_file_picture) else "📎 " + (f?.name ?: c.getString(R.string.chat_file_file))
    }

    private fun setUnread(n: Int) { _unread.value = n; prefs.edit().putInt("unread", n).apply() }

    // ---- the customer ----

    /** This phone's fingerprint: from ANDROID_ID (the same after a reinstall); a random one kept in the settings on the rare phone without one. */
    fun fingerprint(c: Context): String {
        @Suppress("HardwareIds")
        ChatApi.fingerprint(Settings.Secure.getString(c.contentResolver, Settings.Secure.ANDROID_ID))?.let { return it }
        val p = c.getSharedPreferences("chat", 0)
        return p.getString("fp", null) ?: com.sharkaawy.carlauncher.shared.License.hex(ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }).also { p.edit().putString("fp", it).apply() }
    }

    /** What the owner sees about this customer: the app and version, and how the paired screen's licence stands. */
    private fun info(d: DeviceStatus?): String {
        val lic = when {
            d == null -> "no screen"
            d.status == DeviceStatus.LICENSED && d.expiresMs > 0 -> "licensed to " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(d.expiresMs))
            else -> d.status + (if (d.graceReason.isNotBlank()) " (" + d.graceReason + ")" else "")
        }
        return "Link ${BuildConfig.VERSION_NAME} · $lic"
    }

    private fun name(): String = Hub.account.value.user.orEmpty()

    private fun failed(e: AdminError): String = if (e.http == 0) "offline" else e.message ?: "?"

    /** Opens the chat (or finds it again): the whole history comes back. Called when the page opens. */
    fun openMine() {
        scope.launch {
            lock.withLock {
                try {
                    val d = Hub.device.value
                    val (s, msgs) = ChatApi.open(Hub.serverBase(), fingerprint(app), name(), d?.deviceId.orEmpty(), info(d), app.getSharedPreferences("account", 0).getString("token", null))
                    prefs.edit().putString("token", s.token).putInt("rev", s.rev).putLong("seen", ChatApi.lastId(msgs)).putLong("notified", ChatApi.lastId(msgs)).apply()
                    _mine.value = Mine(msgs, s.status, loaded = true, off = s.off, note = s.note)
                    setUnread(0)
                    ChatAlarm.schedule(app)
                    registerPush()
                } catch (e: AdminError) { _mine.update { it.copy(loaded = true, error = failed(e)) } }
            }
        }
    }

    /** News while the page is open (every few seconds). */
    fun pollMine() {
        val token = prefs.getString("token", null) ?: return openMine()
        scope.launch {
            lock.withLock {
                try {
                    val cur = _mine.value.messages
                    val p = ChatApi.poll(Hub.serverBase(), fingerprint(app), token, ChatApi.lastId(cur), prefs.getInt("rev", 0))
                    val msgs = ChatApi.apply(cur, p)
                    prefs.edit().putInt("rev", p.rev).putLong("seen", ChatApi.lastId(msgs)).putLong("notified", ChatApi.lastId(msgs)).apply()
                    _mine.update { it.copy(messages = msgs, status = p.status, error = null, off = p.off, note = p.note) }
                    setUnread(0)
                } catch (e: AdminError) {
                    if (e.http == 401) { prefs.edit().remove("token").apply() } else _mine.update { it.copy(error = failed(e)) }
                }
            }
            if (prefs.getString("token", null) == null) openMine()
        }
    }

    /** A message written on the contact page, sent once the chat is open. */
    @Volatile var pending: String? = null

    /** How sending from the contact page went: null = nothing sent yet. */
    sealed class Ask {
        object Sending : Ask()
        object Sent : Ask()
        /** Messages are turned off by the owner ([note]: why); other ways to reach him are shown instead. */
        data class Off(val note: String) : Ask()
        object Blocked : Ask()
        object Slow : Ask()
        object Offline : Ask()
    }
    private val _ask = MutableStateFlow<Ask?>(null)
    val ask: StateFlow<Ask?> = _ask.asStateFlow()
    fun clearAsk() { if (_ask.value !is Ask.Sending && _ask.value !is Ask.Off) _ask.value = null }

    /**
     * Sends a question or a problem from the contact page without leaving it: opens the chat first when this phone has none yet.
     * The answer comes in the chat (with a notification).
     */
    fun askFromContact(text: String) {
        val body = text.trim()
        if (body.isEmpty() || _ask.value is Ask.Sending) return
        _ask.value = Ask.Sending
        scope.launch {
            _ask.value = lock.withLock {
                try {
                    var token = prefs.getString("token", null)
                    if (token == null) {
                        val d = Hub.device.value
                        val (sess, msgs) = ChatApi.open(Hub.serverBase(), fingerprint(app), name(), d?.deviceId.orEmpty(), info(d), app.getSharedPreferences("account", 0).getString("token", null))
                        prefs.edit().putString("token", sess.token).putInt("rev", sess.rev).putLong("seen", ChatApi.lastId(msgs)).putLong("notified", ChatApi.lastId(msgs)).apply()
                        _mine.value = Mine(msgs, sess.status, loaded = true, off = sess.off, note = sess.note)
                        ChatAlarm.schedule(app); registerPush()
                        if (sess.off) return@withLock Ask.Off(sess.note)
                        token = sess.token
                    }
                    val m = try { ChatApi.send(Hub.serverBase(), fingerprint(app), token!!, body) } catch (e: AdminError) {
                        if (e.http != 401) throw e
                        // the chat was found again after a reinstall: open it once more and send
                        prefs.edit().remove("token").apply()
                        val d = Hub.device.value
                        val (sess, _) = ChatApi.open(Hub.serverBase(), fingerprint(app), name(), d?.deviceId.orEmpty(), info(d), app.getSharedPreferences("account", 0).getString("token", null))
                        prefs.edit().putString("token", sess.token).putInt("rev", sess.rev).apply()
                        if (sess.off) return@withLock Ask.Off(sess.note)
                        ChatApi.send(Hub.serverBase(), fingerprint(app), sess.token, body)
                    }
                    _mine.update { it.copy(messages = (it.messages + m).sortedBy { x -> x.id }, error = null) }
                    Ask.Sent
                } catch (e: AdminError) {
                    when (e.http) {
                        423 -> Ask.Off(_mine.value.note)
                        403 -> Ask.Blocked
                        429 -> Ask.Slow
                        else -> Ask.Offline
                    }
                }
            }
        }
    }

    fun sendMine(text: String) {
        val body = text.trim()
        val token = prefs.getString("token", null)
        if (body.isEmpty() || token == null || _mine.value.sending) return
        _mine.update { it.copy(sending = true) }
        scope.launch {
            try {
                val m = ChatApi.send(Hub.serverBase(), fingerprint(app), token, body)
                _mine.update { it.copy(messages = (it.messages + m).sortedBy { x -> x.id }, sending = false, error = null) }
                pollMine()
            } catch (e: AdminError) {
                if (e.http == 423) { _mine.update { it.copy(sending = false, off = true) }; pollMine(); return@launch }
                _mine.update { it.copy(sending = false, error = if (e.http == 403) "blocked" else if (e.http == 429) "slow" else failed(e)) }
                if (e.http == 401) { prefs.edit().remove("token").apply(); openMine() }
            }
        }
    }

    /** Sends a picked picture or file into the customer's chat. */
    fun sendFileMine(uri: android.net.Uri) {
        val token = prefs.getString("token", null)
        if (token == null || _mine.value.sending) return
        _mine.update { it.copy(sending = true, error = null) }
        scope.launch {
            try {
                val m = ChatFileStore.send(app, ChatFileStore.read(app, uri)) { n, t, k, b -> ChatFiles.sendMine(Hub.serverBase(), fingerprint(app), token, n, t, k, b) }
                _mine.update { it.copy(messages = (it.messages + m).sortedBy { x -> x.id }, sending = false, error = null) }
                pollMine()
            } catch (e: Exception) {
                _mine.update { it.copy(sending = false, error = fileFailed(e)) }
                if (e is AdminError && e.http == 401) { prefs.edit().remove("token").apply(); openMine() }
            }
        }
    }

    /** Why a file did not go: too big, the server is full, too many, or as for a message. */
    private fun fileFailed(e: Exception): String = when {
        e is ChatFileStore.TooBig || (e is AdminError && e.http == 413) -> "too big"
        e is AdminError && e.http == 507 -> "full"
        e is AdminError && e.http == 423 -> "off"
        e is AdminError && e.http == 429 -> "files limit"
        e is AdminError && e.http == 403 -> "blocked"
        e is AdminError -> failed(e)
        else -> "unreadable"
    }

    // ---- the owner ----

    private var pushAsked = false
    fun loadList() {
        val k = Hub.owner.value ?: return
        if (!pushAsked) { pushAsked = true; registerPush() }
        scope.launch {
            try {
                val l = ChatApi.list(Hub.serverBase(), k.privateHex)
                _list.value = l
                setUnread(l.unread)
            } catch (_: AdminError) { if (_list.value == null) _list.value = ChatList(emptyList(), 0) }
        }
    }

    fun openThread(id: Long) {
        _thread.value = Thread(id)
        pollThread()
    }

    fun closeThread() { _thread.value = null; loadList() }

    fun pollThread() {
        val k = Hub.owner.value ?: return
        val t = _thread.value ?: return
        scope.launch {
            lock.withLock {
                try {
                    val got = ChatApi.get(Hub.serverBase(), k.privateHex, t.id, ChatApi.lastId(t.messages))
                    _thread.update { if (it?.id != t.id) it else it.copy(messages = (it.messages + got.filter { m -> it.messages.none { o -> o.id == m.id } }).sortedBy { m -> m.id }, loaded = true, error = null) }
                } catch (e: AdminError) {
                    // merged away (410) or gone: back to the list
                    if (e.http == 410 || e.http == 404) closeThread() else _thread.update { it?.copy(loaded = true, error = failed(e)) }
                }
            }
        }
    }

    fun reply(text: String) {
        val k = Hub.owner.value ?: return
        val t = _thread.value ?: return
        val body = text.trim()
        if (body.isEmpty() || t.sending) return
        _thread.update { it?.copy(sending = true) }
        scope.launch {
            try {
                val m = ChatApi.reply(Hub.serverBase(), k.privateHex, t.id, body)
                _thread.update { if (it?.id != t.id) it else it.copy(messages = (it.messages + m).sortedBy { x -> x.id }, sending = false, error = null) }
                pollThread()
            } catch (e: AdminError) { _thread.update { it?.copy(sending = false, error = failed(e)) } }
        }
    }

    /** The owner sends a picked picture or file into the open chat. */
    fun replyFile(uri: android.net.Uri) {
        val k = Hub.owner.value ?: return
        val t = _thread.value ?: return
        if (t.sending) return
        _thread.update { it?.copy(sending = true, error = null) }
        scope.launch {
            try {
                val m = ChatFileStore.send(app, ChatFileStore.read(app, uri)) { n, ty, key, b -> ChatFiles.sendOwner(Hub.serverBase(), k.privateHex, t.id, n, ty, key, b) }
                _thread.update { if (it?.id != t.id) it else it.copy(messages = (it.messages + m).sortedBy { x -> x.id }, sending = false, error = null) }
                pollThread()
            } catch (e: Exception) { _thread.update { it?.copy(sending = false, error = fileFailed(e)) } }
        }
    }

    /** Owner actions on a chat, then the list again: merge [from] into [into], "not the same customer", or open / closed / blocked. */
    fun merge(from: Long, into: Long) = ownerAct {
        ChatApi.merge(Hub.serverBase(), it, from, into)
        // merged while reading it: carry on in the chat it went into
        if (_thread.value?.id == from) openThread(into)
    }
    /** Messages off for every customer (with [note] for them to read), or on again. */
    fun setOff(off: Boolean, note: String) = ownerAct { ChatApi.setOff(Hub.serverBase(), it, off, note) }
    fun dismissHint(id: Long) = ownerAct { ChatApi.dismissHint(Hub.serverBase(), it, id) }
    fun setStatus(id: Long, status: String) = ownerAct { ChatApi.setStatus(Hub.serverBase(), it, id, status) }

    private fun ownerAct(block: (String) -> Unit) {
        val k = Hub.owner.value ?: return
        scope.launch {
            try { block(k.privateHex) } catch (e: AdminError) { _thread.update { it?.copy(error = failed(e)) } }
            loadList()
        }
    }

    // ---- the background check (ChatAlarm), off the main thread ----

    /** Asks the server once; returns the text of a notification to show, or null when nothing is new. */
    fun checkInBackground(c: Context): String? {
        val p = c.getSharedPreferences("chat", 0)
        return try {
            if (owner) {
                val k = Hub.owner.value ?: return null
                val r = com.sharkaawy.carlauncher.shared.AdminApi.call(Hub.serverBase(), k.privateHex, "chatUnread")
                val n = r.optInt("unread"); val last = r.optLong("last")
                if (::app.isInitialized) setUnread(n)
                if (n <= 0 || last <= p.getLong("notifiedAt", 0)) return null
                p.edit().putLong("notifiedAt", last).apply()
                c.getString(R.string.chat_notif_owner, n)
            } else {
                val token = p.getString("token", null) ?: return null
                val r = ChatApi.poll(Hub.serverBase(), fingerprint(c), token, p.getLong("seen", 0), p.getInt("rev", 0), peek = true)
                val fresh = ChatApi.newFromOwner(r.messages, if (r.reset) p.getLong("seen", 0) else p.getLong("notified", 0))
                val unseen = ChatApi.newFromOwner(r.messages, p.getLong("seen", 0)).size
                if (::app.isInitialized) setUnread(unseen)
                if (fresh.isEmpty()) return null
                p.edit().putLong("notified", fresh.maxOf { it.id }).apply()
                preview(c, fresh.last().body).take(200)
            }
        } catch (_: Exception) { null }
    }
}

/** Every 15 minutes (and after a restart): one check for new chat messages, see [ChatHub.checkInBackground]. */
class ChatReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) ChatAlarm.schedule(c)
        val done = goAsync()
        Thread {
            try { ChatHub.checkInBackground(c)?.let { ChatAlarm.notify(c, it) } } finally { done.finish() }
        }.start()
    }
}

internal object ChatAlarm {
    private const val CHANNEL = "chat"
    private const val ACTION = "com.sharkaawy.carlauncher.phone.CHAT_CHECK"
    /** Shown when the app is opened from the notification: the chat page. */
    const val EXTRA_OPEN = "open_chat"

    fun schedule(c: Context) {
        runCatching {
            val pi = PendingIntent.getBroadcast(c, 17, Intent(c, ChatReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
                .setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, android.os.SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES, AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi)
        }
    }

    fun notify(c: Context, text: String) {
        runCatching {
            val nm = NotificationManagerCompat.from(c)
            if (!nm.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= 26) {
                (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.chat_notif_channel), NotificationManager.IMPORTANCE_HIGH))
            }
            val open = PendingIntent.getActivity(c, 18, Intent(c, MainActivity::class.java).putExtra(EXTRA_OPEN, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.sym_action_chat)
                .setContentTitle(c.getString(if (BuildConfig.OWNER_TOOLS) R.string.chat_title_owner else R.string.chat_notif_customer))
                .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true).setContentIntent(open).build()
            try { nm.notify(4711, n) } catch (_: SecurityException) { }
        }
    }
}

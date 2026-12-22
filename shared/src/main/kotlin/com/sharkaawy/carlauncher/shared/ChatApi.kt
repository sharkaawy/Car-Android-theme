package com.sharkaawy.carlauncher.shared

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One chat message: [fromOwner] = written by the owner (the customer's own messages are false). [id] 0 = still being sent. */
data class ChatMsg(val id: Long, val createdMs: Long, val fromOwner: Boolean, val body: String)

/** The customer's session: the token the server gave for this phone, and where the history stands. */
/** [off]: the owner turned messages off for every customer ([note] says why, may be empty). */
data class ChatSession(val token: String, val rev: Int, val status: String, val off: Boolean = false, val note: String = "")

/** What a poll brought: new messages, or (reset) the whole history again because the owner merged chats. */
data class ChatPoll(val rev: Int, val status: String, val reset: Boolean, val messages: List<ChatMsg>, val off: Boolean = false, val note: String = "")

/** A chat in the owner's list. [hint] > 0: another chat ([hintName]) looks like the same customer (same screen ID). */
data class ChatRow(
    val id: Long, val createdMs: Long, val lastMs: Long, val name: String, val device: String, val user: String, val info: String,
    val status: String, val hint: Long, val hintName: String, val unreadOwner: Int, val unreadCustomer: Int, val lastBody: String, val lastFromOwner: Boolean,
) {
    /** What to call the customer in the list: their name, else the screen ID, else the chat number. */
    val title: String get() = name.ifBlank { device.ifBlank { "#$id" } }
}

/** [filesUsed] of [filesCap] bytes: chat files waiting on the server to be downloaded. */
data class ChatList(val rows: List<ChatRow>, val unread: Int, val filesUsed: Long = 0, val filesCap: Long = 0, val off: Boolean = false, val note: String = "")

/**
 * The customer <-> owner chat on the licence server (server/src/worker.js, /api/chat/... and the owner's chat* actions).
 * A phone is known by [fingerprint]: a hash of its ANDROID_ID, which stays the same when the app is removed and installed again
 * (it changes only with a factory reset or another phone; then the owner can merge the two chats).
 */
object ChatApi {
    const val MAX_BODY = 2000
    private const val SALT = "carlauncher-chat-v1:"

    /** 64 hex characters from the phone's ANDROID_ID (the raw id never leaves the phone). Null when there is no usable id. */
    fun fingerprint(androidId: String?): String? {
        val id = androidId?.trim()?.lowercase().orEmpty()
        if (id.isEmpty() || id == "9774d56d682e549c" || id.all { it == '0' }) return null // a known broken value on old phones, and an empty one
        return License.hex(MessageDigest.getInstance("SHA-256").digest((SALT + id).toByteArray()))
    }

    fun parseMessages(a: JSONArray?): List<ChatMsg> =
        if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it).let { m -> ChatMsg(m.optLong("id"), m.optLong("created"), m.optString("sender") == "o", m.optString("body")) } }

    fun parseList(o: JSONObject): ChatList {
        val a = o.optJSONArray("chats") ?: JSONArray()
        val rows = (0 until a.length()).map {
            val c = a.getJSONObject(it)
            ChatRow(c.optLong("id"), c.optLong("created"), c.optLong("last"), c.optString("name"), c.optString("device"), c.optString("user"), c.optString("info"),
                c.optString("status", "open"), c.optLong("hint"), if (c.isNull("hintName")) "" else c.optString("hintName"), c.optInt("un_o"), c.optInt("un_c"),
                if (c.isNull("lastBody")) "" else c.optString("lastBody"), c.optString("lastFrom") == "o")
        }
        val f = o.optJSONObject("files")
        return ChatList(rows, o.optInt("unread"), f?.optLong("used") ?: 0L, f?.optLong("cap") ?: 0L, o.optBoolean("off"), o.optString("note"))
    }

    /** The history after a poll: everything again on a reset, otherwise the new messages added (once each, in order). */
    fun apply(old: List<ChatMsg>, poll: ChatPoll): List<ChatMsg> {
        if (poll.reset) return poll.messages
        val known = old.mapTo(HashSet()) { it.id }
        return (old + poll.messages.filter { it.id !in known }).sortedBy { it.id }
    }

    /** The newest message id the phone holds (what to poll after). */
    fun lastId(list: List<ChatMsg>): Long = list.maxOfOrNull { it.id } ?: 0L

    /** Owner messages newer than [seenId]: what a background check notifies about. */
    fun newFromOwner(list: List<ChatMsg>, seenId: Long): List<ChatMsg> = list.filter { it.fromOwner && it.id > seenId }

    private fun post(base: String, path: String, body: JSONObject): JSONObject {
        val c = try { URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection } catch (e: Exception) { throw AdminError(0, e.message ?: "bad address") }
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val o = runCatching { JSONObject(text) }.getOrNull()
            if (code != 200 || o == null) throw AdminError(code, o?.optString("error")?.ifEmpty { null } ?: "HTTP $code")
            return o
        } catch (e: AdminError) { throw e
        } catch (e: Exception) { throw AdminError(0, e.message ?: e.javaClass.simpleName)
        } finally { c.disconnect() }
    }

    // ---- the customer's side ----

    /** Opens (or finds again) this phone's chat. [info] = app version and licence state, shown to the owner. [account] = a signed-in account token, if any. */
    fun open(base: String, fp: String, name: String, device: String, info: String, account: String?): Pair<ChatSession, List<ChatMsg>> {
        val o = post(base, "/api/chat/open", JSONObject().put("fp", fp).put("name", name).put("device", device).put("info", info).apply { if (!account.isNullOrBlank()) put("account", account) })
        return ChatSession(o.getString("token"), o.optInt("rev"), o.optString("status", "open"), o.optBoolean("off"), o.optString("note")) to parseMessages(o.optJSONArray("messages"))
    }

    fun send(base: String, fp: String, token: String, body: String): ChatMsg {
        val o = post(base, "/api/chat/send", JSONObject().put("fp", fp).put("token", token).put("body", body.take(MAX_BODY)))
        return ChatMsg(o.optLong("id"), o.optLong("created"), false, body.trim().take(MAX_BODY))
    }

    /** New messages after [after]. [peek] = a background check: the messages stay unread for the owner's "seen" mark. */
    fun poll(base: String, fp: String, token: String, after: Long, rev: Int, peek: Boolean = false): ChatPoll {
        val o = post(base, "/api/chat/poll", JSONObject().put("fp", fp).put("token", token).put("after", after).put("rev", rev).put("peek", peek))
        return ChatPoll(o.optInt("rev"), o.optString("status", "open"), o.optBoolean("reset"), parseMessages(o.optJSONArray("messages")), o.optBoolean("off"), o.optString("note"))
    }

    /** Gives the server this phone's Firebase push token, so a reply is announced at once. */
    fun push(base: String, fp: String, token: String, push: String) { post(base, "/api/chat/push", JSONObject().put("fp", fp).put("token", token).put("push", push)) }

    // ---- the owner's side (signed with the owner key, see AdminApi) ----

    /** The owner's phone gives its Firebase push token (the server keeps the newest 5 phones). */
    fun ownerPush(base: String, key: String, push: String) { AdminApi.call(base, key, "chatPush", mapOf("push" to push)) }

    fun list(base: String, key: String): ChatList = parseList(AdminApi.call(base, key, "chatList"))
    fun unread(base: String, key: String): Int = AdminApi.call(base, key, "chatUnread").optInt("unread")
    /** The chat's messages after [after] (0 = all); reading them clears the owner's unread count. */
    fun get(base: String, key: String, id: Long, after: Long = 0): List<ChatMsg> = parseMessages(AdminApi.call(base, key, "chatGet", mapOf("cid" to id, "after" to after)).optJSONArray("messages"))
    fun reply(base: String, key: String, id: Long, body: String): ChatMsg {
        val o = AdminApi.call(base, key, "chatReply", mapOf("cid" to id, "body" to body.take(MAX_BODY)))
        return ChatMsg(o.optLong("id"), o.optLong("created"), true, body.trim().take(MAX_BODY))
    }
    /** Moves chat [from] (and its phones) into [into]. */
    fun merge(base: String, key: String, from: Long, into: Long) { AdminApi.call(base, key, "chatMerge", mapOf("from" to from, "into" to into)) }
    /** "Not the same customer": the hint goes and does not come back. */
    fun dismissHint(base: String, key: String, id: Long) { AdminApi.call(base, key, "chatHintClear", mapOf("cid" to id)) }
    /** Messages off (customers cannot write; they read [note]) or on again, for every customer. */
    fun setOff(base: String, key: String, off: Boolean, note: String) { AdminApi.call(base, key, "chatSwitch", mapOf("off" to off, "note" to note.trim().take(300))) }
    /** open | closed | blocked */
    fun setStatus(base: String, key: String, id: Long, status: String) { AdminApi.call(base, key, "chatStatus", mapOf("cid" to id, "status" to status)) }
}

/** A customer app the server knows (it said hello): who, which screen, which version, and whether a notice can reach it. */
data class InstallRow(val fp: String, val createdMs: Long, val lastMs: Long, val name: String, val device: String, val ver: String, val push: Boolean, val chatName: String, val lock: Int = 0) {
    /** What to call it in the owner's list: the account or chat name, else the screen ID, else a short piece of the fingerprint. */
    val title: String get() = name.ifBlank { chatName.ifBlank { device.ifBlank { "#" + fp.take(6) } } }
}

/** What the server answers a customer app's hello: when it first saw this phone, the owner's choice for it (see LicenceGate) and its clock. */
data class InstallInfo(val createdMs: Long, val lock: Int, val serverNowMs: Long)

data class InstallList(val rows: List<InstallRow>, val total: Int, val reachable: Int)

/** A notice the owner sent: [target] "all" or one install (then [name] / [device] say whose). */
/** [reads] = how many customer apps read it (-1 when the server does not know yet); [recipients] = how many it was for. */
data class NoticeRow(val id: Long, val createdMs: Long, val title: String, val body: String, val target: String, val name: String, val device: String, val reads: Int = -1, val recipients: Int = 0)

/** One customer app that read a notice, and when. */
data class NoticeRead(val fp: String, val atMs: Long, val name: String, val device: String, val chatName: String) {
    val title: String get() = chatName.ifBlank { name.ifBlank { device.ifBlank { "#" + fp.take(6) } } }
}

/** [ratePct] is -1 when the server does not count reads (or no one could read yet). */
data class NoticeStats(val sent: Int, val ratePct: Int, val unread: Int)

/** Notices from the owner to the customer apps (pushed through Firebase). */
object NoticeApi {
    fun parseInstalls(o: JSONObject): InstallList {
        val a = o.optJSONArray("installs") ?: JSONArray()
        return InstallList((0 until a.length()).map { a.getJSONObject(it).let { r ->
            InstallRow(r.optString("fp"), r.optLong("created"), r.optLong("last"), r.optString("name"), r.optString("device"), r.optString("ver"), r.optBoolean("push"), r.optString("chatName"), r.optInt("lock", 0))
        } }, o.optInt("total"), o.optInt("reachable"))
    }

    fun parseNotices(o: JSONObject): List<NoticeRow> {
        val a = o.optJSONArray("notices") ?: JSONArray()
        return (0 until a.length()).map { a.getJSONObject(it).let { r -> NoticeRow(r.optLong("id"), r.optLong("created"), r.optString("title"), r.optString("body"), r.optString("target"), r.optString("name"), r.optString("device"), r.optInt("reads", -1), r.optInt("recipients", 0)) } }
    }

    fun parseReads(o: JSONObject): List<NoticeRead> {
        val a = o.optJSONArray("reads") ?: JSONArray()
        return (0 until a.length()).map { a.getJSONObject(it).let { r -> NoticeRead(r.optString("fp"), r.optLong("at"), r.optString("name"), r.optString("device"), r.optString("chatName")) } }
    }

    /** The customer app says it is there (at start, and when its push token changes). */
    fun hello(base: String, fp: String, push: String, name: String, device: String, ver: String): InstallInfo {
        val c = URL(base.trimEnd('/') + "/api/install").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("fp", fp).put("push", push).put("name", name).put("device", device).put("ver", ver).toString().toByteArray()) }
            if (c.responseCode != 200) throw AdminError(c.responseCode, "HTTP ${c.responseCode}")
            return parseHello(JSONObject(c.inputStream.bufferedReader().readText()))
        } finally { c.disconnect() }
    }

    fun parseHello(o: JSONObject) = InstallInfo(o.optLong("created", 0L), o.optInt("lock", 0), o.optLong("now", 0L))

    /** The customer app's own notices (sent to everyone since it first said hello, and to it alone), newest first. */
    fun mine(base: String, fp: String): List<NoticeRow> {
        val c = URL(base.trimEnd('/') + "/api/notices").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("fp", fp).toString().toByteArray()) }
            if (c.responseCode != 200) throw AdminError(c.responseCode, "HTTP ${c.responseCode}")
            return parseNotices(JSONObject(c.inputStream.bufferedReader().readText()))
        } catch (e: java.io.IOException) { throw AdminError(0, e.message ?: "offline") } finally { c.disconnect() }
    }

    /** The customer app showed these notices: they are read, and the server will not list them for it again. */
    fun read(base: String, fp: String, ids: List<Long>) {
        val c = URL(base.trimEnd('/') + "/api/notices/read").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("fp", fp).put("ids", JSONArray(ids)).toString().toByteArray()) }
            if (c.responseCode != 200) throw AdminError(c.responseCode, "HTTP ${c.responseCode}")
        } catch (e: java.io.IOException) { throw AdminError(0, e.message ?: "offline") } finally { c.disconnect() }
    }

    /** How many of [rows] are newer than the last one seen. */
    fun unseen(rows: List<NoticeRow>, seenId: Long): Int = rows.count { it.id > seenId }

    fun installs(base: String, key: String, q: String = ""): InstallList = parseInstalls(AdminApi.call(base, key, "installList", mapOf("q" to q)))
    /** The owner's choice for one customer app: 0 = by the licence, 1 = closed, 2 = opened. */
    fun setLock(base: String, key: String, fp: String, lock: Int) { AdminApi.call(base, key, "installLock", mapOf("fp" to fp, "lock" to lock)) }
    fun notices(base: String, key: String): List<NoticeRow> = parseNotices(AdminApi.call(base, key, "noticeList"))
    fun readers(base: String, key: String, id: Long): List<NoticeRead> = parseReads(AdminApi.call(base, key, "noticeReads", mapOf("id" to id)))
    /** The notice again, as a push, to its recipients that have not read it: how many it went to. */
    fun resend(base: String, key: String, id: Long): Int = AdminApi.call(base, key, "noticeResend", mapOf("id" to id)).optInt("sent", 0)
    /** Gone for the owner and from every customer list. */
    fun delete(base: String, key: String, id: Long) { AdminApi.call(base, key, "noticeDelete", mapOf("id" to id)) }
    /** The owner's page: how many were sent, the share of recipients that read them, and how many no one read. */
    fun stats(rows: List<NoticeRow>): NoticeStats {
        val known = rows.filter { it.reads >= 0 }
        val reach = known.sumOf { maxOf(it.recipients, it.reads) }
        return NoticeStats(rows.size, if (known.isEmpty() || reach == 0) -1 else known.sumOf { it.reads } * 100 / reach, known.count { it.reads == 0 })
    }
    /** [to] = "all" or one install's fingerprint. */
    fun send(base: String, key: String, title: String, body: String, to: String) { AdminApi.call(base, key, "notify", mapOf("title" to title, "body" to body, "to" to to)) }
}

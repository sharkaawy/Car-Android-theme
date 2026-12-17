package com.sharkaawy.carlauncher.shared

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One chat message: [fromOwner] = written by the owner (the customer's own messages are false). [id] 0 = still being sent. */
data class ChatMsg(val id: Long, val createdMs: Long, val fromOwner: Boolean, val body: String)

/** The customer's session: the token the server gave for this phone, and where the history stands. */
data class ChatSession(val token: String, val rev: Int, val status: String)

/** What a poll brought: new messages, or (reset) the whole history again because the owner merged chats. */
data class ChatPoll(val rev: Int, val status: String, val reset: Boolean, val messages: List<ChatMsg>)

/** A chat in the owner's list. [hint] > 0: another chat ([hintName]) looks like the same customer (same screen ID). */
data class ChatRow(
    val id: Long, val createdMs: Long, val lastMs: Long, val name: String, val device: String, val user: String, val info: String,
    val status: String, val hint: Long, val hintName: String, val unreadOwner: Int, val unreadCustomer: Int, val lastBody: String, val lastFromOwner: Boolean,
) {
    /** What to call the customer in the list: their name, else the screen ID, else the chat number. */
    val title: String get() = name.ifBlank { device.ifBlank { "#$id" } }
}

data class ChatList(val rows: List<ChatRow>, val unread: Int)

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
        return ChatList(rows, o.optInt("unread"))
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
        return ChatSession(o.getString("token"), o.optInt("rev"), o.optString("status", "open")) to parseMessages(o.optJSONArray("messages"))
    }

    fun send(base: String, fp: String, token: String, body: String): ChatMsg {
        val o = post(base, "/api/chat/send", JSONObject().put("fp", fp).put("token", token).put("body", body.take(MAX_BODY)))
        return ChatMsg(o.optLong("id"), o.optLong("created"), false, body.trim().take(MAX_BODY))
    }

    /** New messages after [after]. [peek] = a background check: the messages stay unread for the owner's "seen" mark. */
    fun poll(base: String, fp: String, token: String, after: Long, rev: Int, peek: Boolean = false): ChatPoll {
        val o = post(base, "/api/chat/poll", JSONObject().put("fp", fp).put("token", token).put("after", after).put("rev", rev).put("peek", peek))
        return ChatPoll(o.optInt("rev"), o.optString("status", "open"), o.optBoolean("reset"), parseMessages(o.optJSONArray("messages")))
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
    /** open | closed | blocked */
    fun setStatus(base: String, key: String, id: Long, status: String) { AdminApi.call(base, key, "chatStatus", mapOf("cid" to id, "status" to status)) }
}

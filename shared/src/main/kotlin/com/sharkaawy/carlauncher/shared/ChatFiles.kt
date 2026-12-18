package com.sharkaawy.carlauncher.shared

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A picture or a file in the chat. The message body is [MARK] followed by this JSON: m = type, n = name, s = size (encrypted),
 * f = the file's id on the server, k = the key (64 hex), x = when the server forgets it.
 */
data class ChatFile(val mime: String, val name: String, val size: Long, val id: String, val key: String, val expiresMs: Long) {
    val isImage: Boolean get() = mime.startsWith("image/")
}

/**
 * Pictures and files pass through the server only until the other side has them (server: /api/chat/file, /api/chat/got).
 * The phone encrypts them first with a fresh AES-GCM key that travels inside the chat message, and both phones keep their own copy.
 */
object ChatFiles {
    const val MARK = '\u0001'
    /** The largest file before encryption (the server takes 5 MB + a little). */
    const val MAX_BYTES = 5 * 1024 * 1024
    /** Pictures up to this size download by themselves; bigger ones and other files wait for a tap. */
    const val AUTO_BYTES = 1024 * 1024
    private val ID_RE = Regex("^[0-9a-f]{32}$")
    private val KEY_RE = Regex("^[0-9a-f]{64}$")

    /** The file a message carries, or null for a text message (or a damaged one). */
    fun parse(body: String): ChatFile? {
        if (body.isEmpty() || body[0] != MARK) return null
        val o = runCatching { JSONObject(body.substring(1)) }.getOrNull() ?: return null
        val f = ChatFile(o.optString("m"), o.optString("n").ifBlank { "file" }, o.optLong("s"), o.optString("f"), o.optString("k"), o.optLong("x"))
        return if (ID_RE.matches(f.id) && KEY_RE.matches(f.key)) f else null
    }

    fun isFile(body: String): Boolean = body.isNotEmpty() && body[0] == MARK

    /** True when the type says picture, even from a cut-off message (the owner's list keeps the start of the last message). */
    fun looksLikeImage(body: String): Boolean = isFile(body) && body.contains("\"m\":\"image/")

    fun newKey(): String = License.hex(ByteArray(32).also { SecureRandom().nextBytes(it) })

    /** 12 random bytes, then the AES-GCM output (with its 16-byte tag). */
    fun encrypt(keyHex: String, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(requireNotNull(License.unhex(keyHex)) { "bad key" }, "AES"), GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }

    /** Throws when the bytes were changed or the key is wrong. */
    fun decrypt(keyHex: String, data: ByteArray): ByteArray {
        require(data.size > 28) { "too short" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(requireNotNull(License.unhex(keyHex)) { "bad key" }, "AES"), GCMParameterSpec(128, data, 0, 12))
        return c.doFinal(data, 12, data.size - 12)
    }

    /** JSON with every character outside ASCII written as \\uXXXX, so it can travel in an HTTP header (an Arabic file name). */
    fun asciiJson(o: JSONObject): String = buildString {
        for (ch in o.toString()) if (ch.code < 0x20 || ch.code > 0x7e) append("\\u%04x".format(ch.code)) else append(ch)
    }

    /** The name a file gets: no folders, no odd characters, not too long. */
    fun safeName(name: String): String =
        name.substringAfterLast('/').replace(Regex("[\\u0000-\\u001f\\\\:*?\"<>|]"), "_").trim().take(120).ifBlank { "file" }

    // ---- the server ----

    private fun upload(base: String, headers: Map<String, String>, name: String, mime: String, key: String, encrypted: ByteArray): ChatMsg {
        val c = try { URL(base.trimEnd('/') + "/api/chat/file").openConnection() as HttpURLConnection } catch (e: Exception) { throw AdminError(0, e.message ?: "bad address") }
        try {
            c.connectTimeout = 15_000; c.readTimeout = 60_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setFixedLengthStreamingMode(encrypted.size)
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.setRequestProperty("x-meta", asciiJson(JSONObject().put("n", safeName(name)).put("m", mime.lowercase()).put("k", key)))
            for ((k, v) in headers) c.setRequestProperty(k, v)
            c.outputStream.use { it.write(encrypted) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val o = runCatching { JSONObject(text) }.getOrNull()
            if (code != 200 || o == null) throw AdminError(code, o?.optString("error")?.ifEmpty { null } ?: "HTTP $code")
            return ChatMsg(o.optLong("id"), o.optLong("created"), headers.containsKey("x-ticket"), o.optString("body"))
        } catch (e: AdminError) { throw e
        } catch (e: Exception) { throw AdminError(0, e.message ?: e.javaClass.simpleName)
        } finally { c.disconnect() }
    }

    /** The customer sends a file into their chat (signed in as for the other chat calls). */
    fun sendMine(base: String, fp: String, token: String, name: String, mime: String, key: String, encrypted: ByteArray): ChatMsg =
        upload(base, mapOf("x-fp" to fp, "x-token" to token), name, mime, key, encrypted)

    /** The owner sends a file into chat [chat]: a one-time ticket first (signed), then the upload. */
    fun sendOwner(base: String, ownerKey: String, chat: Long, name: String, mime: String, key: String, encrypted: ByteArray): ChatMsg {
        val ticket = AdminApi.call(base, ownerKey, "chatFileTicket", mapOf("cid" to chat)).getString("ticket")
        return upload(base, mapOf("x-ticket" to ticket), name, mime, key, encrypted)
    }

    /** The encrypted bytes; AdminError 410 when the server no longer has them (already received, or too old). */
    fun download(base: String, id: String): ByteArray {
        val c = try { URL(base.trimEnd('/') + "/api/chat/file/" + id).openConnection() as HttpURLConnection } catch (e: Exception) { throw AdminError(0, e.message ?: "bad address") }
        try {
            c.connectTimeout = 15_000; c.readTimeout = 60_000
            val code = c.responseCode
            if (code != 200) throw AdminError(code, if (code == 410 || code == 404) "gone" else "HTTP $code")
            return c.inputStream.use { it.readBytes() }
        } catch (e: AdminError) { throw e
        } catch (e: Exception) { throw AdminError(0, e.message ?: e.javaClass.simpleName)
        } finally { c.disconnect() }
    }

    /** Tells the server the file arrived: it deletes the bytes. */
    fun got(base: String, id: String) {
        val c = URL(base.trimEnd('/') + "/api/chat/got").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("f", id).toString().toByteArray()) }
            c.responseCode
        } catch (_: Exception) { } finally { c.disconnect() }
    }
}

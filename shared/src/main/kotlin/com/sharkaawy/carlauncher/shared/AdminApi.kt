package com.sharkaawy.carlauncher.shared

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

/** One licence as the server lists it. */
data class LicenseRow(
    val id: String, val device: String, val name: String, val type: String, val expMs: Long, val grace: Int,
    val status: String, val message: String, val createdMs: Long, val lastSeenMs: Long, val ver: Int,
) {
    val annual: Boolean get() = type == "annual"
    val revoked: Boolean get() = status == "revoked"
}

data class AdminList(val rows: List<LicenseRow>, val total: Int, val nowMs: Long)

/** The server said no (or could not be reached: [http] = 0). [message] is the server's short reason ("not allowed", "exists", "clock"...). */
class AdminError(val http: Int, message: String) : Exception(message)

/**
 * The owner's side of the licence server (server/src/worker.js): every request is signed on this phone with the owner key, so the server
 * needs no password. The signature covers the exact body, which holds a time and a one-time number, so a copy of it is useless.
 */
object AdminApi {
    const val DEFAULT_BASE = "https://api.carlink.workers.dev"

    private fun randomHex(bytes: Int) = License.hex(ByteArray(bytes).also { SecureRandom().nextBytes(it) })
    /** A licence number that goes into the .license file and the server: "L-1A2B3C4D". */
    fun newLicenseId(): String = "L-" + randomHex(4).uppercase()

    /** The body and its signature (64-byte form, hex) for [action] with [fields] (null fields are left out). */
    fun signedBody(ownerPrivateHex: String, action: String, fields: Map<String, Any?>, nowMs: Long, rid: String = randomHex(8)): Pair<String, String> {
        val o = JSONObject().put("action", action).put("ts", nowMs).put("rid", rid)
        for ((k, v) in fields) if (v != null) o.put(k, v)
        val body = o.toString()
        return body to License.hex(Sig.sign(ownerPrivateHex, body.toByteArray(), raw = true))
    }

    fun parseList(json: JSONObject): AdminList {
        val arr = json.getJSONArray("rows")
        val rows = (0 until arr.length()).map {
            val r = arr.getJSONObject(it)
            LicenseRow(
                r.getString("id"), r.getString("device"), r.optString("name"), r.optString("type", "open"), r.optLong("exp"), r.optInt("grace", -1),
                r.optString("status", "active"), r.optString("message"), r.optLong("created"), r.optLong("last_seen"), r.optInt("ver"),
            )
        }
        return AdminList(rows, json.optInt("total", rows.size), json.optLong("now"))
    }

    /** Sends one signed request and returns the server's JSON answer; throws [AdminError] on any refusal or network failure. */
    fun call(base: String, ownerPrivateHex: String, action: String, fields: Map<String, Any?> = emptyMap(), nowMs: Long = System.currentTimeMillis()): JSONObject {
        val (body, sig) = signedBody(ownerPrivateHex, action, fields, nowMs)
        val c = try { URL(base.trimEnd('/') + "/api/admin").openConnection() as HttpURLConnection } catch (e: Exception) { throw AdminError(0, e.message ?: "bad address") }
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("X-Sig", sig)
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val o = runCatching { JSONObject(text) }.getOrNull()
            if (code != 200 || o == null) throw AdminError(code, o?.optString("error")?.ifEmpty { null } ?: "HTTP $code")
            return o
        } catch (e: AdminError) { throw e
        } catch (e: Exception) { throw AdminError(0, e.message ?: e.javaClass.simpleName)
        } finally { c.disconnect() }
    }

    fun list(base: String, key: String, q: String = ""): AdminList = parseList(call(base, key, "list", mapOf("q" to q, "limit" to 500)))
}

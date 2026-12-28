package com.sharkaawy.carlauncher.shared

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

/** One licence as the server lists it. */
data class LicenseRow(
    val id: String, val device: String, val name: String, val type: String, val expMs: Long, val grace: Int,
    val status: String, val message: String, val createdMs: Long, val lastSeenMs: Long, val ver: Int, val user: String = "",
    /** Extra tools switched on for this licence, comma-separated ("live"). */
    val features: String = "",
) {
    /** This licence's own choice for a tool: true = on, false = off, null = as the switch for everyone. */
    fun own(tool: String): Boolean? = features.split(',').let { if ("-$tool" in it) false else if (tool in it) true else null }
    /** The features value with [tool] set to [on] (null = follow the switch for everyone). */
    fun withOwn(tool: String, on: Boolean?): List<String> =
        features.split(',').filter { it.isNotBlank() && it.removePrefix("-") != tool } + listOfNotNull(when (on) { true -> tool; false -> "-$tool"; null -> null })
    val annual: Boolean get() = type == "annual"
    val revoked: Boolean get() = status == "revoked"
}

data class AdminList(val rows: List<LicenseRow>, val total: Int, val nowMs: Long, val featuresAll: Set<String> = emptySet(), val stats: OwnerStats? = null)

/**
 * The owner's figures at a glance (from the server's list answer): screens working, ending in 30 days, ended, seen this week, new this
 * month; what came in this month and the month before per currency; orders and renewal requests still waiting.
 */
data class OwnerStats(
    val active: Int, val soon: Int, val ended: Int, val seen7: Int, val newMonth: Int,
    val month: Map<String, Double>, val prev: Map<String, Double>, val waiting: Int,
) {
    /** The change in the main currency's income against the month before, in percent; null without a month before. */
    fun changePct(cur: String): Int? {
        val a = month[cur] ?: 0.0; val b = prev[cur] ?: return null
        return if (b <= 0.0) null else Math.round((a - b) / b * 100.0).toInt()
    }
    /** The currency to show first: the one with the most this month, else the month before, else [fallback]. */
    fun mainCurrency(fallback: String): String = month.maxByOrNull { it.value }?.key ?: prev.maxByOrNull { it.value }?.key ?: fallback

    companion object {
        fun parse(o: JSONObject?): OwnerStats? {
            if (o == null || !o.has("active")) return null
            fun money(k: String): Map<String, Double> = o.optJSONObject(k)?.let { m -> m.keys().asSequence().associateWith { m.optDouble(it, 0.0) } } ?: emptyMap()
            return OwnerStats(o.optInt("active"), o.optInt("soon"), o.optInt("ended"), o.optInt("seen7"), o.optInt("newMonth"), money("month"), money("prev"), o.optInt("waiting"))
        }
    }
}

/** The server said no (or could not be reached: [http] = 0). [message] is the server's short reason ("not allowed", "exists", "clock"...). */
class AdminError(val http: Int, message: String) : Exception(message)

/**
 * The owner's side of the licence server (server/src/worker.js): every request is signed on this phone with the owner key, so the server
 * needs no password. The signature covers the exact body, which holds a time and a one-time number, so a copy of it is useless.
 */
object AdminApi {
    /** The server address in use (its own domain, or the old address when that does not answer; see [ServerBase]). */
    val DEFAULT_BASE: String get() = ServerBase.current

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
                r.optString("status", "active"), r.optString("message"), r.optLong("created"), r.optLong("last_seen"), r.optInt("ver"), r.optString("user"), r.optString("features"),
            )
        }
        val all = json.optJSONArray("featuresAll")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: emptySet()
        return AdminList(rows, json.optInt("total", rows.size), json.optLong("now"), all, OwnerStats.parse(json.optJSONObject("stats")))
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

    /** [monthFrom] and [prevFrom]: this phone's midnight on the first of this month and of the month before, for the income figures. */
    fun list(base: String, key: String, q: String = "", monthFrom: Long = 0L, prevFrom: Long = 0L): AdminList =
        parseList(call(base, key, "list", mapOf("q" to q, "limit" to 500, "monthFrom" to monthFrom, "prevFrom" to prevFrom)))
}

/** One customer account as the owner sees it: the name and how many licences are assigned to it. */
data class AccountRow(val user: String, val licenses: Int)

/** A licence made for the logged-in customer: its state and the signed file the app hands to the screen. */
data class AccountLicense(val id: String, val device: String, val name: String, val type: String, val expMs: Long, val status: String, val message: String, val file: String) {
    val annual: Boolean get() = type == "annual"
    val active: Boolean get() = status == "active"
}

data class AccountSession(val token: String, val user: String, val expMs: Long)

/**
 * The customer's side of the licence server: a user name and a password give a session, and the session lists the licences made for that
 * user. The password is only ever sent over https to the server (which keeps just a salted hash); the app keeps the session token, never the password.
 */
object AccountApi {
    fun parseSession(o: JSONObject) = AccountSession(o.getString("token"), o.getString("user"), o.optLong("exp"))

    fun parseLicenses(o: JSONObject): List<AccountLicense> {
        val a = o.optJSONArray("licenses") ?: return emptyList()
        return (0 until a.length()).map {
            val r = a.getJSONObject(it)
            AccountLicense(r.getString("id"), r.getString("device"), r.optString("name"), r.optString("type", "open"), r.optLong("exp"), r.optString("status", "active"), r.optString("message"), r.optString("file"))
        }
    }

    fun parseUsers(o: JSONObject): List<AccountRow> {
        val a = o.optJSONArray("users") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it).let { r -> AccountRow(r.getString("user"), r.optInt("licenses")) } }
    }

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

    fun login(base: String, user: String, pass: String): AccountSession = parseSession(post(base, "/api/account/login", JSONObject().put("user", user.trim()).put("pass", pass)))
    fun licenses(base: String, token: String): List<AccountLicense> = parseLicenses(post(base, "/api/account/licenses", JSONObject().put("token", token)))
    fun logout(base: String, token: String) { runCatching { post(base, "/api/account/logout", JSONObject().put("token", token)) } }
}

/** A plan a renewal can be asked for, with its price (the "without the part" one). */
data class RenewPlan(val id: String, val ar: String, val en: String, val price: Double)

/** The plans and prices the owner set on the website, and how to reach the owner. */
data class RenewPlans(val currencyAr: String, val currencyEn: String, val whatsapp: String, val email: String, val plans: List<RenewPlan>, val parts: List<RenewPart> = emptyList(), val places: List<RenewPlace> = emptyList())

/** An Omani governorate with its wilayats (Arabic and English names), for the delivery address. */
data class RenewPlace(val ar: String, val en: String, val wilayats: List<Pair<String, String>>)

/** A part (a kind of OBD reader) that can be ordered with a licence: its price is added to the plan's; when it is out of stock the customer can still order and waits [lead] days. */
data class RenewPart(val id: Int, val ar: String, val en: String, val price: Double, val inStock: Boolean, val lead: Int)

/** The result of an order: its number, and the days the customer will wait when the part is out of stock (0 = no wait). */
data class OrderResult(val id: Long, val wait: Int)

/** The newest renewal request of a screen: "new" (waiting), "approved" or "rejected" (with the owner's reason). */
data class RenewState(val id: Long, val createdMs: Long, val plan: String, val status: String, val reply: String)

/**
 * The customer's requests: a renewal (the plan they want) or a new licence, sent to the licence server for the owner to answer.
 * Nothing here needs a login: the screen's own id names the licence, and the server only takes a request for a screen it has a licence for.
 */
object RenewApi {
    private fun call(base: String, path: String, body: JSONObject?): JSONObject {
        val c = try { URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection } catch (e: Exception) { throw AdminError(0, e.message ?: "bad address") }
        try {
            c.connectTimeout = 10_000; c.readTimeout = 30_000
            if (body == null) c.requestMethod = "GET" else {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val o = runCatching { JSONObject(text) }.getOrNull()
            if (code != 200 || o == null) throw AdminError(code, o?.optString("error")?.ifEmpty { null } ?: "HTTP $code")
            return o
        } catch (e: AdminError) { throw e
        } catch (e: Exception) { throw AdminError(0, e.message ?: e.javaClass.simpleName)
        } finally { c.disconnect() }
    }

    fun parsePlans(o: JSONObject): RenewPlans {
        val a = o.getJSONArray("plans")
        val cur = o.optJSONObject("currency")
        return RenewPlans(cur?.optString("ar").orEmpty(), cur?.optString("en").orEmpty(), o.optString("whatsapp"), o.optString("email"),
            (0 until a.length()).map { a.getJSONObject(it).let { p -> RenewPlan(p.getString("id"), p.optString("ar"), p.optString("en"), p.optDouble("price")) } },
            o.optJSONArray("parts")?.let { pa -> (0 until pa.length()).map { pa.getJSONObject(it).let { p -> RenewPart(p.optInt("id"), p.optString("ar"), p.optString("en"), p.optDouble("price"), p.optBoolean("inStock"), p.optInt("lead")) } } } ?: emptyList(),
            o.optJSONArray("places")?.let { ga -> (0 until ga.length()).map { ga.getJSONObject(it).let { g -> RenewPlace(g.optString("ar"), g.optString("en"), g.optJSONArray("w")?.let { wa -> (0 until wa.length()).map { j -> wa.getJSONObject(j).let { w -> w.optString("ar") to w.optString("en") } } } ?: emptyList()) } } } ?: emptyList())
    }

    fun parseState(o: JSONObject): RenewState? {
        val r = o.optJSONObject("request") ?: return null
        return RenewState(r.optLong("id"), r.optLong("created"), r.optString("plan"), r.optString("status"), r.optString("reply"))
    }

    fun plans(base: String): RenewPlans = parsePlans(call(base, "/api/plans", null))
    fun status(base: String, device: String): RenewState? = parseState(call(base, "/api/renew/status", JSONObject().put("dev", device)))

    /** Sends a renewal request for a screen that has a licence. No picture is asked for: the owner agrees the payment by contact. Returns the request number. */
    fun submit(base: String, device: String, plan: String, name: String, phone: String, note: String): Long =
        call(base, "/api/renew", JSONObject().put("dev", device).put("plan", plan).put("name", name).put("phone", phone).put("note", note)).optLong("id")

    /** Asks for a new licence: it goes in as an order, like the website's form (the sender accepts the policies by sending). Returns the order number. */
    fun order(base: String, device: String, plan: String, name: String, phone: String, note: String, lang: String, part: Int = 0,
              city: String = "", gov: Int = -1, wil: Int = -1, address: String = ""): OrderResult =
        call(base, "/api/order", JSONObject().put("name", name).put("phone", phone).put("plan", plan).put("part", part).put("device", device).put("note", note).put("agree", 1).put("lang", lang)
            .put("v", 2).put("city", city).put("gov", gov).put("wil", wil).put("address", address)).let { OrderResult(it.optLong("id"), it.optInt("wait")) }
}

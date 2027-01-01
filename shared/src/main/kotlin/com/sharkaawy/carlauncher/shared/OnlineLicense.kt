package com.sharkaawy.carlauncher.shared

import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/** What the unit remembers from the server between two online checks. Everything here came from a signed reply. */
data class OnlineState(
    val checkedMs: Long = 0,
    val serverMs: Long = 0,
    val revoked: Boolean = false,
    val revokedSinceMs: Long = 0,
    /** A renewed expiry the server pushed (0 = none); the later of this and the licence's own date counts. */
    val expMs: Long = 0,
    /** Grace days the server set for this licence (-1 = none, use the licence's own). */
    val graceDays: Int = -1,
    val message: String = "",
    /** The latest time ever seen (the clock or the server): a clock set back never gives time back. */
    val maxSeenMs: Long = 0,
    val latestCode: Int = 0,
    val latestName: String = "",
    val latestUrl: String = "",
    val latestSha256: String = "",
    val latestNotes: String = "",
    /** A new server address announced by the server itself (to move to another domain), or blank. */
    val base: String = "",
    /** Extra tools the owner switched on for this licence ("live" = live readings and the drive recording). */
    val features: Set<String> = emptySet(),
) {
    fun toJson(): String = JSONObject().put("chk", checkedMs).put("srv", serverMs).put("rev", revoked).put("revAt", revokedSinceMs)
        .put("exp", expMs).put("grace", graceDays).put("msg", message).put("seen", maxSeenMs).put("lc", latestCode).put("ln", latestName)
        .put("lu", latestUrl).put("ls", latestSha256).put("lt", latestNotes).put("base", base).put("feat", org.json.JSONArray(features.toList())).toString()

    companion object {
        fun fromJson(json: String?): OnlineState = runCatching {
            val o = JSONObject(json ?: return OnlineState())
            OnlineState(
                o.optLong("chk"), o.optLong("srv"), o.optBoolean("rev"), o.optLong("revAt"), o.optLong("exp"), o.optInt("grace", -1),
                o.optString("msg"), o.optLong("seen"), o.optInt("lc"), o.optString("ln"), o.optString("lu"), o.optString("ls"), o.optString("lt"), o.optString("base"),
                o.optJSONArray("feat")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: emptySet(),
            )
        }.getOrDefault(OnlineState())
    }
}

/** Where a licence stands right now. */
data class Entitlement(
    val phase: Phase,
    /** "revoked" or "expired" while in [Phase.GRACE] or [Phase.LOCKED]. */
    val reason: String = "",
    /** In [Phase.GRACE]: days of theme left. In [Phase.ACTIVE] on a yearly licence: days to the end. Otherwise -1. */
    val daysLeft: Int = -1,
    val expiresMs: Long = 0,
) {
    enum class Phase { ACTIVE, GRACE, LOCKED }

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val DEFAULT_REVOKE_GRACE = 14
        const val DEFAULT_EXPIRY_GRACE = 30

        private fun daysCeil(ms: Long): Int = ((ms + DAY_MS - 1) / DAY_MS).toInt().coerceAtLeast(0)

        /**
         * A revoked licence, or a yearly one past its end, keeps the theme for its grace days and then goes to the plain look.
         * [nowMs] is the unit's clock; it is raised to the latest time ever seen, so setting the clock back changes nothing.
         * With no reply from the server nothing changes: staying offline never locks anything.
         */
        fun evaluate(info: LicenseInfo, st: OnlineState, nowMs: Long): Entitlement {
            val now = maxOf(nowMs, st.maxSeenMs, st.serverMs)
            val exp = if (info.annual) maxOf(info.expiresMs, st.expMs) else 0L
            fun grace(default: Int) = (if (st.graceDays >= 0) st.graceDays else if (info.graceDays >= 0) info.graceDays else default) * DAY_MS
            if (st.revoked) {
                val end = st.revokedSinceMs + grace(DEFAULT_REVOKE_GRACE)
                return if (now < end) Entitlement(Phase.GRACE, "revoked", daysCeil(end - now), exp) else Entitlement(Phase.LOCKED, "revoked", 0, exp)
            }
            if (info.annual && exp > 0 && now >= exp) {
                val end = exp + grace(DEFAULT_EXPIRY_GRACE)
                return if (now < end) Entitlement(Phase.GRACE, "expired", daysCeil(end - now), exp) else Entitlement(Phase.LOCKED, "expired", 0, exp)
            }
            return Entitlement(Phase.ACTIVE, "", if (info.annual && exp > 0) daysCeil(exp - now) else -1, exp)
        }
    }
}

/** ECDSA signatures from WebCrypto (the server) are 64 raw bytes (r then s); Java's are DER. Both are accepted here. */
object Sig {
    fun rawToDer(raw: ByteArray): ByteArray {
        val half = raw.size / 2
        fun int(b: ByteArray): ByteArray {
            val v = BigInteger(1, b).toByteArray()
            return byteArrayOf(0x02, v.size.toByte()) + v
        }
        val body = int(raw.copyOfRange(0, half)) + int(raw.copyOfRange(half, raw.size))
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    fun derToRaw(der: ByteArray, size: Int = 32): ByteArray? = runCatching {
        var i = 2
        if (der[1].toInt() and 0x80 != 0) i += (der[1].toInt() and 0x7f)
        fun next(): ByteArray {
            require(der[i].toInt() == 0x02)
            val len = der[i + 1].toInt() and 0xff
            val v = der.copyOfRange(i + 2, i + 2 + len); i += 2 + len
            val u = BigInteger(1, v).toByteArray().let { if (it.size > size) it.copyOfRange(it.size - size, it.size) else it }
            return ByteArray(size - u.size) + u
        }
        val r = next(); val s = next()
        r + s
    }.getOrNull()

    fun verify(publicKeyHex: String, payload: ByteArray, sig: ByteArray): Boolean = runCatching {
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(License.unhex(publicKeyHex.trim()) ?: return false))
        val der = if (sig.size == 64) rawToDer(sig) else sig
        Signature.getInstance("SHA256withECDSA").apply { initVerify(key); update(payload) }.verify(der)
    }.getOrDefault(false)

    /** [raw] = true gives the 64-byte form WebCrypto expects (used for requests the phone sends to the server). */
    fun sign(privateKeyHex: String, payload: ByteArray, raw: Boolean = false): ByteArray {
        val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(License.unhex(privateKeyHex)!!))
        val der = Signature.getInstance("SHA256withECDSA").apply { initSign(key); update(payload) }.sign()
        return if (raw) derToRaw(der)!! else der
    }
}

/** The unit's side of the online check: the request, and the signed reply (made with the server's own key, never the owner's). */
object OnlineCheck {
    private const val PREFIX = "CLO1"
    const val EVERY_MS = 24L * 60 * 60 * 1000

    fun newNonce(): String = License.hex(ByteArray(12).also { SecureRandom().nextBytes(it) })

    /** [profiles]: the version of the car profiles the unit has (the server sends newer ones in its reply). */
    fun requestBody(deviceId: String, nonce: String, versionCode: Int, licenseId: String, profiles: Int = 0): String =
        JSONObject().put("dev", License.normalizeId(deviceId)).put("nonce", nonce).put("ver", versionCode).put("lid", licenseId).put("pv", profiles).toString()

    /** A reply as the server makes it: "CLO1.<hex json>.<hex signature>". The server is JavaScript; this is for the tests and for checking the format. */
    fun signReply(serverPrivateHex: String, json: String): String {
        val payload = json.toByteArray()
        return "$PREFIX.${License.hex(payload)}.${License.hex(Sig.sign(serverPrivateHex, payload, raw = true))}"
    }

    data class Reply(
        val status: String, val nowMs: Long, val expMs: Long, val graceDays: Int, val message: String,
        val latestCode: Int, val latestName: String, val latestUrl: String, val latestSha256: String, val latestNotes: String, val base: String,
        /** The signed licence file the server keeps for this unit (empty when none): the unit installs it by itself. */
        val license: String = "",
        val features: Set<String> = emptySet(),
        /** Newer car profiles (JSON), or empty. */
        val profiles: String = "",
    )

    /** The reply if it is signed by the server key, is for this unit and answers this very request (the nonce stops an old reply being played back); otherwise null. */
    fun parse(serverKeyHex: String, text: String, deviceId: String, nonce: String): Reply? = runCatching {
        val parts = text.trim().split('.')
        if (parts.size != 3 || parts[0] != PREFIX) return null
        val payload = License.unhex(parts[1]) ?: return null
        if (!Sig.verify(serverKeyHex, payload, License.unhex(parts[2]) ?: return null)) return null
        val o = JSONObject(String(payload))
        if (o.getString("dev") != License.normalizeId(deviceId) || o.getString("nonce") != nonce) return null
        val serverNow = o.getLong("now")
        val l = o.optJSONObject("latest")
        Reply(
            o.optString("status", "unknown"), serverNow, o.optLong("exp", 0), o.optInt("grace", -1), o.optString("msg"),
            l?.optInt("code") ?: 0, l?.optString("name").orEmpty(), l?.optString("url").orEmpty(), l?.optString("sha256").orEmpty(), l?.optString("notes").orEmpty(),
            o.optString("base"), o.optString("lic"),
            o.optJSONArray("features")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet() } ?: emptySet(),
            o.optJSONObject("profiles")?.toString().orEmpty(),
        )
    }.getOrNull()

    /**
     * Folds a verified reply into what the unit remembers. "unknown" (the server has no record of this unit, e.g. a licence made before
     * the server existed) changes nothing about the licence. Only an https address is taken as a new base.
     */
    fun apply(st: OnlineState, r: Reply, nowMs: Long): OnlineState {
        val seen = maxOf(st.maxSeenMs, nowMs, r.nowMs)
        val base = if (r.base.startsWith("https://")) r.base.trimEnd('/') else st.base
        val withInfo = st.copy(
            checkedMs = nowMs, serverMs = maxOf(st.serverMs, r.nowMs), maxSeenMs = seen, base = base, message = r.message,
            latestCode = r.latestCode, latestName = r.latestName, latestUrl = r.latestUrl, latestSha256 = r.latestSha256, latestNotes = r.latestNotes,
        )
        return when (r.status) {
            "active" -> withInfo.copy(revoked = false, revokedSinceMs = 0, expMs = maxOf(st.expMs, r.expMs), graceDays = r.graceDays, features = r.features)
            "revoked" -> withInfo.copy(revoked = true, revokedSinceMs = if (st.revoked) st.revokedSinceMs else r.nowMs, graceDays = r.graceDays, features = emptySet())
            else -> withInfo
        }
    }

    fun due(st: OnlineState, nowMs: Long): Boolean = nowMs - st.checkedMs >= EVERY_MS || nowMs < st.checkedMs
}

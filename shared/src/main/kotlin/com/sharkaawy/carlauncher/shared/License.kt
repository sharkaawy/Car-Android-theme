package com.sharkaawy.carlauncher.shared

import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** What a valid license says. */
data class LicenseInfo(
    val deviceId: String,
    val issuedMs: Long,
    val name: String,
    /** True for a yearly licence: it runs until [expiresMs]. Licences made before this existed are "open" (never end). */
    val annual: Boolean = false,
    val expiresMs: Long = 0,
    /** Days the theme stays on after a revoke or an expiry; -1 = use the default (see [Entitlement]). */
    val graceDays: Int = -1,
    /** The licence's number on the server (blank for licences made before the server existed). */
    val licenseId: String = "",
)

/**
 * The theme licence: a signature, made on the owner's phone with a private key that never leaves it, over one unit's device id.
 * The unit holds only the matching public key, so it can check a licence but never make one, and a licence made for one unit is worthless on another.
 * Keys and signatures are written as hex (java.util.Base64 does not exist before Android 8). Plain Java security classes only,
 * so the same code runs on the unit, on the phone and in the tests.
 */
object License {
    private const val PREFIX = "CL1"

    // ---- hex ----
    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
    fun unhex(s: String): ByteArray? = runCatching {
        require(s.length % 2 == 0)
        ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }.getOrNull()

    // ---- keys ----
    fun generateKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    fun publicHex(pair: KeyPair): String = hex(pair.public.encoded)
    fun privateHex(pair: KeyPair): String = hex(pair.private.encoded)

    /** A short code for a public key, to compare the key on the phone with the one built into a unit: "AB12-CD34". */
    fun fingerprint(publicKeyHex: String): String {
        val first = publicKeyHex.substringBefore(',').trim() // with several keys built in, the first (current) one is the code
        if (first.isBlank()) return ""
        val h = hex(MessageDigest.getInstance("SHA-256").digest(first.lowercase().toByteArray())).take(8).uppercase()
        return h.substring(0, 4) + "-" + h.substring(4)
    }

    // ---- device id (the unit's side) ----
    /** "ABCD-EFGH-IJKL": 12 characters worked out from something unique to this unit (its Android id), the same every time. */
    fun deviceId(seed: String): String {
        val h = hex(MessageDigest.getInstance("SHA-256").digest(("carlauncher-device|$seed").toByteArray())).take(12).uppercase()
        return h.chunked(4).joinToString("-")
    }

    /** Input mask for the unit id field: only 0-9 and A-F, upper case, at most 12 of them, with a dash after every 4 ("AB12-CD34-EF56"). */
    fun maskId(typed: String): String =
        typed.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(12).chunked(4).joinToString("-")

    /** True for a complete unit id as the server accepts it. */
    fun isValidId(id: String): Boolean = Regex("^[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}$").matches(id)

    /** What people type may be lower case or have spaces; the id is compared in one form. */
    fun normalizeId(typed: String): String {
        val c = typed.uppercase().filter { it.isLetterOrDigit() }
        return if (c.length == 12) c.chunked(4).joinToString("-") else typed.trim().uppercase()
    }

    // ---- sign / verify ----
    /** The licence text for [deviceId], signed with the owner's private key. [name] is only a label for the owner's own list. */
    fun sign(
        privateKeyHex: String, deviceId: String, issuedMs: Long, name: String,
        annual: Boolean = false, expiresMs: Long = 0, graceDays: Int = -1, licenseId: String = "",
    ): String {
        val o = JSONObject().put("v", if (annual || graceDays >= 0 || licenseId.isNotEmpty()) 2 else 1)
            .put("dev", normalizeId(deviceId)).put("iat", issuedMs).put("name", name)
        if (annual) o.put("typ", "annual").put("exp", expiresMs)
        if (graceDays >= 0) o.put("grace", graceDays)
        if (licenseId.isNotEmpty()) o.put("lid", licenseId)
        val payload = o.toString().toByteArray()
        val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(unhex(privateKeyHex)!!))
        val sig = Signature.getInstance("SHA256withECDSA").apply { initSign(key); update(payload) }.sign()
        return "$PREFIX.${hex(payload)}.${hex(sig)}"
    }

    /** The licence's content if it is genuinely signed by the owner key and made for exactly [deviceId]; otherwise null. */
    fun verify(publicKeyHex: String, license: String, deviceId: String): LicenseInfo? =
        // More than one key may be built in, separated by commas: the current owner key first, then older ones, so licences made with a
        // key the owner no longer holds keep working on units that have the app version carrying both.
        publicKeyHex.split(',').map { it.trim() }.filter { it.isNotEmpty() }.firstNotNullOfOrNull { verifyWith(it, license, deviceId) }

    private fun verifyWith(publicKeyHex: String, license: String, deviceId: String): LicenseInfo? = runCatching {
        val parts = license.trim().split('.')
        if (parts.size != 3 || parts[0] != PREFIX) return null
        val payload = unhex(parts[1]) ?: return null
        val sig = unhex(parts[2]) ?: return null
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(unhex(publicKeyHex.trim()) ?: return null))
        val ok = Signature.getInstance("SHA256withECDSA").apply { initVerify(key); update(payload) }.verify(sig)
        if (!ok) return null
        val o = JSONObject(String(payload))
        val dev = o.getString("dev")
        if (dev != normalizeId(deviceId)) return null
        LicenseInfo(
            dev, o.optLong("iat", 0), o.optString("name"),
            annual = o.optString("typ") == "annual", expiresMs = o.optLong("exp", 0),
            graceDays = o.optInt("grace", -1), licenseId = o.optString("lid"),
        )
    }.getOrNull()

    /** Reads the device id out of a licence without checking it (to tell "made for another unit" from "forged"). */
    fun peekDevice(license: String): String? = runCatching {
        JSONObject(String(unhex(license.trim().split('.')[1])!!)).getString("dev")
    }.getOrNull()

    // ---- the private key's backup, protected by a password ----
    private const val ITERATIONS = 120_000

    private fun derive(password: String, salt: ByteArray): SecretKeySpec {
        // PBKDF2 with SHA-256 only exists from Android 8; SHA-1 is available everywhere and is fine with this many rounds.
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)).encoded
        return SecretKeySpec(bytes, "AES")
    }

    /** Both halves of the owner key, locked with [password] (the public half rides along so a restore can show its fingerprint). */
    fun encryptKeys(privateKeyHex: String, publicKeyHex: String, password: String): String {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, derive(password, salt), GCMParameterSpec(128, iv)) }
        return "CLK1.${hex(salt)}.${hex(iv)}.${hex(c.doFinal("$privateKeyHex:$publicKeyHex".toByteArray()))}"
    }

    /** (private, public) as hex, or null when the password is wrong or the text is damaged. */
    fun decryptKeys(backup: String, password: String): Pair<String, String>? = runCatching {
        val p = backup.trim().split('.')
        if (p.size != 4 || p[0] != "CLK1") return null
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, derive(password, unhex(p[1])!!), GCMParameterSpec(128, unhex(p[2])!!)) }
        val both = String(c.doFinal(unhex(p[3])!!)).split(':')
        if (both.size != 2) return null
        both[0] to both[1]
    }.getOrNull()
}

package com.sharkaawy.carlauncher.shared

import org.json.JSONArray
import org.json.JSONObject

/**
 * What the unit and the phone app say to each other over the local network. The unit runs the server (see HttpReceiver in the
 * launcher app), the phone app is the client ([UnitClient]); both modules compile this file.
 */
object Protocol {
    /** The name the unit announces on the network so the phone can find it without an address. */
    const val SERVICE_TYPE = "_carlauncher._tcp."
    const val DEFAULT_PORT = 8765
    const val VERSION = 1

    /** Groups of things the unit offers to the phone. */
    const val GROUP_EXPORT = "export"
    const val GROUP_VIDEOS = "videos"
    const val GROUP_FILES = "files"
    /** Files the user sent from the unit's screen to the phone: the phone app takes them by itself and tells the unit when they arrived. */
    const val GROUP_OUTBOX = "outbox"

    fun itemsToJson(items: List<UnitItem>): String =
        JSONObject().put("items", JSONArray(items.map { JSONObject().put("id", it.id).put("name", it.name).put("size", it.size).put("group", it.group) })).toString()

    fun itemsFromJson(json: String): List<UnitItem> {
        val arr = JSONObject(json).optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            UnitItem(o.getString("id"), o.getString("name"), o.optLong("size", -1), o.optString("group", GROUP_FILES))
        }
    }
}

/** One thing on the unit the phone can fetch. [id] is only meaningful to the server (it maps to a file it chose itself). */
data class UnitItem(val id: String, val name: String, val size: Long, val group: String)

data class UnitInfo(val unitName: String, val version: Int)

/** What a unit tells the phone about its theme: its id, whether it is licensed, and the fingerprint of the owner key it was built for. */
data class DeviceStatus(
    val deviceId: String, val status: String, val daysLeft: Int, val keyFingerprint: String,
    /** End of a yearly licence (0 = open). */
    val expiresMs: Long = 0,
    /** >= 0: the licence was revoked or ran out and the theme stays on this many more days ([graceReason]: "revoked" or "expired"). */
    val graceDaysLeft: Int = -1,
    val graceReason: String = "",
) {
    companion object {
        const val LICENSED = "licensed"
        const val TRIAL = "trial"
        const val LOCKED = "locked"
        /** The unit was built without an owner key, so nothing is locked. */
        const val OPEN = "open"

        fun toJson(d: DeviceStatus): String = org.json.JSONObject().put("deviceId", d.deviceId).put("status", d.status).put("daysLeft", d.daysLeft).put("key", d.keyFingerprint)
            .put("exp", d.expiresMs).put("graceLeft", d.graceDaysLeft).put("graceWhy", d.graceReason).toString()
        fun fromJson(json: String): DeviceStatus {
            val o = org.json.JSONObject(json)
            return DeviceStatus(o.getString("deviceId"), o.getString("status"), o.optInt("daysLeft", 0), o.optString("key"), o.optLong("exp", 0), o.optInt("graceLeft", -1), o.optString("graceWhy"))
        }
    }
}

/** What the unit's audio player is doing, for the phone's remote-control tab. */
data class NowPlaying(
    val active: Boolean,
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
) {
    companion object {
        fun toJson(n: NowPlaying): String = org.json.JSONObject().put("active", n.active).put("title", n.title).put("artist", n.artist)
            .put("playing", n.playing).put("pos", n.positionMs).put("dur", n.durationMs).toString()

        fun fromJson(json: String): NowPlaying {
            val o = org.json.JSONObject(json)
            return NowPlaying(o.optBoolean("active"), o.optString("title"), o.optString("artist"), o.optBoolean("playing"), o.optLong("pos"), o.optLong("dur"))
        }
    }
}

/** Links the unit's player can stream: plain http(s) addresses of an audio file or an internet radio. */
object StreamLinks {
    private val MAX = 2000

    fun isStreamUrl(text: String): Boolean {
        val t = text.trim()
        return t.length <= MAX && (t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true)) && !t.any { it.isWhitespace() }
    }

    /** Music-app pages are not audio streams: the unit's player cannot play them (YouTube links are fine: the unit plays just their sound). */
    fun isUnsupportedPage(text: String): Boolean {
        val host = runCatching { java.net.URI(text.trim()).host.orEmpty().lowercase() }.getOrDefault("")
        return listOf("spotify.com", "open.spotify.com", "anghami.com", "music.apple.com", "deezer.com", "soundcloud.com")
            .any { host == it || host.endsWith(".$it") }
    }

    /** The first link in a shared text ("Listen to this https://…"), or null. */
    fun firstUrl(text: String): String? = Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', ']')

    /** A title for a stream: the file name in the link, or the host (a radio's address says little more). */
    fun titleOf(url: String): String {
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return url
        val last = uri.path.orEmpty().substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
        return last.ifEmpty { uri.host ?: url }
    }
}

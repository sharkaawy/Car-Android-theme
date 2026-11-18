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
data class DeviceStatus(val deviceId: String, val status: String, val daysLeft: Int, val keyFingerprint: String) {
    companion object {
        const val LICENSED = "licensed"
        const val TRIAL = "trial"
        const val LOCKED = "locked"
        /** The unit was built without an owner key, so nothing is locked. */
        const val OPEN = "open"

        fun toJson(d: DeviceStatus): String = org.json.JSONObject().put("deviceId", d.deviceId).put("status", d.status).put("daysLeft", d.daysLeft).put("key", d.keyFingerprint).toString()
        fun fromJson(json: String): DeviceStatus {
            val o = org.json.JSONObject(json)
            return DeviceStatus(o.getString("deviceId"), o.getString("status"), o.optInt("daysLeft", 0), o.optString("key"))
        }
    }
}

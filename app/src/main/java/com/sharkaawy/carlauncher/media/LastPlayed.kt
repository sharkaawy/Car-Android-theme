package com.sharkaawy.carlauncher.media

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What was playing when the app was left: the list (a folder), which file in it, and how far into it. */
data class LastPlayed(val paths: List<String>, val index: Int, val positionMs: Long)

/** Remembers the last thing played in one small file, so the player can come back to it after a restart. */
class LastPlayedStore(context: Context) {
    private val file = File(context.filesDir, "last_played.json")

    @Synchronized
    fun load(): LastPlayed? = runCatching {
        val o = JSONObject(file.readText())
        val a = o.getJSONArray("paths")
        val paths = List(a.length()) { a.getString(it) }
        if (paths.isEmpty()) return@runCatching null
        LastPlayed(paths, o.getInt("index").coerceIn(0, paths.lastIndex), o.optLong("position", 0).coerceAtLeast(0))
    }.getOrNull()

    @Synchronized
    fun save(last: LastPlayed) {
        runCatching {
            file.writeText(JSONObject().put("paths", JSONArray(last.paths)).put("index", last.index).put("position", last.positionMs).toString())
        }
    }

    @Synchronized
    fun clear() { runCatching { file.delete() } }
}

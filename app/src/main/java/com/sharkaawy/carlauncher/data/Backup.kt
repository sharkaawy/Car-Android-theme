package com.sharkaawy.carlauncher.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File

/**
 * Everything the app keeps — settings, trips, fuel log, maintenance, saved places, scan history, odometer — as one JSON
 * file, so it survives uninstalling the app or moving to another unit. The map tiles and music are not part of it.
 * Note the file holds the YouTube key too, so it should be kept private.
 */
object Backup {
    private const val VERSION = 1
    private val FILES = listOf("trips.json", "fuel.json", "maintenance.json", "places.json", "scans.json", StringOverrides.FILE_NAME)

    /** A data file that lives in the database: how to write it out as the JSON the backup carries, and how to put it back (null = none). */
    class Source(val out: () -> String?, val into: (String?) -> Unit)

    /** Set by the app, by file name ("trips.json", "fuel.json"…); a name without a source is read from and written to its file. */
    val sources = mutableMapOf<String, Source>()

    fun create(context: Context, prefs: Prefs, nowMs: Long): String {
        val files = JSONObject()
        for (name in FILES) {
            val src = sources[name]
            val text = if (src != null) src.out() else File(context.filesDir, name).takeIf { it.exists() }?.readText()
            if (text != null) files.put(name, text)
        }
        return JSONObject().put("app", "car-launcher").put("version", VERSION).put("time", nowMs)
            .put("prefs", prefs.snapshot()).put("files", files).toString()
    }

    /** True if [text] is a backup this version can read; nothing is touched before that is known. */
    fun isValid(text: String): Boolean = runCatching { parse(text) }.isSuccess

    private class Parsed(val prefs: JSONObject, val files: Map<String, String>)

    private fun parse(text: String): Parsed {
        val root = JSONObject(text)
        require(root.optString("app") == "car-launcher") { "not a Car Launcher backup" }
        require(root.getInt("version") <= VERSION) { "made by a newer version" }
        val prefs = root.getJSONObject("prefs")
        val files = root.optJSONObject("files") ?: JSONObject()
        val out = mutableMapOf<String, String>()
        for (name in FILES) {
            val body = files.optString(name)
            if (body.isEmpty()) continue
            // Each file must itself be valid JSON (an array or an object), or it would break that page after the restore.
            check(JSONTokener(body).nextValue().let { it is JSONArray || it is JSONObject }) { "$name is damaged" }
            out[name] = body
        }
        return Parsed(prefs, out)
    }

    /** Puts a backup in place: the data files, then the settings. Returns false (changing nothing) if the file is not usable. */
    fun restore(context: Context, prefs: Prefs, text: String): Boolean {
        val parsed = runCatching { parse(text) }.getOrNull() ?: return false
        for (name in FILES) {
            val target = File(context.filesDir, name)
            val body = parsed.files[name]
            val src = sources[name]
            if (src != null) { src.into(body); continue }
            // A file the backup does not have means "none yet" for that page.
            if (body == null) { target.delete(); continue }
            val tmp = File(context.filesDir, "$name.restore")
            tmp.writeText(body)
            if (!tmp.renameTo(target)) { target.writeText(body); tmp.delete() }
        }
        return prefs.restore(parsed.prefs)
    }
}

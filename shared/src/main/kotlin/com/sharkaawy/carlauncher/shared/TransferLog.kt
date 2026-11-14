package com.sharkaawy.carlauncher.shared

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class Direction { SENT, RECEIVED }

/** One file that went between the unit and a phone. [peer] is the other side's name; [ok] false means it failed (see [note]). */
data class TransferEntry(
    val timeMs: Long,
    val direction: Direction,
    val name: String,
    val bytes: Long,
    val peer: String,
    val ok: Boolean,
    val note: String = "",
)

/** The history of everything exchanged, kept in a small JSON file (newest [limit] entries). Both the unit and the phone keep one. */
class TransferLog(private val file: File, private val limit: Int = 500) {
    private var cache: List<TransferEntry>? = null

    /** Newest first. */
    @Synchronized
    fun entries(): List<TransferEntry> = cache ?: load().also { cache = it }

    @Synchronized
    fun add(entry: TransferEntry): List<TransferEntry> {
        val next = (listOf(entry) + entries()).take(limit)
        cache = next
        save(next)
        return next
    }

    @Synchronized
    fun clear() {
        cache = emptyList()
        runCatching { file.delete() }
    }

    private fun load(): List<TransferEntry> = runCatching {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        (0 until arr.length()).mapNotNull {
            val o = arr.optJSONObject(it) ?: return@mapNotNull null
            TransferEntry(
                o.getLong("t"), runCatching { Direction.valueOf(o.getString("d")) }.getOrDefault(Direction.RECEIVED),
                o.getString("n"), o.optLong("b", 0), o.optString("p"), o.optBoolean("ok", true), o.optString("note"),
            )
        }
    }.getOrDefault(emptyList())

    private fun save(list: List<TransferEntry>) {
        runCatching {
            file.parentFile?.mkdirs()
            val arr = JSONArray(list.map { JSONObject().put("t", it.timeMs).put("d", it.direction.name).put("n", it.name).put("b", it.bytes).put("p", it.peer).put("ok", it.ok).put("note", it.note) })
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) { file.writeText(arr.toString()); tmp.delete() }
        }
    }

    companion object {
        /** The log as plain text, for sharing or saving. */
        fun toText(entries: List<TransferEntry>, arabic: Boolean, zone: TimeZone = TimeZone.getDefault()): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = zone }
            return buildString {
                appendLine(if (arabic) "سجل الملفات المتبادلة" else "Transfer log")
                entries.forEach {
                    val dir = when (it.direction) { Direction.SENT -> if (arabic) "ارسال" else "sent"; Direction.RECEIVED -> if (arabic) "استلام" else "received" }
                    val state = if (it.ok) "" else (if (arabic) " [فشل" else " [failed") + (if (it.note.isNotEmpty()) ": ${it.note}" else "") + "]"
                    appendLine("${fmt.format(Date(it.timeMs))}  $dir  ${it.name}  ${size(it.bytes)}  (${it.peer})$state")
                }
            }
        }

        /** 1536 -> "1.5 KB", 5 242 880 -> "5.0 MB". */
        fun size(bytes: Long): String = when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
            else -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
        }
    }
}

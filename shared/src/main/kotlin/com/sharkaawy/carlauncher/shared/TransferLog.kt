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

/** Where the log is kept (newest first): a JSON file ([FileTransferStore], used by tests) or the app's database. */
interface TransferStore {
    fun load(): List<TransferEntry>
    fun save(list: List<TransferEntry>)
    fun clear()
}

/** The plain-file version: one small JSON file, written whole and swapped in so a stop in the middle keeps the old one. */
class FileTransferStore(private val file: File) : TransferStore {
    override fun load(): List<TransferEntry> = runCatching {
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

    override fun save(list: List<TransferEntry>) {
        runCatching {
            file.parentFile?.mkdirs()
            val arr = JSONArray(list.map { JSONObject().put("t", it.timeMs).put("d", it.direction.name).put("n", it.name).put("b", it.bytes).put("p", it.peer).put("ok", it.ok).put("note", it.note) })
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) { file.writeText(arr.toString()); tmp.delete() }
        }
    }

    override fun clear() { runCatching { file.delete() } }
}

/** The history of everything exchanged (newest [limit] entries). Both the unit and the phone keep one. */
class TransferLog(private val store: TransferStore, private val limit: Int = 500) {
    constructor(file: File, limit: Int = 500) : this(FileTransferStore(file), limit)

    private var cache: List<TransferEntry>? = null

    /** Newest first. */
    @Synchronized
    fun entries(): List<TransferEntry> = cache ?: store.load().also { cache = it }

    @Synchronized
    fun add(entry: TransferEntry): List<TransferEntry> {
        val next = (listOf(entry) + entries()).take(limit)
        cache = next
        store.save(next)
        return next
    }

    @Synchronized
    fun clear() {
        cache = emptyList()
        store.clear()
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

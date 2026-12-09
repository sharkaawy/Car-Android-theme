package com.sharkaawy.carlauncher.data

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash in a small text file, so the reason is readable afterwards (Settings → About and licence → Last crash) and can be sent:
 * a head unit has no easy way to read the system log.
 */
object CrashLog {
    private const val MAX_CHARS = 8000

    /** Writes [error] (with its causes) and the app version to [file], replacing the previous report. Never throws. */
    fun record(file: File, error: Throwable, version: String, thread: String, nowMs: Long) {
        runCatching {
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(nowMs))
            // A dead system service means Android itself went down (the head unit restarted its system): the app did not fail by itself.
            val note = if (systemDied(error)) "NOTE: Android's own system service died (DeadSystemException). The unit's system restarted; this is not a fault of the app.\n" else ""
            file.writeText(("$time  v$version  thread $thread\n$note$trace").take(MAX_CHARS))
        }
    }

    /** True when [error] or one of its causes is the system telling that the Android system process died. */
    fun systemDied(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(10).any {
        it.javaClass.name == "android.os.DeadSystemException" || it.message?.contains("DeadSystemException") == true
    }

    fun read(file: File): String? = runCatching { file.takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() } }.getOrNull()

    fun clear(file: File) { runCatching { file.delete() } }
}

package com.sharkaawy.carlauncher.data

import com.sharkaawy.carlauncher.media.Audio
import com.sharkaawy.carlauncher.media.LocalVideos
import java.io.File
import java.security.SecureRandom

/** Where a file sent from the phone is kept, decided by what it is. */
enum class ReceiveKind { VIDEO, AUDIO, OTHER }

object ReceiveRules {
    fun kindOf(fileName: String): ReceiveKind = when {
        LocalVideos.isVideo(fileName) -> ReceiveKind.VIDEO
        Audio.isAudio(fileName) -> ReceiveKind.AUDIO
        else -> ReceiveKind.OTHER
    }

    private const val MAX_NAME = 120

    /** A name that is safe to create on the unit: no folders, no odd characters, never empty, not too long (the extension is kept). */
    fun safeName(raw: String): String {
        var name = raw.substringAfterLast('/').substringAfterLast('\\')
        name = name.filter { it.code >= 32 && it !in "<>:\"|?*" }.trim().trim('.').trim()
        if (name.isEmpty()) return "file"
        if (name.length > MAX_NAME) {
            val ext = name.substringAfterLast('.', "").take(10)
            val keep = MAX_NAME - (if (ext.isEmpty()) 0 else ext.length + 1)
            name = name.substringBeforeLast('.', name).take(keep) + (if (ext.isEmpty()) "" else ".$ext")
        }
        return name
    }

    /** "clip.mp4" -> "clip (1).mp4" -> "clip (2).mp4" … so a new file never replaces an old one. */
    fun uniqueName(dir: File, name: String): String {
        if (!File(dir, name).exists()) return name
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var n = 1
        while (true) {
            val candidate = if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext"
            if (!File(dir, candidate).exists()) return candidate
            n++
        }
    }

    /** Four digits, asked for on the phone so that someone else on the same Wi-Fi cannot drop files onto the unit. */
    fun newPin(random: java.util.Random = SecureRandom()): String = "%04d".format(random.nextInt(10_000))
}

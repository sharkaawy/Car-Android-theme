package com.sharkaawy.carlauncher.media

import java.io.File

object Audio {
    /** Formats Android's MediaPlayer decodes on every supported version (6.0+). WMA and APE are not among them. */
    private val EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "amr", "3gp")

    fun isAudio(fileName: String): Boolean = fileName.substringAfterLast('.', "").lowercase() in EXTENSIONS

    /** "03 - Habbeitak_Bisayf.mp3" -> "Habbeitak Bisayf": used when the file has no title tag. */
    fun titleOf(fileName: String): String {
        val base = fileName.substringBeforeLast('.', fileName).replace(Regex("\\s*\\[[A-Za-z0-9_-]{11}]$"), "").replace('_', ' ').trim()
        val withoutTrackNumber = base.replace(Regex("^\\d{1,3}\\s*[-.)]\\s+"), "").trim()
        return withoutTrackNumber.ifEmpty { base.ifEmpty { fileName } }
    }
}

/** "Track 2" sorts before "Track 10", case is ignored — the order people expect from a file list. */
fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            var ei = i
            while (ei < a.length && a[ei].isDigit()) ei++
            var ej = j
            while (ej < b.length && b[ej].isDigit()) ej++
            val na = a.substring(i, ei).trimStart('0')
            val nb = b.substring(j, ej).trimStart('0')
            if (na.length != nb.length) return na.length - nb.length
            val c = na.compareTo(nb)
            if (c != 0) return c
            i = ei
            j = ej
        } else {
            val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
            if (c != 0) return c
            i++
            j++
        }
    }
    return (a.length - i) - (b.length - j)
}

/** A list of tracks with a current position. Next/previous wrap around, like a car stereo. */
class PlayQueue(val items: List<String>, startIndex: Int = 0) {
    var index: Int = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        private set

    val size: Int get() = items.size
    val current: String? get() = items.getOrNull(index)

    fun next(): String? {
        if (items.isEmpty()) return null
        index = (index + 1) % items.size
        return current
    }

    fun previous(): String? {
        if (items.isEmpty()) return null
        index = (index - 1 + items.size) % items.size
        return current
    }
}

/** Reads the head unit's storage with plain files, which works for USB sticks whatever the vendor's media scanner does. */
object Storage {
    /**
     * Top-level places to browse: the main storage first, then every other volume under [storageDir]
     * (USB sticks and SD cards show up there under vendor-specific names). Duplicates and symlinks to the
     * same place are dropped.
     */
    fun roots(storageDir: File, primary: File?): List<File> {
        val found = LinkedHashMap<String, File>()
        fun add(f: File) {
            val key = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
            found.putIfAbsent(key, f)
        }
        if (primary != null && primary.isDirectory) add(primary)
        storageDir.listFiles()
            ?.filter { it.isDirectory && it.name != "self" && it.name != "emulated" && !it.name.startsWith(".") }
            ?.sortedWith { a, b -> naturalCompare(a.name, b.name) }
            ?.forEach(::add)
        return found.values.toList()
    }

    /** Sub-folders and audio files of [dir], folders first. Null when the folder cannot be read at all. */
    fun list(dir: File): List<File>? {
        val children = dir.listFiles() ?: return null
        return children
            .filter { !it.name.startsWith(".") && (it.isDirectory || (it.isFile && Audio.isAudio(it.name))) }
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenComparator { a, b -> naturalCompare(a.name, b.name) })
    }

    /** The playable files of a folder listing, in order. */
    fun tracks(listing: List<File>): List<File> = listing.filter { it.isFile }
}

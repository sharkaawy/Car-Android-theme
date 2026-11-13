package com.sharkaawy.carlauncher.media

import java.io.File

/** Video files on the unit's storage or a USB stick (a dash-cam's clips, for one), found with plain files. */
object LocalVideos {
    /** What Android's VideoView plays on every supported version; the unit may still refuse an odd codec. */
    private val EXTENSIONS = setOf("mp4", "m4v", "mkv", "avi", "3gp", "webm", "mov", "ts", "mpg", "mpeg")
    private val SKIP_DIRS = setOf("android", "lost.dir", "system volume information", "\$recycle.bin")

    fun isVideo(fileName: String): Boolean = fileName.substringAfterLast('.', "").lowercase() in EXTENSIONS

    /**
     * Every video under [roots], down to [maxDepth] folders, at most [limit] files, in natural name order.
     * Hidden and system folders are skipped, and a folder that cannot be read is simply ignored.
     */
    fun scan(roots: List<File>, maxDepth: Int = 4, limit: Int = 400): List<File> {
        val found = ArrayList<File>()
        val seen = HashSet<String>()
        fun walk(dir: File, depth: Int) {
            if (found.size >= limit) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (f in children.sortedBy { it.name.lowercase() }) {
                if (found.size >= limit) return
                if (f.name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth < maxDepth && f.name.lowercase() !in SKIP_DIRS) walk(f, depth + 1)
                } else if (f.isFile && isVideo(f.name)) {
                    val key = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                    if (seen.add(key)) found += f
                }
            }
        }
        roots.forEach { walk(it, 0) }
        return found.sortedWith { a, b -> naturalCompare(a.name, b.name) }
    }

    /** "VID_2024_01.mp4" -> "VID 2024 01": the name without its extension, underscores read as spaces. */
    fun titleOf(fileName: String): String = fileName.substringBeforeLast('.', fileName).replace('_', ' ').trim().ifEmpty { fileName }
}

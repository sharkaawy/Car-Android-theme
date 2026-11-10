package com.sharkaawy.carlauncher.map

/** Small pure helpers for downloading an offline map file from a link the user gives. */
object MapDownload {
    /** The file name to save a link as: its last path segment, cleaned, and only if it is a .mbtiles file. Null otherwise. */
    fun fileName(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) return null
        val path = trimmed.substringBefore('#').substringBefore('?').trimEnd('/')
        val last = path.substringAfterLast('/')
        val decoded = runCatching { java.net.URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
        val clean = decoded.map { if (it.isLetterOrDigit() || it in "._-") it else '_' }.joinToString("").trim('_', '.')
        if (!clean.endsWith(".mbtiles", ignoreCase = true) || clean.length <= ".mbtiles".length) return null
        return clean.take(80).let { if (it.endsWith(".mbtiles", true)) it else it + ".mbtiles" }
    }

    /** Free space needed before starting: the file's size (when the server says) and a safety margin. */
    fun enoughSpace(freeBytes: Long, fileBytes: Long, marginBytes: Long = 50L * 1024 * 1024): Boolean =
        fileBytes <= 0 || freeBytes >= fileBytes + marginBytes
}

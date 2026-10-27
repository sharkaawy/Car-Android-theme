package com.sharkaawy.carlauncher.map

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Gives the raw image bytes of a map tile, or null when it is not available (offline, outside the map…). */
interface TileSource {
    val minZoom: Int
    val maxZoom: Int
    fun load(tile: TileId): ByteArray?
    /** Like [load] but never goes to the network: only what is already here. */
    fun loadCached(tile: TileId): ByteArray? = load(tile)
    fun close() {}
}

/**
 * Tiles fetched when the map actually shows them, then kept on disk so the same places work offline next time.
 * It never pre-fetches areas: the OpenStreetMap tile servers forbid bulk downloads and "save this area" features.
 * Requests carry an identifying User-Agent and are limited to a couple at a time, as that policy asks.
 */
class OnlineTileSource(
    private val dir: File,
    private val template: String = DEFAULT_TEMPLATE,
    private val userAgent: String,
    /** The saved tiles are trimmed to about this size, oldest first. */
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : TileSource {
    override val minZoom = 3
    override val maxZoom = 18

    private var offlineUntil = 0L
    private var writes = 0

    private fun file(t: TileId) = File(dir, "${t.z}/${t.x}/${t.y}.png")

    override fun loadCached(tile: TileId): ByteArray? = file(tile).takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }

    override fun load(tile: TileId): ByteArray? {
        val f = file(tile)
        if (f.isFile) return runCatching { f.readBytes() }.getOrNull()
        // No connection: do not try again for every frame and every tile, check back every half minute.
        if (System.currentTimeMillis() < offlineUntil) return null
        val bytes = try {
            fetch(tile)
        } catch (e: IOException) {
            offlineUntil = System.currentTimeMillis() + OFFLINE_RETRY_MS
            return null
        }
        runCatching {
            f.parentFile?.mkdirs()
            f.writeBytes(bytes)
        }
        if (++writes % PRUNE_EVERY == 0) prune()
        return bytes
    }

    @Synchronized
    private fun fetch(tile: TileId): ByteArray {
        val c = URL(tileUrl(template, tile)).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", userAgent)
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    /** Keeps the cache under [maxBytes] by deleting the least recently written tiles. */
    private fun prune() {
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes * 8 / 10) break
            total -= f.length()
            f.delete()
        }
    }

    companion object {
        const val DEFAULT_TEMPLATE = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        private const val OFFLINE_RETRY_MS = 30_000L
        private const val PRUNE_EVERY = 100
        const val DEFAULT_MAX_BYTES = 500L * 1024 * 1024

        fun cacheSizeBytes(dir: File): Long = if (dir.isDirectory) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
        fun clear(dir: File) { runCatching { dir.deleteRecursively() } }
    }
}

/** A raster map saved as one .mbtiles file (made on a computer, copied over with a USB stick): fully offline. */
class MbtilesSource private constructor(private val db: SQLiteDatabase, override val minZoom: Int, override val maxZoom: Int) : TileSource {
    override fun load(tile: TileId): ByteArray? = runCatching {
        db.rawQuery(
            "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=?",
            arrayOf(tile.z.toString(), tile.x.toString(), tmsRow(tile.z, tile.y).toString()),
        ).use { if (it.moveToFirst()) it.getBlob(0) else null }
    }.getOrNull()

    override fun close() { runCatching { db.close() } }

    companion object {
        /** Null when the file cannot be read, or holds vector tiles (pbf), which we cannot draw. */
        fun open(file: File): MbtilesSource? = runCatching {
            val db = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val format = db.rawQuery("SELECT value FROM metadata WHERE name='format'", null).use { if (it.moveToFirst()) it.getString(0) else "png" }
            if (format.equals("pbf", true)) { db.close(); return null }
            val range = db.rawQuery("SELECT MIN(zoom_level), MAX(zoom_level) FROM tiles", null).use {
                if (it.moveToFirst() && !it.isNull(0)) it.getInt(0) to it.getInt(1) else null
            }
            if (range == null) { db.close(); null } else MbtilesSource(db, range.first, range.second)
        }.getOrNull()

        /** .mbtiles files on the unit and USB sticks, looking two folders deep. */
        fun find(roots: List<File>): List<File> = roots.flatMap { root -> root.walkTopDown().maxDepth(3).filter { it.isFile && it.extension.equals("mbtiles", true) }.toList() }
    }
}

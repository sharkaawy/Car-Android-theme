package com.sharkaawy.carlauncher.data

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The street map under the live map: OpenStreetMap tiles. Each tile is fetched once, kept on the unit's storage and
 * reused after that, so everywhere you have driven (or downloaded with [tilesFor]) still shows with no internet.
 */
class TileStore(context: Context) {
    private val dir = File(context.filesDir, "map_tiles")
    private val memory = LruCache<Long, ImageBitmap>(120)
    private val pool = Executors.newFixedThreadPool(2)
    private val inflight = ConcurrentHashMap.newKeySet<Long>()
    private val failedAt = ConcurrentHashMap<Long, Long>()
    private val _version = MutableStateFlow(0)

    /** Changes whenever a tile arrives, so the map knows to draw again. */
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun file(z: Int, x: Int, y: Int) = File(dir, "$z/$x/$y.png")

    /** The tile if it is already in memory; null otherwise (ask for it with [want]). */
    fun peek(z: Int, x: Int, y: Int): ImageBitmap? = memory.get(TileMath.key(z, x, y))

    /** Loads the tile from storage, or downloads it, in the background. Asking again while it is on its way does nothing. */
    fun want(z: Int, x: Int, y: Int) {
        val k = TileMath.key(z, x, y)
        if (memory.get(k) != null) return
        if (System.currentTimeMillis() - (failedAt[k] ?: 0L) < RETRY_MS) return
        if (!inflight.add(k)) return
        pool.execute {
            try {
                val img = decode(file(z, x, y)) ?: if (download(z, x, y)) decode(file(z, x, y)) else null
                if (img != null) { memory.put(k, img); _version.value++ } else failedAt[k] = System.currentTimeMillis()
            } finally { inflight.remove(k) }
        }
    }

    private fun decode(f: File): ImageBitmap? =
        if (!f.exists()) null else runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull().also { if (it == null) f.delete() }

    /** Downloads one tile into storage, unless it is already there. True when the file exists afterwards. */
    fun download(z: Int, x: Int, y: Int): Boolean {
        val f = file(z, x, y)
        if (f.exists()) return true
        return runCatching {
            val c = URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection() as HttpURLConnection
            c.connectTimeout = 8_000; c.readTimeout = 8_000
            c.setRequestProperty("User-Agent", "CarLauncher/1.0 (head unit launcher; cached tiles)")
            try {
                if (c.responseCode != 200) return@runCatching false
                f.parentFile?.mkdirs()
                val tmp = File(f.path + ".part")
                c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                tmp.renameTo(f)
            } finally { c.disconnect() }
        }.getOrDefault(false)
    }

    /** How many tiles are stored and how many megabytes they take. */
    fun usage(): Pair<Int, Long> {
        var n = 0; var bytes = 0L
        dir.walkTopDown().forEach { if (it.isFile && it.extension == "png") { n++; bytes += it.length() } }
        return n to bytes / 1_048_576L
    }

    fun clear() { dir.deleteRecursively(); memory.evictAll(); failedAt.clear(); _version.value++ }

    companion object {
        private const val RETRY_MS = 30_000L

        /** The area to keep for offline use: every zoom from wide to street level, [radiusM] around the point. */
        fun tilesFor(lat: Double, lon: Double, radiusM: Double): List<Triple<Int, Int, Int>> =
            (11..15).flatMap { z -> TileMath.tilesAround(lat, lon, radiusM, z).map { (x, y) -> Triple(z, x, y) } }

        /** A safety limit: OpenStreetMap asks that its servers are not used for huge bulk downloads. */
        const val MAX_TILES = 2500
    }
}

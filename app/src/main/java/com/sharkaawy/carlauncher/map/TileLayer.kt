package com.sharkaawy.carlauncher.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Decoded tiles ready to draw. Tiles are loaded in the background as the map asks for them and the oldest ones are
 * dropped, so a long drive does not fill the memory of a small head unit.
 */
class TileLayer(private val source: TileSource, private val scope: CoroutineScope) {
    val minZoom get() = source.minZoom
    val maxZoom get() = source.maxZoom

    /** Read by the map while drawing: a new entry redraws it. */
    val images = mutableStateMapOf<TileId, ImageBitmap>()
    private val pending = HashSet<TileId>()
    private var wanted: Set<TileId> = emptySet()
    /** The wanted tiles and the coarser ones that may stand in for them; none of these are dropped. */
    private var keep: Set<TileId> = emptySet()
    private val standInTried = java.util.concurrent.ConcurrentHashMap.newKeySet<TileId>()

    /** The tiles the map shows right now. Anything missing is fetched; things no longer needed are dropped later. */
    fun request(tiles: List<TileId>) {
        wanted = tiles.toSet()
        keep = wanted + wanted.flatMap { t -> (1..MAX_UP).mapNotNull { up -> standIn(t, up, 256)?.parent } }
        for (t in tiles) {
            if (t in images || !pending.add(t)) continue
            scope.launch(Dispatchers.IO) {
                val image = source.load(t)?.let { decode(it) }
                // Not available (no connection, nothing saved): look for the saved tiles above it to draw blurrily instead.
                val coarser = if (image != null) emptyMap() else loadStandIns(t)
                withContext(Dispatchers.Main) {
                    pending.remove(t)
                    if (image != null) images[t] = image
                    for ((id, bitmap) in coarser) images.putIfAbsent(id, bitmap)
                    trim()
                }
            }
        }
    }

    private fun loadStandIns(t: TileId): Map<TileId, ImageBitmap> {
        val found = mutableMapOf<TileId, ImageBitmap>()
        for (up in 1..MAX_UP) {
            val parent = standIn(t, up, 256)?.parent ?: break
            if (!standInTried.add(parent)) continue
            source.loadCached(parent)?.let { decode(it) }?.let { found[parent] = it }
        }
        return found
    }

    /** What to draw for [t] when its own picture is missing: a coarser tile and the square of it that covers [t]. */
    fun standInFor(t: TileId): Pair<ImageBitmap, StandIn>? {
        for (up in 1..MAX_UP) {
            val image = standIn(t, up, 256)?.parent?.let { images[it] } ?: continue
            val s = standIn(t, up, image.width) ?: continue
            return image to s
        }
        return null
    }

    private fun decode(bytes: ByteArray): ImageBitmap? = runCatching {
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 } // half the memory of 32-bit
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }.getOrNull()

    private fun trim() {
        if (images.size <= MAX_TILES) return
        for (t in images.keys.toList()) {
            if (images.size <= MAX_TILES) break
            if (t !in keep) { images.remove(t); standInTried.remove(t) }
        }
    }

    fun close() = source.close()

    private companion object { const val MAX_TILES = 60; const val MAX_UP = 3 }
}

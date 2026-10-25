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

    /** The tiles the map shows right now. Anything missing is fetched; things no longer needed are dropped later. */
    fun request(tiles: List<TileId>) {
        wanted = tiles.toSet()
        for (t in tiles) {
            if (t in images || !pending.add(t)) continue
            scope.launch(Dispatchers.IO) {
                val image = source.load(t)?.let { decode(it) }
                withContext(Dispatchers.Main) {
                    pending.remove(t)
                    if (image != null) images[t] = image
                    trim()
                }
            }
        }
    }

    private fun decode(bytes: ByteArray): ImageBitmap? = runCatching {
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 } // half the memory of 32-bit
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }.getOrNull()

    private fun trim() {
        if (images.size <= MAX_TILES) return
        for (t in images.keys.toList()) {
            if (images.size <= MAX_TILES) break
            if (t !in wanted) images.remove(t)
        }
    }

    fun close() = source.close()

    private companion object { const val MAX_TILES = 40 }
}

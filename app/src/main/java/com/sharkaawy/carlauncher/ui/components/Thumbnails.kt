package com.sharkaawy.carlauncher.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

private val cache = LruCache<String, ImageBitmap>(60)
private val frames = LruCache<String, ImageBitmap>(40)

/** A small picture from the internet, loaded once and remembered; null until it arrives (or if it never does). */
@Composable
fun rememberThumbnail(url: String?): ImageBitmap? {
    val image by produceState(url?.let { cache.get(it) }, url) {
        if (url == null || cache.get(url) != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = URL(url).openStream().use { it.readBytes() }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, null)?.asImageBitmap()
            }.getOrNull()
        }?.also { cache.put(url, it) }
    }
    return image
}

/** A picture taken from a video file on the unit (one second in), loaded once and remembered; null until it is ready (or if the file gives none). */
@Composable
fun rememberVideoFrame(path: String): ImageBitmap? {
    val image by produceState(frames.get(path), path) {
        if (frames.get(path) != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(path)
                    val frame = r.getFrameAtTime(1_000_000L) ?: r.getFrameAtTime(0L)
                    frame?.let { Bitmap.createScaledBitmap(it, 320, (320f * it.height / it.width).toInt().coerceAtLeast(1), true).asImageBitmap() }
                } finally { runCatching { r.release() } }
            }.getOrNull()
        }?.also { frames.put(path, it) }
    }
    return image
}

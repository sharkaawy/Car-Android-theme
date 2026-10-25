package com.sharkaawy.carlauncher.ui.components

import android.graphics.BitmapFactory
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

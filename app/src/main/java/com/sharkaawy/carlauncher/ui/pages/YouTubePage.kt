package com.sharkaawy.carlauncher.ui.pages

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.SearchProblem
import com.sharkaawy.carlauncher.data.SearchResult
import com.sharkaawy.carlauncher.data.Video
import com.sharkaawy.carlauncher.data.YouTubeApi
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.ui.components.rememberThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Search {
    data object Idle : Search
    data object Loading : Search
    data class Done(val videos: List<Video>) : Search
    data class Failed(val problem: SearchProblem, val detail: String?) : Search
}

/** Search YouTube and play the video right here, beside the results. Needs internet and a (free) YouTube API key. */
@Composable
fun YouTubePage(vm: CarCore, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    val key by vm.youtubeKey.collectAsStateWithLifecycle()
    val history by vm.youtubeHistory.collectAsStateWithLifecycle()
    val block by vm.blockVideoMoving.collectAsStateWithLifecycle()
    val speed by vm.speedKmh.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf<Search>(Search.Idle) }
    var playing by remember { mutableStateOf<Video?>(null) }
    // One player that moves between the small slot and the full screen without restarting the video.
    val player = remember { movableContentOf { id: String -> YouTubePlayer(id, Modifier.fillMaxSize()) } }

    fun run(q: String) {
        val text = q.trim()
        if (text.isEmpty()) return
        query = text
        vm.rememberSearch(text)
        search = Search.Loading
        scope.launch {
            val result = withContext(Dispatchers.IO) { vm.appIdentity.let { (pkg, sha1) -> YouTubeApi.search(text, key, pkg, sha1.ifEmpty { null }) } }
            search = when (result) {
                is SearchResult.Found -> Search.Done(result.videos)
                is SearchResult.Failed -> Search.Failed(result.problem, result.detail)
            }
        }
    }

    val video = playing
    val blocked = block && (speed ?: 0f) >= BLOCK_KMH
    if (fullscreen && video != null) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (blocked) {
                Text(stringResource(R.string.yt_blocked), color = Warn, fontSize = 22.sp, modifier = Modifier.align(Alignment.Center).padding(32.dp))
            } else {
                player(video.id)
            }
            GlassChip(true, { onFullscreen(false) }, Modifier.align(Alignment.TopStart).padding(12.dp)) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.FullscreenExit, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    Text(stringResource(R.string.yt_exit_fullscreen), fontSize = 18.sp, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
        return
    }

    Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (key == null) {
                KeySetup(vm)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    query, { query = it }, Modifier.weight(1f), singleLine = true,
                    label = { Text(stringResource(R.string.yt_search_hint)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { run(query) }),
                )
                GlassChip(true, { run(query) }) {
                    Icon(Icons.Rounded.Search, stringResource(R.string.yt_search), Modifier.padding(horizontal = 22.dp, vertical = 14.dp).size(32.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
            when (val s = search) {
                Search.Idle -> {
                    if (history.isNotEmpty()) {
                        Text(stringResource(R.string.yt_recent), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            history.forEach { h -> GlassChip(false, { run(h) }) { Text(h, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp), maxLines = 1) } }
                        }
                    }
                }
                Search.Loading -> Text(stringResource(R.string.yt_searching), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 18.sp)
                is Search.Failed -> Text(
                    stringResource(
                        when (s.problem) {
                            SearchProblem.NO_KEY -> R.string.yt_err_no_key
                            SearchProblem.OFFLINE -> R.string.yt_err_offline
                            SearchProblem.QUOTA -> R.string.yt_err_quota
                            SearchProblem.BAD_KEY -> R.string.yt_err_bad_key
                            SearchProblem.NOT_ENABLED -> R.string.yt_err_not_enabled
                            SearchProblem.RESTRICTED -> R.string.yt_err_restricted
                            SearchProblem.OTHER -> R.string.yt_err_other
                        },
                    ) + (if (s.problem != SearchProblem.OFFLINE && s.problem != SearchProblem.NO_KEY && s.detail != null) "\n(${s.detail.take(220)})" else ""),
                    color = Warn, fontSize = 17.sp,
                )
                is Search.Done -> if (s.videos.isEmpty()) {
                    Text(stringResource(R.string.yt_no_results), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 18.sp)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(s.videos, key = { it.id }) { v ->
                            VideoRow(v, selected = v.id == playing?.id) {
                                vm.pauseForVideo()
                                playing = v
                            }
                        }
                    }
                }
            }
        }

        Column(Modifier.weight(1.35f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Not Glass: clipping or blurring the layer under a WebView can turn its video black (sound but no picture).
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), contentAlignment = Alignment.Center) {
                when {
                    video == null -> Text(stringResource(R.string.yt_pick), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 20.sp)
                    blocked -> Text(stringResource(R.string.yt_blocked), color = Warn, fontSize = 20.sp, modifier = Modifier.padding(24.dp))
                    else -> player(video.id)
                }
            }
            if (video != null) {
                Text(video.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(video.channel, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                val context = LocalContext.current
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassChip(true, { onFullscreen(true) }) {
                        Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Fullscreen, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            Text(stringResource(R.string.yt_fullscreen), fontSize = 18.sp, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                    GlassChip(false, { playing = null }) { Text(stringResource(R.string.yt_close), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) }
                    // If the embedded player refuses a video (the owner blocked embedding), it can still be opened in YouTube.
                    GlassChip(false, {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${video.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Text(stringResource(R.string.yt_open_youtube), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) }
                }
            }
        }
    }
}

private const val BLOCK_KMH = 5f

@Composable
private fun VideoRow(v: Video, selected: Boolean, onClick: () -> Unit) {
    val thumb = rememberThumbnail(v.thumb)
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(150.dp).height(84.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.35f))) {
                if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f)) {
                Text(v.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(v.channel, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun KeySetup(vm: CarCore) {
    var key by remember { mutableStateOf("") }
    var notFound by remember { mutableStateOf(false) }
    Text(stringResource(R.string.yt_setup_title), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.yt_setup_steps), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.yt_key_label)) })
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassChip(true, { if (key.isNotBlank()) vm.setYoutubeKey(key) }) {
            Text(stringResource(R.string.yt_key_save), fontSize = 18.sp, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
        }
        GlassChip(false, { notFound = !vm.importYoutubeKey() }) {
            Text(stringResource(R.string.yt_key_import), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
        }
    }
    if (notFound) Text(stringResource(R.string.yt_key_import_missing), color = Warn, fontSize = 14.sp)
}

/**
 * The official YouTube embedded player inside a WebView. Playback is the YouTube player itself (its own controls,
 * ads and quality choice); this page only supplies the search and the layout. The page we load needs an https origin
 * or YouTube refuses with "error 153", which is why it is loaded with a base URL.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubePlayer(videoId: String, modifier: Modifier) {
    val context = LocalContext.current
    var variant by remember { mutableIntStateOf(0) }
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            setBackgroundColor(AndroidColor.BLACK)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            webChromeClient = WebChromeClient()
            // The video stays on this page: nothing inside it may navigate the page away.
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
            }
        }
    }
    DisposableEffect(Unit) { onDispose { web.destroy() } }
    LaunchedEffect(videoId, variant) {
        web.loadDataWithBaseURL(playerBase(variant), playerHtml(videoId, variant), "text/html", "utf-8", null)
    }
    Box(modifier) {
        AndroidView({ web }, Modifier.fillMaxSize())
        // Some units/WebViews are picky about the page origin: a tap tries the next way of loading the player.
        GlassChip(false, { variant = (variant + 1) % 3 }, Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            Text(stringResource(R.string.yt_retry), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
}

private fun playerBase(variant: Int) = if (variant == 1) "https://www.youtube.com/" else "https://com.sharkaawy.carlauncher/"

private fun playerHtml(id: String, variant: Int): String {
    val host = if (variant == 2) "www.youtube-nocookie.com" else "www.youtube.com"
    return """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{border:0;width:100%;height:100%}</style></head>
<body><iframe src="https://$host/embed/$id?autoplay=1&playsinline=1&rel=0&modestbranding=1&fs=0" referrerpolicy="strict-origin-when-cross-origin"
allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe></body></html>"""
}

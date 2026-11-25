package com.sharkaawy.carlauncher.ui.pages

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.sharkaawy.carlauncher.ui.components.rememberVideoFrame
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PlayCircle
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.sharkaawy.carlauncher.media.LocalVideos
import com.sharkaawy.carlauncher.media.Storage
import java.io.File
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.ui.components.rememberThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Search {
    data object Idle : Search
    data object Loading : Search
    data class Done(val videos: List<Video>) : Search
    data class Failed(val problem: SearchProblem, val detail: String?) : Search
}

/** Search YouTube and play the video right here, beside the results. Needs internet and a (free) YouTube API key. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun YouTubePage(vm: CarCore, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    val key by vm.youtubeKey.collectAsStateWithLifecycle()
    val history by vm.youtubeHistory.collectAsStateWithLifecycle()
    val block by vm.blockVideoMoving.collectAsStateWithLifecycle()
    val speed by vm.speedKmh.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val appContext = LocalContext.current.applicationContext
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    // Searching or picking a video is the end of typing: put the keyboard away so the results and the video can be seen.
    fun hideKeyboard() { keyboard?.hide(); focus.clearFocus() }

    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf<Search>(Search.Idle) }
    var playing by remember { mutableStateOf<Video?>(null) }
    val video = playing
    // Another way of loading the player, for units where the first one shows nothing; resets for every new video.
    var variant by remember(video?.id) { mutableIntStateOf(DEFAULT_PLAYER_MODE) }
    // What the WebView says about itself (version, load errors): the first thing to look at when the picture is black.
    var playerStatus by remember(video?.id, variant) { mutableStateOf("") }

    fun run(q: String) {
        val text = q.trim()
        if (text.isEmpty()) return
        query = text
        hideKeyboard()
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

    val blocked = block && (speed ?: 0f) >= BLOCK_KMH
    // The page has two sources: YouTube (needs internet and a key) and the videos stored on the unit or a USB stick (need nothing).
    var source by rememberSaveable { mutableIntStateOf(0) }
    var local by remember { mutableStateOf<File?>(null) }
    // The third source: a direct video link, an IPTV channel or an Internet Archive film (the unit's own player), or a Dailymotion video (its embedded player).
    var stream by remember { mutableStateOf<StreamItem?>(null) }
    var embed by remember { mutableStateOf<EmbedItem?>(null) }
    var channels by remember { mutableStateOf<List<com.sharkaawy.carlauncher.data.Channel>>(emptyList()) }
    var localList by remember { mutableStateOf<List<File>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    fun rescan() {
        scanning = true
        scope.launch {
            localList = withContext(Dispatchers.IO) {
                LocalVideos.scan(
                    Storage.roots(File("/storage"), android.os.Environment.getExternalStorageDirectory()) +
                        listOfNotNull(appContext.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)),
                )
            }
            scanning = false
        }
    }
    LaunchedEffect(source) { hideKeyboard(); if (source == 1 && localList.isEmpty()) rescan() }
    fun playLocal(f: File) {
        hideKeyboard()
        vm.pauseForVideo()
        playing = null
        stream = null
        embed = null
        local = f
    }
    fun playStream(item: StreamItem) {
        hideKeyboard()
        vm.pauseForVideo()
        playing = null
        local = null
        embed = null
        stream = item
    }
    fun playEmbed(item: EmbedItem) {
        hideKeyboard()
        vm.pauseForVideo()
        playing = null
        local = null
        stream = null
        embed = item
    }
    fun playYoutube(id: String) {
        hideKeyboard()
        vm.pauseForVideo()
        local = null
        stream = null
        embed = null
        playing = Video(id, "YouTube", "", null)
    }
    /** Next / previous channel of the IPTV list. */
    fun stepChannel(by: Int) {
        val i = stream?.channel ?: return
        if (channels.isEmpty()) return
        val n = (i + by + channels.size) % channels.size
        channels[n].let { playStream(StreamItem(it.url, it.name, n)) }
    }
    fun playLocalStep(by: Int) {
        val i = localList.indexOf(local)
        if (localList.isNotEmpty()) playLocal(localList[(if (i < 0) 0 else (i + by + localList.size) % localList.size)])
    }
    // No video, no full screen: otherwise the side rail would stay hidden with nothing to exit from.
    val nothingPlaying = video == null && local == null && stream == null && embed == null
    LaunchedEffect(nothingPlaying) { if (nothingPlaying) onFullscreen(false) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val padH = 24.dp
    val padV = 8.dp
    val gap = 20.dp
    // Where the small player sits: over the 16:9 slot at the top of the right-hand column (weights 1 and 1.35).
    val rightW = (maxWidth - padH * 2 - gap) * (1.35f / 2.35f)
    val leftW = maxWidth - padH * 2 - gap - rightW
    // As wide as the column allows, but never so tall that the title and the buttons under it are pushed off the screen.
    val slotW = minOf(rightW, (maxHeight - padV * 2 - 150.dp).coerceAtLeast(160.dp) * (16f / 9f))
    if (!fullscreen) Row(Modifier.fillMaxSize().padding(horizontal = padH, vertical = padV), horizontalArrangement = Arrangement.spacedBy(gap)) {
        Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SourceTabs(source) { source = it }
            if (source == 1) {
                DeviceVideos(vm, localList, scanning, local, ::playLocal) { rescan() }
                return@Column
            }
            if (source == 2) {
                WebVideoPanel(channels, { channels = it }, stream?.url ?: embed?.url, ::playStream, ::playEmbed, ::playYoutube, ::hideKeyboard)
                return@Column
            }
            if (key == null) {
                KeySetup(vm)
                return@Column
            }
            SearchBar(query, { query = it }, { run(query) })
            when (val s = search) {
                Search.Idle -> {
                    if (history.isNotEmpty()) {
                        Text(stringResource(R.string.yt_recent), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            history.forEach { h -> GlassChip(false, { run(h) }) { Text(h, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp), maxLines = 1) } }
                        }
                    }
                    EmptyHint(Icons.Rounded.SmartDisplay, stringResource(R.string.yt_idle_hint), Modifier.weight(1f).fillMaxWidth())
                    Text(stringResource(R.string.yt_offline_note), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                Search.Loading -> EmptyHint(Icons.Rounded.Search, stringResource(R.string.yt_searching), Modifier.weight(1f).fillMaxWidth())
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
                    EmptyHint(Icons.Rounded.Search, stringResource(R.string.yt_no_results), Modifier.weight(1f).fillMaxWidth())
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(s.videos, key = { it.id }) { v ->
                            VideoRow(v, selected = v.id == playing?.id) {
                                hideKeyboard()
                                vm.pauseForVideo()
                                local = null
                                stream = null
                                embed = null
                                playing = v
                            }
                        }
                    }
                }
            }
        }

        Column(Modifier.weight(1.35f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The empty 16:9 slot; the player itself is drawn over it below, so it never has to move between parents.
            Box(Modifier.width(slotW).aspectRatio(16f / 9f).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                if (nothingPlaying) EmptyHint(Icons.Rounded.PlayCircle, stringResource(when (source) { 1 -> R.string.yt_pick_local; 2 -> R.string.web_pick; else -> R.string.yt_pick }), Modifier.fillMaxWidth())
            }
            // Title and buttons scroll if the screen is too short for them, so nothing is ever cut off.
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val context = LocalContext.current
                if (video != null) {
                    Text(video.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(video.channel, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    if (playerStatus.isNotEmpty()) Text(playerStatus, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                } else if (stream != null || embed != null) {
                    Text(stream?.title ?: embed?.title.orEmpty(), fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                } else if (local != null) {
                    Text(LocalVideos.titleOf(local!!.name), fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(local!!.parentFile?.name.orEmpty(), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                if (!nothingPlaying) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionChip(Icons.Rounded.Fullscreen, stringResource(R.string.yt_fullscreen), true) { onFullscreen(true) }
                    ActionChip(Icons.Rounded.Close, stringResource(R.string.yt_close), false) { playing = null; local = null; stream = null; embed = null }
                    // A video of another site can be opened on the site itself (when its stream will not play here).
                    (stream?.page ?: embed?.page)?.let { page ->
                        ActionChip(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.web_open_site), false) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                    }
                    // If the embedded player refuses a video (the owner blocked embedding), it can still be opened in YouTube.
                    if (video != null) ActionChip(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.yt_open_youtube), false) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${video.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
            }
        }
    }

    if (!nothingPlaying) {
        // The same node is used small and full screen (only its size changes), so the video keeps playing across the switch.
        // Plain black background, no Glass: a clipped or blurred layer under a WebView can turn its video black.
        val frame = if (fullscreen) Modifier.fillMaxSize() else Modifier.offset(x = padH + leftW + gap, y = padV).width(slotW).aspectRatio(16f / 9f)
        Box(frame.background(Color.Black)) {
            if (blocked) {
                Text(stringResource(R.string.yt_blocked), color = Warn, fontSize = 20.sp, modifier = Modifier.align(Alignment.Center).padding(24.dp))
            } else if (video != null) {
                YouTubePlayer(video.id, variant, Modifier.fillMaxSize()) { playerStatus = it }
            } else if (stream != null) {
                val s = stream!!
                VideoViewPlayer(s.url, Modifier.fillMaxSize(), showSkip = s.channel != null, onPrevious = { stepChannel(-1) }, onNext = { stepChannel(1) }, onEnded = { stepChannel(1) }, headers = s.referer?.let { mapOf("Referer" to it) } ?: emptyMap())
            } else if (embed != null) {
                EmbedPlayer(embed!!.url, Modifier.fillMaxSize())
            } else local?.let { f ->
                LocalVideoPlayer(f, Modifier.fillMaxSize(), onPrevious = { playLocalStep(-1) }, onNext = { playLocalStep(1) }, onEnded = { playLocalStep(1) })
            }
            Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!fullscreen) {
                    GlassChip(false, { onFullscreen(true) }) {
                        Icon(Icons.Rounded.Fullscreen, stringResource(R.string.yt_fullscreen), Modifier.padding(8.dp).size(28.dp))
                    }
                }
                // Some units/WebViews are picky about how the player is loaded: a tap tries the next way.
                if (video != null) GlassChip(false, { variant = (variant + 1) % PLAYER_MODES }) {
                    Text(stringResource(R.string.yt_retry) + " ${variant + 1}/$PLAYER_MODES", fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
            if (fullscreen) {
                GlassChip(true, { onFullscreen(false) }, Modifier.align(Alignment.TopStart).padding(8.dp)) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.FullscreenExit, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        Text(stringResource(R.string.yt_exit_fullscreen), fontSize = 18.sp, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }
    }
}

/** The videos found on the unit's storage and USB sticks, to pick one from. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.DeviceVideos(vm: CarCore, videos: List<File>, scanning: Boolean, selected: File?, onPick: (File) -> Unit, onRescan: () -> Unit) {
    var receiving by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            if (scanning) stringResource(R.string.yt_local_scanning) else stringResource(R.string.yt_local_count, videos.size),
            Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, maxLines = 1,
        )
        ActionChip(Icons.Rounded.Smartphone, stringResource(R.string.recv_from_phone), receiving) { receiving = !receiving }
        ActionChip(Icons.Rounded.Refresh, stringResource(R.string.yt_local_refresh), false, onRescan)
    }
    if (receiving) {
        // Closing the panel stops the receiver; the list is refreshed so what arrived shows up at once.
        Column(Modifier.verticalScroll(rememberScrollState())) { ReceivePanel(vm) { onRescan() } }
        return
    }
    when {
        scanning -> EmptyHint(Icons.Rounded.VideoLibrary, stringResource(R.string.yt_local_scanning), Modifier.weight(1f).fillMaxWidth())
        videos.isEmpty() -> EmptyHint(Icons.Rounded.VideoLibrary, stringResource(R.string.yt_local_none), Modifier.weight(1f).fillMaxWidth())
        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(videos, key = { it.absolutePath }) { f ->
                val frame = rememberVideoFrame(f.absolutePath)
                ResultCard(
                    thumb = frame, title = LocalVideos.titleOf(f.name),
                    subtitle = (f.parentFile?.name.orEmpty()) + " · " + "%.0f MB".format(f.length() / 1_048_576.0),
                    selected = f == selected, onClick = { onPick(f) },
                )
            }
        }
    }
}

private const val BLOCK_KMH = 5f

@Composable
private fun VideoRow(v: Video, selected: Boolean, onClick: () -> Unit) =
    ResultCard(rememberThumbnail(v.thumb), v.title, v.channel, selected, onClick)

/** One result, for a YouTube video or a file on the unit: a big picture, the title (up to three lines) and a line under it. */
@Composable
internal fun ResultCard(thumb: androidx.compose.ui.graphics.ImageBitmap?, title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().background(if (selected) primary.copy(alpha = 0.22f) else Color.Transparent).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(176.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
                if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(Icons.Rounded.PlayCircle, null, Modifier.size(36.dp), tint = Color.White.copy(alpha = 0.45f))
                if (selected) Box(Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(50)).background(primary).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(subtitle, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The two sources side by side: YouTube and the videos on the unit. */
@Composable
private fun SourceTabs(source: Int, onPick: (Int) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(26.dp)) {
        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Icons.Rounded.SmartDisplay to R.string.yt_tab_youtube, Icons.Rounded.VideoLibrary to R.string.yt_tab_device, WebTabIcon to R.string.yt_tab_web).forEachIndexed { i, (icon, label) ->
                val on = source == i
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) primary else Color.Transparent).clickable { onPick(i) }.padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, Modifier.size(22.dp), tint = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(label), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, maxLines = 1)
                }
            }
        }
    }
}

/** The search box: a search icon inside it, a clear button, and the Search key of the keyboard does the same as the button. */
@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onSearch: () -> Unit) {
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val search = { keyboard?.hide(); focus.clearFocus(); onSearch() }
    OutlinedTextField(
        query, onQuery, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(30.dp),
        placeholder = { Text(stringResource(R.string.yt_search_hint)) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.yt_clear)) }
                GlassChip(true, search, Modifier.padding(end = 6.dp)) {
                    Text(stringResource(R.string.yt_search), fontSize = 16.sp, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), maxLines = 1)
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() }),
    )
}

/** An icon and a line of text in the middle of an empty area: what to do, or that nothing was found. */
@Composable
private fun EmptyHint(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Icon(icon, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
        Text(text, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** A button with an icon and a short label; [primary] is the one that matters most. */
@Composable
private fun ActionChip(icon: ImageVector, label: String, primary: Boolean, onClick: () -> Unit) {
    GlassChip(primary, onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(24.dp), tint = if (primary) MaterialTheme.colorScheme.onPrimary else Color.White)
            Text(label, fontSize = 16.sp, color = if (primary) MaterialTheme.colorScheme.onPrimary else Color.White, maxLines = 1)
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
 * YouTube inside a WebView. [variant] picks how it is loaded: 0 the embed in an iframe of our own page, 1 the embed page
 * opened directly (with a Referer, or YouTube answers "error 153"), 2–4 the normal mobile YouTube page (4 and 3 also change
 * the view's layer type, for GPUs that show black video). The player
 * itself is YouTube's (its controls, ads and quality choice); this page only supplies the search and the layout.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubePlayer(videoId: String, variant: Int, modifier: Modifier, onStatus: (String) -> Unit) {
    val context = LocalContext.current
    val report by rememberUpdatedState(onStatus)
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            setBackgroundColor(AndroidColor.BLACK)
            webChromeClient = WebChromeClient()
            // The video stays on this page: only YouTube and Google addresses may load inside it.
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val host = request.url.host.orEmpty()
                    val ours = host == "com.sharkaawy.carlauncher" || listOf("youtube.com", "google.com", "youtube-nocookie.com").any { host == it || host.endsWith(".$it") }
                    return !ours
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    report(webViewInfo() + " · loaded")
                    view.evaluateJavascript(PLAYER_FILL_JS, null)
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) report(webViewInfo() + " · error ${error.errorCode} ${error.description}")
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { web.destroy() } } }
    LaunchedEffect(videoId, variant) {
        // Some GPUs in cheap head units cannot draw WebView video in a hardware layer (sound but a black picture), so the
        // later modes also change how the view is composited.
        web.setLayerType(
            when (variant) { 3 -> View.LAYER_TYPE_NONE; 4 -> View.LAYER_TYPE_SOFTWARE; else -> View.LAYER_TYPE_HARDWARE },
            null,
        )
        report(webViewInfo() + " · loading")
        when (variant) {
            0 -> web.loadDataWithBaseURL(PLAYER_ORIGIN, playerHtml(videoId), "text/html", "utf-8", null)
            1 -> web.loadUrl("https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&rel=0&fs=0", mapOf("Referer" to PLAYER_ORIGIN))
            else -> web.loadUrl("https://m.youtube.com/watch?v=$videoId")
        }
    }
    // The mobile YouTube page is a whole page (title, comments…): this keeps only the player, filling the view, small or full screen.
    // The page changes by itself (it is a single-page app), so the style is put back whenever it is missing.
    LaunchedEffect(videoId, variant) {
        if (variant < 2) return@LaunchedEffect
        while (true) { web.evaluateJavascript(PLAYER_FILL_JS, null); delay(1500) }
    }
    AndroidView({ web }, modifier)
}

/** The way of loading that works on the head unit (the third one in the "Not loading?" button). */
private const val DEFAULT_PLAYER_MODE = 2

private const val PLAYER_FILL_JS = """(function(){if(document.getElementById('cl-fill'))return;var s=document.createElement('style');s.id='cl-fill';
s.textContent='html,body{overflow:hidden!important;background:#000!important}'+
'#player-container-id,.html5-video-player{position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;max-height:none!important;z-index:2147483646!important;background:#000!important}'+
'video{width:100%!important;height:100%!important;left:0!important;top:0!important;object-fit:contain!important}';
(document.head||document.documentElement).appendChild(s);window.dispatchEvent(new Event('resize'));})();"""

/** How many ways of loading the player there are (see the "Not loading?" button). */
private const val PLAYER_MODES = 5

private fun webViewInfo(): String = "WebView " + (runCatching { WebView.getCurrentWebViewPackage()?.versionName }.getOrNull() ?: "?")

private const val PLAYER_ORIGIN = "https://com.sharkaawy.carlauncher/"

private fun playerHtml(id: String): String =
    """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{border:0;width:100%;height:100%}</style></head>
<body><iframe src="https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0&modestbranding=1&fs=0" referrerpolicy="strict-origin-when-cross-origin"
allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe></body></html>"""

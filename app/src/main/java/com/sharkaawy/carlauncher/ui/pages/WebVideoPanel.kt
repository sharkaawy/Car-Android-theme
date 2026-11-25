package com.sharkaawy.carlauncher.ui.pages

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.Channel
import com.sharkaawy.carlauncher.data.M3u
import com.sharkaawy.carlauncher.data.WebSearch
import com.sharkaawy.carlauncher.data.WebVideo
import com.sharkaawy.carlauncher.data.WebVideoApi
import com.sharkaawy.carlauncher.data.YouTubeAudio
import com.sharkaawy.carlauncher.shared.StreamLinks
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.ui.components.rememberThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A video that plays with the unit's own player: a direct link, an HLS stream, an IPTV channel (then [channel] is its place in the list). */
data class StreamItem(val url: String, val title: String, val channel: Int? = null, val page: String? = null, val referer: String? = null)

/** A video that plays inside the site's own embedded player (Dailymotion). */
data class EmbedItem(val url: String, val title: String, val page: String? = null)

private enum class Mode(val label: Int) {
    LINK(R.string.web_mode_link), IPTV(R.string.web_mode_iptv), ODYSEE(R.string.web_mode_odysee), PEERTUBE(R.string.web_mode_pt), DAILYMOTION(R.string.web_mode_dm), ARCHIVE(R.string.web_mode_archive),
}

private sealed interface Found {
    data object Idle : Found
    data object Loading : Found
    data class Done(val videos: List<WebVideo>) : Found
    data class Failed(val message: Int) : Found
}

/**
 * The "web videos" source of the video page: a direct video link (or a YouTube link), an IPTV playlist, and a search of Dailymotion and the
 * Internet Archive. [channels] is kept by the page, so the playlist survives switching tabs and the player's next/previous can walk it.
 */
@Composable
internal fun WebVideoPanel(
    channels: List<Channel>,
    onChannels: (List<Channel>) -> Unit,
    selected: String?,
    onStream: (StreamItem) -> Unit,
    onEmbed: (EmbedItem) -> Unit,
    onYoutube: (String) -> Unit,
    hideKeyboard: () -> Unit,
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Mode.entries.forEachIndexed { i, m ->
                GlassChip(mode == i, { mode = i; hideKeyboard() }) {
                    Text(
                        stringResource(m.label), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        color = if (mode == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
        }
        when (Mode.entries[mode]) {
            Mode.LINK -> LinkMode(onStream, onYoutube, hideKeyboard)
            Mode.IPTV -> IptvMode(channels, onChannels, selected, onStream, hideKeyboard)
            Mode.ODYSEE -> SiteMode(WebVideo.Site.ODYSEE, selected, onStream, onEmbed, hideKeyboard)
            Mode.PEERTUBE -> SiteMode(WebVideo.Site.PEERTUBE, selected, onStream, onEmbed, hideKeyboard)
            Mode.DAILYMOTION -> SiteMode(WebVideo.Site.DAILYMOTION, selected, onStream, onEmbed, hideKeyboard)
            Mode.ARCHIVE -> SiteMode(WebVideo.Site.ARCHIVE, selected, onStream, onEmbed, hideKeyboard)
        }
    }
}

/** A one-line box with the action button inside it (a row less than a separate button), so the list below keeps its height. */
@Composable
private fun Field(value: String, onValue: (String) -> Unit, hint: String, onGo: () -> Unit, modifier: Modifier = Modifier, goLabel: String? = null) {
    OutlinedTextField(
        value, onValue, modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(30.dp), placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (value.isNotEmpty()) IconButton(onClick = { onValue("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.yt_clear)) }
                if (goLabel != null) GlassChip(true, onGo, Modifier.padding(end = 6.dp)) {
                    Text(goLabel, fontSize = 16.sp, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onGo() }),
    )
}

@Composable
private fun Go(label: String, onClick: () -> Unit) {
    GlassChip(true, onClick) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp))
    }
}

@Composable
private fun Hint(text: String, warn: Boolean = false) =
    Text(text, fontSize = 16.sp, color = if (warn) Warn else MaterialTheme.colorScheme.onSurfaceVariant)

/** A pasted video address. A YouTube link goes to the YouTube player; anything else that is a web address is played as it is. */
@Composable
private fun LinkMode(onStream: (StreamItem) -> Unit, onYoutube: (String) -> Unit, hideKeyboard: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    fun go() {
        val url = StreamLinks.firstUrl(text) ?: text.trim()
        hideKeyboard()
        val id = YouTubeAudio.videoIdOf(url)
        when {
            id != null && ("." in url || "://" in url) -> { bad = false; onYoutube(id) }
            M3u.isStreamAddress(url) -> { bad = false; onStream(StreamItem(url, StreamLinks.titleOf(url))) }
            else -> bad = true
        }
    }
    Field(text, { text = it; bad = false }, stringResource(R.string.web_link_hint), ::go, goLabel = stringResource(R.string.web_play))
    if (bad) Hint(stringResource(R.string.web_link_bad), warn = true)
    Hint(stringResource(R.string.web_link_help))
    Text(stringResource(R.string.web_note), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The IPTV playlist: its address (kept for next time) or a file, then the channels with a filter. */
@Composable
private fun IptvMode(channels: List<Channel>, onChannels: (List<Channel>) -> Unit, selected: String?, onStream: (StreamItem) -> Unit, hideKeyboard: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("iptv", 0) }
    val store = remember { File(context.filesDir, "iptv.m3u") }
    var address by rememberSaveable { mutableStateOf(prefs.getString("address", "") ?: "") }
    var filter by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }

    fun accept(text: String) {
        val list = M3u.parse(text)
        if (list.isEmpty()) { message = R.string.web_iptv_bad; return }
        message = null
        onChannels(list)
        runCatching { store.writeText(text) }
    }
    // The playlist loaded last time is there again without asking.
    LaunchedEffect(Unit) {
        if (channels.isEmpty() && store.isFile) {
            val list = withContext(Dispatchers.IO) { runCatching { M3u.parse(store.readText()) }.getOrDefault(emptyList()) }
            if (list.isNotEmpty()) onChannels(list)
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull() }
            if (text == null) message = R.string.web_iptv_bad else accept(text)
        }
    }
    fun load() {
        val url = address.trim()
        hideKeyboard()
        if (!M3u.isStreamAddress(url)) { message = R.string.web_link_bad; return }
        prefs.edit().putString("address", url).apply()
        loading = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { WebVideoApi.fetchPlaylist(url) }
            loading = false
            val text = r.getOrNull()
            if (text == null) message = R.string.web_err_offline else accept(text)
        }
    }

    Field(address, { address = it }, stringResource(R.string.web_iptv_url), ::load, goLabel = stringResource(R.string.web_iptv_load))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassChip(false, { runCatching { pick.launch(arrayOf("*/*")) } }) {
            Text(stringResource(R.string.web_iptv_file), fontSize = 16.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
        }
        if (loading) Hint(stringResource(R.string.web_loading))
        message?.let { Hint(stringResource(it), warn = true) }
    }
    if (channels.isEmpty()) {
        if (!loading && message == null) Hint(stringResource(R.string.web_iptv_help))
        return
    }
    Field(filter, { filter = it }, stringResource(R.string.web_iptv_filter, channels.size), { hideKeyboard() })
    val shown = remember(channels, filter) { M3u.filter(channels, filter) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(shown, key = { i, c -> "$i${c.url}" }) { _, c ->
            val index = channels.indexOf(c)
            Glass(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), onClick = { hideKeyboard(); onStream(StreamItem(c.url, c.name, index)) }) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if (c.url == selected) Icons.Rounded.PlayArrow else Icons.Rounded.LiveTv, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (c.group.isNotEmpty()) Text(c.group, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** A search of Dailymotion (plays in the site's embedded player) or the Internet Archive (its film files play in the unit's player). */
@Composable
private fun SiteMode(site: WebVideo.Site, selected: String?, onStream: (StreamItem) -> Unit, onEmbed: (EmbedItem) -> Unit, hideKeyboard: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(site) { mutableStateOf("") }
    var found by remember(site) { mutableStateOf<Found>(Found.Idle) }
    var opening by remember(site) { mutableStateOf<String?>(null) }
    var openFailed by remember(site) { mutableStateOf(false) }

    fun run() {
        val q = query.trim()
        if (q.isEmpty()) return
        hideKeyboard()
        found = Found.Loading
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                when (site) {
                    WebVideo.Site.DAILYMOTION -> WebVideoApi.searchDailymotion(q)
                    WebVideo.Site.ARCHIVE -> WebVideoApi.searchArchive(q)
                    WebVideo.Site.PEERTUBE -> WebVideoApi.searchPeertube(q)
                    WebVideo.Site.ODYSEE -> WebVideoApi.searchOdysee(q)
                }
            }
            found = when (r) {
                is WebSearch.Found -> Found.Done(r.videos)
                is WebSearch.Failed -> Found.Failed(if (r.offline) R.string.web_err_offline else R.string.web_err_other)
            }
        }
    }
    // Every site's video is turned into a direct stream for the unit's own player (light, no web page). Dailymotion falls back to its
    // embedded player when its stream cannot be had.
    fun open(v: WebVideo) {
        hideKeyboard()
        opening = v.id
        openFailed = false
        scope.launch {
            var odyseePage: String? = null
            val url = withContext(Dispatchers.IO) {
                when (v.site) {
                    WebVideo.Site.DAILYMOTION -> WebVideoApi.dailymotionStream(v.id)
                    WebVideo.Site.ARCHIVE -> WebVideoApi.archiveStream(v.id)
                    WebVideo.Site.PEERTUBE -> WebVideoApi.peertubeStream(v.id)
                    WebVideo.Site.ODYSEE -> WebVideoApi.odyseePlay(v.id).also { odyseePage = it.second }.first
                }
            }
            opening = null
            val page = when (v.site) {
                WebVideo.Site.DAILYMOTION -> "https://www.dailymotion.com/video/${v.id}"
                WebVideo.Site.ARCHIVE -> "https://archive.org/details/${v.id}"
                WebVideo.Site.PEERTUBE -> "https://${v.id.substringBefore('|')}/videos/watch/${v.id.substringAfter('|')}"
                WebVideo.Site.ODYSEE -> odyseePage ?: "https://odysee.com"
            }
            when {
                url != null -> onStream(StreamItem(url, v.title, page = page, referer = if (v.site == WebVideo.Site.DAILYMOTION) "https://www.dailymotion.com/" else null))
                v.site == WebVideo.Site.DAILYMOTION -> onEmbed(EmbedItem(WebVideoApi.dailymotionEmbed(v.id), v.title, page))
                // Odysee's own embedded player is the fallback when no stream address answered (it is a web page, so heavier).
                v.site == WebVideo.Site.ODYSEE && odyseePage != null -> onEmbed(EmbedItem(page.replace("https://odysee.com/", "https://odysee.com/\$/embed/"), v.title, page))
                else -> openFailed = true
            }
        }
    }

    Field(query, { query = it }, stringResource(when (site) { WebVideo.Site.DAILYMOTION -> R.string.web_dm_hint; WebVideo.Site.ARCHIVE -> R.string.web_archive_hint; WebVideo.Site.PEERTUBE -> R.string.web_pt_hint; WebVideo.Site.ODYSEE -> R.string.web_odysee_hint }), ::run, goLabel = stringResource(R.string.yt_search))
    if (openFailed) Hint(stringResource(R.string.web_none), warn = true)
    if (opening != null) Hint(stringResource(R.string.web_loading))
    when (val f = found) {
        Found.Idle -> Hint(stringResource(when (site) { WebVideo.Site.DAILYMOTION -> R.string.web_dm_idle; WebVideo.Site.ARCHIVE -> R.string.web_archive_idle; WebVideo.Site.PEERTUBE -> R.string.web_pt_idle; WebVideo.Site.ODYSEE -> R.string.web_odysee_idle }))
        Found.Loading -> Hint(stringResource(R.string.yt_searching))
        is Found.Failed -> Hint(stringResource(f.message), warn = true)
        is Found.Done -> if (f.videos.isEmpty()) Hint(stringResource(R.string.web_no_results)) else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(f.videos, key = { _, v -> v.id }) { _, v ->
                val length = if (v.durationSec > 0) " · " + String.format(java.util.Locale.US, "%d:%02d", v.durationSec / 60, v.durationSec % 60) else ""
                ResultCard(rememberThumbnail(v.thumb), v.title, v.author + length, selected == v.id) { open(v) }
            }
        }
    }
}

/**
 * Dailymotion's own embedded player in a WebView. Only Dailymotion's addresses may load inside it (the video stays on its page),
 * and it does not start by itself if the unit's WebView insists on a tap.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun EmbedPlayer(url: String, modifier: Modifier) {
    val context = LocalContext.current
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            setBackgroundColor(AndroidColor.BLACK)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val host = request.url.host.orEmpty()
                    val ours = listOf("dailymotion.com", "dmcdn.net", "odysee.com", "odycdn.com").any { host == it || host.endsWith(".$it") }
                    return !ours
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { web.destroy() } } }
    LaunchedEffect(url) { web.loadUrl(url) }
    AndroidView({ web }, modifier)
}

internal val WebTabIcon = Icons.Rounded.Public

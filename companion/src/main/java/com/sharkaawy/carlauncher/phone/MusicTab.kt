package com.sharkaawy.carlauncher.phone

import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** A set of songs shown as one row in the albums / artists / folders tabs. */
private data class MusicGroup(val key: String, val title: String, val sub: String, val songs: List<Hub.PhoneSong>)

private val Gold = Color(0xFFE3A55C)

/**
 * The player page: a music player for the songs on the phone (songs, albums, artists, folders), a mini player at the bottom that opens
 * into the full player, a ⋮ menu on every song to send it to the screen, and the "Screen" tab with the remote for the screen's own player.
 */
@Composable
internal fun PlayerTab() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val audioPermission = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE
    var allowed by remember { mutableStateOf(androidx.core.content.ContextCompat.checkSelfPermission(context, audioPermission) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    val askAudio = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> allowed = ok; if (ok) Hub.loadSongs() }
    val songs by Hub.songs.collectAsStateWithLifecycle()
    val local by Hub.local.collectAsStateWithLifecycle()
    val allSongs by Hub.allSongs.collectAsStateWithLifecycle()
    val chosenFolders by Hub.musicFolders.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(allowed) { if (allowed && allSongs.isEmpty()) Hub.loadSongs() }
    // The position of the song playing here moves while the page is open.
    LaunchedEffect(local.songId) { while (local.songId != null) { Hub.refreshLocal(); kotlinx.coroutines.delay(500) } }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf<String?>(null) }
    var full by remember { mutableStateOf(false) }
    val unknown = stringResource(R.string.pm_unknown)
    val countFmt = stringResource(R.string.pm_count)

    val albums = remember(songs, unknown, countFmt) {
        songs.groupBy { it.album.ifEmpty { unknown } }.map { (k, v) -> MusicGroup(k, k, v.map { it.artist }.filter { it.isNotEmpty() }.distinct().take(2).joinToString(", ").let { a -> if (a.isEmpty()) countFmt.format(v.size) else "$a · ${countFmt.format(v.size)}" }, v) }
            .sortedBy { it.title.lowercase() }
    }
    val artists = remember(songs, unknown, countFmt) {
        songs.groupBy { it.artist.ifEmpty { unknown } }.map { (k, v) -> MusicGroup(k, k, countFmt.format(v.size), v) }.sortedBy { it.title.lowercase() }
    }
    val folders = remember(songs, countFmt) {
        songs.groupBy { it.folder }.map { (k, v) -> MusicGroup(k, v.first().folderName.ifEmpty { "/" }, countFmt.format(v.size) + " · " + k, v) }.sortedBy { it.title.lowercase() }
    }
    fun groupsOf(page: Int) = when (page) { 1 -> albums; 2 -> artists; 3 -> folders; else -> emptyList() }
    val openGroup = groupsOf(tab).firstOrNull { it.key == open }
    // The tabs follow a swipe left or right; a tapped tab slides the pages over.
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = tab) { 5 }
    val pagerScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { p -> if (p != tab) { tab = p; open = null; if (p != 0) query = null } }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (openGroup != null) {
                IconButton({ open = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.pm_back)) }
                Text(openGroup.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            } else {
                Text(stringResource(R.string.tab_player), fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            if (allowed && tab != 4) IconButton({ picking = true }) { Icon(Icons.Rounded.FolderOpen, stringResource(R.string.pm_choose_folders)) }
            if (tab == 0 && allowed) IconButton({ query = if (query == null) "" else null }) {
                Icon(if (query == null) Icons.Rounded.Search else Icons.Rounded.Close, stringResource(R.string.pm_search))
            }
        }
        ScrollableTabRow(tab, Modifier.fillMaxWidth(), containerColor = Color.Transparent, edgePadding = 0.dp) {
            listOf(R.string.pm_songs, R.string.pm_albums, R.string.pm_artists, R.string.pm_folders, R.string.pm_screen).forEachIndexed { i, label ->
                Tab(tab == i, { tab = i; open = null; if (i != 0) query = null; pagerScope.launch { pager.animateScrollToPage(i) } }, text = { Text(stringResource(label), maxLines = 1, fontSize = 15.sp) }, selectedContentColor = Gold)
            }
        }
        // Songs play on the phone either way; sending them to the screen needs it activated.
        val licensed by Hub.licensed.collectAsStateWithLifecycle()
        if (!licensed && tab != 4) Box(Modifier.padding(top = 6.dp)) { LockedNote(R.string.lock_player_note) }
        if (tab == 0 && query != null) {
            OutlinedTextField(query.orEmpty(), { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(stringResource(R.string.pm_search)) })
        }
        androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 0, verticalAlignment = Alignment.Top) { page ->
        val pageGroups = groupsOf(page)
        val pageOpen = if (page == tab) openGroup else null
        Box(Modifier.fillMaxSize().padding(top = 6.dp)) {
            when {
                page == 4 -> ScreenRemote()
                !allowed -> Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.pm_permission), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button({ askAudio.launch(audioPermission) }) { Text(stringResource(R.string.pm_allow)) }
                    }
                }
                chosenFolders.isEmpty() -> Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.pm_choose_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button({ picking = true }) { Text(stringResource(R.string.pm_choose_folders)) }
                    }
                }
                songs.isEmpty() -> Text(stringResource(R.string.pm_empty), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                page == 0 -> {
                    val q = (if (page == tab) query else null)?.trim().orEmpty().lowercase()
                    val shown = if (q.isEmpty()) songs else songs.filter { it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q) }
                    SongList(shown)
                }
                pageOpen != null -> SongList(pageOpen.songs)
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(pageGroups, key = { it.key }) { g ->
                        Card(Modifier.fillMaxWidth().clickable { open = g.key }) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                NoteBadge(false)
                                Column(Modifier.weight(1f)) {
                                    Text(g.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(g.sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        // The mini player: a thin progress line, the song, and previous / play / next; tapping it opens the full player.
        val cur = songs.firstOrNull { it.id == local.songId }
        if (cur != null && tab != 4) {
            Card(Modifier.fillMaxWidth().clickable { full = true }) {
                Column {
                    LinearProgressIndicator(progress = { if (local.durMs > 0) (local.posMs.toFloat() / local.durMs).coerceIn(0f, 1f) else 0f }, Modifier.fillMaxWidth(), color = Gold)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        NoteBadge(true, 40)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(cur.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Gold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (cur.artist.isNotEmpty()) Text(cur.artist, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton({ Hub.nextLocal(-1) }) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_prev)) }
                        IconButton({ Hub.toggleLocal() }) { Icon(if (local.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.player_toggle)) }
                        IconButton({ Hub.nextLocal(1) }) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next)) }
                    }
                }
            }
        }
    }
    if (picking) FolderPicker(allSongs, chosenFolders) { picking = false; if (it != null) Hub.setMusicFolders(it) }
    if (full) { val playing = songs.firstOrNull { it.id == local.songId }; if (playing != null) FullPlayer(playing) { full = false } }
}

/** The round note picture beside a song (there is no cover art here), with the moving bars while it plays. */
@Composable
private fun NoteBadge(playing: Boolean, size: Int = 48) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Icon(if (playing) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote, null, tint = if (playing) Gold else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SongList(list: List<Hub.PhoneSong>) {
    val local by Hub.local.collectAsStateWithLifecycle()
    val queued by Hub.queued.collectAsStateWithLifecycle()
    val sent by Hub.sentSongs.collectAsStateWithLifecycle()
    val unit by Hub.unit.collectAsStateWithLifecycle()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(list, key = { it.id }) { s ->
            val key = s.uri.toString()
            val isSent = key in sent
            val isQueued = key in queued
            val now = s.id == local.songId
            var menu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clickable { Hub.playLocal(s, list) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                NoteBadge(now)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(s.title, fontSize = 16.sp, fontWeight = if (now) FontWeight.Bold else FontWeight.Normal, color = if (now) Gold else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = listOf(s.artist, if (isSent) stringResource(R.string.pm_sent) else if (isQueued) stringResource(R.string.pm_queued) else "").filter { it.isNotEmpty() }.joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = if (isSent) Color(0xFF69F0AE) else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.pm_more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.pm_play)) }, { menu = false; Hub.playLocal(s, list) })
                        if (!isSent) DropdownMenuItem(
                            { Text(stringResource(if (isQueued) R.string.pm_unqueue else R.string.pm_send)) },
                            { menu = false; if (isQueued) Hub.unlikeSong(s) else Hub.likeSong(s) },
                        )
                        if (unit != null) DropdownMenuItem({ Text(stringResource(R.string.pm_play_on_screen)) }, { menu = false; Hub.sendAndPlay(s) })
                    }
                }
            }
        }
    }
}

/** A bar chart for the seek bar (the songs' real waveforms are not read, so the bars are drawn from the song's id: the same song always looks the same). Tap or drag to seek. */
@Composable
private fun Waveform(seed: Long, progress: Float, onSeek: (Float) -> Unit, modifier: Modifier) {
    val bars = 72
    val heights = remember(seed) {
        val r = kotlin.random.Random(seed)
        val raw = List(bars) { 0.25f + 0.75f * r.nextFloat() }
        // smoothed so it looks like a signal and not noise, with quieter ends
        List(bars) { i -> val a = raw.getOrElse(i - 1) { raw[i] }; val b = raw.getOrElse(i + 1) { raw[i] }; ((a + raw[i] * 2 + b) / 4f) * (0.55f + 0.45f * kotlin.math.sin(Math.PI * (i + 0.5) / bars).toFloat()) }
    }
    androidx.compose.foundation.Canvas(
        modifier
            .pointerInput(Unit) { detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> onSeek((change.position.x / size.width).coerceIn(0f, 1f)) } },
    ) {
        val slot = size.width / bars
        val w = slot * 0.62f
        for (i in 0 until bars) {
            val h = size.height * heights[i]
            val played = (i + 0.5f) / bars <= progress
            drawRoundRect(
                if (played) Gold else Color.White.copy(alpha = 0.45f),
                topLeft = androidx.compose.ui.geometry.Offset(i * slot + (slot - w) / 2f, (size.height - h) / 2f),
                size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2f),
            )
        }
    }
}

/**
 * The full player, a whole screen like the music apps: the cover (or a colour made from the song when it has none), the title,
 * a waveform that is also the seek bar, big controls and the buttons that send the song to the screen. Always laid out left to right
 * so the bar and the controls behave like every other player.
 */
@Composable
private fun FullPlayer(song: Hub.PhoneSong, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val local by Hub.local.collectAsStateWithLifecycle()
    val shuffle by Hub.shuffle.collectAsStateWithLifecycle()
    val queued by Hub.queued.collectAsStateWithLifecycle()
    val sent by Hub.sentSongs.collectAsStateWithLifecycle()
    val key = song.uri.toString()
    val cover by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, song.id) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (android.os.Build.VERSION.SDK_INT >= 29) runCatching { context.contentResolver.loadThumbnail(song.uri, android.util.Size(640, 640), null).asImageBitmap() }.getOrNull() else null
        }
    }
    val hue = (kotlin.math.abs(song.title.hashCode()) % 360).toFloat()
    val top = Color.hsv(hue, 0.55f, 0.50f)
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
            Column(
                Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(top, Color(0xFF14172B), Color(0xFF0C0E1C)))).statusBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClose) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.pm_back), Modifier.size(32.dp), tint = Color.White) }
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.pm_from_phone), fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.size(48.dp))
                }
                Spacer(Modifier.weight(1f))
                // The cover: the album picture when the phone has one, otherwise a tinted square with a note.
                Box(Modifier.fillMaxWidth(0.82f).aspectRatio(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                    val c = cover
                    if (c != null) androidx.compose.foundation.Image(c, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Icon(if (local.playing) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote, null, Modifier.size(110.dp), tint = Gold)
                }
                Spacer(Modifier.weight(1f))
                Text(song.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                val sub = listOf(song.artist, song.album).filter { it.isNotEmpty() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(16.dp))
                val progress = if (local.durMs > 0) (local.posMs.toFloat() / local.durMs).coerceIn(0f, 1f) else 0f
                Waveform(song.id, progress, { Hub.seekLocal((it * local.durMs).toLong()) }, Modifier.fillMaxWidth().height(84.dp))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(clock(local.posMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
                    Text(clock(local.durMs), fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
                }
                Spacer(Modifier.height(10.dp))
                // Every control is an icon: the ones that are on are orange, the ones that are off are grey.
                val repeat by Hub.repeat.collectAsStateWithLifecycle()
                val autoNext by Hub.autoNext.collectAsStateWithLifecycle()
                val off = Color.White.copy(alpha = 0.6f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ Hub.toggleShuffle() }, Modifier.size(42.dp)) { Icon(Icons.Rounded.Shuffle, stringResource(R.string.pm_shuffle), Modifier.size(24.dp), tint = if (shuffle) Gold else off) }
                    IconButton({ Hub.cycleRepeat() }, Modifier.size(42.dp)) {
                        Icon(
                            if (repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            stringResource(when (repeat) { 2 -> R.string.pm_repeat_one; 1 -> R.string.pm_repeat_all; else -> R.string.pm_repeat }),
                            Modifier.size(24.dp), tint = if (repeat > 0) Gold else off,
                        )
                    }
                    Box(Modifier.size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable { Hub.nextLocal(-1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_prev), Modifier.size(28.dp), tint = Color.White)
                    }
                    Box(Modifier.size(72.dp).clip(CircleShape).background(Gold).clickable { Hub.toggleLocal() }, contentAlignment = Alignment.Center) {
                        Icon(if (local.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.player_toggle), Modifier.size(40.dp), tint = Color(0xFF1B1B1B))
                    }
                    Box(Modifier.size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable { Hub.nextLocal(1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next), Modifier.size(28.dp), tint = Color.White)
                    }
                    IconButton({ Hub.toggleAutoNext() }, Modifier.size(42.dp)) { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, stringResource(R.string.pm_auto_next), Modifier.size(26.dp), tint = if (autoNext) Gold else off) }
                    // Send to the screen: green once sent, orange while it waits for the connection (tapping an orange one cancels it).
                    IconButton({ if (key in queued) Hub.unlikeSong(song) else if (key !in sent) Hub.likeSong(song) }, Modifier.size(42.dp)) {
                        Icon(
                            if (key in sent) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.Send, stringResource(R.string.pm_send),
                            Modifier.size(24.dp), tint = if (key in sent) Color(0xFF69F0AE) else if (key in queued) Gold else Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (key in sent) Text(stringResource(R.string.pm_sent), color = Color(0xFF69F0AE), fontSize = 13.sp)
                else if (key in queued) Text(stringResource(R.string.pm_queued), fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Lists every folder that holds music on the phone, with its song count, and lets the user tick the ones the player should show. */
@Composable
private fun FolderPicker(all: List<Hub.PhoneSong>, chosen: Set<String>, onDone: (Set<String>?) -> Unit) {
    var picked by remember { mutableStateOf(chosen) }
    val folders = remember(all) { all.groupBy { it.folder }.map { (k, v) -> Triple(k, v.first().folderName.ifEmpty { "/" }, v.size) }.sortedBy { it.second.lowercase() } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(stringResource(R.string.pm_choose_folders)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(folders, key = { it.first }) { (path, name, n) ->
                    Row(Modifier.fillMaxWidth().clickable { picked = if (path in picked) picked - path else picked + path }, verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(path in picked, { picked = if (it) picked + path else picked - path })
                        Column(Modifier.weight(1f)) {
                            Text(name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(path + " · " + stringResource(R.string.pm_count).format(n), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ onDone(picked) }) { Text(stringResource(R.string.pm_choose_done)) } },
        dismissButton = { androidx.compose.material3.TextButton({ onDone(null) }) { Text(stringResource(R.string.pm_choose_cancel)) } },
    )
}

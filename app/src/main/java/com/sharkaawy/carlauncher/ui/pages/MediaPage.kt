package com.sharkaawy.carlauncher.ui.pages

import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.media.MediaHub
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.media.MediaState
import kotlinx.coroutines.delay

/** Estimated live playback position, ticking once a second while playing. */
@Composable
private fun rememberPosition(media: MediaState): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(media.playing, media.updatedAt) {
        while (media.playing) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
        now = SystemClock.elapsedRealtime()
    }
    val elapsed = if (media.playing) now - media.updatedAt else 0L
    return (media.positionMs + elapsed).coerceIn(0, media.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
}

private fun Long.clock(): String {
    val s = this / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun CircleButton(icon: androidx.compose.ui.graphics.vector.ImageVector, size: Int, filled: Boolean, onClick: () -> Unit) {
    GlassChip(
        selected = filled,
        onClick = onClick,
        modifier = Modifier.size(size.dp),
        shape = CircleShape,
    ) {
        Icon(
            icon, null,
            Modifier.size((size * 0.55f).dp),
            tint = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Two views: what is playing, and a file browser to choose something from the unit or a USB stick. */
@Composable
fun MediaPage(vm: CarCore) {
    val media by vm.media.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(-1) } // -1 = not chosen yet
    // Nothing playing? Then the first thing you want is the file list.
    val shown = if (tab >= 0) tab else if (media.active) 0 else 1
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(R.string.media_tab_player, R.string.media_tab_files, R.string.media_tab_youtube).forEachIndexed { i, label ->
                GlassChip(shown == i, { tab = i }) {
                    Text(
                        stringResource(label), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = if (shown == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                    )
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when (shown) {
                0 -> PlayerView(vm) { tab = 1 }
                1 -> FilesView(vm) { tab = 0 }
                else -> YouTubeAudioView(vm)
            }
        }
    }
}

@Composable
private fun PlayerView(vm: CarCore, onOpenFiles: () -> Unit) {
    val media by vm.media.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val position = rememberPosition(media)

    Row(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glass(
            Modifier.fillMaxHeight().aspectRatio(1f),
            RoundedCornerShape(28.dp),
            contentAlignment = Alignment.Center,
        ) {
            val art = media.art
            if (art != null) {
                Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Rounded.MusicNote, null, Modifier.size(120.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (!media.active) {
                Text(stringResource(R.string.media_no_session), fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                GlassChip(true, onOpenFiles) {
                    Text(
                        stringResource(R.string.media_browse_files), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                    )
                }
                if (!MediaHub.hasAccess(context)) {
                    Text(
                        stringResource(R.string.media_grant_access),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 18.sp,
                    )
                    Text(
                        stringResource(R.string.settings_notification_access),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 20.sp,
                        modifier = Modifier.clickable {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.padding(vertical = 12.dp),
                    )
                }
            } else {
                Text(
                    media.title ?: stringResource(R.string.media_unknown_title),
                    fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                media.artist?.let {
                    Text(it, fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (media.durationMs > 0) {
                    Column {
                        // A real slider: big enough to hit in a car, drag it or tap anywhere on it; it mirrors itself in Arabic.
                        var dragging by remember { mutableStateOf<Float?>(null) }
                        Slider(
                            value = dragging ?: (position.toFloat() / media.durationMs).coerceIn(0f, 1f),
                            onValueChange = { dragging = it },
                            onValueChangeFinished = {
                                dragging?.let { vm.mediaSeekTo((it * media.durationMs).toLong()) }
                                dragging = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        // The marked section A–B drawn under the slider, so you can see what is being repeated.
                        val a = media.loopStartMs
                        val b = media.loopEndMs
                        if (a != null) {
                            val primary = MaterialTheme.colorScheme.primary
                            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(8.dp).padding(horizontal = 10.dp)) {
                                val from = a.toFloat() / media.durationMs * size.width
                                val to = (b ?: a).toFloat() / media.durationMs * size.width
                                drawRoundRect(primary.copy(alpha = 0.35f), androidx.compose.ui.geometry.Offset(from, 0f), androidx.compose.ui.geometry.Size((to - from).coerceAtLeast(6f), size.height), androidx.compose.ui.geometry.CornerRadius(4f))
                                drawRect(primary, androidx.compose.ui.geometry.Offset(from, 0f), androidx.compose.ui.geometry.Size(4f, size.height))
                                if (b != null) drawRect(primary, androidx.compose.ui.geometry.Offset(to - 4f, 0f), androidx.compose.ui.geometry.Size(4f, size.height))
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text((dragging?.let { (it * media.durationMs).toLong() } ?: position).clock(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(media.durationMs.clock(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (media.canLoop) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        GlassChip(media.repeatTrack, vm::mediaToggleRepeat) {
                            Row(Modifier.padding(horizontal = 22.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.RepeatOne, null, Modifier.size(26.dp), tint = if (media.repeatTrack) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                                Text(
                                    stringResource(R.string.media_repeat_track), fontSize = 18.sp,
                                    color = if (media.repeatTrack) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        val a = media.loopStartMs
                        val b = media.loopEndMs
                        GlassChip(a != null, vm::mediaLoopStep) {
                            Text(
                                when {
                                    a == null -> stringResource(R.string.media_loop_set_a)
                                    b == null -> stringResource(R.string.media_loop_set_b, a.clock())
                                    else -> stringResource(R.string.media_loop_active, a.clock(), b.clock())
                                },
                                fontSize = 18.sp,
                                color = if (a != null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleButton(Icons.Rounded.SkipPrevious, 84, false, vm::mediaPrevious)
                    CircleButton(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 108, true, vm::mediaToggle)
                    CircleButton(Icons.Rounded.SkipNext, 84, false, vm::mediaNext)
                }
            }
        }
    }
}


/** Slim player strip used on the dashboard: title and artist on the start side, the three buttons on the other. */
@Composable
fun MiniMedia(
    media: MediaState,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Glass(modifier, RoundedCornerShape(24.dp)) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (media.active) media.title ?: stringResource(R.string.media_unknown_title) else stringResource(R.string.media_no_session),
                    fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                media.artist?.let {
                    Text(it, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            CircleButton(Icons.Rounded.SkipPrevious, 52, false, onPrev)
            CircleButton(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 64, true, onToggle)
            CircleButton(Icons.Rounded.SkipNext, 52, false, onNext)
        }
    }
}

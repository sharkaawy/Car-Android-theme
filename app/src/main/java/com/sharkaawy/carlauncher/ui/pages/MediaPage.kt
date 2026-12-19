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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign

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

/**
 * Two panes, like a car radio: on the start side the list to choose from (the unit's files and USB sticks, or saved YouTube audio),
 * on the other side the player with its controls, always in view.
 */
@Composable
fun MediaPage(vm: CarCore) {
    var tab by rememberSaveable { mutableIntStateOf(0) } // 0 = files, 1 = YouTube audio
    Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1.25f).fillMaxHeight()) {
            Row(Modifier.padding(start = 16.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(R.string.media_tab_files, R.string.media_tab_youtube).forEachIndexed { i, label ->
                    GlassChip(tab == i, { tab = i }) {
                        Text(
                            stringResource(label), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                            color = if (tab == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (tab == 0) FilesView(vm) { } else YouTubeAudioView(vm)
            }
        }
        Glass(Modifier.weight(1f).fillMaxHeight().padding(top = 4.dp), RoundedCornerShape(28.dp)) {
            PlayerPanel(vm)
        }
    }
}

/** The player pane: cover, title, position, repeat / A–B, and the three big buttons. */
@Composable
private fun PlayerPanel(vm: CarCore) {
    val media by vm.media.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val position = rememberPosition(media)

    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The cover takes whatever height is left, kept square.
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                val art = media.art
                if (art != null && media.active) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(0.45f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (!media.active) {
            Text(stringResource(R.string.media_no_session), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center)
            if (!MediaHub.hasAccess(context)) {
                Text(stringResource(R.string.media_grant_access), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp, textAlign = TextAlign.Center)
                Text(
                    stringResource(R.string.settings_notification_access),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 18.sp,
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.padding(vertical = 8.dp),
                )
            }
            return@Column
        }

        Text(
            media.title ?: stringResource(R.string.media_unknown_title),
            fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        media.artist?.let {
            Text(it, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
        if (media.durationMs > 0) {
            Column(Modifier.fillMaxWidth()) {
                // A real slider: big enough to hit in a car, drag it or tap anywhere on it; it mirrors itself in Arabic.
                var dragging by remember { mutableStateOf<Float?>(null) }
                Slider(
                    value = dragging ?: (position.toFloat() / media.durationMs).coerceIn(0f, 1f),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = {
                        dragging?.let { vm.mediaSeekTo((it * media.durationMs).toLong()) }
                        dragging = null
                    },
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                )
                // The marked section A–B drawn under the slider, so you can see what is being repeated.
                val a = media.loopStartMs
                val b = media.loopEndMs
                if (a != null) {
                    val primary = MaterialTheme.colorScheme.primary
                    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(6.dp).padding(horizontal = 10.dp)) {
                        val from = a.toFloat() / media.durationMs * size.width
                        val to = (b ?: a).toFloat() / media.durationMs * size.width
                        drawRoundRect(primary.copy(alpha = 0.35f), androidx.compose.ui.geometry.Offset(from, 0f), androidx.compose.ui.geometry.Size((to - from).coerceAtLeast(6f), size.height), androidx.compose.ui.geometry.CornerRadius(4f))
                        drawRect(primary, androidx.compose.ui.geometry.Offset(from, 0f), androidx.compose.ui.geometry.Size(4f, size.height))
                        if (b != null) drawRect(primary, androidx.compose.ui.geometry.Offset(to - 4f, 0f), androidx.compose.ui.geometry.Size(4f, size.height))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text((dragging?.let { (it * media.durationMs).toLong() } ?: position).clock(), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(media.durationMs.clock(), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(Icons.Rounded.SkipPrevious, 64, false, vm::mediaPrevious)
            CircleButton(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 84, true, vm::mediaToggle)
            CircleButton(Icons.Rounded.SkipNext, 64, false, vm::mediaNext)
        }
        if (media.canLoop) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                GlassChip(media.repeatTrack, vm::mediaToggleRepeat) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.RepeatOne, null, Modifier.size(22.dp), tint = if (media.repeatTrack) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        Text(
                            stringResource(R.string.media_repeat_track), fontSize = 15.sp, maxLines = 1,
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
                        fontSize = 15.sp, maxLines = 1,
                        color = if (a != null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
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
    /** Smaller buttons, when the strip shares its row with another card. */
    compact: Boolean = false,
    /** A tap on the song (outside the buttons) opens the player page. */
    onOpen: (() -> Unit)? = null,
) {
    Glass(modifier, RoundedCornerShape(24.dp), onClick = onOpen) {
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
            val small = if (compact) 46 else 52
            CircleButton(Icons.Rounded.SkipPrevious, small, false, onPrev)
            CircleButton(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (compact) 56 else 64, true, onToggle)
            CircleButton(Icons.Rounded.SkipNext, small, false, onNext)
        }
    }
}

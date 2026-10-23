package com.sharkaawy.carlauncher.ui.pages

import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.sharkaawy.carlauncher.CarViewModel
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.media.MediaHub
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
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, null,
            Modifier.size((size * 0.55f).dp),
            tint = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun MediaPage(vm: CarViewModel) {
    val media by vm.media.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val position = rememberPosition(media)

    Row(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surface),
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
                        LinearProgressIndicator(
                            progress = { position.toFloat() / media.durationMs },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(position.clock(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(media.durationMs.clock(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleButton(Icons.Rounded.SkipPrevious, 84, false) { MediaHub.previous() }
                    CircleButton(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 108, true) { MediaHub.togglePlay() }
                    CircleButton(Icons.Rounded.SkipNext, 84, false) { MediaHub.next() }
                }
            }
        }
    }
}


/** Compact player used on the dashboard. */
@Composable
fun MiniMedia(
    media: MediaState,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (media.active) media.title ?: stringResource(R.string.media_unknown_title) else stringResource(R.string.media_no_session),
                fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            media.artist?.let {
                Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            CircleButton(Icons.Rounded.SkipPrevious, 56, false, onPrev)
            CircleButton(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 72, true, onToggle)
            CircleButton(Icons.Rounded.SkipNext, 56, false, onNext)
        }
    }
}

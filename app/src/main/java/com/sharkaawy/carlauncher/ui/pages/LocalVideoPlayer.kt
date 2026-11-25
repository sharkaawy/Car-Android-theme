package com.sharkaawy.carlauncher.ui.pages

import android.view.ViewGroup
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.GlassChip
import kotlinx.coroutines.delay
import java.io.File

/**
 * Plays a video file from the unit's own storage with Android's VideoView: no internet, no key.
 * The controls sit over the bottom of the picture: previous / back 10 s / play-pause / forward 10 s / next and a seek bar.
 */
@Composable
fun LocalVideoPlayer(
    file: File,
    modifier: Modifier,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onEnded: () -> Unit,
) = VideoViewPlayer(file.absolutePath, modifier, true, onPrevious, onNext, onEnded)

/**
 * The same player for a [source] that is a file path or a web address (a direct video link, an HLS stream, an IPTV channel).
 * [showSkip] hides the previous / next buttons when there is nothing to skip to.
 */
@Composable
fun VideoViewPlayer(
    source: String,
    modifier: Modifier,
    showSkip: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onEnded: () -> Unit,
    headers: Map<String, String> = emptyMap(),
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ended by rememberUpdatedState(onEnded)
    var failed by remember(source) { mutableStateOf(false) }
    // Until the first picture is ready the surface is plain black: say what is going on instead of leaving a black box.
    var prepared by remember(source) { mutableStateOf(false) }
    var slow by remember(source) { mutableStateOf(false) }
    var errorCode by remember(source) { mutableStateOf("") }
    var playing by remember(source) { mutableStateOf(false) }
    var positionMs by remember(source) { mutableIntStateOf(0) }
    var durationMs by remember(source) { mutableIntStateOf(0) }
    var dragging by remember(source) { mutableStateOf<Float?>(null) }
    val view = remember {
        VideoView(context).apply { layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
    }
    DisposableEffect(Unit) { onDispose { runCatching { view.stopPlayback() } } }
    LaunchedEffect(source) {
        view.setOnPreparedListener { prepared = true; durationMs = view.duration; view.start(); playing = true }
        view.setOnCompletionListener { playing = false; ended() }
        view.setOnErrorListener { _, what, extra -> failed = true; playing = false; errorCode = "$what/$extra"; true }
        // Web addresses are opened with a browser-like identity (some video servers refuse Android's default one).
        runCatching {
            if (source.startsWith("http", ignoreCase = true)) {
                view.setVideoURI(android.net.Uri.parse(source), mapOf("User-Agent" to STREAM_AGENT) + headers)
            } else view.setVideoPath(source)
        }.onFailure { failed = true; errorCode = it.javaClass.simpleName }
    }
    LaunchedEffect(source) { delay(20_000); if (!prepared) slow = true }
    // The bar follows the picture twice a second; while it is being dragged it shows the finger instead.
    LaunchedEffect(source) {
        while (true) {
            runCatching { if (dragging == null) positionMs = view.currentPosition; if (view.duration > 0) durationMs = view.duration }
            delay(500)
        }
    }

    Box(modifier) {
        AndroidView({ view }, Modifier.fillMaxSize())
        if (failed) {
            Text(stringResource(R.string.yt_local_error) + if (errorCode.isNotEmpty()) "  ($errorCode)" else "", color = Warn, fontSize = 18.sp, modifier = Modifier.align(Alignment.Center).padding(24.dp))
        } else {
            if (!prepared) Text(
                stringResource(if (slow) R.string.web_slow else R.string.web_loading), color = Color.White, fontSize = 18.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(videoClock(dragging?.let { (it * durationMs).toInt() } ?: positionMs), fontSize = 13.sp, color = Color.White)
                    Slider(
                        value = dragging ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = it },
                        onValueChangeFinished = {
                            dragging?.let { runCatching { view.seekTo((it * durationMs).toInt()); positionMs = (it * durationMs).toInt() } }
                            dragging = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(videoClock(durationMs), fontSize = 13.sp, color = Color.White)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                    if (showSkip) ControlButton({ onPrevious() }) { Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.yt_local_previous), Modifier.size(28.dp)) }
                    ControlButton({ runCatching { view.seekTo((view.currentPosition - 10_000).coerceAtLeast(0)) } }) { Icon(Icons.Rounded.Replay10, null, Modifier.size(28.dp)) }
                    GlassChip(true, {
                        runCatching { if (view.isPlaying) { view.pause(); playing = false } else { view.start(); playing = true } }
                    }) {
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null,
                            Modifier.padding(horizontal = 20.dp, vertical = 8.dp).size(32.dp), tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    ControlButton({ runCatching { view.seekTo((view.currentPosition + 10_000).coerceAtMost(view.duration)) } }) { Icon(Icons.Rounded.Forward10, null, Modifier.size(28.dp)) }
                    if (showSkip) ControlButton({ onNext() }) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.yt_local_next), Modifier.size(28.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ControlButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    GlassChip(false, onClick) { Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { content() } }
}

private const val STREAM_AGENT = "Mozilla/5.0 (Linux; Android 11; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

private fun videoClock(ms: Int): String {
    val s = (ms.coerceAtLeast(0) / 1000)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.layout.Arrangement
import java.io.File
import com.sharkaawy.carlauncher.data.YtFiles
import com.sharkaawy.carlauncher.data.AudioItem
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.YtProblem
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip

/** Search YouTube and play only the sound, inside the player: a list of results, no web page. A pasted video link plays at once. */
@Composable
fun YouTubeAudioView(vm: CarCore) {
    val state by vm.audioSearch.collectAsStateWithLifecycle()
    val problem by vm.youtubeAudioProblem.collectAsStateWithLifecycle()
    val saving by vm.ytSaving.collectAsStateWithLifecycle()
    val saved by vm.ytSaved.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshYoutubeSaved() }
    val savedIds = remember(saved) { saved.mapNotNull { YtFiles.idOf(it) }.toSet() }
    var query by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    // Search, then put the keyboard away (it covered the results) and take the focus off the box so it does not come back by itself.
    val go = { keyboard?.hide(); focus.clearFocus(); vm.searchYoutubeAudio(query) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(30.dp),
            placeholder = { Text(stringResource(R.string.yta_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) IconButton(onClick = { query = ""; vm.clearAudioSearch() }) { Icon(Icons.Rounded.Close, stringResource(R.string.yt_clear)) }
                    GlassChip(true, { go() }, Modifier.padding(end = 6.dp)) {
                        Text(stringResource(R.string.yt_search), fontSize = 16.sp, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), maxLines = 1)
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { go() }),
        )
        problem?.let { Text(stringResource(explain(it.problem)) + (it.detail?.let { d -> " ($d)" } ?: ""), color = MaterialTheme.colorScheme.error, fontSize = 16.sp) }
        when (val s = state) {
            is CarCore.AudioSearch.Idle -> SavedList(vm, saved)
            is CarCore.AudioSearch.Loading -> Hint(stringResource(R.string.yt_searching))
            is CarCore.AudioSearch.Failed -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(explain(s.problem)) + (s.detail?.let { " ($it)" } ?: ""), color = MaterialTheme.colorScheme.error, fontSize = 16.sp)
                SavedList(vm, saved) // offline: the saved songs are still there
            }
            is CarCore.AudioSearch.Found -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(s.items, key = { _, it -> it.id }) { index, item ->
                    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), onClick = { vm.playYoutubeAudio(s.items, index) }) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(item.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(item.channel, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (item.duration.isNotEmpty()) Text(item.duration, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SaveButton(item.id in savedIds, saving[item.id]) { vm.saveYoutubeAudio(item) }
                        }
                    }
                }
            }
        }
    }
}

private fun explain(p: YtProblem): Int = when (p) {
    YtProblem.OFFLINE -> R.string.yta_err_offline
    YtProblem.BLOCKED -> R.string.yta_err_blocked
    YtProblem.UNAVAILABLE -> R.string.yta_err_unavailable
    YtProblem.NO_AUDIO -> R.string.yta_err_no_audio
    YtProblem.OTHER -> R.string.yta_err_other
}

@Composable
private fun Hint(text: String) {
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Icon(Icons.Rounded.GraphicEq, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
        Text(text, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** The save-for-offline button of a result: download, progress, a tick when it is on the unit, or a red icon (press to try again) when it failed. */
@Composable
private fun SaveButton(saved: Boolean, state: CarCore.SaveState?, onSave: () -> Unit) {
    when {
        saved -> Icon(Icons.Rounded.DownloadDone, stringResource(R.string.yta_saved), Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
        state is CarCore.SaveState.Progress -> CircularProgressIndicator(
            progress = { state.percent / 100f }, modifier = Modifier.size(30.dp), strokeWidth = 3.dp,
        )
        state is CarCore.SaveState.Failed -> IconButton(onClick = onSave) { Icon(Icons.Rounded.ErrorOutline, stringResource(R.string.yta_save_failed), tint = MaterialTheme.colorScheme.error) }
        else -> IconButton(onClick = onSave) { Icon(Icons.Rounded.Download, stringResource(R.string.yta_save), Modifier.size(30.dp)) }
    }
}

/** Before a search: the songs saved on the unit, which play with no internet at all. */
@Composable
private fun SavedList(vm: CarCore, saved: List<File>) {
    if (saved.isEmpty()) { Hint(stringResource(R.string.yta_idle)); return }
    val items = remember(saved) { saved.map { AudioItem(YtFiles.idOf(it).orEmpty(), com.sharkaawy.carlauncher.media.Audio.titleOf(it.name), "", "") } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.yta_saved_title, saved.size), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(items, key = { i, _ -> saved[i].absolutePath }) { index, item ->
                Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), onClick = { vm.playYoutubeAudio(items, index) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(item.title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { vm.deleteYoutubeSaved(saved[index]) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.yta_delete)) }
                    }
                }
            }
        }
    }
}

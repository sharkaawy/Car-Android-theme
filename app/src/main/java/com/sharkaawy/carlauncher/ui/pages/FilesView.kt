package com.sharkaawy.carlauncher.ui.pages

import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.media.Audio
import com.sharkaawy.carlauncher.media.Storage
import com.sharkaawy.carlauncher.media.hasStoragePermission
import com.sharkaawy.carlauncher.media.storagePermission
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface Listing {
    data object Loading : Listing
    data object Unreadable : Listing
    data class Ready(val files: List<File>) : Listing
}

/** Browse the head unit's storage and USB sticks; tap a song to play that folder from there. */
@Composable
fun FilesView(vm: CarCore, onPlay: () -> Unit) {
    val context = LocalContext.current
    val resumes by vm.resumes.collectAsStateWithLifecycle()
    var granted by remember(resumes) { mutableStateOf(hasStoragePermission(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it || hasStoragePermission(context) }

    val defaultFolder by vm.defaultMusicFolder.collectAsStateWithLifecycle()
    // Opening the Files tab starts in the default folder (if one is set); after that, wherever you browse to.
    var path by rememberSaveable { mutableStateOf(defaultFolder ?: vm.lastMusicFolder) }
    val primary = remember { Environment.getExternalStorageDirectory() }
    // USB sticks can be plugged in at any time, so look again whenever the app comes back to the front.
    val roots = remember(granted, resumes, path == null) { Storage.roots(File("/storage"), primary) }
    val rootPaths = roots.map { it.absolutePath }

    fun open(p: String?) { path = p; vm.lastMusicFolder = p }
    fun up() {
        val current = path ?: return
        val parent = File(current).parentFile
        open(if (current in rootPaths || parent == null || parent.absolutePath in listOf("/storage", "/")) null else parent.absolutePath)
    }

    if (!granted) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.files_need_permission), fontSize = 20.sp)
            GlassChip(true, { ask.launch(storagePermission()) }) {
                Text(
                    stringResource(R.string.files_allow), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                )
            }
        }
        return
    }

    val listing by produceState<Listing>(Listing.Loading, path, granted) {
        value = Listing.Loading
        val p = path
        value = if (p == null) Listing.Ready(emptyList()) else withContext(Dispatchers.IO) {
            Storage.list(File(p))?.let { Listing.Ready(it) } ?: Listing.Unreadable
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (path != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassChip(false, { up() }) {
                    Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.files_up), Modifier.padding(horizontal = 18.dp, vertical = 10.dp).size(30.dp))
                }
                Text(
                    path!!, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                val isDefault = path == defaultFolder
                GlassChip(isDefault, { vm.setDefaultMusicFolder(if (isDefault) null else path) }) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            if (isDefault) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, Modifier.size(24.dp),
                            tint = if (isDefault) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            stringResource(if (isDefault) R.string.files_is_default else R.string.files_set_default), fontSize = 16.sp,
                            color = if (isDefault) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                val tracks = (listing as? Listing.Ready)?.let { Storage.tracks(it.files) }.orEmpty()
                if (tracks.isNotEmpty()) {
                    GlassChip(true, { vm.playFiles(tracks.map { it.absolutePath }, 0); onPlay() }) {
                        Row(
                            Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            Text(stringResource(R.string.files_play_all), fontSize = 17.sp, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (path == null) {
            if (roots.isEmpty()) {
                Text(stringResource(R.string.files_no_storage), fontSize = 18.sp, color = Warn)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(roots, key = { it.absolutePath }) { root ->
                        val internal = primary != null && root.absolutePath == primary.absolutePath
                        EntryRow(
                            icon = if (internal) Icons.Rounded.Storage else Icons.Rounded.Usb,
                            title = if (internal) stringResource(R.string.files_internal) else root.name,
                            subtitle = if (internal) null else stringResource(R.string.files_usb_sd),
                        ) { open(root.absolutePath) }
                    }
                }
            }
        } else when (val l = listing) {
            Listing.Loading -> Text(stringResource(R.string.files_loading), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
            Listing.Unreadable -> Text(stringResource(R.string.files_unreadable), color = Warn, fontSize = 16.sp)
            is Listing.Ready -> if (l.files.isEmpty()) {
                Text(stringResource(R.string.files_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
            } else {
                val tracks = Storage.tracks(l.files)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(l.files, key = { it.absolutePath }) { f ->
                        if (f.isDirectory) {
                            EntryRow(Icons.Rounded.Folder, f.name, null) { open(f.absolutePath) }
                        } else {
                            EntryRow(Icons.Rounded.MusicNote, Audio.titleOf(f.name), f.name) {
                                vm.playFiles(tracks.map { it.absolutePath }, tracks.indexOf(f).coerceAtLeast(0))
                                onPlay()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

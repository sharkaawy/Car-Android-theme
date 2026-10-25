package com.sharkaawy.carlauncher.ui.pages

import android.os.Environment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.media.Storage
import com.sharkaawy.carlauncher.media.hasStoragePermission
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import java.io.File

/** Pick a folder on the unit or a USB stick (used for the default music folder). */
@Composable
fun FolderPicker(start: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val primary = remember { Environment.getExternalStorageDirectory() }
    val roots = remember { Storage.roots(File("/storage"), primary) }
    val rootPaths = roots.map { it.absolutePath }
    var path by remember { mutableStateOf(start?.takeIf { File(it).isDirectory }) }
    val allowed = remember { hasStoragePermission(context) }

    fun up() {
        val current = path ?: return
        val parent = File(current).parentFile
        path = if (current in rootPaths || parent == null || parent.absolutePath in listOf("/storage", "/")) null else parent.absolutePath
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_music_pick), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!allowed) {
                    Text(stringResource(R.string.files_need_permission), color = Warn)
                    return@Column
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (path != null) {
                        TextButton({ up() }) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.files_up), Modifier.size(26.dp)) }
                    }
                    Text(
                        path ?: stringResource(R.string.settings_music_pick_root), fontSize = 15.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val folders = remember(path) {
                    path?.let { p -> Storage.list(File(p))?.filter { it.isDirectory } }.orEmpty()
                }
                LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (path == null) {
                        items(roots, key = { it.absolutePath }) { root ->
                            val internal = primary != null && root.absolutePath == primary.absolutePath
                            PickRow(if (internal) Icons.Rounded.Storage else Icons.Rounded.Usb, if (internal) stringResource(R.string.files_internal) else root.name) {
                                path = root.absolutePath
                            }
                        }
                    } else {
                        items(folders, key = { it.absolutePath }) { f -> PickRow(Icons.Rounded.Folder, f.name) { path = f.absolutePath } }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ path?.let(onPick) }, enabled = allowed && path != null) {
                Text(stringResource(R.string.settings_music_use_folder), fontSize = 18.sp)
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), fontSize = 18.sp) } },
    )
}

@Composable
private fun PickRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, onClick: () -> Unit) {
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
            Text(title, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

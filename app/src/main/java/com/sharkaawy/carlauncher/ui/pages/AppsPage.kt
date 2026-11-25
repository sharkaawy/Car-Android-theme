package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.AppRules
import com.sharkaawy.carlauncher.ui.components.GlassChip
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.ui.components.Glass

@Composable
fun AppsPage(vm: CarCore) {
    var manage by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(R.string.apps_tab_open to false, R.string.apps_tab_manage to true).forEach { (label, isManage) ->
                GlassChip(manage == isManage, { manage = isManage }) {
                    Text(
                        stringResource(label), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = if (manage == isManage) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                    )
                }
            }
        }
        if (manage) ManageApps(vm) else LaunchGrid(vm)
    }
}

@Composable
private fun ManageApps(vm: CarCore) {
    val apps by vm.managedApps.collectAsStateWithLifecycle()
    val memory by vm.memory.collectAsStateWithLifecycle()
    val keep by vm.keepClosed.collectAsStateWithLifecycle()
    val note by vm.cleanNote.collectAsStateWithLifecycle()
    val neverClose by vm.neverClose.collectAsStateWithLifecycle()
    val autoClean by vm.autoClean.collectAsStateWithLifecycle()
    val autoCleanMb by vm.autoCleanMb.collectAsStateWithLifecycle()
    var showSystem by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshManaged() }

    // The controls are the first item of the list, so they scroll away and the whole screen is for the apps.
    LazyColumn(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassChip(true, { vm.cleanMemory() }) {
                Text(stringResource(R.string.manage_clean_memory), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
            }
            GlassChip(false, { vm.clearCaches() }) {
                Text(stringResource(R.string.manage_clear_cache), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
            }
            GlassChip(showSystem, { showSystem = !showSystem }) {
                Text(
                    stringResource(R.string.manage_show_system), fontSize = 16.sp,
                    color = if (showSystem) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                )
            }
            Text(stringResource(R.string.manage_memory, memory.freeMb, memory.totalMb), fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Switch(autoClean, { vm.setAutoClean(it) })
            Text(stringResource(R.string.manage_auto_clean), fontSize = 17.sp)
            if (autoClean) {
                GlassChip(false, { vm.setAutoCleanMb(autoCleanMb - 50) }) { Text("−", fontSize = 22.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) }
                Text(stringResource(R.string.manage_auto_clean_below, autoCleanMb), fontSize = 17.sp)
                GlassChip(false, { vm.setAutoCleanMb(autoCleanMb + 50) }) { Text("+", fontSize = 22.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) }
            }
        }
        note?.let { Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary) }
        Text(stringResource(R.string.manage_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
        run {
            items(AppRules.listFor(apps, showSystem), key = { it.packageName }) { a ->
                Glass(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(a.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                a.packageName + "  •  " + stringResource(if (a.stopped) R.string.manage_stopped else R.string.manage_may_run),
                                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (a.stopped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            )
                        }
                        GlassChip(false, { vm.closeApp(a.packageName) }) {
                            Text(stringResource(R.string.manage_close), fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        }
                        val kept = a.packageName in keep
                        GlassChip(kept, { vm.toggleKeepClosed(a.packageName) }) {
                            Text(
                                stringResource(R.string.manage_keep_closed), fontSize = 15.sp,
                                color = if (kept) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        val never = a.packageName in neverClose
                        GlassChip(never, { vm.toggleNeverClose(a.packageName) }) {
                            Text(
                                stringResource(R.string.manage_never_close), fontSize = 15.sp,
                                color = if (never) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        GlassChip(false, { vm.openAppInfo(a.packageName) }) {
                            Text(stringResource(R.string.manage_info), fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LaunchGrid(vm: CarCore) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    // Show the cached list immediately, then refresh it in the background.
    LaunchedEffect(Unit) { vm.refreshApps() }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(130.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(apps, key = { it.key }) { app ->
            Glass(
                Modifier.fillMaxWidth(),
                RoundedCornerShape(24.dp),
                onClick = { vm.launchApp(app) },
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(app.icon.asImageBitmap(), null, Modifier.size(72.dp))
                    Text(
                        app.label, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

package com.sharkaawy.carlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarViewModel
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.obd.ObdStatus
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.LocalBackdropSize
import com.sharkaawy.carlauncher.ui.components.StepBackground
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.sharkaawy.carlauncher.ui.pages.AppsPage
import com.sharkaawy.carlauncher.ui.pages.DashboardPage
import com.sharkaawy.carlauncher.ui.pages.MediaPage
import com.sharkaawy.carlauncher.ui.pages.RadioPage
import com.sharkaawy.carlauncher.ui.pages.SettingsPage
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private enum class Page(val labelRes: Int, val icon: ImageVector) {
    Dashboard(R.string.nav_dashboard, Icons.Rounded.Speed),
    Media(R.string.nav_media, Icons.Rounded.MusicNote),
    Radio(R.string.nav_radio, Icons.Rounded.Radio),
    Apps(R.string.nav_apps, Icons.Rounded.Apps),
    Settings(R.string.nav_settings, Icons.Rounded.Settings),
}

@Composable
fun CarApp(vm: CarViewModel) {
    val accentIndex by vm.accentIndex.collectAsStateWithLifecycle()
    CarTheme(Accents[accentIndex.coerceIn(Accents.indices)]) {
        var page by rememberSaveable { mutableIntStateOf(0) }
        var backdrop by remember { mutableStateOf(IntSize.Zero) }
        CompositionLocalProvider(LocalBackdropSize provides backdrop) {
        Box(Modifier.fillMaxSize().onSizeChanged { backdrop = it }) {
        StepBackground()
        Row(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing),
        ) {
            // Navigation rail sits on the start edge, so it mirrors automatically in Arabic (RTL).
            Glass(Modifier.width(104.dp).fillMaxHeight().padding(12.dp), RoundedCornerShape(28.dp)) {
            Column(
                Modifier.fillMaxSize().padding(vertical = 8.dp, horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Page.entries.forEachIndexed { i, p ->
                    val selected = i == page
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { page = i }
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            p.icon, null, Modifier.size(36.dp),
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            stringResource(p.labelRes), fontSize = 13.sp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            }

            Column(Modifier.weight(1f).fillMaxHeight()) {
                TopBar(vm)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (Page.entries[page]) {
                        Page.Dashboard -> DashboardPage(vm)
                        Page.Media -> MediaPage(vm)
                        Page.Radio -> RadioPage(vm)
                        Page.Apps -> AppsPage()
                        Page.Settings -> SettingsPage(vm)
                    }
                }
            }
        }
        }
        }
    }
}

@Composable
private fun TopBar(vm: CarViewModel) {
    val status by vm.obdStatus.collectAsStateWithLifecycle()
    val time by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(time)),
            fontSize = 30.sp, fontWeight = FontWeight.Bold,
        )
        val (text, color) = when (status) {
            ObdStatus.Connected -> stringResource(R.string.obd_connected) to MaterialTheme.colorScheme.primary
            ObdStatus.Connecting -> stringResource(R.string.obd_connecting) to Warn
            ObdStatus.Disconnected -> stringResource(R.string.obd_disconnected) to MaterialTheme.colorScheme.onSurfaceVariant
            is ObdStatus.Error -> stringResource(R.string.obd_error) to Danger
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(50)).background(color))
            Text(text, fontSize = 16.sp, color = color)
        }
    }
}

package com.sharkaawy.carlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Map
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
import com.sharkaawy.carlauncher.data.AlertLevel
import com.sharkaawy.carlauncher.data.AlertSource
import com.sharkaawy.carlauncher.data.CarAlert
import com.sharkaawy.carlauncher.data.DueState
import com.sharkaawy.carlauncher.data.MaintenanceStatus
import com.sharkaawy.carlauncher.ui.pages.maintenanceName
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.sharkaawy.carlauncher.obd.ObdStatus
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt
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
import com.sharkaawy.carlauncher.ui.pages.MaintenancePage
import com.sharkaawy.carlauncher.ui.pages.MapsPage
import com.sharkaawy.carlauncher.ui.pages.SettingsPage
import com.sharkaawy.carlauncher.ui.pages.TripsPage
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private enum class Page(val labelRes: Int, val icon: ImageVector) {
    Dashboard(R.string.nav_dashboard, Icons.Rounded.Speed),
    Maps(R.string.nav_maps, Icons.Rounded.Map),
    Media(R.string.nav_media, Icons.Rounded.MusicNote),
    Radio(R.string.nav_radio, Icons.Rounded.Radio),
    Trips(R.string.nav_trips, Icons.Rounded.History),
    Maintenance(R.string.nav_maintenance, Icons.Rounded.Build),
    Apps(R.string.nav_apps, Icons.Rounded.Apps),
    Settings(R.string.nav_settings, Icons.Rounded.Settings),
}

@Composable
fun CarApp(vm: CarViewModel) {
    val accentIndex by vm.accentIndex.collectAsStateWithLifecycle()
    val alert by vm.alert.collectAsStateWithLifecycle()
    val serviceBanner by vm.maintenanceBanner.collectAsStateWithLifecycle()
    val statuses by vm.maintenanceStatuses.collectAsStateWithLifecycle()
    val serviceDue = statuses.count { it.state == DueState.SOON || it.state == DueState.OVERDUE }
    CarTheme(Accents[accentIndex.coerceIn(Accents.indices)]) {
        var page by rememberSaveable { mutableIntStateOf(0) }
        // This is the launcher: Back goes to the dashboard and never closes the app.
        BackHandler { page = Page.Dashboard.ordinal }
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
            // Short screens (600 dp tall or less, common on cheap head units): icons only, and the rail scrolls.
            BoxWithConstraints(Modifier.width(104.dp).fillMaxHeight()) {
            val compact = maxHeight < 620.dp
            Glass(Modifier.fillMaxSize().padding(12.dp), RoundedCornerShape(28.dp)) {
            Column(
                Modifier.fillMaxSize()
                    .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(vertical = 8.dp, horizontal = 6.dp),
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
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box {
                            Icon(
                                p.icon, if (compact) stringResource(p.labelRes) else null, Modifier.size(if (compact) 32.dp else 36.dp),
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (p == Page.Maintenance && serviceDue > 0) {
                                Box(Modifier.align(Alignment.TopEnd).size(13.dp).clip(CircleShape).background(Danger))
                            }
                        }
                        if (!compact) Text(
                            stringResource(p.labelRes), fontSize = 13.sp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            }
            }

            Column(Modifier.weight(1f).fillMaxHeight()) {
                TopBar(vm, onOpenSettings = { page = Page.Settings.ordinal })
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (Page.entries[page]) {
                        Page.Dashboard -> DashboardPage(vm)
                        Page.Maps -> MapsPage(vm)
                        Page.Media -> MediaPage(vm)
                        Page.Radio -> RadioPage(vm)
                        Page.Trips -> TripsPage(vm)
                        Page.Maintenance -> MaintenancePage(vm)
                        Page.Apps -> AppsPage(vm)
                        Page.Settings -> SettingsPage(vm)
                    }
                }
            }
        }
        AlertBanner(alert, vm::dismissAlert, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
        if (alert == null) {
            ServiceBanner(
                serviceBanner,
                onOpen = { page = Page.Maintenance.ordinal; serviceBanner?.let { vm.dismissMaintenanceBanner(it.item.id, snoozeDay = false) } },
                onLater = { serviceBanner?.let { vm.dismissMaintenanceBanner(it.item.id, snoozeDay = true) } },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            )
        }
        }
        }
    }
}

@Composable
private fun AlertBanner(alert: CarAlert?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (alert == null) return
    val danger = alert.level == AlertLevel.DANGER
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(
        initialValue = 1f,
        targetValue = if (danger) 0.6f else 1f,
        animationSpec = infiniteRepeatable(tween(450), RepeatMode.Reverse),
        label = "blinkAlpha",
    )
    // Battery is shown with one decimal (12.4 V); everything else as a whole number.
    val shown: Any = if (alert.source == AlertSource.BATTERY) alert.value else alert.value.roundToInt()
    val message = stringResource(
        when (alert.source) {
            AlertSource.COOLANT -> if (danger) R.string.alert_coolant_danger else R.string.alert_coolant_warn
            AlertSource.OIL -> if (danger) R.string.alert_oil_danger else R.string.alert_oil_warn
            AlertSource.BATTERY -> if (danger) R.string.alert_battery_danger else R.string.alert_battery_warn
            AlertSource.FUEL -> if (danger) R.string.alert_fuel_danger else R.string.alert_fuel_warn
        },
        shown,
    )
    val icon = when (alert.source) {
        AlertSource.BATTERY -> Icons.Rounded.BatteryAlert
        AlertSource.FUEL -> Icons.Rounded.LocalGasStation
        else -> Icons.Rounded.Warning
    }
    val fg = if (danger) Color.White else Color(0xFF1A1200)
    Row(
        modifier
            .fillMaxWidth(0.72f)
            .alpha(blink)
            .clip(RoundedCornerShape(22.dp))
            .background(if (danger) Danger else Warn)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(40.dp), tint = fg)
        Text(message, Modifier.weight(1f), color = fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Box(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(fg.copy(alpha = 0.18f))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 22.dp, vertical = 12.dp),
        ) { Text(stringResource(R.string.alert_dismiss), color = fg, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun TopBar(vm: CarViewModel, onOpenSettings: () -> Unit) {
    val status by vm.obdStatus.collectAsStateWithLifecycle()
    // Formatted here so the bar only recomposes when the displayed minute actually changes.
    val clock by produceState("") {
        val format = DateFormat.getTimeInstance(DateFormat.SHORT)
        while (true) {
            value = format.format(Date())
            delay(1000)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(clock, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        val (text, color) = when (status) {
            ObdStatus.Connected -> stringResource(R.string.obd_connected) to MaterialTheme.colorScheme.primary
            ObdStatus.Connecting -> stringResource(R.string.obd_connecting) to Warn
            ObdStatus.Disconnected -> stringResource(R.string.obd_disconnected) to MaterialTheme.colorScheme.onSurfaceVariant
            is ObdStatus.Error -> stringResource(R.string.obd_error) to Danger
        }
        // Tapping the status goes straight to the OBD settings — the first thing a new user needs.
        Row(
            Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpenSettings).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(50)).background(color))
            Text(text, fontSize = 16.sp, color = color)
        }
    }
}

/** Calm reminder (not an alarm): shown only while stopped, once per session per item. */
@Composable
private fun ServiceBanner(
    status: MaintenanceStatus?,
    onOpen: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (status == null) return
    val name = stringResource(maintenanceName(status.item.id))
    val message = stringResource(
        if (status.state == DueState.OVERDUE) R.string.maint_banner_overdue else R.string.maint_banner_due,
        name,
    )
    Row(
        modifier
            .fillMaxWidth(0.72f)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF21B2440))
            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(22.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Icons.Rounded.Build, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
        Text(message, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f))
                .clickable(onClick = onLater).padding(horizontal = 20.dp, vertical = 12.dp),
        ) { Text(stringResource(R.string.maint_later), fontSize = 18.sp) }
        Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 12.dp),
        ) { Text(stringResource(R.string.maint_open), fontSize = 18.sp, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold) }
    }
}

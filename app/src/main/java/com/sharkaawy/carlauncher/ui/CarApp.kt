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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SmartDisplay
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.AlertLevel
import com.sharkaawy.carlauncher.data.AlertSource
import com.sharkaawy.carlauncher.data.CarAlert
import com.sharkaawy.carlauncher.data.DueState
import com.sharkaawy.carlauncher.data.MaintenanceStatus
import com.sharkaawy.carlauncher.ui.pages.maintenanceName
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import com.sharkaawy.carlauncher.obd.ObdStatus
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.LocalBackdropSize
import com.sharkaawy.carlauncher.ui.components.LocalLite
import com.sharkaawy.carlauncher.ui.components.LocalBands
import com.sharkaawy.carlauncher.data.Battery
import com.sharkaawy.carlauncher.data.BatteryState
import androidx.compose.material.icons.rounded.CheckCircle
import com.sharkaawy.carlauncher.ui.components.StepBackground
import com.sharkaawy.carlauncher.data.themed
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.sharkaawy.carlauncher.ui.pages.AppsPage
import com.sharkaawy.carlauncher.ui.pages.DashboardPage
import com.sharkaawy.carlauncher.ui.pages.LockedNotice
import com.sharkaawy.carlauncher.ui.pages.MediaPage
import com.sharkaawy.carlauncher.ui.pages.RadioPage
import com.sharkaawy.carlauncher.ui.pages.FaultsPage
import com.sharkaawy.carlauncher.ui.pages.MaintenancePage
import com.sharkaawy.carlauncher.ui.pages.MapsPage
import com.sharkaawy.carlauncher.ui.pages.SettingsPage
import com.sharkaawy.carlauncher.ui.pages.TripsPage
import com.sharkaawy.carlauncher.ui.pages.YouTubePage
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private enum class Page(val labelRes: Int, val icon: ImageVector) {
    Dashboard(R.string.nav_dashboard, Icons.Rounded.Speed),
    Maps(R.string.nav_maps, Icons.Rounded.Map),
    Media(R.string.nav_media, Icons.Rounded.MusicNote),
    YouTube(R.string.nav_youtube, Icons.Rounded.SmartDisplay),
    Radio(R.string.nav_radio, Icons.Rounded.Radio),
    Trips(R.string.nav_trips, Icons.Rounded.History),
    Faults(R.string.nav_faults, Icons.Rounded.ReportProblem),
    Maintenance(R.string.nav_maintenance, Icons.Rounded.Build),
    Apps(R.string.nav_apps, Icons.Rounded.Apps),
    Settings(R.string.nav_settings, Icons.Rounded.Settings),
}

@Composable
private fun RailItem(page: Page, selected: Boolean, labels: Boolean, iconDp: Int, badge: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = if (labels) 6.dp else 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box {
            Icon(
                page.icon, if (labels) null else stringResource(page.labelRes), Modifier.size(if (labels) (iconDp - 4).dp else iconDp.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (badge) Box(Modifier.align(Alignment.TopEnd).size(13.dp).clip(CircleShape).background(Danger))
        }
        if (labels) Text(
            stringResource(page.labelRes), fontSize = 13.sp, maxLines = 1,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun CarApp(vm: CarCore) {
    val accentIndex by vm.accentIndex.collectAsStateWithLifecycle()
    val alert by vm.alert.collectAsStateWithLifecycle()
    val serviceBanner by vm.maintenanceBanner.collectAsStateWithLifecycle()
    val fullScreen by vm.fullScreen.collectAsStateWithLifecycle()
    val marginTop by vm.marginTopDp.collectAsStateWithLifecycle()
    val marginBottom by vm.marginBottomDp.collectAsStateWithLifecycle()
    val lite by vm.liteMode.collectAsStateWithLifecycle()
    // Without a licence for this unit (after the trial) the look falls back to the plain one: no glass, no colour steps, no Cairo.
    val themeStatus by vm.themeStatus.collectAsStateWithLifecycle()
    val themed = themeStatus.themed
    val statuses by vm.maintenanceStatuses.collectAsStateWithLifecycle()
    val restricted by vm.restricted.collectAsStateWithLifecycle()
    val serviceDue = if (restricted) 0 else statuses.count { it.state == DueState.SOON || it.state == DueState.OVERDUE }
    val useCairo by vm.useCairo.collectAsStateWithLifecycle()
    val fontScale by vm.fontScalePct.collectAsStateWithLifecycle()
    val uiScale by vm.uiScalePct.collectAsStateWithLifecycle()
    val railIcon by vm.railIconDp.collectAsStateWithLifecycle()
    val railSide by vm.railSide.collectAsStateWithLifecycle()
    val look by vm.look.collectAsStateWithLifecycle()
    CarTheme(if (themed) Accents[accentIndex.coerceIn(Accents.indices)] else PlainAccent, if (useCairo && themed) appFontFamily() else null, fontScale, uiScale) {
        var page by rememberSaveable { mutableIntStateOf(0) }
        // The Radio button opens the unit's own radio app, which needs the app list.
        LaunchedEffect(Unit) { vm.refreshApps() }
        // This is the launcher: Back goes to the dashboard and never closes the app.
        // A video can take the whole screen: the rail and the top bar go away until Back or the exit button.
        var fullscreen by remember { mutableStateOf(false) }
        LaunchedEffect(page) { if (page != Page.YouTube.ordinal) fullscreen = false }
        BackHandler { if (fullscreen) fullscreen = false else page = Page.Dashboard.ordinal }
        var backdrop by remember { mutableStateOf(IntSize.Zero) }
        CompositionLocalProvider(LocalBackdropSize provides backdrop, LocalLite provides (lite || !themed), LocalBands provides Looks[look.coerceIn(Looks.indices)].bands) {
        Box(Modifier.fillMaxSize().onSizeChanged { backdrop = it }) {
        if (themed) StepBackground() else Box(Modifier.fillMaxSize().background(PlainBackground))
        // The side bar sits on the left by default, also in Arabic (Settings ← Appearance can move it to the right, or make it follow
        // the language). Only the bar's edge changes: the pages keep reading in the language's own direction.
        val textDir = androidx.compose.ui.platform.LocalLayoutDirection.current
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val barDir = when (railSide) { 0 -> LayoutDirection.Ltr; 1 -> LayoutDirection.Rtl; else -> textDir }
        CompositionLocalProvider(LocalLayoutDirection provides barDir) {
        Row(
            Modifier
                .fillMaxSize()
                // Many head units keep reporting room for a status bar that is hidden, which left an empty strip at the top.
                // The keyboard is not part of this: some units never tell the app that it went away again, and the screen then stayed squeezed
                // into the top half after a search. The keyboard simply draws over the page (the window pans when a field is hidden).
                .windowInsetsPadding(
                    if (fullScreen) androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
                    else androidx.compose.foundation.layout.WindowInsets.safeDrawing.exclude(androidx.compose.foundation.layout.WindowInsets.ime),
                )
                // Space the owner chose to keep free for keys or bars the unit draws over the app (Settings → Look and screen).
                .padding(top = marginTop.dp, bottom = marginBottom.dp)
                // A tap on anything that is not a button or a field closes the keyboard (some units never close it by themselves).
                .pointerInput(Unit) { detectTapGestures(onTap = { focusManager.clearFocus(force = true); keyboard?.hide() }) },
        ) {
            // Navigation rail sits on the start edge, so it mirrors automatically in Arabic (RTL).
            // Short screens (under 700 dp tall, common on cheap head units): icons only, and the rail scrolls.
            if (!fullscreen) BoxWithConstraints(Modifier.width((railIcon + 72).dp).fillMaxHeight()) {
            // Labels under the icons only when every item fits with them (a bigger font or a shorter screen needs the room);
            // otherwise icons only. Either way the list scrolls, and Settings stays pinned at the bottom so it can never be cut off.
            val perItem = railIcon.dp + 4.dp + 22.dp * (fontScale / 100f) + 12.dp + 4.dp
            val labels = maxHeight >= perItem * Page.entries.size + 56.dp
            Glass(Modifier.fillMaxSize().padding(12.dp), RoundedCornerShape(28.dp)) {
            Column(Modifier.fillMaxSize().padding(vertical = 8.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Page.entries.forEachIndexed { i, p ->
                        if (p != Page.Settings) RailItem(p, i == page, labels, railIcon, badge = p == Page.Maintenance && serviceDue > 0) {
                            if (p == Page.Radio && vm.openRadioApp()) Unit else page = i
                        }
                    }
                }
                RailItem(Page.Settings, page == Page.Settings.ordinal, labels, railIcon, badge = false) { page = Page.Settings.ordinal }
            }
            }
            }

            CompositionLocalProvider(LocalLayoutDirection provides textDir) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!fullscreen) TopBar(vm, showPlayer = page != Page.Dashboard.ordinal && page != Page.Media.ordinal, compact = true, onOpenSettings = { page = Page.Settings.ordinal }, onOpenMedia = { page = Page.Media.ordinal }, onOpenFaults = { page = Page.Faults.ordinal })
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (Page.entries[page]) {
                        Page.Dashboard -> DashboardPage(vm, onOpenMaps = { page = Page.Maps.ordinal }, onActivate = { page = Page.Settings.ordinal }, onOpenTrips = { page = Page.Trips.ordinal }, onOpenMedia = { page = Page.Media.ordinal })
                        Page.Maps -> MapsPage(vm)
                        Page.Media -> MediaPage(vm)
                        Page.YouTube -> YouTubePage(vm, fullscreen) { fullscreen = it }
                        Page.Radio -> RadioPage(onOpenApps = { page = Page.Apps.ordinal })
                        Page.Trips -> if (restricted) LockedNotice { page = Page.Settings.ordinal } else TripsPage(vm)
                        Page.Faults -> if (restricted) LockedNotice { page = Page.Settings.ordinal } else FaultsPage(vm)
                        Page.Maintenance -> if (restricted) LockedNotice { page = Page.Settings.ordinal } else MaintenancePage(vm)
                        Page.Apps -> AppsPage(vm)
                        Page.Settings -> SettingsPage(vm)
                    }
                }
            }
            }
        }
        }
        AlertBanner(alert, vm::dismissAlert, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
        val travel by vm.travelCard.collectAsStateWithLifecycle()
        if (alert == null && serviceBanner == null) travel?.let { TravelBanner(it, vm::travelOk, vm::travelLater, Modifier.align(Alignment.TopCenter).padding(top = 12.dp)) }
        if (alert == null) {
            ServiceBanner(
                serviceBanner,
                onOpen = { page = Page.Maintenance.ordinal; serviceBanner?.let { vm.dismissMaintenanceBanner(it.item.id, snoozeDay = false) } },
                onLater = { serviceBanner?.let { vm.dismissMaintenanceBanner(it.item.id, snoozeDay = true) } },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            )
        }
        val renewDays by vm.renewNotice.collectAsStateWithLifecycle()
        if (alert == null && serviceBanner == null && travel == null) renewDays?.let { d ->
            RenewBanner(d, onOk = vm::renewNoticeSeen, onOpen = { vm.renewNoticeSeen(); page = Page.Settings.ordinal }, modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
        }
        // night dimming: a dark veil over everything (it takes no touches)
        val veil by vm.nightVeil.collectAsStateWithLifecycle()
        if (veil > 0f) Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = veil)))
        }
        }
    }
}

@Composable
private fun AlertBanner(alert: CarAlert?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (alert == null) return
    val danger = alert.level == AlertLevel.DANGER
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f,
        targetValue = if (danger && !LocalLite.current) 0.72f else 1f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "pulseAlpha",
    )
    val parts = alertParts(alert)
    val icon = when (alert.source) {
        AlertSource.COOLANT, AlertSource.OIL, AlertSource.GEARBOX -> Icons.Rounded.Thermostat
        AlertSource.BATTERY -> Icons.Rounded.BatteryAlert
        AlertSource.FUEL -> Icons.Rounded.LocalGasStation
        AlertSource.SPEED -> Icons.Rounded.Speed
        else -> Icons.Rounded.Warning
    }
    // Amber for "look at it", red for "act now"; the card itself stays dark so the colour is what the eye catches.
    val accent = if (danger) Danger else Warn
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier
            .fillMaxWidth(0.66f)
            .widthIn(max = 860.dp)
            .clip(shape)
            .background(Color(0xF2101826))
            .border(3.dp, accent.copy(alpha = pulse), shape)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        val limit = alert.limit?.roundToInt()
        if (alert.source == AlertSource.SPEED && limit != null) {
            // Like the round road sign: the limit in a red ring, so it is clear what the number below is measured against.
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(Color.White).border(8.dp, Danger, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("$limit", color = Color(0xFF101826), fontSize = if (limit >= 100) 28.sp else 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
        } else Box(Modifier.size(72.dp).clip(CircleShape).background(accent.copy(alpha = pulse)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(46.dp), tint = Color(0xFF1A1200))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(parts.title), color = accent, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            if (parts.number.isNotEmpty()) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(parts.number, color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(parts.unitRes?.let { stringResource(it) } ?: parts.unit, color = Color.White.copy(alpha = 0.75f), fontSize = 22.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            Text(stringResource(parts.advice), color = Color.White, fontSize = 20.sp)
            alertDetail(LocalContext.current, alert)?.let { Text(it, color = accent, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(accent)
                .clickable(onClick = onDismiss)
                .padding(horizontal = 24.dp, vertical = 14.dp),
        ) { Text(stringResource(R.string.alert_dismiss), color = Color(0xFF1A1200), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun TopBar(vm: CarCore, showPlayer: Boolean, compact: Boolean, onOpenSettings: () -> Unit, onOpenMedia: () -> Unit, onOpenFaults: () -> Unit) {
    val status by vm.obdStatus.collectAsStateWithLifecycle()
    val obd by vm.obd.collectAsStateWithLifecycle()
    val media by vm.media.collectAsStateWithLifecycle()
    // Formatted here so the bar only recomposes when the displayed minute actually changes.
    val clock by produceState("") {
        val format = DateFormat.getTimeInstance(DateFormat.SHORT)
        while (true) {
            value = format.format(Date())
            delay(1000)
        }
    }
    val date by produceState("") {
        val format = DateFormat.getDateInstance(DateFormat.MEDIUM)
        while (true) {
            value = format.format(Date())
            delay(60_000)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = if (compact) 4.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Only the dashboard has room for a big clock; every other page gets one slim line, so the page below it is as tall as can be.
        if (compact) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(clock, fontSize = 32.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(date, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp))
            }
        } else Column {
            Text(clock, fontSize = 54.sp, fontWeight = FontWeight.Bold)
            Text(date, fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // What is playing, with controls, on every page but the dashboard (which has its own strip) and Media itself.
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (showPlayer && media.active) {
                Glass(Modifier.fillMaxWidth(0.9f).height(56.dp), RoundedCornerShape(28.dp), onClick = onOpenMedia) {
                    Row(
                        Modifier.fillMaxSize().padding(start = 18.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.MusicNote, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            listOfNotNull(media.title, media.artist).joinToString(" · ").ifBlank { stringResource(R.string.media_unknown_title) },
                            Modifier.weight(1f).padding(horizontal = 8.dp), fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        TopBarButton(Icons.Rounded.SkipPrevious, vm::mediaPrevious)
                        TopBarButton(if (media.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, vm::mediaToggle)
                        TopBarButton(Icons.Rounded.SkipNext, vm::mediaNext)
                    }
                }
            }
        }

        // What the unit is connected to, at a glance (dim = off / nothing there).
        val icons by vm.statusIcons.collectAsStateWithLifecycle()
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusIcon(if (icons.gps) Icons.Rounded.LocationOn else Icons.Rounded.LocationOff, icons.gps)
            StatusIcon(if (icons.wifi) Icons.Rounded.Wifi else Icons.Rounded.WifiOff, icons.wifi)
            StatusIcon(if (icons.bluetooth) Icons.Rounded.Bluetooth else Icons.Rounded.BluetoothDisabled, icons.bluetooth)
            StatusIcon(Icons.Rounded.Usb, icons.usb)
        }
        // Fuel level, with the same warning colours as the alerts.
        val th by vm.thresholds.collectAsStateWithLifecycle()
        val level by vm.fuelLevel.collectAsStateWithLifecycle()
        level?.pct?.let { f ->
            val tint = when {
                f <= th.fuelDanger -> Danger
                f <= th.fuelWarn -> Warn
                else -> MaterialTheme.colorScheme.onSurface
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.LocalGasStation, null, Modifier.size(24.dp), tint = if (tint == MaterialTheme.colorScheme.onSurface) MaterialTheme.colorScheme.onSurfaceVariant else tint)
                Text("${f.roundToInt()}%", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = tint)
            }
        }
        // The car's health at a glance: the check-engine lamp and the stored codes, read in the background. Tap = the faults page.
        val mil by vm.mil.collectAsStateWithLifecycle()
        mil?.let { m ->
            val bad = m.on || m.count > 0
            val tint = if (bad) Danger else Healthy
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.18f)).clickable(onClick = onOpenFaults).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(if (bad) Icons.Rounded.Warning else Icons.Rounded.CheckCircle, null, Modifier.size(22.dp), tint = tint)
                Text(
                    if (bad) stringResource(R.string.health_faults, m.count) else stringResource(R.string.health_ok),
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1,
                )
            }
        }
        // Battery voltage at a glance (the first sign of a dying battery or a weak alternator), and whether the alternator is charging.
        obd.voltage?.let { v ->
            val state = Battery.state(v, obd.rpm)
            val tint = when (state) {
                BatteryState.Charging -> Healthy
                BatteryState.NotCharging, BatteryState.Low -> Warn
                else -> MaterialTheme.colorScheme.onSurface
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    if (state == BatteryState.NotCharging || state == BatteryState.Low) Icons.Rounded.BatteryAlert else Icons.Rounded.BatteryChargingFull, null, Modifier.size(24.dp),
                    tint = if (tint == MaterialTheme.colorScheme.onSurface) MaterialTheme.colorScheme.onSurfaceVariant else tint,
                )
                Text("%.1f V".format(v), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = tint)
                when (state) {
                    BatteryState.Charging -> R.string.battery_charging
                    BatteryState.NotCharging -> R.string.battery_not_charging
                    BatteryState.Low -> R.string.battery_low
                    else -> null
                }?.let { Text(stringResource(it), fontSize = 14.sp, color = tint, maxLines = 1) }
            }
        }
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

@Composable
private fun StatusIcon(icon: ImageVector, on: Boolean) {
    Icon(
        icon, null, Modifier.size(32.dp),
        tint = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
    )
}

@Composable
private fun TopBarButton(icon: ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(32.dp))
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

/**
 * The fuel plan's line: the car at the start, the stations ahead as dots, green while the fuel lasts, amber in the reserve and red
 * past it, with the advised station ringed.
 */
@Composable
private fun FuelLine(a: com.sharkaawy.carlauncher.data.FuelAdvice, emptyKm: Int, modifier: Modifier = Modifier) {
    val span = maxOf(emptyKm + 30, a.next.km + a.gapKm, 80).coerceAtMost(com.sharkaawy.carlauncher.data.FuelPlan.MAX_KM).toFloat()
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val green = Color(0xFF69F0AE); val amber = Color(0xFFFFD740); val red = Color(0xFFFF8A80)
    val stops = a.ahead.filter { it.km <= span }
    Column(modifier) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val y = size.height / 2
            val pad = 13.dp.toPx()
            val w = size.width - 2 * pad
            fun x(km: Float): Float { val f = (km / span).coerceIn(0f, 1f); return if (rtl) size.width - pad - f * w else pad + f * w }
            val usable = a.usableKm.coerceAtLeast(0).toFloat()
            val reserveEnd = minOf(maxOf(emptyKm.toFloat(), usable), span)
            val stroke = 6.dp.toPx()
            drawLine(green, androidx.compose.ui.geometry.Offset(x(0f), y), androidx.compose.ui.geometry.Offset(x(usable), y), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(amber, androidx.compose.ui.geometry.Offset(x(usable), y), androidx.compose.ui.geometry.Offset(x(reserveEnd), y), stroke)
            drawLine(red, androidx.compose.ui.geometry.Offset(x(reserveEnd), y), androidx.compose.ui.geometry.Offset(x(span), y), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
            stops.forEach { s ->
                val chosen = s.km == a.next.km && a.kind == com.sharkaawy.carlauncher.data.FuelAdvice.NEXT
                drawCircle(Color(0xFF1B2440), if (chosen) 10.dp.toPx() else 7.dp.toPx(), androidx.compose.ui.geometry.Offset(x(s.km.toFloat()), y))
                drawCircle(if (chosen) amber else Color.White, if (chosen) 10.dp.toPx() else 7.dp.toPx(), androidx.compose.ui.geometry.Offset(x(s.km.toFloat()), y), style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
            }
            drawCircle(Color.White, 9.dp.toPx(), androidx.compose.ui.geometry.Offset(x(0f), y))
            drawCircle(Color(0xFF1B2440), 4.dp.toPx(), androidx.compose.ui.geometry.Offset(x(0f), y))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.travel_fuel_you), fontSize = 14.sp, color = Color.White.copy(alpha = 0.75f))
            Spacer(Modifier.weight(1f))
            if (a.kind == com.sharkaawy.carlauncher.data.FuelAdvice.NEXT) {
                Text("⛽ " + stringResource(R.string.travel_fuel_km, a.next.km), fontSize = 14.sp, color = amber)
                Spacer(Modifier.weight(1f))
            }
            Text(stringResource(R.string.travel_fuel_empty) + " · " + stringResource(R.string.travel_fuel_km, emptyKm.coerceAtLeast(0)), fontSize = 14.sp, color = red)
        }
    }
}

/** The travel card: a break after hours of driving, the engine slowly heating, the next prayer. Calm, no sound. */
/** The yearly licence ends soon: once 30 days before, once 7 days before. Renewing is done in the phone app. */
@Composable
internal fun RenewBanner(days: Int, onOk: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val tone = Color(if (days <= 7) 0xFFFF8A65 else 0xFFFFD54F)
    Row(
        modifier.fillMaxWidth(0.72f).clip(RoundedCornerShape(22.dp)).background(Color(0xF21B2440))
            .border(1.5.dp, tone, RoundedCornerShape(22.dp)).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.renew_banner_title, days, days), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = tone)
            Text(stringResource(R.string.renew_banner_body), fontSize = 17.sp)
        }
        Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f)).clickable(onClick = onOpen).padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.renew_banner_details), fontSize = 17.sp)
        }
        Box(Modifier.clip(RoundedCornerShape(14.dp)).background(tone).clickable(onClick = onOk).padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text(stringResource(R.string.renew_banner_ok), fontSize = 17.sp, color = Color(0xFF10221A), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TravelBanner(card: com.sharkaawy.carlauncher.CarCore.TravelCard, onOk: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val t = travelText(LocalContext.current, card)
    val tone = Color(t.tone)
    Row(
        modifier.fillMaxWidth(0.72f).clip(RoundedCornerShape(22.dp)).background(Color(0xF21B2440))
            .border(1.5.dp, tone, RoundedCornerShape(22.dp)).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = tone)
            Text(t.body, fontSize = 17.sp)
            if (card is com.sharkaawy.carlauncher.CarCore.TravelCard.Fuel) FuelLine(card.advice, card.emptyKm, Modifier.fillMaxWidth().padding(top = 10.dp))
        }
        t.later?.let {
            Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f)).clickable(onClick = onLater).padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text(it, fontSize = 17.sp)
            }
        }
        Box(Modifier.clip(RoundedCornerShape(14.dp)).background(tone).clickable(onClick = onOk).padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text(t.ok, fontSize = 17.sp, color = Color(0xFF10221A), fontWeight = FontWeight.Bold)
        }
    }
}

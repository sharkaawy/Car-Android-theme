package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.fillMaxHeight
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import com.sharkaawy.carlauncher.data.preferredRadioApp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.sharkaawy.carlauncher.ui.Danger
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.Language
import com.sharkaawy.carlauncher.data.ObdMode
import com.sharkaawy.carlauncher.data.WelcomeMode
import com.sharkaawy.carlauncher.obd.BtKind
import com.sharkaawy.carlauncher.obd.ObdStatus
import com.sharkaawy.carlauncher.obd.btKind
import com.sharkaawy.carlauncher.ui.Accents
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import com.sharkaawy.carlauncher.ui.components.Stepper

/** The settings are split into groups; the list on the side picks one and only its sections are shown. */
private enum class Group(val labelRes: Int, val icon: ImageVector) {
    Car(R.string.settings_cat_car, Icons.Rounded.DirectionsCar),
    Alerts(R.string.settings_cat_alerts, Icons.Rounded.NotificationsActive),
    Display(R.string.settings_cat_display, Icons.Rounded.Palette),
    Media(R.string.settings_cat_media, Icons.Rounded.MusicNote),
    Phone(R.string.settings_cat_phone, Icons.Rounded.Smartphone),
    System(R.string.settings_cat_system, Icons.Rounded.PowerSettingsNew),
    About(R.string.settings_cat_about, Icons.Rounded.Info),
}

private val LocalGroup = compositionLocalOf { Group.Car }

@Composable
private fun Section(title: String, group: Group, content: @Composable () -> Unit) {
    if (LocalGroup.current != group) return
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun kindLabel(kind: BtKind) = when (kind) {
    BtKind.CLASSIC -> stringResource(R.string.bt_kind_classic)
    BtKind.LE -> stringResource(R.string.bt_kind_le)
    BtKind.DUAL -> stringResource(R.string.bt_kind_dual)
    BtKind.UNKNOWN -> "?"
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    GlassChip(selected, onClick, shape = RoundedCornerShape(14.dp)) {
        Text(
            text, fontSize = 18.sp,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun SettingsPage(vm: CarCore) {
    var editingTexts by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (editingTexts) TextEditor(vm) { editingTexts = false } else SettingsContent(vm) { editingTexts = true }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SettingsContent(vm: CarCore, onEditTexts: () -> Unit) {
    val context = LocalContext.current
    val mode by vm.obdMode.collectAsStateWithLifecycle()
    val status by vm.obdStatus.collectAsStateWithLifecycle()
    val btAddress by vm.btAddress.collectAsStateWithLifecycle()
    val accent by vm.accentIndex.collectAsStateWithLifecycle()
    var host by remember { mutableStateOf(vm.prefs.wifiHost) }
    var port by remember { mutableStateOf(vm.prefs.wifiPort.toString()) }
    var auto by remember { mutableStateOf(vm.prefs.autoConnect) }
    val resumes by vm.resumes.collectAsStateWithLifecycle()
    // Re-read the paired list whenever the app comes back to the front (e.g. after pairing in system settings).
    val devices = remember(resumes) { vm.pairedDevices() }
    var btSettingsFailed by remember { mutableStateOf(false) }
    val bleFound by vm.bleFound.collectAsStateWithLifecycle()
    val scanning by vm.bleScanning.collectAsStateWithLifecycle()
    val bleFailed by vm.bleScanFailed.collectAsStateWithLifecycle()
    var scanned by remember { mutableStateOf(false) }
    val apps by vm.apps.collectAsStateWithLifecycle()

    var picked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    val group = Group.entries[picked.coerceIn(0, Group.entries.size - 1)]
    Row(Modifier.fillMaxSize()) {
    // The list of groups: always on the screen, scrolls on a short one.
    Column(
        Modifier.width(230.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Group.entries.forEachIndexed { i, g ->
            val on = g == group
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { picked = i }.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(g.icon, null, Modifier.size(28.dp), tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(g.labelRes), fontSize = 18.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalGroup provides group) {
    Column(
        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Section(stringResource(R.string.settings_obd), Group.Car) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.settings_mode_bt), mode == ObdMode.BLUETOOTH) { vm.setObdMode(ObdMode.BLUETOOTH) }
                Chip(stringResource(R.string.settings_mode_ble), mode == ObdMode.BLE) { vm.setObdMode(ObdMode.BLE) }
                Chip(stringResource(R.string.settings_mode_wifi), mode == ObdMode.WIFI) { vm.setObdMode(ObdMode.WIFI) }
            }

            if (mode != ObdMode.WIFI) {
                val ble = mode == ObdMode.BLE
                Text(stringResource(R.string.settings_device), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!vm.bluetoothAvailable()) {
                    Text(stringResource(R.string.settings_bt_unavailable), color = Warn)
                } else {
                    Text(
                        stringResource(if (ble) R.string.settings_ble_hint else R.string.settings_bt_pair_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlassChip(false, {
                            btSettingsFailed = !runCatching {
                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.isSuccess
                        }) {
                            Text(stringResource(R.string.settings_open_bt), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                        }
                        if (ble) {
                            GlassChip(scanning, { scanned = true; vm.scanBle() }) {
                                Text(
                                    stringResource(if (scanning) R.string.settings_ble_scanning else R.string.settings_ble_scan), fontSize = 18.sp,
                                    color = if (scanning) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                    if (btSettingsFailed) Text(stringResource(R.string.settings_bt_settings_missing), color = Warn, fontSize = 14.sp)
                }
                if (vm.bluetoothAvailable()) {
                    if (devices.isNotEmpty()) {
                        Text(stringResource(R.string.settings_paired), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            devices.forEach { d ->
                                val name = runCatching { d.name }.getOrNull() ?: d.address
                                val kind = runCatching { btKind(d.type) }.getOrDefault(BtKind.UNKNOWN)
                                Chip("$name · ${kindLabel(kind)}", d.address == btAddress) { vm.setBtAddress(d.address) }
                            }
                        }
                    } else if (!ble) {
                        Text(stringResource(R.string.settings_no_device), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (ble) {
                        if (bleFound.isNotEmpty()) {
                            Row(Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                bleFound.forEach { d ->
                                    Chip("${d.name ?: d.address} · ${d.rssi} dBm", d.address == btAddress) { vm.setBtAddress(d.address) }
                                }
                            }
                        } else if (bleFailed) {
                            Text(stringResource(R.string.settings_ble_failed), color = Warn, fontSize = 14.sp)
                        } else if (scanned && !scanning) {
                            Text(stringResource(R.string.settings_ble_none), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        }
                    }
                    // A BLE-only dongle cannot be opened as a serial port, and a classic one has no GATT service.
                    val chosen = devices.firstOrNull { it.address == btAddress }?.let { runCatching { btKind(it.type) }.getOrNull() }
                    if (mode == ObdMode.BLUETOOTH && chosen == BtKind.LE) {
                        Text(stringResource(R.string.settings_kind_is_le), color = Warn, fontSize = 14.sp)
                        Chip(stringResource(R.string.settings_mode_ble), false) { vm.setObdMode(ObdMode.BLE) }
                    } else if (ble && chosen == BtKind.CLASSIC) {
                        Text(stringResource(R.string.settings_kind_is_classic), color = Warn, fontSize = 14.sp)
                        Chip(stringResource(R.string.settings_mode_bt), false) { vm.setObdMode(ObdMode.BLUETOOTH) }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        host, { host = it; vm.prefs.wifiHost = it.trim() },
                        label = { Text(stringResource(R.string.settings_host)) },
                        singleLine = true, modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        port, { port = it; it.toIntOrNull()?.let { p -> vm.prefs.wifiPort = p } },
                        label = { Text(stringResource(R.string.settings_port)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.weight(1f),
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(auto, { auto = it; vm.prefs.autoConnect = it })
                Text(stringResource(R.string.settings_auto_connect))
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (status is ObdStatus.Disconnected || status is ObdStatus.Error) {
                    Button({ vm.connectObd() }) { Text(stringResource(R.string.settings_connect), fontSize = 18.sp) }
                }
                if (status !is ObdStatus.Disconnected) {
                    TextButton({ vm.disconnectObd() }) { Text(stringResource(R.string.settings_disconnect), fontSize = 18.sp) }
                }
                Text(
                    when (val s = status) {
                        ObdStatus.Connected -> stringResource(R.string.obd_connected)
                        ObdStatus.Connecting -> stringResource(R.string.obd_connecting)
                        ObdStatus.Disconnected -> stringResource(R.string.obd_disconnected)
                        is ObdStatus.Error -> stringResource(R.string.obd_error) + ": " + s.message
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Section(stringResource(R.string.settings_alerts), Group.Alerts) {
            val th by vm.thresholds.collectAsStateWithLifecycle()
            val soundOn by vm.alertSound.collectAsStateWithLifecycle()
            var showLimits by remember { mutableStateOf(false) }
            // 0 = off. Below 60 is not a useful limit, so the stepper jumps between "off" and 60.
            val offLabel = stringResource(R.string.alert_off)
            Stepper(
                stringResource(R.string.alert_speed_at), th.speedLimit, "",
                { if (it == 0) offLabel else "$it km/h" }, step = 10,
            ) {
                val next = when {
                    it <= 0 -> 0
                    it < 60 -> if (th.speedLimit == 0) 60 else 0
                    else -> it.coerceAtMost(220)
                }
                vm.setThresholds(th.copy(speedLimit = next))
            }
            if (th.speedLimit > 0) {
                // The second, stronger warning: red card, and the beep repeats at the danger interval.
                Stepper(
                    stringResource(R.string.alert_speed_danger_at), th.speedDangerAt(), "", { "$it km/h" }, step = 5,
                ) { vm.setThresholds(th.copy(speedDanger = it.coerceIn(th.speedLimit + 5, 260))) }
            }
            val tone by vm.alertTone.collectAsStateWithLifecycle()
            val toneNames = stringArrayResource(R.array.alert_tones)
            Stepper(stringResource(R.string.alert_tone), tone, "", { toneNames.getOrElse(it) { "" } }) { vm.setAlertTone(it.coerceIn(0, toneNames.size - 1)) }
            var showTones by remember { mutableStateOf(false) }
            val byGroup by vm.toneByGroup.collectAsStateWithLifecycle()
            val sameLabel = stringResource(R.string.alert_tone_same)
            GlassChip(showTones, { showTones = !showTones }) {
                Text(
                    stringResource(if (showTones) R.string.alert_tones_hide else R.string.alert_tones_show),
                    fontSize = 18.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    color = if (showTones) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (showTones) {
                val groupNames = stringArrayResource(R.array.alert_groups)
                com.sharkaawy.carlauncher.data.AlertGroup.values().forEach { g ->
                    Stepper(groupNames[g.ordinal], byGroup[g] ?: -1, "", { if (it < 0) sameLabel else toneNames.getOrElse(it) { "" } }) {
                        vm.setToneOf(g, it.coerceIn(-1, toneNames.size - 1))
                    }
                }
            }
            val cardSec by vm.alertCardSec.collectAsStateWithLifecycle()
            Stepper(stringResource(R.string.alert_card_time), cardSec, "", { if (it == 0) context.getString(R.string.alert_until_ok) else context.getString(R.string.alert_seconds, it) }, step = 5) { vm.setAlertCardSec(it) }
            val warnRepeats by vm.warnRepeats.collectAsStateWithLifecycle()
            Stepper(stringResource(R.string.alert_warn_repeats), warnRepeats, "", { context.getString(R.string.alert_times, it) }) { vm.setWarnRepeats(it) }
            val dangerSec by vm.dangerRepeatSec.collectAsStateWithLifecycle()
            Stepper(stringResource(R.string.alert_danger_repeat), dangerSec, "", { context.getString(R.string.alert_every_seconds, it) }) { vm.setDangerRepeatSec(it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(th.batteryEngineOff, { vm.setThresholds(th.copy(batteryEngineOff = it)) })
                Text(stringResource(R.string.alert_battery_engine_off))
            }
            Text(stringResource(R.string.alert_battery_engine_off_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(th.smart, { vm.setThresholds(th.copy(smart = it)) })
                Text(stringResource(R.string.alert_smart))
            }
            Text(stringResource(R.string.alert_smart_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            // The banner shows while you are over the limit; this is only about the beep.
            val speedMinutes by vm.speedSoundMinutes.collectAsStateWithLifecycle()
            Stepper(
                stringResource(R.string.alert_speed_beep), speedMinutes, "",
                { if (it == 0) offLabel else context.getString(R.string.alert_every_minutes, it) },
            ) { vm.setSpeedSoundMinutes(it) }
            val loud by vm.loudTempAlarm.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(loud, { vm.setLoudTempAlarm(it) })
                Text(stringResource(R.string.alert_loud_temp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(soundOn, { vm.setAlertSound(it) })
                Text(stringResource(R.string.alert_sound))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val overlayOn by vm.overlayEnabled.collectAsStateWithLifecycle()
            val canOverlay = remember(resumes) { Settings.canDrawOverlays(context) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(overlayOn, { vm.setOverlayEnabled(it) })
                Text(stringResource(R.string.settings_overlay))
            }
            Text(stringResource(R.string.settings_overlay_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            if (overlayOn && !canOverlay) {
                Text(stringResource(R.string.settings_overlay_missing), color = Warn, fontSize = 14.sp)
                Button({
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text(stringResource(R.string.settings_overlay_grant), fontSize = 18.sp) }
            }
            Button({ vm.previewAlert() }) { Text(stringResource(R.string.alert_test), fontSize = 18.sp) }
                GlassChip(showLimits, { showLimits = !showLimits }) {
                    Text(
                        stringResource(if (showLimits) R.string.alert_limits_hide else R.string.alert_limits_show),
                        fontSize = 18.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        color = if (showLimits) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (showLimits) {
            Stepper(stringResource(R.string.alert_coolant_warn_at), th.coolantWarn, "°C") {
                vm.setThresholds(th.copy(coolantWarn = it.coerceIn(80, th.coolantDanger - 1)))
            }
            Stepper(stringResource(R.string.alert_coolant_danger_at), th.coolantDanger, "°C") {
                vm.setThresholds(th.copy(coolantDanger = it.coerceIn(th.coolantWarn + 1, 130)))
            }
            Stepper(stringResource(R.string.alert_oil_warn_at), th.oilWarn, "°C") {
                vm.setThresholds(th.copy(oilWarn = it.coerceIn(100, th.oilDanger - 1)))
            }
            Stepper(stringResource(R.string.alert_oil_danger_at), th.oilDanger, "°C") {
                vm.setThresholds(th.copy(oilDanger = it.coerceIn(th.oilWarn + 1, 170)))
            }
            Stepper(stringResource(R.string.alert_battery_warn_at), th.batteryWarn, "", { "%.1f V".format(it / 10f) }) {
                vm.setThresholds(th.copy(batteryWarn = it.coerceIn(th.batteryDanger + 1, 130)))
            }
            Stepper(stringResource(R.string.alert_battery_danger_at), th.batteryDanger, "", { "%.1f V".format(it / 10f) }) {
                vm.setThresholds(th.copy(batteryDanger = it.coerceIn(100, th.batteryWarn - 1)))
            }
            Stepper(stringResource(R.string.alert_fuel_warn_at), th.fuelWarn, "%") {
                vm.setThresholds(th.copy(fuelWarn = it.coerceIn(th.fuelDanger + 1, 50)))
            }
            Stepper(stringResource(R.string.alert_fuel_danger_at), th.fuelDanger, "%") {
                vm.setThresholds(th.copy(fuelDanger = it.coerceIn(2, th.fuelWarn - 1)))
            }
            }
        }

        Section(stringResource(R.string.settings_trips), Group.Car) {
            Text(stringResource(R.string.settings_fuel_moved), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            val engine by vm.engineTenths.collectAsStateWithLifecycle()
            Stepper(stringResource(R.string.settings_engine), engine, " L", format = { "%.1f L".format(it / 10f) }) { vm.setEngineTenths(it) }
            Text(stringResource(R.string.settings_engine_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }

        Section(stringResource(R.string.settings_travel), Group.Alerts) {
            val rest by vm.restMinutes.collectAsStateWithLifecycle()
            val heatOn by vm.heatTrendOn.collectAsStateWithLifecycle()
            val prayerOn by vm.prayerOn.collectAsStateWithLifecycle()
            val lead by vm.prayerLead.collectAsStateWithLifecycle()
            val method by vm.prayerMethod.collectAsStateWithLifecycle()
            val ctx = LocalContext.current
            Text(stringResource(R.string.settings_travel_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Text(stringResource(R.string.settings_travel_rest), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                com.sharkaawy.carlauncher.data.RestTimer.CHOICES.forEach { m ->
                    Chip(if (m == 0) stringResource(R.string.settings_travel_off) else stringResource(R.string.settings_travel_hours, if (m % 60 == 0) (m / 60).toString() else "%.1f".format(m / 60f)), rest == m) { vm.setRestMinutes(m) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(heatOn, { vm.setHeatTrendOn(it) })
                Column {
                    Text(stringResource(R.string.settings_travel_heat))
                    Text(stringResource(R.string.settings_travel_heat_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
            }
            val borderOn by vm.borderCardOn.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(borderOn, { vm.setBorderCardOn(it) })
                Text(stringResource(R.string.settings_travel_border))
            }
            val fuelPlanOn by vm.fuelPlanOn.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(fuelPlanOn, { vm.setFuelPlanOn(it) })
                Text(stringResource(R.string.settings_travel_fuel))
            }
            if (fuelPlanOn) Text(stringResource(R.string.settings_travel_fuel_note), fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(prayerOn, { vm.setPrayerOn(it) })
                Text(stringResource(R.string.settings_travel_prayer))
            }
            if (prayerOn) {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(10, 15, 30).forEach { m -> Chip(stringResource(R.string.settings_travel_lead, m), lead == m) { vm.setPrayerLead(m) } }
                }
                val names = ctx.resources.getStringArray(R.array.prayer_methods)
                val today = remember(method, resumes) { vm.prayerToday() }
                Text(stringResource(R.string.settings_travel_method), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip(stringResource(R.string.settings_travel_method_auto), method < 0) { vm.setPrayerMethod(-1) }
                    names.forEachIndexed { i, n -> Chip(n, method == i) { vm.setPrayerMethod(i) } }
                }
                if (today == null) Text(stringResource(R.string.settings_travel_no_place), color = Warn, fontSize = 14.sp)
                else {
                    val (m, times) = today
                    Text(stringResource(R.string.settings_travel_in_use, names.getOrElse(m.ordinal) { m.name }), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    Text(
                        com.sharkaawy.carlauncher.data.PrayerTimes.PRAYERS.joinToString("  ·  ") { p -> com.sharkaawy.carlauncher.ui.prayerName(ctx, p) + " " + (times[p]?.let { com.sharkaawy.carlauncher.ui.clockText(it) } ?: "—") },
                        fontSize = 16.sp,
                    )
                }
            }
        }

        Section(stringResource(R.string.settings_maps), Group.Car) {
            val gpsContext = LocalContext.current
            val navMode by vm.navApp.collectAsStateWithLifecycle()
            Text(stringResource(R.string.settings_nav_app), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(R.string.nav_app_auto, R.string.nav_app_osmand, R.string.nav_app_google).forEachIndexed { i, label ->
                    val on = navMode == i
                    GlassChip(on, { vm.setNavApp(i) }) {
                        Text(
                            stringResource(label), fontSize = 17.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Text(stringResource(R.string.settings_nav_app_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            val bubbleOn by vm.navBubble.collectAsStateWithLifecycle()
            val canBubble = remember(resumes) { Settings.canDrawOverlays(gpsContext) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(bubbleOn, { vm.setNavBubble(it) })
                Text(stringResource(R.string.settings_nav_bubble))
            }
            Text(stringResource(R.string.settings_nav_bubble_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            if (bubbleOn && !canBubble) {
                Text(stringResource(R.string.settings_overlay_missing), color = Warn, fontSize = 14.sp)
                Button({
                    runCatching {
                        gpsContext.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + gpsContext.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text(stringResource(R.string.settings_overlay_grant), fontSize = 18.sp) }
            }
            GlassChip(false, {
                runCatching { gpsContext.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text(stringResource(R.string.settings_location_settings), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)) }
            Text(stringResource(R.string.settings_location_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            val autoParking by vm.autoParking.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(autoParking, { vm.setAutoParking(it) })
                Text(stringResource(R.string.settings_auto_parking))
            }
        }

        Section(stringResource(R.string.settings_radio_app), Group.Media) {
            val key by vm.radioAppKey.collectAsStateWithLifecycle()
            val apps by vm.apps.collectAsStateWithLifecycle()
            var picking by remember { mutableStateOf(false) }
            val current = apps.firstOrNull { it.key == key }
            Text(
                current?.label ?: stringResource(R.string.settings_radio_auto, apps.preferredRadioApp()?.label ?: stringResource(R.string.settings_radio_none)),
                fontSize = 18.sp,
            )
            Button({ vm.refreshApps(); picking = true }) { Text(stringResource(R.string.settings_radio_choose), fontSize = 18.sp) }
            if (picking) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { picking = false },
                    title = { Text(stringResource(R.string.settings_radio_app), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
                    text = {
                        androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            item {
                                Text(
                                    stringResource(R.string.settings_radio_automatic), fontSize = 20.sp,
                                    modifier = Modifier.fillMaxWidth().clickable { vm.setRadioApp(""); picking = false }.padding(vertical = 12.dp),
                                )
                            }
                            items(apps.size) { i ->
                                val a = apps[i]
                                Row(
                                    Modifier.fillMaxWidth().clickable { vm.setRadioApp(a.key); picking = false }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    androidx.compose.foundation.Image(a.icon.asImageBitmap(), null, Modifier.size(40.dp))
                                    Text(a.label, fontSize = 20.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = { androidx.compose.material3.TextButton({ picking = false }) { Text(stringResource(R.string.cancel), fontSize = 18.sp) } },
                )
            }
        }

        Section(stringResource(R.string.settings_media), Group.Media) {
            Button({
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text(stringResource(R.string.settings_notification_access), fontSize = 18.sp) }
        }

        Section(stringResource(R.string.settings_screen), Group.Display) {
            val fullScreen by vm.fullScreen.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(fullScreen, { vm.setFullScreen(it) })
                Text(stringResource(R.string.settings_full_screen))
            }
            Text(stringResource(R.string.settings_full_screen_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            val marginTop by vm.marginTopDp.collectAsStateWithLifecycle()
            val marginBottom by vm.marginBottomDp.collectAsStateWithLifecycle()
            Stepper(stringResource(R.string.settings_margin_top), marginTop, " dp", step = 4) { vm.setMarginTopDp(it) }
            Stepper(stringResource(R.string.settings_margin_bottom), marginBottom, " dp", step = 4) { vm.setMarginBottomDp(it) }
            Text(stringResource(R.string.settings_margin_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            // Ready-made looks for the whole screen (background + the accent that suits it).
            Text(stringResource(R.string.settings_look), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val look by vm.look.collectAsStateWithLifecycle()
            val lookNames = listOf(R.string.look_plum, R.string.look_neon, R.string.look_graphite, R.string.look_midnight)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.sharkaawy.carlauncher.ui.Looks.forEachIndexed { i, lk ->
                    GlassChip(look == i, { vm.setLook(i, lk.accent) }, Modifier.weight(1f)) {
                        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp))) {
                                drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(lk.bands))
                                drawCircle(com.sharkaawy.carlauncher.ui.Accents[lk.accent], size.height * 0.22f, androidx.compose.ui.geometry.Offset(size.width * 0.8f, size.height * 0.5f))
                            }
                            Text(stringResource(lookNames[i]), fontSize = 16.sp, maxLines = 1, color = if (look == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            NightSettings(vm)
            Text(stringResource(R.string.settings_gauges), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val gaugeStyle by vm.gaugeStyle.collectAsStateWithLifecycle()
            val gaugeNames = listOf(R.string.gauge_arc, R.string.gauge_segments, R.string.gauge_needle, R.string.gauge_bar, R.string.gauge_digital, R.string.gauge_ring)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.sharkaawy.carlauncher.ui.components.GaugeStyle.entries.forEachIndexed { i, st ->
                    GlassChip(gaugeStyle == i, { vm.setGaugeStyle(i) }, Modifier.weight(1f)) {
                        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            com.sharkaawy.carlauncher.ui.components.ArcGauge(
                                value = 140f, max = 240f, valueText = "140", unit = "", color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(96.dp), style = st,
                            )
                            Text(stringResource(gaugeNames[i]), fontSize = 16.sp, maxLines = 1)
                        }
                    }
                }
            }
            Text(stringResource(R.string.settings_tiles), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val dashTiles by vm.dashTiles.collectAsStateWithLifecycle()
            val tileNames = DashTileNames
            dashTiles.forEachIndexed { slot, cur ->
                Text(stringResource(R.string.settings_tile_slot, slot + 1), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.sharkaawy.carlauncher.data.DashTiles.ids.forEach { id ->
                        GlassChip(cur == id, { vm.setDashTile(slot, id) }) {
                            Text(stringResource(tileNames.getValue(id)), fontSize = 16.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                        }
                    }
                }
            }
            Text(stringResource(R.string.settings_tiles_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            val lite by vm.liteMode.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(lite, { vm.setLiteMode(it) })
                Text(stringResource(R.string.settings_lite))
            }
            Text(stringResource(R.string.settings_lite_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }

        Section(stringResource(R.string.settings_startup), Group.System) {
            val autoStart by vm.autoStart.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(autoStart, { vm.setAutoStart(it) })
                Text(stringResource(R.string.settings_autostart))
            }
            Text(stringResource(R.string.settings_autostart_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            val homeContext = androidx.compose.ui.platform.LocalContext.current
            GlassChip(false, {
                // The system's own "home app" picker: choosing this app there with "Always" makes it the screen the unit returns to.
                val ok = runCatching { homeContext.startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess ||
                    runCatching { homeContext.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                if (!ok) android.widget.Toast.makeText(homeContext, R.string.settings_home_failed, android.widget.Toast.LENGTH_LONG).show()
            }) {
                Text(stringResource(R.string.settings_set_home), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
            }
            Text(stringResource(R.string.settings_home_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }

        Section(stringResource(R.string.settings_welcome), Group.Media) {
            val welcomeMode by vm.welcomeMode.collectAsStateWithLifecycle()
            val welcomeVolume by vm.welcomeVolume.collectAsStateWithLifecycle()
            Text(stringResource(R.string.settings_welcome_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.welcome_off), welcomeMode == WelcomeMode.OFF) { vm.setWelcomeMode(WelcomeMode.OFF) }
                Chip(stringResource(R.string.welcome_chime), welcomeMode == WelcomeMode.CHIME) { vm.setWelcomeMode(WelcomeMode.CHIME) }
                Chip(stringResource(R.string.welcome_voice), welcomeMode == WelcomeMode.VOICE) { vm.setWelcomeMode(WelcomeMode.VOICE) }
                Chip(stringResource(R.string.welcome_file), welcomeMode == WelcomeMode.FILE) { vm.setWelcomeMode(WelcomeMode.FILE) }
            }
            if (welcomeMode == WelcomeMode.FILE) {
                val file by produceState<String?>(null, resumes) { value = withContext(Dispatchers.IO) { vm.welcomeFileName() } }
                Text(
                    file?.let { stringResource(R.string.welcome_file_found, it) } ?: stringResource(R.string.welcome_file_missing),
                    color = if (file == null) Warn else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                )
            }
            if (welcomeMode != WelcomeMode.OFF) {
                Stepper(stringResource(R.string.welcome_volume), welcomeVolume, "%", step = 10) { vm.setWelcomeVolume(it) }
                Chip(stringResource(R.string.welcome_test), false) { vm.playWelcome() }
            }
        }

        Section(stringResource(R.string.settings_car), Group.Car) {
            CarKindSettings(vm)
            androidx.compose.material3.HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
            val carImage by vm.carImage.collectAsStateWithLifecycle()
            val carName by vm.carName.collectAsStateWithLifecycle()
            val carPlate by vm.carPlate.collectAsStateWithLifecycle()
            var carMessage by remember { mutableStateOf<String?>(null) }
            val pickCar = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) carMessage = vm.setCarImage(uri)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 200.dp, height = 110.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                    val own = carImage
                    if (own != null) androidx.compose.foundation.Image(own.asImageBitmap(), null, Modifier.fillMaxSize().padding(8.dp))
                    else androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.car), null, Modifier.fillMaxSize().padding(8.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip(stringResource(R.string.car_image_pick), false) {
                        carMessage = null
                        runCatching { pickCar.launch(arrayOf("image/png")) }.onFailure { carMessage = context.getString(R.string.car_image_unreadable) }
                    }
                    if (carImage != null) Chip(stringResource(R.string.car_image_reset), false) { vm.resetCarImage(); carMessage = null }
                }
            }
            carMessage?.let { Text(it, color = Warn, fontSize = 15.sp) }
            // the picture's size inside the speedometer
            val carPct by vm.carImagePct.collectAsStateWithLifecycle()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.car_image_size), fontSize = 16.sp)
                Chip("−", false) { vm.setCarImagePct(carPct - 10) }
                Text("$carPct%", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Chip("+", false) { vm.setCarImagePct(carPct + 10) }
            }
            Text(stringResource(R.string.car_image_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            OutlinedTextField(carName, { vm.setCarName(it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.car_name_label)) })
            OutlinedTextField(carPlate, { vm.setCarPlate(it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.car_plate_label)) })
        }

        Section(stringResource(R.string.settings_youtube), Group.Media) {
            val ytKey by vm.youtubeKey.collectAsStateWithLifecycle()
            val block by vm.blockVideoMoving.collectAsStateWithLifecycle()
            var editing by remember { mutableStateOf("") }
            Text(
                if (ytKey == null) stringResource(R.string.settings_youtube_nokey)
                else stringResource(R.string.settings_youtube_key_set, ytKey!!.take(6) + "…" + ytKey!!.takeLast(4)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(editing, { editing = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.yt_key_label)) })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.yt_key_save), true) { if (editing.isNotBlank()) { vm.setYoutubeKey(editing); editing = "" } }
                Chip(stringResource(R.string.yt_key_import), false) { vm.importYoutubeKey() }
                if (ytKey != null) Chip(stringResource(R.string.settings_music_clear), false) { vm.setYoutubeKey(null) }
            }
            Text(stringResource(R.string.yt_setup_steps), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Text(stringResource(R.string.settings_youtube_identity, vm.appIdentity.first, vm.appIdentity.second.chunked(2).joinToString(":")), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(block, { vm.setBlockVideoMoving(it) })
                Text(stringResource(R.string.settings_youtube_block))
            }
        }

        Section(stringResource(R.string.settings_music), Group.Media) {
            val defaultFolder by vm.defaultMusicFolder.collectAsStateWithLifecycle()
            var picking by remember { mutableStateOf(false) }
            Text(stringResource(R.string.settings_music_default), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                defaultFolder ?: stringResource(R.string.settings_music_none), fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, color = if (defaultFolder == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.settings_music_choose), true) { picking = true }
                if (defaultFolder != null) Chip(stringResource(R.string.settings_music_clear), false) { vm.setDefaultMusicFolder(null) }
            }
            val resumeMusic by vm.resumeMusic.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(resumeMusic, { vm.setResumeMusic(it) })
                Text(stringResource(R.string.settings_resume_music))
            }
            Text(stringResource(R.string.settings_resume_music_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            if (picking) FolderPicker(defaultFolder ?: vm.lastMusicFolder, onPick = { vm.setDefaultMusicFolder(it); picking = false }, onDismiss = { picking = false })
        }

        Section(stringResource(R.string.recv_title), Group.Phone) {
            // "Always on" (the default) keeps the receiver running from start-up and on every Wi-Fi: the panel shows by itself, no Start button
            val always by vm.receiverAlways.collectAsStateWithLifecycle()
            val running = vm.phoneReceiver.state.collectAsStateWithLifecycle().value.running
            var open by remember { mutableStateOf(false) }
            if (always || open || running) {
                ReceivePanel(vm) { open = false }
                if (!always) Chip(stringResource(R.string.recv_stop), false) { open = false; vm.phoneReceiver.stop() }
            } else {
                Text(stringResource(R.string.recv_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                Chip(stringResource(R.string.recv_start), true) { open = true }
            }
        }

        Section(stringResource(R.string.settings_update), Group.System) {
            val update by vm.update.collectAsStateWithLifecycle()
            Text(stringResource(R.string.settings_update_current, vm.installedVersion), fontSize = 18.sp)
            when (val u = update) {
                CarCore.UpdateState.Idle -> {}
                CarCore.UpdateState.Checking -> Text(stringResource(R.string.settings_update_checking), color = MaterialTheme.colorScheme.onSurfaceVariant)
                is CarCore.UpdateState.UpToDate -> Text(stringResource(R.string.settings_update_latest, u.version), color = MaterialTheme.colorScheme.primary)
                is CarCore.UpdateState.Available -> {
                    Text(stringResource(R.string.settings_update_available, u.info.version), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    if (u.info.notes.isNotEmpty()) Text(u.info.notes, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 12)
                }
                is CarCore.UpdateState.Downloading -> Text(stringResource(R.string.settings_update_downloading, u.percent), fontSize = 18.sp)
                is CarCore.UpdateState.Ready -> Text(stringResource(R.string.settings_update_ready, u.info.version), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                is CarCore.UpdateState.Failed -> Text(stringResource(R.string.settings_update_failed, u.message), color = Warn, fontSize = 15.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.settings_update_check), false) { vm.checkForUpdate() }
                if (update is CarCore.UpdateState.Available) Chip(stringResource(R.string.settings_update_download), true) { vm.downloadUpdate() }
                if (update is CarCore.UpdateState.Ready) Chip(stringResource(R.string.settings_update_install), true) { vm.installUpdate() }
            }
            Text(stringResource(R.string.settings_update_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }

        Section(stringResource(R.string.settings_backup), Group.Phone) {
            val backupContext = androidx.compose.ui.platform.LocalContext.current
            var backupMessage by remember { mutableStateOf<String?>(null) }
            var confirmRestore by remember { mutableStateOf(false) }
            val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) backupMessage = backupContext.getString(if (vm.exportBackup(uri)) R.string.backup_saved else R.string.trips_export_failed)
            }
            val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                confirmRestore = false
                if (uri != null && !vm.importBackup(uri)) backupMessage = backupContext.getString(R.string.backup_bad_file)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassChip(false, {
                    runCatching { saveBackup.launch("car-launcher-backup-" + java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date()) + ".json") }
                        .onFailure { backupMessage = backupContext.getString(R.string.trips_export_failed) }
                }) { Text(stringResource(R.string.backup_save), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)) }
                GlassChip(false, {
                    if (confirmRestore) runCatching { openBackup.launch(arrayOf("*/*")) }.onFailure { backupMessage = backupContext.getString(R.string.backup_bad_file) }
                    else confirmRestore = true
                }) {
                    Text(
                        stringResource(if (confirmRestore) R.string.backup_restore_confirm else R.string.backup_restore), fontSize = 18.sp,
                        color = if (confirmRestore) Danger else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                    )
                }
                backupMessage?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(stringResource(R.string.backup_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }

        Section(stringResource(R.string.settings_device_info), Group.About) {
            LaunchedEffect(Unit) { vm.refreshApps() }
            val info = remember(apps) { vm.deviceInfo() }
            info.forEach { (k, v) ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(k, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, modifier = Modifier.width(170.dp))
                    Text(v, fontSize = 15.sp)
                }
            }
            Text(stringResource(R.string.settings_device_info_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }

        Section(stringResource(R.string.settings_crash_title), Group.About) {
            var crash by remember { mutableStateOf(vm.lastCrash()) }
            if (crash == null) {
                Text(stringResource(R.string.settings_crash_none), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            } else {
                Text(stringResource(R.string.settings_crash_hint), color = Warn, fontSize = 14.sp)
                Text(crash!!.lines().take(8).joinToString("\n"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Chip(stringResource(R.string.settings_crash_copy), false) {
                        (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText("Car Launcher crash", crash.orEmpty()))
                    }
                    Chip(stringResource(R.string.settings_crash_share), false) {
                        runCatching {
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, crash!!)
                            context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                    Chip(stringResource(R.string.settings_crash_clear), false) { vm.clearCrash(); crash = null }
                }
            }
        }

        Section(stringResource(R.string.theme_lic_title), Group.About) {
            val theme by vm.themeStatus.collectAsStateWithLifecycle()
            var licMessage by remember { mutableStateOf<Int?>(null) }
            val dateFormat = remember { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM) }
            Text(
                when (val t = theme) {
                    is com.sharkaawy.carlauncher.data.ThemeStatus.Open -> stringResource(R.string.theme_lic_open)
                    is com.sharkaawy.carlauncher.data.ThemeStatus.Licensed -> stringResource(R.string.theme_lic_licensed, t.name.ifEmpty { "-" }, dateFormat.format(java.util.Date(t.sinceMs)))
                    is com.sharkaawy.carlauncher.data.ThemeStatus.Trial -> stringResource(R.string.theme_lic_trial, t.daysLeft)
                    is com.sharkaawy.carlauncher.data.ThemeStatus.Locked -> stringResource(R.string.theme_lic_locked)
                },
                fontSize = 17.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                color = if (theme is com.sharkaawy.carlauncher.data.ThemeStatus.Locked) Warn else MaterialTheme.colorScheme.primary,
            )
            (theme as? com.sharkaawy.carlauncher.data.ThemeStatus.Licensed)?.let { t ->
                if (t.graceDaysLeft >= 0) Text(
                    stringResource(if (t.graceReason == "revoked") R.string.theme_lic_grace_revoked else R.string.theme_lic_grace_expired, t.graceDaysLeft),
                    color = Warn, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                )
                else if (t.expiresMs > 0) Text(stringResource(R.string.theme_lic_until, dateFormat.format(java.util.Date(t.expiresMs)), t.daysToExpiry), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                if (t.message.isNotBlank()) Text(stringResource(R.string.theme_lic_server_msg, t.message), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
            }
            Text(stringResource(R.string.theme_lic_id), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Text(vm.deviceId, fontSize = 26.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Text(stringResource(R.string.theme_lic_source, vm.deviceIdSource), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.theme_lic_copy), false) {
                    val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    clip?.setPrimaryClip(android.content.ClipData.newPlainText("Car Launcher unit ID", vm.deviceId))
                    licMessage = R.string.theme_lic_copied
                }
                Chip(stringResource(R.string.theme_lic_share), false) {
                    // Some head units have nothing to share with; then this does nothing and Copy is the way.
                    runCatching {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "Car Launcher unit ID: ${vm.deviceId}")
                        context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            Text(stringResource(R.string.theme_lic_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.theme_lic_import), false) {
                    licMessage = when (vm.importLicenseFile()) {
                        null -> R.string.theme_lic_ok
                        "missing" -> R.string.theme_lic_missing
                        "device" -> R.string.theme_lic_device
                        "nokey" -> R.string.theme_lic_nokey
                        else -> R.string.theme_lic_bad
                    }
                }
                if (theme is com.sharkaawy.carlauncher.data.ThemeStatus.Licensed) Chip(stringResource(R.string.theme_lic_remove), false) { vm.removeLicense(); licMessage = null }
            }
            licMessage?.let { Text(stringResource(it), color = if (it == R.string.theme_lic_ok || it == R.string.theme_lic_copied) MaterialTheme.colorScheme.primary else Warn, fontSize = 15.sp) }
        }

        Section(stringResource(R.string.settings_appearance), Group.Display) {
            val useCairo by vm.useCairo.collectAsStateWithLifecycle()
            val fontScale by vm.fontScalePct.collectAsStateWithLifecycle()
            val railIcon by vm.railIconDp.collectAsStateWithLifecycle()
            Text(stringResource(R.string.settings_language), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val language = vm.language
                Chip(stringResource(R.string.settings_language_system), language == Language.SYSTEM) { vm.setLanguage(Language.SYSTEM) }
                Chip("العربية", language == Language.ARABIC) { vm.setLanguage(Language.ARABIC) }
                Chip("English", language == Language.ENGLISH) { vm.setLanguage(Language.ENGLISH) }
            }
            Text(stringResource(R.string.settings_language_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Chip(stringResource(R.string.settings_edit_texts), false) { onEditTexts() }
            Text(stringResource(R.string.settings_font), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip("Cairo · Montserrat", useCairo) { vm.setUseCairo(true) }
                Chip(stringResource(R.string.settings_font_system), !useCairo) { vm.setUseCairo(false) }
            }
            Stepper(stringResource(R.string.settings_font_size), fontScale, "%", step = 10) { vm.setFontScalePct(it) }
            val uiScale by vm.uiScalePct.collectAsStateWithLifecycle()
            Text(stringResource(R.string.settings_ui_size), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.settings_ui_size_auto), uiScale == 0) { vm.setUiScalePct(0) }
                for (p in listOf(70, 85, 100, 120)) Chip("$p%", uiScale == p) { vm.setUiScalePct(p) }
            }
            Text(stringResource(R.string.settings_ui_size_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Stepper(stringResource(R.string.settings_rail_icons), railIcon, " dp", step = 4) { vm.setRailIconDp(it) }
            val railSide by vm.railSide.collectAsStateWithLifecycle()
            Text(stringResource(R.string.settings_rail_side), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.settings_rail_left), railSide == 0) { vm.setRailSide(0) }
                Chip(stringResource(R.string.settings_rail_right), railSide == 1) { vm.setRailSide(1) }
                Chip(stringResource(R.string.settings_rail_language), railSide == 2) { vm.setRailSide(2) }
            }
            Text(stringResource(R.string.settings_accent), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Accents.forEachIndexed { i, c ->
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(c)
                            .clickable { vm.setAccent(i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (i == accent) Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background))
                    }
                }
            }
        }
    }
    }
    }
}

/** The car's make and year: found from the VIN, or chosen here; they decide how the maker's own readings are read. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CarKindSettings(vm: com.sharkaawy.carlauncher.CarCore) {
    val k by vm.carKind.collectAsStateWithLifecycle()
    @Composable fun makeName(m: String) = when (m) {
        "hyundai" -> stringResource(R.string.car_make_hyundai); "kia" -> stringResource(R.string.car_make_kia)
        "toyota" -> stringResource(R.string.car_make_toyota); "nissan" -> stringResource(R.string.car_make_nissan)
        "gm" -> stringResource(R.string.car_make_gm); else -> stringResource(R.string.car_make_other)
    }
    Text(stringResource(R.string.car_kind_title), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (m in listOf("", "hyundai", "kia", "toyota", "nissan", "gm", "other")) Chip(if (m.isEmpty()) stringResource(R.string.car_kind_auto) else makeName(m), k.make == m) { vm.setCarKind(m, k.year) }
    }
    val nowYear = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.car_year), fontSize = 16.sp)
        Chip(stringResource(R.string.car_kind_auto), k.year == 0) { vm.setCarKind(k.make, 0) }
        val shown = if (k.year > 0) k.year else (k.autoYear.takeIf { it > 0 } ?: 2015)
        Chip("−", false) { vm.setCarKind(k.make, (shown - 1).coerceAtLeast(1996)) }
        Text(if (k.year > 0 || k.autoYear > 0) shown.toString() else "—", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Chip("+", false) { vm.setCarKind(k.make, (shown + 1).coerceAtMost(nowYear + 1)) }
    }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        if (k.autoMake.isNotEmpty()) stringResource(R.string.car_kind_detected, makeName(k.autoMake), if (k.autoYear > 0) k.autoYear.toString() else "")
        else stringResource(R.string.car_kind_not_detected), fontSize = 14.sp, color = dim,
    )
    val gives = k.profile?.gives.orEmpty()
    val extras = buildList {
        if ("oil" in gives) add(stringResource(R.string.car_x_oil))
        if ("atf" in gives) add(stringResource(R.string.car_x_atf))
        if ("gear" in gives) add(stringResource(R.string.car_x_gear))
    }
    Text(
        when {
            extras.isNotEmpty() -> stringResource(R.string.car_kind_extras, extras.joinToString(stringResource(R.string.car_list_sep)))
            k.profile != null -> stringResource(R.string.car_kind_pending)
            else -> stringResource(R.string.car_kind_standard)
        }, fontSize = 14.sp, color = if (extras.isNotEmpty()) MaterialTheme.colorScheme.primary else dim,
    )
    Text(stringResource(R.string.car_kind_hint), fontSize = 13.sp, color = dim)
}

/** Night dimming: off, with sunset and sunrise where the car is, or fixed times; how dark; and whether it is on now. */
@Composable
private fun NightSettings(vm: com.sharkaawy.carlauncher.CarCore) {
    val n by vm.night.collectAsStateWithLifecycle()
    NightSettingsContent(n) { mode, from, to, dim -> vm.setNight(mode ?: n.mode, from ?: n.from, to ?: n.to, dim ?: n.dim) }
}

/** The night settings from a plain state (also drawn on its own for the screenshots); [set] gets only what changed. */
@Composable
internal fun NightSettingsContent(n: com.sharkaawy.carlauncher.CarCore.NightState, set: (mode: Int?, from: Int?, to: Int?, dim: Int?) -> Unit) {
    fun hm(m: Int) = String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60)
    Text(stringResource(R.string.night_title), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((m, label) in listOf(0 to R.string.night_off, 1 to R.string.night_sun, 2 to R.string.night_fixed)) {
            GlassChip(n.mode == m, { set(m, null, null, null) }, Modifier.weight(1f)) {
                Text(stringResource(label), Modifier.padding(vertical = 12.dp).fillMaxWidth(), fontSize = 16.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = if (n.mode == m) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    if (n.mode != 0) {
        if (n.mode == 2 || n.sunset == null) {
            Stepper(stringResource(R.string.night_from), n.from, "", format = { hm(it) }, step = 30) { set(null, it, null, null) }
            Stepper(stringResource(R.string.night_to), n.to, "", format = { hm(it) }, step = 30) { set(null, null, it, null) }
        }
        Stepper(stringResource(R.string.night_dim), n.dim, " %", step = 5) { set(null, null, null, it) }
        val status = when {
            n.mode == 1 && n.sunset != null && n.sunrise != null -> stringResource(R.string.night_sun_times, hm(n.sunset!!), hm(n.sunrise!!))
            n.mode == 1 -> stringResource(R.string.night_no_place)
            else -> stringResource(R.string.night_fixed_times, hm(n.from), hm(n.to))
        }
        Text(status + " · " + stringResource(if (n.on) R.string.night_now_on else R.string.night_now_off), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }
}


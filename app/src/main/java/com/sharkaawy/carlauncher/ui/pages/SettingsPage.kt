package com.sharkaawy.carlauncher.ui.pages

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarViewModel
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.ObdMode
import com.sharkaawy.carlauncher.obd.ObdStatus
import com.sharkaawy.carlauncher.ui.Accents

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
    ) {
        Text(
            text, fontSize = 18.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun SettingsPage(vm: CarViewModel) {
    val context = LocalContext.current
    val mode by vm.obdMode.collectAsStateWithLifecycle()
    val status by vm.obdStatus.collectAsStateWithLifecycle()
    val btAddress by vm.btAddress.collectAsStateWithLifecycle()
    val accent by vm.accentIndex.collectAsStateWithLifecycle()
    var host by remember { mutableStateOf(vm.prefs.wifiHost) }
    var port by remember { mutableStateOf(vm.prefs.wifiPort.toString()) }
    var auto by remember { mutableStateOf(vm.prefs.autoConnect) }
    val devices = remember { vm.pairedDevices() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Section(stringResource(R.string.settings_obd)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip(stringResource(R.string.settings_mode_bt), mode == ObdMode.BLUETOOTH) { vm.setObdMode(ObdMode.BLUETOOTH) }
                Chip(stringResource(R.string.settings_mode_wifi), mode == ObdMode.WIFI) { vm.setObdMode(ObdMode.WIFI) }
            }

            if (mode == ObdMode.BLUETOOTH) {
                Text(stringResource(R.string.settings_device), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (devices.isEmpty()) {
                    Text(stringResource(R.string.settings_no_device), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        devices.forEach { d ->
                            Chip(runCatching { d.name }.getOrNull() ?: d.address, d.address == btAddress) { vm.setBtAddress(d.address) }
                        }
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

        Section(stringResource(R.string.settings_media)) {
            Button({
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text(stringResource(R.string.settings_notification_access), fontSize = 18.sp) }
        }

        Section(stringResource(R.string.settings_appearance)) {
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

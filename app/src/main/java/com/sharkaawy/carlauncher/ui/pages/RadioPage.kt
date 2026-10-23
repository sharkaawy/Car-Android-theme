package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarViewModel
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.radioApps
import com.sharkaawy.carlauncher.radio.Band
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
private fun RoundButton(icon: ImageVector, onClick: () -> Unit) {
    Glass(Modifier.size(84.dp), CircleShape, onClick = onClick, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(44.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RadioPage(vm: CarViewModel) {
    val state by vm.radio.state.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshApps() }
    val radio = vm.radio
    val primary = MaterialTheme.colorScheme.primary

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Band.entries.forEach { band ->
                val selected = band == state.band
                GlassChip(selected, { radio.setBand(band) }) {
                    Text(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                        text = 
                        stringResource(if (band == Band.FM) R.string.radio_fm else R.string.radio_am),
                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(Icons.Rounded.SkipPrevious) { radio.seek(false) }
            RoundButton(Icons.Rounded.FastRewind) { radio.tuneBy(-1) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(
                    if (state.band == Band.FM) "%.1f".format(state.frequency) else state.frequency.toInt().toString(),
                    fontSize = 96.sp, fontWeight = FontWeight.Bold, color = primary,
                )
                Text(if (state.band == Band.FM) "MHz" else "kHz", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RoundButton(Icons.Rounded.FastForward) { radio.tuneBy(1) }
            RoundButton(Icons.Rounded.SkipNext) { radio.seek(true) }
        }

        Slider(
            value = state.frequency,
            onValueChange = { radio.setFrequency(it, save = false) },
            onValueChangeFinished = { radio.persist() },
            valueRange = state.band.min..state.band.max,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(stringResource(R.string.radio_presets), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            state.presets.forEachIndexed { i, f ->
                val isCurrent = f > 0f && f == state.frequency
                Glass(
                    Modifier.weight(1f).height(84.dp),
                    RoundedCornerShape(20.dp),
                    onClick = { radio.selectPreset(i) },
                    onLongClick = { radio.savePreset(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isCurrent) Box(Modifier.fillMaxSize().background(primary.copy(alpha = 0.35f)))
                    Text(
                        if (f <= 0f) "—" else if (state.band == Band.FM) "%.1f".format(f) else f.toInt().toString(),
                        fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        if (!radio.profile.isLinked) {
            Text(stringResource(R.string.radio_standalone_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            val vendorRadio = apps.radioApps().firstOrNull()
            if (vendorRadio != null) {
                GlassChip(true, { vm.launchApp(vendorRadio.packageName) }) {
                    Text(
                        stringResource(R.string.radio_open_vendor),
                        fontSize = 18.sp, color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}

package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.ArcGauge
import com.sharkaawy.carlauncher.ui.components.Level
import com.sharkaawy.carlauncher.ui.components.StatTile
import kotlin.math.roundToInt

private fun Float?.fmt(decimals: Int = 0) =
    if (this == null) "--" else if (decimals == 0) roundToInt().toString() else "%.${decimals}f".format(this)

private const val COLD_ENGINE_C = 70f

@Composable
fun DashboardPage(vm: CarCore) {
    val obd by vm.obd.collectAsStateWithLifecycle()
    val speed by vm.speedKmh.collectAsStateWithLifecycle()
    val media by vm.media.collectAsStateWithLifecycle()
    val th by vm.thresholds.collectAsStateWithLifecycle()
    val primary = MaterialTheme.colorScheme.primary

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                val rpm = obd.rpm
                ArcGauge(
                    value = rpm,
                    max = 8000f,
                    valueText = if (rpm == null) "--" else "%.1f".format(rpm / 1000f),
                    unit = stringResource(R.string.unit_rpm),
                    color = if ((rpm ?: 0f) > 6500f) Danger else primary,
                    modifier = Modifier.fillMaxHeight().aspectRatio(1f),
                )
            }
            Box(Modifier.weight(1.4f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                ArcGauge(
                    value = speed,
                    max = 240f,
                    valueText = speed.fmt(),
                    unit = stringResource(R.string.unit_kmh),
                    color = if ((speed ?: 0f) > 120f) Warn else primary,
                    modifier = Modifier.fillMaxHeight().aspectRatio(1f),
                    // The car sits in the open gap at the bottom of the 270° speed arc.
                    overlay = {
                        Image(
                            painterResource(R.drawable.car), null,
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.58f),
                            contentScale = ContentScale.Fit,
                        )
                    },
                )
            }
            MiniMedia(
                media = media,
                onToggle = { com.sharkaawy.carlauncher.media.MediaHub.togglePlay() },
                onNext = { com.sharkaawy.carlauncher.media.MediaHub.next() },
                onPrev = { com.sharkaawy.carlauncher.media.MediaHub.previous() },
                modifier = Modifier.weight(1.1f).fillMaxHeight(),
            )
        }

        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val tile = Modifier.weight(1f).fillMaxHeight()
            StatTile(
                stringResource(R.string.tile_coolant), obd.coolant.fmt(), "°C", tile,
                level = when {
                    (obd.coolant ?: 0f) >= th.coolantDanger -> Level.Danger
                    (obd.coolant ?: 0f) >= th.coolantWarn -> Level.Warn
                    // Blue while the engine is still warming up: go easy on it.
                    obd.coolant != null && obd.coolant!! < COLD_ENGINE_C -> Level.Cold
                    else -> Level.Normal
                },
            )
            StatTile(
                stringResource(R.string.tile_fuel), obd.fuel.fmt(), "%", tile,
                level = when {
                    (obd.fuel ?: 100f) <= th.fuelDanger -> Level.Danger
                    (obd.fuel ?: 100f) <= th.fuelWarn -> Level.Warn
                    else -> Level.Normal
                },
            )
            StatTile(
                stringResource(R.string.tile_battery), obd.voltage.fmt(1), "V", tile,
                level = run {
                    val v = obd.voltage
                    val running = (obd.rpm ?: 0f) >= com.sharkaawy.carlauncher.data.Thresholds.RUNNING_RPM
                    when {
                        v == null -> Level.Normal
                        v <= th.batteryDangerV(running) -> Level.Danger
                        v <= th.batteryWarnV(running) -> Level.Warn
                        else -> Level.Normal
                    }
                },
            )
            StatTile(stringResource(R.string.tile_load), obd.load.fmt(), "%", tile)
            StatTile(stringResource(R.string.tile_intake), obd.intake.fmt(), "°C", tile)
            StatTile(
                stringResource(R.string.tile_oil), obd.oil.fmt(), "°C", tile,
                level = when {
                    (obd.oil ?: 0f) >= th.oilDanger -> Level.Danger
                    (obd.oil ?: 0f) >= th.oilWarn -> Level.Warn
                    else -> Level.Normal
                },
            )
        }
    }
}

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
import com.sharkaawy.carlauncher.ui.components.LiveMap
import com.sharkaawy.carlauncher.ui.components.StatTile
import com.sharkaawy.carlauncher.data.Consumption
import com.sharkaawy.carlauncher.data.estimatedRangeKm
import com.sharkaawy.carlauncher.data.geoPoint
import com.sharkaawy.carlauncher.data.liveConsumption
import androidx.compose.runtime.remember
import kotlin.math.roundToInt

private fun Float?.fmt(decimals: Int = 0) =
    if (this == null) "--" else if (decimals == 0) roundToInt().toString() else "%.${decimals}f".format(this)

private const val COLD_ENGINE_C = 70f

@Composable
fun DashboardPage(vm: CarCore, onOpenMaps: () -> Unit) {
    val obd by vm.obd.collectAsStateWithLifecycle()
    val speed by vm.speedKmh.collectAsStateWithLifecycle()
    val media by vm.media.collectAsStateWithLifecycle()
    val th by vm.thresholds.collectAsStateWithLifecycle()
    val track by vm.track.collectAsStateWithLifecycle()
    val tiles by vm.tileLayer.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val trip by vm.liveTrip.collectAsStateWithLifecycle()
    val fuelSummary by vm.fuelSummary.collectAsStateWithLifecycle()
    val tank by vm.tankLiters.collectAsStateWithLifecycle()
    val primary = MaterialTheme.colorScheme.primary
    val pins = remember(places) { places.mapNotNull { p -> p.geoPoint()?.let { it to p.auto } } }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(0.9f).fillMaxHeight(), contentAlignment = Alignment.Center) {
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
            Box(Modifier.weight(1.15f).fillMaxHeight(), contentAlignment = Alignment.Center) {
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
            // Live map on top, a slim player below it.
            Column(Modifier.weight(1.7f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LiveMap(track, speed, pins, tiles, Modifier.weight(1f).fillMaxWidth(), onClick = onOpenMaps)
                MiniMedia(
                    media = media,
                    onToggle = vm::mediaToggle,
                    onNext = vm::mediaNext,
                    onPrev = vm::mediaPrevious,
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                )
            }
        }

        Row(Modifier.fillMaxWidth().height(124.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
            val range = estimatedRangeKm(obd.fuel, tank, fuelSummary.averageL100)
            StatTile(
                stringResource(R.string.tile_fuel), obd.fuel.fmt(), "%", tile,
                level = when {
                    (obd.fuel ?: 100f) <= th.fuelDanger -> Level.Danger
                    (obd.fuel ?: 100f) <= th.fuelWarn -> Level.Warn
                    else -> Level.Normal
                },
                sub = range?.let { stringResource(R.string.tile_range, it) },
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
            // Live consumption needs the air-flow sensor; cars without it show engine load instead.
            when (val use = liveConsumption(obd.maf, speed)) {
                is Consumption.PerHundredKm -> StatTile(stringResource(R.string.tile_consumption), use.value.fmt(1), "L/100", tile)
                is Consumption.PerHour -> StatTile(stringResource(R.string.tile_consumption), use.value.fmt(1), "L/h", tile)
                null -> StatTile(stringResource(R.string.tile_load), obd.load.fmt(), "%", tile)
            }
            StatTile(
                stringResource(R.string.tile_trip), "%.1f".format(trip?.distanceKm ?: 0f), "km", tile,
                sub = trip?.takeIf { it.movingSeconds > 0 }?.let { stringResource(R.string.tile_trip_avg, it.avgSpeed.roundToInt()) },
            )
            // Many cars never report oil temperature: show intake air instead of a tile full of dashes.
            if (obd.oil != null) {
                StatTile(
                    stringResource(R.string.tile_oil), obd.oil.fmt(), "°C", tile,
                    level = when {
                        (obd.oil ?: 0f) >= th.oilDanger -> Level.Danger
                        (obd.oil ?: 0f) >= th.oilWarn -> Level.Warn
                        else -> Level.Normal
                    },
                )
            } else {
                StatTile(stringResource(R.string.tile_intake), obd.intake.fmt(), "°C", tile)
            }
        }
    }
}

package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.sharkaawy.carlauncher.ui.components.FuelFillPopup
import com.sharkaawy.carlauncher.ui.components.LiveMap
import com.sharkaawy.carlauncher.ui.components.StatTile
import com.sharkaawy.carlauncher.data.Consumption
import com.sharkaawy.carlauncher.data.estimatedRangeKm
import com.sharkaawy.carlauncher.data.geoPoint
import com.sharkaawy.carlauncher.data.consumptionFromFlow
import com.sharkaawy.carlauncher.data.fuelFlowLph
import androidx.compose.runtime.remember
import kotlin.math.roundToInt

private fun Float?.fmt(decimals: Int = 0) =
    if (this == null) "--" else if (decimals == 0) roundToInt().toString() else "%.${decimals}f".format(this)

private const val COLD_ENGINE_C = 70f

@Composable
fun DashboardPage(vm: CarCore, onOpenMaps: () -> Unit, onActivate: () -> Unit = {}) {
    val restricted by vm.restricted.collectAsStateWithLifecycle()
    val obd by vm.obd.collectAsStateWithLifecycle()
    val speed by vm.speedKmh.collectAsStateWithLifecycle()
    val media by vm.media.collectAsStateWithLifecycle()
    val th by vm.thresholds.collectAsStateWithLifecycle()
    val track by vm.track.collectAsStateWithLifecycle()
    val tilesOn by vm.mapTiles.collectAsStateWithLifecycle()
    val lite by vm.liteMode.collectAsStateWithLifecycle()
    val carImage by vm.carImage.collectAsStateWithLifecycle()
    val carName by vm.carName.collectAsStateWithLifecycle()
    val carPlate by vm.carPlate.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val trip by vm.liveTrip.collectAsStateWithLifecycle()
    val fuelSummary by vm.fuelSummary.collectAsStateWithLifecycle()
    val tank by vm.tankLiters.collectAsStateWithLifecycle()
    val primary = MaterialTheme.colorScheme.primary
    val gStyle = com.sharkaawy.carlauncher.ui.components.GaugeStyle.entries[vm.gaugeStyle.collectAsStateWithLifecycle().value.coerceIn(0, 3)]
    var fuelPopup by remember { mutableStateOf(false) }
    val pins = remember(places) { places.mapNotNull { p -> p.geoPoint()?.let { it to p.auto } } }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 2.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                    style = gStyle,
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
                    style = gStyle,
                    // The car sits in the open gap at the bottom of the 270° speed arc.
                    overlay = {
                        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.58f), horizontalAlignment = Alignment.CenterHorizontally) {
                            val own = carImage
                            if (own != null) Image(own.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
                            else Image(painterResource(R.drawable.car), null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
                            val label = listOf(carName, carPlate).filter { it.isNotBlank() }.joinToString("  ·  ")
                            if (label.isNotEmpty()) Text(label, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                )
            }
            // Live map on top, a slim player below it.
            Column(Modifier.weight(1.7f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LiveMap(track, speed, pins, Modifier.weight(1f).fillMaxWidth(), if (tilesOn) vm.tileStore else null, onClick = onOpenMaps)
                MiniMedia(
                    media = media,
                    onToggle = vm::mediaToggle,
                    onNext = vm::mediaNext,
                    onPrev = vm::mediaPrevious,
                    modifier = Modifier.fillMaxWidth().height(92.dp),
                )
            }
        }

        if (restricted) LockedStrip(onActivate, Modifier.height(84.dp)) else Row(Modifier.fillMaxWidth().height(136.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val tile = Modifier.weight(1f).fillMaxHeight()
            val engineTenths by vm.engineTenths.collectAsStateWithLifecycle()
            val slots by vm.dashTiles.collectAsStateWithLifecycle()
            val flow = fuelFlowLph(obd.maf, obd.map, obd.rpm, obd.intake, engineTenths / 10f)
            val tripUse = trip?.avgConsumptionL100(tank)
            slots.forEach { id ->
                when (id) {
                    "coolant" -> StatTile(
                        stringResource(R.string.tile_coolant), obd.coolant.fmt(), "°C", tile,
                        level = when {
                            (obd.coolant ?: 0f) >= th.coolantDanger -> Level.Danger
                            (obd.coolant ?: 0f) >= th.coolantWarn -> Level.Warn
                            // Blue while the engine is still warming up: go easy on it.
                            obd.coolant != null && obd.coolant!! < COLD_ENGINE_C -> Level.Cold
                            else -> Level.Normal
                        },
                    )
                    "instant" -> when (val use = consumptionFromFlow(flow, speed)) {
                        is Consumption.PerHundredKm -> StatTile(stringResource(R.string.tile_instant), use.value.fmt(1), "L/100", tile, onClick = { fuelPopup = true })
                        is Consumption.PerHour -> StatTile(stringResource(R.string.tile_instant), use.value.fmt(1), "L/h", tile, onClick = { fuelPopup = true })
                        null -> StatTile(stringResource(R.string.tile_instant), "--", "L/100", tile, onClick = { fuelPopup = true })
                    }
                    // This trip's average, with the distance the fuel left should cover at that rate.
                    "tripavg" -> StatTile(
                        stringResource(R.string.tile_trip_use), tripUse.fmt(1), "L/100", tile,
                        sub = estimatedRangeKm(obd.fuel, tank, tripUse ?: fuelSummary.averageL100)?.let { stringResource(R.string.tile_range, it) },
                    )
                    "load" -> StatTile(stringResource(R.string.tile_load), obd.load.fmt(), "%", tile)
                    "trip" -> StatTile(
                        stringResource(R.string.tile_trip), "%.1f".format(trip?.distanceKm ?: 0f), "km", tile,
                        sub = trip?.takeIf { it.movingSeconds > 0 }?.let { stringResource(R.string.tile_trip_avg, it.avgSpeed.roundToInt()) },
                    )
                    // Many cars never report oil temperature: show intake air instead of a tile full of dashes.
                    "oil" -> if (obd.oil != null) {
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
                    "intake" -> StatTile(stringResource(R.string.tile_intake), obd.intake.fmt(), "°C", tile)
                    "fuel" -> StatTile(stringResource(R.string.tile_fuel), obd.fuel.fmt(), "%", tile)
                    "voltage" -> StatTile(stringResource(R.string.tile_battery), obd.voltage.fmt(1), "V", tile)
                    "map" -> StatTile(stringResource(R.string.tile_map), obd.map.fmt(), "kPa", tile)
                    "ltft" -> StatTile(stringResource(R.string.tile_ltft), obd.ltft.fmt(1), "%", tile)
                    "maf" -> StatTile(stringResource(R.string.tile_maf), obd.maf.fmt(1), "g/s", tile)
                }
            }
        }
    }
    if (fuelPopup) FuelFillPopup(vm) { fuelPopup = false }
    }
}

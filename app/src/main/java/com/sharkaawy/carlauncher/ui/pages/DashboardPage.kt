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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.sharkaawy.carlauncher.data.Compass
import com.sharkaawy.carlauncher.data.DashTiles
import com.sharkaawy.carlauncher.data.SpeedLimit
import com.sharkaawy.carlauncher.data.fuelSegments
import com.sharkaawy.carlauncher.media.NavInfo
import com.sharkaawy.carlauncher.ui.Healthy
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import kotlinx.coroutines.delay

private fun Float?.fmt(decimals: Int = 0) =
    if (this == null) "--" else if (decimals == 0) roundToInt().toString() else "%.${decimals}f".format(this)

private const val COLD_ENGINE_C = 70f

@Composable
fun DashboardPage(vm: CarCore, onOpenMaps: () -> Unit, onActivate: () -> Unit = {}, onOpenTrips: () -> Unit = {}, onOpenMedia: () -> Unit = {}) {
    val restricted by vm.restricted.collectAsStateWithLifecycle()
    val obd by vm.obd.collectAsStateWithLifecycle()
    val speed by vm.speedKmh.collectAsStateWithLifecycle()
    val media by vm.media.collectAsStateWithLifecycle()
    val th by vm.thresholds.collectAsStateWithLifecycle()
    val track by vm.track.collectAsStateWithLifecycle()
    val tilesOn by vm.mapTiles.collectAsStateWithLifecycle()
    val lite by vm.liteMode.collectAsStateWithLifecycle()
    val carImage by vm.carImage.collectAsStateWithLifecycle()
    val carPct by vm.carImagePct.collectAsStateWithLifecycle()
    val gear by vm.gear.collectAsStateWithLifecycle()
    val carName by vm.carName.collectAsStateWithLifecycle()
    val carPlate by vm.carPlate.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val trip by vm.liveTrip.collectAsStateWithLifecycle()
    val fuelSummary by vm.fuelSummary.collectAsStateWithLifecycle()
    val tank by vm.tankLiters.collectAsStateWithLifecycle()
    val smartRange by vm.range.collectAsStateWithLifecycle()
    val fuelLevel by vm.fuelLevel.collectAsStateWithLifecycle()
    val primary = MaterialTheme.colorScheme.primary
    val gStyle = com.sharkaawy.carlauncher.ui.components.GaugeStyle.entries[vm.gaugeStyle.collectAsStateWithLifecycle().value.coerceIn(0, com.sharkaawy.carlauncher.ui.components.GaugeStyle.entries.size - 1)]
    var fuelPopup by remember { mutableStateOf(false) }
    var pickSlot by remember { mutableStateOf<Int?>(null) }
    val over = SpeedLimit.over(speed, th.speedLimit)
    val pins = remember(places) { places.mapNotNull { p -> p.geoPoint()?.let { it to p.auto } } }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 2.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The two dials share one card, like the tiles, with a strip about the trip under way below them.
            Glass(Modifier.weight(2.05f).fillMaxHeight(), RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(0.9f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            val rpm = obd.rpm
                            ArcGauge(
                                value = rpm,
                                max = 8000f,
                                valueText = if (rpm == null) "--" else "%.1f".format(rpm / 1000f),
                                unit = stringResource(R.string.unit_rpm),
                                // the gear in its own line under the RPM, large enough to read at a glance
                                badge = gear?.let { "D$it" },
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
                                // Red as soon as the car is above the limit set in the alerts; without a limit, amber above 120.
                                color = when {
                                    over != null -> Danger
                                    th.speedLimit <= 0 && (speed ?: 0f) > 120f -> Warn
                                    else -> primary
                                },
                                modifier = Modifier.fillMaxHeight().aspectRatio(1f),
                                style = gStyle,
                                // The car sits in the open gap at the bottom of the 270° speed arc.
                                overlay = {
                                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth((0.58f * carPct / 100f).coerceIn(0.3f, 0.9f)), horizontalAlignment = Alignment.CenterHorizontally) {
                                        val own = carImage
                                        if (own != null) Image(own.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
                                        else Image(painterResource(R.drawable.car), null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
                                        val label = listOf(carName, carPlate).filter { it.isNotBlank() }.joinToString("  ·  ")
                                        if (label.isNotEmpty()) Text(label, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                            )
                            // The limit the driver set, like a road sign, and by how much it is passed.
                            if (th.speedLimit > 0) SpeedSign(th.speedLimit, over, Modifier.align(Alignment.TopEnd))
                        }
                    }
                    TripStrip(trip, track.headingDeg.takeIf { track.points.size >= 2 })
                }
            }
            // Live map on top, a slim player below it.
            Column(Modifier.weight(1.7f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LiveMap(track, speed, pins, Modifier.fillMaxSize(), if (tilesOn) vm.tileStore else null, onClick = onOpenMaps)
                    val nav by vm.navInfo.collectAsStateWithLifecycle()
                    nav?.let { NavCard(it, Modifier.align(Alignment.TopCenter).padding(10.dp).fillMaxWidth()) }
                    MapChips(vm, track, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                }
                Row(Modifier.fillMaxWidth().height(92.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MiniMedia(
                        media = media,
                        onOpen = onOpenMedia,
                        onToggle = vm::mediaToggle,
                        onNext = vm::mediaNext,
                        onPrev = vm::mediaPrevious,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        compact = !restricted,
                    )
                    if (!restricted) WeekCard(vm, Modifier.width(150.dp).fillMaxHeight(), onOpenTrips)
                }
            }
        }

        if (restricted) LockedStrip(onActivate, Modifier.height(84.dp)) else Row(Modifier.fillMaxWidth().height(136.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val tile = Modifier.weight(1f).fillMaxHeight()
            val engineTenths by vm.engineTenths.collectAsStateWithLifecycle()
            val slots by vm.dashTiles.collectAsStateWithLifecycle()
            val flow = fuelFlowLph(obd.maf, obd.map, obd.rpm, obd.intake, engineTenths / 10f)
            val tripUse = trip?.avgConsumptionL100(tank)
            slots.forEachIndexed { slot, id ->
                val pick = { pickSlot = slot }
                when (id) {
                    // Fuel left as the distance it should still cover, with a segmented level bar (green, then amber and red as it runs low).
                    "range" -> {
                        val r = smartRange
                        val f = fuelLevel?.pct
                        StatTile(
                            stringResource(R.string.tile_range_title),
                            // "≈" while there is too little history to trust the number.
                            if (r != null) (if (r.confident) "" else "≈ ") + r.km else f.fmt(), if (r != null) "km" else "%", tile,
                            sub = r?.let { if (fuelLevel?.computed == true) stringResource(R.string.range_sub_computed, it.toReserveKm) else rangeSub(it) },
                            level = when {
                                f != null && f <= th.fuelDanger -> Level.Danger
                                f != null && f <= th.fuelWarn -> Level.Warn
                                else -> Level.Normal
                            },
                            segments = fuelSegments(f, com.sharkaawy.carlauncher.ui.components.BAR_SEGMENTS),
                            barColor = when {
                                f != null && f <= th.fuelDanger -> Danger
                                f != null && f <= th.fuelWarn -> Warn
                                else -> Healthy
                            },
                            onClick = { fuelPopup = true }, onLongClick = pick,
                        )
                    }
                    "coolant" -> StatTile(
                        stringResource(R.string.tile_coolant), obd.coolant.fmt(), "°C", tile,
                        level = when {
                            (obd.coolant ?: 0f) >= th.coolantDanger -> Level.Danger
                            (obd.coolant ?: 0f) >= th.coolantWarn -> Level.Warn
                            // Blue while the engine is still warming up: go easy on it.
                            obd.coolant != null && obd.coolant!! < COLD_ENGINE_C -> Level.Cold
                            else -> Level.Normal
                        }, onLongClick = pick)
                    "instant" -> when (val use = consumptionFromFlow(flow, speed)) {
                        is Consumption.PerHundredKm -> StatTile(stringResource(R.string.tile_instant), use.value.fmt(1), "L/100", tile, onClick = { fuelPopup = true }, onLongClick = pick)
                        is Consumption.PerHour -> StatTile(stringResource(R.string.tile_instant), use.value.fmt(1), "L/h", tile, onClick = { fuelPopup = true }, onLongClick = pick)
                        null -> StatTile(stringResource(R.string.tile_instant), "--", "L/100", tile, onClick = { fuelPopup = true }, onLongClick = pick)
                    }
                    // This trip's average, with the distance the fuel left should cover at that rate.
                    "tripavg" -> StatTile(
                        stringResource(R.string.tile_trip_use), tripUse.fmt(1), "L/100", tile,
                        sub = smartRange?.let { stringResource(R.string.tile_range, it.km) }, onLongClick = pick)
                    "load" -> StatTile(stringResource(R.string.tile_load), obd.load.fmt(), "%", tile, onLongClick = pick)
                    "trip" -> StatTile(
                        stringResource(R.string.tile_trip), "%.1f".format(trip?.distanceKm ?: 0f), "km", tile,
                        sub = trip?.takeIf { it.movingSeconds > 0 }?.let { stringResource(R.string.tile_trip_avg, it.avgSpeed.roundToInt()) }, onLongClick = pick)
                    // Many cars never report oil temperature: show intake air instead of a tile full of dashes.
                    "oil" -> if (obd.oil != null) {
                        StatTile(
                            stringResource(R.string.tile_oil), obd.oil.fmt(), "°C", tile,
                            level = when {
                                (obd.oil ?: 0f) >= th.oilDanger -> Level.Danger
                                (obd.oil ?: 0f) >= th.oilWarn -> Level.Warn
                                else -> Level.Normal
                            }, onLongClick = pick)
                    } else {
                        StatTile(stringResource(R.string.tile_intake), obd.intake.fmt(), "°C", tile, onLongClick = pick)
                    }
                    "intake" -> StatTile(stringResource(R.string.tile_intake), obd.intake.fmt(), "°C", tile, onLongClick = pick)
                    // The gearbox fluid, from the gearbox computer; with the gear in use and whether the converter is locked.
                    "gearbox" -> StatTile(
                        stringResource(R.string.tile_gearbox), obd.gearboxC.fmt(), "°C", tile,
                        sub = gear?.let { g -> "D$g" + if (obd.lockedUp == true) " · " + stringResource(R.string.gearbox_locked) else "" },
                        level = when {
                            (obd.gearboxC ?: 0f) >= com.sharkaawy.carlauncher.data.GEARBOX_DANGER_C -> Level.Danger
                            (obd.gearboxC ?: 0f) >= com.sharkaawy.carlauncher.data.GEARBOX_WARN_C -> Level.Warn
                            obd.gearboxC != null && obd.gearboxC!! < COLD_ENGINE_C -> Level.Cold
                            else -> Level.Normal
                        }, onLongClick = pick)
                    "fuel" -> StatTile(stringResource(R.string.tile_fuel), fuelLevel?.pct.fmt(), "%", tile,
                        sub = if (fuelLevel?.computed == true) stringResource(R.string.fuel_computed) else null, onLongClick = pick)
                    "voltage" -> StatTile(stringResource(R.string.tile_battery), obd.voltage.fmt(1), "V", tile, onLongClick = pick)
                    "map" -> StatTile(stringResource(R.string.tile_map), obd.map.fmt(), "kPa", tile, onLongClick = pick)
                    "ltft" -> StatTile(stringResource(R.string.tile_ltft), obd.ltft.fmt(1), "%", tile, onLongClick = pick)
                    "maf" -> StatTile(stringResource(R.string.tile_maf), obd.maf.fmt(1), "g/s", tile, onLongClick = pick)
                }
            }
        }
    }
    if (fuelPopup) FuelFillPopup(vm) { fuelPopup = false }
    pickSlot?.let { slot -> TilePicker(vm.dashTiles.value.getOrNull(slot), { vm.setDashTile(slot, it); pickSlot = null }) { pickSlot = null } }
    }
}

/** What each dashboard tile id is called (Settings and the long-press picker). */
val DashTileNames = mapOf(
    "range" to R.string.tile_range_title,
    "coolant" to R.string.tile_coolant, "instant" to R.string.tile_instant, "tripavg" to R.string.tile_trip_use,
    "load" to R.string.tile_load, "trip" to R.string.tile_trip, "oil" to R.string.tile_oil, "intake" to R.string.tile_intake,
    "fuel" to R.string.tile_fuel, "voltage" to R.string.tile_battery, "map" to R.string.tile_map,
    "ltft" to R.string.tile_ltft, "maf" to R.string.tile_maf, "gearbox" to R.string.tile_gearbox,
)

/** Long press on a tile: choose what it shows, right there. */
@Composable
private fun TilePicker(current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), fontSize = 18.sp) } },
        title = { Text(stringResource(R.string.tile_pick_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DashTiles.ids.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { id ->
                            GlassChip(id == current, { onPick(id) }, Modifier.weight(1f).height(52.dp)) {
                                Text(
                                    stringResource(DashTileNames.getValue(id)), fontSize = 17.sp, maxLines = 1,
                                    color = if (id == current) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        },
    )
}

/** The speed limit as a road sign; it turns solid red, with how far over, when the car is faster. */
@Composable
private fun SpeedSign(limit: Int, over: Int?, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(if (over != null) Danger else Color.White).border(6.dp, Danger, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(limit.toString(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (over != null) Color.White else Color(0xFF111111), maxLines = 1)
        }
        if (over != null) Text(stringResource(R.string.speed_over, over), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Danger, maxLines = 1)
    }
}

/** The next turn, read from the navigation app's notification; tap to bring that app back. */
@Composable
private fun NavCard(nav: NavInfo, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xE6142032))
            .clickable { context.packageManager.getLaunchIntentForPackage(nav.pkg)?.let { runCatching { context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val arrow = nav.arrow
        if (arrow != null) Image(arrow.asImageBitmap(), null, Modifier.size(44.dp))
        else Icon(Icons.Rounded.Navigation, null, Modifier.size(40.dp), tint = Color(0xFF7FD0FF))
        Column(Modifier.weight(1f)) {
            Text(nav.title, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            nav.text?.let { Text(it, fontSize = 15.sp, color = Color(0xFFD3D9EE), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Compass heading (from the GPS movement) and a one-tap "remember where I parked". */
@Composable
private fun MapChips(vm: CarCore, track: com.sharkaawy.carlauncher.data.TrackState, modifier: Modifier = Modifier) {
    val chip = Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xE6142032))
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (track.points.size >= 2) {
            val points = stringArrayResource(R.array.compass_points)
            Row(chip.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Explore, null, Modifier.size(22.dp), tint = Color(0xFFFFB46B))
                Text("${points[Compass.point(track.headingDeg)]} ${Compass.degrees(track.headingDeg)}°", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        // 0 = idle, 1 = saved, 2 = no GPS fix yet; the message goes back to the button after a few seconds.
        var result by remember { mutableStateOf(0) }
        LaunchedEffect(result) { if (result != 0) { delay(3000); result = 0 } }
        Row(
            chip.clickable { result = if (vm.saveParkingHere()) 1 else 2 }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.LocalParking, null, Modifier.size(22.dp), tint = if (result == 2) Warn else Color(0xFFFFB300))
            Text(
                stringResource(when (result) { 1 -> R.string.park_saved; 2 -> R.string.park_no_fix; else -> R.string.park_save }),
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = if (result == 2) Warn else Color.White,
            )
        }
    }
}

/** Trips, kilometres and litres of the last seven days; tap for the trips page. */
@Composable
private fun WeekCard(vm: CarCore, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val week by vm.weekSummary.collectAsStateWithLifecycle()
    Glass(modifier, RoundedCornerShape(24.dp), onClick = onOpen) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            Text(stringResource(R.string.week_title), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(week.km.roundToInt().toString(), fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("km", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            }
            val liters = if (week.liters >= 1f) " · %.0f L".format(week.liters) else ""
            Text(stringResource(R.string.week_trips, week.trips) + liters, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** "340 km to reserve · open road 11.8": how far until the reserve, and the consumption the range was worked out with. */
@Composable
private fun rangeSub(r: com.sharkaawy.carlauncher.data.RangeEstimate): String {
    val mode = when (r.mode) {
        com.sharkaawy.carlauncher.data.DriveMode.City -> stringResource(R.string.range_mode_city) + " "
        com.sharkaawy.carlauncher.data.DriveMode.Mixed -> stringResource(R.string.range_mode_mixed) + " "
        com.sharkaawy.carlauncher.data.DriveMode.Highway -> stringResource(R.string.range_mode_highway) + " "
        null -> ""
    }
    return stringResource(R.string.range_sub, r.toReserveKm, mode + String.format(java.util.Locale.US, "%.1f", r.l100))
}

/** Under the dials: how long this trip has run, its average and top speed, and the heading. Dashes while no trip is under way. */
@Composable
private fun TripStrip(trip: com.sharkaawy.carlauncher.data.Trip?, headingDeg: Double?) {
    val points = stringArrayResource(R.array.compass_points)
    val kmh = stringResource(R.string.unit_kmh)
    val dur = trip?.let { ((System.currentTimeMillis() - it.startMs) / 60_000L).coerceAtLeast(0) }
    val items = listOf(
        stringResource(R.string.strip_time) to (dur?.let { stringResource(R.string.trip_duration_fmt, (it / 60).toInt(), (it % 60).toInt()) } ?: "--"),
        stringResource(R.string.strip_avg) to (trip?.takeIf { it.movingSeconds > 0 }?.let { "${it.avgSpeed.roundToInt()} $kmh" } ?: "--"),
        stringResource(R.string.trip_max) to (trip?.takeIf { it.maxSpeed > 0f }?.let { "${it.maxSpeed.roundToInt()} $kmh" } ?: "--"),
        stringResource(R.string.strip_heading) to (headingDeg?.let { "${points[Compass.point(it)]} ${Compass.degrees(it)}°" } ?: "--"),
    )
    Row(
        Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(16.dp)).background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (label, value) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

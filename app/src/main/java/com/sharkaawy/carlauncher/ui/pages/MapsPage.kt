package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Directions
import com.sharkaawy.carlauncher.data.GeoPoint
import com.sharkaawy.carlauncher.data.distanceMeters
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.sharkaawy.carlauncher.data.geoPoint
import com.sharkaawy.carlauncher.data.TrackPoint
import com.sharkaawy.carlauncher.data.MapLinks
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.SavedPlace
import com.sharkaawy.carlauncher.data.isCoordinates
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip

@Composable
fun MapsPage(vm: CarCore) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        MapsTabs(tab) { tab = it }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> NavigateTab(vm)
                1 -> LocationTab(vm)
                2 -> TripsTab(vm)
                else -> OfflineTab(vm)
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
/** Search a place (handed to the navigation app, which searches offline), the recent searches, the setup card and the saved places. */
@Composable
private fun NavigateTab(vm: CarCore) {
    val places by vm.places.collectAsStateWithLifecycle()
    val recent by vm.navRecent.collectAsStateWithLifecycle()
    val track by vm.track.collectAsStateWithLifecycle()
    val here = track.points.lastOrNull()
    var query by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<Int?>(null) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var typing by remember { mutableStateOf(false) }
    // Some units never take the keyboard away by themselves: it is closed after every search, by its own key here, or a tap elsewhere.
    fun hideKeyboard() { focus.clearFocus(force = true); keyboard?.hide() }
    fun search(q: String) {
        if (q.isBlank()) return
        hideKeyboard()
        message = if (vm.searchPlace(q)) null else R.string.maps_not_found
    }

    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(
            Modifier.weight(1.25f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Glass(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.TextField(
                        query, { query = it },
                        placeholder = { Text(stringResource(R.string.nav_search_hint), fontSize = 19.sp) },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search(query) }),
                        trailingIcon = if (typing) {
                            {
                                IconButton({ hideKeyboard() }) {
                                    Icon(Icons.Rounded.KeyboardHide, stringResource(R.string.nav_hide_keyboard), Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        } else null,
                        colors = androidx.compose.material3.TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.weight(1f).onFocusChanged { typing = it.isFocused },
                    )
                    GlassChip(true, { search(query) }) {
                        Text(
                            stringResource(R.string.nav_search), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                        )
                    }
                }
            }
            message?.let { Text(stringResource(it), color = Warn, fontSize = 16.sp) }
            NavActiveCard(vm) { message = it }

            if (recent.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.nav_recent), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    Text(
                        stringResource(R.string.nav_recent_clear), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.clearRecentSearches() }.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recent.forEach { r ->
                        GlassChip(false, { query = r; search(r) }) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.History, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(r, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            NavSetupCard(vm)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Action(Icons.Rounded.Place, stringResource(R.string.maps_save_place), false, Modifier.weight(1f)) {
                    if (query.isNotBlank()) { vm.savePlace("", query.trim()); message = null }
                }
                Action(Icons.Rounded.MyLocation, stringResource(R.string.maps_save_here), false, Modifier.weight(1f)) {
                    message = if (vm.saveCurrentLocation("")) null else R.string.maps_no_fix
                }
            }
            Text(stringResource(R.string.nav_opens_in), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.maps_saved_places), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            if (places.isEmpty()) {
                Text(stringResource(R.string.maps_no_places), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(places, key = { it.id }) { place ->
                        PlaceCard(
                            place, here,
                            onNavigate = { hideKeyboard(); message = if (vm.navigate(place.query)) null else R.string.maps_not_found },
                            onDelete = { vm.deletePlace(place.id) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * While a route runs in the navigation app: back to it, or end it. OsmAnd ends it at once; Google Maps lets no other app end its route,
 * so it is brought up with a word on where its × is.
 */
@Composable
private fun NavActiveCard(vm: CarCore, onMessage: (Int?) -> Unit) {
    val until by vm.navSessionUntil.collectAsStateWithLifecycle()
    val resumes by vm.resumes.collectAsStateWithLifecycle()
    val active = remember(until, resumes) { vm.navActive() }
    if (!active) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Navigation, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.nav_active), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            GlassChip(false, { vm.openMaps() }) {
                Text(stringResource(R.string.nav_back_to_route), fontSize = 17.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
            GlassChip(false, {
                when (vm.endNavigation()) {
                    CarCore.NavEnd.MAPS_HINT -> android.widget.Toast.makeText(ctx, R.string.nav_end_maps_hint, android.widget.Toast.LENGTH_LONG).show()
                    CarCore.NavEnd.NONE -> onMessage(R.string.maps_not_found)
                    CarCore.NavEnd.STOPPED -> onMessage(null)
                }
            }) {
                Text(stringResource(R.string.nav_end), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Warn, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
}

/**
 * Only the Google Play OsmAnd is on the unit: its free map downloads run out after a few, so a second country cannot be added. The full
 * OsmAnd~ (free, no limit) is installed next to it from here, and the launcher uses it from then on.
 */
@Composable
private fun OsmAndFullCard(vm: CarCore, install: CarCore.NavInstall) {
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Explore, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.nav_full_title), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            when (val st = install) {
                CarCore.NavInstall.Idle -> {
                    Text(stringResource(R.string.nav_full_note), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Action(Icons.Rounded.CloudDownload, stringResource(R.string.nav_full_install), true, Modifier.fillMaxWidth()) { vm.installOsmAnd() }
                }
                CarCore.NavInstall.Finding -> Text(stringResource(R.string.nav_setup_finding), fontSize = 16.sp)
                is CarCore.NavInstall.Downloading -> {
                    Text(stringResource(R.string.nav_setup_downloading, st.pct), fontSize = 16.sp)
                    androidx.compose.material3.LinearProgressIndicator(progress = { st.pct / 100f }, Modifier.fillMaxWidth())
                    Text(stringResource(R.string.nav_setup_then_install), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is CarCore.NavInstall.Ready -> {
                    Text(stringResource(R.string.nav_setup_then_install), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Action(Icons.Rounded.CloudDownload, stringResource(R.string.nav_setup_open_installer), true, Modifier.fillMaxWidth()) { vm.installOsmAnd() }
                }
                CarCore.NavInstall.Failed -> {
                    Text(stringResource(R.string.nav_setup_failed), fontSize = 15.sp, color = Warn)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Action(Icons.Rounded.CloudDownload, stringResource(R.string.nav_setup_retry), true, Modifier.weight(1f)) { vm.installOsmAnd() }
                        Action(Icons.Rounded.Map, stringResource(R.string.nav_setup_site), false, Modifier.weight(1f)) { vm.openOsmAndPage() }
                    }
                }
            }
        }
    }
}

/** "Get offline navigation ready": install OsmAnd from here, then download the map in it. Gone once both are done. */
@Composable
private fun NavSetupCard(vm: CarCore) {
    val mode by vm.navApp.collectAsStateWithLifecycle()
    val mapDone by vm.navMapDone.collectAsStateWithLifecycle()
    val resumes by vm.resumes.collectAsStateWithLifecycle()
    val install by vm.navInstall.collectAsStateWithLifecycle()
    val installed = remember(resumes, install) { vm.osmandInstalled() }
    val limited = remember(resumes, install) { vm.osmandLimited() }
    LaunchedEffect(resumes) { vm.navInstallSettled() }
    if (mode != com.sharkaawy.carlauncher.data.NavChoice.GOOGLE && limited) { OsmAndFullCard(vm, install); return }
    if (!com.sharkaawy.carlauncher.data.NavChoice.needsSetup(mode, installed, mapDone)) return
    val label = stringResource(R.string.maps_my_car)

    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Explore, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.nav_setup_title), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SetupStep(1, stringResource(R.string.nav_setup_step1), done = installed, current = !installed, Modifier.weight(1f))
                SetupStep(2, stringResource(R.string.nav_setup_step2), done = false, current = installed, Modifier.weight(1f))
            }
            if (!installed) {
                when (val st = install) {
                    CarCore.NavInstall.Idle -> {
                        Text(stringResource(R.string.nav_setup_install_note), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Action(Icons.Rounded.CloudDownload, stringResource(R.string.nav_setup_install), true, Modifier.fillMaxWidth()) { vm.installOsmAnd() }
                    }
                    CarCore.NavInstall.Finding -> Text(stringResource(R.string.nav_setup_finding), fontSize = 16.sp)
                    is CarCore.NavInstall.Downloading -> {
                        Text(stringResource(R.string.nav_setup_downloading, st.pct), fontSize = 16.sp)
                        androidx.compose.material3.LinearProgressIndicator(progress = { st.pct / 100f }, Modifier.fillMaxWidth())
                        Text(stringResource(R.string.nav_setup_then_install), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    is CarCore.NavInstall.Ready -> {
                        Text(stringResource(R.string.nav_setup_then_install), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Action(Icons.Rounded.CloudDownload, stringResource(R.string.nav_setup_open_installer), true, Modifier.fillMaxWidth()) { vm.installOsmAnd() }
                    }
                    CarCore.NavInstall.Failed -> {
                        Text(stringResource(R.string.nav_setup_failed), fontSize = 15.sp, color = Warn)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Action(Icons.Rounded.CloudDownload, stringResource(R.string.nav_setup_retry), true, Modifier.weight(1f)) { vm.installOsmAnd() }
                            Action(Icons.Rounded.Map, stringResource(R.string.nav_setup_site), false, Modifier.weight(1f)) { vm.openOsmAndPage() }
                        }
                    }
                }
            } else {
                Text(stringResource(R.string.nav_setup_map_note), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Action(Icons.Rounded.CloudDownload, stringResource(R.string.nav_setup_open_map), true, Modifier.weight(1.4f)) {
                        if (!vm.showCurrentLocation(label)) vm.openMaps()
                    }
                    Action(Icons.Rounded.Check, stringResource(R.string.nav_setup_map_done), false, Modifier.weight(1f)) { vm.setNavMapDone(true) }
                }
            }
        }
    }
}

@Composable
private fun SetupStep(n: Int, label: String, done: Boolean, current: Boolean, modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f))
            .then(if (current) Modifier.border(2.dp, primary, RoundedCornerShape(14.dp)) else Modifier).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(if (done) Color(0xFF4CAF50) else if (current) primary else Color.White.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = Color.White)
            else Text("$n", fontWeight = FontWeight.Bold, color = if (current) MaterialTheme.colorScheme.onPrimary else Color.White)
        }
        Text(label, fontSize = 15.sp, maxLines = 2)
    }
}

@Composable
private fun PlaceCard(place: SavedPlace, here: GeoPoint?, onNavigate: () -> Unit, onDelete: () -> Unit) {
    // Straight-line distance from the car: the real road distance is worked out by the navigation app.
    val away = remember(place, here) { val p = place.geoPoint(); if (p != null && here != null) distanceMeters(here, p) else null }
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), onClick = onNavigate) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(if (place.auto) Icons.Rounded.LocalParking else Icons.Rounded.Place, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(place.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        away != null -> stringResource(R.string.nav_away, if (away < 1000) stringResource(R.string.nav_m, away.toInt()) else stringResource(R.string.nav_km, "%.1f".format(java.util.Locale.US, away / 1000)))
                        isCoordinates(place.query) -> "GPS  ${place.query}"
                        else -> place.query
                    },
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onDelete), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Delete, stringResource(R.string.maps_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = onNavigate), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Directions, stringResource(R.string.maps_navigate), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

/** The four things the page does, as one row of tabs: navigate, where I am, drive again (trip routes), offline maps. */
@Composable
private fun MapsTabs(selected: Int, onPick: (Int) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Glass(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp), RoundedCornerShape(26.dp)) {
        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                Icons.Rounded.Search to R.string.maps_tab_navigate, Icons.Rounded.MyLocation to R.string.maps_tab_location,
                Icons.Rounded.Route to R.string.maps_tab_trips, Icons.Rounded.CloudDownload to R.string.maps_tab_offline,
            ).forEachIndexed { i, (icon, label) ->
                val on = selected == i
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) primary else Color.Transparent).clickable { onPick(i) }.padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, Modifier.size(24.dp), tint = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        stringResource(label), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun Action(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassChip(primary, onClick, modifier) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            Icon(icon, null, Modifier.size(26.dp), tint = if (primary) MaterialTheme.colorScheme.onPrimary else Color.White)
            Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = if (primary) MaterialTheme.colorScheme.onPrimary else Color.White, maxLines = 1)
        }
    }
}

/** Where the car is now: the live GPS map, the coordinates, and buttons to show the spot in Google Maps, share it or save it. */
@Composable
private fun LocationTab(vm: CarCore) {
    val context = LocalContext.current
    val track by vm.track.collectAsStateWithLifecycle()
    val speed by vm.speedKmh.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val pins = remember(places) { places.mapNotNull { p -> p.geoPoint()?.let { it to p.auto } } }
    val tilesOn by vm.mapTiles.collectAsStateWithLifecycle()
    val here = track.points.lastOrNull()
    var message by remember { mutableStateOf<Int?>(null) }
    val label = stringResource(R.string.maps_my_car)
    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        com.sharkaawy.carlauncher.ui.components.LiveMap(track, speed, pins, Modifier.weight(1.1f).fillMaxSize(), if (tilesOn) vm.tileStore else null, onClick = {})
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.maps_tab_location), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            if (here == null) {
                Text(stringResource(R.string.maps_no_fix), fontSize = 18.sp, color = Warn)
            } else {
                Text(MapLinks.coords(here).replace(",", ",  "), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.maps_here_speed, (speed ?: 0f).toInt(), track.headingDeg.toInt()),
                    fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Action(Icons.Rounded.Map, stringResource(R.string.maps_show_google), true, Modifier.fillMaxWidth()) {
                message = if (vm.showCurrentLocation(label)) null else if (here == null) R.string.maps_no_fix else R.string.maps_not_found
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Action(Icons.Rounded.Share, stringResource(R.string.maps_share_spot), false, Modifier.weight(1f)) {
                    val p = here
                    if (p == null) message = R.string.maps_no_fix else runCatching {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, MapLinks.shareLink(p))
                        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                Action(Icons.Rounded.ContentCopy, stringResource(R.string.maps_copy_spot), false, Modifier.weight(1f)) {
                    val p = here
                    if (p == null) message = R.string.maps_no_fix else {
                        (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText("Location", MapLinks.coords(p)))
                        message = R.string.maps_copied
                    }
                }
            }
            Action(Icons.Rounded.Place, stringResource(R.string.maps_save_here), false, Modifier.fillMaxWidth()) {
                message = if (vm.saveCurrentLocation("")) R.string.maps_saved else R.string.maps_no_fix
            }
            message?.let { Text(stringResource(it), color = if (it == R.string.maps_saved || it == R.string.maps_copied) MaterialTheme.colorScheme.primary else Warn, fontSize = 16.sp) }
            Text(stringResource(R.string.maps_live_note), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The trips that were driven: pick one to see its route, and draw it in Google Maps. */
@Composable
private fun TripsTab(vm: CarCore) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    var picked by rememberSaveable { mutableLongStateOf(-1L) }
    var message by remember { mutableStateOf<Int?>(null) }
    val format = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT) }
    val trip = trips.firstOrNull { it.id == picked } ?: trips.firstOrNull()
    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(0.9f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.maps_tab_trips), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            if (trips.isEmpty()) {
                Text(stringResource(R.string.maps_no_trips), fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(trips, key = { it.id }) { t ->
                    val on = t.id == trip?.id
                    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), onClick = { picked = t.id; message = null }) {
                        Row(
                            Modifier.fillMaxWidth().background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent).padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Rounded.Route, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(format.format(java.util.Date(t.startMs)), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    String.format(java.util.Locale.US, "%.1f km · %d min", t.distanceKm, t.durationMs / 60_000),
                                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1.2f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (trip == null) {
                Text(stringResource(R.string.maps_pick_trip), fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val points by produceState<List<TrackPoint>?>(null, trip.id) { value = null; value = withContext(Dispatchers.IO) { vm.loadTrack(trip.id) } }
                val route = points
                Glass(Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(24.dp)) {
                    when {
                        route == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.route_loading), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        route.size < 2 -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.route_none), fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> RouteCanvas(route)
                    }
                }
                Action(Icons.Rounded.Map, stringResource(R.string.maps_route_google), true, Modifier.fillMaxWidth()) {
                    val r = route
                    message = if (r == null || r.size < 2) R.string.route_none else if (vm.showRouteOnMaps(r)) null else R.string.maps_route_failed
                }
                message?.let { Text(stringResource(it), color = Warn, fontSize = 16.sp) }
                Text(stringResource(R.string.maps_route_note), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Offline maps: they are downloaded inside Google Maps (nothing else may save its maps), so this page opens it at the right place and says what to press. */
@Composable
private fun OfflineTab(vm: CarCore) {
    var message by remember { mutableStateOf<Int?>(null) }
    val label = stringResource(R.string.maps_my_car)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.maps_tab_offline), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        // The street map drawn inside this app: kept on the unit, so it shows with no internet.
        val tilesOn by vm.mapTiles.collectAsStateWithLifecycle()
        val job by vm.tileJob.collectAsStateWithLifecycle()
        var km by rememberSaveable { mutableIntStateOf(10) }
        LaunchedEffect(Unit) { vm.refreshTileUsage() }
        Glass(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.maps_tiles_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.Switch(tilesOn, { vm.setMapTiles(it) })
                    Text(stringResource(R.string.maps_tiles_show), fontSize = 18.sp)
                }
                Text(stringResource(R.string.maps_tiles_note), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                com.sharkaawy.carlauncher.ui.components.Stepper(stringResource(R.string.maps_tiles_radius), km, "", { "$it km" }, step = 5) { km = it.coerceIn(5, 30) }
                if (job.total > 0) {
                    androidx.compose.material3.LinearProgressIndicator(progress = { job.done / job.total.toFloat() }, Modifier.fillMaxWidth())
                    Text(stringResource(R.string.maps_tiles_progress, job.done, job.total), fontSize = 16.sp)
                    Action(Icons.Rounded.CloudDownload, stringResource(R.string.cancel), false, Modifier.fillMaxWidth()) { vm.cancelMapDownload() }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Action(Icons.Rounded.CloudDownload, stringResource(R.string.maps_tiles_download), true, Modifier.weight(1f)) { vm.downloadMapArea(km) }
                        Action(Icons.Rounded.Delete, stringResource(R.string.maps_tiles_clear), false, Modifier.weight(1f)) { vm.clearMapTiles() }
                    }
                }
                Text(stringResource(R.string.maps_tiles_stored, job.storedTiles, job.storedMb), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (job.noFix) Text(stringResource(R.string.maps_no_fix), color = Warn, fontSize = 16.sp)
                if (job.tooBig) Text(stringResource(R.string.maps_tiles_too_big), color = Warn, fontSize = 16.sp)
            }
        }
        val resumes by vm.resumes.collectAsStateWithLifecycle()
        val navMode by vm.navApp.collectAsStateWithLifecycle()
        val osmand = remember(resumes, navMode) { vm.navPackage() != com.sharkaawy.carlauncher.data.NavChoice.GOOGLE_PKG }
        Text(stringResource(if (osmand) R.string.maps_om_intro else R.string.maps_offline_intro), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Glass(Modifier.fillMaxWidth(), RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                (if (osmand) listOf(R.string.maps_om_1, R.string.maps_om_2, R.string.maps_om_3, R.string.maps_om_4) else listOf(R.string.maps_offline_1, R.string.maps_offline_2, R.string.maps_offline_3, R.string.maps_offline_4)).forEachIndexed { i, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        Text(stringResource(step), fontSize = 18.sp)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // At the car's position when there is a fix, so the first thing Maps shows is the area worth saving.
            Action(Icons.Rounded.CloudDownload, stringResource(if (osmand) R.string.maps_om_open else R.string.maps_offline_open), true, Modifier.weight(1f)) {
                message = if (vm.showCurrentLocation(label) || vm.openMaps()) null else R.string.maps_not_found
            }
        }
        message?.let { Text(stringResource(it), color = Warn, fontSize = 16.sp) }
        Text(stringResource(if (osmand) R.string.maps_om_note else R.string.maps_offline_note), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

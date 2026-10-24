package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.clickable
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
    val places by vm.places.collectAsStateWithLifecycle()
    var destination by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<Int?>(null) }

    Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlassChip(true, { message = if (vm.openMaps()) null else R.string.maps_not_found }, Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.Map, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    Text(
                        stringResource(R.string.maps_open), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            Text(stringResource(R.string.maps_offline_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            message?.let { Text(stringResource(it), color = Warn, fontSize = 16.sp) }

            Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        destination, { destination = it },
                        label = { Text(stringResource(R.string.maps_destination)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        name, { name = it },
                        label = { Text(stringResource(R.string.maps_name)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GlassChip(true, {
                            if (destination.isNotBlank()) message = if (vm.navigate(destination.trim())) null else R.string.maps_not_found
                        }) {
                            Text(
                                stringResource(R.string.maps_navigate), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                            )
                        }
                        GlassChip(false, {
                            if (destination.isNotBlank()) { vm.savePlace(name, destination); destination = ""; name = ""; message = null }
                        }) {
                            Text(stringResource(R.string.maps_save_place), fontSize = 18.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
                        }
                    }
                }
            }

            GlassChip(false, {
                if (vm.saveCurrentLocation(name)) { name = ""; message = null } else message = R.string.maps_no_fix
            }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.maps_save_here), fontSize = 18.sp, modifier = Modifier.padding(vertical = 14.dp))
            }
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.maps_saved_places), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            if (places.isEmpty()) {
                Text(stringResource(R.string.maps_no_places), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(places, key = { it.id }) { place ->
                        PlaceCard(
                            place,
                            onNavigate = { message = if (vm.navigate(place.query)) null else R.string.maps_not_found },
                            onDelete = { vm.deletePlace(place.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceCard(place: SavedPlace, onNavigate: () -> Unit, onDelete: () -> Unit) {
    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), onClick = onNavigate) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(if (place.auto) Icons.Rounded.LocalParking else Icons.Rounded.Place, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(place.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (isCoordinates(place.query)) "GPS  ${place.query}" else place.query,
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.size(52.dp).clip(CircleShape).clickable(onClick = onDelete), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Delete, stringResource(R.string.maps_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

package com.sharkaawy.carlauncher.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Chips that wrap onto the next line instead of running off the screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

/** The bar at the top of a list page: the filter chips (wrapping) and one refresh button at the end, the same on every page. */
@Composable
internal fun FilterBar(busy: Boolean, onRefresh: () -> Unit, chips: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        ChipFlow(Modifier.weight(1f), chips)
        IconButton(onRefresh, enabled = !busy) { Icon(Icons.Rounded.Refresh, stringResource(R.string.site_refresh)) }
    }
}

/** A field that opens a list to choose from (a governorate, a wilayat); [onPick] gets the index chosen. */
@androidx.compose.runtime.Composable
internal fun PickBox(label: String, value: String, options: List<String>, onPick: (Int) -> Unit) {
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth()) {
        androidx.compose.material3.OutlinedButton({ open = true }, androidx.compose.ui.Modifier.fillMaxWidth(), enabled = options.isNotEmpty()) {
            androidx.compose.material3.Text(if (value.isBlank()) label else "$label: $value", maxLines = 1)
        }
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o -> androidx.compose.material3.DropdownMenuItem({ androidx.compose.material3.Text(o) }, { open = false; onPick(i) }) }
        }
    }
}

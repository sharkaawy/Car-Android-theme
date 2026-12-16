package com.sharkaawy.carlauncher.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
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

// ---- The look of the design: frosted cards with a fine light border, orange gradient buttons, orange section titles, a floating bottom bar. ----
internal val Orange1 = androidx.compose.ui.graphics.Color(0xFFE3A55C)
internal val Orange2 = androidx.compose.ui.graphics.Color(0xFFD98A5A)
/** The orange controls (buttons, the open tab, the open menu item): a glass tile with a fine orange edge and orange text. */
internal val OnOrange = androidx.compose.ui.graphics.Color(0xFFEDB777)
internal val OrangeEdge = androidx.compose.ui.graphics.Color(0xB3E3A55C)
internal val OrangeBrush: androidx.compose.ui.graphics.Brush get() = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color(0x24E3A55C))
internal val CardShape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)

/** The app's card: a frosted-glass panel with a fine light edge. [tint] colours it (a warning, a success). Replaces the stock Material card in this package. */
@androidx.compose.runtime.Composable
internal fun Card(
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color? = null,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val fill = if (tint != null) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.30f), tint.copy(alpha = 0.14f)))
    else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0x24FFFFFF), androidx.compose.ui.graphics.Color(0x14FFFFFF)))
    val edge = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0x1AFFFFFF), androidx.compose.ui.graphics.Color(0x08FFFFFF)))
    androidx.compose.foundation.layout.Column(
        modifier.clip(CardShape).background(fill).border(1.dp, edge, CardShape),
        content = content,
    )
}

/** The main button: an orange gradient pill with dark text. */
@androidx.compose.runtime.Composable
internal fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides OnOrange) {
        Row(
            modifier.heightIn(min = 46.dp).alpha(if (enabled) 1f else 0.4f).clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(OrangeBrush).border(1.5.dp, OrangeEdge, androidx.compose.foundation.shape.RoundedCornerShape(50))
                .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.ProvideTextStyle(androidx.compose.material3.MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) { content() }
        }
    }
}

/** A section heading: orange text with a thin line fading away beside it. */
@androidx.compose.runtime.Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        androidx.compose.material3.Text(text, fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = Orange1)
        androidx.compose.foundation.layout.Box(
            Modifier.weight(1f).height(2.dp).background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, Orange2.copy(alpha = 0.8f)))),
        )
    }
}

/** One page of the bottom bar: its number, icon and name. */
internal data class NavPage(val page: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: Int)

/** The floating bottom bar: a rounded glass panel; the open page sits in an orange rounded tile. */
@androidx.compose.runtime.Composable
internal fun PhoneNavBar(pages: List<NavPage>, current: Int, onPage: (Int) -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().clip(shape)
            .background(androidx.compose.ui.graphics.Color(0x2EFFFFFF)).border(1.dp, androidx.compose.ui.graphics.Color(0x33FFFFFF), shape).padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        for (p in pages) {
            val on = p.page == current
            androidx.compose.foundation.layout.Column(
                Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                    .then(if (on) Modifier.background(OrangeBrush).border(1.5.dp, OrangeEdge, androidx.compose.foundation.shape.RoundedCornerShape(22.dp)) else Modifier)
                    .clickable { onPage(p.page) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                androidx.compose.material3.Icon(p.icon, null, Modifier.size(26.dp), tint = if (on) OnOrange else androidx.compose.ui.graphics.Color(0xFF9A9EBE))
                androidx.compose.material3.Text(
                    androidx.compose.ui.res.stringResource(p.label), maxLines = 1, fontSize = 11.sp,
                    fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
                    color = if (on) OnOrange else androidx.compose.ui.graphics.Color(0xFF9A9EBE),
                )
            }
        }
    }
}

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
import androidx.compose.ui.graphics.compositeOver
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

// ---- The look of the design: flat solid panels with a fine outline, a blue accent, light and dark themes that follow the phone. ----
internal data class Pal(
    val dark: Boolean,
    val primary: androidx.compose.ui.graphics.Color, val onPrimary: androidx.compose.ui.graphics.Color,
    val primaryContainer: androidx.compose.ui.graphics.Color, val onPrimaryContainer: androidx.compose.ui.graphics.Color,
    val secondary: androidx.compose.ui.graphics.Color, val secondaryContainer: androidx.compose.ui.graphics.Color, val onSecondaryContainer: androidx.compose.ui.graphics.Color,
    val tertiary: androidx.compose.ui.graphics.Color,
    val error: androidx.compose.ui.graphics.Color,
    val surface: androidx.compose.ui.graphics.Color,
    val containerLow: androidx.compose.ui.graphics.Color, val container: androidx.compose.ui.graphics.Color,
    val containerHigh: androidx.compose.ui.graphics.Color, val containerHighest: androidx.compose.ui.graphics.Color,
    val onSurface: androidx.compose.ui.graphics.Color, val onSurfaceVariant: androidx.compose.ui.graphics.Color,
    val outline: androidx.compose.ui.graphics.Color, val outlineVariant: androidx.compose.ui.graphics.Color,
    val success: androidx.compose.ui.graphics.Color, val warning: androidx.compose.ui.graphics.Color,
)

private fun c(v: Long) = androidx.compose.ui.graphics.Color(v)

internal val DarkPal = Pal(
    true, c(0xFF4D8EFF), c(0xFF001A42), c(0xFF6E9FFF), c(0xFF002150), c(0xFF2DB7F2), c(0xFF00668A), c(0xFFF2F9FF), c(0xFFFBABFF), c(0xFFFF716C),
    c(0xFF080E1B), c(0xFF0C1322), c(0xFF121929), c(0xFF181F31), c(0xFF1D2639), c(0xFFE0E5F8), c(0xFFA5ABBD), c(0xFF707586), c(0xFF424857),
    c(0xFF4ADE80), c(0xFFFBBF24),
)
internal val LightPal = Pal(
    false, c(0xFF0057BD), c(0xFFFFFFFF), c(0xFFD8E6FF), c(0xFF002B66), c(0xFF006286), c(0xFFD6F0FF), c(0xFF003B52), c(0xFF6D28D9), c(0xFFB91C1C),
    c(0xFFFFFFFF), c(0xFFF8FAFC), c(0xFFF1F5F9), c(0xFFE8EEF5), c(0xFFDCE4EF), c(0xFF0F172A), c(0xFF475569), c(0xFF64748B), c(0xFFCBD5E1),
    c(0xFF15803D), c(0xFFB45309),
)

internal val LocalPal = androidx.compose.runtime.staticCompositionLocalOf { DarkPal }
internal val CardShape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)

/** The app's card: a solid panel with a fine outline. [tint] colours it (a warning, a success). Replaces the stock Material card in this package. */
@androidx.compose.runtime.Composable
internal fun Card(
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color? = null,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val pal = LocalPal.current
    val fill = if (tint != null) tint.copy(alpha = 0.14f).compositeOver(pal.container) else pal.container
    androidx.compose.foundation.layout.Column(
        modifier.clip(CardShape).background(fill).border(1.dp, pal.outlineVariant, CardShape),
        content = content,
    )
}

/** The main button: a solid pill in the accent colour ([tonal] = the quieter container colour). */
@androidx.compose.runtime.Composable
internal fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tonal: Boolean = false,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val pal = LocalPal.current
    val bg = if (tonal) pal.primaryContainer else pal.primary
    val fg = if (tonal) pal.onPrimaryContainer else pal.onPrimary
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides fg) {
        Row(
            modifier.heightIn(min = 46.dp).alpha(if (enabled) 1f else 0.4f).clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(bg)
                .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.ProvideTextStyle(androidx.compose.material3.MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) { content() }
        }
    }
}

/** A round icon button on a container with an outline (the menu, the refresh). */
@androidx.compose.runtime.Composable
internal fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, modifier: Modifier = Modifier, size: Int = 40, onClick: () -> Unit) {
    val pal = LocalPal.current
    androidx.compose.foundation.layout.Box(
        modifier.size(size.dp).clip(androidx.compose.foundation.shape.CircleShape).background(pal.containerHigh).border(1.dp, pal.outlineVariant, androidx.compose.foundation.shape.CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { androidx.compose.material3.Icon(icon, description, Modifier.size(22.dp)) }
}

/** The round user letter with the accent ring. */
@androidx.compose.runtime.Composable
internal fun UserBadge(letter: String?, icon: androidx.compose.ui.graphics.vector.ImageVector, size: Int = 32) {
    val pal = LocalPal.current
    androidx.compose.foundation.layout.Box(
        Modifier.size(size.dp).clip(androidx.compose.foundation.shape.CircleShape).background(pal.secondaryContainer).border(1.dp, pal.primary, androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (letter != null) androidx.compose.material3.Text(letter, fontSize = (size * 0.5).sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = pal.onSecondaryContainer)
        else androidx.compose.material3.Icon(icon, null, Modifier.size((size * 0.55).dp), tint = pal.onSecondaryContainer)
    }
}

/** A section heading in the accent colour. */
@androidx.compose.runtime.Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.Text(
        text, modifier.fillMaxWidth().padding(top = 6.dp), fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = LocalPal.current.primary,
    )
}

/** One page of the bottom bar: its number, icon and name. */
internal data class NavPage(val page: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: Int)

/** The bottom bar: a flat panel with a line on top; the open page is a filled accent tile. */
@androidx.compose.runtime.Composable
internal fun PhoneNavBar(pages: List<NavPage>, current: Int, onPage: (Int) -> Unit) {
    val pal = LocalPal.current
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().background(pal.containerLow)) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(1.dp).background(pal.outlineVariant))
        Row(Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (p in pages) {
                val on = p.page == current
                val fg = if (on) pal.onPrimary else pal.onSurfaceVariant
                androidx.compose.foundation.layout.Column(
                    Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .then(if (on) Modifier.background(pal.primary) else Modifier)
                        .clickable { onPage(p.page) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    androidx.compose.material3.Icon(p.icon, null, Modifier.size(24.dp), tint = fg)
                    androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(p.label), maxLines = 1, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = fg)
                }
            }
        }
    }
}

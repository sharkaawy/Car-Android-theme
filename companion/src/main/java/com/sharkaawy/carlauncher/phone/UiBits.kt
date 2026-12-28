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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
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
// The accent follows the look chosen on the "Look and car" page (orange by default); the names stay from the original orange design.
internal val Orange1: androidx.compose.ui.graphics.Color get() = PhoneLook.accent
internal val Orange2: androidx.compose.ui.graphics.Color get() =
    if (PhoneLook.accentIndex == 0 && PhoneLook.picked(PhoneLook.Part.ACCENT) == null && !PhoneLook.light) androidx.compose.ui.graphics.Color(0xFFD98A5A) else androidx.compose.ui.graphics.lerp(PhoneLook.accent, androidx.compose.ui.graphics.Color.Black, 0.12f)
/** The orange controls (buttons, the open tab, the open menu item): a glass tile with a fine orange edge and orange text. */
internal val OnOrange: androidx.compose.ui.graphics.Color get() = androidx.compose.ui.graphics.lerp(PhoneLook.accent, androidx.compose.ui.graphics.Color.White, 0.15f)
internal val OrangeEdge: androidx.compose.ui.graphics.Color get() = PhoneLook.accent.copy(alpha = 0.7f)
internal val OrangeBrush: androidx.compose.ui.graphics.Brush get() = androidx.compose.ui.graphics.SolidColor(PhoneLook.accent.copy(alpha = 0.14f))
internal val CardShape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)

/** The app's card: a frosted-glass panel with a fine light edge. [tint] colours it (a warning, a success). Replaces the stock Material card in this package. */
@androidx.compose.runtime.Composable
internal fun Card(
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color? = null,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val picked = PhoneLook.picked(PhoneLook.Part.CARD)
    val fill = if (tint != null) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.30f), tint.copy(alpha = 0.14f)))
    else if (picked != null) androidx.compose.ui.graphics.SolidColor(picked)
    else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(PhoneColors.veil(0x24), PhoneColors.veil(0x14)))
    val edge = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(PhoneColors.veil(0x1A), PhoneColors.veil(0x08)))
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

/** The floating bottom bar: a slim rounded glass panel with icons only (the name is read aloud by TalkBack); the open page sits in an orange pill. */
@androidx.compose.runtime.Composable
internal fun PhoneNavBar(pages: List<NavPage>, current: Int, onPage: (Int) -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(shape)
            .background(PhoneColors.veil(0x2E)).border(1.dp, PhoneColors.veil(0x33), shape).padding(4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        for (p in pages) {
            val on = p.page == current
            androidx.compose.foundation.layout.Box(
                Modifier.weight(1f).height(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .then(if (on) Modifier.background(OrangeBrush).border(1.5.dp, OrangeEdge, androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) else Modifier)
                    .clickable { onPage(p.page) },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(p.icon, androidx.compose.ui.res.stringResource(p.label), Modifier.size(26.dp), tint = if (on) OnOrange else androidx.compose.ui.graphics.Color(0xFF9A9EBE))
            }
        }
    }
}

// ---- Details opened from a list: a sheet from the bottom, its lines, and the confirm step before an action ----
internal val SheetColor: androidx.compose.ui.graphics.Color get() = if (PhoneLook.light) androidx.compose.ui.graphics.Color(0xFFFFFFFF) else androidx.compose.ui.graphics.Color(0xFF161C2C)

/** Colours that change with the phone app's background (light or dark), so text and states stay readable on both. */
internal object PhoneColors {
    private val light get() = PhoneLook.light
    val green: androidx.compose.ui.graphics.Color get() = androidx.compose.ui.graphics.Color(if (light) 0xFF1B8A4C else 0xFF69F0AE)
    val amber: androidx.compose.ui.graphics.Color get() = androidx.compose.ui.graphics.Color(if (light) 0xFFA66300 else 0xFFFFD740)
    val red: androidx.compose.ui.graphics.Color get() = androidx.compose.ui.graphics.Color(if (light) 0xFFC62828 else 0xFFFF8A80)
    /** Quiet text (units, labels, times): pale lilac on dark, slate grey on light, or the picked text colour a little faded; [dark] is the colour used on the dark background. */
    fun muted(dark: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color =
        PhoneLook.picked(PhoneLook.Part.TEXT)?.copy(alpha = 0.7f) ?: if (light) androidx.compose.ui.graphics.Color(0xFF5B6075) else dark
    /** A bright tint made deep enough to read on white (unchanged on dark). */
    fun tone(c: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color = if (light) androidx.compose.ui.graphics.lerp(c, androidx.compose.ui.graphics.Color.Black, 0.4f) else c
    /** Main text (white on dark, near-black on light). */
    val text: androidx.compose.ui.graphics.Color get() = PhoneLook.picked(PhoneLook.Part.TEXT) ?: androidx.compose.ui.graphics.Color(if (light) 0xFF1D2030 else 0xFFFFFFFF)
    /** The body text: the picked colour, else soft white on dark and near-black on light. */
    val ink: androidx.compose.ui.graphics.Color get() = PhoneLook.picked(PhoneLook.Part.TEXT) ?: androidx.compose.ui.graphics.Color(if (light) 0xFF1D2030 else 0xFFCFD2E6)
    /** The side menu's items: their fill and their edge (null = no edge). */
    val menuItem: androidx.compose.ui.graphics.Color get() = PhoneLook.picked(PhoneLook.Part.ITEM) ?: veil(0x14)
    val menuEdge: androidx.compose.ui.graphics.Color? get() = PhoneLook.picked(PhoneLook.Part.EDGE)
    /** A thin see-through layer for tiles and lines: white over the dark background, black over the light one. */
    fun veil(alpha: Int): androidx.compose.ui.graphics.Color =
        if (light) androidx.compose.ui.graphics.Color(0, 0, 0, (alpha * 0.6f).toInt().coerceAtLeast(12)) else androidx.compose.ui.graphics.Color(255, 255, 255, alpha)
}
internal val DangerColor = androidx.compose.ui.graphics.Color(0xFFFF8A80)

/** A sheet that rises from the bottom over a dimmed page; a tap outside or Back closes it. Its content scrolls when it is tall. */
@Composable
internal fun DetailSheet(onClose: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val outside = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val inside = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().clickable(interactionSource = outside, indication = null, onClick = onClose),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            val maxH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.88f).dp
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxWidth().heightIn(max = maxH)
                    .clip(shape).background(SheetColor).border(1.dp, androidx.compose.ui.graphics.Color(0x1AFFFFFF), shape)
                    .clickable(interactionSource = inside, indication = null) { }
                    .navigationBarsPadding()
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.align(Alignment.CenterHorizontally).size(width = 40.dp, height = 4.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.dp)).background(androidx.compose.ui.graphics.Color(0x40FFFFFF)),
                )
                content()
            }
        }
    }
}

/** One line of details: an icon, a small label and the value; [onClick] makes it a link (call, copy…). */
@Composable
internal fun InfoLine(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, onClick: (() -> Unit)? = null) {
    if (value.isBlank()) return
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(label, fontSize = 12.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.material3.Text(value, fontSize = 15.sp, color = if (onClick != null) Orange1 else androidx.compose.ui.graphics.Color.Unspecified)
        }
    }
}

/** A small rounded label in a colour (a state). */
@Composable
internal fun StatePill(text: String, color: androidx.compose.ui.graphics.Color) {
    androidx.compose.material3.Text(
        text, color = color, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), androidx.compose.foundation.shape.RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** A section title inside a sheet. */
@Composable
internal fun SheetTitle(text: String) =
    androidx.compose.material3.Text(text, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = Orange1, modifier = Modifier.padding(top = 4.dp))

/** "Are you sure?" before an action; [danger] paints the confirm button red. */
@Composable
internal fun ConfirmDialog(title: String, body: String, confirm: String, danger: Boolean = false, onConfirm: () -> Unit, onClose: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        containerColor = SheetColor,
        title = { androidx.compose.material3.Text(title) },
        text = { androidx.compose.material3.Text(body, fontSize = 14.sp) },
        confirmButton = {
            androidx.compose.material3.TextButton({ onClose(); onConfirm() }) {
                androidx.compose.material3.Text(confirm, color = if (danger) DangerColor else Orange1, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClose) { androidx.compose.material3.Text(stringResource(R.string.lic_cancel)) } },
    )
}

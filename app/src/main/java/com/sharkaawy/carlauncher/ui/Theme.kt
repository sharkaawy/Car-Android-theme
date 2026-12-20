package com.sharkaawy.carlauncher.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Typography
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.data.UiScale
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

val Accents = listOf(
    Color(0xFFFF9230), // orange (the pin in the reference palette)
    Color(0xFF00E5FF), // cyan
    Color(0xFF69F0AE), // green
    Color(0xFFFF4081), // pink
    Color(0xFFFFD740), // amber
)

/** The plain look used when the unit has no theme licence. */
val PlainAccent = Color(0xFF90A4C8)
val PlainBackground = Color(0xFF10151D)

val Warn = Color(0xFFFFD740)
val Danger = Color(0xFFFF5252)
val Healthy = Color(0xFF5FD08A)

private val Night = Color(0xFF0A0E14)

/** Stepped palette: plum → indigo → blue (the same colours as the website and the social posts), only slightly deepened for night driving. */
val BandColors: List<Color> = listOf(
    0xFF7A3070, 0xFF673072, 0xFF543074, 0xFF422F76, 0xFF2F2F78,
    0xFF2B3A7E, 0xFF274485, 0xFF234F8C, 0xFF1F5A92,
).map { lerp(Color(it), Night, 0.14f) }

/** A whole-screen look: the background bands (the glass panels sample them too) and the accent colour that suits them. */
class Look(val bands: List<Color>, val accent: Int)

private fun steps(from: Long, to: Long, n: Int = 9) = List(n) { i -> lerp(Color(from), Color(to), i / (n - 1f)) }

val Looks: List<Look> = listOf(
    Look(BandColors, 0),                       // plum → blue (the original)
    Look(steps(0xFF050A08, 0xFF0C1F17), 2),    // neon night: near-black with a green glow, green accent
    Look(steps(0xFF16191E, 0xFF2B3038), 0),    // graphite: calm grey, orange accent
    Look(steps(0xFF081428, 0xFF11406A), 1),    // midnight blue, cyan accent
)

/** Dark-only on purpose: a bright screen is distracting and glaring when driving at night. */
@Composable
fun CarTheme(accent: Color, fontFamily: FontFamily? = null, fontScalePct: Int = 100, uiScalePct: Int = 0, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val ui = UiScale.factor(config.screenWidthDp.toFloat(), config.screenHeightDp.toFloat(), uiScalePct)
    MaterialTheme(
        typography = if (fontFamily == null) Typography() else Typography().withFamily(fontFamily),
        colorScheme = darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF1A0E00),
            background = Night,
            onBackground = Color.White,
            surface = Color(0x24FFFFFF),
            onSurface = Color.White,
            surfaceVariant = Color(0x33FFFFFF),
            onSurfaceVariant = Color(0xFFD3D9EE),
        ),
    ) {
        // There is no Surface at the root, so without this every un-coloured Text would be black.
        CompositionLocalProvider(
            LocalContentColor provides Color.White,
            LocalDensity provides Density(density.density * ui, density.fontScale * fontScalePct / 100f),
            LocalTextStyle provides LocalTextStyle.current.merge(TextStyle(fontFamily = fontFamily)),
            content = content,
        )
    }
}

/** The Cairo font in the four weights the app uses (bundled, OFL-licensed: see licenses/Cairo-OFL.txt). */
val CairoFamily = FontFamily(
    Font(R.font.cairo_regular, FontWeight.Normal),
    Font(R.font.cairo_medium, FontWeight.Medium),
    Font(R.font.cairo_semibold, FontWeight.SemiBold),
    Font(R.font.cairo_bold, FontWeight.Bold),
)

/** Montserrat for English, in the same four weights (bundled, OFL-licensed: see licenses/Montserrat-OFL.txt). */
val MontserratFamily = FontFamily(
    Font(R.font.montserrat_regular, FontWeight.Normal),
    Font(R.font.montserrat_medium, FontWeight.Medium),
    Font(R.font.montserrat_semibold, FontWeight.SemiBold),
    Font(R.font.montserrat_bold, FontWeight.Bold),
)

/** The app's font for the language the screen is in: Cairo for Arabic, Montserrat for English. */
@Composable
fun appFontFamily(): FontFamily =
    if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) CairoFamily else MontserratFamily

/** The same choice for the plain views drawn over other apps; null leaves the system font. */
fun appTypeface(context: android.content.Context, bold: Boolean): android.graphics.Typeface? = runCatching {
    val arabic = context.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
    androidx.core.content.res.ResourcesCompat.getFont(
        context, if (arabic) (if (bold) R.font.cairo_bold else R.font.cairo_regular) else (if (bold) R.font.montserrat_bold else R.font.montserrat_regular),
    )
}.getOrNull()

private fun Typography.withFamily(f: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f), displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f), headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f), titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f), bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f), labelSmall = labelSmall.copy(fontFamily = f),
)

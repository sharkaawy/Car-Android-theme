package com.sharkaawy.carlauncher.ui

import androidx.compose.material3.LocalContentColor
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

val Warn = Color(0xFFFFD740)
val Danger = Color(0xFFFF5252)

private val Night = Color(0xFF0A0E14)

/** Stepped palette taken from the reference strip (purple → blue), deepened for night driving. */
val BandColors: List<Color> = listOf(
    0xFF9B4C9E, 0xFF8A4BA2, 0xFF704AA5, 0xFF5A4BA6, 0xFF4A50A8,
    0xFF4160B2, 0xFF3F76BE, 0xFF4083C8, 0xFF3A66B0,
).map { lerp(Color(it), Night, 0.38f) }

/** Dark-only on purpose: a bright screen is distracting and glaring when driving at night. */
@Composable
fun CarTheme(accent: Color, content: @Composable () -> Unit) {
    MaterialTheme(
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
        CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
    }
}

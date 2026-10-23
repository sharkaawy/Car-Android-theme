package com.sharkaawy.carlauncher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accents = listOf(
    Color(0xFF00E5FF), // cyan
    Color(0xFF69F0AE), // green
    Color(0xFFFFB300), // amber
    Color(0xFFFF4081), // pink
    Color(0xFF7C4DFF), // violet
)

val Warn = Color(0xFFFFB300)
val Danger = Color(0xFFFF5252)

/** Dark-only on purpose: a bright screen is distracting and glaring when driving at night. */
@Composable
fun CarTheme(accent: Color, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF00151A),
            background = Color(0xFF0A0E14),
            onBackground = Color(0xFFE6EDF3),
            surface = Color(0xFF131A24),
            onSurface = Color(0xFFE6EDF3),
            surfaceVariant = Color(0xFF1B2533),
            onSurfaceVariant = Color(0xFF8B98A9),
        ),
        content = content,
    )
}

package dev.focusguard.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.focusguard.design.Look
import dev.focusguard.design.Palette

val LocalPalette = staticCompositionLocalOf { Look.OBSIDIAN.dark }

@Composable
fun FocusGuardTheme(palette: Palette, content: @Composable () -> Unit) {
    val base = if (palette.dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = Color(palette.accent),
        onPrimary = Color(palette.onAccent),
        primaryContainer = Color(palette.accent),
        onPrimaryContainer = Color(palette.onAccent),
        secondary = Color(palette.accent),
        secondaryContainer = Color(palette.surfaceHigh),
        onSecondaryContainer = Color(palette.text),
        background = Color(palette.background),
        onBackground = Color(palette.text),
        surface = Color(palette.background),
        onSurface = Color(palette.text),
        surfaceVariant = Color(palette.surfaceHigh),
        onSurfaceVariant = Color(palette.textMuted),
        surfaceContainerLowest = Color(palette.surface),
        surfaceContainerLow = Color(palette.surface),
        surfaceContainer = Color(palette.surface),
        surfaceContainerHigh = Color(palette.surfaceHigh),
        surfaceContainerHighest = Color(palette.surfaceHigh),
        outline = Color(palette.outline),
        outlineVariant = Color(palette.outline),
        error = Color(palette.danger),
        inverseSurface = Color(palette.surfaceHigh),
        inverseOnSurface = Color(palette.text),
        inversePrimary = Color(palette.accent),
    )
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}

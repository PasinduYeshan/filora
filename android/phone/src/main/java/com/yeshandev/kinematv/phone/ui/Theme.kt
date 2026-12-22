package com.yeshandev.kinematv.phone.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Filora's Graphite, as on the TV: neutral near-black and greys with white text; violet kept small, for progress, labels and choices. */
object Palette {
    val background = Color(0xFF0A0A0C)
    val surface = Color(0xFF1C1C1E)
    val surfaceHigh = Color(0xFF2C2C2E)
    val text = Color(0xFFF5F5F7)
    val muted = Color(0xFFA1A1A6)
    val accent = Color(0xFF9D93F0)
    val onAccent = Color(0xFF0A0A0C)
    val accentHigh = Color(0xFFB3ABF5)
    val accentWash = Color(0xFF242230)
    val error = Color(0xFFFF8A80)
    val ok = Color(0xFF7BD88F)
    val outline = Color(0xFF3A3A3C)
}

/** One set of gaps for every screen. */
object Spacing {
    /** Left and right edge of a page. */
    val page = 16.dp
    /** Between buttons and chips in a row. */
    val buttons = 8.dp
    /** Between sections of a page. */
    val section = 24.dp
}

@Composable
fun PhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.accent,
            onPrimary = Palette.onAccent,
            primaryContainer = Palette.accentWash,
            onPrimaryContainer = Palette.accentHigh,
            secondary = Palette.accentHigh,
            onSecondary = Palette.onAccent,
            secondaryContainer = Palette.accentWash,
            onSecondaryContainer = Palette.accentHigh,
            background = Palette.background,
            onBackground = Palette.text,
            surface = Palette.background,
            onSurface = Palette.text,
            surfaceVariant = Palette.surfaceHigh,
            onSurfaceVariant = Palette.muted,
            surfaceContainerLowest = Palette.background,
            surfaceContainerLow = Palette.surface,
            surfaceContainer = Palette.surface,
            surfaceContainerHigh = Palette.surfaceHigh,
            surfaceContainerHighest = Palette.surfaceHigh,
            outline = Palette.outline,
            outlineVariant = Palette.outline,
            error = Palette.error,
        ),
        content = content,
    )
}

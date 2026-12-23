package com.yeshandev.kinematv.phone.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Filora's look, as on the TV: neutral charcoal with white text, progress and choices; the colour comes from the artwork. */
object Palette {
    val background = Color(0xFF0F0F0F)
    val surface = Color(0xFF242424)
    val surfaceHigh = Color(0xFF343434)
    val text = Color(0xFFF5F5F5)
    val muted = Color(0xFFA6A6A6)
    val accent = Color(0xFFF0F0F0)
    val onAccent = Color(0xFF0F0F0F)
    val accentHigh = Color(0xFFC8C8C8)
    val accentWash = Color(0xFF3A3A3A)
    val error = Color(0xFFFF8A80)
    val ok = Color(0xFF7BD88F)
    val outline = Color(0xFF484848)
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
            onPrimaryContainer = Palette.text,
            secondary = Palette.accentHigh,
            onSecondary = Palette.onAccent,
            secondaryContainer = Palette.accentWash,
            onSecondaryContainer = Palette.text,
            // The library's own tertiary and tint are purple.
            tertiary = Palette.accentHigh,
            onTertiary = Palette.onAccent,
            tertiaryContainer = Palette.accentWash,
            onTertiaryContainer = Palette.text,
            surfaceTint = Palette.accent,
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

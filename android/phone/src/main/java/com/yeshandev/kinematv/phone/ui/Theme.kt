package com.yeshandev.kinematv.phone.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Filora's Midnight Violet, as on the TV: dark neutral surfaces, violet for choices and the main action. */
object Palette {
    val background = Color(0xFF101116)
    val surface = Color(0xFF1C1D27)
    val surfaceHigh = Color(0xFF252633)
    val text = Color(0xFFF2F0F8)
    val muted = Color(0xFF9C9CA9)
    val accent = Color(0xFF8175E8)
    val onAccent = Color(0xFF101116)
    val accentHigh = Color(0xFFC5BDFB)
    val accentWash = Color(0xFF26233F)
    val error = Color(0xFFFF8A80)
    val ok = Color(0xFF7BD88F)
    val outline = Color(0xFF30313D)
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

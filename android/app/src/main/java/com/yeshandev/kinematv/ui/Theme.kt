package com.yeshandev.kinematv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * Filora's look: neutral charcoal with white text, and white for focus, progress and
 * badges. There is no brand hue, so the only colour on screen is the artwork's.
 * White on the white focus fill can't be seen: a mark that also shows there uses [Palette.accentOnFocus].
 */
object Palette {
    val background = Color(0xFF0F0F0F)
    val surface = Color(0xFF242424)
    val surfaceHigh = Color(0xFF343434)
    val text = Color(0xFFF5F5F5)
    val muted = Color(0xFFA6A6A6)
    /** Progress, badges, ticks and switches that are on. */
    val accent = Color(0xFFF0F0F0)
    val onAccent = Color(0xFF0F0F0F)
    /** Small labels, a step quieter than [text]. */
    val accentHigh = Color(0xFFC8C8C8)
    /** What the D-pad is on: a white fill with dark content. */
    val focus = Color(0xFFF0F0F0)
    val onFocus = Color(0xFF0F0F0F)
    /** The accent's stand-in on the [focus] fill. */
    val accentOnFocus = Color(0xFF3C3C3C)
    /** A lighter fill behind accent text. */
    val accentWash = Color(0xFF3A3A3A)
    /** A chosen chip or option that focus isn't on: a mid grey, so it can't be mistaken for focus. */
    val selected = Color(0xFF4A4A4A)
    val error = Color(0xFFFF8A80)
    val ok = Color(0xFF7BD88F)
    /** A panel on the background (settings detail). */
    val panel = Color(0xFF1A1A1A)
    /** A card inside a panel. */
    val raised = Color(0xFF2B2B2B)
    val outline = Color(0xFF484848)
    val hairline = Color(0xFF303030)
}

/**
 * Shared gaps: the same kind of thing is spaced the same on every screen.
 * Use these instead of a number in a new row of buttons or chips.
 */
object Spacing {
    /**
     * Between buttons, chips and tabs in a row, and between rows of chips.
     * A focused one grows by [FOCUS_GROWTH], which leaves most of this clear.
     */
    val buttons = 16.dp
}

@Composable
fun KinemaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.accent,
            onPrimary = Palette.onAccent,
            secondary = Palette.accent,
            onSecondary = Palette.onAccent,
            // The library's own containers and tertiary are tinted purple; the selected tab uses one.
            primaryContainer = Palette.accentWash,
            onPrimaryContainer = Palette.text,
            secondaryContainer = Palette.accentWash,
            onSecondaryContainer = Palette.text,
            tertiary = Palette.accentHigh,
            onTertiary = Palette.onAccent,
            tertiaryContainer = Palette.accentWash,
            onTertiaryContainer = Palette.text,
            surfaceTint = Palette.accent,
            background = Palette.background,
            onBackground = Palette.text,
            surface = Palette.surface,
            onSurface = Palette.text,
            surfaceVariant = Palette.surfaceHigh,
            onSurfaceVariant = Palette.muted,
            error = Palette.error,
            // The library fills focused surfaces and list items with the inverse colours.
            inverseSurface = Palette.focus,
            inverseOnSurface = Palette.onFocus,
            border = Palette.focus,
            borderVariant = Palette.surfaceHigh,
        ),
        content = content,
    )
}

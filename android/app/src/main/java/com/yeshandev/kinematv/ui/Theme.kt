package com.yeshandev.kinematv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/**
 * Filora's Graphite: neutral near-black and greys with white text, and white for focus.
 * Violet is kept small: progress, badges, labels and switches that are on.
 */
object Palette {
    val background = Color(0xFF0A0A0C)
    val surface = Color(0xFF1C1C1E)
    val surfaceHigh = Color(0xFF2C2C2E)
    val text = Color(0xFFF5F5F7)
    val muted = Color(0xFFA1A1A6)
    val accent = Color(0xFF9D93F0)
    val onAccent = Color(0xFF0A0A0C)
    /** Light violet: violet text on the dark grounds. */
    val accentHigh = Color(0xFFB3ABF5)
    /** What the D-pad is on: a white fill with dark content. */
    val focus = Color(0xFFF5F5F7)
    val onFocus = Color(0xFF0A0A0C)
    /** Violet that reads on the [focus] fill. */
    val accentOnFocus = Color(0xFF4A3FB0)
    /** A faint violet wash behind accent text. */
    val accentWash = Color(0xFF242230)
    /** A chosen chip or option that focus isn't on: a light grey, so it can't be mistaken for focus. */
    val selected = Color(0xFF48484A)
    val error = Color(0xFFFF8A80)
    val ok = Color(0xFF7BD88F)
    /** A panel on the background (settings detail). */
    val panel = Color(0xFF141416)
    /** A card inside a panel. */
    val raised = Color(0xFF232325)
    val outline = Color(0xFF3A3A3C)
    val hairline = Color(0xFF2A2A2C)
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

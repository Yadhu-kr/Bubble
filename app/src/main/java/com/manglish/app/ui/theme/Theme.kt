package com.manglish.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.manglish.app.data.preferences.TuiThemeMode

val LocalTuiPalette = staticCompositionLocalOf { EspressoMatrixPalette }

object TuiTheme {
    val palette: TuiPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalTuiPalette.current
}

@Composable
fun ManglishTheme(
    themeMode: TuiThemeMode = TuiThemeMode.OBSIDIAN_AMBER,
    content: @Composable () -> Unit
) {
    val palette = when (themeMode) {
        TuiThemeMode.PAPER_INK -> ParchmentMatrixPalette
        TuiThemeMode.OBSIDIAN_AMBER -> EspressoMatrixPalette
    }

    val colorScheme = if (themeMode == TuiThemeMode.PAPER_INK) {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.surfaceAlt,
            onPrimaryContainer = palette.ink,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.inkMuted,
            outline = palette.border,
            outlineVariant = palette.borderStrong,
            error = palette.err
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.surfaceAlt,
            onPrimaryContainer = palette.ink,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.inkMuted,
            outline = palette.border,
            outlineVariant = palette.borderStrong,
            error = palette.err
        )
    }

    CompositionLocalProvider(LocalTuiPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

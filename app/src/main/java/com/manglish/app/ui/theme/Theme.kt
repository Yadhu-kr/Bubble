package com.manglish.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = TealAccent,
    onPrimary = TextPrimary,
    primaryContainer = TealContainer,
    onPrimaryContainer = TealPrimaryLight,
    background = DarkCanvasBackground,
    surface = DarkCardSurface,
    onSurface = TextPrimary,
    outline = DarkBorder,
    outlineVariant = DarkBorderOutline
)

@Composable
fun ManglishTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}

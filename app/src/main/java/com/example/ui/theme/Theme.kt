package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ObsidianColorScheme = darkColorScheme(
    primary = SafetyOrange,
    onPrimary = Color.White,
    primaryContainer = SafetyOrangeDark,
    onPrimaryContainer = Color.White,
    secondary = EmeraldSuccess,
    onSecondary = Color.Black,
    secondaryContainer = ObsidianSurface,
    onSecondaryContainer = TextPrimary,
    tertiary = AmberWarning,
    background = ObsidianDarkest,
    onBackground = TextPrimary,
    surface = ObsidianCard,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurface,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianElevated,
    outlineVariant = ObsidianSurface,
    error = RoseDanger,
    onError = Color.White
)

@Composable
fun LoyalisTheme(
    darkTheme: Boolean = true, // Force standard Obsidian dark mode
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ObsidianColorScheme,
        typography = Typography,
        content = content
    )
}

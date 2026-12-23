package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VibeVizDarkColorScheme = darkColorScheme(
    primary = Indigo400,
    onPrimary = Slate950,
    primaryContainer = Indigo950,
    onPrimaryContainer = Indigo300,
    secondary = Cyan400,
    onSecondary = Slate950,
    secondaryContainer = Cyan950,
    onSecondaryContainer = Cyan400,
    tertiary = Emerald400,
    onTertiary = Slate950,
    tertiaryContainer = Emerald950,
    onTertiaryContainer = Emerald400,
    error = Rose400,
    onError = Slate950,
    errorContainer = Rose950,
    onErrorContainer = Rose400,
    background = Slate950,
    onBackground = Slate50,
    surface = Slate900,
    onSurface = Slate50,
    surfaceVariant = Slate800,
    onSurfaceVariant = Slate300,
    outline = Slate600,
    outlineVariant = Slate700,
    surfaceContainerLowest = Slate950,
    surfaceContainerLow = Slate900,
    surfaceContainer = Slate850,
    surfaceContainerHigh = Slate800,
    surfaceContainerHighest = Slate700,
)

private val VibeVizShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun VibeVizTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = VibeVizDarkColorScheme,
        typography = VibeVizTypography,
        shapes = VibeVizShapes,
        content = content,
    )
}

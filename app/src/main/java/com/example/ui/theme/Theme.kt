package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val JarvisDarkColorScheme = darkColorScheme(
    primary = AmberListening,
    onPrimary = VoidBlack,
    primaryContainer = Color(0xFF3A2506),
    onPrimaryContainer = AmberListening,
    secondary = VioletThinking,
    onSecondary = VoidBlack,
    secondaryContainer = Color(0xFF231B3E),
    onSecondaryContainer = VioletThinking,
    tertiary = PinkSpeaking,
    onTertiary = VoidBlack,
    tertiaryContainer = Color(0xFF39122A),
    onTertiaryContainer = PinkSpeaking,
    background = VoidBlack,
    onBackground = TextPrimary,
    surface = DeepSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSurface,
    onSurfaceVariant = TextSecondary,
    outline = SurfaceStroke,
    outlineVariant = Color(0xFF1D172E),
    error = StatusError,
    onError = VoidBlack
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisDarkColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}

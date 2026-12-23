package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val QusaiDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = Color(0xFF002A33),
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = OnCyanContainerDark,
    secondary = AuroraAmber,
    onSecondary = Color(0xFF2B1800),
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = OnAmberContainerDark,
    tertiary = IrisViolet,
    onTertiary = Color(0xFF1F0A4A),
    tertiaryContainer = VioletContainerDark,
    onTertiaryContainer = OnVioletContainerDark,
    background = ObsidianCanvas,
    onBackground = TextPearl,
    surface = ObsidianSurface,
    onSurface = TextPearl,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSlate,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2A3350),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1C2338),
    error = ErrorCoral,
    onError = Color(0xFF3E000A),
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

private val QusaiLightColorScheme = lightColorScheme(
    primary = LightCyanPrimary,
    onPrimary = Color.White,
    primaryContainer = LightCyanContainer,
    onPrimaryContainer = OnLightCyanContainer,
    secondary = LightAmberSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightAmberContainer,
    onSecondaryContainer = OnLightAmberContainer,
    tertiary = LightVioletTertiary,
    onTertiary = Color.White,
    tertiaryContainer = LightVioletContainer,
    onTertiaryContainer = OnLightVioletContainer,
    background = PorcelainCanvas,
    onBackground = InkPrimary,
    surface = PorcelainSurface,
    onSurface = InkPrimary,
    surfaceVariant = PorcelainSurfaceElevated,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = PorcelainSurface,
    surfaceContainerLow = PorcelainCanvas,
    surfaceContainer = PorcelainSurfaceElevated,
    surfaceContainerHigh = PorcelainSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD6DEEE),
    outline = PorcelainBorder,
    outlineVariant = Color(0xFFE6ECF6),
    error = ErrorCrimson,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

val QusaiShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun QusaiAiTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) QusaiDarkColorScheme else QusaiLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = QusaiTypography,
        shapes = QusaiShapes,
        content = content
    )
}

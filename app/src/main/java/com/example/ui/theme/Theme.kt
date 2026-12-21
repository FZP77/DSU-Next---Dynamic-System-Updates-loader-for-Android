package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.data.model.ThemeMode

private val DsuDarkColorScheme = darkColorScheme(
    primary = GlacierCyan,
    onPrimary = ObsidianBg,
    primaryContainer = ObsidianSurfaceHigh,
    onPrimaryContainer = GlacierCyan,
    secondary = GlacierTeal,
    onSecondary = ObsidianBg,
    tertiary = GlacierIndigo,
    background = ObsidianBg,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianSurface,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = ObsidianTextSecondary,
    outline = ObsidianBorder,
    error = StatusFail,
    onError = ObsidianTextPrimary
)

private val DsuLightColorScheme = lightColorScheme(
    primary = GlacierCyanDeep,
    onPrimary = IceSurface,
    primaryContainer = IceSurfaceHigh,
    onPrimaryContainer = GlacierCyanDeep,
    secondary = GlacierTealDeep,
    onSecondary = IceSurface,
    tertiary = GlacierIndigo,
    background = IceBg,
    onBackground = IceTextPrimary,
    surface = IceSurface,
    onSurface = IceTextPrimary,
    surfaceVariant = IceSurfaceHigh,
    onSurfaceVariant = IceTextSecondary,
    outline = IceBorder,
    error = StatusFail,
    onError = IceSurface
)

val DsuShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun DsuNextTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colors = if (darkTheme) DsuDarkColorScheme else DsuLightColorScheme

    MaterialTheme(
        colorScheme = colors,
        typography = AppTypography,
        shapes = DsuShapes,
        content = content
    )
}

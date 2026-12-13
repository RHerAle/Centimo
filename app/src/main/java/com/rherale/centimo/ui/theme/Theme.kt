package com.rherale.centimo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = Color.White,
    primaryContainer = TerracottaContainer,
    onPrimaryContainer = TerracottaOnContainer,
    secondary = OliveGreen,
    onSecondary = Color.White,
    secondaryContainer = OliveGreenContainer,
    onSecondaryContainer = Color(0xFF0E3825),
    tertiary = SaffronAmber,
    tertiaryContainer = SaffronContainer,
    background = AlabasterCanvas,
    onBackground = InkPrimary,
    surface = WarmSurface,
    onSurface = InkPrimary,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = HairlineOutline,
    error = CrimsonError
)

private val DarkColors = darkColorScheme(
    primary = DarkTerracotta,
    onPrimary = Color(0xFF2B0A02),
    primaryContainer = Color(0xFF5E2212),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = DarkOlive,
    onSecondary = Color(0xFF072919),
    secondaryContainer = Color(0xFF194531),
    onSecondaryContainer = Color(0xFFC4F1D8),
    tertiary = SaffronAmber,
    tertiaryContainer = Color(0xFF473308),
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkInkSecondary,
    outline = DarkOutline,
    error = Color(0xFFF2B8B5)
)

@Composable
fun CentimoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}

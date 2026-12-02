package com.goodtunnel.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = CyberTealDark,
    onPrimary = Color(0xFF09090B),
    primaryContainer = CyberTealContainerDark,
    onPrimaryContainer = Color(0xFFFAFAFA),
    secondary = NetworkBlueDark,
    onSecondary = Color(0xFF09090B),
    secondaryContainer = NetworkBlueContainerDark,
    onSecondaryContainer = Color(0xFFE4E4E7),
    tertiary = ShieldAmberDark,
    onTertiary = Color(0xFF281900),
    tertiaryContainer = ShieldAmberContainerDark,
    onTertiaryContainer = Color(0xFFFDE68A),
    error = AlertRedDark,
    onError = Color(0xFF3B080A),
    errorContainer = AlertRedContainerDark,
    onErrorContainer = Color(0xFFFECACA),
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = Color(0xFF0D0D10),
    surfaceContainer = DarkSurfaceVariant,
    surfaceContainerHigh = DarkSurfaceHigh,
    outline = DarkOutline,
    outlineVariant = Color(0xFF202026)
)

private val LightColorScheme = lightColorScheme(
    primary = CyberTealLight,
    onPrimary = Color.White,
    primaryContainer = CyberTealContainerLight,
    onPrimaryContainer = Color(0xFF09090B),
    secondary = NetworkBlueLight,
    onSecondary = Color.White,
    secondaryContainer = NetworkBlueContainerLight,
    onSecondaryContainer = Color(0xFF18181B),
    tertiary = ShieldAmberLight,
    onTertiary = Color.White,
    tertiaryContainer = ShieldAmberContainerLight,
    onTertiaryContainer = Color(0xFF451A03),
    error = AlertRedLight,
    onError = Color.White,
    errorContainer = AlertRedContainerLight,
    onErrorContainer = Color(0xFF410002),
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = LightSurfaceHigh,
    outline = LightOutline,
    outlineVariant = Color(0xFFE4E4E7)
)

@Composable
fun GoodTunnelTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GoodTunnelTypography,
        content = content
    )
}

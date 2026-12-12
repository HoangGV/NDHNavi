package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = OledCyan,
    onPrimary = Color(0xFF00232B),
    primaryContainer = OledCyanContainer,
    onPrimaryContainer = Color(0xFF9BF0FF),
    secondary = SignalEmerald,
    onSecondary = Color(0xFF002914),
    secondaryContainer = SignalEmeraldContainer,
    onSecondaryContainer = Color(0xFF8CFFBC),
    tertiary = AlertAmber,
    onTertiary = Color(0xFF2B1C00),
    tertiaryContainer = AlertAmberContainer,
    onTertiaryContainer = Color(0xFFFFE09E),
    error = ErrorCrimson,
    onError = Color(0xFF3A0004),
    errorContainer = ErrorCrimsonContainer,
    onErrorContainer = Color(0xFFFFB4B4),
    background = CockpitBgDark,
    onBackground = TextPrimaryDark,
    surface = CockpitSurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = CockpitSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLow = CockpitSurfaceDark,
    surfaceContainer = CockpitSurfaceElevated,
    surfaceContainerHigh = CockpitSurfaceHighest,
    outline = OutlineDark,
    outlineVariant = Color(0xFF1A2639)
)

private val LightColorScheme = lightColorScheme(
    primary = DaylightPrimary,
    onPrimary = Color.White,
    primaryContainer = DaylightPrimaryContainer,
    onPrimaryContainer = Color(0xFF001F28),
    secondary = DaylightSecondary,
    onSecondary = Color.White,
    secondaryContainer = DaylightSecondaryContainer,
    onSecondaryContainer = Color(0xFF002110),
    tertiary = Color(0xFF9A5B00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDDB5),
    onTertiaryContainer = Color(0xFF311B00),
    background = DaylightBg,
    onBackground = DaylightTextPrimary,
    surface = DaylightSurface,
    onSurface = DaylightTextPrimary,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = DaylightTextSecondary,
    outline = DaylightOutline
)

val NaviHudShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NaviHudTheme(
    darkTheme: Boolean = true, // Default cockpit dark theme, optional system/light
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = NaviHudShapes,
        content = content
    )
}

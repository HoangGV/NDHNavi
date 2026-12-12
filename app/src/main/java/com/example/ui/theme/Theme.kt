package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val LightColorScheme = lightColorScheme(
    primary = RoyalCobalt,
    onPrimary = Color.White,
    primaryContainer = RoyalCobaltContainerLight,
    onPrimaryContainer = RoyalCobaltOnContainerLight,
    secondary = StatusEmeraldLight,
    onSecondary = Color.White,
    secondaryContainer = StatusEmeraldContainerLight,
    onSecondaryContainer = Color(0xFF063D25),
    tertiary = StatusAmberLight,
    onTertiary = Color.White,
    tertiaryContainer = StatusAmberContainerLight,
    onTertiaryContainer = Color(0xFF532803),
    error = StatusErrorLight,
    onError = Color.White,
    errorContainer = StatusErrorContainerLight,
    onErrorContainer = Color(0xFF7F1D1D),
    background = EditorialPaperLight,
    onBackground = EditorialInkLight,
    surface = EditorialSurfaceLight,
    onSurface = EditorialInkLight,
    surfaceVariant = EditorialSurfaceSubtleLight,
    onSurfaceVariant = EditorialMutedInkLight,
    surfaceContainerLow = EditorialSurfaceLight,
    surfaceContainer = EditorialSurfaceSubtleLight,
    surfaceContainerHigh = Color(0xFFE6EAF3),
    outline = EditorialHairlineStrongLight,
    outlineVariant = EditorialHairlineLight
)

private val DarkColorScheme = darkColorScheme(
    primary = RoyalCobaltDark,
    onPrimary = Color(0xFF0A1640),
    primaryContainer = RoyalCobaltContainerDark,
    onPrimaryContainer = RoyalCobaltOnContainerDark,
    secondary = StatusEmeraldDark,
    onSecondary = Color(0xFF032917),
    secondaryContainer = StatusEmeraldContainerDark,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = StatusAmberDark,
    onTertiary = Color(0xFF2E1E02),
    tertiaryContainer = StatusAmberContainerDark,
    onTertiaryContainer = Color(0xFFFDE68A),
    error = StatusErrorDark,
    onError = Color(0xFF3E0A0D),
    errorContainer = StatusErrorContainerDark,
    onErrorContainer = Color(0xFFFECACA),
    background = EditorialPaperDark,
    onBackground = EditorialInkDark,
    surface = EditorialSurfaceDark,
    onSurface = EditorialInkDark,
    surfaceVariant = EditorialSurfaceSubtleDark,
    onSurfaceVariant = EditorialMutedInkDark,
    surfaceContainerLow = EditorialSurfaceDark,
    surfaceContainer = EditorialSurfaceSubtleDark,
    surfaceContainerHigh = Color(0xFF252D42),
    outline = EditorialHairlineStrongDark,
    outlineVariant = EditorialHairlineDark
)

val NaviHudShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NaviHudTheme(
    darkTheme: Boolean = false, // Light-mode by default per user spec
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = NaviHudShapes,
        content = content
    )
}

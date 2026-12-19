package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val TileFinderDarkColors = darkColorScheme(
    primary = GoldPrimary,
    onPrimary = GoldOnPrimary,
    primaryContainer = GoldPrimaryContainer,
    onPrimaryContainer = GoldOnPrimaryContainer,
    secondary = EmeraldSecondary,
    onSecondary = EmeraldOnSecondary,
    secondaryContainer = EmeraldSecondaryContainer,
    onSecondaryContainer = EmeraldOnSecondaryContainer,
    tertiary = CoralTertiary,
    onTertiary = CoralOnTertiary,
    tertiaryContainer = CoralTertiaryContainer,
    onTertiaryContainer = CoralOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainerHigh,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFEF6C63),
    onError = Color(0xFF370604),
    errorContainer = Color(0xFF4F1613),
    onErrorContainer = Color(0xFFFFB8B2)
)

private val TileFinderLightColors = lightColorScheme(
    primary = LightGoldPrimary,
    onPrimary = LightGoldOnPrimary,
    primaryContainer = LightGoldPrimaryContainer,
    onPrimaryContainer = LightGoldOnPrimaryContainer,
    secondary = LightEmeraldSecondary,
    onSecondary = LightEmeraldOnSecondary,
    secondaryContainer = LightEmeraldSecondaryContainer,
    onSecondaryContainer = LightEmeraldOnSecondaryContainer,
    tertiary = LightCoralTertiary,
    onTertiary = LightCoralOnTertiary,
    tertiaryContainer = LightCoralTertiaryContainer,
    onTertiaryContainer = LightCoralOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainerHigh,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = Color(0xFFBA2D26),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

val TileFinderShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

data class TileFinderExtendedColors(
    val isDark: Boolean,
    val validGreen: Color,
    val validGreenContainer: Color,
    val invalidRed: Color,
    val invalidRedContainer: Color,
    val goldAccent: Color
)

val LocalExtendedColors = staticCompositionLocalOf {
    TileFinderExtendedColors(
        isDark = true,
        validGreen = EmeraldSecondary,
        validGreenContainer = EmeraldSecondaryContainer,
        invalidRed = CoralTertiary,
        invalidRedContainer = CoralTertiaryContainer,
        goldAccent = GoldPrimary
    )
}

@Composable
fun TileFinderTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TileFinderDarkColors else TileFinderLightColors
    val extendedColors = if (darkTheme) {
        TileFinderExtendedColors(
            isDark = true,
            validGreen = EmeraldSecondary,
            validGreenContainer = EmeraldSecondaryContainer,
            invalidRed = CoralTertiary,
            invalidRedContainer = CoralTertiaryContainer,
            goldAccent = GoldPrimary
        )
    } else {
        TileFinderExtendedColors(
            isDark = false,
            validGreen = LightEmeraldSecondary,
            validGreenContainer = LightEmeraldSecondaryContainer,
            invalidRed = LightCoralTertiary,
            invalidRedContainer = LightCoralTertiaryContainer,
            goldAccent = LightGoldPrimary
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = TileFinderShapes,
            content = content
        )
    }
}

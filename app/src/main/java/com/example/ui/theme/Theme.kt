package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.AppAccentPalette
import com.example.data.AppThemeMode

private fun buildDarkPalette(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondary: Color = EmeraldSecondary,
    onSecondary: Color = EmeraldOnSecondary,
    secondaryContainer: Color = EmeraldSecondaryContainer,
    onSecondaryContainer: Color = EmeraldOnSecondaryContainer
): ColorScheme = darkColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = secondary,
    onSecondary = onSecondary,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = onSecondaryContainer,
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

private fun buildLightPalette(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondary: Color = LightEmeraldSecondary,
    onSecondary: Color = LightEmeraldOnSecondary,
    secondaryContainer: Color = LightEmeraldSecondaryContainer,
    onSecondaryContainer: Color = LightEmeraldOnSecondaryContainer
): ColorScheme = lightColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = secondary,
    onSecondary = onSecondary,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = onSecondaryContainer,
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

private fun staticColorScheme(darkTheme: Boolean, palette: AppAccentPalette): ColorScheme {
    return if (darkTheme) {
        when (palette) {
            AppAccentPalette.TOURNAMENT_GOLD -> buildDarkPalette(
                primary = GoldPrimary,
                onPrimary = GoldOnPrimary,
                primaryContainer = GoldPrimaryContainer,
                onPrimaryContainer = GoldOnPrimaryContainer
            )
            AppAccentPalette.EMERALD_FELT -> buildDarkPalette(
                primary = Color(0xFF4CD294),
                onPrimary = Color(0xFF002113),
                primaryContainer = Color(0xFF103F2B),
                onPrimaryContainer = Color(0xFF9DF2C6),
                secondary = GoldPrimary,
                onSecondary = GoldOnPrimary,
                secondaryContainer = GoldPrimaryContainer,
                onSecondaryContainer = GoldOnPrimaryContainer
            )
            AppAccentPalette.COBALT_BOARD -> buildDarkPalette(
                primary = Color(0xFF6AB0FF),
                onPrimary = Color(0xFF001C3B),
                primaryContainer = Color(0xFF14355B),
                onPrimaryContainer = Color(0xFFC5E0FF),
                secondary = GoldPrimary,
                onSecondary = GoldOnPrimary,
                secondaryContainer = GoldPrimaryContainer,
                onSecondaryContainer = GoldOnPrimaryContainer
            )
            AppAccentPalette.CRIMSON_CLAY -> buildDarkPalette(
                primary = Color(0xFFEF7E6E),
                onPrimary = Color(0xFF390B05),
                primaryContainer = Color(0xFF561D15),
                onPrimaryContainer = Color(0xFFFFC5BC),
                secondary = GoldPrimary,
                onSecondary = GoldOnPrimary,
                secondaryContainer = GoldPrimaryContainer,
                onSecondaryContainer = GoldOnPrimaryContainer
            )
            AppAccentPalette.ROYAL_PLUM -> buildDarkPalette(
                primary = Color(0xFFC59BF5),
                onPrimary = Color(0xFF28084B),
                primaryContainer = Color(0xFF3E1C66),
                onPrimaryContainer = Color(0xFFE9D8FF),
                secondary = GoldPrimary,
                onSecondary = GoldOnPrimary,
                secondaryContainer = GoldPrimaryContainer,
                onSecondaryContainer = GoldOnPrimaryContainer
            )
        }
    } else {
        when (palette) {
            AppAccentPalette.TOURNAMENT_GOLD -> buildLightPalette(
                primary = LightGoldPrimary,
                onPrimary = LightGoldOnPrimary,
                primaryContainer = LightGoldPrimaryContainer,
                onPrimaryContainer = LightGoldOnPrimaryContainer
            )
            AppAccentPalette.EMERALD_FELT -> buildLightPalette(
                primary = Color(0xFF176B45),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFC5F2DA),
                onPrimaryContainer = Color(0xFF002112),
                secondary = LightGoldPrimary,
                onSecondary = LightGoldOnPrimary,
                secondaryContainer = LightGoldPrimaryContainer,
                onSecondaryContainer = LightGoldOnPrimaryContainer
            )
            AppAccentPalette.COBALT_BOARD -> buildLightPalette(
                primary = Color(0xFF1D5FA7),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFD2E5FF),
                onPrimaryContainer = Color(0xFF001C3B),
                secondary = LightGoldPrimary,
                onSecondary = LightGoldOnPrimary,
                secondaryContainer = LightGoldPrimaryContainer,
                onSecondaryContainer = LightGoldOnPrimaryContainer
            )
            AppAccentPalette.CRIMSON_CLAY -> buildLightPalette(
                primary = Color(0xFFB33828),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFFFDAD4),
                onPrimaryContainer = Color(0xFF3D0802),
                secondary = LightGoldPrimary,
                onSecondary = LightGoldOnPrimary,
                secondaryContainer = LightGoldPrimaryContainer,
                onSecondaryContainer = LightGoldOnPrimaryContainer
            )
            AppAccentPalette.ROYAL_PLUM -> buildLightPalette(
                primary = Color(0xFF6B3AA8),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFECDCFF),
                onPrimaryContainer = Color(0xFF260058),
                secondary = LightGoldPrimary,
                onSecondary = LightGoldOnPrimary,
                secondaryContainer = LightGoldPrimaryContainer,
                onSecondaryContainer = LightGoldOnPrimaryContainer
            )
        }
    }
}

val TileFinderShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TileFinderTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    accentPalette: AppAccentPalette = AppAccentPalette.TOURNAMENT_GOLD,
    useDynamicColor: Boolean = false,
    useExpressiveMotion: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val context = LocalContext.current
    val colorScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        staticColorScheme(darkTheme = darkTheme, palette = accentPalette)
    }

    val extendedColors = if (darkTheme) {
        TileFinderExtendedColors(
            isDark = true,
            validGreen = EmeraldSecondary,
            validGreenContainer = EmeraldSecondaryContainer,
            invalidRed = CoralTertiary,
            invalidRedContainer = CoralTertiaryContainer,
            goldAccent = colorScheme.primary
        )
    } else {
        TileFinderExtendedColors(
            isDark = false,
            validGreen = LightEmeraldSecondary,
            validGreenContainer = LightEmeraldSecondaryContainer,
            invalidRed = LightCoralTertiary,
            invalidRedContainer = LightCoralTertiaryContainer,
            goldAccent = colorScheme.primary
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
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = if (useExpressiveMotion) MotionScheme.expressive() else MotionScheme.standard(),
            typography = AppTypography,
            shapes = TileFinderShapes,
            content = content
        )
    }
}

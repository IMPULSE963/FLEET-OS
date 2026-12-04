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
import com.example.data.settings.ThemePreference

private val LightColors = lightColorScheme(
    primary = FleetNavy,
    onPrimary = Color.White,
    primaryContainer = FleetNavyContainer,
    onPrimaryContainer = FleetOnNavyContainer,
    secondary = SafetyOrange,
    onSecondary = Color.White,
    secondaryContainer = SafetyOrangeContainer,
    onSecondaryContainer = OnSafetyOrangeContainer,
    tertiary = RouteEmerald,
    onTertiary = Color.White,
    tertiaryContainer = RouteEmeraldContainer,
    onTertiaryContainer = OnRouteEmeraldContainer,
    error = AlertRed,
    onError = Color.White,
    errorContainer = AlertRedContainer,
    background = WarmCanvasLight,
    onBackground = InkPrimaryLight,
    surface = CardSurfaceLight,
    onSurface = InkPrimaryLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = InkSecondaryLight,
    outline = OutlineLight
)

private val DarkColors = darkColorScheme(
    primary = FleetSkyDark,
    onPrimary = FleetOnNavyContainer,
    primaryContainer = FleetNavyDarkContainer,
    onPrimaryContainer = Color.White,
    secondary = SafetyOrangeLight,
    onSecondary = OnSafetyOrangeContainer,
    secondaryContainer = Color(0xFF5C2604),
    onSecondaryContainer = SafetyOrangeContainer,
    tertiary = RouteEmeraldLight,
    onTertiary = OnRouteEmeraldContainer,
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = RouteEmeraldContainer,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    background = DeepSlateDark,
    onBackground = InkPrimaryDark,
    surface = CardSurfaceDark,
    onSurface = InkPrimaryDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = InkSecondaryDark,
    outline = OutlineDark
)

private val FieldFleetShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun FieldFleetTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FieldFleetTypography,
        shapes = FieldFleetShapes,
        content = content
    )
}

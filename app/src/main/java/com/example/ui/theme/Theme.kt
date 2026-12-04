package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class ScoutStatusColors(
    val valid: Color,
    val validContainer: Color,
    val timeout: Color
)

val LocalScoutStatusColors = staticCompositionLocalOf {
    ScoutStatusColors(
        valid = SeafoamDarkStatusValid,
        validContainer = SeafoamDarkStatusValidContainer,
        timeout = SeafoamDarkStatusTimeout
    )
}

private val SeafoamDarkColorScheme = darkColorScheme(
    primary = SeafoamDarkPrimary,
    onPrimary = SeafoamDarkOnPrimary,
    primaryContainer = SeafoamDarkPrimaryContainer,
    onPrimaryContainer = SeafoamDarkOnPrimaryContainer,
    secondary = SeafoamDarkSecondary,
    onSecondary = SeafoamDarkOnSecondary,
    secondaryContainer = SeafoamDarkSecondaryContainer,
    onSecondaryContainer = SeafoamDarkOnSecondaryContainer,
    tertiary = SeafoamDarkTertiary,
    onTertiary = SeafoamDarkOnTertiary,
    tertiaryContainer = SeafoamDarkTertiaryContainer,
    onTertiaryContainer = SeafoamDarkOnTertiaryContainer,
    background = SeafoamDarkBackground,
    onBackground = SeafoamDarkOnBackground,
    surface = SeafoamDarkSurface,
    onSurface = SeafoamDarkOnSurface,
    surfaceVariant = SeafoamDarkSurfaceVariant,
    onSurfaceVariant = SeafoamDarkOnSurfaceVariant,
    surfaceContainerLow = SeafoamDarkSurfaceContainerLow,
    surfaceContainer = SeafoamDarkSurfaceContainer,
    surfaceContainerHigh = SeafoamDarkSurfaceVariant,
    surfaceContainerHighest = SeafoamDarkSurfaceContainerHighest,
    error = SeafoamDarkError,
    onError = SeafoamDarkOnError,
    errorContainer = SeafoamDarkErrorContainer,
    onErrorContainer = SeafoamDarkOnErrorContainer,
    outline = SeafoamDarkOutline,
    outlineVariant = SeafoamDarkOutlineVariant
)

private val SeafoamLightColorScheme = lightColorScheme(
    primary = SeafoamLightPrimary,
    onPrimary = SeafoamLightOnPrimary,
    primaryContainer = SeafoamLightPrimaryContainer,
    onPrimaryContainer = SeafoamLightOnPrimaryContainer,
    secondary = SeafoamLightSecondary,
    onSecondary = SeafoamLightOnSecondary,
    secondaryContainer = SeafoamLightSecondaryContainer,
    onSecondaryContainer = SeafoamLightOnSecondaryContainer,
    tertiary = SeafoamLightTertiary,
    onTertiary = SeafoamLightOnTertiary,
    tertiaryContainer = SeafoamLightTertiaryContainer,
    onTertiaryContainer = SeafoamLightOnTertiaryContainer,
    background = SeafoamLightBackground,
    onBackground = SeafoamLightOnBackground,
    surface = SeafoamLightSurface,
    onSurface = SeafoamLightOnSurface,
    surfaceVariant = SeafoamLightSurfaceVariant,
    onSurfaceVariant = SeafoamLightOnSurfaceVariant,
    surfaceContainerLow = SeafoamLightSurfaceContainerLow,
    surfaceContainer = SeafoamLightSurfaceContainer,
    surfaceContainerHigh = SeafoamLightSurfaceVariant,
    surfaceContainerHighest = SeafoamLightSurfaceContainerHighest,
    error = SeafoamLightError,
    onError = SeafoamLightOnError,
    errorContainer = SeafoamLightErrorContainer,
    onErrorContainer = SeafoamLightOnErrorContainer,
    outline = SeafoamLightOutline,
    outlineVariant = SeafoamLightOutlineVariant
)

val ScoutShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ProxyScannerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) SeafoamDarkColorScheme else SeafoamLightColorScheme
    val statusColors = if (darkTheme) {
        ScoutStatusColors(
            valid = SeafoamDarkStatusValid,
            validContainer = SeafoamDarkStatusValidContainer,
            timeout = SeafoamDarkStatusTimeout
        )
    } else {
        ScoutStatusColors(
            valid = SeafoamLightStatusValid,
            validContainer = SeafoamLightStatusValidContainer,
            timeout = SeafoamLightStatusTimeout
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalScoutStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ScoutTypography,
            shapes = ScoutShapes,
            content = content
        )
    }
}

object ScoutTheme {
    val statusColors: ScoutStatusColors
        @Composable
        get() = LocalScoutStatusColors.current
}

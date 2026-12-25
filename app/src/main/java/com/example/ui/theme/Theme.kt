package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val LightColorScheme = lightColorScheme(
    primary = SaffronPrimary,
    onPrimary = SaffronOnPrimary,
    primaryContainer = SaffronPrimaryContainer,
    onPrimaryContainer = SaffronOnPrimaryContainer,
    secondary = DeepEspressoSecondary,
    onSecondary = EspressoOnSecondary,
    secondaryContainer = SandSecondaryContainer,
    onSecondaryContainer = EspressoOnSecondaryContainer,
    tertiary = CorianderTertiary,
    onTertiary = CorianderOnTertiary,
    tertiaryContainer = MintTertiaryContainer,
    onTertiaryContainer = CorianderOnTertiaryContainer,
    background = WarmCreamBackground,
    onBackground = WarmEspressoInk,
    surface = WarmCardSurface,
    onSurface = WarmEspressoInk,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = WarmMutedInk,
    surfaceContainerLowest = WarmCardSurface,
    surfaceContainerLow = WarmCreamBackground,
    surfaceContainer = WarmSurfaceVariant,
    surfaceContainerHigh = SandSecondaryContainer,
    outline = WarmOutline,
    outlineVariant = WarmOutlineVariant,
    error = ErrorRed,
    errorContainer = ErrorContainerLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = SaffronDarkPrimary,
    onPrimary = SaffronDarkOnPrimary,
    primaryContainer = SaffronDarkContainer,
    onPrimaryContainer = SaffronDarkOnContainer,
    secondary = SandSecondaryContainer,
    onSecondary = EspressoOnSecondaryContainer,
    secondaryContainer = CharcoalSurfaceHigh,
    onSecondaryContainer = CreamInkDark,
    tertiary = CorianderDarkTertiary,
    onTertiary = CorianderDarkOnTertiary,
    tertiaryContainer = CorianderDarkContainer,
    onTertiaryContainer = CorianderDarkOnContainer,
    background = CharcoalBackground,
    onBackground = CreamInkDark,
    surface = CharcoalSurface,
    onSurface = CreamInkDark,
    surfaceVariant = CharcoalSurfaceHigh,
    onSurfaceVariant = MutedSandDark,
    surfaceContainerLowest = CharcoalBackground,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = CharcoalSurfaceHigh,
    surfaceContainerHigh = CharcoalOutline,
    outline = CharcoalOutline,
    outlineVariant = CharcoalOutlineVariant,
    error = ErrorDark,
    errorContainer = ErrorContainerDark,
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MojDeliveryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}

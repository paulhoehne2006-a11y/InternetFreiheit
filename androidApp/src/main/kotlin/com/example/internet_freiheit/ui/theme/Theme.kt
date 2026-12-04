package com.example.internet_freiheit.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Teal700,
    onPrimary = Color.White,
    primaryContainer = Teal100,
    onPrimaryContainer = Teal900,
    inversePrimary = Teal300,
    secondary = Indigo700,
    onSecondary = Color.White,
    secondaryContainer = Indigo100,
    onSecondaryContainer = Indigo900,
    tertiary = Amber700,
    onTertiary = Color.White,
    tertiaryContainer = Amber100,
    onTertiaryContainer = Amber950,
    error = Coral800,
    onError = Color.White,
    errorContainer = Coral100,
    onErrorContainer = Coral950,
    background = Slate50,
    onBackground = Navy900,
    surface = Slate50,
    onSurface = Navy900,
    surfaceVariant = Slate100,
    onSurfaceVariant = Slate600,
    surfaceTint = Teal700,
    inverseSurface = Navy800,
    inverseOnSurface = Slate100,
    outline = Slate500,
    outlineVariant = Slate200,
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Slate200,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FBFD),
    surfaceContainer = Color(0xFFEFF3F8),
    surfaceContainerHigh = Slate100,
    surfaceContainerHighest = Color(0xFFDFE6EF),
)

private val DarkColors = darkColorScheme(
    primary = Teal300,
    onPrimary = Teal900,
    primaryContainer = Teal800,
    onPrimaryContainer = Teal100,
    inversePrimary = Teal700,
    secondary = Indigo300,
    onSecondary = Indigo900,
    secondaryContainer = Indigo700,
    onSecondaryContainer = Indigo100,
    tertiary = Amber300,
    onTertiary = Amber950,
    tertiaryContainer = Amber800,
    onTertiaryContainer = Amber100,
    error = Coral300,
    onError = Coral950,
    errorContainer = Coral800,
    onErrorContainer = Coral100,
    background = Navy900,
    onBackground = Slate100,
    surface = Navy900,
    onSurface = Slate100,
    surfaceVariant = Navy700,
    onSurfaceVariant = Slate300,
    surfaceTint = Teal300,
    inverseSurface = Slate100,
    inverseOnSurface = Navy900,
    outline = Slate400,
    outlineVariant = Slate600,
    scrim = Color.Black,
    surfaceBright = Navy700,
    surfaceDim = Navy950,
    surfaceContainerLowest = Navy950,
    surfaceContainerLow = Navy850,
    surfaceContainer = Navy800,
    surfaceContainerHigh = Navy750,
    surfaceContainerHighest = Navy700,
)

/** Semantic status colors used for badges: allowed (emerald), limited (amber), blocked (coral). */
@Immutable
data class StatusColors(
    val allowed: Color,
    val onAllowed: Color,
    val allowedContainer: Color,
    val onAllowedContainer: Color,
    val limited: Color,
    val limitedContainer: Color,
    val onLimitedContainer: Color,
    val blocked: Color,
    val onBlocked: Color,
    val blockedContainer: Color,
    val onBlockedContainer: Color,
)

private val LightStatusColors = StatusColors(
    // Darkened so text/icons on white and Slate50 reach >= 4.5:1 contrast (WCAG 1.4.3).
    allowed = Emerald700,
    onAllowed = Color.White,
    allowedContainer = Emerald100,
    onAllowedContainer = Emerald800,
    limited = Amber700,
    limitedContainer = Amber100,
    onLimitedContainer = Amber800,
    blocked = Coral700,
    onBlocked = Color.White,
    blockedContainer = Coral100,
    onBlockedContainer = Coral800,
)

private val DarkStatusColors = StatusColors(
    allowed = Emerald400,
    onAllowed = Emerald950,
    allowedContainer = Emerald800,
    onAllowedContainer = Emerald100,
    limited = Amber300,
    limitedContainer = Amber800,
    onLimitedContainer = Amber100,
    blocked = Coral300,
    onBlocked = Coral950,
    blockedContainer = Coral800,
    onBlockedContainer = Coral100,
)

private val LocalStatusColors = staticCompositionLocalOf { LightStatusColors }

val InternetFreiheitShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

object InternetFreiheitThemeExtras {
    val statusColors: StatusColors
        @Composable
        @ReadOnlyComposable
        get() = LocalStatusColors.current
}

@Composable
fun InternetFreiheitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatusColors else LightStatusColors,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = InternetFreiheitTypography,
            shapes = InternetFreiheitShapes,
            content = content,
        )
    }
}

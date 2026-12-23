package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorHighlightDark = androidx.compose.ui.graphics.Color(0xFF353747)
private val ColorSubtleBorderDark = androidx.compose.ui.graphics.Color(0xFF2D2F3D)
private val ColorErrorContainerDark = androidx.compose.ui.graphics.Color(0xFF3A2328)

private val RoohuDarkColorScheme = darkColorScheme(
    primary = Violet,
    onPrimary = TextPrimary,
    primaryContainer = VioletContainer,
    onPrimaryContainer = VioletSoft,
    secondary = Blue,
    onSecondary = GraphiteDeep,
    secondaryContainer = BlueContainer,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusSuccess,
    onTertiary = GraphiteDeep,
    background = Graphite,
    onBackground = TextPrimary,
    surface = Panel,
    onSurface = TextPrimary,
    surfaceVariant = PanelElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = GraphiteDeep,
    surfaceContainerLow = Graphite,
    surfaceContainer = Panel,
    surfaceContainerHigh = PanelElevated,
    surfaceContainerHighest = ColorHighlightDark,
    outline = PanelBorder,
    outlineVariant = ColorSubtleBorderDark,
    error = StatusError,
    onError = GraphiteDeep,
    errorContainer = ColorErrorContainerDark,
    onErrorContainer = StatusError,
)

private val RoohuLightColorScheme = lightColorScheme(
    primary = LightViolet,
    onPrimary = LightSurface,
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFE7E4FA),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF2C2368),
    secondary = LightBlue,
    onSecondary = LightSurface,
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFDDE7F8),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF1C3561),
    tertiary = androidx.compose.ui.graphics.Color(0xFF2E8A5E),
    onTertiary = LightSurface,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = androidx.compose.ui.graphics.Color(0xFFE3E6F0),
    error = androidx.compose.ui.graphics.Color(0xFFC2414B),
    onError = LightSurface,
    errorContainer = androidx.compose.ui.graphics.Color(0xFFFDECEF),
    onErrorContainer = androidx.compose.ui.graphics.Color(0xFF7B1F27),
)

val RoohuShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun RoohuTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) RoohuDarkColorScheme else RoohuLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = RoohuTypography,
        shapes = RoohuShapes,
        content = content
    )
}

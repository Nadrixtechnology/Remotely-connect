package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorBorderHighlight = androidx.compose.ui.graphics.Color(0xFF2B3444)

private val AppDarkColorScheme = darkColorScheme(
    primary = CyanSignal,
    onPrimary = ObsidianBg,
    primaryContainer = CyanSignalContainer,
    onPrimaryContainer = CyanSignal,
    secondary = CalcOperatorAmber,
    onSecondary = ObsidianBg,
    secondaryContainer = CalcOperatorAmberDim,
    onSecondaryContainer = CalcOperatorAmber,
    tertiary = EmeraldLive,
    onTertiary = ObsidianBg,
    tertiaryContainer = EmeraldLiveContainer,
    onTertiaryContainer = EmeraldLive,
    background = ObsidianBg,
    onBackground = InkPrimary,
    surface = SurfaceLow,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceMid,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = TerminalBg,
    surfaceContainerLow = SurfaceLow,
    surfaceContainer = SurfaceMid,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = ColorBorderHighlight,
    outline = HairlineBorder,
    outlineVariant = SubtleDivider,
    error = CoralAlert,
    onError = InkPrimary,
    errorContainer = CoralAlertContainer,
    onErrorContainer = CoralAlert
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AppDarkColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}

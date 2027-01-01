package com.shadowflow.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ShadowFlowColorScheme = darkColorScheme(
    primary = IndigoPulse,
    onPrimary = TextPrimary,
    secondary = CyanGlow,
    onSecondary = ObsidianBg,
    tertiary = EmeraldReady,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = TextSecondary,
    outline = SubtleBorder,
    error = CoralError,
    onError = TextPrimary
)

@Composable
fun ShadowFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ShadowFlowColorScheme,
        content = content
    )
}

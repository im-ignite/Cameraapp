package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val FrameLensColorScheme = darkColorScheme(
    primary = SoftCyan,
    onPrimary = AmoledBlack,
    primaryContainer = DeepCyan,
    onPrimaryContainer = CrispWhite,
    secondary = LevelEmerald,
    onSecondary = AmoledBlack,
    tertiary = AmberNotice,
    background = AmoledBlack,
    onBackground = CrispWhite,
    surface = ObsidianSurface,
    onSurface = CrispWhite,
    surfaceVariant = TranslucentPill,
    onSurfaceVariant = MutedWhite,
    outline = TranslucentPillBorder,
    error = CoralError,
    onError = AmoledBlack,
)

@Composable
fun FrameLensTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FrameLensColorScheme,
        typography = FrameLensTypography,
        content = content
    )
}

package com.bluedesign.tvremote.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object RemoteColors {
    val Background = Color(0xFF0F1115)
    val Surface = Color(0xFF1A1D24)
    val Key = Color(0xFF252A33)
    val KeyPressed = Color(0xFF3A414E)
    val Accent = Color(0xFF3D8BFF)
    val Power = Color(0xFFE5484D)
    val OnKey = Color(0xFFE8EAED)
    val Muted = Color(0xFF9AA0A6)
    val Ok = Color(0xFF34C759)
}

private val scheme = darkColorScheme(
    primary = RemoteColors.Accent,
    onPrimary = Color.White,
    secondary = RemoteColors.Accent,
    background = RemoteColors.Background,
    onBackground = RemoteColors.OnKey,
    surface = RemoteColors.Surface,
    onSurface = RemoteColors.OnKey,
    surfaceVariant = RemoteColors.Key,
    onSurfaceVariant = RemoteColors.Muted,
    surfaceContainer = RemoteColors.Surface,
    surfaceContainerHigh = RemoteColors.Key,
    surfaceContainerLow = RemoteColors.Surface,
    error = RemoteColors.Power,
)

@Composable
fun RemoteTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}

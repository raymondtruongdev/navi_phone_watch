package dev.gpsmock.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val colors = lightColorScheme(
    primary = Color(0xFF17727A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EFF0),
    onPrimaryContainer = Color(0xFF00363B),
    secondaryContainer = Color(0xFFD5EFF0),
    onSecondaryContainer = Color(0xFF00363B),
    background = Color.White,
    surface = Color.White,
    onSurface = Color(0xFF1C2024),
    onSurfaceVariant = Color(0xFF5F6670),
    surfaceVariant = Color(0xFFEEF1F3),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF6F8F9),
    surfaceContainerHigh = Color(0xFFF2F5F6),
    surfaceContainerHighest = Color(0xFFEEF1F3),
    outline = Color(0xFFB8C0C7),
    outlineVariant = Color(0xFFD9DEE3),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)

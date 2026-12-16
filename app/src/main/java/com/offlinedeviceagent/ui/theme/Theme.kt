package com.offlinedeviceagent.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

private val LightScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF0B2A6F),
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEAEFFA),
    onSurfaceVariant = Color(0xFF52607A),
    outline = Color(0xFFD3DBEB),
    error = Color(0xFFD92D20),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF7FA6FF),
    onPrimary = Color(0xFF08142E),
    primaryContainer = Color(0xFF1E3A7A),
    onPrimaryContainer = Color(0xFFDCE7FF),
    background = Color(0xFF0A1020),
    onBackground = Color(0xFFE8EDF8),
    surface = Color(0xFF121A2C),
    onSurface = Color(0xFFE8EDF8),
    surfaceVariant = Color(0xFF1A2440),
    onSurfaceVariant = Color(0xFF98A6C4),
    outline = Color(0xFF27324D),
    error = Color(0xFFFF7A70),
)

@Composable
fun AgentTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAgentColors provides if (darkTheme) DarkAgentColors else LightAgentColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = AgentTypography,
            content = content,
        )
    }
}

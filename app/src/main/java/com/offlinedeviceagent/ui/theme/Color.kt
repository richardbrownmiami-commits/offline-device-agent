package com.offlinedeviceagent.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class AgentColors(
    val textPrimary: Color,
    val textSecondary: Color,
    val outlineStrong: Color,
    val success: Color,
    val warning: Color,
)

val LightAgentColors = AgentColors(
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF52607A),
    outlineStrong = Color(0xFFB5C2DC),
    success = Color(0xFF12805C),
    warning = Color(0xFFB54708),
)

val DarkAgentColors = AgentColors(
    textPrimary = Color(0xFFE8EDF8),
    textSecondary = Color(0xFF98A6C4),
    outlineStrong = Color(0xFF3A4A70),
    success = Color(0xFF4ED6A1),
    warning = Color(0xFFF2B24C),
)

val LocalAgentColors = staticCompositionLocalOf { LightAgentColors }

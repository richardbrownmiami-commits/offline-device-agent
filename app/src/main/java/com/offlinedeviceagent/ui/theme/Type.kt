package com.offlinedeviceagent.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontWeight.Companion.Medium
import androidx.compose.ui.text.font.FontWeight.Companion.Normal
import androidx.compose.ui.text.font.FontWeight.Companion.SemiBold
import androidx.compose.ui.unit.sp

private fun textStyle(size: Int, line: Int, weight: FontWeight, letterSpacing: Float = 0f) =
    TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = weight,
        letterSpacing = letterSpacing.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

val AgentTypography = Typography(
    bodyLarge = textStyle(16, 23, Normal),
    bodyMedium = textStyle(16, 23, Normal),
    bodySmall = textStyle(14, 20, Normal),
    labelSmall = textStyle(12, 16, Medium, 0.4f),
    titleMedium = textStyle(18, 24, SemiBold),
    titleLarge = textStyle(22, 28, SemiBold),
)

val BodyLabelTypography = textStyle(12, 16, Medium, 0f)
val TabularTypography = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontWeight = Medium,
    fontFeatureSettings = "tnum",
)

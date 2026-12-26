package com.liquidears.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Apple iOS 26 inspired White Unified Liquid Glass (白色一体化液态玻璃) palette.
 */
object LiquidPalette {
    val PorcelainBase = Color(0xFFF3F6FB)
    val PorcelainSoft = Color(0xFFEAEEF6)
    val GlassWhiteCore = Color(0xCCFFFFFF)
    val GlassWhiteElevated = Color(0xE8FFFFFF)
    val GlassWhiteSubtle = Color(0x99FFFFFF)
    val GlassBorderBright = Color(0xF2FFFFFF)
    val GlassBorderEdge = Color(0x22101A2E)
    val GlassRecess = Color(0x10131D30)

    val VivoCobalt = Color(0xFF007AFF)      // Crisp Apple System Blue
    val VivoCyan = Color(0xFF0EA5E9)
    val VivoIndigo = Color(0xFF5856D6)

    val SonyCopper = Color(0xFFA66E43)      // Refined Satin Bronze
    val SonyAmber = Color(0xFFD98A3C)
    val SonySlate = Color(0xFF475569)

    val AncGlacier = Color(0xFF007AFF)
    val TransparencyWarm = Color(0xFFE08222)
    val NeutralSilver = Color(0xFF64748B)
    val BatteryGreen = Color(0xFF22C55E)
    val BatteryAmber = Color(0xFFF59E0B)
    val BatteryRed = Color(0xFFEF4444)

    val TextPrimary = Color(0xFF111622)
    val TextSecondary = Color(0xFF556075)
    val TextMuted = Color(0xFF8B95A9)
}

private val LiquidLightScheme = lightColorScheme(
    primary = LiquidPalette.VivoCobalt,
    secondary = LiquidPalette.VivoCyan,
    tertiary = LiquidPalette.SonyCopper,
    background = LiquidPalette.PorcelainBase,
    surface = Color.White,
    onPrimary = Color.White,
    onBackground = LiquidPalette.TextPrimary,
    onSurface = LiquidPalette.TextPrimary
)

private val LiquidTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        letterSpacing = (-0.5).sp,
        color = LiquidPalette.TextPrimary
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = (-0.3).sp,
        color = LiquidPalette.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        color = LiquidPalette.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = LiquidPalette.TextSecondary
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.2.sp,
        color = LiquidPalette.TextSecondary
    )
)

@Composable
fun LiquidEarsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LiquidLightScheme,
        typography = LiquidTypography,
        content = content
    )
}

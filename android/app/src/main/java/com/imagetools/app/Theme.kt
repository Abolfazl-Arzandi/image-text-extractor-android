package com.imagetools.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Herculus — Modern Bubbly Dark Glass Palette.
// Soft obsidian-indigo surfaces with glossy translucent rims, plush rounded
// geometry, and luminous mint-to-aqua signature accents.
object Palette {
    // Deep velvety obsidian-midnight canvas
    val Background = Color(0xFF080B11)
    val BackgroundGlowTop = Color(0xFF0F2928)
    val BackgroundGlowBottom = Color(0xFF171636)

    // Layered soft glass cards and recessed inputs
    val Surface = Color(0xFF121722)
    val SurfaceTop = Color(0xFF181F2E)
    val SurfaceRaised = Color(0xFF1B2334)
    val SurfaceInput = Color(0xFF0D1119)
    val DockBackground = Color(0xF0111622)

    // Translucent glossy borders
    val Border = Color(0xFF242E42)
    val BorderGlossTop = Color(0x28FFFFFF)
    val BorderGlossBottom = Color(0x0AFFFFFF)
    val BorderSoft = Color(0x18FFFFFF)

    // Crisp typography inks
    val TextPrimary = Color(0xFFF6F8FC)
    val TextSecondary = Color(0xFFA7B2C6)
    val TextMuted = Color(0xFF6E7A91)

    // Signature Herculus mint-emerald to electric aqua accents
    val Accent = Color(0xFF2EE6A8)
    val AccentBright = Color(0xFF6BF5C8)
    val AccentCyan = Color(0xFF22D3EE)
    val AccentBlue = Color(0xFF38BDF8)
    val AccentDeep = Color(0xFF0D9488)
    val AccentViolet = Color(0xFF7C6AF6)
    val AccentText = Color(0xFF032018)
    val AccentSoft = Color(0x1F2EE6A8)

    // Semantic status hues
    val Success = Color(0xFF34D399)
    val SuccessSoft = Color(0x1F34D399)
    val Warning = Color(0xFFFBBF24)
    val WarningSoft = Color(0x1FFBBF24)
    val Danger = Color(0xFFFF6B7B)
    val DangerSoft = Color(0x22FF6B7B)
    val Info = Color(0xFF38BDF8)
    val InfoSoft = Color(0x1F38BDF8)
}

private val HerculusColorScheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.AccentText,
    primaryContainer = Palette.SurfaceRaised,
    onPrimaryContainer = Palette.TextPrimary,
    secondary = Palette.AccentBlue,
    onSecondary = Color(0xFF041A24),
    tertiary = Palette.AccentViolet,
    background = Palette.Background,
    onBackground = Palette.TextPrimary,
    surface = Palette.Surface,
    onSurface = Palette.TextPrimary,
    surfaceVariant = Palette.SurfaceRaised,
    onSurfaceVariant = Palette.TextSecondary,
    outline = Palette.Border,
    outlineVariant = Palette.BorderSoft,
    error = Palette.Danger,
    onError = Color(0xFF2B050A),
)

private val HerculusTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp,
        color = Palette.TextPrimary,
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        color = Palette.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
        color = Palette.TextPrimary,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = Palette.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        color = Palette.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = Palette.TextSecondary,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
    ),
)

private val HerculusShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun ImageToolsTheme(content: @Composable () -> Unit) {
    // Always uses the signature dark glass bubble theme for a cohesive Herculus look.
    MaterialTheme(
        colorScheme = HerculusColorScheme,
        typography = HerculusTypography,
        shapes = HerculusShapes,
        content = content,
    )
}

package com.imagetools.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Black & white theme. Green is reserved for the one primary action per
// screen; borders are soft greys so cards do not look harsh or cluttered.
object Palette {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF101010)
    val SurfaceRaised = Color(0xFF1A1A1A)
    val Border = Color(0xFF262626)
    val TextPrimary = Color(0xFFF5F5F5)
    val TextSecondary = Color(0xFFA3A3A3)
    val TextMuted = Color(0xFF737373)
    val Accent = Color(0xFF2EE6A8)      // primary CTA only
    val AccentText = Color(0xFF04241A)
    val Danger = Color(0xFFFF7A7A)
}

private val BwScheme = darkColorScheme(
    primary = Color(0xFFF5F5F5),
    onPrimary = Color.Black,
    secondary = Palette.Accent,
    background = Palette.Background,
    onBackground = Palette.TextPrimary,
    surface = Palette.Surface,
    onSurface = Palette.TextPrimary,
    surfaceVariant = Palette.SurfaceRaised,
    onSurfaceVariant = Palette.TextSecondary,
    outline = Palette.Border,
    error = Palette.Danger,
)

private val BwTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.TextPrimary),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary),
    bodyLarge = TextStyle(fontSize = 16.sp, color = Palette.TextPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, color = Palette.TextPrimary),
    bodySmall = TextStyle(fontSize = 13.sp, color = Palette.TextSecondary),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun ImageToolsTheme(content: @Composable () -> Unit) {
    // The app is intentionally always dark (black & white), regardless of the
    // system setting, for a consistent look.
    isSystemInDarkTheme()
    MaterialTheme(colorScheme = BwScheme, typography = BwTypography, content = content)
}

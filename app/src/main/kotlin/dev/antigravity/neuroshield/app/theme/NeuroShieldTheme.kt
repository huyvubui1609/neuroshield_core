package dev.antigravity.neuroshield.app.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// High-Integrity Cyber / FinTech Telemetry Tokens (Dark Mode First)
val BackgroundCarbon = Color(0xFF0D1117)
val SurfaceDark = Color(0xFF161B22)
val SurfaceElevated = Color(0xFF21262D)
val OutlineBorder = Color(0xFF30363D)
val OutlineMuted = Color(0xFF21262D)

val TextPrimary = Color(0xFFF0F6FC)
val TextSecondary = Color(0xFF8B949E)
val TextMuted = Color(0xFF6E7681)

// Silicon Accelerator Accents
val AccentNpu = Color(0xFF388BFD)   // Electric Cyan
val AccentGpu = Color(0xFFD29922)   // Amber Gold
val AccentCpu = Color(0xFF8B949E)   // Slate Gray

// Integrity Status Indicators
val StatusClean = Color(0xFF2EA043)    // Emerald Green
val StatusTampered = Color(0xFFDA3633) // Crimson Alert
val StatusWarning = Color(0xFFE3B341)  // Amber Warning

val NeuroShieldColorScheme = darkColorScheme(
    background = BackgroundCarbon,
    surface = SurfaceDark,
    surfaceVariant = SurfaceElevated,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
    outline = OutlineBorder,
    primary = AccentNpu,
    onPrimary = BackgroundCarbon,
    secondary = AccentGpu,
    onSecondary = BackgroundCarbon,
    error = StatusTampered,
    onError = TextPrimary
)

val NeuroShieldTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = TextPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = TextSecondary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = TextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = TextMuted
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = TextPrimary
    )
)

@Composable
fun NeuroShieldTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NeuroShieldColorScheme,
        typography = NeuroShieldTypography,
        content = content
    )
}

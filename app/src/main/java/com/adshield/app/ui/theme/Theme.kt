package com.adshield.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.adshield.app.settings.ThemeMode

/**
 * NERA Liquid Glass palette.
 * Pearl-lavender light mode and deep-midnight dark mode, both built on drifting colour blobs
 * seen through translucent glass surfaces with bright specular rims.
 */
data class GlassPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val blobA: Color,
    val blobB: Color,
    val blobC: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val rimHigh: Color,
    val rimLow: Color,
    val cardFill: Color,
    val cardBorder: Color,
    val divider: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentGlow: Color,
    val activeGreen: Color,
    val warning: Color,
    val destructive: Color,
    val subtleText: Color,
    val navBarFill: Color,
    val pillFill: Color,
    /** Frost laid over the refracted water inside a glass pane (alpha = strength). */
    val frost: Color
)

private val LightGlassPalette = GlassPalette(
    isDark = false,
    bgTop = Color(0xFFEAF4FF),
    bgMid = Color(0xFFEBEBFC),
    bgBottom = Color(0xFFF8E9FA),
    blobA = Color(0xFFFF7FBB),
    blobB = Color(0xFF8F9BFF),
    blobC = Color(0xFF52D6EE),
    glassTop = Color.White.copy(alpha = 0.74f),
    glassBottom = Color.White.copy(alpha = 0.30f),
    rimHigh = Color.White.copy(alpha = 0.98f),
    rimLow = Color.White.copy(alpha = 0.40f),
    cardFill = Color.White.copy(alpha = 0.50f),
    cardBorder = Color.White.copy(alpha = 0.85f),
    divider = Color(0xFF6A5A9E).copy(alpha = 0.14f),
    accent = Color(0xFFC9245F),
    accentSoft = Color(0xFFE0568F),
    accentGlow = Color(0xFFFF6FAE),
    activeGreen = Color(0xFF0E8F62),
    warning = Color(0xFFC7821F),
    destructive = Color(0xFFC13554),
    subtleText = Color(0xFF55536F),
    navBarFill = Color.White.copy(alpha = 0.55f),
    pillFill = Color.White.copy(alpha = 0.55f),
    frost = Color.White.copy(alpha = 0.34f)
)

private val DarkGlassPalette = GlassPalette(
    isDark = true,
    bgTop = Color(0xFF080A1C),
    bgMid = Color(0xFF0F0B24),
    bgBottom = Color(0xFF190A26),
    blobA = Color(0xFFFF3D8F),
    blobB = Color(0xFF6C4DFF),
    blobC = Color(0xFF18C8E8),
    glassTop = Color.White.copy(alpha = 0.15f),
    glassBottom = Color.White.copy(alpha = 0.04f),
    rimHigh = Color.White.copy(alpha = 0.42f),
    rimLow = Color.White.copy(alpha = 0.06f),
    cardFill = Color.White.copy(alpha = 0.07f),
    cardBorder = Color.White.copy(alpha = 0.20f),
    divider = Color.White.copy(alpha = 0.09f),
    accent = Color(0xFFFF7AB8),
    accentSoft = Color(0xFFF06AAA),
    accentGlow = Color(0xFFFF4D9D),
    activeGreen = Color(0xFF4BE0A0),
    warning = Color(0xFFFFC266),
    destructive = Color(0xFFFF7A8E),
    subtleText = Color(0xFFB4B0D6),
    navBarFill = Color.White.copy(alpha = 0.10f),
    pillFill = Color.White.copy(alpha = 0.10f),
    frost = Color(0xFF0C0E24).copy(alpha = 0.26f)
)

val LocalGlassPalette = staticCompositionLocalOf { LightGlassPalette }

val ShieldGreen = Color(0xFF14A06F)
val ShieldGreenDark = Color(0xFF4BE0A0)
val ShieldCyan = Color(0xFF9A1B45)
val ShieldAmber = Color(0xFFC7821F)
val ShieldRed = Color(0xFFC13554)
val ShieldPurple = Color(0xFF7A62D6)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFFF86B1),
    onPrimary = Color(0xFF3A0A1D),
    primaryContainer = Color(0xFF4A1830),
    onPrimaryContainer = Color(0xFFFFD9E6),
    secondary = Color(0xFF4BE0A0),
    onSecondary = Color(0xFF05261A),
    secondaryContainer = Color(0xFF123628),
    onSecondaryContainer = Color(0xFFCFF5E3),
    tertiary = Color(0xFFB9A8FF),
    error = Color(0xFFFF7A8E),
    onError = Color(0xFF3A0610),
    errorContainer = Color(0xFF4A1722),
    onErrorContainer = Color(0xFFFFD9DE),
    background = Color(0xFF0E0B1F),
    onBackground = Color(0xFFF1EEFF),
    surface = Color(0xFF0E0B1F),
    onSurface = Color(0xFFF1EEFF),
    surfaceVariant = Color(0xFF1C1733),
    onSurfaceVariant = Color(0xFFA9A6C4),
    surfaceContainerLowest = Color(0xFF0B0919),
    surfaceContainerLow = Color(0xFF14102B),
    surfaceContainer = Color(0xFF1A1533),
    surfaceContainerHigh = Color(0xFF231D40),
    surfaceContainerHighest = Color(0xFF2D2650),
    outline = Color(0xFF4A4470),
    outlineVariant = Color(0xFF2A2548)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF9A1B45),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9E6),
    onPrimaryContainer = Color(0xFF4A0A22),
    secondary = Color(0xFF14A06F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F3E5),
    onSecondaryContainer = Color(0xFF0A3A27),
    tertiary = Color(0xFF6B58C9),
    error = Color(0xFFC13554),
    onError = Color.White,
    errorContainer = Color(0xFFFFDDE3),
    onErrorContainer = Color(0xFF5D1224),
    background = Color(0xFFE9EAFB),
    onBackground = Color(0xFF1B1A2E),
    surface = Color(0xFFE9EAFB),
    onSurface = Color(0xFF1B1A2E),
    surfaceVariant = Color(0xFFF3F2FF),
    onSurfaceVariant = Color(0xFF6B6A86),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F5FF),
    surfaceContainer = Color(0xFFF0EFFC),
    surfaceContainerHigh = Color(0xFFE8E6F8),
    surfaceContainerHighest = Color(0xFFDFDCF2),
    outline = Color(0xFFC3C0DE),
    outlineVariant = Color(0xFFDAD7EE)
)

private val NeraTypography = Typography(
    displayMedium = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp),
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontSize = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.5.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp)
)

@Composable
fun AdShieldTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val palette = if (useDark) DarkGlassPalette else LightGlassPalette

    // Keep status / navigation bar icons readable when the in-app theme differs from the system theme.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalGlassPalette provides palette) {
        MaterialTheme(
            colorScheme = if (useDark) DarkColorScheme else LightColorScheme,
            typography = NeraTypography,
            content = content
        )
    }
}

package com.veque.android.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Primitive palette matching the Về Quê Figma Design System (Minimal Transit Trust). */
object VeQuePrimitives {
    val Navy50 = Color(0xFFF0F6FC)
    val Navy100 = Color(0xFFDCEAF7)
    val Navy200 = Color(0xFFB9D4EE)
    val Navy400 = Color(0xFF4B89C4)
    val Navy600 = Color(0xFF165A96)
    val Navy700 = Color(0xFF0F4C81)
    val Navy800 = Color(0xFF0B3A63)
    val Navy900 = Color(0xFF072744)

    val Slate0 = Color(0xFFFFFFFF)
    val Slate50 = Color(0xFFF8FAFC)
    val Slate100 = Color(0xFFF1F5F9)
    val Slate200 = Color(0xFFE2E8F0)
    val Slate300 = Color(0xFFCBD5E1)
    val Slate400 = Color(0xFF94A3B8)
    val Slate500 = Color(0xFF64748B)
    val Slate600 = Color(0xFF475569)
    val Slate700 = Color(0xFF334155)
    val Slate800 = Color(0xFF1E293B)
    val Slate900 = Color(0xFF0F172A)
    val Slate950 = Color(0xFF0B1120)

    val Emerald100 = Color(0xFFD1FAE5)
    val Emerald300 = Color(0xFF6EE7B7)
    val Emerald700 = Color(0xFF047857)
    val Emerald900 = Color(0xFF064E3B)

    val Amber100 = Color(0xFFFEF3C7)
    val Amber300 = Color(0xFFFCD34D)
    val Amber700 = Color(0xFFB45309)
    val Amber900 = Color(0xFF78350F)

    val Sky100 = Color(0xFFE0F2FE)
    val Sky300 = Color(0xFF7DD3FC)
    val Sky700 = Color(0xFF0369A1)
    val Sky900 = Color(0xFF0C4A6E)

    val Red100 = Color(0xFFFEE2E2)
    val Red300 = Color(0xFFFCA5A5)
    val Red700 = Color(0xFFB91C1C)
    val Red900 = Color(0xFF7F1D1D)
}

@Immutable
data class VeQueSemanticColors(
    val surfaceSubtle: Color,
    val borderDefault: Color,
    val borderStrong: Color,
    val successBg: Color,
    val successFg: Color,
    val warningBg: Color,
    val warningFg: Color,
    val infoBg: Color,
    val infoFg: Color,
    val neutralBg: Color,
    val neutralFg: Color,
)

private val LightSemantic = VeQueSemanticColors(
    surfaceSubtle = VeQuePrimitives.Slate100,
    borderDefault = VeQuePrimitives.Slate200,
    borderStrong = VeQuePrimitives.Slate300,
    successBg = VeQuePrimitives.Emerald100,
    successFg = VeQuePrimitives.Emerald700,
    warningBg = VeQuePrimitives.Amber100,
    warningFg = VeQuePrimitives.Amber700,
    infoBg = VeQuePrimitives.Sky100,
    infoFg = VeQuePrimitives.Sky700,
    neutralBg = VeQuePrimitives.Slate200,
    neutralFg = VeQuePrimitives.Slate700,
)

private val DarkSemantic = VeQueSemanticColors(
    surfaceSubtle = VeQuePrimitives.Slate800,
    borderDefault = VeQuePrimitives.Slate700,
    borderStrong = VeQuePrimitives.Slate600,
    successBg = VeQuePrimitives.Emerald900,
    successFg = VeQuePrimitives.Emerald300,
    warningBg = VeQuePrimitives.Amber900,
    warningFg = VeQuePrimitives.Amber300,
    infoBg = VeQuePrimitives.Sky900,
    infoFg = VeQuePrimitives.Sky300,
    neutralBg = VeQuePrimitives.Slate800,
    neutralFg = VeQuePrimitives.Slate300,
)

val LocalVeQueSemanticColors = staticCompositionLocalOf { LightSemantic }

object VeQueThemeTokens {
    val semantic: VeQueSemanticColors
        @Composable get() = LocalVeQueSemanticColors.current
}

private val LightColors = lightColorScheme(
    primary = VeQuePrimitives.Navy700,
    onPrimary = VeQuePrimitives.Slate0,
    primaryContainer = VeQuePrimitives.Navy100,
    onPrimaryContainer = VeQuePrimitives.Navy900,
    secondary = VeQuePrimitives.Slate700,
    onSecondary = VeQuePrimitives.Slate0,
    secondaryContainer = VeQuePrimitives.Amber100,
    onSecondaryContainer = VeQuePrimitives.Amber700,
    background = VeQuePrimitives.Slate50,
    onBackground = VeQuePrimitives.Slate900,
    surface = VeQuePrimitives.Slate0,
    onSurface = VeQuePrimitives.Slate900,
    surfaceVariant = VeQuePrimitives.Slate100,
    onSurfaceVariant = VeQuePrimitives.Slate600,
    outline = VeQuePrimitives.Slate300,
    outlineVariant = VeQuePrimitives.Slate200,
    error = VeQuePrimitives.Red700,
    onError = VeQuePrimitives.Slate0,
    errorContainer = VeQuePrimitives.Red100,
    onErrorContainer = VeQuePrimitives.Red700,
)

private val DarkColors = darkColorScheme(
    primary = VeQuePrimitives.Navy400,
    onPrimary = VeQuePrimitives.Navy900,
    primaryContainer = VeQuePrimitives.Navy800,
    onPrimaryContainer = VeQuePrimitives.Navy100,
    secondary = VeQuePrimitives.Slate300,
    onSecondary = VeQuePrimitives.Slate900,
    secondaryContainer = VeQuePrimitives.Amber900,
    onSecondaryContainer = VeQuePrimitives.Amber300,
    background = VeQuePrimitives.Slate950,
    onBackground = VeQuePrimitives.Slate50,
    surface = VeQuePrimitives.Slate900,
    onSurface = VeQuePrimitives.Slate50,
    surfaceVariant = VeQuePrimitives.Slate800,
    onSurfaceVariant = VeQuePrimitives.Slate400,
    outline = VeQuePrimitives.Slate600,
    outlineVariant = VeQuePrimitives.Slate700,
    error = VeQuePrimitives.Red300,
    onError = VeQuePrimitives.Red900,
    errorContainer = VeQuePrimitives.Red900,
    onErrorContainer = VeQuePrimitives.Red300,
)

private val VeQueTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = (-0.2).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
)

@Composable
fun VeQueTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val semantics = if (dark) DarkSemantic else LightSemantic
    CompositionLocalProvider(LocalVeQueSemanticColors provides semantics) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = VeQueTypography,
            content = content,
        )
    }
}

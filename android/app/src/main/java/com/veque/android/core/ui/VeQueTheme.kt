package com.veque.android.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF145C45), onPrimary = Color.White,
    primaryContainer = Color(0xFFD2EBDD), onPrimaryContainer = Color(0xFF10392D),
    secondary = Color(0xFF745224), background = Color(0xFFF7F8F2), surface = Color(0xFFF7F8F2),
    onBackground = Color(0xFF202923), onSurface = Color(0xFF202923),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF9BD5B8), onPrimary = Color(0xFF003826),
    background = Color(0xFF111914), surface = Color(0xFF111914),
)

@Composable fun VeQueTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = Typography(), content = content)
}

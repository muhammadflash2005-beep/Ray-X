package com.rayx

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class RayXThemePreset(val name: String, val background: Int, val accent: Int)

/** The only two supported Nexora and PHANTOM themes. */
object RayXThemeTokens {
    val DarkThemes = listOf(
        RayXThemePreset("Midnight Silver", 0xFF0C1024.toInt(), 0xFFCBE0F9.toInt())
    )
    val LightThemes = listOf(
        RayXThemePreset("Silver Frost", 0xFFF1F5FC.toInt(), 0xFF0C1024.toInt())
    )

    val ClassicLightBackground: Int = LightThemes.first().background
    val ClassicLightAccent: Int = LightThemes.first().accent
    val DarkBackground: Int = DarkThemes.first().background
    val DarkAccent: Int = DarkThemes.first().accent

    val LightPanel = Color(0xFFFFFFFF)
    val LightText = Color(0xFF0C1024)
    val LightMutedText = Color(0xFF52647E)
    val NearbyGradientStart = Color(0xFF1C2940)
    val NearbyGradientEnd = Color(0xFF141B30)
    val InternetGradientStart = Color(0xFF1C2940)
    val InternetGradientEnd = Color(0xFF141B30)

    const val SpacingUnitDp = 8
    const val CardRadiusDp = 16
    const val MinimumTouchTargetDp = 48
}

data class RayXPalette(
    val background: Color,
    val panel: Color,
    val accent: Color,
    val text: Color,
    val mutedText: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    val isDark: Boolean
)

fun buildRayXPalette(backgroundRgb: Int, accentRgb: Int): RayXPalette {
    val background = Color(backgroundRgb)
    val luminance = 0.2126f * background.red + 0.7152f * background.green + 0.0722f * background.blue
    val dark = luminance < 0.48f
    return if (dark) {
        RayXPalette(
            background = Color(0xFF0C1024),
            panel = Color(0xFF141B30),
            accent = Color(0xFFCBE0F9),
            text = Color(0xFFF1F5FC),
            mutedText = Color(0xFFAAB8CC),
            gradientStart = Color(0xFF1C2940),
            gradientEnd = Color(0xFF141B30),
            isDark = true
        )
    } else {
        RayXPalette(
            background = Color(0xFFF1F5FC),
            panel = Color(0xFFFFFFFF),
            accent = Color(0xFF0C1024),
            text = Color(0xFF0C1024),
            mutedText = Color(0xFF52647E),
            gradientStart = Color(0xFFE5ECF6),
            gradientEnd = Color(0xFFF1F5FC),
            isDark = false
        )
    }
}

val LocalRayXPalette = staticCompositionLocalOf {
    buildRayXPalette(RayXThemeTokens.ClassicLightBackground, RayXThemeTokens.ClassicLightAccent)
}

package com.rayx

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

data class RayXThemePreset(val name: String, val background: Int, val accent: Int)

/** Two monochrome appearance modes: charcoal black and clean white. */
object RayXThemeTokens {
    val DarkThemes = listOf(
        RayXThemePreset("Charcoal Black", 0xFF101010.toInt(), 0xFFF2F2F2.toInt())
    )
    val LightThemes = listOf(
        RayXThemePreset("Clean White", 0xFFFFFFFF.toInt(), 0xFF171717.toInt())
    )

    val ClassicLightBackground: Int = LightThemes.first().background
    val ClassicLightAccent: Int = LightThemes.first().accent
    val DarkBackground: Int = DarkThemes.first().background
    val DarkAccent: Int = DarkThemes.first().accent

    val LightPanel = Color(0xFFF5F5F5)
    val LightText = Color(0xFF182230)
    val LightMutedText = Color(0xFF475467)
    val NearbyGradientStart = Color(0xFF303030)
    val NearbyGradientEnd = Color(0xFF171717)
    val InternetGradientStart = Color(0xFF3A3A3A)
    val InternetGradientEnd = Color(0xFF202020)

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
    val panel = if (dark) Color(0xFF1C1C1C) else Color(0xFFF5F5F5)
    val accent = if (dark) Color(0xFFF2F2F2) else Color(0xFF171717)
    return if (dark) {
        RayXPalette(background, panel, accent, Color(0xFFF5F5F5), Color(0xFFB8B8B8),
            Color(0xFF303030), Color(0xFF171717), true)
    } else {
        RayXPalette(background, panel, accent, Color(0xFF171717),
            Color(0xFF666666), Color(0xFFE8E8E8),
            Color(0xFFD8D8D8), false)
    }
}

val LocalRayXPalette = staticCompositionLocalOf {
    buildRayXPalette(RayXThemeTokens.ClassicLightBackground, RayXThemeTokens.ClassicLightAccent)
}

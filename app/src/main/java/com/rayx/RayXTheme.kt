package com.rayx

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

data class RayXThemePreset(val name: String, val background: Int, val accent: Int)

/** Eleven curated appearance presets: six dark and five light. */
object RayXThemeTokens {
    val DarkThemes = listOf(
        RayXThemePreset("Violet Singularity", 0xFF080611.toInt(), 0xFFB58CFF.toInt()),
        RayXThemePreset("Shadow Monarch", 0xFF10090D.toInt(), 0xFFE53950.toInt()),
        RayXThemePreset("Obsidian Mint", 0xFF080B12.toInt(), 0xFF55E6D0.toInt()),
        RayXThemePreset("Midnight Blue", 0xFF091321.toInt(), 0xFF4C9BFF.toInt()),
        RayXThemePreset("Graphite Amber", 0xFF171717.toInt(), 0xFFFFB547.toInt()),
        RayXThemePreset("Forest Emerald", 0xFF0B1712.toInt(), 0xFF45C987.toInt())
    )
    val LightThemes = listOf(
        RayXThemePreset("Hunter White", 0xFFFFFFFF.toInt(), 0xFFD7263D.toInt()),
        RayXThemePreset("Arctic Blue", 0xFFF4F8FF.toInt(), 0xFF2868C7.toInt()),
        RayXThemePreset("Pearl Teal", 0xFFF2FAF8.toInt(), 0xFF168C83.toInt()),
        RayXThemePreset("Ivory Amber", 0xFFFFF8EC.toInt(), 0xFFB87516.toInt()),
        RayXThemePreset("Cloud Slate", 0xFFF1F3F6.toInt(), 0xFF526477.toInt())
    )

    val ClassicLightBackground: Int = LightThemes.first().background
    val ClassicLightAccent: Int = LightThemes.first().accent
    val DarkBackground: Int = DarkThemes.first().background
    val DarkAccent: Int = DarkThemes.first().accent

    val LightPanel = Color(0xFFF5F7FA)
    val LightText = Color(0xFF182230)
    val LightMutedText = Color(0xFF475467)
    val NearbyGradientStart = Color(0xFF7650C7)
    val NearbyGradientEnd = Color(0xFF30204E)
    val InternetGradientStart = Color(0xFF9A67FF)
    val InternetGradientEnd = Color(0xFF3D4C9C)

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
    val panel = if (dark) lerp(background, Color(0xFF9B72FF), 0.105f) else lerp(background, Color.Black, 0.025f)
    val accent = Color(accentRgb)
    return if (dark) {
        RayXPalette(background, panel, accent, Color(0xFFF7F3FF), Color(0xFFC4B8D9),
            Color(0xFF251443), Color(0xFF111A35), true)
    } else {
        RayXPalette(background, panel, accent, RayXThemeTokens.LightText,
            RayXThemeTokens.LightMutedText, RayXThemeTokens.NearbyGradientStart,
            RayXThemeTokens.NearbyGradientEnd, false)
    }
}

val LocalRayXPalette = staticCompositionLocalOf {
    buildRayXPalette(RayXThemeTokens.ClassicLightBackground, RayXThemeTokens.ClassicLightAccent)
}

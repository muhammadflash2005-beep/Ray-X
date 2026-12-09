package com.rayx

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Shared design tokens for Ray-X screens. */
object RayXThemeTokens {
    const val ClassicLightBackground: Int = 0xFFFFFFFF.toInt()
    const val ClassicLightAccent: Int = 0xFF1769E0.toInt()
    const val DarkBackground: Int = 0xFF080B12.toInt()
    const val DarkAccent: Int = 0xFF55E6D0.toInt()

    val LightPanel = Color(0xFFF5F7FA)
    val LightText = Color(0xFF182230)
    val LightMutedText = Color(0xFF475467)
    val NearbyGradientStart = Color(0xFF1769E0)
    val NearbyGradientEnd = Color(0xFF12A6A6)
    val InternetGradientStart = Color(0xFF6554C0)
    val InternetGradientEnd = Color(0xFF12A6A6)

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
    val panel = if (dark) lerp(background, Color.White, 0.085f) else lerp(background, Color.Black, 0.025f)
    val accent = Color(accentRgb)
    return if (dark) {
        RayXPalette(background, panel, accent, Color.White, Color(0xFFB8C2D1),
            Color(0xFF101A2B), Color(0xFF123D48), true)
    } else {
        RayXPalette(background, panel, accent, RayXThemeTokens.LightText,
            RayXThemeTokens.LightMutedText, RayXThemeTokens.NearbyGradientStart,
            RayXThemeTokens.NearbyGradientEnd, false)
    }
}

val LocalRayXPalette = staticCompositionLocalOf {
    buildRayXPalette(RayXThemeTokens.ClassicLightBackground, RayXThemeTokens.ClassicLightAccent)
}

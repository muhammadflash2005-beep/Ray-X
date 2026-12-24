package com.rayx.phantom

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.view.View

/**
 * Shared Nexora/PHANTOM background surface.
 *
 * Keep the background completely still and minimal: no animated effects,
 * circuit paths, glow, gradients, or decorative nodes.
 */
class CircuitBackgroundView(
    context: Context,
    private var themeBackground: Int,
    private var themeAccent: Int
) : View(context) {
    private val themePreferences =
        context.getSharedPreferences("rayx_theme", Context.MODE_PRIVATE)

    private val themePreferenceListener =
        SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == null || key == "background_rgb" || key == "accent_rgb") {
                val nextBackground = prefs.getInt("background_rgb", themeBackground)
                post { setThemeColors(nextBackground) }
            }
        }

    init {
        setBackgroundColor(themeBackground)
    }

    fun setThemeColors(backgroundColor: Int, accentColor: Int = themeAccent) {
        themeBackground = backgroundColor
        themeAccent = accentColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(themeBackground)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        themePreferences.registerOnSharedPreferenceChangeListener(themePreferenceListener)
        setThemeColors(
            themePreferences.getInt("background_rgb", themeBackground),
            themePreferences.getInt("accent_rgb", themeAccent)
        )
    }

    override fun onDetachedFromWindow() {
        themePreferences.unregisterOnSharedPreferenceChangeListener(themePreferenceListener)
        super.onDetachedFromWindow()
    }
}

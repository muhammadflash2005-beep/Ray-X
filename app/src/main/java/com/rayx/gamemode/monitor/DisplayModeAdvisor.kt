package com.rayx.gamemode.monitor

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

/** Reads supported display modes for advice only; it never forces a refresh rate. */
class DisplayModeAdvisor(context: Context) {
    private val displayManager = context.applicationContext.getSystemService(DisplayManager::class.java)

    data class DisplayModeInfo(
        val widthPixels: Int,
        val heightPixels: Int,
        val refreshRateHz: Float
    )

    fun supportedModes(): List<DisplayModeInfo> {
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY) ?: return emptyList()
        return display.supportedModes
            .map { DisplayModeInfo(it.physicalWidth, it.physicalHeight, it.refreshRate) }
            .distinctBy { Triple(it.widthPixels, it.heightPixels, it.refreshRateHz.toInt()) }
            .sortedBy { it.refreshRateHz }
    }

    fun currentRefreshRateHz(): Float? =
        displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
}

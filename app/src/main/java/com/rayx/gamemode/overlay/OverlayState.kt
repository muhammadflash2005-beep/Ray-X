package com.rayx.gamemode.overlay

data class OverlayState(
    val visible: Boolean = false,
    val expanded: Boolean = false,
    val activeGamePackage: String? = null,
    val activeProfileName: String? = null
)

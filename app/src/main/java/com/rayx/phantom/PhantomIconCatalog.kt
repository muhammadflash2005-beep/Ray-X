package com.rayx.phantom

/**
 * Central icon mapping for every PHANTOM action and navigation destination.
 * Uses Android's bundled drawable assets so icons are real drawables, not text glyphs.
 */
object PhantomIconCatalog {
    const val SIM = android.R.drawable.ic_menu_manage
    fun sim(slot: Int): Int = SIM

    fun navigation(label: String): Int = when (label.lowercase()) {
        "home" -> com.rayx.R.drawable.phantom_nav_ghost
        "management", "manage" -> com.rayx.R.drawable.phantom_nav_management
        "dnd" -> com.rayx.R.drawable.phantom_nav_dnd
        "network" -> com.rayx.R.drawable.phantom_nav_network
        "settings" -> com.rayx.R.drawable.phantom_nav_settings
        else -> android.R.drawable.ic_menu_info_details
    }

    fun action(label: String): Int = when (label.lowercase()) {
        "allow sim detection" -> android.R.drawable.ic_menu_manage
        "choose contact" -> android.R.drawable.ic_menu_myplaces
        "set forwarding", "enable forwarding", "set" -> android.R.drawable.ic_menu_call
        "check status", "check all restrictions", "refresh network information", "check" -> android.R.drawable.ic_menu_info_details
        "cancel forwarding", "disable forwarding", "cancel" -> android.R.drawable.ic_menu_close_clear_cancel
        "get / reset password", "password" -> android.R.drawable.ic_lock_lock
        "turn dnd on", "turn dnd off", "allow android dnd control" -> android.R.drawable.ic_lock_silent_mode
        "turn call-screening access on", "turn call-screening access off" -> android.R.drawable.ic_menu_view
        "incoming" -> android.R.drawable.ic_menu_directions
        "outgoing" -> android.R.drawable.ic_menu_send
        "international" -> android.R.drawable.ic_menu_mapmode
        "roaming" -> android.R.drawable.ic_menu_compass
        "change known password" -> android.R.drawable.ic_lock_lock
        "open android settings" -> android.R.drawable.ic_menu_preferences
        "open dialler", "continue" -> android.R.drawable.ic_menu_call
        "close", "cancel dialog" -> android.R.drawable.ic_menu_close_clear_cancel
        "check for updates", "try again", "download update", "install update" -> android.R.drawable.ic_menu_upload
        else -> android.R.drawable.ic_menu_info_details
    }

    fun restriction(label: String): Int = action(label)
}

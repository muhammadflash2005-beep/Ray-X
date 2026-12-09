package com.rayx

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Icon
import android.os.Build

const val EXTRA_DIRECT_SHARE_IP = "com.rayx.extra.DIRECT_SHARE_IP"
const val EXTRA_DIRECT_SHARE_NAME = "com.rayx.extra.DIRECT_SHARE_NAME"
const val EXTRA_DIRECT_SHARE_MODE = "com.rayx.extra.DIRECT_SHARE_MODE"
private const val RAYX_SHARE_CATEGORY = "com.rayx.category.RAYX_DEVICE"

fun refreshRayXDirectShareShortcuts(context: Context, peers: List<DiscoveredDevice>) {
    if (Build.VERSION.SDK_INT < 25) return
    val manager = context.getSystemService(android.content.pm.ShortcutManager::class.java) ?: return
    val shortcuts = peers.take(4).map { peer ->
        val safeId = peer.ip.replace(".", "_").replace(":", "_")
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "*/*"
            putExtra(EXTRA_DIRECT_SHARE_IP, peer.ip)
            putExtra(EXTRA_DIRECT_SHARE_NAME, peer.name)
            putExtra(EXTRA_DIRECT_SHARE_MODE, peer.mode.id)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val builder = android.content.pm.ShortcutInfo.Builder(context, "rayx_peer_${peer.mode.id}_${safeId}")
            .setShortLabel(peer.name.take(20))
            .setLongLabel("Send to ${peer.name}")
            .setIcon(Icon.createWithResource(context, R.drawable.rayx_icon))
            .setIntent(intent)
            .setCategories(setOf(RAYX_SHARE_CATEGORY))
        if (Build.VERSION.SDK_INT >= 29) builder.setPersons(arrayOf(android.app.Person.Builder().setName(peer.name).build()))
        if (Build.VERSION.SDK_INT >= 30) builder.setLongLived(true)
        builder.build()
    }
    manager.setDynamicShortcuts(shortcuts)
}

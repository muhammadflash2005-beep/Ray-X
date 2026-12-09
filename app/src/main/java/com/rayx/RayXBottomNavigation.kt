package com.rayx

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@Composable
fun RayXBottomNavigation(
    selectedDestination: String,
    onDestinationSelected: (String) -> Unit
) {
    val palette = LocalRayXPalette.current
    val accent = palette.accent
    val navSurface = if (palette.isDark) Color(0xF20D0A17) else Color(0xF2FFFFFF)
    val inactive = if (palette.isDark) Color(0xFF9D93AD) else Color(0xFF687386)
    val destinations = listOf(
        Triple("home", "Home", Icons.Rounded.Home),
        Triple("files", "Files", Icons.Rounded.FolderOpen),
        Triple("history", "History", Icons.Rounded.History),
        Triple("me", "Settings", Icons.Rounded.Settings)
    )
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        color = navSurface,
        contentColor = palette.text,
        shape = RoundedCornerShape(25.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        shadowElevation = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { (destination, label, icon) ->
                val selected = selectedDestination == destination
                val tint by animateColorAsState(
                    targetValue = if (selected) accent else inactive,
                    animationSpec = spring(stiffness = 500f),
                    label = "rayXNavIcon"
                )
                val scale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1f,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
                    label = "rayXNavScale"
                )
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .clickable { if (!selected) onDestinationSelected(destination) }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier.size(width = 54.dp, height = 29.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .then(if (selected) Modifier else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Surface(
                                modifier = Modifier.matchParentSize(),
                                color = accent.copy(alpha = 0.17f),
                                shape = RoundedCornerShape(14.dp)
                            ) {}
                        }
                        Icon(
                            icon,
                            contentDescription = label,
                            tint = tint,
                            modifier = Modifier.size(20.dp).graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                        )
                    }
                    Text(
                        label.uppercase(),
                        color = tint,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                    if (selected) {
                        Surface(
                            modifier = Modifier.size(width = 12.dp, height = 2.dp),
                            color = accent,
                            shape = RoundedCornerShape(2.dp)
                        ) {}
                    }
                }
            }
        }
    }
}

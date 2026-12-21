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
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

private data class RayXNavDestination(
    val route: String,
    val label: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector
)

@Composable
fun RayXBottomNavigation(
    selectedDestination: String,
    onDestinationSelected: (String) -> Unit
) {
    val palette = LocalRayXPalette.current
    val destinations = listOf(
        RayXNavDestination("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
        RayXNavDestination("files", "Files", Icons.Filled.FolderOpen, Icons.Outlined.FolderOpen),
        RayXNavDestination("history", "History", Icons.Filled.History, Icons.Outlined.History),
        RayXNavDestination("me", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
    )
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        color = palette.panel,
        contentColor = palette.text,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, palette.text.copy(alpha = if (palette.isDark) 0.10f else 0.07f)),
        shadowElevation = if (palette.isDark) 10.dp else 5.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { destination ->
                val selected = selectedDestination == destination.route
                val tint by animateColorAsState(
                    targetValue = if (selected) palette.accent else palette.mutedText,
                    animationSpec = spring(stiffness = 500f),
                    label = "nexoraNavTint"
                )
                val scale by animateFloatAsState(
                    targetValue = if (selected) 1.06f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
                    label = "nexoraNavScale"
                )
                Column(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { if (!selected) onDestinationSelected(destination.route) }
                        .padding(horizontal = 2.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier.size(width = 52.dp, height = 34.dp)
                            .clip(RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Surface(
                                modifier = Modifier.matchParentSize(),
                                color = palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.11f),
                                shape = RoundedCornerShape(13.dp)
                            ) {}
                        }
                        Icon(
                            imageVector = if (selected) destination.activeIcon else destination.inactiveIcon,
                            contentDescription = destination.label,
                            tint = tint,
                            modifier = Modifier.size(21.dp).graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                        )
                    }
                    Text(
                        destination.label,
                        color = tint,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

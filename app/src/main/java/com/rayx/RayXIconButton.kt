package com.rayx

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Nexora's standard icon-first action. The caption is always visible below
 * the icon, while the tappable surface itself contains no button text.
 */
@Composable
fun RayXIconButton(
    icon: ImageVector,
    caption: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    destructive: Boolean = false,
    accent: Color = LocalRayXPalette.current.accent,
    containerColor: Color = LocalRayXPalette.current.panel,
    contentColor: Color = LocalRayXPalette.current.text
) {
    val palette = LocalRayXPalette.current
    val foreground = when {
        destructive -> Color(0xFFE04450)
        selected -> accent
        else -> contentColor
    }
    val background = when {
        selected -> accent.copy(alpha = if (palette.isDark) 0.20f else 0.11f)
        else -> containerColor
    }
    Column(
        modifier = modifier
            .semantics { contentDescription = caption }
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(15.dp),
            color = background,
            contentColor = foreground,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = foreground.copy(alpha = if (enabled) 1f else 0.38f),
                modifier = Modifier.padding(13.dp).size(22.dp)
            )
        }
        Text(
            text = caption,
            color = foreground.copy(alpha = if (enabled) 1f else 0.45f),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}

package com.rayx

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

@Composable
fun RayXCoreGlyph(
    modifier: Modifier = Modifier,
    accent: Color = Color(0xFFB58CFF)
) {
    val transition = rememberInfiniteTransition(label = "rayXCore")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing)),
        label = "rayXCoreRotation"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.62f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1900, easing = LinearEasing), repeatMode = androidx.compose.animation.core.RepeatMode.Reverse),
        label = "rayXCorePulse"
    )
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.43f
        drawCircle(accent.copy(alpha = 0.07f * pulse), radius * 1.42f, center)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.30f * pulse), Color(0xFF171027).copy(alpha = 0.92f), Color.Transparent),
                center = center,
                radius = radius * 1.45f
            ),
            radius = radius * 1.42f,
            center = center
        )
        rotate(rotation, center) {
            drawCircle(accent.copy(alpha = 0.85f), radius, center, style = Stroke(width = 1.5.dp.toPx()))
            drawCircle(accent.copy(alpha = 0.48f), radius * 0.78f, center, style = Stroke(width = 1.dp.toPx()))
            drawArc(
                color = accent,
                startAngle = -42f,
                sweepAngle = 96f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 1.16f, center.y - radius * 1.16f),
                size = androidx.compose.ui.geometry.Size(radius * 2.32f, radius * 2.32f),
                style = Stroke(width = 2.4.dp.toPx())
            )
            drawArc(
                color = accent.copy(alpha = 0.72f),
                startAngle = 138f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 1.16f, center.y - radius * 1.16f),
                size = androidx.compose.ui.geometry.Size(radius * 2.32f, radius * 2.32f),
                style = Stroke(width = 2.dp.toPx())
            )
            drawLine(accent.copy(alpha = 0.6f), Offset(center.x - radius * 1.2f, center.y), Offset(center.x + radius * 1.2f, center.y), 1.dp.toPx())
            drawLine(accent.copy(alpha = 0.6f), Offset(center.x, center.y - radius * 1.2f), Offset(center.x, center.y + radius * 1.2f), 1.dp.toPx())
        }
        drawCircle(accent.copy(alpha = 0.95f), radius * 0.28f, center)
        drawCircle(Color(0xFFF8F3FF).copy(alpha = 0.95f), radius * 0.10f, center)
        drawCircle(accent.copy(alpha = 0.9f), 2.8.dp.toPx(), Offset(center.x + radius * 1.02f, center.y - radius * 0.36f))
        drawCircle(accent.copy(alpha = 0.8f), 2.2.dp.toPx(), Offset(center.x - radius * 0.78f, center.y + radius * 0.68f))
    }
}

@Composable
fun RayXAmbientGrid(
    modifier: Modifier = Modifier,
    accent: Color = Color(0xFFB58CFF)
) {
    Canvas(modifier = modifier) {
        val step = 34.dp.toPx()
        val grid = accent.copy(alpha = 0.045f)
        var x = 0f
        while (x <= size.width) {
            drawLine(grid, Offset(x, 0f), Offset(x, size.height), 0.7.dp.toPx())
            x += step
        }
        var y = 0f
        while (y <= size.height) {
            drawLine(grid, Offset(0f, y), Offset(size.width, y), 0.7.dp.toPx())
            y += step
        }
        drawCircle(accent.copy(alpha = 0.055f), size.minDimension * 0.34f, Offset(size.width * 0.92f, size.height * 0.14f), style = Stroke(width = 1.dp.toPx()))
        drawCircle(accent.copy(alpha = 0.035f), size.minDimension * 0.46f, Offset(size.width * 0.92f, size.height * 0.14f), style = Stroke(width = 1.dp.toPx()))
    }
}

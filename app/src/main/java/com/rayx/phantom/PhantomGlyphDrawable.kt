package com.rayx.phantom

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Small theme-tinted line icon used by PHANTOM's large Ghost Mode control.
 * Drawn locally so it does not depend on network assets or external icon fonts.
 */
internal class PhantomGlyphDrawable(
    private val glyph: String,
    private val tint: Int,
    private val size: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = size * 0.045f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val side = minOf(b.width(), b.height()).toFloat()
        val left = b.centerX() - side * 0.5f
        val top = b.centerY() - side * 0.5f
        val scale = side / 100f
        val save = canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)

        // Friendly ghost silhouette with a softly scalloped lower edge.
        val body = Path().apply {
            moveTo(18f, 78f)
            lineTo(18f, 43f)
            cubicTo(18f, 20f, 34f, 8f, 50f, 8f)
            cubicTo(67f, 8f, 82f, 21f, 82f, 43f)
            lineTo(82f, 78f)
            cubicTo(75f, 78f, 73f, 69f, 66f, 69f)
            cubicTo(59f, 69f, 57f, 79f, 50f, 79f)
            cubicTo(43f, 79f, 41f, 69f, 34f, 69f)
            cubicTo(27f, 69f, 25f, 78f, 18f, 78f)
            close()
        }
        canvas.drawPath(body, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(39f, 43f, 4f, paint)
        canvas.drawCircle(61f, 43f, 4f, paint)
        paint.style = Paint.Style.STROKE
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated by Android")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = size
    override fun getIntrinsicHeight(): Int = size
}

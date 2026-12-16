package com.rayx.phantom

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Color
import android.os.PowerManager
import android.animation.ValueAnimator
import android.provider.Settings
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.max

class CircuitBackgroundView(context: Context, private var themeBackground: Int, private var themeAccent: Int) : View(context) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = darken(themeAccent, 0.62f)
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = withAlpha(themeAccent, 65)
        style = Paint.Style.STROKE
        strokeWidth = dp(5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = themeAccent
        style = Paint.Style.FILL
    }
    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = darken(themeAccent, 0.78f)
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val paths = mutableListOf<Path>()
    private val nodes = mutableListOf<Pair<Float, Float>>()
    private var progress = 0f
    private var animator: ValueAnimator? = null
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val themePreferences = context.getSharedPreferences("rayx_theme", Context.MODE_PRIVATE)
    private val themePreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null || key == "background_rgb" || key == "accent_rgb") {
            val nextBackground = prefs.getInt("background_rgb", themeBackground)
            val nextAccent = prefs.getInt("accent_rgb", themeAccent)
            post { setThemeColors(nextBackground, nextAccent) }
        }
    }

    init {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        setThemeColors(
            themePreferences.getInt("background_rgb", themeBackground),
            themePreferences.getInt("accent_rgb", themeAccent)
        )
    }

    fun setThemeColors(backgroundColor: Int, accentColor: Int) {
        themeBackground = backgroundColor
        themeAccent = accentColor
        linePaint.color = darken(themeAccent, 0.62f)
        glowPaint.color = withAlpha(themeAccent, 65)
        pulsePaint.color = themeAccent
        nodePaint.color = darken(themeAccent, 0.78f)
        invalidate()
    }

    private fun darken(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt().coerceIn(0, 255),
        (Color.green(color) * factor).toInt().coerceIn(0, 255),
        (Color.blue(color) * factor).toInt().coerceIn(0, 255)
    )

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildCircuit(w.toFloat(), h.toFloat())
    }

    private fun buildCircuit(w: Float, h: Float) {
        paths.clear()
        nodes.clear()
        fun p(vararg points: Float): Path {
            val path = Path()
            path.moveTo(points[0] * w, points[1] * h)
            var i = 2
            while (i < points.size) {
                path.lineTo(points[i] * w, points[i + 1] * h)
                i += 2
            }
            paths.add(path)
            return path
        }
        p(0.08f,0f, 0.08f,0.28f, 0.18f,0.35f, 0.18f,0.49f)
        p(0.92f,0f, 0.92f,0.31f, 0.82f,0.38f, 0.82f,0.51f)
        p(0.48f,0f, 0.48f,0.15f, 0.54f,0.19f, 0.54f,0.34f)
        p(0.52f,1f, 0.52f,0.84f, 0.46f,0.80f, 0.46f,0.66f)
        p(0.04f,0.18f, 0.28f,0.31f, 0.28f,0.45f)
        p(0.96f,0.82f, 0.72f,0.69f, 0.72f,0.55f)
        p(0.02f,0.66f, 0.20f,0.66f, 0.20f,0.73f, 0.38f,0.73f)
        p(0.98f,0.34f, 0.80f,0.34f, 0.80f,0.27f, 0.62f,0.27f)
        p(0.34f,0.04f, 0.34f,0.22f, 0.42f,0.27f)
        p(0.66f,0.96f, 0.66f,0.78f, 0.58f,0.73f)
        nodes.addAll(listOf(
            0.08f to 0.28f, 0.18f to 0.49f, 0.92f to 0.31f,
            0.82f to 0.51f, 0.54f to 0.34f, 0.46f to 0.66f,
            0.04f to 0.18f, 0.96f to 0.82f, 0.34f to 0.04f, 0.66f to 0.96f
        ))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(themeBackground)
        val wash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(width * .5f, height * .5f, max(width, height) * .58f,
                intArrayOf(withAlpha(themeAccent, 28), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), wash)
        paths.forEach { path ->
            canvas.drawPath(path, glowPaint)
            canvas.drawPath(path, linePaint)
        }
        nodes.forEach { (x, y) ->
            val radius = dp(4.5f)
            canvas.drawCircle(x * width, y * height, radius, glowPaint)
            canvas.drawCircle(x * width, y * height, radius, nodePaint)
        }
        paths.forEachIndexed { index, path ->
            val measure = PathMeasure(path, false)
            val length = measure.length
            if (length > 0f) {
                val distance = ((progress + index * 0.137f) % 1f) * length
                val point = FloatArray(2)
                measure.getPosTan(distance, point, null)
                val r = dp(3.1f)
                val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(themeAccent, 85) }
                canvas.drawCircle(point[0], point[1], r * 3f, halo)
                canvas.drawCircle(point[0], point[1], r, pulsePaint)
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        themePreferences.registerOnSharedPreferenceChangeListener(themePreferenceListener)
        setThemeColors(
            themePreferences.getInt("background_rgb", themeBackground),
            themePreferences.getInt("accent_rgb", themeAccent)
        )
        val animationsEnabled = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        } catch (_: Exception) { true }
        if (!powerManager.isPowerSaveMode && animationsEnabled) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 5200L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        themePreferences.unregisterOnSharedPreferenceChangeListener(themePreferenceListener)
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}

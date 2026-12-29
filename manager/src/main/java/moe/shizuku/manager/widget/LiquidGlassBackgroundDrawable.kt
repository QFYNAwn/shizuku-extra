package moe.shizuku.manager.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.animation.LinearInterpolator
import moe.shizuku.manager.app.ThemeHelper
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class LiquidGlassBackgroundDrawable(private val context: Context) : Drawable() {

    private val night: Boolean = LiquidGlassStyle.isNight(context)
    private val baseColor: Int = LiquidGlassStyle.color(
        context,
        android.R.attr.colorBackground,
        if (night) Color.BLACK else Color.WHITE
    )
    private val blobAlphaScale: Float = when {
        !night -> 1f
        ThemeHelper.isBlackNightTheme(context) -> 0.62f
        else -> 0.86f
    }

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        color = baseColor
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        color = Color.TRANSPARENT
    }
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        color = Color.TRANSPARENT
    }
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    private val blobColors: List<Int> = run {
        val primary = LiquidGlassStyle.color(
            context,
            com.google.android.material.R.attr.colorPrimary,
            Color.rgb(63, 81, 181)
        )
        val secondary = LiquidGlassStyle.color(
            context,
            com.google.android.material.R.attr.colorSecondary,
            Color.rgb(0, 150, 136)
        )
        val tertiary = LiquidGlassStyle.color(
            context,
            com.google.android.material.R.attr.colorTertiary,
            Color.rgb(121, 85, 72)
        )
        val mixed = LiquidGlassStyle.blend(primary, secondary, 0.5f)
        listOf(primary, secondary, tertiary, mixed).map {
            LiquidGlassStyle.makeVisible(it, baseColor, night)
        }
    }

    private val blobs: List<Blob> = listOf(
        Blob(
            color = blobColors[0],
            alpha = 0.34f,
            centerX = 0.14f,
            centerY = 0.18f,
            amplitudeX = 0.20f,
            amplitudeY = 0.15f,
            radius = 0.74f,
            radiusAmplitude = 0.07f,
            phaseX = 0.06f,
            phaseY = 0.31f,
            phaseRadius = 0.00f,
            rotateCycles = 1,
            stretch = 0.82f
        ),
        Blob(
            color = blobColors[2],
            alpha = 0.27f,
            centerX = 0.86f,
            centerY = 0.16f,
            amplitudeX = 0.16f,
            amplitudeY = 0.18f,
            radius = 0.64f,
            radiusAmplitude = 0.09f,
            phaseX = 0.42f,
            phaseY = 0.63f,
            phaseRadius = 0.35f,
            rotateCycles = -1,
            stretch = 0.90f
        ),
        Blob(
            color = blobColors[1],
            alpha = 0.29f,
            centerX = 0.22f,
            centerY = 0.86f,
            amplitudeX = 0.20f,
            amplitudeY = 0.12f,
            radius = 0.76f,
            radiusAmplitude = 0.08f,
            phaseX = 0.71f,
            phaseY = 0.12f,
            phaseRadius = 0.60f,
            rotateCycles = 1,
            stretch = 0.78f
        ),
        Blob(
            color = blobColors[3],
            alpha = 0.22f,
            centerX = 0.82f,
            centerY = 0.84f,
            amplitudeX = 0.14f,
            amplitudeY = 0.16f,
            radius = 0.60f,
            radiusAmplitude = 0.10f,
            phaseX = 0.29f,
            phaseY = 0.47f,
            phaseRadius = 0.15f,
            rotateCycles = -1,
            stretch = 0.86f
        )
    )

    private var phase = 0.27f
    private var drawableAlpha = 255
    private var running = false
    private var paused = false
    private var lastInvalidation = 0L

    private val animator: ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = LOOP_DURATION_MS
        interpolator = LinearInterpolator()
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.RESTART
        addUpdateListener { animation ->
            val value = animation.animatedValue as? Float ?: return@addUpdateListener
            phase = value
            val now = SystemClock.uptimeMillis()
            if (now - lastInvalidation >= FRAME_INTERVAL_MS) {
                lastInvalidation = now
                invalidateSelf()
            }
        }
    }

    fun start() {
        if (running) return
        running = true

        if (!animationsEnabled()) {
            phase = 0.27f
            lastInvalidation = 0L
            invalidateSelf()
            return
        }

        if (paused) {
            paused = false
            animator.resume()
        } else if (!animator.isStarted) {
            animator.start()
        }
    }

    fun stop() {
        if (!running) return
        running = false
        if (!paused && animator.isStarted) {
            animator.pause()
            paused = true
        }
    }

    fun release() {
        running = false
        paused = false
        if (animator.isStarted) {
            animator.cancel()
        }
    }

    private fun animationsEnabled(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) != 0f
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)

        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        if (width <= 0f || height <= 0f) return

        basePaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            height,
            LiquidGlassStyle.blend(baseColor, Color.WHITE, if (night) 0.05f else 0.03f),
            LiquidGlassStyle.blend(baseColor, Color.BLACK, if (night) 0.12f else 0.02f),
            Shader.TileMode.CLAMP
        )
        highlightPaint.shader = RadialGradient(
            width * 0.5f,
            0f,
            max(width, height) * 0.85f,
            intArrayOf(
                LiquidGlassStyle.alpha(Color.WHITE, if (night) 0.10f else 0.20f),
                LiquidGlassStyle.alpha(Color.WHITE, 0f)
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        shadePaint.shader = LinearGradient(
            0f,
            height * 0.62f,
            0f,
            height,
            intArrayOf(
                Color.argb(0, 0, 0, 0),
                Color.argb(if (night) 44 else 16, 0, 0, 0)
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val drawableBounds = bounds
        if (drawableBounds.isEmpty) return

        val left = drawableBounds.left.toFloat()
        val top = drawableBounds.top.toFloat()
        val right = drawableBounds.right.toFloat()
        val bottom = drawableBounds.bottom.toFloat()
        val width = right - left
        val height = bottom - top
        val size = min(width, height)

        basePaint.alpha = drawableAlpha
        highlightPaint.alpha = drawableAlpha
        shadePaint.alpha = drawableAlpha

        canvas.drawRect(left, top, right, bottom, basePaint)
        canvas.drawRect(left, top, right, bottom, highlightPaint)

        blobs.forEach { blob ->
            drawBlob(canvas, blob, left, top, width, height, size)
        }

        canvas.drawRect(left, top, right, bottom, shadePaint)
    }

    private fun drawBlob(
        canvas: Canvas,
        blob: Blob,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        size: Float
    ) {
        val time = phase
        val angleX = (time * blob.cyclesX + blob.phaseX) * TWO_PI
        val angleY = (time * blob.cyclesY + blob.phaseY) * TWO_PI
        val angleRadius = (time + blob.phaseRadius) * TWO_PI

        val cx = left + width * (blob.centerX + blob.amplitudeX * sin(angleX).toFloat())
        val cy = top + height * (blob.centerY + blob.amplitudeY * cos(angleY).toFloat())
        val pulse = 1f + blob.radiusAmplitude * sin(angleRadius).toFloat()
        val radius = size * blob.radius * pulse
        val radiusX = radius
        val radiusY = radius * blob.stretch

        blob.matrix.reset()
        blob.matrix.postScale(radiusX, radiusY)
        blob.matrix.postRotate(time * blob.rotateCycles * 360f)
        blob.matrix.postTranslate(cx, cy)
        blob.shader.setLocalMatrix(blob.matrix)

        blobPaint.shader = blob.shader
        blobPaint.alpha = (blob.alpha * blobAlphaScale * drawableAlpha)
            .toInt()
            .coerceIn(0, 255)
        canvas.drawCircle(cx, cy, max(radiusX, radiusY), blobPaint)
    }

    override fun setAlpha(alpha: Int) {
        val value = alpha.coerceIn(0, 255)
        if (drawableAlpha != value) {
            drawableAlpha = value
            invalidateSelf()
        }
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        basePaint.colorFilter = colorFilter
        highlightPaint.colorFilter = colorFilter
        shadePaint.colorFilter = colorFilter
        blobPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun getColorFilter(): ColorFilter? = blobPaint.colorFilter

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private class Blob(
        color: Int,
        val alpha: Float,
        val centerX: Float,
        val centerY: Float,
        val amplitudeX: Float,
        val amplitudeY: Float,
        val radius: Float,
        val radiusAmplitude: Float,
        val phaseX: Float,
        val phaseY: Float,
        val phaseRadius: Float,
        val cyclesX: Int = 1,
        val cyclesY: Int = 1,
        val rotateCycles: Int = 1,
        val stretch: Float = 1f
    ) {
        val shader = RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(
                LiquidGlassStyle.alpha(color, 1f),
                LiquidGlassStyle.alpha(color, 0.62f),
                LiquidGlassStyle.alpha(color, 0f)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        val matrix = Matrix()
    }

    private companion object {
        const val LOOP_DURATION_MS = 24000L
        const val FRAME_INTERVAL_MS = 33L
        val TWO_PI = PI * 2
    }
}

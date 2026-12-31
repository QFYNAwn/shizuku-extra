package moe.shizuku.manager.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.max
import kotlin.math.sqrt

/**
 * A soft, slow moving light sweep above the Liquid Glass backdrop. It stays below the content so
 * glass cards and the navigation bar reveal it through their translucent fills.
 */
class LiquidGlassSheenView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val night = LiquidGlassStyle.isNight(context)
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val bandColors = if (night) {
        intArrayOf(
            Color.argb(0, 140, 220, 255),
            Color.argb(16, 140, 220, 255),
            Color.argb(64, 255, 255, 255),
            Color.argb(18, 255, 160, 225),
            Color.argb(0, 255, 160, 225)
        )
    } else {
        intArrayOf(
            Color.argb(0, 180, 230, 255),
            Color.argb(28, 180, 230, 255),
            Color.argb(82, 255, 255, 255),
            Color.argb(26, 255, 180, 235),
            Color.argb(0, 255, 180, 235)
        )
    }

    private var bandWidth = 0f
    private var diagonal = 0f
    private var phase = 0f
    private var lastInvalidation = 0L
    private var sheenEnabled = false
    private var active = false
    private var animator: ValueAnimator? = null

    init {
        setWillNotDraw(false)
    }

    fun setSheenEnabled(enabled: Boolean) {
        if (sheenEnabled == enabled) return
        sheenEnabled = enabled
        visibility = if (enabled) VISIBLE else GONE
        updateAnimation()
    }

    fun start() {
        active = true
        updateAnimation()
    }

    fun stop() {
        active = false
        updateAnimation()
    }

    private fun updateAnimation() {
        val shouldRun = active &&
            sheenEnabled &&
            isAttachedToWindow &&
            animationsEnabled()

        if (!shouldRun) {
            if (animator?.isStarted == true) {
                animator?.cancel()
            }
            if (phase != 0f) {
                phase = 0f
                invalidate()
            }
            return
        }

        if (animator?.isStarted == true) return

        val animation = animator ?: ValueAnimator.ofFloat(0f, 1f).apply {
            duration = LOOP_DURATION_MS
            interpolator = LinearInterpolator()
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            addUpdateListener { valueAnimator ->
                phase = valueAnimator.animatedValue as? Float ?: return@addUpdateListener
                val now = SystemClock.uptimeMillis()
                if (now - lastInvalidation >= FRAME_INTERVAL_MS) {
                    lastInvalidation = now
                    invalidate()
                }
            }
        }.also {
            animator = it
        }

        phase = 0f
        lastInvalidation = 0L
        animation.start()
        invalidate()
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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimation()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        updateAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val width = w.toFloat()
        val height = h.toFloat()
        bandWidth = max(width, height) * BAND_WIDTH_FRACTION
        diagonal = sqrt(width * width + height * height)
        bandPaint.shader = LinearGradient(
            -bandWidth / 2f,
            0f,
            bandWidth / 2f,
            0f,
            bandColors,
            BAND_POSITIONS,
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (!sheenEnabled || width <= 0 || height <= 0 || bandPaint.shader == null) return

        val width = width.toFloat()
        val height = height.toFloat()
        val margin = diagonal * TRAVEL_MARGIN + bandWidth
        val center = width / 2f - margin + (margin * 2f) * phase

        canvas.save()
        canvas.rotate(SHEEN_ANGLE, width / 2f, height / 2f)
        canvas.translate(center, 0f)
        canvas.drawRect(
            -bandWidth / 2f,
            -diagonal,
            bandWidth / 2f,
            height + diagonal,
            bandPaint
        )
        canvas.restore()
    }

    private companion object {
        const val LOOP_DURATION_MS = 10000L
        const val FRAME_INTERVAL_MS = 33L
        const val BAND_WIDTH_FRACTION = 0.50f
        const val SHEEN_ANGLE = -22f
        const val TRAVEL_MARGIN = 0.62f
        val BAND_POSITIONS = floatArrayOf(0f, 0.32f, 0.5f, 0.68f, 1f)
    }
}

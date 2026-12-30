package moe.shizuku.manager.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import androidx.core.graphics.ColorUtils
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import moe.shizuku.manager.app.ThemeBackground
import moe.shizuku.manager.app.ThemeHelper

class LiquidGlassCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialCardViewStyle
) : MaterialCardView(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val night = LiquidGlassStyle.isNight(context)
    private val hasBackgroundImage = ThemeBackground.hasBackground(context)
    private val rect = RectF()
    private val borderRect = RectF()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val hairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 0.8f
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.1f
    }

    init {
        setWillNotDraw(false)
        if (ThemeHelper.isLiquidGlassEnabled(context)) {
            setCardBackgroundColor(Color.TRANSPARENT)
        } else if (hasBackgroundImage) {
            val fallback = LiquidGlassStyle.color(
                context,
                android.R.attr.colorBackground,
                if (night) Color.BLACK else Color.WHITE
            )
            val surface = MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSurfaceContainer,
                fallback
            )
            setCardBackgroundColor(
                ColorUtils.setAlphaComponent(surface, if (night) 0xE6 else 0xE0)
            )
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            buildShaders(w, h)
        }
    }

    private fun buildShaders(w: Int, h: Int) {
        val width = w.toFloat()
        val height = h.toFloat()
        val fillTopAlpha = when {
            hasBackgroundImage -> if (night) 0.09f else 0.28f
            night -> 0.05f
            else -> 0.18f
        }
        val fillBottomAlpha = when {
            hasBackgroundImage -> if (night) 0.03f else 0.10f
            night -> 0.02f
            else -> 0.06f
        }

        fillPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            height,
            LiquidGlassStyle.alpha(Color.WHITE, fillTopAlpha),
            LiquidGlassStyle.alpha(Color.WHITE, fillBottomAlpha),
            Shader.TileMode.CLAMP
        )
        sheenPaint.shader = LinearGradient(
            0f,
            0f,
            width * 0.78f,
            height * 0.55f,
            LiquidGlassStyle.alpha(Color.WHITE, if (night) 0.05f else 0.10f),
            LiquidGlassStyle.alpha(Color.WHITE, 0f),
            Shader.TileMode.CLAMP
        )
        shadePaint.shader = LinearGradient(
            0f,
            height * 0.60f,
            0f,
            height,
            intArrayOf(
                Color.argb(0, 0, 0, 0),
                Color.argb(if (night) 18 else 6, 0, 0, 0)
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        borderPaint.shader = LinearGradient(
            0f,
            0f,
            width,
            height,
            intArrayOf(
                LiquidGlassStyle.alpha(Color.WHITE, if (night) 0.34f else 0.78f),
                LiquidGlassStyle.alpha(Color.WHITE, if (night) 0.04f else 0.16f),
                LiquidGlassStyle.alpha(Color.WHITE, if (night) 0.18f else 0.36f)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        hairlinePaint.color =
            if (night) Color.argb(12, 255, 255, 255) else Color.argb(14, 0, 0, 0)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!ThemeHelper.isLiquidGlassEnabled(context)) return
        if (width == 0 || height == 0) return
        if (fillPaint.shader == null) buildShaders(width, height)

        val corner = if (radius > 0f) radius else 28f * density
        rect.set(0f, 0f, width.toFloat(), height.toFloat())

        canvas.drawRoundRect(rect, corner, corner, fillPaint)
        canvas.drawRoundRect(rect, corner, corner, sheenPaint)
        canvas.drawRoundRect(rect, corner, corner, shadePaint)

        val inset = borderPaint.strokeWidth / 2f
        borderRect.set(inset, inset, width - inset, height - inset)
        val innerCorner = (corner - inset).coerceAtLeast(0f)
        canvas.drawRoundRect(borderRect, innerCorner, innerCorner, hairlinePaint)
        canvas.drawRoundRect(borderRect, innerCorner, innerCorner, borderPaint)
    }
}

package moe.shizuku.manager.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import moe.shizuku.manager.app.ThemeBackground
import kotlin.math.max
import kotlin.math.roundToInt

class LiquidGlassBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val hasBackgroundImage = ThemeBackground.getBitmap(context) != null
    private var useStaticBackdrop =
        hasBackgroundImage && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    private val blurRadius =
        (if (hasBackgroundImage) 10f else 18f) * resources.displayMetrics.density
    private var drawable: LiquidGlassBackgroundDrawable? = null
    private var blurEnabled = true
    private var refractionEnabled = true
    private var refractionEffect: LiquidGlassRefractionEffect? = null
    private var staticBackdrop: Bitmap? = null
    private var staticShaderPaint: Paint? = null
    private var staticFilterPaint: Paint? = null
    private val handler = Handler(Looper.getMainLooper())
    private var interactionPaused = false
    private val resumeAfterInteraction = Runnable {
        interactionPaused = false
        drawable?.start()
    }

    fun setGlassEnabled(enabled: Boolean) {
        if (!enabled) {
            clear()
            return
        }

        if (useStaticBackdrop) {
            prepareStaticBackdrop()
            if (drawable == null) {
                drawable = LiquidGlassBackgroundDrawable(context)
            }
            if (width > 0 && height > 0 && staticBackdrop == null) {
                rebuildStaticBackdrop()
            }
            visibility = VISIBLE
            invalidate()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            layerType != LAYER_TYPE_HARDWARE
        ) {
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }
        if (drawable == null) {
            val backgroundDrawable = LiquidGlassBackgroundDrawable(context)
            drawable = backgroundDrawable
            background = backgroundDrawable
            applyRenderEffect()
        }
        visibility = VISIBLE
    }

    fun setBlurEnabled(enabled: Boolean) {
        if (blurEnabled == enabled) return
        blurEnabled = enabled
        if (drawable == null) return
        if (useStaticBackdrop) {
            rebuildStaticBackdrop()
        } else {
            applyRenderEffect()
        }
    }

    fun setRefractionEnabled(enabled: Boolean) {
        if (refractionEnabled == enabled) return
        refractionEnabled = enabled
        if (drawable == null) return
        if (useStaticBackdrop) {
            updateStaticPaints()
            invalidate()
        } else {
            applyRenderEffect()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (drawable == null || w <= 0 || h <= 0) return
        if (useStaticBackdrop) {
            rebuildStaticBackdrop()
        } else {
            applyRenderEffect()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (!useStaticBackdrop) {
            super.onDraw(canvas)
            return
        }

        val backdrop = staticBackdrop ?: return
        val shaderPaint = staticShaderPaint
        if (shaderPaint != null) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shaderPaint)
            return
        }
        val filterPaint = staticFilterPaint ?: return
        canvas.drawBitmap(backdrop, 0f, 0f, filterPaint)
    }

    fun start() {
        handler.removeCallbacks(resumeAfterInteraction)
        interactionPaused = false
        if (!hasBackgroundImage) {
            drawable?.start()
        }
    }

    fun stop() {
        handler.removeCallbacks(resumeAfterInteraction)
        interactionPaused = false
        if (!hasBackgroundImage) {
            drawable?.stop()
        }
    }

    fun pauseAnimationTemporarily(durationMs: Long) {
        if (hasBackgroundImage) return
        val current = drawable ?: return
        if (!interactionPaused) {
            interactionPaused = true
            current.stop()
        }
        handler.removeCallbacks(resumeAfterInteraction)
        handler.postDelayed(resumeAfterInteraction, durationMs)
    }

    fun release() {
        handler.removeCallbacks(resumeAfterInteraction)
        interactionPaused = false
        clear()
    }

    private fun clear() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(null)
            if (layerType != LAYER_TYPE_NONE) {
                setLayerType(LAYER_TYPE_NONE, null)
            }
        }
        background = null
        visibility = GONE
        drawable?.release()
        drawable = null
        clearStaticBackdrop()
    }

    /**
     * With a custom background image the backdrop is completely static, so we can pre-render the
     * blurred image and apply the refraction shader directly on the Canvas. Keeping a RenderEffect
     * on this view is unnecessary in that case, and on some devices its partial redraws could show
     * an unprocessed rectangle when the content above invalidates.
     */
    private fun prepareStaticBackdrop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(null)
            if (layerType != LAYER_TYPE_NONE) {
                setLayerType(LAYER_TYPE_NONE, null)
            }
        }
        background = null
    }

    private fun rebuildStaticBackdrop() {
        val w = width
        val h = height
        val currentDrawable = drawable
        if (w <= 0 || h <= 0 || currentDrawable == null) return

        clearStaticBackdrop()

        val scale = if (blurEnabled) 0.5f else 1f
        val sourceWidth = max(1, (w * scale).roundToInt())
        val sourceHeight = max(1, (h * scale).roundToInt())
        try {
            val source = Bitmap.createBitmap(sourceWidth, sourceHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(source)
            currentDrawable.setBounds(0, 0, sourceWidth, sourceHeight)
            currentDrawable.draw(canvas)

            var backdrop = source
            if (blurEnabled) {
                val sigma = (blurRadius * 0.57735f + 0.5f) * (sourceWidth.toFloat() / w)
                boxBlur(source, max(1, (sigma - 0.5f).roundToInt()))
                val scaled = Bitmap.createScaledBitmap(source, w, h, true)
                if (scaled !== source) {
                    backdrop = scaled
                    source.recycle()
                }
            }

            staticBackdrop = backdrop
            updateStaticPaints()
            invalidate()
        } catch (_: Throwable) {
            fallbackToRenderEffect()
        }
    }

    private fun fallbackToRenderEffect() {
        clearStaticBackdrop()
        useStaticBackdrop = false
        val backgroundDrawable = drawable ?: return
        background = backgroundDrawable
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            layerType != LAYER_TYPE_HARDWARE
        ) {
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }
        applyRenderEffect()
    }

    private fun updateStaticPaints() {
        val backdrop = staticBackdrop
        staticShaderPaint = null
        staticFilterPaint = null
        if (backdrop == null) return

        staticFilterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(
                ColorMatrix().apply { setSaturation(SATURATION) }
            )
            isFilterBitmap = true
        }

        if (refractionEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val helper = refractionEffect ?: LiquidGlassRefractionEffect().also {
                refractionEffect = it
            }
            val shader = helper.createShader(
                width,
                height,
                resources.displayMetrics.density,
                SATURATION
            )
            if (shader != null) {
                try {
                    shader.setInputShader(
                        "content",
                        BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    )
                    staticShaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                        this.shader = shader
                        isFilterBitmap = true
                    }
                } catch (_: Throwable) {
                    staticShaderPaint = null
                }
            }
        }
    }

    private fun clearStaticBackdrop() {
        staticShaderPaint = null
        staticFilterPaint = null
        staticBackdrop?.recycle()
        staticBackdrop = null
        if (useStaticBackdrop) {
            // The RuntimeShader keeps a child shader reference to the recycled bitmap.
            refractionEffect = null
        }
    }

    private fun applyRenderEffect() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

        val saturation = RenderEffect.createColorFilterEffect(
            ColorMatrixColorFilter(
                ColorMatrix().apply { setSaturation(SATURATION) }
            )
        )
        val blur = if (blurEnabled) {
            RenderEffect.createBlurEffect(
                blurRadius,
                blurRadius,
                Shader.TileMode.CLAMP
            )
        } else {
            null
        }

        val refraction = if (refractionEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val helper = refractionEffect ?: LiquidGlassRefractionEffect().also {
                refractionEffect = it
            }
            helper.create(width, height, resources.displayMetrics.density, SATURATION)
        } else {
            null
        }

        val effect = when {
            refraction != null -> {
                if (blur != null) {
                    // The refraction shader applies saturation itself, avoiding an extra
                    // full-screen RenderEffect pass between the blur and refraction.
                    RenderEffect.createChainEffect(refraction, blur)
                } else {
                    refraction
                }
            }
            blur != null -> {
                RenderEffect.createChainEffect(saturation, blur)
            }
            else -> saturation
        }
        setRenderEffect(effect)
    }

    private fun boxBlur(bitmap: Bitmap, radius: Int) {
        if (radius <= 0) return
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1) return

        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        repeat(3) {
            boxBlurHorizontal(pixels, temp, w, h, radius)
            boxBlurVertical(temp, pixels, w, h, radius)
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val diameter = radius * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (i in -radius..radius) {
                val c = src[row + i.coerceIn(0, w - 1)]
                sumA += (c ushr 24) and 0xFF
                sumR += (c shr 16) and 0xFF
                sumG += (c shr 8) and 0xFF
                sumB += c and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = ((sumA / diameter) shl 24) or
                    ((sumR / diameter) shl 16) or
                    ((sumG / diameter) shl 8) or
                    (sumB / diameter)

                val remove = src[row + (x - radius).coerceIn(0, w - 1)]
                val add = src[row + (x + radius + 1).coerceIn(0, w - 1)]
                sumA += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
                sumR += ((add shr 16) and 0xFF) - ((remove shr 16) and 0xFF)
                sumG += ((add shr 8) and 0xFF) - ((remove shr 8) and 0xFF)
                sumB += (add and 0xFF) - (remove and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val diameter = radius * 2 + 1
        for (x in 0 until w) {
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (i in -radius..radius) {
                val c = src[i.coerceIn(0, h - 1) * w + x]
                sumA += (c ushr 24) and 0xFF
                sumR += (c shr 16) and 0xFF
                sumG += (c shr 8) and 0xFF
                sumB += c and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((sumA / diameter) shl 24) or
                    ((sumR / diameter) shl 16) or
                    ((sumG / diameter) shl 8) or
                    (sumB / diameter)

                val remove = src[(y - radius).coerceIn(0, h - 1) * w + x]
                val add = src[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                sumA += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
                sumR += ((add shr 16) and 0xFF) - ((remove shr 16) and 0xFF)
                sumG += ((add shr 8) and 0xFF) - ((remove shr 8) and 0xFF)
                sumB += (add and 0xFF) - (remove and 0xFF)
            }
        }
    }

    private companion object {
        const val SATURATION = 1.45f
    }
}

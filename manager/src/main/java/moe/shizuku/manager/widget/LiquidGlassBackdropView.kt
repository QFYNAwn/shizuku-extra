package moe.shizuku.manager.widget

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import moe.shizuku.manager.app.ThemeBackground

class LiquidGlassBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val blurRadius =
        (if (ThemeBackground.hasBackground(context)) 10f else 18f) * resources.displayMetrics.density
    private var drawable: LiquidGlassBackgroundDrawable? = null
    private var blurEnabled = true
    private var refractionEnabled = true
    private var refractionEffect: LiquidGlassRefractionEffect? = null
    private val handler = Handler(Looper.getMainLooper())
    private var interactionPaused = false
    private val resumeAfterInteraction = Runnable {
        interactionPaused = false
        drawable?.start()
    }

    fun setGlassEnabled(enabled: Boolean) {
        if (enabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                layerType != LAYER_TYPE_HARDWARE
            ) {
                // Keep the blur/refraction stack in its own layer so redraws of the content above
                // cannot leave a partially processed tile of the animated backdrop.
                setLayerType(LAYER_TYPE_HARDWARE, null)
            }
            if (drawable == null) {
                val backgroundDrawable = LiquidGlassBackgroundDrawable(context)
                drawable = backgroundDrawable
                background = backgroundDrawable
                applyRenderEffect()
            }
            visibility = VISIBLE
        } else {
            clear()
        }
    }

    fun setBlurEnabled(enabled: Boolean) {
        if (blurEnabled == enabled) return
        blurEnabled = enabled
        if (drawable != null) {
            applyRenderEffect()
        }
    }

    fun setRefractionEnabled(enabled: Boolean) {
        if (refractionEnabled == enabled) return
        refractionEnabled = enabled
        if (drawable != null) {
            applyRenderEffect()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (drawable != null && w > 0 && h > 0) {
            applyRenderEffect()
        }
    }

    fun start() {
        handler.removeCallbacks(resumeAfterInteraction)
        interactionPaused = false
        drawable?.start()
    }

    fun stop() {
        handler.removeCallbacks(resumeAfterInteraction)
        interactionPaused = false
        drawable?.stop()
    }

    fun pauseAnimationTemporarily(durationMs: Long) {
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

    private companion object {
        const val SATURATION = 1.45f
    }
}

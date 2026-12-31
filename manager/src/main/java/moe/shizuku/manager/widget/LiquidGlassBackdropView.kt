package moe.shizuku.manager.widget

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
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

    fun setGlassEnabled(enabled: Boolean) {
        if (enabled) {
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
        drawable?.start()
    }

    fun stop() {
        drawable?.stop()
    }

    fun release() {
        clear()
    }

    private fun clear() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(null)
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
                ColorMatrix().apply { setSaturation(1.45f) }
            )
        )
        var effect = if (blurEnabled) {
            RenderEffect.createChainEffect(
                saturation,
                RenderEffect.createBlurEffect(
                    blurRadius,
                    blurRadius,
                    Shader.TileMode.CLAMP
                )
            )
        } else {
            saturation
        }

        if (refractionEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val helper = refractionEffect ?: LiquidGlassRefractionEffect().also {
                refractionEffect = it
            }
            helper.create(width, height, resources.displayMetrics.density)?.let { refraction ->
                effect = RenderEffect.createChainEffect(refraction, effect)
            }
        }
        setRenderEffect(effect)
    }
}

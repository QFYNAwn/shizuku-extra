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
        if (!blurEnabled) {
            setRenderEffect(saturation)
            return
        }

        val blur = RenderEffect.createBlurEffect(
            blurRadius,
            blurRadius,
            Shader.TileMode.CLAMP
        )
        setRenderEffect(RenderEffect.createChainEffect(saturation, blur))
    }
}

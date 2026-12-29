package moe.shizuku.manager.widget

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import rikka.core.util.ResourceUtils

internal object LiquidGlassStyle {

    fun isNight(context: Context): Boolean =
        ResourceUtils.isNightMode(context.resources.configuration)

    fun color(context: Context, attr: Int, fallback: Int): Int =
        MaterialColors.getColor(context, attr, fallback)

    fun alpha(color: Int, alpha: Float): Int = Color.argb(
        (alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt(),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    fun blend(from: Int, to: Int, ratio: Float): Int =
        ColorUtils.blendARGB(from, to, ratio.coerceIn(0f, 1f))

    fun makeVisible(color: Int, background: Int, night: Boolean): Int {
        val backgroundLuminance = ColorUtils.calculateLuminance(background)
        val colorLuminance = ColorUtils.calculateLuminance(color)
        if (kotlin.math.abs(colorLuminance - backgroundLuminance) < 0.08f) {
            return blend(color, if (night) Color.WHITE else Color.BLACK, 0.25f)
        }
        return color
    }
}

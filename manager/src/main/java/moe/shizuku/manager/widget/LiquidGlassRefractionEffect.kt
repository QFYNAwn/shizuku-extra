package moe.shizuku.manager.widget

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * A quiet, liquid-like lens distortion for the Liquid Glass backdrop. The content uniform is
 * the already blurred/saturated backdrop; R and B are sampled slightly apart for a subtle
 * chromatic fringe.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class LiquidGlassRefractionEffect {

    private val shader: RuntimeShader? = try {
        RuntimeShader(SHADER)
    } catch (_: Throwable) {
        null
    }

    fun createShader(
        width: Int,
        height: Int,
        density: Float,
        saturation: Float
    ): RuntimeShader? {
        val shader = shader ?: return null
        if (width <= 0 || height <= 0) return null

        return try {
            shader.setFloatUniform("resolution", width.toFloat(), height.toFloat())
            shader.setFloatUniform("density", density)
            shader.setFloatUniform("saturation", saturation)
            shader
        } catch (_: Throwable) {
            null
        }
    }

    fun create(width: Int, height: Int, density: Float, saturation: Float): RenderEffect? {
        val shader = createShader(width, height, density, saturation) ?: return null
        return try {
            RenderEffect.createRuntimeShaderEffect(shader, "content")
        } catch (_: Throwable) {
            null
        }
    }

    private companion object {
        val SHADER = """
            uniform shader content;
            uniform float2 resolution;
            uniform float density;
            uniform float saturation;

            half3 applySaturation(half3 color) {
                half luma = dot(color, half3(0.213, 0.715, 0.072));
                return mix(half3(luma), color, half(saturation));
            }

            half4 main(float2 coord) {
                float2 size = float2(max(resolution.x, 1.0), max(resolution.y, 1.0));
                float2 uv = coord / size;
                float x = uv.x * 6.2831853;
                float y = uv.y * 6.2831853;

                float waveX = sin(y * 1.35 + sin(x * 1.7) * 1.15)
                    + 0.35 * sin(y * 2.8 - x * 1.9);
                float waveY = cos(x * 1.25 + sin(y * 1.2) * 1.2)
                    + 0.35 * cos(x * 2.5 + y * 1.65);
                float2 offset = float2(waveX, waveY) * (20.0 * density);
                float2 maxCoord = size - float2(1.0);
                float2 p = clamp(coord + offset, float2(0.0), maxCoord);
                float2 fringe = offset * 0.22;

                half4 center = content.eval(p);
                half3 centerColor = applySaturation(center.rgb);
                half3 redColor = applySaturation(
                    content.eval(clamp(p + fringe, float2(0.0), maxCoord)).rgb
                );
                half3 blueColor = applySaturation(
                    content.eval(clamp(p - fringe, float2(0.0), maxCoord)).rgb
                );
                return half4(redColor.r, centerColor.g, blueColor.b, center.a);
            }
        """.trimIndent()
    }
}

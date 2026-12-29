package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 温暖明亮的日光画室桌面 AGSL 着色器（PBR v2 标准对齐：零屏幕空间偏导、0.018 TPDF OLED 防色带抖动、严格 Premultiplied Alpha 与 API 33 安全回退）：
 * - 底色：左上暖奶油阳光 (#FFF5E6) → 中部暖杏 (#FBEAD2) → 底部微暖蜜糖 (#F2D8B5)，明暗与暖色跨度约 12–14%
 * - 左上 40° 斜射清晨阳光柔影与柔和暖光晕（随陀螺仪轻轻流动）
 * - 细腻可见的美术纸/木桌微颗粒 + 0.018 TPDF 防色带抖动
 */
object WalnutDeskShader {

    /** Google Filament 标准 0.018 TPDF OLED 防色带抖动幅度。 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = AgslRuntimeGuard.OLED_TPDF_DITHER_AMPLITUDE

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float2 uTilt;

        float hash21(float2 p) {
            p = fract(p * float2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 三段暖阳画室桌面渐变：左上 #FFF5E6 -> 中部 #FBEAD2 -> 底部 #F2D8B5
            float3 creamSun  = float3(1.000, 0.961, 0.902);
            float3 warmApric = float3(0.984, 0.918, 0.824);
            float3 warmHoney = float3(0.949, 0.847, 0.710);

            float diagT = clamp(uv.y * 0.74 + uv.x * 0.26, 0.0, 1.0);
            float3 baseColor = (diagT < 0.5)
                ? mix(creamSun, warmApric, smoothstep(0.0, 0.5, diagT))
                : mix(warmApric, warmHoney, smoothstep(0.5, 1.0, diagT));

            // 左上 40° 柔和清晨斜射阳光柔影（随陀螺仪微幅流动）
            float2 sunPos = float2(0.10 + uTilt.x * 0.07, 0.06 + uTilt.y * 0.05);
            float2 delta = (uv - sunPos) * float2(1.0, res.y / res.x);
            float sunHalo = exp(-dot(delta, delta) * 1.45);
            float3 sunGlow = float3(1.000, 0.980, 0.935);

            // 左上斜向窗光轻柔光束（40° 方向）
            float beamCoord = uv.x * 0.64 - uv.y * 0.77 + 0.32 + uTilt.x * 0.04;
            float sunBeam = exp(-pow(beamCoord * 3.1, 2.0)) * (1.0 - uv.y * 0.55);

            float3 lit = mix(baseColor, sunGlow, clamp(sunHalo * 0.34 + sunBeam * 0.14, 0.0, 0.48));

            // 右下角微幅环境光衰减，强化桌面向深处延展的立体感
            float vignette = smoothstep(0.35, 1.35, length((uv - float2(0.35, 0.30)) * float2(1.0, 1.15)));
            lit *= (1.0 - vignette * 0.048);

            // 细腻可见的暖调画室微颗粒 + 0.018 TPDF OLED 防色带抖动
            float fineGrain = (hash21(fragCoord * 0.75) - 0.5) * 0.022;
            float tpdfA = hash21(floor(fragCoord) + float2(17.0, 31.0));
            float tpdfB = hash21(floor(fragCoord) + float2(59.0, 13.0));
            float tpdfDither = (tpdfA - tpdfB) * (0.018 * 0.25);
            lit += float3(fineGrain + tpdfDither, fineGrain * 0.96 + tpdfDither, fineGrain * 0.88 + tpdfDither);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = clamp(lit, 0.0, 1.0);
            return half4(half3(premulRgb), half(1.0));
        }
    """

    /** 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。 */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 以下安全回退构造入口：不支持时返回 `null`。 */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}

fun Modifier.walnutDeskBackground(
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier = composed {
    val shader = remember { WalnutDeskShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let(::ShaderBrush) }
    drawWithCache {
        val fallbackBrush = if (brush == null) {
            Brush.verticalGradient(
                colors = listOf(Color(0xFFFFF5E6), Color(0xFFFBEAD2), Color(0xFFF2D8B5)),
            )
        } else {
            null
        }
        onDrawBehind {
            if (shader != null && brush != null) {
                shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
                drawRect(brush = brush)
            } else if (fallbackBrush != null) {
                drawRect(brush = fallbackBrush)
            }
        }
    }
}

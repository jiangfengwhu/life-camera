package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 温暖明亮的日光画室桌面 AGSL 着色器：
 * - 底色：左上暖奶油阳光 (#FFF5E6) → 中部暖杏 (#FBEAD2) → 底部微暖蜜糖 (#F2D8B5)，明暗与暖色跨度约 12–14%
 * - 左上 40° 斜射清晨阳光柔影与柔和暖光晕（随陀螺仪轻轻流动）
 * - 细腻可见的美术纸/木桌微颗粒，让白色相纸与 3D 硬件托盘弹出强烈立体层次
 */
object WalnutDeskShader {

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

            // 细腻可见的暖调画室微颗粒
            float fineGrain = (hash21(fragCoord * 0.75) - 0.5) * 0.022;
            lit += float3(fineGrain, fineGrain * 0.96, fineGrain * 0.88);

            return half4(half3(clamp(lit, 0.0, 1.0)), half(1.0));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

fun Modifier.walnutDeskBackground(
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier = composed {
    val shader = remember { WalnutDeskShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        drawRect(brush = brush)
    }
}

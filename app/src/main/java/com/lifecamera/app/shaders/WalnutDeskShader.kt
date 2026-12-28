package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 极净暖瓷画廊工作台 AGSL 着色器：
 * - 底色：极净暖瓷白 (#FAF8F4) 到微暖亚麻 (#F3EFE8) 的极柔顺大尺度过渡
 * - 左上角极克制的清晨暖杏阳光晕（随陀螺仪轻轻流动）
 * - 极细腻（< 1.5% 强度）的高级美术纸微噪点，零竖条纹、零污渍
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

            // 极净暖瓷白 (#FAF8F4) -> 微暖亚麻 (#F3EFE8) 柔顺大尺度自然过渡
            float3 porcelainWhite = float3(0.980, 0.973, 0.957);
            float3 warmLinen      = float3(0.953, 0.937, 0.910);
            float gradT = smoothstep(0.0, 1.0, uv.y * 0.78 + uv.x * 0.22);
            float3 baseColor = mix(porcelainWhite, warmLinen, gradT);

            // 左上角极克制的清晨暖杏阳光晕（rgba(255, 224, 185, 0.22)，随陀螺仪轻轻流动）
            float2 sunPos = float2(0.14 + uTilt.x * 0.08, 0.08 + uTilt.y * 0.06);
            float2 delta = (uv - sunPos) * float2(1.0, res.y / res.x);
            float distSq = dot(delta, delta);
            float sunHalo = exp(-distSq * 1.95);
            float3 morningApricot = float3(1.000, 0.878, 0.725);

            float3 lit = mix(baseColor, morningApricot, sunHalo * 0.22);

            // 极细腻（< 1.5% 强度）的高级美术纸微噪点
            float finePaperGrain = (hash21(fragCoord * 0.83) - 0.5) * 0.012;
            lit += float3(finePaperGrain);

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

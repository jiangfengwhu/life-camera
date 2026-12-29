package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 程序化 AGSL 日光奶油白画册纸着色器：
 * - 多向棉质短纤维纹理（水平与斜向交织）
 * - 响应日光方向与陀螺仪的微凹凸纸张颗粒（micro-tooth）
 * - 四周轻压痕（deboss）与柔光倒角边沿
 */
object PaperFiberShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float2 uTilt;
        uniform float uWarmth;
        uniform float uDeboss;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        float valueNoise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float paperHeight(float2 fragCoord, float2 uv) {
            // 细密横向与斜向棉纸纤维交织
            float hFiber = valueNoise(float2(fragCoord.x * 0.14, fragCoord.y * 0.72));
            float2 rot = float2(
                fragCoord.x * 0.78 - fragCoord.y * 0.62,
                fragCoord.x * 0.62 + fragCoord.y * 0.78
            );
            float dFiber = valueNoise(float2(rot.x * 0.48, rot.y * 0.16));
            // 纸浆微起伏与细颗粒
            float pulp = valueNoise(uv * float2(16.0, 22.0));
            float tooth = hash21(floor(fragCoord * 0.85));
            return hFiber * 0.36 + dFiber * 0.30 + pulp * 0.22 + tooth * 0.12;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            float h = paperHeight(fragCoord, uv);
            float hx = paperHeight(fragCoord + float2(1.6, 0.0), uv);
            float hy = paperHeight(fragCoord + float2(0.0, 1.6), uv);

            // 纸面微凹凸法线 + 左上角暖钨丝台灯方向（随陀螺仪微动）
            float3 normal = normalize(float3((h - hx) * 1.45, (h - hy) * 1.45, 1.0));
            float3 lightDir = normalize(float3(
                -0.42 + uTilt.x * 0.38,
                -0.52 + uTilt.y * 0.38,
                1.0
            ));
            float ndotl = clamp(dot(normal, lightDir), 0.0, 1.0);

            // 清透日光奶油白画册纸基色（轻盈不发黄）
            float3 cottonCrisp = float3(0.988, 0.984, 0.976);
            float3 cottonWarm  = float3(0.976, 0.968, 0.954);
            float3 baseColor = mix(cottonCrisp, cottonWarm, clamp(uWarmth, 0.0, 1.0));

            // 细腻纸面纤维起伏
            float fiberMod = (h - 0.5) * 0.026;
            float3 col = baseColor * (0.965 + 0.045 * ndotl) + float3(fiberMod, fiberMod * 0.98, fiberMod * 0.96);

            // 纸张边缘轻压痕（deboss）与柔光收边
            float debossAmt = clamp(uDeboss, 0.0, 1.0);
            float edgePx = min(min(fragCoord.x, res.x - fragCoord.x), min(fragCoord.y, res.y - fragCoord.y));
            float insetTrough = exp(-pow((edgePx - 9.0) * 0.22, 2.0)) * 0.018 * debossAmt;
            float outerRimShade = smoothstep(7.0, 0.0, edgePx) * 0.028 * debossAmt;
            float topLeftCatch = (smoothstep(6.0, 0.0, fragCoord.y) + smoothstep(6.0, 0.0, fragCoord.x)) * 0.018 * debossAmt;
            float bottomRightShade = (smoothstep(6.0, 0.0, res.y - fragCoord.y) + smoothstep(6.0, 0.0, res.x - fragCoord.x)) * 0.020 * debossAmt;

            col -= float3(insetTrough + outerRimShade + bottomRightShade);
            col += float3(topLeftCatch);

            // 左上角清透日光晕
            float2 lampPos = float2(0.18 + uTilt.x * 0.06, 0.12 + uTilt.y * 0.06);
            float lampDist = length(uv - lampPos);
            col += float3(0.016, 0.015, 0.012) * exp(-lampDist * lampDist * 2.2);

            return half4(half3(clamp(col, 0.0, 1.0)), half(1.0));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 为相纸边框、相纸背面与手记折卡应用 AGSL 无酸棉纸质感。
 */
fun Modifier.cottonPaperBackground(
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    warmth: Float = 0.45f,
    deboss: Float = 1f,
): Modifier = composed {
    val shader = remember { PaperFiberShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        shader.setFloatUniform("uWarmth", warmth.coerceIn(0f, 1f))
        shader.setFloatUniform("uDeboss", deboss.coerceIn(0f, 1f))
        drawRect(brush = brush)
    }
}

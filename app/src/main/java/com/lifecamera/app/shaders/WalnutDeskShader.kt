package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 阳光画室工作台 AGSL 着色器：
 * 暖奶油白 / 阳光象牙 / 浅蜜糖枫木桌面纹理 + 左上方斜射清晨暖阳金桃色柔和光束（sunlight caustic glow）+ 细腻纸尘质感。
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

        float fbm(float2 p) {
            float v = 0.0;
            float amp = 0.5;
            for (int i = 0; i < 4; i++) {
                v += amp * valueNoise(p);
                p = p * 2.03 + float2(13.7, 7.1);
                amp *= 0.5;
            }
            return v;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 温润细腻的浅蜜糖枫木 / 奶油画室木纹
            float2 grainUv = float2(uv.x * 11.0, uv.y * 1.9);
            float warp = fbm(grainUv * 0.58 + float2(1.4, 2.7));
            float rings = sin((uv.x * 18.0 + warp * 4.2) * 3.14159);
            float fiber = valueNoise(float2(uv.x * 84.0, uv.y * 12.0));
            float woodPattern = clamp(0.5 + 0.28 * rings + 0.14 * (fiber - 0.5), 0.0, 1.0);

            // 明亮暖奶油白 (#FFF8EE) -> 阳光象牙 (#FCEFD9) -> 浅杏仁木 (#F4E3C9)
            float3 studioCream = float3(1.000, 0.973, 0.933);
            float3 sunlitIvory = float3(0.988, 0.937, 0.851);
            float3 almondWood  = float3(0.957, 0.890, 0.788);

            float3 baseColor = mix(almondWood, sunlitIvory, smoothstep(0.08, 0.85, woodPattern));
            baseColor = mix(baseColor, studioCream, 0.42 + 0.22 * (1.0 - uv.y));

            // 左上方斜射的清晨暖阳金桃色柔和光束（随陀螺仪微微流动）
            float2 sunPos = float2(0.12 + uTilt.x * 0.07, 0.06 + uTilt.y * 0.05);
            float2 delta = (uv - sunPos) * float2(1.0, res.y / res.x);
            float dist = length(delta);
            float sunGlow = exp(-dist * dist * 1.45);

            // 斜向窗棂柔光条纹（sunlight caustic glow）
            float diagCoord = uv.x * 0.72 + uv.y * 0.48 - uTilt.x * 0.04;
            float causticBand = 0.5 + 0.5 * sin(diagCoord * 11.0 + warp * 1.6);
            float caustic = smoothstep(0.35, 0.95, causticBand) * exp(-dist * 1.35);

            float3 peachSun = float3(1.000, 0.885, 0.765);
            float3 warmGold = float3(1.000, 0.945, 0.820);

            float3 lit = mix(baseColor, warmGold, sunGlow * 0.34);
            lit += peachSun * caustic * 0.075;

            // 底部略微沉淀的暖杏仁木质感，轻盈通透无压抑暗角
            float bottomWarmth = smoothstep(0.45, 1.0, uv.y) * 0.032;
            lit -= float3(bottomWarmth * 0.4, bottomWarmth * 0.75, bottomWarmth * 1.15);

            // 细腻画室纸尘微颗粒
            float microDust = (hash21(fragCoord * 0.71) - 0.5) * 0.015;
            lit += float3(microDust);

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

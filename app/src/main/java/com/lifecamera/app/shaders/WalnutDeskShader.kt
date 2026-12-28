package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * AGSL shader for the walnut workbench surface with top-left tungsten desk lamp falloff
 * and subtle organic micro-grain.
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

            // Elongated vertical walnut wood fibers with organic cathedral wave
            float2 grainUv = float2(uv.x * 16.0, uv.y * 2.4);
            float warp = fbm(grainUv * 0.65 + float2(1.7, 3.1));
            float rings = sin((uv.x * 28.0 + warp * 5.8) * 3.14159);
            float fiber = valueNoise(float2(uv.x * 110.0, uv.y * 14.0));
            float woodPattern = clamp(0.5 + 0.34 * rings + 0.16 * (fiber - 0.5), 0.0, 1.0);

            // Deep dark walnut palette
            float3 darkWalnut = float3(0.082, 0.055, 0.039);
            float3 midWalnut  = float3(0.165, 0.112, 0.078);
            float3 warmWalnut = float3(0.245, 0.168, 0.112);
            float3 baseColor = mix(darkWalnut, midWalnut, woodPattern);
            baseColor = mix(baseColor, warmWalnut, smoothstep(0.68, 0.98, woodPattern) * 0.45);

            // Top-left tungsten desk lamp falloff (subtly shifts with device tilt)
            float2 lampPos = float2(0.14 + uTilt.x * 0.05, 0.08 + uTilt.y * 0.04);
            float2 delta = (uv - lampPos) * float2(1.0, res.y / res.x);
            float dist = length(delta);
            float lampFalloff = 1.0 / (1.0 + dist * dist * 2.8);
            float3 tungsten = float3(1.0, 0.78, 0.50);

            // Soft directional wood sheen under tungsten lamp
            float sheen = pow(clamp(1.0 - dist * 0.75, 0.0, 1.0), 2.4) * (0.3 + 0.7 * fiber);
            float3 lit = baseColor * (0.48 + 0.92 * lampFalloff) + tungsten * lampFalloff * 0.13 + tungsten * sheen * 0.035;

            // Gentle corner vignette for tabletop depth
            float2 centered = uv - float2(0.5, 0.5);
            float vignette = 1.0 - dot(centered, centered) * 0.65;
            lit *= clamp(vignette, 0.45, 1.0);

            // Fine organic micro-grain
            float microGrain = (hash21(fragCoord * 0.73) - 0.5) * 0.022;
            lit += float3(microGrain);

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

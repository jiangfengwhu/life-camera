package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

enum class MetalFinish(val modeValue: Float) {
    GUNMETAL_TITANIUM(0f),
    OBSIDIAN_STEEL(1f),
    ANTIQUE_BRASS(2f),
}

/**
 * AGSL shader for anisotropic brushed gunmetal titanium, obsidian steel, and antique brass.
 * Responds dynamically to wheel scroll offset and tilt angle.
 */
object BrushedMetalShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uMetalMode;
        uniform float uLightOffset;
        uniform float2 uTilt;

        float hash12(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // Fine anisotropic brushed streaks along horizontal axis
            float rowNoise = hash12(float2(floor(fragCoord.y * 0.85), 11.7));
            float fineStreak = hash12(float2(floor(fragCoord.x * 0.08 + uLightOffset * 20.0), floor(fragCoord.y * 0.9)));
            float brushed = mix(rowNoise, fineStreak, 0.35) - 0.5;

            // Base palette by metal mode: 0 = Gunmetal Titanium, 1 = Obsidian Steel, 2 = Antique Brass
            float3 titaniumDark  = float3(0.14, 0.15, 0.17);
            float3 titaniumLight = float3(0.32, 0.34, 0.38);

            float3 obsidianDark  = float3(0.075, 0.078, 0.086);
            float3 obsidianLight = float3(0.18, 0.19, 0.21);

            float3 brassDark     = float3(0.35, 0.25, 0.11);
            float3 brassLight    = float3(0.76, 0.59, 0.31);

            float3 darkCol  = mix(titaniumDark, obsidianDark, clamp(uMetalMode, 0.0, 1.0));
            float3 lightCol = mix(titaniumLight, obsidianLight, clamp(uMetalMode, 0.0, 1.0));
            float brassWeight = smoothstep(1.2, 1.9, uMetalMode);
            darkCol  = mix(darkCol, brassDark, brassWeight);
            lightCol = mix(lightCol, brassLight, brassWeight);

            // Moving anisotropic specular band driven by scroll & tilt
            float sweepCenter = fract(0.38 + uLightOffset * 0.22 + uTilt.x * 0.25);
            float bandDist = abs(uv.x - sweepCenter);
            float primarySpec = exp(-bandDist * bandDist * 18.0);
            float secondarySpec = exp(-pow(uv.x - (1.0 - sweepCenter * 0.8), 2.0) * 10.0) * 0.45;

            // Subtle vertical bevel shading
            float bevel = 0.82 + 0.18 * sin(uv.y * 3.14159);
            float3 color = mix(darkCol, lightCol, clamp(0.28 + primarySpec * 0.65 + secondarySpec, 0.0, 1.0));
            color *= bevel;

            // Brushed grain modulation
            color += float3(brushed * (0.065 + primarySpec * 0.05));

            // Crisp top rim catch-light
            float topRim = smoothstep(0.06, 0.0, uv.y) * 0.16;
            color += lightCol * topRim;

            return half4(half3(clamp(color, 0.0, 1.0)), half(1.0));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

fun Modifier.brushedMetalBackground(
    finish: MetalFinish,
    lightOffset: Float = 0f,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier = composed {
    val shader = remember { BrushedMetalShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uMetalMode", finish.modeValue)
        shader.setFloatUniform("uLightOffset", lightOffset)
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        drawRect(brush = brush)
    }
}

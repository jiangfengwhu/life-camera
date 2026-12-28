package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL shader for:
 * - Mode 0: Viewfinder silver-halide film grain, optical vignette, and exposure dimming.
 * - Mode 1: Darkroom safelight red chemical bath immersion driven by uProgress (0..1).
 */
object DarkroomDevelopShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float uProgress;
        uniform float uExposure;
        uniform float uMode;

        float hash12(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 centered = uv - float2(0.5, 0.5);
            float dist = length(centered);

            // Animated silver-halide film grain
            float grain = hash12(fragCoord + fract(uTime * 17.3) * 193.0) - 0.5;

            if (uMode < 0.5) {
                // Viewfinder film veil: subtle optical vignette + exposure shift + grain
                float vignette = smoothstep(0.32, 0.88, dist);
                float expDim = clamp(-uExposure * 0.14, 0.0, 0.45);
                float expLift = clamp(uExposure * 0.12, 0.0, 0.32);

                float3 veilColor = mix(float3(0.02, 0.015, 0.01), float3(1.0, 0.94, 0.84), step(0.0, uExposure));
                veilColor += float3(grain * 0.18);

                float alpha = clamp(vignette * 0.36 + expDim + expLift * 0.45 + abs(grain) * 0.06, 0.0, 0.72);
                return half4(half3(clamp(veilColor, 0.0, 1.0)), half(alpha));
            } else {
                // Darkroom safelight chemical immersion wave driven by uProgress (0 -> unexposed red, 1 -> developed clear)
                float wave = sin(uv.x * 11.0 + uTime * 2.6) * 0.032 + cos(uv.y * 9.0 - uTime * 1.9) * 0.022;
                float liquidEdge = 1.0 - uProgress * 1.18 + wave;
                float submerged = smoothstep(liquidEdge - 0.14, liquidEdge + 0.14, uv.y);

                // Rippling ruby safelight meniscus right at the developing line
                float meniscus = exp(-pow((uv.y - liquidEdge) * 14.0, 2.0)) * (1.0 - smoothstep(0.88, 1.0, uProgress));

                float3 darkRuby   = float3(0.28, 0.035, 0.03);
                float3 glowRuby   = float3(0.86, 0.18, 0.10);
                float3 chemColor  = mix(darkRuby, glowRuby, meniscus * 0.85) + float3(grain * 0.12);

                float vignette = smoothstep(0.35, 0.85, dist) * 0.32;
                float chemAlpha = (1.0 - uProgress) * 0.82 * (0.45 + 0.55 * submerged) + meniscus * 0.48 + vignette * (1.0 - uProgress * 0.65);

                return half4(half3(clamp(chemColor, 0.0, 1.0)), half(clamp(chemAlpha, 0.0, 0.92)));
            }
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

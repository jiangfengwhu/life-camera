package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 阳光拍立得显影与取景微胶片着色器：
 * - Mode 0：取景框轻透日光银盐颗粒、柔和曝光微调与极克制光学暗角。
 * - Mode 1：阳光拍立得彩色乳剂显影波纹（柔和暖金、蜜桃粉、薄荷青虹彩光波缓缓拂过，潜影从柔暖奶雾中清晰浮现）。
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

            // 细腻动态胶片颗粒
            float grain = hash12(fragCoord + fract(uTime * 17.3) * 193.0) - 0.5;

            if (uMode < 0.5) {
                // 取景框轻透胶片层：克制日光感，不再发黑沉闷
                float vignette = smoothstep(0.42, 0.96, dist);
                float expDim = clamp(-uExposure * 0.12, 0.0, 0.38);
                float expLift = clamp(uExposure * 0.11, 0.0, 0.30);

                float3 veilColor = mix(float3(0.08, 0.10, 0.16), float3(1.0, 0.97, 0.90), step(0.0, uExposure));
                veilColor += float3(grain * 0.12);

                float alpha = clamp(vignette * 0.18 + expDim + expLift * 0.42 + abs(grain) * 0.04, 0.0, 0.58);
                return half4(half3(clamp(veilColor, 0.0, 1.0)), half(alpha));
            } else {
                // 阳光拍立得彩色乳剂显影波纹（uProgress: 0 -> 柔暖奶雾潜影, 1 -> 清透显影完成）
                float wave = sin(uv.x * 10.0 + uTime * 2.5) * 0.032 + cos(uv.y * 8.0 - uTime * 1.8) * 0.022;
                float emulsionEdge = 1.0 - uProgress * 1.18 + wave;
                float unrevealed = smoothstep(emulsionEdge - 0.16, emulsionEdge + 0.16, uv.y);

                // 虹彩显影前锋光波：暖金 -> 蜜桃粉 -> 薄荷青柔和过渡
                float meniscus = exp(-pow((uv.y - emulsionEdge) * 12.0, 2.0)) * (1.0 - smoothstep(0.88, 1.0, uProgress));
                float prismPhase = clamp(uv.x + sin(uTime * 0.9) * 0.25, 0.0, 1.0);

                float3 creamMist  = float3(0.996, 0.955, 0.898);
                float3 warmGold   = float3(1.000, 0.820, 0.400);
                float3 peachPink  = float3(1.000, 0.520, 0.620);
                float3 mintCyan   = float3(0.240, 0.840, 0.780);

                float3 prismColor = mix(warmGold, peachPink, smoothstep(0.0, 0.55, prismPhase));
                prismColor = mix(prismColor, mintCyan, smoothstep(0.45, 1.0, prismPhase));

                float3 emulsionColor = mix(creamMist, prismColor, clamp(meniscus * 0.82 + 0.14 * (1.0 - uProgress), 0.0, 1.0));
                emulsionColor += float3(grain * 0.07);

                float softGlow = smoothstep(0.38, 0.90, dist) * 0.12;
                float emulsionAlpha = (1.0 - uProgress) * 0.86 * (0.48 + 0.52 * unrevealed)
                    + meniscus * 0.46
                    + softGlow * (1.0 - uProgress);

                return half4(half3(clamp(emulsionColor, 0.0, 1.0)), half(clamp(emulsionAlpha, 0.0, 0.92)));
            }
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * 场景徽章同构分色获取仪式 AGSL 舞台着色器（minSdk = 33）：
 * - 通过 uStageReveal 驱动径向物理光圈展开与收束（零透明渐隐）
 * - 顶置博物馆锥形聚光束 + uShockwave 扩张金属冲击波环 + uAuraIntensity 12 道呼吸星芒光针与微光星尘场
 * - 7 级稀有度几何与时间轴 100% 同构，仅通过 uPrimaryColor、uSecondaryColor、uPrismFactor 拉开视觉尊贵感
 * - 严禁 dFdx / dFdy，严格 Premultiplied Alpha 输出
 */
object BadgeCeremonyAuraShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float uStageReveal;
        uniform float uShockwave;
        uniform float uAuraIntensity;
        uniform float2 uTilt;
        uniform float3 uPrimaryColor;
        uniform float3 uSecondaryColor;
        uniform float uPrismFactor;

        float hash21(float2 p) {
            p = fract(p * float2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float3 prismPalette(float phase) {
            return 0.55 + 0.45 * cos(6.28318 * (phase + float3(0.0, 0.33, 0.67)));
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float minDim = min(res.x, res.y);
            float2 uv = fragCoord / res;

            // 舞台中心略偏上（与 3D 徽章居中偏上视觉重心对齐）
            float2 stageCenter = float2(0.5, 0.42);
            float2 deltaPx = fragCoord - stageCenter * res;
            float2 p = deltaPx / (minDim * 0.5);
            float r = length(p);
            float angle = atan(p.y, p.x);

            // 径向光圈展开/收束遮罩（完全物理缩放，零渐隐）
            float maxCornerDist = length(max(stageCenter * res, (float2(1.0) - stageCenter) * res)) / (minDim * 0.5);
            float apertureRadius = clamp(uStageReveal, 0.0, 1.0) * (maxCornerDist + 0.12);
            float stageAlpha = 1.0 - smoothstep(apertureRadius - 0.08, apertureRadius + 0.02, r);
            if (stageAlpha <= 0.001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 1. 深暗博物馆聚光暗场基底 + 顶部锥形聚光束
            float3 darkBase = mix(float3(0.055, 0.052, 0.068), float3(0.022, 0.020, 0.028), clamp(r * 0.65, 0.0, 1.0));
            float beamCenterX = 0.5 + uTilt.x * 0.08;
            float beamWidth = 0.16 + uv.y * 0.52;
            float beamDist = abs(uv.x - beamCenterX) / max(beamWidth, 0.05);
            float conicalSpotlight = exp(-beamDist * beamDist * 2.2) * (1.0 - smoothstep(0.0, 1.05, uv.y)) * 0.24;

            float3 col = darkBase + mix(float3(0.96, 0.93, 0.88), uPrimaryColor, 0.35) * conicalSpotlight;

            // 2. 薄膜干涉全息色（随 uPrismFactor 递增，普通 0.00 -> 神话 1.00）
            float prism = clamp(uPrismFactor, 0.0, 1.0);
            float3 holo = prismPalette(angle * 0.48 + r * 0.72 + uTime * 0.22 + uTilt.x * 0.65 + uTilt.y * 0.45);
            float3 auraPrimary = mix(uPrimaryColor, holo, prism * 0.46);
            float3 auraSecondary = mix(uSecondaryColor, holo, prism * 0.62);

            // 3. 扩张金属冲击波环（Phase 2 爆发，随 uShockwave 0 -> 1 扩散）
            float sw = clamp(uShockwave, 0.0, 1.0);
            if (sw > 0.001 && sw < 0.999) {
                float ringRadius = 0.18 + sw * 1.45;
                float ringWidth = mix(0.075, 0.028, sw);
                float ringMask = exp(-pow((r - ringRadius) / ringWidth, 2.0));
                float innerEcho = exp(-pow((r - ringRadius * 0.78) / (ringWidth * 1.35), 2.0)) * 0.45;
                float swDecay = sin(sw * 3.14159) * (1.0 - sw * 0.35);
                float3 ringColor = mix(auraPrimary, auraSecondary, clamp(sw * 0.8 + 0.15, 0.0, 1.0));
                col += ringColor * (ringMask * 1.05 + innerEcho * 0.55) * swDecay;
                // 高稀有度冲击波外缘薄膜色散双峰
                col += holo * ringMask * swDecay * prism * 0.55;
            }

            // 4. 12 道呼吸星芒光针 + 柔润核心背光（由 uAuraIntensity 驱动）
            float aura = clamp(uAuraIntensity, 0.0, 1.0);
            if (aura > 0.001) {
                float breathe = 0.86 + 0.14 * sin(uTime * 2.1);
                float rays12 = pow(max(0.0, cos(angle * 12.0 + uTime * 0.38 + uTilt.x * 0.45)), 8.0);
                float rays6 = pow(max(0.0, cos(angle * 6.0 - uTime * 0.24)), 5.0) * 0.45;
                float radialFalloff = exp(-r * 1.75) * smoothstep(0.18, 0.42, r);
                float coreHalo = exp(-r * r * 3.4) * (0.44 + prism * 0.18);

                col += auraPrimary * coreHalo * aura * breathe;
                col += mix(auraPrimary, auraSecondary, 0.42) * (rays12 + rays6) * radialFalloff * aura * (0.52 + prism * 0.35);

                // 克制微光星尘场（极坐标网格散点，闪烁呼吸）
                float2 starGrid = (p + float2(uTilt.x * 0.06, uTilt.y * 0.06)) * 8.5;
                float2 cellId = floor(starGrid);
                float2 cellUv = fract(starGrid) - 0.5;
                float rnd = hash21(cellId);
                if (rnd > 0.72) {
                    float2 starOffset = (float2(hash21(cellId + 17.3), hash21(cellId + 51.7)) - 0.5) * 0.62;
                    float starDist = length(cellUv - starOffset);
                    float twinkle = 0.45 + 0.55 * sin(uTime * (2.6 + rnd * 3.2) + rnd * 19.0);
                    float starDot = exp(-starDist * starDist * 75.0) * twinkle;
                    float ringWindow = smoothstep(0.28, 0.55, r) * (1.0 - smoothstep(1.15, 1.85, r));
                    float3 starTint = mix(float3(1.0, 0.99, 0.96), auraSecondary, 0.38 + prism * 0.42);
                    col += starTint * starDot * ringWindow * aura * 0.95;
                }
            }

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = clamp(col, 0.0, 1.0) * stageAlpha;
            return half4(half3(premulRgb), half(stageAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

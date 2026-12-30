package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * Pico 1:1 蓝宝石光学取景窗微工艺 AGSL 着色器（Android 13+，`minSdk = 33`）：
 * - 对标原片 `pico_cam.mp4` 与 Leica / Contax T2 便携旁轴蓝宝石取景窗工艺：
 *   1. 极克制光学四角边缘暗角：中心 70% 完全通透零偏色，仅在极边缘平滑衰减；
 *   2. 内槽 `2dp` 物理接触压影：基于解析圆角矩形距离场，上沿微重、下沿轻收；
 *   3. 陀螺仪联动 `0.75dp` 蓝宝石倒角镀膜微反光：随 `(uGlintOriginX, uGlintOriginY)` 与
 *      `uCoatingTintPhase` 在冷蓝防反射镀膜与微琥珀光泽之间平滑流转；
 * - 严格遵守零屏幕空间偏导、Premultiplied Alpha 输出、`0.018` TPDF OLED 防色带抖动与 API 33 守卫。
 */
object PicoSapphireOpticsShader {

    const val OLED_TPDF_DITHER_AMPLITUDE: Float = AgslRuntimeGuard.OLED_TPDF_DITHER_AMPLITUDE
    const val MIN_AGSL_SDK_INT: Int = AgslRuntimeGuard.MIN_AGSL_SDK_INT

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uCornerRadius;
        uniform float uBevelStrokePx;
        uniform float uInnerShadowPx;
        uniform float uGlintOriginX;
        uniform float uGlintOriginY;
        uniform float uGlintAlpha;
        uniform float uVignetteEdgeAlpha;
        uniform float uInnerBevelShadowAlpha;
        uniform float uCoatingTintPhase;
        uniform float uVisibility;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        // Google Filament 标准 0.018 TPDF 三角形概率密度分布抖动（零 OLED 暗部色带）
        float tpdfDither(float2 fragCoord) {
            float n1 = hash21(fragCoord + float2(1.7, 9.3));
            float n2 = hash21(fragCoord + float2(17.1, 31.7));
            return (n1 - n2) * 0.018 * 0.25;
        }

        // 解析圆角矩形有符号距离场（负值位于玻璃内部，零偏导）
        float sdRoundedBox(float2 p, float2 halfSize, float r) {
            float2 q = abs(p) - halfSize + float2(r);
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
        }

        half4 main(float2 fragCoord) {
            float vis = clamp(uVisibility, 0.0, 1.0);
            if (vis < 0.002) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 halfSize = res * 0.5;
            float cornerR = clamp(uCornerRadius, 1.0, min(halfSize.x, halfSize.y));
            float2 p = fragCoord - halfSize;

            // distInner > 0 表示位于蓝宝石取景窗内部，越靠近边框越趋近 0
            float distInner = -sdRoundedBox(p, halfSize, cornerR);
            float insideMask = smoothstep(-0.75, 0.75, distInner);
            if (insideMask < 0.001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 1. 极克制光学四角边缘暗角：中心 70%（r <= 0.70）完全通透零偏色
            float2 centered = (uv - float2(0.5, 0.5)) * 2.0;
            float radialNorm = length(centered) / 1.4142135;
            float vignetteFactor = smoothstep(0.70, 1.04, radialNorm);
            float vignetteAlpha = vignetteFactor * vignetteFactor * clamp(uVignetteEdgeAlpha, 0.0, 0.30);

            // 2. 内槽 2dp 物理接触压影（上沿光学黑框投影略深，四周均匀包覆）
            float shadowWidth = max(uInnerShadowPx, 1.0);
            float innerContactBand = exp(-max(distInner, 0.0) / shadowWidth);
            float topLipWeight = 1.0 + smoothstep(0.28, 0.0, uv.y) * 0.35;
            float shadowAlpha = innerContactBand * clamp(uInnerBevelShadowAlpha, 0.0, 0.48) * topLipWeight;

            float dither = tpdfDither(fragCoord);
            float darkAlpha = clamp((vignetteAlpha + shadowAlpha) + dither * (vignetteFactor + innerContactBand), 0.0, 0.58);
            float3 darkColor = float3(0.015, 0.018, 0.026);

            // 3. 陀螺仪联动 0.75dp 蓝宝石倒角镀膜微反光（冷蓝 ↔ 琥珀微镀膜光泽）
            float strokePx = max(uBevelStrokePx, 0.5);
            float bevelCenterDist = abs(distInner - (strokePx * 0.65));
            float bevelBand = smoothstep(strokePx * 1.15, 0.0, bevelCenterDist);

            float2 glintOrigin = float2(clamp(uGlintOriginX, 0.12, 0.88), clamp(uGlintOriginY, 0.12, 0.88));
            float glintDist = length(uv - glintOrigin);
            float primarySweep = exp(-glintDist * 2.35);
            float oppositeDist = length(uv - (float2(1.0, 1.0) - glintOrigin));
            float counterRim = exp(-oppositeDist * 3.1) * 0.32;

            float glintWeight = clamp(primarySweep + counterRim, 0.0, 1.15);
            float bevelGlintAlpha = bevelBand * glintWeight * clamp(uGlintAlpha, 0.0, 0.25);

            // 极边缘微弱倒角镀膜掠射（仅靠近边框 10% 区域，绝不污染中心 70% 清晰视野）
            float edgeSheenMask = smoothstep(0.72, 1.0, radialNorm);
            float edgeSheenAlpha = edgeSheenMask * primarySweep * clamp(uGlintAlpha, 0.0, 0.25) * 0.18;

            float tintPhase = clamp(uCoatingTintPhase, 0.0, 1.0);
            float3 coolSapphire = float3(0.78, 0.90, 1.00);
            float3 warmAmber = float3(1.00, 0.89, 0.72);
            float3 glintColor = mix(coolSapphire, warmAmber, tintPhase);
            float totalGlintAlpha = clamp(bevelGlintAlpha + edgeSheenAlpha, 0.0, 0.28);

            // 4. Premultiplied Alpha 物理合成（先叠暗部接触影/暗角，再叠蓝宝石镀膜微高光）
            float outAlpha = clamp((darkAlpha + totalGlintAlpha * (1.0 - darkAlpha)) * insideMask * vis, 0.0, 1.0);
            float3 darkPremul = darkColor * darkAlpha;
            float3 glintPremul = glintColor * totalGlintAlpha;
            float3 premulRgb = clamp((darkPremul * (1.0 - totalGlintAlpha) + glintPremul) * insideMask * vis, 0.0, 1.0);
            return half4(premulRgb, outAlpha);
        }
    """

    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}

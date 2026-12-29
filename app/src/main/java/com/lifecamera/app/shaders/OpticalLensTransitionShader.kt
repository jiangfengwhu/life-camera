package com.lifecamera.app.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * 光学相机镜头切展转场 AGSL 着色器（挂载于展品画框图层的 RuntimeShader RenderEffect）：
 * - 前半程（uProgress: 0.0 -> 0.5）：
 *   1. 径向桶形畸变（Barrel Distortion）
 *   2. 边缘横向色散（Chromatic Aberration RGB 分离）
 *   3. 多采样浅景深虚化拉焦（Shallow-DOF Blur Pull）
 *   4. 8 叶片八角光圈叶片（Octagonal Iris Diaphragm）物理收拢
 * - 过零点（uProgress = 0.5）：八角光圈闭合，外部触发机械音效与触觉并切换展品索引
 * - 后半程（uProgress: 0.5 -> 1.0）：八角光圈物理展开 + 焦点锐利合焦归位
 */
object OpticalLensTransitionShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform shader uContent;
        uniform float2 uResolution;
        uniform float uProgress;
        uniform float uDirection;

        // 8 叶片正八边形光圈距离场（带随进度微旋转的叶片机械角）
        float octagonalIrisRadius(float2 p, float rotRad) {
            float angle = atan(p.y, p.x) + rotRad;
            float sector = 3.14159265 / 4.0; // 8 叶片 = 2*PI / 8 = PI / 4
            float snapped = floor(0.5 + angle / sector) * sector - angle;
            return cos(snapped) * length(p);
        }

        half4 sampleOpticalColor(float2 baseUv, float2 res, float2 radialDir, float r2, float caStrength, float blurPx) {
            // 横向 RGB 色散位移（红通道微外扩、蓝通道微内缩）
            float2 caOffset = radialDir * (caStrength * r2) * res;
            float2 coordR = clamp(baseUv * res + caOffset, float2(0.0), res - float2(1.0));
            float2 coordG = clamp(baseUv * res, float2(0.0), res - float2(1.0));
            float2 coordB = clamp(baseUv * res - caOffset, float2(0.0), res - float2(1.0));

            if (blurPx <= 0.6) {
                half4 sr = uContent.eval(coordR);
                half4 sg = uContent.eval(coordG);
                half4 sb = uContent.eval(coordB);
                float outA = clamp(float(sg.a), 0.0, 1.0);
                // 严格将色散采样通道钳位至输出 alpha，遵守 Premultiplied Alpha 契约
                float3 premulRgb = min(float3(sr.r, sg.g, sb.b), float3(outA));
                return half4(half3(premulRgb), half(outA));
            }

            // 双环交错 12 采样浅景深拉焦散景（内圈 4 点 @ 0.45r + 外圈 8 点 @ 1.0r 交错 22.5°）
            float3 accum = float3(0.0);
            float alphaAcc = 0.0;
            float weightSum = 0.0;

            half4 centerR = uContent.eval(coordR);
            half4 centerG = uContent.eval(coordG);
            half4 centerB = uContent.eval(coordB);
            float centerA = float(centerG.a);
            accum += min(float3(centerR.r, centerG.g, centerB.b), float3(centerA)) * 1.6;
            alphaAcc += centerA * 1.6;
            weightSum += 1.6;

            // 内圈 4 点 @ 0.45r（0°, 90°, 180°, 270°）
            float innerR = blurPx * 0.45;
            for (int i = 0; i < 4; i++) {
                float a = float(i) * 1.57079633; // PI / 2
                float2 off = float2(cos(a), sin(a)) * innerR;
                half4 rr = uContent.eval(clamp(coordR + off, float2(0.0), res - float2(1.0)));
                half4 gg = uContent.eval(clamp(coordG + off, float2(0.0), res - float2(1.0)));
                half4 bb = uContent.eval(clamp(coordB + off, float2(0.0), res - float2(1.0)));
                float sampleA = float(gg.a);
                accum += min(float3(rr.r, gg.g, bb.b), float3(sampleA)) * 1.1;
                alphaAcc += sampleA * 1.1;
                weightSum += 1.1;
            }

            // 外圈 8 点 @ 1.0r（交错偏移 22.5° = PI / 8，消除高反差边缘 8 重鬼影振铃）
            for (int j = 0; j < 8; j++) {
                float a = float(j) * 0.78539816 + 0.39269908; // j * PI/4 + PI/8
                float2 off = float2(cos(a), sin(a)) * blurPx;
                half4 rr = uContent.eval(clamp(coordR + off, float2(0.0), res - float2(1.0)));
                half4 gg = uContent.eval(clamp(coordG + off, float2(0.0), res - float2(1.0)));
                half4 bb = uContent.eval(clamp(coordB + off, float2(0.0), res - float2(1.0)));
                float sampleA = float(gg.a);
                accum += min(float3(rr.r, gg.g, bb.b), float3(sampleA)) * 0.85;
                alphaAcc += sampleA * 0.85;
                weightSum += 0.85;
            }

            float avgA = clamp(alphaAcc / weightSum, 0.0, 1.0);
            float3 avgRgb = min(accum / weightSum, float3(avgA));
            return half4(half3(avgRgb), half(avgA));
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float p = clamp(uProgress, 0.0, 1.0);
            if (p <= 0.001 || p >= 0.999) {
                return uContent.eval(fragCoord);
            }

            // 对称包络：0.0 -> 0.5 收拢至峰值 1.0，0.5 -> 1.0 展开归零
            float phase = sin(p * 3.14159265);
            float phaseSmooth = phase * phase * (3.0 - 2.0 * phase);

            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;
            float2 centered = (uv - float2(0.5, 0.5)) * float2(aspect, 1.0);
            float r = length(centered);
            float r2 = dot(centered, centered);
            float2 radialDir = (r > 0.0001) ? (centered / r) : float2(0.0, 0.0);

            // 1. 径向桶形畸变（Barrel Distortion）+ 切展方向微光学牵引
            float barrelK = 0.42 * phaseSmooth;
            float2 dirShift = float2(uDirection * 0.035 * phase * (p < 0.5 ? 1.0 : -1.0), 0.0);
            float2 distorted = centered * (1.0 + barrelK * r2) + dirShift;
            float2 sampleUv = float2(distorted.x / aspect, distorted.y) + float2(0.5, 0.5);

            // 2. 边缘横向色散 + 3. 双环 12 采样浅景深拉焦虚化
            float caStrength = 0.026 * phaseSmooth;
            float blurPx = (14.0 * phaseSmooth) * (0.45 + 0.55 * clamp(r * 1.4, 0.0, 1.0));
            half4 opticalColor = sampleOpticalColor(sampleUv, res, radialDir, r2, caStrength, blurPx);

            // 越界保护（桶形畸变边缘柔和压暗）
            float inBounds = step(0.0, sampleUv.x) * step(sampleUv.x, 1.0)
                * step(0.0, sampleUv.y) * step(sampleUv.y, 1.0);
            float3 sceneRgb = float3(opticalColor.rgb) * inBounds;
            float sceneAlpha = float(opticalColor.a) * inBounds;

            // 4. 8 叶片八角光圈叶片（Octagonal Iris Diaphragm）
            float maxAperture = length(float2(aspect * 0.56, 0.56));
            // 随 phase 从全开收拢至针孔（0.015）
            float apertureRadius = mix(maxAperture, 0.015, pow(phase, 1.35));
            float irisRot = phase * 0.42 * (uDirection >= 0.0 ? 1.0 : -1.0);
            float octDist = octagonalIrisRadius(centered, irisRot);
            float edgeSoft = 0.014 + 0.010 * phase;
            float irisOpenMask = 1.0 - smoothstep(apertureRadius - edgeSoft, apertureRadius + edgeSoft, octDist);

            // 光圈内部暗角聚焦感
            float lensVignette = 1.0 - smoothstep(apertureRadius * 0.55, apertureRadius * 1.05, octDist) * 0.38 * phase;
            sceneRgb *= lensVignette;

            // 八角光圈金属叶片材质（深哑光枪灰 + 8 叶片径向叠缝微高光 + 1.5px 刃口金属切边高光）
            float bladeAngle = atan(centered.y, centered.x) + irisRot;
            float bladeSeam = abs(fract((bladeAngle / 6.2831853) * 8.0) - 0.5);
            float seamHighlight = smoothstep(0.04, 0.0, bladeSeam) * 0.08;
            float bladeSheen = 0.085 + 0.035 * sin(bladeAngle * 2.0 + 0.7) + seamHighlight;
            float3 bladeColor = float3(bladeSheen * 0.96, bladeSheen * 0.97, bladeSheen * 1.03);

            // 光圈叶片刃口 1.5px 极细金属切边高光（仅在叶片收拢期间沿刃口浮现）
            float edgeWidthNorm = 1.5 / max(min(res.x, res.y), 1.0);
            float bladeEdgeRim = exp(-pow((octDist - apertureRadius) / max(edgeWidthNorm, 0.0012), 2.0))
                * smoothstep(0.03, 0.14, phase);
            bladeColor += float3(0.36, 0.38, 0.42) * bladeEdgeRim;

            // 仅在图层原有 alpha 区域内显示光圈叶片，先预乘 maskBase 并严格钳位至 outAlpha，彻底消除透明边鬼影灰框
            float maskBase = clamp(float(uContent.eval(fragCoord).a), 0.0, 1.0);
            float3 bladePremul = clamp(bladeColor, 0.0, 1.0) * maskBase;
            float3 finalPremul = mix(bladePremul, sceneRgb, irisOpenMask);
            float outAlpha = clamp(mix(maskBase, sceneAlpha, irisOpenMask), 0.0, 1.0);
            finalPremul = min(clamp(finalPremul, 0.0, 1.0), float3(outAlpha));
            return half4(half3(finalPremul), half(outAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    fun createRenderEffect(
        shader: RuntimeShader,
        width: Float,
        height: Float,
        progress: Float,
        direction: Float = 1f,
    ): RenderEffect {
        shader.setFloatUniform("uResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("uProgress", progress.coerceIn(0f, 1f))
        shader.setFloatUniform("uDirection", if (direction >= 0f) 1f else -1f)
        return RenderEffect.createRuntimeShaderEffect(shader, "uContent")
    }
}

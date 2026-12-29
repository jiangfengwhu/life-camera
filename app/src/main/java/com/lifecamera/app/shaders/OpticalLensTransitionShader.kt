package com.lifecamera.app.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * 光学镀膜镜头转场 PBR v2 AGSL 着色器（Zeiss T* / Leica Summilux 光学镀膜基准）：
 * - 前半程（uProgress: 0.0 -> 0.5）：
 *   1. 径向桶形畸变（Barrel Distortion）与球面镜片曲率柔光晕（Spherical Curvature Halo）
 *   2. 边缘横向色散（Chromatic Aberration RGB 分离）与 Zeiss T* 多层光学镀膜菲涅尔微光（冷青 `#5AD7FF` / 暗紫 `#8A63FF` 掠射色散，严格低透明度克制高级感）
 *   3. 双环 12 点浅景深虚化拉焦（Shallow-DOF Blur Pull）
 *   4. 8 叶片枪灰阳极氧化机械光圈（Octagonal Iris Diaphragm）收拢 + 镜头桶内壁消光螺纹微质感（Baffle Micro-Grooves）
 * - 过零点（uProgress = 0.5）：八角光圈闭合，外部触发机械音效与触觉
 * - 后半程（uProgress: 0.5 -> 1.0）：八角光圈物理展开 + 焦点锐利合焦归位
 * - 静止态（`uProgress <= 0.001 || uProgress >= 0.999`）：立即早退直出原图，零像素残留、零镀膜溢光
 * - 统一接入 Google Filament 标准 `0.018` 三角形概率密度分布（TPDF）OLED 暗部防色带抖动，严格遵守 Android 13+ AGSL 规范（零 `dFdx`/`dFdy`、Premultiplied Alpha 输出、API 33 安全回退）。
 */
object OpticalLensTransitionShader {

    /** Google Filament 标准 OLED 暗部防色带三角形概率密度（TPDF）抖动幅值 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    /** 静止态完全跳过 GPU 合成的阈值（progress <= 0.001f 或 >= 0.999f 零开销直通） */
    const val IDLE_SKIP_THRESHOLD: Float = 0.001f

    /** Zeiss T* 多层光学镀膜掠射微光峰值透明度上限（严格克制，绝不浮夸炫光） */
    const val COATING_PEAK_OPACITY_MAX: Float = 0.16f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform shader uContent;
        uniform float2 uResolution;
        uniform float uProgress;
        uniform float uDirection;

        // 无周期屏幕空间哈希（用于 0.018 TPDF OLED 暗部防色带抖动）
        float hash21(float2 p) {
            float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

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

            // 5. 桶形微景深暗角 + 球面镜片曲率柔光晕（Spherical Curvature Halo）
            float lensVignette = 1.0 - smoothstep(apertureRadius * 0.50, apertureRadius * 1.04, octDist) * 0.42 * phase;
            sceneRgb *= lensVignette;

            float normLensR = clamp(r / max(maxAperture, 0.001), 0.0, 1.0);
            float curvatureCos = sqrt(max(1.0 - normLensR * normLensR * 0.85, 0.02));
            float sphericalCurvatureHalo = pow(1.0 - curvatureCos, 2.4) * smoothstep(0.02, 0.25, phaseSmooth) * 0.095;

            // 6. Zeiss T* / Leica Summilux 多层光学镀膜菲涅尔掠射微光（冷青 #5AD7FF / 暗紫 #8A63FF，严格低透明度）
            float3 zeissCyan = float3(0.3529, 0.8431, 1.0000);   // #5AD7FF
            float3 zeissViolet = float3(0.5412, 0.3882, 1.0000); // #8A63FF
            float coatingAngle = atan(centered.y, centered.x) - irisRot * 0.65;
            float coatingSpectralMix = 0.5 + 0.5 * sin(coatingAngle * 2.0 + normLensR * 3.8 + uDirection * 0.75);
            float3 coatingTint = mix(zeissViolet, zeissCyan, coatingSpectralMix);

            // Schlick 菲涅尔边缘掠射响应 + 光圈内缘微色散带（仅在转场峰值显现）
            float coatingFresnel = pow(clamp(normLensR, 0.0, 1.0), 3.1) * (0.45 + 0.55 * sin(coatingAngle - 0.85) * sin(coatingAngle - 0.85));
            float rimRingBand = exp(-pow((octDist - apertureRadius * 0.96) / max(edgeSoft * 2.6, 0.025), 2.0));
            float coatingIntensity = clamp((coatingFresnel * 0.11 + rimRingBand * 0.095) * phaseSmooth, 0.0, 0.16);
            float3 coatingGlint = coatingTint * coatingIntensity;

            sceneRgb += (coatingGlint + float3(0.68, 0.78, 0.92) * sphericalCurvatureHalo) * sceneAlpha;

            // 7. 枪灰阳极氧化 8 叶片机械光圈材质 + 镜头桶内壁消光螺纹微质感（Baffle Micro-Grooves）
            float bladeAngle = atan(centered.y, centered.x) + irisRot;
            float sectorCoord = fract((bladeAngle / 6.2831853) * 8.0);
            float bladeSeam = abs(sectorCoord - 0.5);

            // 相邻叶片重叠接触 AO（Blade Overlap Contact AO）：沿每个扇区压覆边缘柔和压暗
            float bladeOverlapAO = 1.0 - smoothstep(0.09, 0.0, sectorCoord) * 0.34;
            float seamHighlight = smoothstep(0.038, 0.0, bladeSeam) * 0.055;

            // 镜头桶内壁消光螺纹（高密度同心消光微沟槽）与沿叶片弧向微拉丝各向异性反光
            float baffleGrooves = 0.5 + 0.5 * sin(r * 135.0 - phase * 4.5);
            float grooveAtten = 0.92 + 0.08 * baffleGrooves;
            float arcBrushedSheen = 0.098 + 0.032 * sin(bladeAngle * 2.0 + r * 6.0 + 0.7) + seamHighlight;
            float3 gunmetalBase = float3(0.090, 0.098, 0.118); // #17191E ~ #242830 枪灰阳极氧化钢片基准
            float3 bladeColor = (gunmetalBase + float3(arcBrushedSheen * 0.55, arcBrushedSheen * 0.58, arcBrushedSheen * 0.66))
                * bladeOverlapAO * grooveAtten;

            // 叶片外缘极克制镀膜余韵（模拟镜筒内壁折射出的微弱暗紫/冷青余光）
            bladeColor += coatingTint * (coatingFresnel * 0.045 * phaseSmooth);

            // 光圈叶片刃口 1.5px 极细冷银金属切边高光（仅在叶片收拢期间沿刃口浮现）
            float edgeWidthNorm = 1.5 / max(min(res.x, res.y), 1.0);
            float bladeEdgeRim = exp(-pow((octDist - apertureRadius) / max(edgeWidthNorm, 0.0012), 2.0))
                * smoothstep(0.03, 0.14, phase);
            bladeColor += float3(0.36, 0.39, 0.45) * bladeEdgeRim;

            // 8. 仅在图层原有 alpha 区域内合成光圈叶片 + Google Filament 标准 0.018 TPDF OLED 暗部防色带抖动
            float maskBase = clamp(float(uContent.eval(fragCoord).a), 0.0, 1.0);
            float3 bladePremul = clamp(bladeColor, 0.0, 1.0) * maskBase;
            float3 finalPremul = mix(bladePremul, sceneRgb, irisOpenMask);
            float outAlpha = clamp(mix(maskBase, sceneAlpha, irisOpenMask), 0.0, 1.0);

            // 0.018 三角形概率密度分布（TPDF）抖动，消除暗部镜筒与光晕色带，静止态已早退零影响
            float tpdfA = hash21(floor(fragCoord) + float2(17.0, 31.0));
            float tpdfB = hash21(floor(fragCoord) + float2(73.0, 19.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.25) * phase * outAlpha;
            finalPremul += float3(dither);

            finalPremul = min(clamp(finalPremul, 0.0, 1.0), float3(outAlpha));
            return half4(half3(finalPremul), half(outAlpha));
        }
    """

    /** 校验当前系统 API 是否支持 Android 13+ (API 33) AGSL RuntimeShader */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= Build.VERSION_CODES.TIRAMISU

    /** 判断当前转场进度是否处于静止态（<= 0.001f 或 >= 0.999f 应完全跳过 GPU 合成） */
    fun shouldSkipEffect(progress: Float): Boolean {
        val p = progress.coerceIn(0f, 1f)
        return p <= IDLE_SKIP_THRESHOLD || p >= (1f - IDLE_SKIP_THRESHOLD)
    }

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 安全创建 RuntimeShader（低版本或驱动异常时安全回退 null） */
    fun createRuntimeShaderOrNull(): RuntimeShader? {
        if (!isAgslSupported()) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }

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

    /**
     * 安全构建光学镜头转场 [RenderEffect]：
     * - 当 `shader == null`、API < 33 或处于静止态（`progress <= 0.001f || progress >= 0.999f`）时直接返回 `null`，
     *   避免无谓的离屏 GPU 合成消耗与任何静止态画面残留。
     */
    fun createRenderEffectOrNull(
        shader: RuntimeShader?,
        width: Float,
        height: Float,
        progress: Float,
        direction: Float = 1f,
    ): RenderEffect? {
        if (shader == null || !isAgslSupported() || shouldSkipEffect(progress)) return null
        if (width <= 1f || height <= 1f) return null
        return runCatching {
            createRenderEffect(shader, width, height, progress, direction)
        }.getOrNull()
    }
}

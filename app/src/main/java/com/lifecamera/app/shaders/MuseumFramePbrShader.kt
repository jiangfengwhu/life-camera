package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * 首尔圣水洞韩系潮流悬浮实体画卡 AGSL 物理材质着色器（Android 13+，`minSdk = 33`）：
 * - 彻底告别旧版 45° 斜接木框与厚重金属，专为 `22.dp` 大圆角悬浮实体画卡打造三款全新韩系物理材质：
 *   - `0 = WALNUT` → **奶油珠光拍立得厚卡（Cream Polaroid Cotton Card）**：温润奶油厚棉美术纸 + 细腻珠光微边 + 午后自然光柔和漫射；
 *   - `1 = EBONY` → **首尔磨砂清透亚克力磁吸块（Seoul Frosted Acrylic Block）**：半透明磨砂厚亚克力本体 + 菲涅尔玻璃亮边倒角 + 克制边缘虹彩折射微光；
 *   - `2 = BRONZE` → **糖果奶油搪瓷圆角画卡（Seoul Pastel Enamel Frame）**：蓬松柔润黄油奶油/蜜桃珊瑚高光釉面 + 柔和顶部丝缎反光；
 * - 严格遵守零屏幕空间导数、Premultiplied Alpha 与 `0.018` OLED 三角形概率密度（TPDF）防色带抖动。
 */
object MuseumFramePbrShader {

    const val MATERIAL_WALNUT: Float = 0f
    const val MATERIAL_EBONY: Float = 1f
    const val MATERIAL_BRONZE: Float = 2f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uFrameWidth;
        uniform float2 uTilt;
        uniform float uMaterialMode;
        uniform float uRabbetShadowWidth;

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

        // 解析圆角矩形有符号距离场（SDF）：内部为负、边缘为 0、外部为正
        float sdRoundBox(float2 p, float2 halfSize, float radius) {
            float r = clamp(radius, 1.0, min(halfSize.x, halfSize.y) * 0.48);
            float2 q = abs(p) - (halfSize - float2(r, r));
            return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
        }

        // 克制的亚克力边缘薄膜虹彩微光（首尔圣水洞清透亚克力磁吸块专用）
        float3 subtleAcrylicIridescence(float phase) {
            float3 c = 0.5 + 0.5 * cos(6.2831853 * (phase + float3(0.02, 0.34, 0.68)));
            return mix(float3(0.95, 0.97, 1.0), c, 0.24);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(2.0, 2.0));
            float2 uv = fragCoord / res;
            float2 halfRes = res * 0.5;
            float2 p = fragCoord - halfRes;
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 大圆角实体画卡几何（外圆角按 uFrameWidth 比例自适应，对应约 22dp）
            float outerRadius = clamp(uFrameWidth * 2.55, 16.0, min(halfRes.x, halfRes.y) * 0.22);
            float dOuter = sdRoundBox(p, halfRes, outerRadius);
            float cardAlpha = 1.0 - smoothstep(-0.75, 0.75, dOuter);
            if (cardAlpha < 0.002) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 边缘距离与圆角倒角归一化参数（0 = 外沿，1 = 向内深入）
            float edgeDist = max(-dOuter, 0.0);
            float bevelSpan = clamp(uFrameWidth * 1.15, 6.0, 18.0);
            float bevelT = clamp(edgeDist / bevelSpan, 0.0, 1.0);
            float rimBand = exp(-pow((edgeDist - 1.5) / 1.7, 2.0));
            float innerRefractBand = exp(-pow((edgeDist - bevelSpan * 0.62) / 2.4, 2.0));

            // 午后柔光方向向量、视角半程向量与三维倒角解析法线
            float2 lightAxis = normalize(float2(-0.46 + tilt.x * 0.38, -0.80 + tilt.y * 0.30));
            float2 radialDir = normalize(p / max(halfRes, float2(1.0, 1.0)) + float2(0.0001, 0.0001));
            float topLeftCatch = clamp(dot(radialDir, lightAxis) * 0.5 + 0.5, 0.0, 1.0);
            float diagSheenCoord = dot(uv - float2(0.5, 0.5), float2(0.62, 0.78)) - (tilt.x * 0.16 + tilt.y * 0.12);
            float softSheen = exp(-pow((diagSheenCoord + 0.16) / 0.32, 2.0));

            float3 lightDir3 = normalize(float3(lightAxis.x * 0.58, lightAxis.y * 0.58, 0.80));
            float3 viewDir3 = normalize(float3(tilt.x * 0.22, tilt.y * 0.22, 1.0));
            float3 halfVec3 = normalize(lightDir3 + viewDir3);

            // 清晰可触摸棉纸/微磨砂纹理（经纬纸纤维 + 细腻纸浆肌理）
            float fiberH = valueNoise(float2(fragCoord.x * 0.58, fragCoord.y * 0.16) + float2(7.3, 19.1));
            float fiberV = valueNoise(float2(fragCoord.x * 0.16, fragCoord.y * 0.58) + float2(31.4, 11.8));
            float fiberFine = valueNoise(fragCoord * 0.82 + float2(13.2, 47.9));
            float microPaper = (fiberH * 0.38 + fiberV * 0.34 + fiberFine * 0.28) - 0.5;

            float3 outRgb = float3(1.0, 0.992, 0.976);
            float outAlpha = cardAlpha;

            if (uMaterialMode < 0.5) {
                // 0: 奶油珠光拍立得厚卡（Cream Polaroid Cotton Card：厚卡纸切边高光 + 经纬棉纸纤维 + 下缘厚度暗唇）
                float3 creamTop = float3(1.000, 0.992, 0.974);   // #FFFDF8
                float3 creamBot = float3(0.968, 0.945, 0.902);   // #F7F1E6
                outRgb = mix(creamTop, creamBot, smoothstep(0.0, 1.0, uv.y) * 0.82);
                outRgb += float3(microPaper * 0.024, microPaper * 0.022, microPaper * 0.019);

                // 卡纸外沿倒角法线：左上切边捕获午后暖白光，右下厚切边微沉呈现纸板厚度
                float bevelSlope = (1.0 - bevelT) * 0.55;
                float3 paperN = normalize(float3(
                    radialDir.x * bevelSlope + (fiberH - 0.5) * 0.10,
                    radialDir.y * bevelSlope + (fiberV - 0.5) * 0.10,
                    1.0
                ));
                float paperDiff = clamp(dot(paperN, lightDir3), 0.0, 1.0);
                outRgb *= (0.955 + 0.055 * paperDiff);

                float pearlEdge = rimBand * (0.34 + 0.62 * topLeftCatch);
                outRgb += float3(0.042, 0.038, 0.030) * softSheen;
                outRgb = mix(outRgb, float3(1.000, 0.998, 0.992), clamp(pearlEdge * 0.68, 0.0, 0.85));
                float bottomLip = (1.0 - bevelT) * smoothstep(0.35, 0.95, (1.0 - topLeftCatch));
                outRgb *= (1.0 - bottomLip * 0.068);
            } else if (uMaterialMode < 1.5) {
                // 1: 首尔磨砂清透亚克力磁吸块（AGSL 真实亚克力厚度折射边缘 + 双层 Fresnel 玻璃切面亮边）
                float frostNoise = (valueNoise(fragCoord * 0.64 + float2(13.7, 29.3)) - 0.5) * 0.024;
                float3 acrylicBase = mix(
                    float3(0.960, 0.978, 0.998),
                    float3(0.905, 0.938, 0.976),
                    smoothstep(0.0, 1.0, uv.y) * 0.72
                ) + float3(frostNoise);

                // 亚克力厚切面外斜倒角法线与 Fresnel 掠射反光
                float3 acrylicN = normalize(float3(
                    radialDir.x * (1.0 - bevelT) * 0.82,
                    radialDir.y * (1.0 - bevelT) * 0.82,
                    0.56 + 0.44 * bevelT
                ));
                float ndotv = clamp(dot(acrylicN, viewDir3), 0.0, 1.0);
                float fresnel = pow(1.0 - ndotv, 2.4);
                float acrylicSpec = pow(clamp(dot(acrylicN, halfVec3), 0.0, 1.0), 26.0);

                float fresnelBevel = pow(clamp(1.0 - bevelT, 0.0, 1.0), 1.85);
                float iridPhase = uv.x * 0.55 + uv.y * 0.45 + tilt.x * 0.22 + tilt.y * 0.16;
                float3 iridEdge = subtleAcrylicIridescence(iridPhase);

                // 内部厚度折射亮带（模拟 8mm 亚克力切面内部导光折射边）
                float3 glassTintEdge = float3(0.84, 0.94, 0.96);
                outRgb = acrylicBase;
                outRgb = mix(outRgb, glassTintEdge, innerRefractBand * 0.42);
                outRgb = mix(outRgb, iridEdge, clamp(fresnelBevel * 0.48 + fresnel * 0.26, 0.0, 0.72));
                outRgb += float3(0.115, 0.128, 0.145) * (softSheen * 0.74 + acrylicSpec * 0.65);

                float glassCutRim = rimBand * (0.55 + 0.45 * topLeftCatch) + innerRefractBand * (0.28 + 0.36 * topLeftCatch);
                outRgb = mix(outRgb, float3(1.0, 1.0, 1.0), clamp(glassCutRim * 0.84 + fresnel * 0.28, 0.0, 0.96));
                outAlpha = cardAlpha * mix(0.97, 0.82, smoothstep(0.0, 1.0, bevelT));
            } else {
                // 2: 糖果奶油搪瓷圆角画卡（真实釉面微凸曲面法线 + Clearcoat 清漆镜面高光 + 立体倒角厚度）
                float3 butterEnamel = float3(1.000, 0.935, 0.695);  // #FFEFB1 柔黄油奶油釉
                float3 peachEnamel  = float3(1.000, 0.855, 0.808);  // #FFDACE 柔蜜桃珊瑚釉
                float blendDir = clamp(uv.x * 0.42 + uv.y * 0.58 + tilt.x * 0.08, 0.0, 1.0);
                outRgb = mix(butterEnamel, peachEnamel, smoothstep(0.08, 0.92, blendDir));

                // 蓬松微凸搪瓷圆拱法线与高光清漆（Clearcoat）
                float puffyArch = sin(clamp(bevelT, 0.0, 1.0) * 1.5707963);
                float domeSlope = cos(clamp(bevelT, 0.0, 1.0) * 1.5707963) * 0.78;
                float3 enamelN = normalize(float3(
                    radialDir.x * domeSlope,
                    radialDir.y * domeSlope,
                    0.62 + 0.38 * puffyArch
                ));
                float enamelDiff = clamp(dot(enamelN, lightDir3), 0.0, 1.0);
                float clearcoatSpec = pow(clamp(dot(enamelN, halfVec3), 0.0, 1.0), 34.0);
                float broadGlaze = pow(clamp(dot(enamelN, halfVec3), 0.0, 1.0), 8.0);

                outRgb *= (0.90 + 0.12 * enamelDiff);
                outRgb += float3(0.11, 0.095, 0.085) * (softSheen * 0.55 + broadGlaze * 0.38);
                outRgb = mix(outRgb, float3(1.000, 0.996, 0.988), clamp(clearcoatSpec * 0.82 + rimBand * (0.42 + 0.52 * topLeftCatch), 0.0, 0.92));
                // 右下倒角背光厚度收暗，强化立体釉面起伏
                float undersideShade = (1.0 - puffyArch) * smoothstep(0.32, 0.95, 1.0 - topLeftCatch);
                outRgb *= (1.0 - undersideShade * 0.11);
            }

            // 标准 0.018 TPDF（三角形概率密度分布）防色带抖动
            float tpdfA = hash21(floor(fragCoord) + float2(13.0, 41.0));
            float tpdfB = hash21(floor(fragCoord) + float2(67.0, 19.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.25);
            outRgb = clamp(outRgb + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = outRgb * outAlpha;
            return half4(half3(premulRgb), half(outAlpha));
        }
    """

    /** 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。 */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 以下安全回退构造入口：不支持时返回 `null`。 */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}

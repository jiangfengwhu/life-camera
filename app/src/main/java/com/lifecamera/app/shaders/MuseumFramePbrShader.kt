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
            float bevelSpan = clamp(uFrameWidth * 0.95, 5.0, 16.0);
            float bevelT = clamp(edgeDist / bevelSpan, 0.0, 1.0);
            float rimBand = exp(-pow((edgeDist - 1.4) / 1.8, 2.0));

            // 午后柔光方向向量与柔和微倾高光
            float2 lightAxis = normalize(float2(-0.42 + tilt.x * 0.36, -0.82 + tilt.y * 0.28));
            float2 radialDir = normalize(p / max(halfRes, float2(1.0, 1.0)) + float2(0.0001, 0.0001));
            float topLeftCatch = clamp(dot(radialDir, lightAxis) * 0.5 + 0.5, 0.0, 1.0);
            float diagSheenCoord = dot(uv - float2(0.5, 0.5), float2(0.62, 0.78)) - (tilt.x * 0.14 + tilt.y * 0.10);
            float softSheen = exp(-pow((diagSheenCoord + 0.18) / 0.36, 2.0));

            // 极细腻棉纸/表面微纹理
            float fiberA = valueNoise(fragCoord * 0.28 + float2(7.3, 19.1));
            float fiberB = valueNoise(fragCoord * 0.74 + float2(31.4, 11.8));
            float microPaper = (fiberA * 0.55 + fiberB * 0.45) - 0.5;

            float3 outRgb = float3(1.0, 0.992, 0.976);
            float outAlpha = cardAlpha;

            if (uMaterialMode < 0.5) {
                // 0: 奶油珠光拍立得厚卡（Cream Polaroid Cotton Card）
                float3 creamTop = float3(1.000, 0.992, 0.976);   // #FFFDF9
                float3 creamBot = float3(0.980, 0.961, 0.925);   // #FAF5EC
                outRgb = mix(creamTop, creamBot, smoothstep(0.0, 1.0, uv.y) * 0.78);
                outRgb += float3(microPaper * 0.011);

                float pearlEdge = rimBand * (0.28 + 0.52 * topLeftCatch);
                outRgb += float3(0.032, 0.028, 0.022) * softSheen;
                outRgb = mix(outRgb, float3(1.000, 0.998, 0.992), pearlEdge * 0.55);
                float bottomLip = (1.0 - bevelT) * smoothstep(0.45, 0.95, uv.y);
                outRgb *= (1.0 - bottomLip * 0.035);
            } else if (uMaterialMode < 1.5) {
                // 1: 首尔磨砂清透亚克力磁吸块（Seoul Frosted Acrylic Block）
                float frostNoise = (valueNoise(fragCoord * 0.52 + float2(13.7, 29.3)) - 0.5) * 0.016;
                float3 acrylicBase = mix(
                    float3(0.968, 0.980, 0.996),
                    float3(0.930, 0.952, 0.982),
                    smoothstep(0.0, 1.0, uv.y) * 0.65
                ) + float3(frostNoise);

                float fresnelBevel = pow(clamp(1.0 - bevelT, 0.0, 1.0), 2.1);
                float iridPhase = uv.x * 0.55 + uv.y * 0.45 + tilt.x * 0.18 + tilt.y * 0.12;
                float3 iridEdge = subtleAcrylicIridescence(iridPhase);

                outRgb = acrylicBase;
                outRgb = mix(outRgb, iridEdge, fresnelBevel * 0.42);
                outRgb += float3(0.095, 0.105, 0.120) * (softSheen * 0.68);
                float glassSpec = rimBand * (0.45 + 0.55 * topLeftCatch);
                outRgb = mix(outRgb, float3(1.0, 1.0, 1.0), clamp(glassSpec * 0.78 + fresnelBevel * 0.25, 0.0, 0.92));
                outAlpha = cardAlpha * mix(0.95, 0.84, smoothstep(0.0, 1.0, bevelT));
            } else {
                // 2: 糖果奶油搪瓷圆角画卡（Seoul Pastel Enamel Frame）
                float3 butterEnamel = float3(1.000, 0.945, 0.737);  // #FFF1BC 柔黄油奶油
                float3 peachEnamel  = float3(1.000, 0.875, 0.835);  // #FFDFD5 柔蜜桃珊瑚
                float blendDir = clamp(uv.x * 0.42 + uv.y * 0.58 + tilt.x * 0.08, 0.0, 1.0);
                outRgb = mix(butterEnamel, peachEnamel, smoothstep(0.08, 0.92, blendDir));

                float puffyArch = sin(clamp(bevelT, 0.0, 1.0) * 1.5707963);
                float domeSheen = pow(clamp(topLeftCatch, 0.0, 1.0), 1.8) * (0.35 + 0.65 * (1.0 - bevelT));
                outRgb += float3(0.09, 0.08, 0.07) * (softSheen * 0.65 + domeSheen * 0.55);
                outRgb = mix(outRgb, float3(1.000, 0.996, 0.985), rimBand * (0.36 + 0.48 * topLeftCatch));
                outRgb *= mix(0.94, 1.01, puffyArch);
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

package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * 3D 照片画框 × 深炭灰微水泥展墙三级真实物理投影 AGSL 着色器（Android 13+，`minSdk = 33`）：
 * 彻底取代廉价均匀黑框模糊阴影，基于顶部 3600K 轨道射灯的真实 3D 几何与解析圆角矩形 SDF 合成三级物理阴影：
 * 1. **接触闭塞影（Tight Contact AO）**：
 *    紧贴画框底缘与背缘 `2..6dp` 的极深紧凑闭塞影，底边与底角最实、顶边极薄，让画框真实贴合微水泥墙面绝不悬空；
 * 2. **定向本影（Directional Umbra Core）**：
 *    沿顶部射灯向下投射（`10..18dp`），自带真实顶光轻微梯形扩张透视，近框缘清晰锐利、内核干净深沉；
 * 3. **柔和半影（Roughness-Modulated Penumbra Wash）**：
 *    随离墙距离自然向下扩散衰减（`22..38dp`），外缘结合微水泥墙面矿砂粗糙度微调制，并呈现与 3600K 暖光互补的
 *    偏冷深炭影色温反差（绝非脏灰或塑料黑晕）；
 * - 严格遵守 AGSL 生产红线：零屏幕空间偏导函数、严格 Premultiplied Alpha 输出、`0.018` TPDF 防色带抖动、
 *   `THERMAL_GUARD` 热降级零噪声轻量路径。
 */
object MuseumFrameWallShadowShader {

    /** Android 13 / API 33 AGSL RuntimeShader 最低系统版本。 */
    const val MIN_AGSL_SDK_INT: Int = 33

    /** 标准 OLED 暗部三角形概率密度分布（TPDF）防色带抖动系数。 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uCanvasSize;
        uniform float2 uFrameOrigin;
        uniform float2 uFrameSize;
        uniform float4 uContactAoParams;   // (offsetX_px, offsetY_px, spread_px, alpha)
        uniform float4 uUmbraParams;       // (offsetX_px, offsetY_px, blur_px, alpha)
        uniform float4 uPenumbraParams;    // (offsetX_px, offsetY_px, blur_px, alpha)
        uniform float4 uShadowMeta;        // (topEdgeRatio, trapezoidSpread, wallRoughnessMod, thermalGuard)
        uniform float3 uCoolShadowColor;   // 3600K 暖光互补偏冷深炭影基底色

        float hash21(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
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
            float r = min(radius, min(halfSize.x, halfSize.y) * 0.45);
            float2 q = abs(p) - (halfSize - float2(r, r));
            return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
        }

        half4 main(float2 fragCoord) {
            float2 canvasSize = max(uCanvasSize, float2(1.0, 1.0));
            float2 frameSize = max(uFrameSize, float2(2.0, 2.0));
            float2 halfFrame = frameSize * 0.5;
            float2 frameCenter = uFrameOrigin + halfFrame;

            // 画布四边宽幅平滑归零包络：按各方向真实外扩留白宽度平滑衰减至严格 0.0，彻底杜绝任何矩形暗框断层
            float padLeft = max(uFrameOrigin.x, 1.0);
            float padTop = max(uFrameOrigin.y, 1.0);
            float padRight = max(canvasSize.x - (uFrameOrigin.x + frameSize.x), 1.0);
            float padBottom = max(canvasSize.y - (uFrameOrigin.y + frameSize.y), 1.0);
            float fadeLeft = smoothstep(0.0, max(padLeft * 0.42, 18.0), fragCoord.x);
            float fadeRight = smoothstep(0.0, max(padRight * 0.42, 18.0), canvasSize.x - fragCoord.x);
            float fadeTop = smoothstep(0.0, max(padTop * 0.55, 10.0), fragCoord.y);
            float fadeBottom = smoothstep(0.0, max(padBottom * 0.38, 24.0), canvasSize.y - fragCoord.y);
            float edgeFade = fadeLeft * fadeRight * fadeTop * fadeBottom;
            if (edgeFade < 0.001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float topEdgeRatio = clamp(uShadowMeta.x, 0.04, 0.20);
            float trapezoidSpread = clamp(uShadowMeta.y, 0.0, 0.12);
            float wallRoughnessMod = clamp(uShadowMeta.z, 0.0, 1.0);
            float thermalGuard = step(0.5, uShadowMeta.w);

            // 相对画框中心的归一化纵坐标（-1 顶缘 .. +1 底缘），用于驱动单向顶光方向性与梯形扩张透视
            float2 relPos = fragCoord - frameCenter;
            float relYNorm = clamp(relPos.y / max(halfFrame.y, 1.0), -1.4, 1.8);
            float downFactor = clamp((relPos.y + halfFrame.y) / max(frameSize.y, 1.0), 0.0, 1.45);
            // 画框顶边之上的超出距离（px）：顶光直射下顶边上方仅保留 1..2.5dp 极细接触暗缝，严禁大片暗影
            float aboveTopEdgePx = max(-halfFrame.y - relPos.y, 0.0);

            // =========================================================================
            // 第一级：紧贴画框底缘与背缘的接触闭塞影（Tight Contact AO）
            // 顶边之上仅保留极细 1..2.5dp 贴墙接触暗缝，底边与左右下角扎实贴合微水泥墙面
            // =========================================================================
            float2 aoOffset = uContactAoParams.xy;
            float aoSpread = max(uContactAoParams.z, 1.0);
            float aoMaxAlpha = clamp(uContactAoParams.w, 0.0, 0.90);

            float2 pAo = relPos - aoOffset;
            float dAo = sdRoundBox(pAo, halfFrame + float2(aoSpread * 0.12, aoSpread * 0.14), aoSpread * 0.42);
            float aoFalloff = exp(-max(dAo, 0.0) / max(aoSpread * 0.42, 0.8));
            float topCreviceMask = exp(-aboveTopEdgePx / max(aoSpread * 0.40, 1.0));
            // 紧贴底边与左右下角自然加实，顶边压薄至极细暗缝 topEdgeRatio
            float bottomAnchor = mix(topEdgeRatio, 1.0, smoothstep(-0.75, 0.35, relYNorm));
            float cornerAnchor = 1.0 + 0.12 * smoothstep(0.60, 1.02, abs(relPos.x) / max(halfFrame.x, 1.0))
                * smoothstep(0.28, 0.95, relYNorm);
            float contactAoAlpha = clamp(aoFalloff * topCreviceMask * bottomAnchor * cornerAnchor * aoMaxAlpha, 0.0, 0.86);

            // =========================================================================
            // 第二级：沿顶部 3600K 射灯向下投射的定向本影（Directional Umbra Core，10..18dp）
            // 画框顶边之上严格归零，仅顺着顶光方向向下及左右下角自然外扩
            // =========================================================================
            float2 umbraOffset = uUmbraParams.xy;
            float umbraBlur = max(uUmbraParams.z, 1.5);
            float umbraMaxAlpha = clamp(uUmbraParams.w, 0.0, 0.72);

            float2 pUmbra = relPos - umbraOffset;
            float umbraTrapezoid = 1.0 + trapezoidSpread * downFactor;
            float2 umbraHalf = float2(halfFrame.x * umbraTrapezoid, halfFrame.y * (1.0 + trapezoidSpread * 0.22));
            float dUmbra = sdRoundBox(pUmbra, umbraHalf, umbraBlur * 0.52);
            // 近画框侧本影柔和紧凑，远离底缘向下延伸处顺滑柔化
            float localUmbraBlur = umbraBlur * (0.78 + 0.48 * smoothstep(0.15, 1.20, downFactor));
            float umbraCoverage = 1.0 - smoothstep(-localUmbraBlur * 0.30, localUmbraBlur * 1.18, dUmbra);
            // 单向顶光遮罩：relYNorm <= -0.96（含画框顶边及以上全区域）严格归零，绝不向上溢出暗影
            float umbraDirMask = smoothstep(-0.96, -0.28, relYNorm);
            float umbraAlpha = clamp(umbraCoverage * umbraDirMask * umbraMaxAlpha, 0.0, 0.62);

            // =========================================================================
            // 第三级：随离墙距离自然向下扩散的柔焦半影（Roughness-Modulated Penumbra Wash，22..38dp）
            // 宽阔柔和顺滑二次-高斯消融进微水泥颗粒中，顶边之上严格归零
            // =========================================================================
            float2 penumbraOffset = uPenumbraParams.xy;
            float penumbraBlur = max(uPenumbraParams.z, 4.0);
            float penumbraMaxAlpha = clamp(uPenumbraParams.w, 0.0, 0.48);

            float2 pPenumbra = relPos - penumbraOffset;
            float penumbraTrapezoid = 1.0 + trapezoidSpread * 1.45 * downFactor;
            float2 penumbraHalf = float2(halfFrame.x * penumbraTrapezoid, halfFrame.y * (1.0 + trapezoidSpread * 0.36));
            float dPenumbra = sdRoundBox(pPenumbra, penumbraHalf, penumbraBlur * 0.60);

            // 宽广自然高斯-二次平滑衰减，外缘无缝融入微水泥展墙
            float penNorm = clamp((dPenumbra + penumbraBlur * 0.24) / max(penumbraBlur * 1.45, 1.0), 0.0, 1.0);
            float penInv = 1.0 - penNorm;
            float penSmooth = penInv * penInv * (3.0 - 2.0 * penInv) * penInv;
            // 单向顶光半影遮罩：顶边及以上严格归零，向下顺滑展开
            float penumbraDirMask = smoothstep(-0.90, -0.15, relYNorm);
            float penumbraBase = clamp(penSmooth * penumbraDirMask, 0.0, 1.0);

            // 微水泥矿砂粗糙度对半影外缘的细微物理调制（仅作用于半影柔和过渡带，热降级时跳过采样）
            float roughnessModFactor = 1.0;
            if (thermalGuard < 0.5 && wallRoughnessMod > 0.01 && penumbraBase > 0.015 && penumbraBase < 0.88) {
                float coarsePlaster = valueNoise(fragCoord * 0.085 + float2(7.3, 19.1));
                float fineGrit = valueNoise(fragCoord * 0.34 + float2(29.7, 11.4));
                float wallGrain = (coarsePlaster * 0.55 + fineGrit * 0.45) - 0.5;
                float edgeBand = 4.0 * penumbraBase * (1.0 - penumbraBase);
                roughnessModFactor = clamp(1.0 + wallGrain * (0.24 * wallRoughnessMod) * edgeBand, 0.82, 1.18);
            }
            float penumbraAlpha = clamp(penumbraBase * roughnessModFactor * penumbraMaxAlpha, 0.0, 0.42);

            // =========================================================================
            // 三级物理阴影能量合成与纯中性暖炭黑融合（零冷蓝/青灰偏色，自然叠暗微水泥墙面）
            // =========================================================================
            float3 neutralBase = clamp(uCoolShadowColor, float3(0.002), float3(0.025));
            float3 aoColor = neutralBase * float3(0.52, 0.50, 0.48);
            float3 umbraColor = neutralBase * float3(0.76, 0.73, 0.70);
            float3 penumbraColor = neutralBase * float3(0.92, 0.88, 0.84);

            // 物理透射叠加（1 - (1-a1)(1-a2)(1-a3)），避免简单相加导致死黑断层
            float combinedAlpha = 1.0 - (1.0 - contactAoAlpha) * (1.0 - umbraAlpha) * (1.0 - penumbraAlpha);
            combinedAlpha = clamp(combinedAlpha * edgeFade, 0.0, 0.90);
            if (combinedAlpha < 0.0015) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float weightSum = max(contactAoAlpha + umbraAlpha + penumbraAlpha, 0.0001);
            float3 shadowRgb = (
                aoColor * contactAoAlpha +
                umbraColor * umbraAlpha +
                penumbraColor * penumbraAlpha
            ) / weightSum;

            // 标准 0.018 TPDF（三角形概率密度分布）OLED 暗部防色带抖动
            float tpdfA = hash21(floor(fragCoord) + float2(13.0, 41.0));
            float tpdfB = hash21(floor(fragCoord) + float2(67.0, 19.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.25);
            float ditheredAlpha = clamp(combinedAlpha + dither * smoothstep(0.0, 0.12, combinedAlpha), 0.0, 0.90);
            shadowRgb = clamp(shadowRgb + float3(dither * 0.35), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = shadowRgb * ditheredAlpha;
            return half4(half3(premulRgb), half(ditheredAlpha));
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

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

            // 画布边缘平滑归零包络，彻底杜绝任何外扩矩形硬裁切线
            float edgeDistX = min(fragCoord.x, canvasSize.x - fragCoord.x);
            float edgeDistY = min(fragCoord.y, canvasSize.y - fragCoord.y);
            float edgeFade = smoothstep(0.0, 14.0, min(edgeDistX, edgeDistY));
            if (edgeFade < 0.001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float topEdgeRatio = clamp(uShadowMeta.x, 0.08, 0.45);
            float trapezoidSpread = clamp(uShadowMeta.y, 0.0, 0.12);
            float wallRoughnessMod = clamp(uShadowMeta.z, 0.0, 1.0);
            float thermalGuard = step(0.5, uShadowMeta.w);

            // 相对画框中心的归一化纵坐标（-1 顶缘 .. +1 底缘），用于驱动底实顶薄与梯形扩张透视
            float2 relPos = fragCoord - frameCenter;
            float relYNorm = clamp(relPos.y / max(halfFrame.y, 1.0), -1.2, 1.6);
            float downFactor = clamp((relPos.y + halfFrame.y) / max(frameSize.y, 1.0), 0.0, 1.45);

            // =========================================================================
            // 第一级：紧贴画框底缘与背缘的接触闭塞影（Tight Contact AO，2..6dp）
            // 底边与底角最实、顶边极薄，消除任何画框悬空感
            // =========================================================================
            float2 aoOffset = uContactAoParams.xy;
            float aoSpread = max(uContactAoParams.z, 1.0);
            float aoMaxAlpha = clamp(uContactAoParams.w, 0.0, 0.95);

            float2 pAo = relPos - aoOffset;
            float dAo = sdRoundBox(pAo, halfFrame + float2(aoSpread * 0.16, aoSpread * 0.18), aoSpread * 0.42);
            float aoFalloff = exp(-max(dAo, 0.0) / max(aoSpread * 0.46, 0.8));
            // 紧贴底边与左右下角显著加实，顶边压薄至 topEdgeRatio
            float bottomAnchor = mix(topEdgeRatio, 1.0, smoothstep(-0.82, 0.36, relYNorm));
            float cornerAnchor = 1.0 + 0.14 * smoothstep(0.58, 1.02, abs(relPos.x) / max(halfFrame.x, 1.0))
                * smoothstep(0.25, 0.95, relYNorm);
            float contactAoAlpha = clamp(aoFalloff * bottomAnchor * cornerAnchor * aoMaxAlpha, 0.0, 0.92);

            // =========================================================================
            // 第二级：沿顶部 3600K 射灯向下投射的定向本影（Directional Umbra Core，10..18dp）
            // 真实顶光轻微梯形扩张透视 + 近框缘清晰锐利 + 随向下离框距离自然柔化
            // =========================================================================
            float2 umbraOffset = uUmbraParams.xy;
            float umbraBlur = max(uUmbraParams.z, 1.5);
            float umbraMaxAlpha = clamp(uUmbraParams.w, 0.0, 0.85);

            float2 pUmbra = relPos - umbraOffset;
            float umbraTrapezoid = 1.0 + trapezoidSpread * downFactor;
            float2 umbraHalf = float2(halfFrame.x * umbraTrapezoid, halfFrame.y * (1.0 + trapezoidSpread * 0.25));
            float dUmbra = sdRoundBox(pUmbra, umbraHalf, umbraBlur * 0.48);
            // 近画框侧本影边界更紧实清晰，远离底缘向下延伸处略微柔和
            float localUmbraBlur = umbraBlur * (0.72 + 0.46 * smoothstep(0.15, 1.20, downFactor));
            float umbraCoverage = 1.0 - smoothstep(-localUmbraBlur * 0.34, localUmbraBlur * 1.12, dUmbra);
            // 顶部射灯直射下，画框顶缘上方不产生向上本影
            float umbraDirMask = smoothstep(-1.02, -0.58, relYNorm);
            float umbraAlpha = clamp(umbraCoverage * umbraDirMask * umbraMaxAlpha, 0.0, 0.72);

            // =========================================================================
            // 第三级：随离墙距离自然向下扩散的柔和半影（Roughness-Modulated Penumbra Wash，22..38dp）
            // 外缘结合微水泥墙面矿砂粗糙度微调制 + 3600K 暖光互补偏冷深炭色温
            // =========================================================================
            float2 penumbraOffset = uPenumbraParams.xy;
            float penumbraBlur = max(uPenumbraParams.z, 4.0);
            float penumbraMaxAlpha = clamp(uPenumbraParams.w, 0.0, 0.65);

            float2 pPenumbra = relPos - penumbraOffset;
            float penumbraTrapezoid = 1.0 + trapezoidSpread * 1.65 * downFactor;
            float2 penumbraHalf = float2(halfFrame.x * penumbraTrapezoid, halfFrame.y * (1.0 + trapezoidSpread * 0.42));
            float dPenumbra = sdRoundBox(pPenumbra, penumbraHalf, penumbraBlur * 0.55);

            // 宽广自然高斯-平滑衰减
            float penNorm = clamp((dPenumbra + penumbraBlur * 0.28) / max(penumbraBlur * 1.48, 1.0), 0.0, 1.0);
            float penSmooth = (1.0 - penNorm) * (1.0 - penNorm) * (1.0 + 0.55 * (1.0 - penNorm));
            float penumbraDirMask = smoothstep(-0.96, -0.35, relYNorm);
            float penumbraBase = clamp(penSmooth * penumbraDirMask, 0.0, 1.0);

            // 微水泥矿砂粗糙度对半影外缘的细微物理调制（仅作用于半影柔和过渡带，热降级时跳过采样）
            float roughnessModFactor = 1.0;
            if (thermalGuard < 0.5 && wallRoughnessMod > 0.01 && penumbraBase > 0.015 && penumbraBase < 0.88) {
                float coarsePlaster = valueNoise(fragCoord * 0.085 + float2(7.3, 19.1));
                float fineGrit = valueNoise(fragCoord * 0.34 + float2(29.7, 11.4));
                float wallGrain = (coarsePlaster * 0.55 + fineGrit * 0.45) - 0.5;
                float edgeBand = 4.0 * penumbraBase * (1.0 - penumbraBase);
                roughnessModFactor = clamp(1.0 + wallGrain * (0.28 * wallRoughnessMod) * edgeBand, 0.78, 1.22);
            }
            float penumbraAlpha = clamp(penumbraBase * roughnessModFactor * penumbraMaxAlpha, 0.0, 0.52);

            // =========================================================================
            // 三级物理阴影能量合成与冷暖色温反差（3600K 暖墙光 ↔ 偏冷深炭影）
            // =========================================================================
            float3 coolBase = clamp(uCoolShadowColor, float3(0.004), float3(0.08));
            // 接触 AO 最深邃收敛；本影带克制冷炭深度；半影最外缘略带冷蓝灰微调以呼应 3600K 暖墙反差
            float3 aoColor = coolBase * float3(0.55, 0.58, 0.66);
            float3 umbraColor = coolBase * float3(0.85, 0.92, 1.06);
            float3 penumbraColor = coolBase * float3(1.10, 1.24, 1.48);

            // 物理透射叠加（1 - (1-a1)(1-a2)(1-a3)），避免简单相加导致死黑断层
            float combinedAlpha = 1.0 - (1.0 - contactAoAlpha) * (1.0 - umbraAlpha) * (1.0 - penumbraAlpha);
            combinedAlpha = clamp(combinedAlpha * edgeFade, 0.0, 0.94);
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
            float ditheredAlpha = clamp(combinedAlpha + dither * smoothstep(0.0, 0.12, combinedAlpha), 0.0, 0.94);
            shadowRgb = clamp(shadowRgb + float3(dither * 0.5), 0.0, 1.0);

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

package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 拍立得日光胶片显影与取景微胶片着色器（minSdk = 33，零 dFdx/dFdy，严格 Premultiplied Alpha）：
 * - Mode 0：取景框轻透日光胶片颗粒、柔和曝光微调与极克制光学暗角。
 * - Mode 1：950ms 物理级拍立得显影波（从清爽乳白/淡薄荷青暖日光潜影，自上而下伴随细腻液面波纹与胶片微颗粒，
 *   柔和浮现鲜活清晰的实拍影像；完成态 uProgress >= 0.999 严格早退返回全透明零残留）。
 */
object DarkroomDevelopShader {

    /** 拍立得显影标准时长（毫秒）。 */
    const val SILVER_HALIDE_DEVELOP_DURATION_MS: Int = 950

    /** 显影波前起点（顶部画幅外缘上方，确保 0f 时整张相纸处于清爽乳白潜影态）。 */
    const val WAVE_FRONT_START_Y: Float = -0.12f

    /** 显影波前跨度（从 -0.12f 扫至 +1.12f，保证 1f 时彻底扫出画幅底缘）。 */
    const val WAVE_FRONT_SPAN_Y: Float = 1.24f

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

        float valueNoise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash12(i);
            float b = hash12(i + float2(1.0, 0.0));
            float c = hash12(i + float2(0.0, 1.0));
            float d = hash12(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 centered = uv - float2(0.5, 0.5);
            float dist = length(centered);

            // 细腻胶片动态微颗粒
            float grain = hash12(fragCoord + fract(uTime * 17.3) * 193.0) - 0.5;

            if (uMode < 0.5) {
                // 取景框轻透胶片层（严格 Premultiplied Alpha）
                float vignette = smoothstep(0.42, 0.96, dist);
                float expDim = clamp(-uExposure * 0.12, 0.0, 0.38);
                float expLift = clamp(uExposure * 0.11, 0.0, 0.30);

                float3 veilColor = mix(float3(0.08, 0.10, 0.16), float3(1.0, 0.98, 0.95), step(0.0, uExposure));
                veilColor += float3(grain * 0.10);

                float alpha = clamp(vignette * 0.16 + expDim + expLift * 0.40 + abs(grain) * 0.035, 0.0, 0.55);
                float3 premulRgb = clamp(veilColor, 0.0, 1.0) * alpha;
                return half4(half3(premulRgb), half(alpha));
            } else {
                // 物理级拍立得日光显影波（uProgress: 0 -> 奶油白/微青潜影, 1 -> 鲜活通透实拍成片）
                float p = clamp(uProgress, 0.0, 1.0);
                if (p >= 0.999) {
                    return half4(0.0, 0.0, 0.0, 0.0);
                }

                // 显影药液流动微扰动（多频正弦波 + 轻盈云纹）
                float fluidNoise = valueNoise(float2(uv.x * 8.5 + uTime * 0.42, uv.y * 5.5 - uTime * 0.30));
                float waveRipple = sin(uv.x * 11.0 + uTime * 2.8) * 0.018
                    + cos(uv.x * 19.0 - uTime * 2.1 + uv.y * 5.0) * 0.010
                    + (fluidNoise - 0.5) * 0.022;

                // 自上而下推进的拍立得显影波前（uv.y = 0 顶部 -> uv.y = 1 底部）
                float waveFront = p * 1.24 - 0.12 + waveRipple;
                // unrevealed = 1.0 表示波前下方尚未显影的清爽乳白/微青潜影区；0.0 表示波前上方已显影区
                float unrevealed = smoothstep(waveFront - 0.18, waveFront + 0.14, uv.y);

                // 波前柔光反光带（meniscus）
                float endFade = 1.0 - smoothstep(0.84, 1.0, p);
                float meniscus = exp(-pow((uv.y - waveFront) * 11.5, 2.0)) * endFade;
                float fineRippleBand = exp(-pow((uv.y - (waveFront - 0.055)) * 18.0, 2.0)) * endFade * 0.38;

                // 富士 Instax / Dazz Cam 拍立得清爽潜影色板（乳白 + 淡薄荷青 + 暖日光微晕）
                float3 softMintLatent = float3(0.835, 0.910, 0.902);
                float3 creamLatent    = float3(0.955, 0.962, 0.945);
                float3 warmSunGlow    = float3(0.996, 0.945, 0.875);
                float3 prismHighlight = float3(0.998, 0.988, 0.965);

                float sunHalo = exp(-pow(length(uv - float2(0.48, 0.26)) * 1.35, 2.0));
                float paperCloud = valueNoise(uv * float2(12.0, 16.0));
                float3 latentColor = mix(softMintLatent, creamLatent, clamp(0.45 + sunHalo * 0.35 + paperCloud * 0.20, 0.0, 1.0));
                latentColor = mix(latentColor, warmSunGlow, clamp((1.0 - unrevealed) * 0.32 + sunHalo * 0.24, 0.0, 0.52));

                // 融合波前日光微光与细腻胶片颗粒
                float3 emulsionColor = mix(latentColor, prismHighlight, clamp(meniscus * 0.72 + fineRippleBand * 0.40, 0.0, 0.88));
                emulsionColor += float3(grain * 0.055, grain * 0.055, grain * 0.050);

                // 渐进显影透明度：波前下方呈现清爽奶油白/淡青潜影，波前上方迅速澄澈并随 p -> 1 归零
                float globalFade = 1.0 - smoothstep(0.78, 1.0, p);
                float filmSettle = (1.0 - p) * 0.16 * (1.0 - unrevealed);
                float edgeSoft = smoothstep(0.44, 0.96, dist) * 0.08 * globalFade;
                float finalAlpha = clamp(
                    unrevealed * (0.76 + 0.14 * (1.0 - p)) * globalFade
                        + meniscus * 0.40
                        + fineRippleBand * 0.18
                        + filmSettle
                        + edgeSoft,
                    0.0,
                    0.92
                );

                // 严格 Premultiplied Alpha 输出，杜绝半透明区域 RGB 溢出色偏
                float3 premulRgb = clamp(emulsionColor, 0.0, 1.0) * finalAlpha;
                return half4(half3(premulRgb), half(finalAlpha));
            }
        }
    """

    /** 将外部传入的显影进度安全钳位在 [0f, 1f]。 */
    fun clampProgress(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** 计算给定显影进度 [progress] 对应的自上而下显影波前中心 Y 归一化坐标。 */
    fun computeWaveFrontY(progress: Float): Float {
        val p = clampProgress(progress)
        return WAVE_FRONT_START_Y + p * WAVE_FRONT_SPAN_Y
    }

    /** 估算给定显影进度 [progress] 下的清爽潜影全局基准遮罩强度（0f 时最高，1f 时严格归零）。 */
    fun computeLatentVeilOpacity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= 0.999f) return 0f
        return ((1f - p) * 0.92f).coerceIn(0f, 0.92f)
    }

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

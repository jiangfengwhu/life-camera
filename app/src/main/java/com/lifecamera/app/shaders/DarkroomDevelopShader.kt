package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 暗房银盐化学显影与取景微胶片着色器（minSdk = 33，零 dFdx/dFdy，严格 Premultiplied Alpha）：
 * - Mode 0：取景框轻透日光银盐颗粒、柔和曝光微调与极克制光学暗角。
 * - Mode 1：950ms 物理级银盐药液显影波（从暖琥珀安全灯潜影与低反差暖棕相纸，自上而下伴随细腻药液波纹与银盐微颗粒，
 *   渐进显影出清晰锐利的实拍影像；完成态 uProgress >= 0.999 严格早退返回全透明零残留）。
 */
object DarkroomDevelopShader {

    /** 银盐药液化学显影标准时长（毫秒）。 */
    const val SILVER_HALIDE_DEVELOP_DURATION_MS: Int = 950

    /** 显影波前起点（顶部画幅外缘上方，确保 0f 时整张相纸处于暖琥珀潜影态）。 */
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

            // 细腻银盐动态微颗粒
            float grain = hash12(fragCoord + fract(uTime * 17.3) * 193.0) - 0.5;

            if (uMode < 0.5) {
                // 取景框轻透胶片层（严格 Premultiplied Alpha）
                float vignette = smoothstep(0.42, 0.96, dist);
                float expDim = clamp(-uExposure * 0.12, 0.0, 0.38);
                float expLift = clamp(uExposure * 0.11, 0.0, 0.30);

                float3 veilColor = mix(float3(0.08, 0.10, 0.16), float3(1.0, 0.97, 0.90), step(0.0, uExposure));
                veilColor += float3(grain * 0.12);

                float alpha = clamp(vignette * 0.18 + expDim + expLift * 0.42 + abs(grain) * 0.04, 0.0, 0.58);
                float3 premulRgb = clamp(veilColor, 0.0, 1.0) * alpha;
                return half4(half3(premulRgb), half(alpha));
            } else {
                // 物理级银盐药液显影波（uProgress: 0 -> 暖琥珀安全灯潜影, 1 -> 清透锐利实拍定影）
                float p = clamp(uProgress, 0.0, 1.0);
                if (p >= 0.999) {
                    return half4(0.0, 0.0, 0.0, 0.0);
                }

                // 药液流动微扰动（多频正弦波 + 低频液体云纹）
                float fluidNoise = valueNoise(float2(uv.x * 8.5 + uTime * 0.42, uv.y * 5.5 - uTime * 0.30));
                float waveRipple = sin(uv.x * 11.0 + uTime * 2.8) * 0.020
                    + cos(uv.x * 19.0 - uTime * 2.1 + uv.y * 5.0) * 0.011
                    + (fluidNoise - 0.5) * 0.026;

                // 自上而下推进的银盐化学显影波前（uv.y = 0 顶部 -> uv.y = 1 底部）
                float waveFront = p * 1.24 - 0.12 + waveRipple;
                // unrevealed = 1.0 表示波前下方尚未显影的暖琥珀潜影区；0.0 表示波前上方已显影区
                float unrevealed = smoothstep(waveFront - 0.18, waveFront + 0.14, uv.y);

                // 药液前锋湿润液面反光带（meniscus）
                float endFade = 1.0 - smoothstep(0.84, 1.0, p);
                float meniscus = exp(-pow((uv.y - waveFront) * 11.5, 2.0)) * endFade;
                float fineRippleBand = exp(-pow((uv.y - (waveFront - 0.055)) * 18.0, 2.0)) * endFade * 0.42;

                // 暖琥珀安全灯潜影色板（低反差暖棕棉纸相纸 + 局部暗房安全灯晕）
                float3 deepSepia   = float3(0.285, 0.180, 0.105);
                float3 warmAmber   = float3(0.545, 0.355, 0.195);
                float3 latentCream = float3(0.790, 0.635, 0.445);
                float3 liquidGold  = float3(0.935, 0.715, 0.395);

                float safelightHalo = exp(-pow(length(uv - float2(0.50, 0.28)) * 1.45, 2.0));
                float paperCloud = valueNoise(uv * float2(12.0, 16.0));
                float3 latentColor = mix(deepSepia, warmAmber, clamp(0.32 + safelightHalo * 0.46 + paperCloud * 0.22, 0.0, 1.0));
                latentColor = mix(latentColor, latentCream, clamp((1.0 - unrevealed) * 0.35 + safelightHalo * 0.18, 0.0, 0.55));

                // 融合液面琥珀波纹高光与银盐微颗粒
                float3 emulsionColor = mix(latentColor, liquidGold, clamp(meniscus * 0.78 + fineRippleBand * 0.45, 0.0, 0.92));
                emulsionColor += float3(grain * 0.085, grain * 0.075, grain * 0.055);

                // 渐进显影透明度：波前下方保留厚重暖琥珀潜影，波前上方迅速澄澈并随 p -> 1 归零
                float globalFade = 1.0 - smoothstep(0.78, 1.0, p);
                float silverSettle = (1.0 - p) * 0.20 * (1.0 - unrevealed);
                float edgeVignette = smoothstep(0.40, 0.92, dist) * 0.14 * globalFade;
                float finalAlpha = clamp(
                    unrevealed * (0.78 + 0.14 * (1.0 - p)) * globalFade
                        + meniscus * 0.46
                        + fineRippleBand * 0.22
                        + silverSettle
                        + edgeVignette,
                    0.0,
                    0.94
                );

                // 严格 Premultiplied Alpha 输出，杜绝半透明区域 RGB 溢出色偏
                float3 premulRgb = clamp(emulsionColor, 0.0, 1.0) * finalAlpha;
                return half4(half3(premulRgb), half(finalAlpha));
            }
        }
    """

    /** 将外部传入的显影进度安全钳位在 [0f, 1f]。 */
    fun clampProgress(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** 计算给定显影进度 [progress] 对应的自上而下化学显影波前中心 Y 归一化坐标。 */
    fun computeWaveFrontY(progress: Float): Float {
        val p = clampProgress(progress)
        return WAVE_FRONT_START_Y + p * WAVE_FRONT_SPAN_Y
    }

    /** 估算给定显影进度 [progress] 下的暖琥珀潜影全局基准遮罩强度（0f 时最高，1f 时严格归零）。 */
    fun computeLatentVeilOpacity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= 0.999f) return 0f
        return ((1f - p) * 0.92f).coerceIn(0f, 0.92f)
    }

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * AGSL 拍立得/富士胶片日光显影与取景微胶片着色器（minSdk = 33，零屏幕空间偏导，严格 Premultiplied Alpha，0.018 TPDF OLED 防色带抖动）：
 * - Mode 0：取景框轻透日光胶片颗粒、柔和曝光微调与极克制光学暗角。
 * - Mode 1：950ms 拍立得/富士胶片日光显影波（从清爽奶白与淡青暖潜影自上而下柔和显影出鲜活照片，
 *   类似富士 Instax / Dazz Cam 吐片显影感；完成态 uProgress >= 0.999 严格早退返回全透明零残留）。
 */
object DarkroomDevelopShader {

    /** Google Filament 标准 0.018 TPDF OLED 暗部防色带抖动幅度。 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = AgslRuntimeGuard.OLED_TPDF_DITHER_AMPLITUDE

    /** 胶片日光显影标准时长（毫秒）。 */
    const val SILVER_HALIDE_DEVELOP_DURATION_MS: Int = 950

    /** 显影波前起点（顶部画幅外缘上方，确保 0f 时整张相纸处于清爽奶白潜影态）。 */
    const val WAVE_FRONT_START_Y: Float = -0.12f

    /** 显影波前跨度（从 -0.12f 扫至 +1.12f，保证 1f 时彻底扫出画幅底缘）。 */
    const val WAVE_FRONT_SPAN_Y: Float = 1.24f

    /** 星空显影抵达画框顶部最后 8% 区间：星尘定影微闪起止阈值与峰值透明度。 */
    const val FIXATION_SHEEN_START: Float = 0.92f
    const val FIXATION_SHEEN_END: Float = 1.00f
    const val FIXATION_SHEEN_PEAK_ALPHA: Float = 0.22f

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

            // 细腻胶片微颗粒与 0.018 TPDF（三角形概率密度分布）OLED 暗部防色带抖动
            float grain = hash12(fragCoord + fract(uTime * 17.3) * 193.0) - 0.5;
            float tpdfA = hash12(floor(fragCoord) + float2(13.0, 29.0));
            float tpdfB = hash12(floor(fragCoord) + float2(47.0, 19.0));
            float tpdfDither = (tpdfA - tpdfB) * (0.018 * 0.25);

            if (uMode < 0.5) {
                // 取景框轻透胶片层（严格 Premultiplied Alpha）
                float vignette = smoothstep(0.42, 0.96, dist);
                float expDim = clamp(-uExposure * 0.12, 0.0, 0.38);
                float expLift = clamp(uExposure * 0.11, 0.0, 0.30);

                float3 veilColor = mix(float3(0.08, 0.10, 0.16), float3(1.0, 0.97, 0.90), step(0.0, uExposure));
                veilColor += float3(grain * 0.12 + tpdfDither);

                float alpha = clamp(vignette * 0.18 + expDim + expLift * 0.42 + abs(grain) * 0.04, 0.0, 0.58);
                float3 premulRgb = clamp(veilColor, 0.0, 1.0) * alpha;
                return half4(half3(premulRgb), half(alpha));
            } else if (uMode < 1.5) {
                // 拍立得/富士胶片日光显影波（uProgress: 0 -> 清爽奶白/淡青暖潜影, 1 -> 清透鲜活实拍）
                float p = clamp(uProgress, 0.0, 1.0);
                if (p >= 0.999) {
                    return half4(0.0, 0.0, 0.0, 0.0);
                }

                // 柔和药膜显影微流动（自然柔和波纹）
                float fluidNoise = valueNoise(float2(uv.x * 7.5 + uTime * 0.36, uv.y * 5.0 - uTime * 0.25));
                float waveRipple = sin(uv.x * 9.5 + uTime * 2.4) * 0.018
                    + cos(uv.x * 16.0 - uTime * 1.8 + uv.y * 4.5) * 0.010
                    + (fluidNoise - 0.5) * 0.022;

                // 自上而下柔和推进的日光显影波前（uv.y = 0 顶部 -> uv.y = 1 底部）
                float waveFront = p * 1.24 - 0.12 + waveRipple;
                // unrevealed = 1.0 表示波前下方尚未显影的清爽奶白/淡青潜影区；0.0 表示波前上方已显影区
                float unrevealed = smoothstep(waveFront - 0.20, waveFront + 0.16, uv.y);

                // 显影前锋柔和日光珠光带
                float endFade = 1.0 - smoothstep(0.84, 1.0, p);
                float meniscus = exp(-pow((uv.y - waveFront) * 10.5, 2.0)) * endFade;
                float fineRippleBand = exp(-pow((uv.y - (waveFront - 0.06)) * 16.0, 2.0)) * endFade * 0.36;

                // 清爽拍立得/富士潜影色板（奶白底 + 淡青薄荷冷调 + 柔和暖奶油光晕）
                float3 milkyCream   = float3(0.965, 0.962, 0.945);
                float3 softMintCyan = float3(0.855, 0.935, 0.922);
                float3 warmDaylight = float3(0.992, 0.955, 0.905);
                float3 pearlPeach   = float3(1.000, 0.968, 0.938);

                float daylightHalo = exp(-pow(length(uv - float2(0.50, 0.28)) * 1.35, 2.0));
                float cloud = valueNoise(uv * float2(10.0, 14.0));
                float3 latentColor = mix(softMintCyan, milkyCream, clamp(0.45 + cloud * 0.35 + daylightHalo * 0.20, 0.0, 1.0));
                latentColor = mix(latentColor, warmDaylight, clamp((1.0 - unrevealed) * 0.38 + daylightHalo * 0.22, 0.0, 0.58));

                // 融合显影前锋柔光与细腻胶片微颗粒
                float3 emulsionColor = mix(latentColor, pearlPeach, clamp(meniscus * 0.72 + fineRippleBand * 0.40, 0.0, 0.90));
                emulsionColor += float3(grain * 0.045, grain * 0.045, grain * 0.040);

                // 渐进显影透明度：波前下方保留清爽奶白/淡青潜影，波前上方迅速澄澈并随 p -> 1 严格归零
                float globalFade = 1.0 - smoothstep(0.78, 1.0, p);
                float gentleMist = (1.0 - p) * 0.16 * (1.0 - unrevealed);
                float finalAlpha = clamp(
                    unrevealed * (0.80 + 0.12 * (1.0 - p)) * globalFade
                        + meniscus * 0.38
                        + fineRippleBand * 0.18
                        + gentleMist,
                    0.0,
                    0.92
                );

                // 严格 Premultiplied Alpha 输出，杜绝半透明区域 RGB 溢出色偏
                float3 premulRgb = clamp(emulsionColor + float3(tpdfDither), 0.0, 1.0) * finalAlpha;
                return half4(half3(premulRgb), half(finalAlpha));
            } else {
                // Mode 2：星空画框内月光洗片显影波（自底部 uv.y = 1.0 向顶部 uv.y = 0.0 柔和升起，前沿叠加极细腻星光柔辉扫光线）
                float p = clamp(uProgress, 0.0, 1.0);
                if (p >= 0.999) {
                    return half4(0.0, 0.0, 0.0, 0.0);
                }

                // 细腻星夜药膜微涌波纹（纯解析无屏幕空间偏导）
                float starNoise = valueNoise(float2(uv.x * 6.5 + uTime * 0.32, uv.y * 5.2 + uTime * 0.24));
                float waveRipple = sin(uv.x * 8.5 + uTime * 2.1) * 0.012
                    + cos(uv.x * 15.0 - uTime * 1.6) * 0.006
                    + (starNoise - 0.5) * 0.014;

                // 自画框底缘升起至顶缘（1.10 -> -0.14）
                float waveFront = 1.10 - p * 1.24 + waveRipple;
                // unrevealed = 1.0 表示波前上方尚未显影的朦胧星夜暗影区；0.0 表示波前下方已清晰浮现区
                float unrevealed = 1.0 - smoothstep(waveFront - 0.15, waveFront + 0.12, uv.y);

                // 显影前沿星光柔辉扫光线（锐利星银细核 + 宽柔月光晕 + 横向呼吸星芒）
                float edgeEnv = smoothstep(0.0, 0.08, p) * (1.0 - smoothstep(0.86, 1.0, p));
                float distToFront = uv.y - waveFront;
                float scanCore = exp(-pow(distToFront * 48.0, 2.0)) * edgeEnv;
                float scanHalo = exp(-pow(distToFront * 12.5, 2.0)) * edgeEnv;
                float shimmer = 0.80 + 0.20 * sin(uv.x * 22.0 - uTime * 3.8);
                float centerFocus = 0.72 + 0.28 * exp(-pow((uv.x - 0.5) * 2.2, 2.0));
                float starlightScanline = (scanCore * 0.92 + scanHalo * 0.38) * shimmer * centerFocus;

                // 朦胧星夜暗影色板（深邃午夜蓝黑 + 星雾银蓝 + 极细腻月光扫光色）
                float3 midnightShadow = float3(0.045, 0.062, 0.115);
                float3 starlightMist  = float3(0.115, 0.160, 0.265);
                float3 silverCore     = float3(0.910, 0.955, 1.000);
                float3 moonlightWarm  = float3(1.000, 0.925, 0.765);

                float mistCloud = valueNoise(uv * float2(9.0, 12.0) + float2(0.0, uTime * 0.15));
                float3 shadowColor = mix(midnightShadow, starlightMist, clamp(0.32 + mistCloud * 0.45, 0.0, 1.0));
                float3 scanColor = mix(silverCore, moonlightWarm, clamp(0.28 + 0.22 * sin(uv.x * 6.0 + uTime), 0.0, 0.52));

                float shadowFade = 1.0 - smoothstep(0.82, 1.0, p);
                float shadowAlpha = unrevealed * (0.84 + 0.10 * (1.0 - p)) * shadowFade;
                float trailingVeil = (1.0 - p) * 0.14 * (1.0 - unrevealed) * shadowFade;
                float scanAlpha = clamp(starlightScanline * 0.82, 0.0, 0.85);

                // 显影抵达顶部最后 8% 区间（p ∈ [0.92, 1.0)）：星尘定影高光漫反射（柔和起落，p >= 0.999 已早退归零）
                float fixT = clamp((p - 0.92) / 0.08, 0.0, 1.0);
                float fixationEnv = smoothstep(0.0, 0.36, fixT) * (1.0 - smoothstep(0.36, 1.0, fixT));
                float fixRadial = exp(-pow(length((uv - float2(0.50, 0.42)) * float2(1.15, 1.05)) * 1.45, 2.0));
                float fixDiag = exp(-pow(((uv.x * 0.65 + uv.y * 0.35) - (0.35 + fixT * 0.38)) * 3.8, 2.0));
                float dustCell = valueNoise(uv * float2(26.0, 34.0) + float2(uTime * 0.25, -uTime * 0.18));
                float stardustSparkle = smoothstep(0.76, 0.96, dustCell) * 0.42;
                float fixationSheen = fixationEnv * (0.42 + 0.46 * fixRadial + 0.32 * fixDiag + stardustSparkle);
                float fixationAlpha = clamp(fixationSheen * 0.18, 0.0, 0.22);
                float3 fixationColor = mix(silverCore, moonlightWarm, clamp(0.45 + 0.35 * fixDiag, 0.0, 0.85));

                float baseAlpha = clamp(shadowAlpha + trailingVeil + scanAlpha * (1.0 - shadowAlpha * 0.45), 0.0, 0.94);
                float finalAlpha = clamp(baseAlpha + fixationAlpha * (1.0 - baseAlpha * 0.50), 0.0, 0.95);
                float scanWeight = clamp(scanAlpha / max(baseAlpha, 0.001), 0.0, 1.0);
                float3 baseColor = mix(shadowColor, scanColor, scanWeight);
                float fixWeight = clamp(fixationAlpha / max(finalAlpha, 0.001), 0.0, 1.0);
                float3 blendedColor = mix(baseColor, fixationColor, fixWeight);
                blendedColor += float3(grain * 0.032, grain * 0.032, grain * 0.038);

                // 严格 Premultiplied Alpha 输出
                float3 premulRgb = clamp(blendedColor + float3(tpdfDither), 0.0, 1.0) * finalAlpha;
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

    /**
     * 计算显影完成前最后 8% 区间（`progress ∈ [0.92f, 1.0f)`）的星尘定影高光漫反射包络强度（0f..1f）：
     * - `progress < 0.92f` 或 `progress >= 0.999f` 严格归零，杜绝提前亮起或定影残留；
     * - 区间内平滑上升至 `p ≈ 0.95f` 后柔和自然回落，与 AGSL Mode 2 `fixationEnv` 保持一致。
     */
    fun computeFixationSheenIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p < FIXATION_SHEEN_START || p >= 0.999f) return 0f
        val t = ((p - FIXATION_SHEEN_START) / (FIXATION_SHEEN_END - FIXATION_SHEEN_START)).coerceIn(0f, 1f)
        val rise = smoothstep(0f, 0.36f, t)
        val fall = 1f - smoothstep(0.36f, 1f, t)
        return (rise * fall).coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。 */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 以下安全回退构造入口：不支持时返回 `null`。 */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}

package com.lifecamera.app.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * 纯净高密度「像素针瀑布」入框显影原生 AGSL 着色器（Android 13+ API 33+）：
 * - 严守「只保留纯净像素针瀑布，彻底零多余叠加特效」视觉红线：
 *   100% 从真实照片像素 `uContent` 采样原图真实 RGB 色彩，绝不染色、不叠加胶片带、齿孔、体积光束、散景或色散光晕；
 * - 总时长收紧至轻盈干脆的 `1350ms`（由 [TOTAL_DURATION_MS] 定义），采用三段自然物理节奏：
 *   1. **启幕涌现（`0.00 -> 0.22`，约 297ms）**：高密度双层微米级纵向像素针（带错落相位与自然速度差）
 *      从照片对应列真实像素涌现并拉出丝滑原色微光丝线；
 *   2. **像素针瀑布倾泻与逐列沉降（`0.22 -> 0.78`，约 756ms）**：高密像素针沿纵向重力流线
 *      （带极克制中心微收敛张力，无强白爆光团）流畅滑落并逐列精准归位到目标像素坐标，长拖尾随速度自然衰减变短；
 *   3. **精密定格成片（`0.78 -> 1.00`，约 297ms）**：余留极细像素针丝滑收束为 1:1 锐利原图；
 * - **零开销首尾早退契约**：`uProgress <= 0.001` 与 `uProgress >= 0.995` 时立即直出原图，绝对零闪烁、零色偏；
 * - **Android 13+ AGSL 生产红线**：零屏幕空间偏导、严格 Premultiplied Alpha 输出、保留 `0.018` TPDF 微抖动防 OLED 暗部色带。
 */
object PhotoDissolveRebuildShader {

    /** 纯净像素针瀑布入框显影总时长（毫秒）。 */
    const val TOTAL_DURATION_MS: Int = 1350

    /** 第一段「启幕涌现」结束进度（`0.00 -> 0.22`，约 297ms）。 */
    const val STAGE1_END_PROGRESS: Float = 0.22f

    /** 第二段「像素针瀑布倾泻与逐列沉降」结束进度（`0.22 -> 0.78`，约 756ms）。 */
    const val STAGE2_END_PROGRESS: Float = 0.78f

    /** 起始静止态零开销直出阈值（小于等于此值时直出 1:1 锐利原图）。 */
    const val IDLE_START_THRESHOLD: Float = 0.001f

    /** 完成定格零开销直出阈值（大于等于此值时直出 1:1 锐利原图，零视觉残留）。 */
    const val COMPLETION_ZERO_THRESHOLD: Float = 0.995f

    /** OLED 暗部防色带三角形概率密度（TPDF）微抖动幅值。 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform shader uContent;
        uniform float2 uResolution;
        uniform float uTime;
        uniform float uProgress;

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            p *= p + p;
            return fract(p);
        }

        float hash21(float2 p) {
            float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        float3 samplePhotoRgb(float2 coord, float2 res) {
            float2 safeCoord = clamp(coord, float2(0.0), res - float2(1.0));
            half4 tex = uContent.eval(safeCoord);
            float a = max(float(tex.a), 0.0001);
            return clamp(float3(tex.rgb) / a, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float p = clamp(uProgress, 0.0, 1.0);
            float2 res = max(uResolution, float2(1.0, 1.0));
            if (fragCoord.x < 0.0 || fragCoord.y < 0.0 || fragCoord.x >= res.x || fragCoord.y >= res.y) {
                return half4(0.0);
            }
            if (p <= 0.001 || p >= 0.995) {
                return uContent.eval(fragCoord);
            }

            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;

            half4 originalSample = uContent.eval(clamp(fragCoord, float2(0.0), res - float2(1.0)));
            float originalAlpha = clamp(float(originalSample.a), 0.0, 1.0);
            float3 originalRgb = clamp(float3(originalSample.rgb) / max(originalAlpha, 0.0001), 0.0, 1.0);

            // 三段物理节奏包络：
            // 1. 启幕涌现（0.00 -> 0.22）
            // 2. 像素针瀑布倾泻与逐列沉降（0.22 -> 0.78）
            // 3. 精密定格成片（0.78 -> 1.00）
            float emergePhase = clamp(p / 0.22, 0.0, 1.0);
            float settleLock = smoothstep(0.78, 0.985, p);
            float activeEnvelope = smoothstep(0.001, 0.045, p) * (1.0 - smoothstep(0.92, 0.995, p));

            // 极克制中心微收敛张力（无强白爆光团，归位时自然归零为 1:1 坐标）
            float centerTension = sin(p * 3.14159265) * (1.0 - smoothstep(0.56, 0.92, p)) * 0.032;
            float streamX = 0.5 + (uv.x - 0.5) / max(1.0 - centerTension * (1.0 - uv.y * 0.45), 0.92);
            float safeStreamX = clamp(streamX, 0.0, 1.0);

            // 高密度双层微米级纵向像素针列（主列 168 列 + 超细次列 296 列，随画幅宽高比自适应）
            float primaryCols = clamp(168.0 * max(aspect, 0.75), 120.0, 240.0);
            float colCoordA = safeStreamX * primaryCols;
            float colIdA = floor(colCoordA);
            float colFracA = fract(colCoordA) - 0.5;
            float colRandA = hash11(colIdA * 1.37 + 13.7);
            float colRandA2 = hash11(colIdA * 2.91 + 5.3);

            // 错落相位与自然速度差：中央列略先启动，每列独立重力滑落并逐列精准归位
            float centerDist = abs(safeStreamX - 0.5) * 2.0;
            float colDelayA = (centerDist * 0.10 + colRandA * 0.18);
            float colSpeedA = 0.84 + colRandA2 * 0.44;
            float colDurationA = clamp(0.62 / colSpeedA, 0.36, 0.68);
            float colLocalA = clamp((p - colDelayA) / colDurationA, 0.0, 1.0);
            float colSettleA = 1.0 - pow(1.0 - colLocalA, 3.1);
            float colRemainA = 1.0 - colSettleA;

            // 纵向重力流线偏移与速度衰减拖尾长度
            float dropTravelA = (0.42 + colRandA2 * 0.36) * colRemainA;
            float velocityA = clamp(colRemainA * (0.45 + 0.55 * emergePhase) * (1.0 - settleLock), 0.0, 1.0);
            float trailLengthA = (0.045 + 0.24 * velocityA) * (0.75 + 0.50 * colRandA);

            // 主像素针真实照片采样（针尖 + 3 步速度衰减拖尾，100% 还原对应列真实 RGB）
            float2 headCoordA = float2(safeStreamX, uv.y - dropTravelA) * res;
            float3 headRgbA = samplePhotoRgb(headCoordA, res);
            float3 trailRgb1 = samplePhotoRgb(float2(safeStreamX, uv.y - dropTravelA - trailLengthA * 0.32) * res, res);
            float3 trailRgb2 = samplePhotoRgb(float2(safeStreamX, uv.y - dropTravelA - trailLengthA * 0.66) * res, res);
            float3 trailRgb3 = samplePhotoRgb(float2(safeStreamX, uv.y - dropTravelA - trailLengthA) * res, res);
            float3 needleFlowRgbA = headRgbA * 0.46 + trailRgb1 * 0.28 + trailRgb2 * 0.17 + trailRgb3 * 0.09;

            // 微米级像素针横向锐度与纵向流动微脉冲（沉降归位时平滑展开为连续原图）
            float needleSharpA = mix(exp(-colFracA * colFracA * 18.0), 1.0, smoothstep(0.68, 0.98, colSettleA));
            float cascadeFrontA = smoothstep(0.0, 0.16, colLocalA)
                * smoothstep(1.0 - colSettleA * 1.18 - 0.16, 1.0 - colSettleA * 1.18 + 0.24, 1.0 - uv.y + dropTravelA);
            float dashPhaseA = uv.y * (18.0 + colRandA * 10.0) - (uTime * 5.2 + p * 11.0) * colSpeedA;
            float dashMaskA = mix(0.62 + 0.38 * sin(dashPhaseA * 3.14159265) * 0.5 + 0.19, 1.0, smoothstep(0.58, 0.95, colSettleA));
            float needleWeightA = clamp(needleSharpA * dashMaskA * max(cascadeFrontA, colSettleA), 0.0, 1.0);

            // 超细次级微丝针列（296 列，丰富瀑布微米级层次感与错落光泽，同样 100% 采样原图真实像素）
            float fineCols = clamp(296.0 * max(aspect, 0.75), 210.0, 380.0);
            float colCoordB = safeStreamX * fineCols + 11.7;
            float colIdB = floor(colCoordB);
            float colFracB = fract(colCoordB) - 0.5;
            float colRandB = hash11(colIdB * 2.17 + 19.4);
            float colDelayB = (centerDist * 0.08 + colRandB * 0.22);
            float colLocalB = clamp((p - colDelayB) / 0.58, 0.0, 1.0);
            float colSettleB = 1.0 - pow(1.0 - colLocalB, 2.8);
            float dropTravelB = (0.34 + colRandB * 0.30) * (1.0 - colSettleB);
            float needleSharpB = exp(-colFracB * colFracB * 28.0);
            float fineStrandVis = needleSharpB * smoothstep(0.0, 0.14, colLocalB) * (1.0 - smoothstep(0.72, 0.98, colSettleB));
            float3 fineNeedleRgb = samplePhotoRgb(float2(safeStreamX, uv.y - dropTravelB) * res, res);

            // 深邃暗画布基底（启幕时像素针自暗幕涌现，随逐列沉降完全退场）
            float3 darkBackdrop = float3(0.032, 0.032, 0.036);
            float columnReveal = smoothstep(0.05, 0.96, colSettleA);

            // 针尖原色能量微提（严格基于照片自身 RGB，绝不染成琥珀/橙黄）
            float tipShimmer = 1.0 + 0.14 * velocityA * needleSharpA * (1.0 - columnReveal);
            float3 primaryWaterfallRgb = mix(darkBackdrop, needleFlowRgbA * tipShimmer, needleWeightA);
            float3 waterfallRgb = clamp(primaryWaterfallRgb + fineNeedleRgb * (fineStrandVis * 0.34), 0.0, 1.0);

            // 逐列归位混合至 1:1 锐利原图，确保第三段（0.78 -> 1.00）丝滑精密定格
            float lockBlend = max(smoothstep(0.84, 0.99, colSettleA), settleLock);
            float3 stageRgb = mix(waterfallRgb, originalRgb, lockBlend);
            float3 outRgb = mix(originalRgb, stageRgb, activeEnvelope);

            // 保留 0.018 TPDF 三角概率密度微抖动，防止 OLED 暗部色带（尾段自然衰减归零）
            float n1 = hash21(floor(fragCoord) + float2(7.0, 23.0));
            float n2 = hash21(floor(fragCoord) + float2(59.0, 17.0));
            float dither = (n1 - n2) * (0.018 * 0.25) * activeEnvelope * (1.0 - settleLock);
            outRgb = clamp(outRgb + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = min(outRgb * originalAlpha, float3(originalAlpha));
            return half4(half3(premulRgb), half(originalAlpha));
        }
    """

    /** 将外部传入的动画进度安全钳位在 [0f, 1f]。 */
    fun clampProgress(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** 校验是否处于首尾零开销直出静止态（`progress <= 0.001f || progress >= 0.995f`）。 */
    fun shouldSkipEffect(progress: Float): Boolean {
        val p = clampProgress(progress)
        return p <= IDLE_START_THRESHOLD || p >= COMPLETION_ZERO_THRESHOLD
    }

    /** 校验是否已到达 100% 精密定格完成态（`progress >= 0.995f`）。 */
    fun isCompleteAndZeroed(progress: Float): Boolean =
        clampProgress(progress) >= COMPLETION_ZERO_THRESHOLD

    /** 第一段「启幕涌现」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.00f, 0.22f]`）。 */
    fun computeEmergeProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return (p / STAGE1_END_PROGRESS).coerceIn(0f, 1f)
    }

    /** 第二段「像素针瀑布倾泻与逐列沉降」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.22f, 0.78f]`）。 */
    fun computeCascadeProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return ((p - STAGE1_END_PROGRESS) / (STAGE2_END_PROGRESS - STAGE1_END_PROGRESS)).coerceIn(0f, 1f)
    }

    /** 第三段「精密定格成片」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.78f, 1.00f]`）。 */
    fun computeSettleProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return ((p - STAGE2_END_PROGRESS) / (1f - STAGE2_END_PROGRESS)).coerceIn(0f, 1f)
    }

    /** 像素针瀑布整体活跃强度（首尾严格归零，中段平滑达峰）。 */
    fun computeNeedleCascadeIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (shouldSkipEffect(p)) return 0f
        return (smoothstep(IDLE_START_THRESHOLD, 0.16f, p) * (1f - smoothstep(STAGE2_END_PROGRESS, COMPLETION_ZERO_THRESHOLD, p)))
            .coerceIn(0f, 1f)
    }

    /**
     * 外围附加光晕强度：严守「只保留纯净像素针瀑布，不需要其他任何附加光晕特效」红线，恒返回 `0f`。
     */
    @Suppress("UNUSED_PARAMETER")
    fun computeOuterAuraHaloIntensity(progress: Float): Float = 0f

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

    /** 构建绑定真实照片内容 `uContent` 的像素针瀑布 [RenderEffect]。 */
    fun createRenderEffect(
        shader: RuntimeShader,
        width: Float,
        height: Float,
        timeSeconds: Float,
        progress: Float,
    ): RenderEffect {
        shader.setFloatUniform("uResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", timeSeconds)
        shader.setFloatUniform("uProgress", clampProgress(progress))
        return RenderEffect.createRuntimeShaderEffect(shader, "uContent")
    }

    /**
     * 安全构建像素针瀑布 [RenderEffect]：
     * 当 `shader == null`、API < 33、尺寸非法或处于首尾静止态（`progress <= 0.001f || progress >= 0.995f`）时
     * 直接返回 `null`，零离屏 GPU 合成开销直出 1:1 锐利原图。
     */
    fun createRenderEffectOrNull(
        shader: RuntimeShader?,
        width: Float,
        height: Float,
        timeSeconds: Float,
        progress: Float,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): RenderEffect? {
        if (shader == null || !isAgslSupported(sdkInt) || shouldSkipEffect(progress)) return null
        if (width <= 1f || height <= 1f) return null
        return runCatching {
            createRenderEffect(shader, width, height, timeSeconds, progress)
        }.getOrNull()
    }
}

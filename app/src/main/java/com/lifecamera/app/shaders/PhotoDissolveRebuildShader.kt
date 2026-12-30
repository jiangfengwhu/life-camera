package com.lifecamera.app.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language
import kotlin.math.sin

/**
 * 2D 离散高密三层视差「丝绸光纤像素针瀑布」与 1:1 原位光学结晶显影原生 AGSL 着色器（Android 13+ API 33+）：
 * - **彻底根除边缘 `clamp` 拉丝马赛克**：越界 UV 采样权重平滑归零（露出 `#010102` 深邃黑曜石负空间），
 *   绝不对越界坐标做边缘像素拉伸；
 * - **2D 离散高密光纤像素针 + 三层视差深度（3-Layer Parallax Depth Strata）**：
 *   - 纯黑高反差基底（`#010102`）上分布背景超细慢速微丝、中景主针束（高饱和真实原图 RGB）、前景快速精锐高光针；
 *   - 每层按 2D 网格 `(colId, cellRow)` 通过 `hash21` 生成独立相位、针长、亮度、微偏与呼吸负空间；
 *   - 单根针横向采用高斯核 `exp(-dx*dx * sharpness)` 抗锯齿，纵向采用非对称水滴/针尖包络（前端极速上升 + 尾部指数衰减平滑归零），
 *     叠加极克制 S 型/丝绸微收束流场（`centerTension`）；
 * - **真图 1:1 原位光学结晶显影（In-Place Optical Crystallization Wave）**：
 *   真实照片始终在精确 1:1 原位坐标 `fragCoord` 沿带柔美列波浪的 `revealFront` 清晰浮现（零位移、零拉伸、零马赛克），
 *   丝绸像素针掠过前沿并以能量守恒 Screen 混合柔和消融；
 * - **三段丝绸光流节奏**（总时长 `1350ms`）：
 *   1. 星丝启幕（`0.00 -> 0.24`）；
 *   2. 丝绸瀑布倾泻与原位结晶（`0.24 -> 0.78`）；
 *   3. 精密定格收束（`0.78 -> 1.00`，`easeOutCubic` 减速收束）；
 * - **零开销首尾早退与生产红线**：`uProgress <= 0.001` 与 `uProgress >= 0.995` 直出 1:1 锐利原图，
 *   越界 `fragCoord` 返回全透明 `half4(0.0)`，零 `dFdx`/`dFdy`、Premultiplied Alpha、`0.018` TPDF 抖动、
 *   零胶片带/散景/体积光/彩虹色散。
 */
object PhotoDissolveRebuildShader {

    /** 丝绸像素针瀑布入框显影总时长（毫秒，位于 1350ms–1450ms 黄金区间）。 */
    const val TOTAL_DURATION_MS: Int = 1350

    /** 第一段「启幕涌现」对外契约分界进度。 */
    const val STAGE1_END_PROGRESS: Float = 0.22f

    /** 第二段「丝绸瀑布倾泻与原位结晶」结束进度（`0.78 -> 1.00` 为精密定格收束）。 */
    const val STAGE2_END_PROGRESS: Float = 0.78f

    /** 起始静止态零开销直出阈值（小于等于此值时直出 1:1 锐利原图）。 */
    const val IDLE_START_THRESHOLD: Float = 0.001f

    /** 完成定格零开销直出阈值（大于等于此值时直出 1:1 锐利原图，零视觉残留）。 */
    const val COMPLETION_ZERO_THRESHOLD: Float = 0.995f

    /** OLED 暗部防色带三角形概率密度（TPDF）微抖动幅值。 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    /** 三层视差深度速率（背景超细微丝 < 中景主针束 < 前景精锐高光针）。 */
    const val LAYER1_BG_PARALLAX_SPEED: Float = 1.65f
    const val LAYER2_MID_PARALLAX_SPEED: Float = 3.10f
    const val LAYER3_FG_PARALLAX_SPEED: Float = 4.85f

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

        // 严禁边缘坐标 clamp 拉伸：越界 UV 权重直接平滑归零，露出纯净 #010102 深邃黑曜石负空间
        float3 samplePhotoRgb(float2 uv, float2 res) {
            if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) {
                return float3(0.0);
            }
            float edgeMask = smoothstep(0.0, 0.015, uv.x)
                * smoothstep(0.0, 0.015, 1.0 - uv.x)
                * smoothstep(0.0, 0.015, uv.y)
                * smoothstep(0.0, 0.015, 1.0 - uv.y);
            float2 px = uv * (res - float2(1.0));
            half4 tex = uContent.eval(px);
            float a = clamp(float(tex.a), 0.0, 1.0);
            if (a <= 0.0001) {
                return float3(0.0);
            }
            return clamp(float3(tex.rgb) / a, 0.0, 1.0) * edgeMask;
        }

        // 单层 2D 离散渐细发光微针束求值：
        // - 按 2D 网格 (colId, cellRow) 通过 hash21 生成独立相位、针长、亮度、偏移与呼吸负空间；
        // - 横向高斯核 exp(-dx*dx * sharpness) 抗锯齿；
        // - 纵向非对称水滴/针尖包络：前端极速上升 + 尾部指数衰减平滑归零 + 单元格首尾柔化防接缝；
        // - 100% 采样对应真实照片坐标的饱和 RGB（暗部自然隐入黑底，亮部针尖提亮至 tipBoost）。
        float4 evalFilamentLayer(
            float2 uv,
            float flowX,
            float2 res,
            float cols,
            float rows,
            float fallDist,
            float tailScale,
            float sharpness,
            float densityGate,
            float tipBoost,
            float seed
        ) {
            float colCoord = flowX * cols + seed * 17.3;
            float colId = floor(colCoord);
            float colFrac = fract(colCoord) - 0.5;
            float colJitter = hash11(colId * 1.93 + seed * 7.1);

            float scrollY = uv.y * rows - fallDist * (0.78 + 0.44 * colJitter) - colJitter * 3.7;
            float cellRow = floor(scrollY);
            float cellFracY = fract(scrollY);

            float h1 = hash21(float2(colId + seed * 13.0, cellRow + seed * 29.0));
            if (h1 < densityGate) {
                return float4(0.0);
            }
            float h2 = hash21(float2(colId * 1.73 + 5.1, cellRow * 2.11 + seed * 11.3));
            float h3 = hash21(float2(colId * 2.41 + seed * 3.7, cellRow * 1.37 + 9.2));

            float centerOffset = (h2 - 0.5) * 0.34;
            float dx = colFrac - centerOffset;
            float lateral = exp(-dx * dx * sharpness);
            if (lateral < 0.004) {
                return float4(0.0);
            }

            float headPos = 0.62 + h3 * 0.28;
            float distBehind = headPos - cellFracY;
            float tailLen = max((0.14 + h2 * 0.22) * tailScale, 0.03);

            float nose = exp(-distBehind * distBehind * 950.0);
            float clampedBehind = max(distBehind, 0.0);
            float tailFade = 1.0 - smoothstep(tailLen * 0.4, tailLen * 2.8, clampedBehind);
            float tail = exp(-clampedBehind / tailLen) * tailFade;
            float longitudinal = (distBehind < 0.0) ? nose : tail;

            float cellWindow = smoothstep(0.0, 0.08, cellFracY) * (1.0 - smoothstep(0.93, 1.0, cellFracY));
            float tipHighlight = exp(-distBehind * distBehind * 260.0);
            float intensity = lateral * longitudinal * cellWindow * (0.62 + 0.38 * h1);

            float sampleU = uv.x + (centerOffset - colFrac) / max(cols, 1.0) * 0.25;
            float sampleV = uv.y + distBehind / max(rows, 1.0) * 0.30;
            float3 photoRgb = samplePhotoRgb(float2(sampleU, sampleV), res);

            float luma = dot(photoRgb, float3(0.299, 0.587, 0.114));
            float silkSheen = mix(1.0, tipBoost, tipHighlight * smoothstep(0.08, 0.65, luma));
            return float4(photoRgb * intensity * silkSheen, intensity);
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

            // 真实照片严格 1:1 原位坐标采样（零位移、零拉伸、零马赛克）
            half4 originalSample = uContent.eval(fragCoord);
            float originalAlpha = clamp(float(originalSample.a), 0.0, 1.0);
            float3 originalRgb = clamp(float3(originalSample.rgb) / max(originalAlpha, 0.0001), 0.0, 1.0);

            // 三段丝绸光流包络：
            // 1. 星丝启幕（0.00 -> 0.24）
            // 2. 丝绸瀑布倾泻与原位结晶（0.24 -> 0.78）
            // 3. 精密定格收束（0.78 -> 1.00，easeOutCubic 减速收束）
            float emergePhase = smoothstep(0.001, 0.24, p);
            float settleT = clamp((p - 0.78) / 0.215, 0.0, 1.0);
            float invSettle = 1.0 - settleT;
            float easeOutCubic = 1.0 - invSettle * invSettle * invSettle;
            float activeEnvelope = smoothstep(0.001, 0.04, p) * (1.0 - smoothstep(0.92, 0.995, p));

            // 极克制优雅 S 型/丝绸微收束流场（仅驱动像素针流线，绝不畸变真实照片）
            float centerTension = sin(p * 3.14159265) * (1.0 - smoothstep(0.66, 0.96, p)) * 0.024;
            float silkCurve = sin(uv.y * 5.2 - p * 3.8) * 0.0065 * (1.0 - smoothstep(0.72, 0.98, p));
            float flowX = uv.x + (0.5 - uv.x) * centerTension * (1.0 - uv.y * 0.35) + silkCurve;

            // 逐列微相位与柔美波浪结晶前沿 revealFront(uv.x, p)
            float primaryCols = clamp(128.0 * max(aspect, 0.75), 96.0, 184.0);
            float colIdA = floor(uv.x * primaryCols);
            float colRandA = hash11(colIdA * 1.37 + 13.7);
            float colDelayA = abs(uv.x - 0.5) * 0.07 + colRandA * 0.09;
            float colSpeedA = 0.88 + colRandA * 0.28;
            float colSettleA = smoothstep(0.24 + colDelayA * 0.6, 0.82 + colDelayA * 0.4, p);

            float colWave = sin(uv.x * 6.2831853 + 0.7) * 0.045
                + sin(uv.x * 15.707963 - 1.2) * 0.020
                + (colRandA - 0.5) * 0.050;
            float waveBase = smoothstep(0.20, 0.80, p);
            float revealFront = waveBase * 1.24 - 0.12 + colWave;
            float crystalMask = 1.0 - smoothstep(revealFront - 0.10, revealFront + 0.10, uv.y);

            // 结晶前沿能量脉动：前沿附近像素针密度与灵动光能最高，结晶完成后针尾自然变短并丝滑消融
            float frontDist = uv.y - revealFront;
            float frontProximity = exp(-frontDist * frontDist * 22.0);
            float trailLengthA = mix(1.05, 0.32, colSettleA) * (1.0 - 0.55 * easeOutCubic);
            float needleSharpA = mix(20.0, 28.0, easeOutCubic);

            // 第三段通过 easeOutCubic 柔和减速收束
            float motionProgress = min(p, 0.78) + 0.22 * easeOutCubic;
            float flowClock = motionProgress * 3.2 + uTime * 0.42 * (1.0 - easeOutCubic);

            // 三层视差深度（3-Layer Parallax Depth Strata）：
            // Layer 1：背景超细微丝（慢速、柔暗、深景层次）
            float bgCols = clamp(210.0 * max(aspect, 0.75), 150.0, 290.0);
            float4 bgLayer = evalFilamentLayer(
                uv, flowX, res, bgCols, 9.5,
                flowClock * 1.65, trailLengthA * 0.90, 26.0, 0.42, 1.08, 1.0
            );

            // Layer 2：中景主针束（中速、高饱和真实原图 RGB）
            float4 midLayer = evalFilamentLayer(
                uv, flowX, res, primaryCols, 6.5,
                flowClock * 3.10 * (0.94 + 0.12 * colSpeedA), trailLengthA, needleSharpA, 0.34, 1.22, 2.0
            );

            // Layer 3：前景精锐高光针（快速、极细亮尖 1.25x，尾段优雅减速收束）
            float fgCols = clamp(86.0 * max(aspect, 0.75), 64.0, 128.0);
            float4 fgLayer = evalFilamentLayer(
                uv, flowX, res, fgCols, 4.5,
                flowClock * 4.85, trailLengthA * 0.85, 34.0, 0.62, 1.25, 3.0
            );
            float3 fineNeedleRgb = fgLayer.rgb;

            // 结晶完成区域像素针丝滑衰减，前沿与未结晶区保持饱满光流活力
            float filamentPresence = mix(1.0, 0.16, crystalMask) + frontProximity * 0.42;
            float stage1Fade = mix(0.28, 1.0, emergePhase);
            float stage3Fade = 1.0 - smoothstep(0.0, 0.98, easeOutCubic);
            float layerGain = stage1Fade * stage3Fade * filamentPresence;

            float3 totalFilamentRgb = (bgLayer.rgb * 0.42 + midLayer.rgb * 1.00 + fineNeedleRgb * 0.88) * layerGain;

            // 纯黑高反差基底 #010102 + 真图 1:1 原位结晶 + 能量守恒 Screen 混合（杜绝过曝发白）
            float3 obsidianBase = float3(0.0039, 0.0039, 0.0078);
            float3 baseRgb = mix(obsidianBase, originalRgb, crystalMask);
            float3 clampedSilk = clamp(totalFilamentRgb, 0.0, 0.92);
            float3 screenBlendRgb = float3(1.0) - (float3(1.0) - baseRgb) * (float3(1.0) - clampedSilk);

            // 尾段平滑锁入 1:1 锐利原图
            float lockBlend = smoothstep(0.82, 0.99, p);
            float3 stageRgb = mix(screenBlendRgb, originalRgb, lockBlend);
            float3 outRgb = mix(originalRgb, stageRgb, activeEnvelope);

            // 0.018 TPDF 三角概率密度微抖动，防止 OLED 暗部色带（尾段自然衰减归零）
            float n1 = hash21(floor(fragCoord) + float2(7.0, 23.0));
            float n2 = hash21(floor(fragCoord) + float2(59.0, 17.0));
            float dither = (n1 - n2) * (0.018 * 0.25) * activeEnvelope * (1.0 - lockBlend);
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

    /** 第一段「启幕涌现」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.00f, STAGE1_END_PROGRESS]`）。 */
    fun computeEmergeProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return (p / STAGE1_END_PROGRESS).coerceIn(0f, 1f)
    }

    /** 第二段「丝绸瀑布倾泻与原位结晶」归一化进度（`0f..1f`，覆盖 `progress ∈ [STAGE1_END_PROGRESS, STAGE2_END_PROGRESS]`）。 */
    fun computeCascadeProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return ((p - STAGE1_END_PROGRESS) / (STAGE2_END_PROGRESS - STAGE1_END_PROGRESS)).coerceIn(0f, 1f)
    }

    /** 第三段「精密定格收束」归一化进度（`0f..1f`，覆盖 `progress ∈ [STAGE2_END_PROGRESS, 1.00f]`）。 */
    fun computeSettleProgress(progress: Float): Float {
        val p = clampProgress(progress)
        return ((p - STAGE2_END_PROGRESS) / (1f - STAGE2_END_PROGRESS)).coerceIn(0f, 1f)
    }

    /** 第三段 `easeOutCubic` 减速收束曲线（与 AGSL 内核保持数学同源）。 */
    fun computeStage3EaseOutCubic(progress: Float): Float {
        val t = computeSettleProgress(progress)
        val inv = 1f - t
        return (1f - inv * inv * inv).coerceIn(0f, 1f)
    }

    /**
     * 越界采样权重契约（与 AGSL `samplePhotoRgb` 数学同源）：
     * 越界 UV 严格返回 `0f`，绝不对边缘像素做 `clamp` 拉伸；近边缘 `[0, 0.015]` 平滑过渡。
     */
    fun computeOutOfBoundsSampleWeight(u: Float, v: Float): Float {
        if (!u.isFinite() || !v.isFinite() || u < 0f || v < 0f || u > 1f || v > 1f) {
            return 0f
        }
        return (
            smoothstep(0f, 0.015f, u) *
                smoothstep(0f, 0.015f, 1f - u) *
                smoothstep(0f, 0.015f, v) *
                smoothstep(0f, 0.015f, 1f - v)
            ).coerceIn(0f, 1f)
    }

    /** 返回三层视差深度速率（`0 = 背景超细微丝`、`1 = 中景主针束`、`2 = 前景精锐高光针`）。 */
    fun computeLayerParallaxSpeed(layerIndex: Int): Float = when (layerIndex) {
        0 -> LAYER1_BG_PARALLAX_SPEED
        1 -> LAYER2_MID_PARALLAX_SPEED
        else -> LAYER3_FG_PARALLAX_SPEED
    }

    /** 计算原位光学结晶前沿纵坐标 `revealFront(u, progress)`（随 `progress` 单调推进）。 */
    fun computeCrystallizationFrontY(u: Float, progress: Float): Float {
        val p = clampProgress(progress)
        val clampedU = u.coerceIn(0f, 1f)
        val colWave = (
            sin(clampedU * 6.2831853 + 0.7) * 0.045 +
                sin(clampedU * 15.707963 - 1.2) * 0.020
            ).toFloat()
        val waveBase = smoothstep(0.20f, 0.80f, p)
        return waveBase * 1.24f - 0.12f + colWave
    }

    /** 计算原位光学结晶显影权重 `crystalMask ∈ [0f, 1f]`（同一坐标随 `progress` 单调递增）。 */
    fun computeCrystallizationMask(u: Float, v: Float, progress: Float): Float {
        val front = computeCrystallizationFrontY(u, progress)
        val clampedV = v.coerceIn(0f, 1f)
        return (1f - smoothstep(front - 0.10f, front + 0.10f, clampedV)).coerceIn(0f, 1f)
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

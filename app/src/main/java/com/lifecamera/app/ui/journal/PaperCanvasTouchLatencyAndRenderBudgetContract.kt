package com.lifecamera.app.ui.journal

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 长篇手账渲染与触控采样预算快照（纯 Kotlin 不可变数据模型）。
 *
 * - [tier]：当前系统热状态与省电模式对应的 [CraftRenderTier] 档位；
 * - [committedStrokeCount]：已提交的归一化安全笔迹总数（`>= 0`）；
 * - [bezierSubdivisionSteps]：二次贝塞尔细分步数预算（严格限定 `2..5`，`5` 表示满配逐段精细绘制，低档逐级批合并降载）；
 * - [pencilGrainDensityMultiplier]：铅笔有机纸齿微颗粒密度倍率（严格限定 `0.45f..1.0f`，`1.0f` 为原样最高质感）；
 * - [watercolorWetEdgeLayers]：水彩湿边渲染层数预算（严格限定 `2..3`，`3` 保留完整多层湿边晕染，`2` 保留湿边+主色双核省 50% 过绘）；
 * - [minSampleDistanceNormalized]：归一化画布最小有效采样点距阈值（过滤微抖冗余点，防止单笔数千点膨胀 JSON 与内存）；
 * - [enableTouchPrediction]：是否启用活动笔迹末端单帧低延迟触控预测（[CraftRenderTier.THERMAL_GUARD] 档位强制关闭）。
 */
data class PaperCanvasRenderBudget(
    val tier: CraftRenderTier,
    val committedStrokeCount: Int,
    val bezierSubdivisionSteps: Int,
    val pencilGrainDensityMultiplier: Float,
    val watercolorWetEdgeLayers: Int,
    val minSampleDistanceNormalized: Float,
    val enableTouchPrediction: Boolean,
)

/**
 * 跟手触控低延迟预测外推契约（`PaperTouchPredictionSpec`）：
 *
 * 对标 iOS Paper 标志性的「跟手零延迟」书写手感：
 * - 基于最近两个有效采样点与瞬时归一化速度，在活动笔迹末端生成单帧低延迟预测笔尖；
 * - 最大前瞻位移严格钳位 `<= 0.015f` 归一化画布坐标，杜绝高速甩笔过冲；
 * - 低速微调、静止重合点、停顿超时或零/负时间差时自动归零返回 `null`，确保精细描边零抖动；
 * - [CraftRenderTier.THERMAL_GUARD] 热降级档位自动关闭预测；
 * - 预测点仅用于实时预览绘制，松手提交时绝不写入持久化 [JournalStroke]，保证存档几何 100% 忠实于真实采样点；
 * - 全量防御 `NaN` / `Infinity` / 零时间差 / 越界坐标（自动钳位 `0f..1f`）。
 */
object PaperTouchPredictionSpec {

    /** 归一化画布坐标最大前瞻位移硬上限（严格 `<= 0.015f`）。 */
    const val MAX_PREDICTION_DISPLACEMENT_NORMALIZED: Float = 0.015f

    /** 默认单帧预测前瞻时长（120fps 单帧约 8.33ms）。 */
    const val DEFAULT_PREDICTION_HORIZON_MS: Float = 8.33f

    /** 最大允许前瞻时长上限（60fps 单帧 16.67ms），防止外部传参过大导致过冲。 */
    const val MAX_PREDICTION_HORIZON_MS: Float = 16.67f

    /** 低速微调/静止死区速度阈值（归一化画布边长/秒）：低于此速度自动归零不抖动。 */
    const val MIN_VELOCITY_NORMALIZED_PER_SEC: Float = 0.12f

    /** 全量启用单帧前瞻的参考速度（归一化画布边长/秒）：在低速死区与此速度之间 smoothstep 平滑过渡。 */
    const val FULL_PREDICTION_VELOCITY_NORMALIZED_PER_SEC: Float = 0.60f

    /** 两个有效采样点间最小合法时间差（毫秒），防御零时间差与时钟回拨。 */
    const val MIN_SAMPLE_DT_MS: Long = 1L

    /** 两个采样点间最大连续书写时间差（毫秒）：超过该阈值视为手指停顿，自动归零不外推。 */
    const val MAX_SAMPLE_DT_MS: Long = 80L

    /** 最小有效段距离（归一化坐标）：低于此值视为静止点，归零返回 `null`。 */
    const val MIN_SEGMENT_DISTANCE_NORMALIZED: Float = 0.0008f

    /** 预测位移微不可察截断阈值（归一化坐标），避免产生肉眼不可见的冗余预览点。 */
    private const val MIN_EMITTED_DISPLACEMENT_NORMALIZED: Float = 0.0003f

    /**
     * 基于最近两个采样点计算单帧低延迟预测笔尖（仅用于实时预览，严禁写入持久化 [JournalStroke]）。
     *
     * 返回 `null` 的场景：
     * - [renderTier] 为 [CraftRenderTier.THERMAL_GUARD]；
     * - 任一采样点为空或包含 `NaN` / `Infinity`；
     * - 时间差 `<= 0ms` 或超过 [MAX_SAMPLE_DT_MS]（停顿）；
     * - 静止重合点或低速微调（速度 `<= MIN_VELOCITY_NORMALIZED_PER_SEC`）；
     * - 钳位至画布边界 `[0f, 1f]` 后预测位移微不可察。
     */
    fun computePredictedStrokeTip(
        previousPoint: JournalStrokePoint?,
        latestPoint: JournalStrokePoint?,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        predictionHorizonMs: Float = DEFAULT_PREDICTION_HORIZON_MS,
        maxDisplacementNormalized: Float = MAX_PREDICTION_DISPLACEMENT_NORMALIZED,
    ): JournalStrokePoint? {
        if (renderTier == CraftRenderTier.THERMAL_GUARD) return null
        if (previousPoint == null || latestPoint == null) return null

        // 全量防御 NaN / Infinity 坐标
        if (!previousPoint.x.isFinite() || !previousPoint.y.isFinite() ||
            !latestPoint.x.isFinite() || !latestPoint.y.isFinite()
        ) {
            return null
        }

        if (!predictionHorizonMs.isFinite() || predictionHorizonMs <= 0f) return null
        val safeHorizonMs = predictionHorizonMs.coerceIn(0f, MAX_PREDICTION_HORIZON_MS)

        if (!maxDisplacementNormalized.isFinite() || maxDisplacementNormalized <= 0f) return null
        val safeMaxDisp = maxDisplacementNormalized.coerceIn(0f, MAX_PREDICTION_DISPLACEMENT_NORMALIZED)

        // 零时间差、时钟回拨或停顿超时均直接归零
        val dtMs = latestPoint.timestampMs - previousPoint.timestampMs
        if (dtMs < MIN_SAMPLE_DT_MS || dtMs > MAX_SAMPLE_DT_MS) return null

        // 输入坐标安全钳位至 [0f, 1f]
        val p0x = previousPoint.x.coerceIn(0f, 1f)
        val p0y = previousPoint.y.coerceIn(0f, 1f)
        val p1x = latestPoint.x.coerceIn(0f, 1f)
        val p1y = latestPoint.y.coerceIn(0f, 1f)

        val dx = p1x - p0x
        val dy = p1y - p0y
        val dist = hypot(dx, dy)
        if (!dist.isFinite() || dist < MIN_SEGMENT_DISTANCE_NORMALIZED) return null

        val dtSec = dtMs / 1000f
        val speedNormPerSec = dist / dtSec
        if (!speedNormPerSec.isFinite() || speedNormPerSec <= MIN_VELOCITY_NORMALIZED_PER_SEC) {
            return null
        }

        val rampSpan = (FULL_PREDICTION_VELOCITY_NORMALIZED_PER_SEC - MIN_VELOCITY_NORMALIZED_PER_SEC)
            .coerceAtLeast(0.01f)
        val rampT = ((speedNormPerSec - MIN_VELOCITY_NORMALIZED_PER_SEC) / rampSpan).coerceIn(0f, 1f)
        val smoothGain = rampT * rampT * (3f - 2f * rampT)

        val tierScale = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.75f
            CraftRenderTier.THERMAL_GUARD -> 0f
        }

        val rawLookahead = speedNormPerSec * (safeHorizonMs / 1000f) * smoothGain * tierScale
        if (!rawLookahead.isFinite()) return null
        val clampedLookahead = rawLookahead.coerceIn(0f, safeMaxDisp)
        if (clampedLookahead < MIN_EMITTED_DISPLACEMENT_NORMALIZED) return null

        val invDist = 1f / dist
        val predX = (p1x + dx * invDist * clampedLookahead).coerceIn(0f, 1f)
        val predY = (p1y + dy * invDist * clampedLookahead).coerceIn(0f, 1f)
        val actualDisp = hypot(predX - p1x, predY - p1y)
        if (!actualDisp.isFinite() || actualDisp < MIN_EMITTED_DISPLACEMENT_NORMALIZED) return null

        val safeWidthRatio = PaperJournalContract.sanitizeWidthRatio(latestPoint.widthRatio)
        val safeTimestampMs = (latestPoint.timestampMs.coerceAtLeast(0L) + safeHorizonMs.roundToInt().coerceAtLeast(1))
            .coerceAtLeast(0L)

        return JournalStrokePoint(
            x = predX,
            y = predY,
            widthRatio = safeWidthRatio,
            timestampMs = safeTimestampMs,
        )
    }

    /**
     * 便捷重载：直接从实时活动点列表读取末尾两个点生成预览预测笔尖，绝不修改输入列表。
     */
    fun computePredictedStrokeTip(
        activePoints: List<JournalStrokePoint>,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        predictionHorizonMs: Float = DEFAULT_PREDICTION_HORIZON_MS,
        maxDisplacementNormalized: Float = MAX_PREDICTION_DISPLACEMENT_NORMALIZED,
    ): JournalStrokePoint? {
        val count = activePoints.size
        if (count < 2) return null
        return computePredictedStrokeTip(
            previousPoint = activePoints[count - 2],
            latestPoint = activePoints[count - 1],
            renderTier = renderTier,
            predictionHorizonMs = predictionHorizonMs,
            maxDisplacementNormalized = maxDisplacementNormalized,
        )
    }
}

/**
 * 长篇手账渲染与采样预算契约（`PaperCanvasRenderBudgetSpec`）：
 *
 * 依据已提交笔迹总数与 [CraftRenderTier]（`ULTRA` / `BALANCED` / `THERMAL_GUARD`）单调平滑决策：
 * - 二次贝塞尔细分步数（`2..5`）；
 * - 铅笔纸齿微颗粒密度倍率（`0.45f..1.0f`）；
 * - 水彩湿边层数（`2..3`）；
 * - 最小有效采样点距阈值（过滤微抖冗余点，防止单笔数千点膨胀 JSON 与内存）；
 * - 在 [CraftRenderTier.ULTRA] 档低中笔数（`< 80` 笔）下 100% 保持原样最高质感。
 */
object PaperCanvasRenderBudgetSpec {

    /** 重度长篇手账分段阈值（80 笔起进入平滑降载）。 */
    const val HEAVY_STROKE_COUNT_THRESHOLD: Int = 80

    /** 超长篇手账分段阈值（160 笔起进入 150+ 笔迹 120fps 稳帧保护）。 */
    const val EXTREME_STROKE_COUNT_THRESHOLD: Int = 160

    /** 二次贝塞尔细分步数合法区间。 */
    const val MIN_BEZIER_SUBDIVISION_STEPS: Int = 2
    const val MAX_BEZIER_SUBDIVISION_STEPS: Int = 5

    /** 铅笔纸齿微颗粒密度倍率合法区间。 */
    const val MIN_PENCIL_GRAIN_DENSITY_MULTIPLIER: Float = 0.45f
    const val MAX_PENCIL_GRAIN_DENSITY_MULTIPLIER: Float = 1.0f

    /** 水彩湿边层数合法区间。 */
    const val MIN_WATERCOLOR_WET_EDGE_LAYERS: Int = 2
    const val MAX_WATERCOLOR_WET_EDGE_LAYERS: Int = 3

    /** 最小像素采样兜底间距（与既有手账画布 1.5px 采样下限一致）。 */
    const val BASE_MIN_SAMPLE_DISTANCE_PX: Float = 1.5f

    /** ULTRA 档低中笔数下的零分配常量满配预算（100% 原样最高质感）。 */
    val ULTRA_DEFAULT_BUDGET: PaperCanvasRenderBudget = PaperCanvasRenderBudget(
        tier = CraftRenderTier.ULTRA,
        committedStrokeCount = 0,
        bezierSubdivisionSteps = MAX_BEZIER_SUBDIVISION_STEPS,
        pencilGrainDensityMultiplier = MAX_PENCIL_GRAIN_DENSITY_MULTIPLIER,
        watercolorWetEdgeLayers = MAX_WATERCOLOR_WET_EDGE_LAYERS,
        minSampleDistanceNormalized = 0.0012f,
        enableTouchPrediction = true,
    )

    /**
     * 根据已提交笔迹总数与 [CraftRenderTier] 解析当前手账画布渲染与采样预算。
     *
     * 严格保证双维度单调性：
     * - 笔数越多，细分步数 / 铅笔颗粒倍率 / 水彩湿边层数单调不增，采样点距阈值单调不减；
     * - 档位越低（`ULTRA -> BALANCED -> THERMAL_GUARD`），细分步数 / 铅笔颗粒倍率 / 水彩湿边层数单调不增，
     *   采样点距阈值单调不减。
     */
    fun resolvePaperCanvasRenderBudget(
        committedStrokeCount: Int,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): PaperCanvasRenderBudget {
        val safeCount = committedStrokeCount.coerceAtLeast(0)
        val isExtreme = safeCount >= EXTREME_STROKE_COUNT_THRESHOLD
        val isHeavy = safeCount >= HEAVY_STROKE_COUNT_THRESHOLD

        return when (renderTier) {
            CraftRenderTier.ULTRA -> when {
                isExtreme -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.ULTRA,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 3,
                    pencilGrainDensityMultiplier = 0.65f,
                    watercolorWetEdgeLayers = 2,
                    minSampleDistanceNormalized = 0.0025f,
                    enableTouchPrediction = true,
                )
                isHeavy -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.ULTRA,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 4,
                    pencilGrainDensityMultiplier = 0.82f,
                    watercolorWetEdgeLayers = 3,
                    minSampleDistanceNormalized = 0.0018f,
                    enableTouchPrediction = true,
                )
                else -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.ULTRA,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 5,
                    pencilGrainDensityMultiplier = 1.0f,
                    watercolorWetEdgeLayers = 3,
                    minSampleDistanceNormalized = 0.0012f,
                    enableTouchPrediction = true,
                )
            }

            CraftRenderTier.BALANCED -> when {
                isExtreme -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.BALANCED,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 2,
                    pencilGrainDensityMultiplier = 0.55f,
                    watercolorWetEdgeLayers = 2,
                    minSampleDistanceNormalized = 0.0030f,
                    enableTouchPrediction = true,
                )
                isHeavy -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.BALANCED,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 3,
                    pencilGrainDensityMultiplier = 0.68f,
                    watercolorWetEdgeLayers = 2,
                    minSampleDistanceNormalized = 0.0022f,
                    enableTouchPrediction = true,
                )
                else -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.BALANCED,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 4,
                    pencilGrainDensityMultiplier = 0.80f,
                    watercolorWetEdgeLayers = 3,
                    minSampleDistanceNormalized = 0.0016f,
                    enableTouchPrediction = true,
                )
            }

            CraftRenderTier.THERMAL_GUARD -> when {
                isExtreme -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.THERMAL_GUARD,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 2,
                    pencilGrainDensityMultiplier = 0.45f,
                    watercolorWetEdgeLayers = 2,
                    minSampleDistanceNormalized = 0.0036f,
                    enableTouchPrediction = false,
                )
                isHeavy -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.THERMAL_GUARD,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 2,
                    pencilGrainDensityMultiplier = 0.50f,
                    watercolorWetEdgeLayers = 2,
                    minSampleDistanceNormalized = 0.0028f,
                    enableTouchPrediction = false,
                )
                else -> PaperCanvasRenderBudget(
                    tier = CraftRenderTier.THERMAL_GUARD,
                    committedStrokeCount = safeCount,
                    bezierSubdivisionSteps = 2,
                    pencilGrainDensityMultiplier = 0.55f,
                    watercolorWetEdgeLayers = 2,
                    minSampleDistanceNormalized = 0.0024f,
                    enableTouchPrediction = false,
                )
            }
        }
    }

    /**
     * 触控点距去重滤波：依据当前预算的 [PaperCanvasRenderBudget.minSampleDistanceNormalized]
     * 与画布短边像素，判定新触控采样点是否满足有效位移阈值。
     * - 防御 `NaN` / `Infinity` 与非正画布尺寸；
     * - 在 `ULTRA` 低中笔数下与既有 `1.5px` 阈值完全对齐。
     */
    fun shouldAcceptSamplePoint(
        dxPx: Float,
        dyPx: Float,
        canvasMinDimensionPx: Float,
        budget: PaperCanvasRenderBudget,
    ): Boolean {
        if (!dxPx.isFinite() || !dyPx.isFinite()) return false
        val safeMinDim = if (canvasMinDimensionPx.isFinite() && canvasMinDimensionPx > 0f) {
            canvasMinDimensionPx
        } else {
            360f
        }
        val safeNormDist = if (budget.minSampleDistanceNormalized.isFinite() && budget.minSampleDistanceNormalized > 0f) {
            budget.minSampleDistanceNormalized
        } else {
            ULTRA_DEFAULT_BUDGET.minSampleDistanceNormalized
        }
        val minDistPx = max(BASE_MIN_SAMPLE_DISTANCE_PX, safeMinDim * safeNormDist)
        val distPx = hypot(dxPx, dyPx)
        return distPx.isFinite() && distPx >= minDistPx
    }

    /**
     * 将二次贝塞尔细分步数（`2..5`）映射为钢笔相邻贝塞尔分段批合并步长（`1..4`）：
     * - `5`（满配）-> `1`（逐段独立宽度，100% 保持原样最高质感）；
     * - `4` -> `2`；`3` -> `3`；`2` -> `4`（大幅削减长篇手账钢笔 `Path` 数量与绘制调用）。
     */
    fun resolveFountainSegmentBatchSize(bezierSubdivisionSteps: Int): Int {
        val clamped = bezierSubdivisionSteps.coerceIn(MIN_BEZIER_SUBDIVISION_STEPS, MAX_BEZIER_SUBDIVISION_STEPS)
        return (MAX_BEZIER_SUBDIVISION_STEPS - clamped + 1).coerceIn(1, 4)
    }

    /**
     * 依据铅笔纸齿微颗粒密度倍率（`0.45f..1.0f`）计算有效点采样步长（零分配）。
     * - 倍率 `>= 0.99f` 时 100% 保持原样 `baseStep`。
     */
    fun resolveEffectivePencilGrainStep(
        baseStep: Int,
        grainDensityMultiplier: Float,
    ): Int {
        val safeBase = baseStep.coerceAtLeast(1)
        val safeMult = if (grainDensityMultiplier.isFinite()) {
            grainDensityMultiplier.coerceIn(MIN_PENCIL_GRAIN_DENSITY_MULTIPLIER, MAX_PENCIL_GRAIN_DENSITY_MULTIPLIER)
        } else {
            1.0f
        }
        if (safeMult >= 0.99f) return safeBase
        return ceil(safeBase / safeMult).toInt().coerceAtLeast(safeBase)
    }

    /**
     * 依据铅笔纸齿微颗粒密度倍率计算单点微颗粒子采样数：
     * - 高档（`>= 0.78f`）保留原始 `baseDensity`；
     * - 中低档收敛为 `1`，在保持纸齿质感的同时减半微颗粒圆点绘制量。
     */
    fun resolveEffectivePencilGrainDensity(
        baseDensity: Int,
        grainDensityMultiplier: Float,
    ): Int {
        val safeBase = baseDensity.coerceIn(1, 2)
        val safeMult = if (grainDensityMultiplier.isFinite()) {
            grainDensityMultiplier.coerceIn(MIN_PENCIL_GRAIN_DENSITY_MULTIPLIER, MAX_PENCIL_GRAIN_DENSITY_MULTIPLIER)
        } else {
            1.0f
        }
        return if (safeMult < 0.78f) 1 else safeBase
    }

    /**
     * 依据水彩湿边层数预算（`2..3`）判定 `computeWatercolorLayers` 中第 [layerIndex] 层是否绘制（零分配）：
     * - `watercolorWetEdgeLayers >= 3`：全部绘制（100% 保留原样外晕 + 湿边 + 主色 + 内核最高质感）；
     * - `watercolorWetEdgeLayers == 2`：保留最具表现力的湿边色素沉积层（`index == 1`）与主色层（`index == 2`），
     *   在视觉几乎无损的前提下将水彩离屏过绘减半。
     */
    fun shouldDrawWatercolorLayer(
        layerIndex: Int,
        totalLayers: Int,
        watercolorWetEdgeLayers: Int,
    ): Boolean {
        if (totalLayers <= 2 || watercolorWetEdgeLayers >= MAX_WATERCOLOR_WET_EDGE_LAYERS) {
            return true
        }
        return layerIndex == 1 || layerIndex == 2
    }
}

/**
 * 顶层便捷入口：计算活动笔迹末端单帧低延迟预测笔尖（委托至 [PaperTouchPredictionSpec.computePredictedStrokeTip]）。
 */
fun computePredictedStrokeTip(
    previousPoint: JournalStrokePoint?,
    latestPoint: JournalStrokePoint?,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    predictionHorizonMs: Float = PaperTouchPredictionSpec.DEFAULT_PREDICTION_HORIZON_MS,
    maxDisplacementNormalized: Float = PaperTouchPredictionSpec.MAX_PREDICTION_DISPLACEMENT_NORMALIZED,
): JournalStrokePoint? = PaperTouchPredictionSpec.computePredictedStrokeTip(
    previousPoint = previousPoint,
    latestPoint = latestPoint,
    renderTier = renderTier,
    predictionHorizonMs = predictionHorizonMs,
    maxDisplacementNormalized = maxDisplacementNormalized,
)

/**
 * 顶层便捷入口：根据已提交笔迹总数与 [CraftRenderTier] 解析手账画布渲染与采样预算
 * （委托至 [PaperCanvasRenderBudgetSpec.resolvePaperCanvasRenderBudget]）。
 */
fun resolvePaperCanvasRenderBudget(
    committedStrokeCount: Int,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
): PaperCanvasRenderBudget = PaperCanvasRenderBudgetSpec.resolvePaperCanvasRenderBudget(
    committedStrokeCount = committedStrokeCount,
    renderTier = renderTier,
)

/**
 * 第 92 轮：iOS Paper 手账画布高刷触控低延迟预测与长篇手账渲染预算契约门面。
 */
object PaperCanvasTouchLatencyAndRenderBudgetContract {

    val touchPredictionSpec: PaperTouchPredictionSpec = PaperTouchPredictionSpec
    val renderBudgetSpec: PaperCanvasRenderBudgetSpec = PaperCanvasRenderBudgetSpec

    fun computePredictedStrokeTip(
        previousPoint: JournalStrokePoint?,
        latestPoint: JournalStrokePoint?,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        predictionHorizonMs: Float = PaperTouchPredictionSpec.DEFAULT_PREDICTION_HORIZON_MS,
        maxDisplacementNormalized: Float = PaperTouchPredictionSpec.MAX_PREDICTION_DISPLACEMENT_NORMALIZED,
    ): JournalStrokePoint? = PaperTouchPredictionSpec.computePredictedStrokeTip(
        previousPoint = previousPoint,
        latestPoint = latestPoint,
        renderTier = renderTier,
        predictionHorizonMs = predictionHorizonMs,
        maxDisplacementNormalized = maxDisplacementNormalized,
    )

    fun resolvePaperCanvasRenderBudget(
        committedStrokeCount: Int,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): PaperCanvasRenderBudget = PaperCanvasRenderBudgetSpec.resolvePaperCanvasRenderBudget(
        committedStrokeCount = committedStrokeCount,
        renderTier = renderTier,
    )
}

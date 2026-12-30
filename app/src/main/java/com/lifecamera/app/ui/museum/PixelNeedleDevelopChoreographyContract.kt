package com.lifecamera.app.ui.museum

import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.min

/**
 * RGB 像素针瀑布显影三段式物理阶段（纯 Kotlin 不可变枚举）：
 * - [CASCADE_DESCENT]：RGB 像素针垂直瀑布下坠聚集（`0.00 -> 0.38`）；
 * - [COALESCE_LOCK]：像素针向目标像素位加速凝聚锁位（`0.38 -> 0.78`）；
 * - [SETTLE_FINISH]：极柔和去雾清晰定影落位（`0.78 -> 1.00`，严禁硬切）。
 */
enum class PixelNeedleDevelopPhase {
    CASCADE_DESCENT,
    COALESCE_LOCK,
    SETTLE_FINISH,
}

/**
 * 单帧 RGB 像素针显影编排计算快照（纯 Kotlin 不可变值模型）：
 * - [progress]：经 NaN/Infinity/越界防御后的归一化进度 `[0f, 1f]`；
 * - [phase]：当前所处的三段式物理显影阶段；
 * - [cascadeIntensity]：像素针瀑布流活跃强度 `[0f, 1f]`，首尾静止态严格归零；
 * - [coalesceClarity]：成片凝聚清晰度 `[0f, 1f]`，全程单调非减，终点精确落位 `1f`；
 * - [innerApertureSafeInsetPx]：3D 画框内窗安全裁切内缩像素，守卫显影特效 100% 落于内窗孔径内，绝不溢出外框；
 * - [wallSpotlightBreathGain]：微水泥展墙 3600K 轨道射灯同步微呼吸增益 `[0f, 0.06f]`，克制不过曝；
 * - [isEffectActive]：当前帧是否需要挂载 AGSL 像素针瀑布着色器（首尾静止态为 `false`，零开销直出原图）；
 * - [isSettled]：当前帧是否已完全定影落位（`progress >= 0.995f`）。
 */
data class PixelNeedleChoreographyFrame(
    val progress: Float,
    val phase: PixelNeedleDevelopPhase,
    val cascadeIntensity: Float,
    val coalesceClarity: Float,
    val innerApertureSafeInsetPx: Float,
    val wallSpotlightBreathGain: Float,
    val isEffectActive: Boolean,
    val isSettled: Boolean,
)

/**
 * 依据系统热状态分级计算的 RGB 像素针显影渲染预算（纯 Kotlin 不可变值模型）：
 * - [tier]：对应的 [CraftRenderTier] 分级档位；
 * - [densityScale]：像素针粒子列数与采样密度倍率（`ULTRA = 1.0f` / `BALANCED = 0.75f` / `THERMAL_GUARD = 0.5f`）；
 * - [enableColorDitherGuard]：OLED 暗部 TPDF 色彩抖动保护开关（`THERMAL_GUARD` 下静默关闭以节省片元算力）；
 * - [enableWallSpotlightBreath]：微水泥展墙 3600K 轨道射灯同步微呼吸开关（`THERMAL_GUARD` 下静默关闭保 120fps）；
 * - [farColumns] / [midColumns] / [nearColumns]：三层视差棱镜光纤实际生效列数；
 * - [targetFps]：显影仪式目标帧率（全档位坚守 120fps 零掉帧）。
 */
data class PixelNeedleRenderBudget(
    val tier: CraftRenderTier,
    val densityScale: Float,
    val enableColorDitherGuard: Boolean,
    val enableWallSpotlightBreath: Boolean,
    val farColumns: Float,
    val midColumns: Float,
    val nearColumns: Float,
    val targetFps: Int = PixelNeedleDevelopChoreographyContract.TARGET_DEVELOP_FPS,
)

/**
 * 显影仪式进行中的外部打断触发源。
 */
enum class DevelopInterruptionTrigger {
    HORIZONTAL_DECK_SWIPE,
    OPEN_CAMERA,
    OPEN_DARKROOM,
    OPEN_EXHIBIT_DETAIL,
    LIFECYCLE_BACKGROUND,
}

/**
 * 显影中途被打断后的状态机收尾动作。
 */
enum class DevelopInterruptionAction {
    CONTINUE,
    FAST_SETTLE_AND_CLEAR,
}

/**
 * 显影中途打断收尾决议：确保手账叠层立即恢复可见、零伪影、零状态泄漏。
 */
data class DevelopInterruptionResolution(
    val action: DevelopInterruptionAction,
    val settledProgress: Float,
    val shouldClearDevelopingId: Boolean,
    val shouldRestoreJournalOverlay: Boolean,
)

/**
 * RGB 像素针显影瀑布仪式感编排与热降级零掉帧预算契约（纯 Kotlin 零 Android 依赖，支持 JVM 独立单测）：
 *
 * 1. **三段式像素针显影曲线（[computeDevelopChoreographyFrame]）**：
 *    - `CASCADE_DESCENT`（`0.00..0.38`）→ `COALESCE_LOCK`（`0.38..0.78`）→ `SETTLE_FINISH`（`0.78..1.00`）；
 *    - 清晰度全程单调非减且无跳变，终点精确落位 `1f` 清晰成片、瀑布归零；
 *    - 同步计算画框内窗安全裁切内缩像素与 3600K 轨道射灯微呼吸增益（硬红线 `<= 0.06f`）；
 *    - 全量防御 `NaN` / `Infinity` / `-Infinity` / 负值 / 超 `1f` 输入。
 *
 * 2. **热降级渲染预算与中途打断收尾（[resolvePixelNeedleRenderBudget] / [resolveDevelopInterruption]）**：
 *    - 按 `ULTRA` / `BALANCED` / `THERMAL_GUARD` 平滑收缩像素针密度倍率（`1.0f` / `0.75f` / `0.5f`）与抖动保护开关，
 *      预分配不可变常量实例确保 120fps 绘制期零堆分配；
 *    - 显影中途用户横向滑走主卡或拉起相机/暗房/退出时立即安全收尾，确保手账叠层恢复可见、零状态泄漏。
 */
object PixelNeedleDevelopChoreographyContract {

    /** 第一段「RGB 像素针垂直瀑布下坠」结束进度边界。 */
    const val CASCADE_DESCENT_END_PROGRESS: Float = 0.38f

    /** 第二段「像素针加速凝聚锁位」结束进度边界（与着色器第三段定格起点 0.78 对齐）。 */
    const val COALESCE_LOCK_END_PROGRESS: Float = PhotoDissolveRebuildShader.STAGE2_END_PROGRESS

    /** 首尾零开销跳过阈值（对齐着色器静默直出契约）。 */
    const val IDLE_START_THRESHOLD: Float = PhotoDissolveRebuildShader.IDLE_START_THRESHOLD
    const val SETTLED_COMPLETE_THRESHOLD: Float = PhotoDissolveRebuildShader.COMPLETION_ZERO_THRESHOLD

    /** 微水泥展墙 3600K 轨道射灯同步微呼吸增益硬上限（严格 `<= 0.06f`，绝不过曝）。 */
    const val MAX_WALL_SPOTLIGHT_BREATH_GAIN: Float = 0.06f

    /** 3D 画框内窗安全裁切内缩像素区间（保证子像素抗锯齿与 RenderEffect 采样绝不溢出外框）。 */
    const val MIN_INNER_APERTURE_SAFE_INSET_PX: Float = 1.0f
    const val MAX_INNER_APERTURE_SAFE_INSET_PX: Float = 3.0f
    const val INNER_APERTURE_SAFE_INSET_DP: Float = 0.5f
    const val MAX_APERTURE_INSET_RATIO: Float = 0.04f

    /** 三档热状态对应的像素针密度倍率。 */
    const val ULTRA_DENSITY_SCALE: Float = 1.0f
    const val BALANCED_DENSITY_SCALE: Float = 0.75f
    const val THERMAL_GUARD_DENSITY_SCALE: Float = 0.5f

    /** 全档位显影目标帧率（120fps 零掉帧护盾）。 */
    const val TARGET_DEVELOP_FPS: Int = 120

    private val ULTRA_BUDGET = PixelNeedleRenderBudget(
        tier = CraftRenderTier.ULTRA,
        densityScale = ULTRA_DENSITY_SCALE,
        enableColorDitherGuard = true,
        enableWallSpotlightBreath = true,
        farColumns = PhotoDissolveRebuildShader.FAR_STRATUM_COLUMNS * ULTRA_DENSITY_SCALE,
        midColumns = PhotoDissolveRebuildShader.MID_STRATUM_COLUMNS * ULTRA_DENSITY_SCALE,
        nearColumns = PhotoDissolveRebuildShader.NEAR_STRATUM_COLUMNS * ULTRA_DENSITY_SCALE,
        targetFps = TARGET_DEVELOP_FPS,
    )

    private val BALANCED_BUDGET = PixelNeedleRenderBudget(
        tier = CraftRenderTier.BALANCED,
        densityScale = BALANCED_DENSITY_SCALE,
        enableColorDitherGuard = true,
        enableWallSpotlightBreath = true,
        farColumns = PhotoDissolveRebuildShader.FAR_STRATUM_COLUMNS * BALANCED_DENSITY_SCALE,
        midColumns = PhotoDissolveRebuildShader.MID_STRATUM_COLUMNS * BALANCED_DENSITY_SCALE,
        nearColumns = PhotoDissolveRebuildShader.NEAR_STRATUM_COLUMNS * BALANCED_DENSITY_SCALE,
        targetFps = TARGET_DEVELOP_FPS,
    )

    private val THERMAL_GUARD_BUDGET = PixelNeedleRenderBudget(
        tier = CraftRenderTier.THERMAL_GUARD,
        densityScale = THERMAL_GUARD_DENSITY_SCALE,
        enableColorDitherGuard = false,
        enableWallSpotlightBreath = false,
        farColumns = PhotoDissolveRebuildShader.FAR_STRATUM_COLUMNS * THERMAL_GUARD_DENSITY_SCALE,
        midColumns = PhotoDissolveRebuildShader.MID_STRATUM_COLUMNS * THERMAL_GUARD_DENSITY_SCALE,
        nearColumns = PhotoDissolveRebuildShader.NEAR_STRATUM_COLUMNS * THERMAL_GUARD_DENSITY_SCALE,
        targetFps = TARGET_DEVELOP_FPS,
    )

    private val CONTINUE_RESOLUTION = DevelopInterruptionResolution(
        action = DevelopInterruptionAction.CONTINUE,
        settledProgress = 1f,
        shouldClearDevelopingId = false,
        shouldRestoreJournalOverlay = true,
    )

    private val FAST_SETTLE_RESOLUTION = DevelopInterruptionResolution(
        action = DevelopInterruptionAction.FAST_SETTLE_AND_CLEAR,
        settledProgress = 1f,
        shouldClearDevelopingId = true,
        shouldRestoreJournalOverlay = true,
    )

    /**
     * 安全清洗显影进度：
     * - `NaN` / `+Infinity` 安全收束至 `1f`（成片清晰落位，防止异常输入导致显影伪影卡死）；
     * - `-Infinity` 安全归零至 `0f`；
     * - 其余有限值严格钳位在 `[0f, 1f]`。
     */
    fun sanitizeProgress(progress: Float): Float = when {
        progress.isNaN() -> 1f
        progress == Float.NEGATIVE_INFINITY -> 0f
        progress == Float.POSITIVE_INFINITY -> 1f
        else -> progress.coerceIn(0f, 1f)
    }

    /**
     * 解析当前显影进度对应的三段式物理阶段。
     */
    fun resolvePhase(progress: Float): PixelNeedleDevelopPhase {
        val p = sanitizeProgress(progress)
        return when {
            p < CASCADE_DESCENT_END_PROGRESS -> PixelNeedleDevelopPhase.CASCADE_DESCENT
            p < COALESCE_LOCK_END_PROGRESS -> PixelNeedleDevelopPhase.COALESCE_LOCK
            else -> PixelNeedleDevelopPhase.SETTLE_FINISH
        }
    }

    /**
     * 计算 3D 画框内窗安全裁切内缩像素：
     * - 常规尺寸下保持 `[1.0px, 3.0px]` 精密安全内缩，确保 AGSL 像素针瀑布绝不向木框/金属框溢出；
     * - 极小画幅下按最小边 `<= 4%` 自适应上限守卫，防止吞噬有效画面；
     * - 非有限或非正尺寸输入安全回退至 [MIN_INNER_APERTURE_SAFE_INSET_PX]。
     */
    fun computeInnerApertureSafeInsetPx(
        density: Float = 3f,
        apertureWidthPx: Float = 1080f,
        apertureHeightPx: Float = 1350f,
    ): Float {
        val safeDensity = if (density.isFinite() && density > 0f) density else 3f
        val baseInsetPx = (INNER_APERTURE_SAFE_INSET_DP * safeDensity)
            .coerceIn(MIN_INNER_APERTURE_SAFE_INSET_PX, MAX_INNER_APERTURE_SAFE_INSET_PX)
        val hasValidSize = apertureWidthPx.isFinite() && apertureHeightPx.isFinite() &&
            apertureWidthPx > 0f && apertureHeightPx > 0f
        if (!hasValidSize) {
            return MIN_INNER_APERTURE_SAFE_INSET_PX
        }
        val maxAllowedInset = min(apertureWidthPx, apertureHeightPx) * MAX_APERTURE_INSET_RATIO
        return baseInsetPx.coerceAtMost(maxAllowedInset).coerceAtLeast(0f)
    }

    /**
     * 计算单帧 RGB 像素针显影编排参数（纯 Kotlin 零异常、连续无跳变）：
     * - `cascadeIntensity`：平滑起峰，中段保持充沛，终点 `>= 0.995f` 精确归零；
     * - `coalesceClarity`：全程单调非减（`0.00 -> 0.16 -> 0.80 -> 1.00`），第三段 `easeOutCubic` 温柔定影；
     * - `wallSpotlightBreathGain`：与显影高潮同步的 3600K 轨道射灯微呼吸，严格 `<= 0.06f`，首尾归零。
     */
    fun computeDevelopChoreographyFrame(
        progress: Float,
        density: Float = 3f,
        apertureWidthPx: Float = 1080f,
        apertureHeightPx: Float = 1350f,
    ): PixelNeedleChoreographyFrame {
        val p = sanitizeProgress(progress)
        val phase = resolvePhase(p)
        val isSettled = p >= SETTLED_COMPLETE_THRESHOLD
        val isEffectActive = p > IDLE_START_THRESHOLD && !isSettled

        val cascadeIntensity = if (!isEffectActive) {
            0f
        } else {
            (smoothstep(IDLE_START_THRESHOLD, 0.16f, p) *
                (1f - smoothstep(COALESCE_LOCK_END_PROGRESS, SETTLED_COMPLETE_THRESHOLD, p)))
                .coerceIn(0f, 1f)
        }

        val coalesceClarity = when {
            p <= 0f -> 0f
            isSettled -> 1f
            else -> {
                val pCascade = smoothstep(0f, CASCADE_DESCENT_END_PROGRESS, p)
                val pCoalesce = smoothstep(CASCADE_DESCENT_END_PROGRESS, COALESCE_LOCK_END_PROGRESS, p)
                val settleLinear = ((p - COALESCE_LOCK_END_PROGRESS) / (1f - COALESCE_LOCK_END_PROGRESS))
                    .coerceIn(0f, 1f)
                val invSettle = 1f - settleLinear
                val pSettle = 1f - invSettle * invSettle * invSettle
                (0.16f * pCascade + 0.64f * pCoalesce + 0.20f * pSettle).coerceIn(0f, 1f)
            }
        }

        val wallSpotlightBreathGain = if (!isEffectActive) {
            0f
        } else {
            val breathEnvelope = smoothstep(IDLE_START_THRESHOLD, 0.35f, p) *
                (1f - smoothstep(0.65f, SETTLED_COMPLETE_THRESHOLD, p))
            (breathEnvelope * MAX_WALL_SPOTLIGHT_BREATH_GAIN).coerceIn(0f, MAX_WALL_SPOTLIGHT_BREATH_GAIN)
        }

        val safeInsetPx = computeInnerApertureSafeInsetPx(
            density = density,
            apertureWidthPx = apertureWidthPx,
            apertureHeightPx = apertureHeightPx,
        )

        return PixelNeedleChoreographyFrame(
            progress = p,
            phase = phase,
            cascadeIntensity = cascadeIntensity,
            coalesceClarity = coalesceClarity,
            innerApertureSafeInsetPx = safeInsetPx,
            wallSpotlightBreathGain = wallSpotlightBreathGain,
            isEffectActive = isEffectActive,
            isSettled = isSettled,
        )
    }

    /**
     * 依据 [CraftRenderTier] 解析像素针显影渲染预算（复用预分配不可变常量，绘制期零堆分配）。
     */
    fun resolvePixelNeedleRenderBudget(tier: CraftRenderTier): PixelNeedleRenderBudget = when (tier) {
        CraftRenderTier.ULTRA -> ULTRA_BUDGET
        CraftRenderTier.BALANCED -> BALANCED_BUDGET
        CraftRenderTier.THERMAL_GUARD -> THERMAL_GUARD_BUDGET
    }

    /**
     * 解析显影中途被用户操作或生命周期切换打断时的安全收尾决议：
     * - 仅当当前确实处于未完成显影态时触发 [DevelopInterruptionAction.FAST_SETTLE_AND_CLEAR]；
     * - 收尾后统一将显影进度推进至 `1f`、清除 `developingRecordId` 并恢复手账叠层可见，零状态泄漏。
     */
    fun resolveDevelopInterruption(
        isDeveloping: Boolean,
        progress: Float,
        @Suppress("UNUSED_PARAMETER") trigger: DevelopInterruptionTrigger,
    ): DevelopInterruptionResolution {
        val p = sanitizeProgress(progress)
        if (!isDeveloping || p >= SETTLED_COMPLETE_THRESHOLD) {
            return CONTINUE_RESOLUTION
        }
        return FAST_SETTLE_RESOLUTION
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

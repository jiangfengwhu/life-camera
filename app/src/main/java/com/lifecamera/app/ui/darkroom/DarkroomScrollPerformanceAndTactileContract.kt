package com.lifecamera.app.ui.darkroom

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 暗房接触印相底片库网格滚动方向。
 */
enum class DarkroomScrollDirection {
    /** 向下浏览较早底片（索引递增方向）。 */
    FORWARD,

    /** 向上回看较新底片（索引递减方向）。 */
    BACKWARD,

    /** 静止或刚打开抽屉（默认优先向前预取）。 */
    IDLE,
}

/**
 * 暗房单格接触印相缩略图目标解码像素规格（纯 Kotlin 不可变数据）：
 * - [maxEdgePx] 严格钳位在 `[240, 420]` 区间，杜绝将 4000px 原图直接塞进暗房小格造成主线程阻塞或 OOM；
 * - [widthPx] 与 [heightPx] 按 `3:4` 等画幅比例等比收敛且均严格 `<= maxEdgePx`。
 */
data class DarkroomThumbnailDecodeDimensions(
    val widthPx: Int,
    val heightPx: Int,
    val maxEdgePx: Int,
)

/**
 * 暗房底片库大库（100+ 照片）可见窗预取与解码预算契约快照（纯 Kotlin 不可变数据，零 Android 依赖）：
 * - [visibleStartIndex] / [visibleEndIndex]：清洗并边界钳位后的当前可见照片起止索引（空库时为 `-1`）；
 * - [aheadCount] / [behindCount]：当前热降级档位下允许向前预取与向后保留的槽位预算；
 * - [prefetchStartIndex] / [prefetchEndIndex]：预取集合覆盖的最小/最大有效索引（无预取项时为 `-1`）；
 * - [prefetchIndices]：按滚动方向优先级排序的无重复有效预取索引列表（优先向前，其次向后保留，排除已在屏可见项）；
 * - [targetDecodeEdgePx]：单格接触印相缩略图目标解码像素长边（严格钳位 `240..420`）；
 * - [targetDecodeWidthPx] / [targetDecodeHeightPx]：单格接触印相缩略图目标解码宽/高（px）；
 * - [isThermalThrottled]：是否处于 [CraftRenderTier.THERMAL_GUARD] 热降级收缩态。
 */
data class DarkroomThumbnailPrefetchSpec(
    val visibleStartIndex: Int,
    val visibleEndIndex: Int,
    val aheadCount: Int,
    val behindCount: Int,
    val prefetchStartIndex: Int,
    val prefetchEndIndex: Int,
    val prefetchIndices: List<Int>,
    val targetDecodeEdgePx: Int,
    val targetDecodeWidthPx: Int,
    val targetDecodeHeightPx: Int,
    val isThermalThrottled: Boolean,
) {
    val hasPrefetchWork: Boolean
        get() = prefetchIndices.isNotEmpty()
}

/**
 * 暗房底片库核心交互触觉与声景事件类型。
 */
enum class DarkroomTactileEvent {
    /** 暗房底片格多选选中 / 取消切换。 */
    MULTI_SELECT_TOGGLE,

    /** 多选态全选 / 清空重置。 */
    SELECT_ALL_OR_CLEAR,

    /** 删除确认（不可逆/高权重确认）。 */
    DELETE_CONFIRM,

    /** 长按光学放大镜检片唤起。 */
    LOUPE_PEEK_ACTIVATE,

    /** 批量导入完成落盘礼成。 */
    BATCH_IMPORT_COMPLETE,
}

/**
 * 暗房触觉与声景速度自适应防抖仲裁结果（纯 Kotlin 不可变数据）：
 * - [minDebounceIntervalMs]：当前事件与速度/热状态下的有效最小防抖间隔（严格 `>= 42L` ms）；
 * - [shouldEmitHaptic]：是否放行触觉反馈；
 * - [shouldEmitSound]：是否放行机械声景（静音态严格为 `false`）；
 * - [hapticIntensity]：归一化触觉强度（`0f..1f`，静音态保持轻柔不扰人）；
 * - [soundVolume]：归一化声景音量（`0f..1f`，静音态严格归 `0f`）；
 * - [suppressedByDebounce]：是否因未达到最小防抖间隔被抑制；
 * - [suppressedByThermalStorm]：是否在 `THERMAL_GUARD` 档位因高频连续触觉风暴被抑制；
 * - [isSilentMode]：当前是否处于系统静音/免打扰静音礼貌态。
 */
data class DarkroomTactileCadenceSpec(
    val event: DarkroomTactileEvent,
    val shouldEmitHaptic: Boolean,
    val shouldEmitSound: Boolean,
    val hapticIntensity: Float,
    val soundVolume: Float,
    val minDebounceIntervalMs: Long,
    val suppressedByDebounce: Boolean,
    val suppressedByThermalStorm: Boolean,
    val isSilentMode: Boolean,
)

/**
 * 里程碑 9 暗房底片库大库零掉帧预取与触觉声景统合纯 Kotlin 契约
 * （零 Android 运行时依赖，支持完整 JVM 单元测试）：
 *
 * 1. **大库缩略图解码预算与可见窗预取契约（[computeDarkroomPrefetchWindow] / [computeTargetThumbnailEdgePx]）**：
 *    - 依据当前可见首尾索引、总照片数、滚动方向与热降级档位（[CraftRenderTier]），动态计算前后预取窗口：
 *      - `ULTRA`（FULL 满血档）：向前预取 `6` 张、向后保留 `3` 张；
 *      - `BALANCED`（均衡省电档）：向前预取 `4` 张、向后保留 `2` 张；
 *      - `THERMAL_GUARD`（热保护档）：收缩至向前 `2` 张、向后 `1` 张，防止大库快速滑动时 OOM 或主线程卡顿；
 *    - 计算单格接触印相缩略图目标解码像素边长（严格限制在 `240px..420px`，按网格列宽与密度自适应，
 *      杜绝将 4000px 原图直接塞进暗房小格）；
 *    - 全量防御越界索引、反向索引、空列表及 `NaN`/`Infinity`。
 *
 * 2. **暗房触觉与声景速度自适应防抖契约（[evaluateDarkroomTactilePulse]）**：
 *    - 统一暗房底片格多选切换、全选/清空、删除确认、长按放大镜唤起与批量导入完成的触觉节奏与
 *      最小防抖间隔（严格 `>= 42ms`）；
 *    - 在静音态严格零声响并保留轻柔触觉；
 *    - 在 `THERMAL_GUARD` 档位自动拉长防抖并抑制高频连续触觉风暴。
 */
object DarkroomScrollPerformanceAndTactileContract {

    // ---- 大库预取窗口档位预算常量 ----

    /** `ULTRA`（FULL 满血档）向前预取张数。 */
    const val ULTRA_AHEAD_PREFETCH_COUNT: Int = 6

    /** `ULTRA`（FULL 满血档）向后保留张数。 */
    const val ULTRA_BEHIND_RETENTION_COUNT: Int = 3

    /** `BALANCED`（均衡档）向前预取张数。 */
    const val BALANCED_AHEAD_PREFETCH_COUNT: Int = 4

    /** `BALANCED`（均衡档）向后保留张数。 */
    const val BALANCED_BEHIND_RETENTION_COUNT: Int = 2

    /** `THERMAL_GUARD`（热降级档）向前预取张数。 */
    const val THERMAL_GUARD_AHEAD_PREFETCH_COUNT: Int = 2

    /** `THERMAL_GUARD`（热降级档）向后保留张数。 */
    const val THERMAL_GUARD_BEHIND_RETENTION_COUNT: Int = 1

    // ---- 单格接触印相缩略图解码像素红线常量 ----

    /** 暗房单格缩略图最小目标解码长边（px）。 */
    const val MIN_THUMBNAIL_DECODE_EDGE_PX: Int = 240

    /** 暗房单格缩略图最大目标解码长边（px），杜绝 4000px 原图直塞小格。 */
    const val MAX_THUMBNAIL_DECODE_EDGE_PX: Int = 420

    /** 接触印相底片格默认宽高比（3:4）。 */
    const val DEFAULT_TILE_ASPECT_RATIO: Float = 3f / 4f

    private const val DEFAULT_SCREEN_WIDTH_DP: Float = 390f
    private const val DEFAULT_DENSITY: Float = 3f
    private const val MIN_COLUMN_COUNT: Int = 2
    private const val MAX_COLUMN_COUNT: Int = 6

    // ---- 暗房触觉与声景防抖红线常量 ----

    /** 暗房所有触觉事件允许的绝对最小防抖间隔（ms）。 */
    const val MIN_TACTILE_DEBOUNCE_MS: Long = 42L

    /** `THERMAL_GUARD` 档位下高频交互防抖扩展下限（ms）。 */
    const val THERMAL_GUARD_MIN_DEBOUNCE_MS: Long = 110L

    /** `THERMAL_GUARD` 档位滑窗内连续触发超过此阈值即判定为高频触觉风暴并抑制。 */
    const val THERMAL_STORM_MAX_PULSES_IN_WINDOW: Int = 3

    /** 高速滑动速度归一化参考上限（px/s），用于自适应延长防抖避免滑行连发嗡鸣。 */
    const val HIGH_SCROLL_VELOCITY_PX_PER_SEC: Float = 3200f

    /** 高速滑动时最多叠加的额外防抖时长（ms）。 */
    const val MAX_VELOCITY_DEBOUNCE_EXTRA_MS: Long = 38L

    /**
     * 按单格逻辑列宽（dp）、屏幕密度与热降级档位，计算接触印相缩略图目标解码像素长边：
     * - 严格钳位在 `[240, 420]` 像素区间；
     * - 自动防御 `NaN` / `Infinity` 与非正数输入。
     */
    fun computeTargetThumbnailEdgePx(
        columnWidthDp: Float,
        density: Float,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        aspectRatio: Float = DEFAULT_TILE_ASPECT_RATIO,
    ): Int {
        val safeColumnDp = if (columnWidthDp.isFinite() && columnWidthDp > 0f) {
            columnWidthDp.coerceIn(48f, 360f)
        } else {
            120f
        }
        val safeDensity = if (density.isFinite() && density > 0f) {
            density.coerceIn(1f, 5f)
        } else {
            DEFAULT_DENSITY
        }
        val safeAspect = if (aspectRatio.isFinite() && aspectRatio > 0.1f) {
            aspectRatio.coerceIn(0.4f, 2.5f)
        } else {
            DEFAULT_TILE_ASPECT_RATIO
        }

        val tierScale = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.92f
            CraftRenderTier.THERMAL_GUARD -> 0.82f
        }

        val rawWidthPx = safeColumnDp * safeDensity * tierScale
        val rawHeightPx = rawWidthPx / safeAspect
        val rawLongEdgePx = max(rawWidthPx, rawHeightPx).roundToInt()
        return rawLongEdgePx.coerceIn(MIN_THUMBNAIL_DECODE_EDGE_PX, MAX_THUMBNAIL_DECODE_EDGE_PX)
    }

    /**
     * 按屏幕宽度（dp）、屏幕密度、网格列数与热降级档位，计算接触印相底片格的目标解码像素宽/高与长边：
     * - 长边严格锁定在 `[240, 420]` 像素范围内；
     * - 宽高按画幅比例等比收敛，杜绝全分辨率原图直接解码进小格。
     */
    fun computeThumbnailDecodeDimensions(
        screenWidthDp: Float,
        density: Float,
        columnCount: Int,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        horizontalPaddingDp: Float = 12f,
        spacingDp: Float = 3f,
        aspectRatio: Float = DEFAULT_TILE_ASPECT_RATIO,
    ): DarkroomThumbnailDecodeDimensions {
        val safeScreenWidthDp = if (screenWidthDp.isFinite() && screenWidthDp > 0f) {
            screenWidthDp.coerceIn(240f, 1600f)
        } else {
            DEFAULT_SCREEN_WIDTH_DP
        }
        val safePaddingDp = if (horizontalPaddingDp.isFinite() && horizontalPaddingDp >= 0f) {
            horizontalPaddingDp.coerceAtMost(96f)
        } else {
            12f
        }
        val safeSpacingDp = if (spacingDp.isFinite() && spacingDp >= 0f) {
            spacingDp.coerceAtMost(24f)
        } else {
            3f
        }
        val safeColumns = columnCount.coerceIn(MIN_COLUMN_COUNT, MAX_COLUMN_COUNT)
        val safeAspect = if (aspectRatio.isFinite() && aspectRatio > 0.1f) {
            aspectRatio.coerceIn(0.4f, 2.5f)
        } else {
            DEFAULT_TILE_ASPECT_RATIO
        }

        val totalChromeDp = safePaddingDp * 2f + safeSpacingDp * (safeColumns - 1)
        val columnWidthDp = ((safeScreenWidthDp - totalChromeDp) / safeColumns).coerceAtLeast(48f)
        val maxEdgePx = computeTargetThumbnailEdgePx(
            columnWidthDp = columnWidthDp,
            density = density,
            renderTier = renderTier,
            aspectRatio = safeAspect,
        )

        val widthPx: Int
        val heightPx: Int
        if (safeAspect <= 1f) {
            heightPx = maxEdgePx
            widthPx = (maxEdgePx * safeAspect).roundToInt().coerceIn(1, maxEdgePx)
        } else {
            widthPx = maxEdgePx
            heightPx = (maxEdgePx / safeAspect).roundToInt().coerceIn(1, maxEdgePx)
        }

        return DarkroomThumbnailDecodeDimensions(
            widthPx = widthPx,
            heightPx = heightPx,
            maxEdgePx = maxEdgePx,
        )
    }

    /**
     * 依据当前可见首尾索引、总照片数、滚动方向与热降级档位（[CraftRenderTier]），
     * 动态计算大库（100+ 照片）前后预取窗口与单格缩略图解码预算：
     * - `ULTRA`（FULL 档）：向前预取 `6` 张、向后保留 `3` 张；
     * - `BALANCED` 档：向前预取 `4` 张、向后保留 `2` 张；
     * - `THERMAL_GUARD` 档：收缩至向前 `2` 张、向后 `1` 张；
     * - 全量防御越界索引、反向索引、空列表及 `NaN`/`Infinity`。
     */
    fun computeDarkroomPrefetchWindow(
        firstVisibleIndex: Int,
        lastVisibleIndex: Int,
        totalCount: Int,
        scrollDirection: DarkroomScrollDirection = DarkroomScrollDirection.FORWARD,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        screenWidthDp: Float = DEFAULT_SCREEN_WIDTH_DP,
        density: Float = DEFAULT_DENSITY,
        columnCount: Int = 3,
        horizontalPaddingDp: Float = 12f,
        spacingDp: Float = 3f,
        aspectRatio: Float = DEFAULT_TILE_ASPECT_RATIO,
    ): DarkroomThumbnailPrefetchSpec {
        val decodeDims = computeThumbnailDecodeDimensions(
            screenWidthDp = screenWidthDp,
            density = density,
            columnCount = columnCount,
            renderTier = renderTier,
            horizontalPaddingDp = horizontalPaddingDp,
            spacingDp = spacingDp,
            aspectRatio = aspectRatio,
        )
        val aheadCount = when (renderTier) {
            CraftRenderTier.ULTRA -> ULTRA_AHEAD_PREFETCH_COUNT
            CraftRenderTier.BALANCED -> BALANCED_AHEAD_PREFETCH_COUNT
            CraftRenderTier.THERMAL_GUARD -> THERMAL_GUARD_AHEAD_PREFETCH_COUNT
        }
        val behindCount = when (renderTier) {
            CraftRenderTier.ULTRA -> ULTRA_BEHIND_RETENTION_COUNT
            CraftRenderTier.BALANCED -> BALANCED_BEHIND_RETENTION_COUNT
            CraftRenderTier.THERMAL_GUARD -> THERMAL_GUARD_BEHIND_RETENTION_COUNT
        }
        val isThermalThrottled = renderTier == CraftRenderTier.THERMAL_GUARD

        if (totalCount <= 0) {
            return DarkroomThumbnailPrefetchSpec(
                visibleStartIndex = -1,
                visibleEndIndex = -1,
                aheadCount = aheadCount,
                behindCount = behindCount,
                prefetchStartIndex = -1,
                prefetchEndIndex = -1,
                prefetchIndices = emptyList(),
                targetDecodeEdgePx = decodeDims.maxEdgePx,
                targetDecodeWidthPx = decodeDims.widthPx,
                targetDecodeHeightPx = decodeDims.heightPx,
                isThermalThrottled = isThermalThrottled,
            )
        }

        val lastValid = totalCount - 1
        val clampedA = firstVisibleIndex.coerceIn(0, lastValid)
        val clampedB = lastVisibleIndex.coerceIn(0, lastValid)
        val visibleStart = min(clampedA, clampedB)
        val visibleEnd = max(clampedA, clampedB)

        val orderedPrefetch = ArrayList<Int>(aheadCount + behindCount)
        when (scrollDirection) {
            DarkroomScrollDirection.BACKWARD -> {
                // 向上回看：优先预取 visibleStart 之前的 aheadCount 张（近 -> 远）
                for (offset in 1..aheadCount) {
                    val idx = visibleStart - offset
                    if (idx >= 0) orderedPrefetch.add(idx)
                }
                // 向后保留 visibleEnd 之后的 behindCount 张（近 -> 远）
                for (offset in 1..behindCount) {
                    val idx = visibleEnd + offset
                    if (idx <= lastValid) orderedPrefetch.add(idx)
                }
            }
            DarkroomScrollDirection.FORWARD,
            DarkroomScrollDirection.IDLE,
            -> {
                // 向下浏览或静止态：优先预取 visibleEnd 之后的 aheadCount 张（近 -> 远）
                for (offset in 1..aheadCount) {
                    val idx = visibleEnd + offset
                    if (idx <= lastValid) orderedPrefetch.add(idx)
                }
                // 向后保留 visibleStart 之前的 behindCount 张（近 -> 远）
                for (offset in 1..behindCount) {
                    val idx = visibleStart - offset
                    if (idx >= 0) orderedPrefetch.add(idx)
                }
            }
        }

        val prefetchStart = orderedPrefetch.minOrNull() ?: -1
        val prefetchEnd = orderedPrefetch.maxOrNull() ?: -1

        return DarkroomThumbnailPrefetchSpec(
            visibleStartIndex = visibleStart,
            visibleEndIndex = visibleEnd,
            aheadCount = aheadCount,
            behindCount = behindCount,
            prefetchStartIndex = prefetchStart,
            prefetchEndIndex = prefetchEnd,
            prefetchIndices = orderedPrefetch,
            targetDecodeEdgePx = decodeDims.maxEdgePx,
            targetDecodeWidthPx = decodeDims.widthPx,
            targetDecodeHeightPx = decodeDims.heightPx,
            isThermalThrottled = isThermalThrottled,
        )
    }

    /**
     * 评估暗房交互事件的触觉与声景脉冲放行策略（速度自适应防抖 + 静音零声响 + 热降级防风暴）：
     * - 所有事件最小防抖间隔严格 `>= 42ms`；
     * - 高速滚动时自适应延长防抖间隔，避免快速滑行连续多选/滚动引发高频嗡鸣；
     * - [isSilentMode] 为 `true` 时严格静音（`shouldEmitSound = false`, `soundVolume = 0f`），
     *   同时保留克制轻柔触觉反馈；
     * - [CraftRenderTier.THERMAL_GUARD] 档位自动扩展防抖并在连续高频脉冲（风暴）时自动抑制非关键触觉，
     *   防止机身发热时马达高频连续震动加剧温升。
     */
    fun evaluateDarkroomTactilePulse(
        event: DarkroomTactileEvent,
        nowMs: Long,
        lastTriggeredMs: Long,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        isSilentMode: Boolean = false,
        hapticsEnabled: Boolean = true,
        soundEnabled: Boolean = true,
        scrollVelocityPxPerSec: Float = 0f,
        recentPulseCountInWindow: Int = 0,
    ): DarkroomTactileCadenceSpec {
        val baseDebounceMs = when (event) {
            DarkroomTactileEvent.MULTI_SELECT_TOGGLE -> MIN_TACTILE_DEBOUNCE_MS
            DarkroomTactileEvent.SELECT_ALL_OR_CLEAR -> 56L
            DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE -> 64L
            DarkroomTactileEvent.DELETE_CONFIRM -> 72L
            DarkroomTactileEvent.BATCH_IMPORT_COMPLETE -> 80L
        }

        val safeVelocity = if (scrollVelocityPxPerSec.isFinite()) abs(scrollVelocityPxPerSec) else 0f
        val velocityFactor = (safeVelocity / HIGH_SCROLL_VELOCITY_PX_PER_SEC).coerceIn(0f, 1f)
        val velocityExtraMs = (velocityFactor * MAX_VELOCITY_DEBOUNCE_EXTRA_MS).roundToInt().toLong()

        val tierDebounceMs = when (renderTier) {
            CraftRenderTier.ULTRA -> baseDebounceMs + velocityExtraMs
            CraftRenderTier.BALANCED -> baseDebounceMs + velocityExtraMs + 14L
            CraftRenderTier.THERMAL_GUARD -> max(
                THERMAL_GUARD_MIN_DEBOUNCE_MS,
                baseDebounceMs + velocityExtraMs + 48L,
            )
        }.coerceAtLeast(MIN_TACTILE_DEBOUNCE_MS)

        val hasPriorTrigger = lastTriggeredMs > 0L
        val elapsedMs = if (hasPriorTrigger) nowMs - lastTriggeredMs else Long.MAX_VALUE
        val suppressedByDebounce = hasPriorTrigger && (elapsedMs < 0L || elapsedMs < tierDebounceMs)

        val safeRecentPulses = recentPulseCountInWindow.coerceAtLeast(0)
        val isHighFrequencyCandidate = event == DarkroomTactileEvent.MULTI_SELECT_TOGGLE ||
            event == DarkroomTactileEvent.SELECT_ALL_OR_CLEAR
        val suppressedByThermalStorm = renderTier == CraftRenderTier.THERMAL_GUARD &&
            !suppressedByDebounce &&
            isHighFrequencyCandidate &&
            safeRecentPulses >= THERMAL_STORM_MAX_PULSES_IN_WINDOW

        if (suppressedByDebounce || suppressedByThermalStorm) {
            return DarkroomTactileCadenceSpec(
                event = event,
                shouldEmitHaptic = false,
                shouldEmitSound = false,
                hapticIntensity = 0f,
                soundVolume = 0f,
                minDebounceIntervalMs = tierDebounceMs,
                suppressedByDebounce = suppressedByDebounce,
                suppressedByThermalStorm = suppressedByThermalStorm,
                isSilentMode = isSilentMode,
            )
        }

        val baseHapticIntensity = when (event) {
            DarkroomTactileEvent.MULTI_SELECT_TOGGLE -> 0.56f
            DarkroomTactileEvent.SELECT_ALL_OR_CLEAR -> 0.64f
            DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE -> 0.72f
            DarkroomTactileEvent.DELETE_CONFIRM -> 0.80f
            DarkroomTactileEvent.BATCH_IMPORT_COMPLETE -> 0.76f
        }
        val baseSoundVolume = when (event) {
            DarkroomTactileEvent.MULTI_SELECT_TOGGLE -> 0.58f
            DarkroomTactileEvent.SELECT_ALL_OR_CLEAR -> 0.64f
            DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE -> 0.68f
            DarkroomTactileEvent.DELETE_CONFIRM -> 0.72f
            DarkroomTactileEvent.BATCH_IMPORT_COMPLETE -> 0.76f
        }

        val tierIntensityScale = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.88f
            CraftRenderTier.THERMAL_GUARD -> 0.72f
        }
        // 静音态保留轻柔触觉（略微收敛振幅，细腻不打扰）
        val silentHapticScale = if (isSilentMode) 0.80f else 1.0f
        val effectiveHapticIntensity = if (hapticsEnabled) {
            (baseHapticIntensity * tierIntensityScale * silentHapticScale).coerceIn(0.20f, 1.0f)
        } else {
            0f
        }

        val shouldEmitHaptic = hapticsEnabled && effectiveHapticIntensity > 0f
        val shouldEmitSound = soundEnabled && !isSilentMode && renderTier != CraftRenderTier.THERMAL_GUARD
        val effectiveSoundVolume = if (shouldEmitSound) {
            (baseSoundVolume * tierIntensityScale).coerceIn(0.15f, 1.0f)
        } else {
            0f
        }

        return DarkroomTactileCadenceSpec(
            event = event,
            shouldEmitHaptic = shouldEmitHaptic,
            shouldEmitSound = shouldEmitSound,
            hapticIntensity = effectiveHapticIntensity,
            soundVolume = effectiveSoundVolume,
            minDebounceIntervalMs = tierDebounceMs,
            suppressedByDebounce = false,
            suppressedByThermalStorm = false,
            isSilentMode = isSilentMode,
        )
    }
}

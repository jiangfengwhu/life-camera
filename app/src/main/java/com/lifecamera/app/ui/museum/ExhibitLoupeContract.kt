package com.lifecamera.app.ui.museum

import java.util.Locale
import kotlin.math.tanh

/**
 * 展品详情页光学放大镜（Optical Loupe）实时状态快照：
 * - [scale]：当前缩放倍率，合法区间 `[1.0f, 3.5f]`；
 * - [offsetX] / [offsetY]：以画作中心为原点的平移像素偏移（`1.0×` 时严格归零）；
 * - [isZoomed]：是否进入放大检视态（`scale > 1.02f`）。
 */
data class ExhibitLoupeState(
    val scale: Float = ExhibitLoupeContract.MIN_SCALE,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    val isZoomed: Boolean
        get() = scale.isFinite() && scale > ExhibitLoupeContract.ZOOM_ACTIVE_THRESHOLD
}

/**
 * 展品详情页顶部下拉弹性退回画廊（Pull-Down Elastic Dismiss）物理反馈快照：
 * - [progress]：归一化下拉进度 `0f..1f`；
 * - [dampedTranslationYPx]：经双曲正切阻尼压缩后的实际跟手下移像素；
 * - [scale]：跟手微缩比例（`1.0f -> 0.88f`）；
 * - [shouldDismiss]：松手后是否达到弹性退回阈值。
 */
data class PullToDismissFeedback(
    val progress: Float,
    val dampedTranslationYPx: Float,
    val scale: Float,
    val shouldDismiss: Boolean,
)

/**
 * 展品详情页光学放大镜检视与顶部下拉弹性退回纯 Kotlin 物理契约（零 Android UI 依赖，支持 JVM 独立单测）：
 * - 对标 Glass / Darkroom / Apple Photos 展品深度赏析手感：
 *   1. 双指捏合 `1.0× ~ 3.5×` 与双击触点锚点缩放 `1.0× ↔ 2.25×`；
 *   2. 任意倍率下的平移边界严格钳位，确保画作边缘绝不露出黑边撕裂，`1.0×` 偏移严格归零；
 *   3. 缩放倍率超过 `1.02×` 时驱动下方策展信息顺滑物理退让，进入纯黑暗房视野；
 *   4. 下拉弹性退回仅在未放大且滚动归顶时激活，避免与放大拖拽/长文阅读产生任何手势冲突。
 */
object ExhibitLoupeContract {
    const val MIN_SCALE: Float = 1.0f
    const val ZOOM_ACTIVE_THRESHOLD: Float = 1.02f
    const val DOUBLE_TAP_SCALE: Float = 2.25f
    const val MAX_SCALE: Float = 3.5f

    /** 捏合过程中的软橡皮筋边界，松手后高阻尼弹簧精准回弹至 [MIN_SCALE]..[MAX_SCALE]。 */
    const val GESTURE_MIN_SCALE: Float = 0.94f
    const val GESTURE_MAX_SCALE: Float = 3.85f

    /** 低于该倍率松手时自动归位至 1.0×，避免微小残留缩放锁死页面滚动。 */
    const val SNAP_BACK_TO_MIN_SCALE: Float = 1.04f

    /** 默认下拉退回触发距离（dp）。 */
    const val DEFAULT_DISMISS_THRESHOLD_DP: Float = 112f

    /** 下拉退回满进度时展品卡片的最小阻尼微缩比例。 */
    const val MIN_DISMISS_SCALE: Float = 0.88f

    /**
     * 安全钳位缩放倍率至 `[MIN_SCALE, MAX_SCALE]`，非有限值回退至 `1.0f`。
     */
    fun clampScale(scale: Float): Float {
        if (!scale.isFinite()) return MIN_SCALE
        return scale.coerceIn(MIN_SCALE, MAX_SCALE)
    }

    /**
     * 计算给定缩放倍率与画作尺寸下的安全平移偏移：
     * - 当 `scale <= 1.0f` 或尺寸非法（NaN / Infinity / `<= 0`）时，严格返回 `(0f, 0f)`；
     * - 当 `scale > 1.0f` 时，偏移严格钳位在 `±(contentWidth * (scale - 1) / 2)` 与 `±(contentHeight * (scale - 1) / 2)` 内，
     *   确保画作四边永远紧贴或覆盖视窗，绝不露出黑边撕裂。
     */
    fun clampOffset(
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        contentWidth: Float,
        contentHeight: Float,
    ): Pair<Float, Float> {
        if (!contentWidth.isFinite() || !contentHeight.isFinite() || contentWidth <= 0f || contentHeight <= 0f) {
            return 0f to 0f
        }
        val safeScale = clampScale(scale)
        if (safeScale <= MIN_SCALE + 1e-4f) {
            return 0f to 0f
        }
        val maxOffsetX = (contentWidth * (safeScale - 1f)) * 0.5f
        val maxOffsetY = (contentHeight * (safeScale - 1f)) * 0.5f
        val safeX = if (offsetX.isFinite()) offsetX.coerceIn(-maxOffsetX, maxOffsetX) else 0f
        val safeY = if (offsetY.isFinite()) offsetY.coerceIn(-maxOffsetY, maxOffsetY) else 0f
        return safeX to safeY
    }

    /**
     * 计算双击手势的目标状态：
     * - 若当前未放大（`currentScale <= 1.02f`），以点击点 `(tapX, tapY)` 为视觉锚点放大至 `2.25×` 并自动边界钳位；
     * - 若当前已放大（`currentScale > 1.02f`），优雅对称复位至 `1.0× (0f, 0f)`。
     */
    fun computeDoubleTapTarget(
        tapX: Float,
        tapY: Float,
        contentWidth: Float,
        contentHeight: Float,
        currentScale: Float,
    ): ExhibitLoupeState {
        if (!currentScale.isFinite() || currentScale > ZOOM_ACTIVE_THRESHOLD) {
            return ExhibitLoupeState(scale = MIN_SCALE, offsetX = 0f, offsetY = 0f)
        }
        if (!contentWidth.isFinite() || !contentHeight.isFinite() || contentWidth <= 0f || contentHeight <= 0f) {
            return ExhibitLoupeState(scale = DOUBLE_TAP_SCALE, offsetX = 0f, offsetY = 0f)
        }
        val safeTapX = if (tapX.isFinite()) tapX.coerceIn(0f, contentWidth) else contentWidth * 0.5f
        val safeTapY = if (tapY.isFinite()) tapY.coerceIn(0f, contentHeight) else contentHeight * 0.5f

        // 画作围绕中心缩放：p' = c + (p - c) * s + offset，令 p' = p 得 offset = (c - p) * (s - 1)
        val rawOffsetX = (contentWidth * 0.5f - safeTapX) * (DOUBLE_TAP_SCALE - 1f)
        val rawOffsetY = (contentHeight * 0.5f - safeTapY) * (DOUBLE_TAP_SCALE - 1f)
        val (clampedX, clampedY) = clampOffset(
            offsetX = rawOffsetX,
            offsetY = rawOffsetY,
            scale = DOUBLE_TAP_SCALE,
            contentWidth = contentWidth,
            contentHeight = contentHeight,
        )
        return ExhibitLoupeState(
            scale = DOUBLE_TAP_SCALE,
            offsetX = clampedX,
            offsetY = clampedY,
        )
    }

    /**
     * 计算双指捏合与拖拽过程中的增量状态（围绕双指质心缩放并叠加平移）。
     */
    fun computePinchUpdate(
        currentScale: Float,
        currentOffsetX: Float,
        currentOffsetY: Float,
        zoomChange: Float,
        panX: Float,
        panY: Float,
        centroidX: Float,
        centroidY: Float,
        contentWidth: Float,
        contentHeight: Float,
    ): ExhibitLoupeState {
        val safeCurrentScale = if (currentScale.isFinite()) currentScale.coerceIn(GESTURE_MIN_SCALE, GESTURE_MAX_SCALE) else MIN_SCALE
        val safeZoom = if (zoomChange.isFinite() && zoomChange > 0f) zoomChange else 1f
        val nextScale = (safeCurrentScale * safeZoom).coerceIn(GESTURE_MIN_SCALE, GESTURE_MAX_SCALE)
        val effectiveZoom = nextScale / safeCurrentScale.coerceAtLeast(1e-4f)

        val safeOffX = if (currentOffsetX.isFinite()) currentOffsetX else 0f
        val safeOffY = if (currentOffsetY.isFinite()) currentOffsetY else 0f
        val safePanX = if (panX.isFinite()) panX else 0f
        val safePanY = if (panY.isFinite()) panY else 0f

        if (!contentWidth.isFinite() || !contentHeight.isFinite() || contentWidth <= 0f || contentHeight <= 0f) {
            return ExhibitLoupeState(scale = nextScale, offsetX = 0f, offsetY = 0f)
        }
        val cx = contentWidth * 0.5f
        val cy = contentHeight * 0.5f
        val safeCentroidX = if (centroidX.isFinite()) centroidX else cx
        val safeCentroidY = if (centroidY.isFinite()) centroidY else cy

        // 围绕质心增量缩放 + 叠加双指平移
        val rawOffsetX = safeOffX * effectiveZoom + (cx - safeCentroidX) * (effectiveZoom - 1f) + safePanX
        val rawOffsetY = safeOffY * effectiveZoom + (cy - safeCentroidY) * (effectiveZoom - 1f) + safePanY

        // 拖拽期允许 1.15× 柔和橡皮筋超界，松手时由 clampOffset 高阻尼弹簧精准贴边回弹
        val softScale = nextScale.coerceAtLeast(MIN_SCALE)
        val softMaxX = (contentWidth * (softScale - 1f)) * 0.5f + contentWidth * 0.08f
        val softMaxY = (contentHeight * (softScale - 1f)) * 0.5f + contentHeight * 0.08f
        return ExhibitLoupeState(
            scale = nextScale,
            offsetX = rawOffsetX.coerceIn(-softMaxX, softMaxX),
            offsetY = rawOffsetY.coerceIn(-softMaxY, softMaxY),
        )
    }

    /**
     * 计算松手后的高阻尼弹簧回弹目标态：
     * 低于 [SNAP_BACK_TO_MIN_SCALE] 自动复位 `1.0× (0, 0)`，否则严格钳位倍率与边界偏移。
     */
    fun computeReleaseSnapTarget(
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        contentWidth: Float,
        contentHeight: Float,
    ): ExhibitLoupeState {
        if (!scale.isFinite() || scale < SNAP_BACK_TO_MIN_SCALE) {
            return ExhibitLoupeState(scale = MIN_SCALE, offsetX = 0f, offsetY = 0f)
        }
        val targetScale = clampScale(scale)
        val (clampedX, clampedY) = clampOffset(
            offsetX = offsetX,
            offsetY = offsetY,
            scale = targetScale,
            contentWidth = contentWidth,
            contentHeight = contentHeight,
        )
        return ExhibitLoupeState(scale = targetScale, offsetX = clampedX, offsetY = clampedY)
    }

    /**
     * 计算缩放态下周边策展信息的物理退让系数 `0f..1f`：
     * - `scale <= 1.02f` 严格为 `0f`（完整展示策展信息）；
     * - `scale > 1.02f` 平滑过渡至 `1f`（让出纯黑暗房视野）。
     */
    fun computeCuratorialChromeRetreat(scale: Float): Float {
        if (!scale.isFinite() || scale <= ZOOM_ACTIVE_THRESHOLD) return 0f
        return ((scale - ZOOM_ACTIVE_THRESHOLD) / 0.28f).coerceIn(0f, 1f)
    }

    /**
     * 计算顶部下拉弹性退回画廊的实时物理反馈：
     * - 仅在未处于放大检视态（`!isZoomed`）且列表滚动归顶（`isAtScrollTop`）时激活；
     * - 下拉距离经 `tanh` 双曲正切柔和阻尼映射，并同步驱动展品卡片微缩（`1.0f -> 0.88f`）。
     */
    fun computePullToDismissFeedback(
        dragDownPx: Float,
        thresholdPx: Float,
        isZoomed: Boolean = false,
        isAtScrollTop: Boolean = true,
    ): PullToDismissFeedback {
        if (isZoomed || !isAtScrollTop ||
            !dragDownPx.isFinite() || !thresholdPx.isFinite() ||
            thresholdPx <= 0f || dragDownPx <= 0f
        ) {
            return PullToDismissFeedback(
                progress = 0f,
                dampedTranslationYPx = 0f,
                scale = 1f,
                shouldDismiss = false,
            )
        }
        val progress = (dragDownPx / thresholdPx).coerceIn(0f, 1f)
        val ratio = dragDownPx / thresholdPx
        val dampedTranslationYPx = (thresholdPx * 0.78f * tanh((ratio * 0.82f).toDouble()).toFloat())
            .coerceAtLeast(0f)
        val scale = 1f - (1f - MIN_DISMISS_SCALE) * progress
        val shouldDismiss = dragDownPx >= thresholdPx
        return PullToDismissFeedback(
            progress = progress,
            dampedTranslationYPx = dampedTranslationYPx,
            scale = scale,
            shouldDismiss = shouldDismiss,
        )
    }

    /**
     * 格式化光学放大镜等宽倍率标签（如 `2.25×`、`1.50×`）。
     */
    fun formatZoomLabel(scale: Float): String {
        val safe = clampScale(scale)
        return String.format(Locale.US, "%.2f×", safe)
    }
}

package com.lifecamera.app.ui.exhibit

import kotlin.math.abs
import kotlin.math.tanh

/**
 * 展品详情页横向滑动切页判定结果。
 */
enum class ExhibitPagerAction {
    STAY,
    PREVIOUS,
    NEXT,
}

/**
 * 展品详情页横向拖拽实时物理反馈模型（不可变）：
 * - [dampedOffsetPx]：经边界橡胶阻尼映射后的水平位移（px）；
 * - [rotationYDeg]：3D 轻微透视倾角（严格钳位在 `±4°` 内）；
 * - [scale]：拖拽期微缩放比例（`1.0f -> 0.96f`）；
 * - [isEdgeDamped]：是否处于首张右滑或末张左滑的边缘阻尼态。
 */
data class ExhibitSwipeFeedback(
    val dampedOffsetPx: Float,
    val rotationYDeg: Float,
    val scale: Float,
    val isEdgeDamped: Boolean,
)

/**
 * 展品详情页全屏横向滑屏切页与放大镜手势仲裁纯 Kotlin 物理契约（零 Android UI 依赖，支持 JVM 独立单测）。
 *
 * 对标 Glass / Cosmos / Halide Mark II / Apple Photos 全屏鉴赏页手感：
 * 1. 严格手势仲裁：仅在放大倍率 `<= 1.01f`、未处于编辑态、未打开画框选择器且展品总数 `>= 2` 时允许横向切页；
 *    放大态严格将单指拖拽权让渡给光学放大镜平移，杜绝误切页；
 * 2. 边缘橡胶阻尼：首张继续右滑或末张继续左滑施加平滑渐近 `tanh` 阻尼，单调递增且严格有界；
 * 3. 位移与速度融合判定：结合约 `22%` 视口宽位移阈值与 `650 px/s` 甩动速度阈值，并严格尊重首尾边界；
 * 4. 物理透视反馈：驱动位移、轻微 `±4°` 3D 倾角与 `1.0f -> 0.96f` 微缩放，全程纯物理弹簧驱动。
 */
object ExhibitPagerGestureContract {

    /** 允许启动横向切页的最大光学放大镜倍率（超过该值严格让渡给放大镜平移）。 */
    const val LOUPE_SWIPE_LOCK_SCALE: Float = 1.01f

    /** 触发切页的水平位移占视口宽度比例阈值（约 22%）。 */
    const val SWIPE_DISTANCE_THRESHOLD_FRACTION: Float = 0.22f

    /** 触发甩动切页的水平速度阈值（px/s）。 */
    const val SWIPE_VELOCITY_THRESHOLD_PX_PER_SEC: Float = 650f

    /** 边缘橡胶阻尼最大渐近溢出比例（占视口宽度）。 */
    const val RUBBER_BAND_MAX_FRACTION: Float = 0.28f

    /** 横向拖拽时的 3D 轻微透视倾角上限（度）。 */
    const val MAX_TILT_DEG: Float = 4.0f

    /** 横向拖拽满幅时的最小微缩放比例。 */
    const val MIN_SWIPE_SCALE: Float = 0.96f

    /**
     * 判断当前是否允许启动详情页横向滑动切页手势：
     * - 仅当 `loupeScale` 有限且 `<= 1.01f`、未处于随笔/文案编辑态、未打开画框选择器且展品总数 `>= 2` 时返回 `true`；
     * - 放大态（`loupeScale > 1.01f`）严格返回 `false`，将单指拖拽权完整让渡给光学放大镜平移。
     */
    fun canStartHorizontalSwipe(
        loupeScale: Float,
        isEditingNote: Boolean,
        isFramePickerOpen: Boolean,
        exhibitCount: Int,
    ): Boolean {
        if (!loupeScale.isFinite()) return false
        if (loupeScale > LOUPE_SWIPE_LOCK_SCALE) return false
        if (isEditingNote || isFramePickerOpen) return false
        return exhibitCount >= 2
    }

    /**
     * 计算当前横向拖拽是否命中首张右滑或末张左滑边缘阻尼态。
     */
    fun isEdgeOverscroll(
        rawDragPx: Float,
        currentIndex: Int,
        totalCount: Int,
    ): Boolean {
        if (!rawDragPx.isFinite() || totalCount <= 0 || rawDragPx == 0f) return false
        val safeIndex = currentIndex.coerceIn(0, totalCount - 1)
        val atStartPullingRight = safeIndex == 0 && rawDragPx > 0f
        val atEndPullingLeft = safeIndex == totalCount - 1 && rawDragPx < 0f
        return atStartPullingRight || atEndPullingLeft
    }

    /**
     * 计算横向拖拽的实际阻尼位移：
     * - 非有限值、非正视口宽度或非正展品数量安全归零；
     * - 首张继续右滑（`currentIndex == 0 && rawDragPx > 0`）或末张继续左滑（`currentIndex == totalCount - 1 && rawDragPx < 0`）
     *   施加平滑渐近橡胶阻尼（严格单调且不超过 `viewportWidthPx * RUBBER_BAND_MAX_FRACTION`）；
     * - 正常可切页方向保持 1:1 跟手位移并安全钳位至 `±viewportWidthPx`。
     */
    fun computeRubberBandOffset(
        rawDragPx: Float,
        currentIndex: Int,
        totalCount: Int,
        viewportWidthPx: Float,
    ): Float {
        if (!rawDragPx.isFinite() || !viewportWidthPx.isFinite() || viewportWidthPx <= 0f || totalCount <= 0) {
            return 0f
        }
        if (rawDragPx == 0f) return 0f

        if (isEdgeOverscroll(rawDragPx, currentIndex, totalCount)) {
            val maxOverscroll = viewportWidthPx * RUBBER_BAND_MAX_FRACTION
            val sign = if (rawDragPx > 0f) 1f else -1f
            val absDrag = abs(rawDragPx)
            val damped = maxOverscroll * tanh((absDrag / (maxOverscroll * 1.85f)).toDouble()).toFloat()
            return if (damped.isFinite()) sign * damped else 0f
        }
        return rawDragPx.coerceIn(-viewportWidthPx, viewportWidthPx)
    }

    /**
     * 综合水平位移（约 `22%` 视口宽）与松手甩动速度（约 `650 px/s`）判定切页动作，并严格尊重首尾边界。
     * - 向右滑动/甩动（正值）切至 [ExhibitPagerAction.PREVIOUS]；
     * - 向左滑动/甩动（负值）切至 [ExhibitPagerAction.NEXT]；
     * - 越过首尾边界、展品不足 2 张或输入含非有限值时严格返回 [ExhibitPagerAction.STAY]。
     */
    fun decideSwipeAction(
        dragOffsetPx: Float,
        velocityPxPerSec: Float,
        viewportWidthPx: Float,
        currentIndex: Int,
        totalCount: Int,
    ): ExhibitPagerAction {
        if (!dragOffsetPx.isFinite() ||
            !velocityPxPerSec.isFinite() ||
            !viewportWidthPx.isFinite() ||
            viewportWidthPx <= 0f ||
            totalCount <= 1
        ) {
            return ExhibitPagerAction.STAY
        }
        val safeIndex = currentIndex.coerceIn(0, totalCount - 1)
        val distanceThreshold = viewportWidthPx * SWIPE_DISTANCE_THRESHOLD_FRACTION
        val reverseCancelTolerance = distanceThreshold * 0.25f

        val wantsPrevious = (velocityPxPerSec >= SWIPE_VELOCITY_THRESHOLD_PX_PER_SEC &&
            dragOffsetPx >= -reverseCancelTolerance) ||
            dragOffsetPx >= distanceThreshold

        val wantsNext = (velocityPxPerSec <= -SWIPE_VELOCITY_THRESHOLD_PX_PER_SEC &&
            dragOffsetPx <= reverseCancelTolerance) ||
            dragOffsetPx <= -distanceThreshold

        return when {
            wantsPrevious && !wantsNext && safeIndex > 0 -> ExhibitPagerAction.PREVIOUS
            wantsNext && !wantsPrevious && safeIndex < totalCount - 1 -> ExhibitPagerAction.NEXT
            else -> ExhibitPagerAction.STAY
        }
    }

    /**
     * 根据切页动作解析下一个合法展品索引，严格钳位在 `0..totalCount - 1`（空集安全返回 `0`）。
     */
    fun resolveNextIndex(
        currentIndex: Int,
        totalCount: Int,
        action: ExhibitPagerAction,
    ): Int {
        if (totalCount <= 0) return 0
        val safeIndex = currentIndex.coerceIn(0, totalCount - 1)
        return when (action) {
            ExhibitPagerAction.STAY -> safeIndex
            ExhibitPagerAction.PREVIOUS -> (safeIndex - 1).coerceAtLeast(0)
            ExhibitPagerAction.NEXT -> (safeIndex + 1).coerceAtMost(totalCount - 1)
        }
    }

    /**
     * 根据当前水平位移与视口宽度计算切页物理透视动效反馈：
     * - 阻尼位移钳位在 `±viewportWidthPx`；
     * - 3D 轻微透视倾角严格钳位在 `±4°`；
     * - 微缩放比例平滑过渡 `1.0f -> 0.96f`。
     */
    fun computeTransitionMotion(
        offsetPx: Float,
        viewportWidthPx: Float,
        isEdgeDamped: Boolean = false,
    ): ExhibitSwipeFeedback {
        if (!offsetPx.isFinite() || !viewportWidthPx.isFinite() || viewportWidthPx <= 0f) {
            return ExhibitSwipeFeedback(
                dampedOffsetPx = 0f,
                rotationYDeg = 0f,
                scale = 1f,
                isEdgeDamped = isEdgeDamped,
            )
        }
        val clampedOffset = offsetPx.coerceIn(-viewportWidthPx, viewportWidthPx)
        val normalized = (clampedOffset / viewportWidthPx).coerceIn(-1f, 1f)
        val progress = abs(normalized)
        val rotationYDeg = (normalized * MAX_TILT_DEG).coerceIn(-MAX_TILT_DEG, MAX_TILT_DEG)
        val scale = (1f - (1f - MIN_SWIPE_SCALE) * progress).coerceIn(MIN_SWIPE_SCALE, 1f)
        return ExhibitSwipeFeedback(
            dampedOffsetPx = clampedOffset,
            rotationYDeg = rotationYDeg,
            scale = scale,
            isEdgeDamped = isEdgeDamped,
        )
    }

    /**
     * 格式化详情页顶部极克制等宽数字位次标签（如 `03 / 12`）。
     */
    fun formatExhibitPositionCounter(
        currentIndex: Int,
        totalCount: Int,
    ): String {
        val safeTotal = totalCount.coerceAtLeast(1)
        val safePos = currentIndex.coerceIn(0, safeTotal - 1) + 1
        val posStr = safePos.toString().padStart(2, '0')
        val totalStr = safeTotal.toString().padStart(2, '0')
        return "$posStr / $totalStr"
    }
}

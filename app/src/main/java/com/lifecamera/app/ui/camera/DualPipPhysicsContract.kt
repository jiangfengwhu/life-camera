package com.lifecamera.app.ui.camera

import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import kotlin.math.max
import kotlin.math.min

/**
 * 双摄画中画（PiP）四角磁吸象限枚举（纯 Kotlin，支持 JVM 独立单测）：
 * 与既有 [PipAnchor] 保持 1:1 无损双向映射，同时提供规范化坐标与中文方位标签。
 */
enum class PipCorner(
    val chineseLabel: String,
    val normalizedX: Float,
    val normalizedY: Float,
) {
    TOP_START(chineseLabel = "左上角", normalizedX = 0f, normalizedY = 0f),
    TOP_END(chineseLabel = "右上角", normalizedX = 1f, normalizedY = 0f),
    BOTTOM_START(chineseLabel = "左下角", normalizedX = 0f, normalizedY = 1f),
    BOTTOM_END(chineseLabel = "右下角", normalizedX = 1f, normalizedY = 1f);

    fun toPipAnchor(): PipAnchor = when (this) {
        TOP_START -> PipAnchor.TOP_START
        TOP_END -> PipAnchor.TOP_END
        BOTTOM_START -> PipAnchor.BOTTOM_START
        BOTTOM_END -> PipAnchor.BOTTOM_END
    }

    companion object {
        fun fromPipAnchor(anchor: PipAnchor): PipCorner = when (anchor) {
            PipAnchor.TOP_START -> TOP_START
            PipAnchor.TOP_END -> TOP_END
            PipAnchor.BOTTOM_START -> BOTTOM_START
            PipAnchor.BOTTOM_END -> BOTTOM_END
        }
    }
}

/**
 * 双摄 PiP 安全拖拽与四角吸附包络边界（左上角原点坐标空间，单位：px）。
 */
data class PipBounds(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
) {
    val spanX: Float get() = (maxX - minX).coerceAtLeast(0f)
    val spanY: Float get() = (maxY - minY).coerceAtLeast(0f)
    val centerX: Float get() = (minX + maxX) * 0.5f
    val centerY: Float get() = (minY + maxY) * 0.5f
}

/**
 * 5 种双摄形态（正圆 / 圆角方窗 / 竖胶囊 / 上下分屏 / 左右分屏）的统一归一化目标几何。
 */
data class PipTargetGeometry(
    val widthFraction: Float,
    val heightFraction: Float,
    val cornerRadiusFraction: Float,
    val isSplitMode: Boolean,
)

/**
 * PiP 实时拖拽物理反馈快照：
 * - [xPx] / [yPx]：零抖动边界钳位后的实时左上角坐标；
 * - [elevationScale]：拖拽悬浮抬升比例（静止 `1.0f` → 拖拽 `1.04f`）；
 * - [tiltXDeg] / [tiltYDeg]：随拖拽速度联动的极克制 3D 空气阻力微倾角（`±3.5°` 严格钳位，松手归零）。
 */
data class PipDragFeedback(
    val xPx: Float,
    val yPx: Float,
    val elevationScale: Float,
    val tiltXDeg: Float,
    val tiltYDeg: Float,
)

/**
 * 透传给双摄成片合成管线（`DualPhotoCompositor` / `DualCompositeGeometryContract`）的规范化四角坐标。
 */
data class PipNormalizedCorner(
    val corner: PipCorner,
    val normalizedX: Float,
    val normalizedY: Float,
)

/**
 * 双摄画中画（PiP）速度预测型四角磁吸物理契约、零抖动边界钳位与 5 形态连续微变形纯 Kotlin 数学引擎。
 *
 * 对标 iOS FaceTime / Apple Photo Booth / (Not Boring) Camera 实体镜片阻尼物理：
 * 1. 精确安全拖拽包络，确保 PiP 永不越出取景窗或被圆角裁切，对非有限值与极小容器零崩溃防御；
 * 2. 速度外推型象限预测（默认前瞻 `0.14s` 并对极端速度钳位），轻甩即可自然跨象限吸合；
 * 3. 拖拽时微悬浮抬升（`1.0f -> 1.04f`）+ 极克制 3D 空气阻力倾角（`±3.5°` 钳位），松手平滑归零；
 * 4. 统一输出 5 种双摄形态占比与圆角系数，与 `DualCompositeGeometryContract` 成片合成 100% 一致。
 */
object DualPipPhysicsContract {

    /** 速度预测默认前瞻时间（秒）。 */
    const val DEFAULT_PROJECTION_SECONDS: Float = 0.14f

    /** 最大有效甩手速度上限（px/s），防止极端手势速度导致数值溢出。 */
    const val MAX_VELOCITY_PX_PER_SEC: Float = 6000f

    /** 静止态与拖拽态悬浮抬升比例。 */
    const val REST_ELEVATION_SCALE: Float = 1.0f
    const val DRAG_ELEVATION_SCALE: Float = DualCameraContract.PIP_DRAG_SCALE

    /** 3D 空气阻力微倾角绝对上限（度）。 */
    const val MAX_TILT_DEG: Float = 3.5f

    /** 达到满额 3D 微倾角所需的参考拖拽速度（px/s）。 */
    const val TILT_VELOCITY_REFERENCE_PX_PER_SEC: Float = 1800f

    /** PiP 非分屏形态允许占据容器单轴最大比例（与 `DualCameraContract.computePipRect` 对齐）。 */
    const val MAX_PIP_AXIS_FRACTION: Float = 0.62f

    /** 四角磁吸临界欠阻尼弹簧参数（零 fadeIn / fadeOut / Crossfade）。 */
    const val SNAP_SPRING_DAMPING_RATIO: Float = DualCameraContract.PIP_SNAP_SPRING_DAMPING
    const val SNAP_SPRING_STIFFNESS: Float = DualCameraContract.PIP_SNAP_SPRING_STIFFNESS

    /** 5 形态连续微变形弹簧参数。 */
    const val MORPH_SPRING_DAMPING_RATIO: Float = DualCameraContract.SWAP_SPRING_DAMPING
    const val MORPH_SPRING_STIFFNESS: Float = DualCameraContract.SWAP_SPRING_STIFFNESS

    /**
     * 计算等边距安全拖拽包络，确保 PiP 永不越出取景窗或被圆角裁切；
     * 对 `NaN` / `Infinity` / 负数 / 极小容器均保证返回有限且 `min <= max` 的安全包络。
     */
    fun computePipBounds(
        containerWidthPx: Float,
        containerHeightPx: Float,
        pipWidthPx: Float,
        pipHeightPx: Float,
        marginPx: Float,
    ): PipBounds {
        val safeMargin = sanitizeNonNegative(marginPx)
        return computePipBounds(
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            pipWidthPx = pipWidthPx,
            pipHeightPx = pipHeightPx,
            safeStartPx = safeMargin,
            safeEndPx = safeMargin,
            safeTopPx = safeMargin,
            safeBottomPx = safeMargin,
        )
    }

    /**
     * 计算支持 Edge-to-Edge 与 HUD 避让的非对称安全拖拽包络。
     */
    fun computePipBounds(
        containerWidthPx: Float,
        containerHeightPx: Float,
        pipWidthPx: Float,
        pipHeightPx: Float,
        safeStartPx: Float,
        safeEndPx: Float,
        safeTopPx: Float,
        safeBottomPx: Float,
    ): PipBounds {
        val safeW = sanitizeNonNegative(containerWidthPx)
        val safeH = sanitizeNonNegative(containerHeightPx)
        val safePipW = sanitizeNonNegative(pipWidthPx)
        val safePipH = sanitizeNonNegative(pipHeightPx)

        val availX = (safeW - safePipW).coerceAtLeast(0f)
        val reqStart = sanitizeNonNegative(safeStartPx)
        val reqEnd = sanitizeNonNegative(safeEndPx)
        val (minX, maxX) = resolveAxisBounds(availX, reqStart, reqEnd)

        val availY = (safeH - safePipH).coerceAtLeast(0f)
        val reqTop = sanitizeNonNegative(safeTopPx)
        val reqBottom = sanitizeNonNegative(safeBottomPx)
        val (minY, maxY) = resolveAxisBounds(availY, reqTop, reqBottom)

        return PipBounds(
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY,
        )
    }

    /**
     * 将任意原始拖拽坐标零抖动钳位至安全包络 [bounds] 内，自动防御 `NaN`/`Infinity` 与倒置包络。
     */
    fun clampDragPosition(
        rawX: Float,
        rawY: Float,
        bounds: PipBounds,
    ): Pair<Float, Float> {
        val safeBounds = sanitizeBounds(bounds)
        val x = if (rawX.isFinite()) rawX.coerceIn(safeBounds.minX, safeBounds.maxX) else safeBounds.minX
        val y = if (rawY.isFinite()) rawY.coerceIn(safeBounds.minY, safeBounds.maxY) else safeBounds.minY
        return x to y
    }

    /**
     * 计算指定 [corner] 在安全包络 [bounds] 内的精确左上角坐标。
     */
    fun computeCornerPosition(
        corner: PipCorner,
        bounds: PipBounds,
    ): Pair<Float, Float> {
        val safeBounds = sanitizeBounds(bounds)
        val x = when (corner) {
            PipCorner.TOP_START, PipCorner.BOTTOM_START -> safeBounds.minX
            PipCorner.TOP_END, PipCorner.BOTTOM_END -> safeBounds.maxX
        }
        val y = when (corner) {
            PipCorner.TOP_START, PipCorner.TOP_END -> safeBounds.minY
            PipCorner.BOTTOM_START, PipCorner.BOTTOM_END -> safeBounds.maxY
        }
        return x to y
    }

    /**
     * 结合物理速度外推（`projected = current + clampedVelocity * projectionSeconds`）预测目标吸附象限角：
     * - 静止（速度为 0）时等价于几何最近四角吸附；
     * - 轻甩时自然跨象限落位，消除纯最近距离导致的「甩不过去」僵硬感；
     * - 对极端速度进行 `±MAX_VELOCITY_PX_PER_SEC` 钳位，对 `NaN`/`Infinity` 安全回退。
     */
    fun predictSnapCorner(
        currentX: Float,
        currentY: Float,
        velocityXPxPerSec: Float,
        velocityYPxPerSec: Float,
        bounds: PipBounds,
        projectionSeconds: Float = DEFAULT_PROJECTION_SECONDS,
    ): PipCorner {
        val safeBounds = sanitizeBounds(bounds)
        val (safeX, safeY) = clampDragPosition(currentX, currentY, safeBounds)
        val safeVx = sanitizeVelocity(velocityXPxPerSec)
        val safeVy = sanitizeVelocity(velocityYPxPerSec)
        val safeProjection = if (projectionSeconds.isFinite()) {
            projectionSeconds.coerceIn(0f, 1.0f)
        } else {
            DEFAULT_PROJECTION_SECONDS
        }

        val projectedX = safeX + safeVx * safeProjection
        val projectedY = safeY + safeVy * safeProjection

        val isEnd = projectedX >= safeBounds.centerX
        val isBottom = projectedY > safeBounds.centerY

        return when {
            !isBottom && !isEnd -> PipCorner.TOP_START
            !isBottom && isEnd -> PipCorner.TOP_END
            isBottom && !isEnd -> PipCorner.BOTTOM_START
            else -> PipCorner.BOTTOM_END
        }
    }

    /**
     * 计算实时拖拽物理反馈：
     * - 拖拽中（`isDragging = true`）：输出钳位坐标、`1.04f` 悬浮抬升缩放与随速度联动的 `±3.5°` 空气阻力 3D 微倾角；
     * - 松手态（`isDragging = false`）：缩放归位 `1.0f`，3D 倾角归零 `0f`。
     */
    fun computeDragFeedback(
        rawX: Float,
        rawY: Float,
        velocityXPxPerSec: Float,
        velocityYPxPerSec: Float,
        bounds: PipBounds,
        isDragging: Boolean,
    ): PipDragFeedback {
        val (clampedX, clampedY) = clampDragPosition(rawX, rawY, bounds)
        if (!isDragging) {
            return PipDragFeedback(
                xPx = clampedX,
                yPx = clampedY,
                elevationScale = REST_ELEVATION_SCALE,
                tiltXDeg = 0f,
                tiltYDeg = 0f,
            )
        }

        val safeVx = sanitizeVelocity(velocityXPxPerSec)
        val safeVy = sanitizeVelocity(velocityYPxPerSec)

        // 水平拖拽时绕 Y 轴微倾，垂直拖拽时绕 X 轴反向微倾，模拟镜片穿过空气的阻尼倾角
        val tiltYDeg = ((safeVx / TILT_VELOCITY_REFERENCE_PX_PER_SEC) * MAX_TILT_DEG)
            .coerceIn(-MAX_TILT_DEG, MAX_TILT_DEG)
        val tiltXDeg = ((-safeVy / TILT_VELOCITY_REFERENCE_PX_PER_SEC) * MAX_TILT_DEG)
            .coerceIn(-MAX_TILT_DEG, MAX_TILT_DEG)

        return PipDragFeedback(
            xPx = clampedX,
            yPx = clampedY,
            elevationScale = DRAG_ELEVATION_SCALE,
            tiltXDeg = tiltXDeg,
            tiltYDeg = tiltYDeg,
        )
    }

    /**
     * 按 [DualLayoutShape] 统一解析 5 种双摄形态的归一化目标几何（与 `DualCompositeGeometryContract` 严格一致）。
     */
    fun resolveShapeGeometry(
        shape: DualLayoutShape,
        containerAspectRatio: Float = ViewfinderAspectContract.PRO_ASPECT_RATIO,
    ): PipTargetGeometry {
        if (shape.isSplit) {
            return when (shape) {
                DualLayoutShape.SPLIT_VERTICAL -> PipTargetGeometry(
                    widthFraction = 1.0f,
                    heightFraction = 0.5f,
                    cornerRadiusFraction = 0f,
                    isSplitMode = true,
                )
                DualLayoutShape.SPLIT_HORIZONTAL -> PipTargetGeometry(
                    widthFraction = 0.5f,
                    heightFraction = 1.0f,
                    cornerRadiusFraction = 0f,
                    isSplitMode = true,
                )
                else -> PipTargetGeometry(
                    widthFraction = 1.0f,
                    heightFraction = 0.5f,
                    cornerRadiusFraction = 0f,
                    isSplitMode = true,
                )
            }
        }

        val safeAspect = if (containerAspectRatio.isFinite() && containerAspectRatio > 0.05f) {
            containerAspectRatio
        } else {
            ViewfinderAspectContract.PRO_ASPECT_RATIO
        }
        val pipAspect = shape.pipAspectRatio.coerceAtLeast(0.1f)
        var widthFraction = shape.pipWidthFraction.coerceIn(0.05f, MAX_PIP_AXIS_FRACTION)
        var heightFraction = (widthFraction * safeAspect) / pipAspect
        if (heightFraction > MAX_PIP_AXIS_FRACTION) {
            val scale = MAX_PIP_AXIS_FRACTION / heightFraction
            heightFraction = MAX_PIP_AXIS_FRACTION
            widthFraction *= scale
        }

        return PipTargetGeometry(
            widthFraction = widthFraction,
            heightFraction = heightFraction,
            cornerRadiusFraction = shape.pipCornerRatio.coerceIn(0f, 0.5f),
            isSplitMode = false,
        )
    }

    /**
     * 按形态序号（循环取模安全防御越界/负数索引）解析 5 种双摄形态的归一化目标几何。
     */
    fun resolveShapeGeometry(
        shapeIndex: Int,
        containerAspectRatio: Float = ViewfinderAspectContract.PRO_ASPECT_RATIO,
    ): PipTargetGeometry {
        val entries = DualLayoutShape.entries
        val normalizedIndex = ((shapeIndex % entries.size) + entries.size) % entries.size
        return resolveShapeGeometry(
            shape = entries[normalizedIndex],
            containerAspectRatio = containerAspectRatio,
        )
    }

    /**
     * 输出用于双摄成片合成管线的规范化四角坐标快照。
     */
    fun computeNormalizedCorner(corner: PipCorner): PipNormalizedCorner = PipNormalizedCorner(
        corner = corner,
        normalizedX = corner.normalizedX,
        normalizedY = corner.normalizedY,
    )

    /**
     * 生成画中画副镜头 TalkBack 自然中文无障碍描述（复用 [AccessibilitySemanticsContract]）。
     */
    fun buildPipAccessibilityDescription(
        corner: PipCorner,
        shape: DualLayoutShape,
    ): String {
        val shapeLabel = when (shape) {
            DualLayoutShape.CIRCLE -> "圆形"
            DualLayoutShape.SQUIRCLE -> "圆角方窗"
            DualLayoutShape.CAPSULE -> "胶囊"
            DualLayoutShape.SPLIT_VERTICAL -> "上下分屏"
            DualLayoutShape.SPLIT_HORIZONTAL -> "左右分屏"
        }
        return AccessibilitySemanticsContract.buildCameraControlDescription(
            controlName = "画中画副镜头",
            stateLabel = "当前位于${corner.chineseLabel}，${shapeLabel}形态",
            valueLabel = "可拖拽至四角，轻点互换主副镜头或双击切换形态",
        )
    }

    private fun resolveAxisBounds(
        availableSpan: Float,
        reqStart: Float,
        reqEnd: Float,
    ): Pair<Float, Float> {
        if (availableSpan <= 0f) return 0f to 0f
        val totalReq = reqStart + reqEnd
        return if (totalReq <= availableSpan) {
            reqStart to (availableSpan - reqEnd).coerceAtLeast(reqStart)
        } else {
            val scale = availableSpan / totalReq.coerceAtLeast(1e-6f)
            val pos = (reqStart * scale).coerceIn(0f, availableSpan)
            pos to pos
        }
    }

    private fun sanitizeNonNegative(value: Float): Float {
        return if (value.isFinite() && value > 0f) value else 0f
    }

    private fun sanitizeVelocity(value: Float): Float {
        return if (value.isFinite()) {
            value.coerceIn(-MAX_VELOCITY_PX_PER_SEC, MAX_VELOCITY_PX_PER_SEC)
        } else {
            0f
        }
    }

    private fun sanitizeBounds(bounds: PipBounds): PipBounds {
        val rawMinX = if (bounds.minX.isFinite()) bounds.minX else 0f
        val rawMaxX = if (bounds.maxX.isFinite()) bounds.maxX else rawMinX
        val rawMinY = if (bounds.minY.isFinite()) bounds.minY else 0f
        val rawMaxY = if (bounds.maxY.isFinite()) bounds.maxY else rawMinY
        return PipBounds(
            minX = min(rawMinX, rawMaxX),
            maxX = max(rawMinX, rawMaxX),
            minY = min(rawMinY, rawMaxY),
            maxY = max(rawMinY, rawMaxY),
        )
    }
}

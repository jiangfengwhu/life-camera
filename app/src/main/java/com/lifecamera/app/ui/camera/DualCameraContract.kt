package com.lifecamera.app.ui.camera

import kotlin.math.hypot
import kotlin.math.min

/**
 * 前后置同框双摄硬件捕获模式：
 * - [HARDWARE_CONCURRENT]：Android CameraX ConcurrentCamera 真并发双摄（双 ISP 机型）；
 * - [DUAL_STAGE_SMART_CAPTURE]：智能分时双摄合拍（模拟器与单 ISP 机型无缝降级，零禁用、零黑屏崩溃）。
 */
enum class DualCaptureMode {
    HARDWARE_CONCURRENT,
    DUAL_STAGE_SMART_CAPTURE,
}

/**
 * 前后置同框 5 种取景框形态（零设置页，直选或双击副窗循环切换）：
 * 1. [CIRCLE]：圆形镜头窗（宽约取景器 32%，1.5dp CNC 金属细边 + 柔和景深阴影）
 * 2. [SQUIRCLE]：超椭圆方窗（3:4 比例、G2 连续大圆角 + 金属高光描边，默认形态）
 * 3. [CAPSULE]：胶片胶囊窗（9:16 竖向窄长胶囊，遮挡面积最小）
 * 4. [SPLIT_VERTICAL]：上下 50/50 分屏（中间 2dp 深黑精密分隔线）
 * 5. [SPLIT_HORIZONTAL]：左右 50/50 分屏（中间 2dp 深黑精密分隔线）
 */
enum class DualLayoutShape(
    val code: String,
    val label: String,
    val isSplit: Boolean,
    val pipWidthFraction: Float,
    val pipAspectRatio: Float, // width / height
    val pipCornerRatio: Float, // relative to min(width, height)
) {
    CIRCLE(
        code = "CIRCLE",
        label = "圆形",
        isSplit = false,
        pipWidthFraction = 0.32f,
        pipAspectRatio = 1.0f,
        pipCornerRatio = 0.50f,
    ),
    SQUIRCLE(
        code = "SQUIRCLE",
        label = "方窗",
        isSplit = false,
        pipWidthFraction = 0.30f,
        pipAspectRatio = 3f / 4f,
        pipCornerRatio = 0.28f,
    ),
    CAPSULE(
        code = "CAPSULE",
        label = "胶囊",
        isSplit = false,
        pipWidthFraction = 0.23f,
        pipAspectRatio = 9f / 16f,
        pipCornerRatio = 0.50f,
    ),
    SPLIT_VERTICAL(
        code = "SPLIT_V",
        label = "上下",
        isSplit = true,
        pipWidthFraction = 1.0f,
        pipAspectRatio = 1.0f,
        pipCornerRatio = 0f,
    ),
    SPLIT_HORIZONTAL(
        code = "SPLIT_H",
        label = "左右",
        isSplit = true,
        pipWidthFraction = 0.5f,
        pipAspectRatio = 1.0f,
        pipCornerRatio = 0f,
    );

    fun next(): DualLayoutShape {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

/**
 * 画中画（PiP）四角安全区磁吸锚点。
 */
enum class PipAnchor {
    TOP_START,
    TOP_END,
    BOTTOM_START,
    BOTTOM_END,
}

/**
 * 前后置同框 UI 状态快照。
 */
data class DualCameraUiState(
    val enabled: Boolean = false,
    val captureMode: DualCaptureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
    val layoutShape: DualLayoutShape = DualLayoutShape.SQUIRCLE,
    val pipAnchor: PipAnchor = PipAnchor.TOP_END,
    val primaryIsFront: Boolean = false,
    val isCapturingStageTwo: Boolean = false,
    val swapGeneration: Int = 0,
)

/**
 * 纯浮点矩形几何描述（无 Android 平台依赖，便于 JVM 单元测试与合成画布复用）。
 */
data class DualViewportRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val centerX: Float get() = left + width * 0.5f
    val centerY: Float get() = top + height * 0.5f
}

/**
 * 前后置同框几何、物理弹簧与惯性磁吸吸附纯数学契约。
 */
object DualCameraContract {
    /** 主副互换物理弹簧参数（零 fadeIn/fadeOut）。 */
    const val SWAP_SPRING_DAMPING: Float = 0.78f
    const val SWAP_SPRING_STIFFNESS: Float = 420f

    /** 副窗四角磁吸回位物理弹簧参数。 */
    const val PIP_SNAP_SPRING_DAMPING: Float = 0.72f
    const val PIP_SNAP_SPRING_STIFFNESS: Float = 380f

    /** 副窗拖起时的微放大比例。 */
    const val PIP_DRAG_SCALE: Float = 1.04f

    /** PiP CNC 金属细边宽度（dp）与分屏精密分隔线宽度（dp）。 */
    const val PIP_BORDER_DP: Float = 1.5f
    const val SPLIT_DIVIDER_DP: Float = 2.0f

    /**
     * PiP 双层光学镜框与分屏精密隔断契约（对标 AndroidLiquidGlass / DoubleTake / BeReal）：
     * - 外层 `0.75.dp` 冷银金属掠射捕光 + 内层 `1.0.dp` 深暗装配缝；
     * - 静止/拖起双层投影海拔平滑抬升（`8.dp -> 18.dp`）；
     * - 50/50 分屏 `1.0.dp` 精密阳极氧化暗金/黑曜石隔断条。
     */
    const val PIP_OUTER_RIM_DP: Float = 0.75f
    const val PIP_INNER_SEAM_DP: Float = 1.0f
    const val PIP_REST_ELEVATION_DP: Float = 8.0f
    const val PIP_DRAG_ELEVATION_DP: Float = 18.0f
    const val SPLIT_OPTICAL_BAR_DP: Float = 1.0f

    /** 并发双摄单路分辨率上限（防 ISP 带宽超限导致绑定失败）。 */
    const val CONCURRENT_MAX_WIDTH: Int = 1280
    const val CONCURRENT_MAX_HEIGHT: Int = 960

    /** 惯性磁吸速度预测前瞻时间（秒）。 */
    const val INERTIA_LOOKAHEAD_SECONDS: Float = 0.14f

    /**
     * 计算指定 [shape] 与 [anchor] 在容器内避开上下左右安全边距后的精确 PiP 矩形。
     */
    fun computePipRect(
        shape: DualLayoutShape,
        anchor: PipAnchor,
        containerWidth: Float,
        containerHeight: Float,
        safeTop: Float,
        safeBottom: Float,
        safeSide: Float,
    ): DualViewportRect {
        val safeW = containerWidth.coerceAtLeast(1f)
        val safeH = containerHeight.coerceAtLeast(1f)
        val usableW = (safeW - safeSide * 2f).coerceAtLeast(24f)
        val usableH = (safeH - safeTop - safeBottom).coerceAtLeast(24f)

        var pipW = (safeW * shape.pipWidthFraction).coerceAtMost(usableW * 0.62f)
        var pipH = (pipW / shape.pipAspectRatio.coerceAtLeast(0.1f))
        val maxPipH = usableH * 0.62f
        if (pipH > maxPipH) {
            pipH = maxPipH
            pipW = pipH * shape.pipAspectRatio
        }
        pipW = pipW.coerceAtLeast(20f)
        pipH = pipH.coerceAtLeast(20f)

        val minX = safeSide
        val maxX = (safeW - safeSide - pipW).coerceAtLeast(minX)
        val minY = safeTop
        val maxY = (safeH - safeBottom - pipH).coerceAtLeast(minY)

        val left = when (anchor) {
            PipAnchor.TOP_START, PipAnchor.BOTTOM_START -> minX
            PipAnchor.TOP_END, PipAnchor.BOTTOM_END -> maxX
        }
        val top = when (anchor) {
            PipAnchor.TOP_START, PipAnchor.TOP_END -> minY
            PipAnchor.BOTTOM_START, PipAnchor.BOTTOM_END -> maxY
        }
        return DualViewportRect(left = left, top = top, width = pipW, height = pipH)
    }

    /**
     * 计算分屏模式下主/副两块 50/50 画面矩形（中间预留 [dividerPx] 深黑精密分隔线）。
     */
    fun computeSplitRects(
        shape: DualLayoutShape,
        containerWidth: Float,
        containerHeight: Float,
        dividerPx: Float,
    ): Pair<DualViewportRect, DualViewportRect> {
        val w = containerWidth.coerceAtLeast(1f)
        val h = containerHeight.coerceAtLeast(1f)
        val d = dividerPx.coerceIn(0f, min(w, h) * 0.1f)
        return if (shape == DualLayoutShape.SPLIT_HORIZONTAL) {
            val halfW = ((w - d) * 0.5f).coerceAtLeast(1f)
            DualViewportRect(0f, 0f, halfW, h) to DualViewportRect(halfW + d, 0f, halfW, h)
        } else {
            val halfH = ((h - d) * 0.5f).coerceAtLeast(1f)
            DualViewportRect(0f, 0f, w, halfH) to DualViewportRect(0f, halfH + d, w, halfH)
        }
    }

    /**
     * 副窗松手后根据当前位置与甩手速度预测落点，并磁吸至距离最近的四角安全区锚点。
     */
    fun resolveNearestAnchorWithInertia(
        currentCenterX: Float,
        currentCenterY: Float,
        velocityXPxPerSec: Float,
        velocityYPxPerSec: Float,
        shape: DualLayoutShape,
        containerWidth: Float,
        containerHeight: Float,
        safeTop: Float,
        safeBottom: Float,
        safeSide: Float,
        lookaheadSeconds: Float = INERTIA_LOOKAHEAD_SECONDS,
    ): PipAnchor {
        val safeW = containerWidth.coerceAtLeast(1f)
        val safeH = containerHeight.coerceAtLeast(1f)
        val predictedX = (currentCenterX + velocityXPxPerSec * lookaheadSeconds).coerceIn(0f, safeW)
        val predictedY = (currentCenterY + velocityYPxPerSec * lookaheadSeconds).coerceIn(0f, safeH)

        var bestAnchor = PipAnchor.TOP_END
        var bestDist = Float.MAX_VALUE
        for (candidate in PipAnchor.entries) {
            val rect = computePipRect(
                shape = shape,
                anchor = candidate,
                containerWidth = safeW,
                containerHeight = safeH,
                safeTop = safeTop,
                safeBottom = safeBottom,
                safeSide = safeSide,
            )
            val dist = hypot(predictedX - rect.centerX, predictedY - rect.centerY)
            if (dist < bestDist) {
                bestDist = dist
                bestAnchor = candidate
            }
        }
        return bestAnchor
    }
}

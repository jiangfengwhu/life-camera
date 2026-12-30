package com.lifecamera.app.ui.camera

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 双摄 50/50 分屏隔断条方向枚举（纯 Kotlin，支持 JVM 独立单测）：
 * - [NONE]：非分屏模式（圆形 / 圆角方窗 / 胶囊画中画）；
 * - [VERTICAL_LEFT_RIGHT]：左右 50/50 分屏（竖向中缝隔断条）；
 * - [HORIZONTAL_TOP_BOTTOM]：上下 50/50 分屏（横向中缝隔断条）。
 */
enum class SplitDividerOrientation {
    NONE,
    VERTICAL_LEFT_RIGHT,
    HORIZONTAL_TOP_BOTTOM,
}

/**
 * 不可变 50/50 分屏精密隔断与中缝互换钮几何规格（纯 Kotlin，无 Android 平台依赖）。
 *
 * @property orientation 分屏隔断方向
 * @property dividerThicknessDp 深黑精密隔断槽宽（默认 `1.0.dp`）
 * @property highlightLineDp 顶部/左侧金属倒角高光细线宽（默认 `0.5.dp`）
 * @property shadowEdgeDp 底部/右侧微暗装配阴线宽（默认 `0.5.dp`）
 * @property seamInsetPx 像素级内缩补偿，用于防止相邻画面亚像素渗边
 * @property swapButtonDiameterDp 中心微凹金属互换圆钮视觉直径（默认 `32.0.dp`，外层包裹 `>= 48.dp` 隐形热区）
 * @property swapButtonElevationDp 中心互换圆钮光学悬浮海拔（默认 `6.0.dp`）
 */
data class SplitDividerSpec(
    val orientation: SplitDividerOrientation,
    val dividerThicknessDp: Float,
    val highlightLineDp: Float,
    val shadowEdgeDp: Float,
    val seamInsetPx: Float,
    val swapButtonDiameterDp: Float,
    val swapButtonElevationDp: Float,
)

/**
 * 归一化 `[0f..1f]` 空间矩形几何描述，确保实时取景器与 `DualPhotoCompositor` 成片合成共用同一套精确数学几何。
 */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    /**
     * 按容器像素宽高展开为 [DualViewportRect]。
     */
    fun toViewportRect(containerWidth: Float, containerHeight: Float): DualViewportRect {
        val w = containerWidth.coerceAtLeast(1f)
        val h = containerHeight.coerceAtLeast(1f)
        return DualViewportRect(
            left = left * w,
            top = top * h,
            width = width * w,
            height = height * h,
        )
    }
}

/**
 * 前后主副镜头互换瞬间的物理微动效快照（纯弹簧驱动，零淡入淡出）：
 * - [rotationDegrees]：中心精密金属微凹互换钮顺时针旋转角（`0f..180f`）；
 * - [scaleDip]：分屏两半或 PiP 窗克制呼吸回弹缩放（`1.0f -> 0.965f -> 1.0f`）；
 * - [seamPulseAlpha]：中缝金属倒角线微光脉冲不透明度（首尾严格归 `0f`，中段峰值 `0.28f`）。
 */
data class SwapAnimationSpec(
    val rotationDegrees: Float,
    val scaleDip: Float,
    val seamPulseAlpha: Float,
)

/**
 * 双摄 50/50 上下/左右分屏精工契约（纯 Kotlin，JVM 可单测）：
 * 1. 统一定义精密中缝隔断条（`#08080A` 深黑底槽 + `0.5.dp` 金属倒角高光细线 + 微暗装配边）与中心微凹金属互换钮规格；
 * 2. 提供前后主副互换物理微动效求值（`180°` 顺时针旋转 + `0.965f` 呼吸回弹 + `0.28f` 中缝微光脉冲，防御 `NaN`/越界）；
 * 3. 提供左右/上下 50/50 精确归一化双窗矩形（扣除中缝光学隔断条，保证预览与成片 100% 所见即所得对齐）；
 * 4. 提供跨分辨率自适应成片中缝像素宽（按参考 `360dp` 与预览 `1.dp` 视觉等比换算，严格钳位至 `2..10px`）。
 */
object DualSplitScreenCraftContract {

    /** 参考取景器短边宽度（dp），与 `DualCompositeGeometryContract.REFERENCE_SHORT_EDGE_DP` 严格一致。 */
    const val REFERENCE_SHORT_EDGE_DP: Float = 360f

    /** 精密隔断条默认规格（dp）。 */
    const val DEFAULT_DIVIDER_THICKNESS_DP: Float = 1.0f
    const val DEFAULT_HIGHLIGHT_LINE_DP: Float = 0.5f
    const val DEFAULT_SHADOW_EDGE_DP: Float = 0.5f
    const val DEFAULT_SWAP_BUTTON_DIAMETER_DP: Float = 32.0f
    const val DEFAULT_SWAP_BUTTON_ELEVATION_DP: Float = 6.0f
    const val MIN_TOUCH_TARGET_DP: Float = 48.0f

    /** 主副互换微动效物理参数。 */
    const val SWAP_ROTATION_TOTAL_DEGREES: Float = 180f
    const val SWAP_SCALE_DIP_MIN: Float = 0.965f
    const val SWAP_SEAM_PULSE_MAX_ALPHA: Float = 0.28f

    /** 成片物理中缝像素宽度钳位范围（px）。 */
    const val MIN_COMPOSITE_SEAM_PX: Int = 2
    const val MAX_COMPOSITE_SEAM_PX: Int = 10

    /** 归一化中缝最大允许占比，防止极端异常输入吞噬画面。 */
    const val MAX_NORMALIZED_SEAM_THICKNESS: Float = 0.10f

    /** 深黑精密隔断底槽色值 `#08080A` 与 1px 捕光高光倒角透明度 `0.16f`。 */
    const val SEAM_BASE_COLOR_HEX: Long = 0xFF08080AL
    const val SEAM_HIGHLIGHT_ALPHA: Float = 0.16f

    /**
     * 将 [DualLayoutShape] 映射为分屏隔断方向 [SplitDividerOrientation]。
     */
    fun resolveDividerOrientation(shape: DualLayoutShape): SplitDividerOrientation = when (shape) {
        DualLayoutShape.SPLIT_HORIZONTAL -> SplitDividerOrientation.VERTICAL_LEFT_RIGHT
        DualLayoutShape.SPLIT_VERTICAL -> SplitDividerOrientation.HORIZONTAL_TOP_BOTTOM
        DualLayoutShape.CIRCLE,
        DualLayoutShape.SQUIRCLE,
        DualLayoutShape.CAPSULE,
        -> SplitDividerOrientation.NONE
    }

    /**
     * 按分屏形态生成不可变 [SplitDividerSpec]。
     */
    fun resolveSplitDividerSpec(
        shape: DualLayoutShape,
        seamInsetPx: Float = 0f,
    ): SplitDividerSpec {
        val orientation = resolveDividerOrientation(shape)
        val safeInset = if (seamInsetPx.isFinite() && seamInsetPx > 0f) seamInsetPx else 0f
        return if (orientation == SplitDividerOrientation.NONE) {
            SplitDividerSpec(
                orientation = SplitDividerOrientation.NONE,
                dividerThicknessDp = 0f,
                highlightLineDp = 0f,
                shadowEdgeDp = 0f,
                seamInsetPx = 0f,
                swapButtonDiameterDp = DEFAULT_SWAP_BUTTON_DIAMETER_DP,
                swapButtonElevationDp = DEFAULT_SWAP_BUTTON_ELEVATION_DP,
            )
        } else {
            SplitDividerSpec(
                orientation = orientation,
                dividerThicknessDp = DEFAULT_DIVIDER_THICKNESS_DP,
                highlightLineDp = DEFAULT_HIGHLIGHT_LINE_DP,
                shadowEdgeDp = DEFAULT_SHADOW_EDGE_DP,
                seamInsetPx = safeInset,
                swapButtonDiameterDp = DEFAULT_SWAP_BUTTON_DIAMETER_DP,
                swapButtonElevationDp = DEFAULT_SWAP_BUTTON_ELEVATION_DP,
            )
        }
    }

    /**
     * 求值主副镜头互换物理微动效（`progress` 由 `Animatable` 弹簧从 `0f` 驱动至 `1f`）：
     * - 旋转角：`0f -> 180f` 顺时针连续旋转；
     * - 呼吸回弹：`1.0f -> 0.965f -> 1.0f` 对称余弦/正弦微缩回弹；
     * - 中缝微光脉冲：`0f -> 0.28f -> 0f` 首尾严格归零；
     * - 自动防御 `NaN` / `Infinity` / 越界输入。
     */
    fun evaluateSwapAnimation(progress: Float): SwapAnimationSpec {
        if (!progress.isFinite()) {
            return SwapAnimationSpec(
                rotationDegrees = 0f,
                scaleDip = 1.0f,
                seamPulseAlpha = 0f,
            )
        }
        val p = progress.coerceIn(0f, 1f)
        val rotation = SWAP_ROTATION_TOTAL_DEGREES * p
        val pulse = if (p <= 0f || p >= 1f) {
            0f
        } else {
            sin(p.toDouble() * PI).toFloat().coerceIn(0f, 1f)
        }
        val scaleDip = (1.0f - (1.0f - SWAP_SCALE_DIP_MIN) * pulse).coerceIn(SWAP_SCALE_DIP_MIN, 1.0f)
        val seamPulseAlpha = (SWAP_SEAM_PULSE_MAX_ALPHA * pulse).coerceIn(0f, SWAP_SEAM_PULSE_MAX_ALPHA)
        return SwapAnimationSpec(
            rotationDegrees = rotation,
            scaleDip = scaleDip,
            seamPulseAlpha = seamPulseAlpha,
        )
    }

    /**
     * 计算左右 50/50 或上下 50/50 分屏的精确归一化双窗矩形（扣除中缝极细光学隔断条）：
     * - [isVerticalSplit] = `true` 表示上下 50/50 分屏（`SPLIT_VERTICAL`），`false` 表示左右 50/50 分屏（`SPLIT_HORIZONTAL`）；
     * - 返回 `Pair(backCameraPane, frontCameraPane)`：
     *   - 当 [primaryIsBack] = `true` 时，后置主摄占据上方/左侧，前置镜头占据下方/右侧；
     *   - 当 [primaryIsBack] = `false` 时，后置主摄切换至下方/右侧，前置镜头占据上方/左侧；
     * - 预览层与 `DualPhotoCompositor` 共用此精确归一化几何，杜绝 1~3px 偏移或黑边。
     */
    fun resolveSplitPanesNormalized(
        isVerticalSplit: Boolean,
        primaryIsBack: Boolean,
        seamNormalizedThickness: Float,
    ): Pair<NormalizedRect, NormalizedRect> {
        val seam = if (seamNormalizedThickness.isFinite()) {
            seamNormalizedThickness.coerceIn(0f, MAX_NORMALIZED_SEAM_THICKNESS)
        } else {
            0f
        }
        val halfSpan = ((1f - seam) * 0.5f).coerceAtLeast(0f)
        val secondStart = (halfSpan + seam).coerceAtMost(1f)

        val firstHalf: NormalizedRect
        val secondHalf: NormalizedRect
        if (isVerticalSplit) {
            firstHalf = NormalizedRect(left = 0f, top = 0f, right = 1f, bottom = halfSpan)
            secondHalf = NormalizedRect(left = 0f, top = secondStart, right = 1f, bottom = 1f)
        } else {
            firstHalf = NormalizedRect(left = 0f, top = 0f, right = halfSpan, bottom = 1f)
            secondHalf = NormalizedRect(left = secondStart, top = 0f, right = 1f, bottom = 1f)
        }

        return if (primaryIsBack) {
            firstHalf to secondHalf
        } else {
            secondHalf to firstHalf
        }
    }

    /**
     * 根据成片短边像素（如 `1080` / `1440` / `3024`）自适应计算与预览 `1.dp` 视觉等比的物理中缝像素宽度，
     * 严格钳位至 `2..10px`，确保高分辨率成片中缝既利落又不粗笨。
     */
    fun computeCompositeSeamWidthPx(outputShortEdgePx: Int): Int {
        if (outputShortEdgePx <= 0) return MIN_COMPOSITE_SEAM_PX
        val proportional = (outputShortEdgePx.toFloat() / REFERENCE_SHORT_EDGE_DP) * DEFAULT_DIVIDER_THICKNESS_DP
        return proportional.roundToInt().coerceIn(MIN_COMPOSITE_SEAM_PX, MAX_COMPOSITE_SEAM_PX)
    }

    /**
     * 生成分屏中心互换钮的清晰中文 TalkBack 无障碍描述，明确播报当前主副画面位置。
     */
    fun buildSplitSwapAccessibilityDescription(
        isVerticalSplit: Boolean,
        primaryIsBack: Boolean,
    ): String {
        return if (isVerticalSplit) {
            if (primaryIsBack) {
                "互换前后画面，当前上方为后置主摄，下方为前置镜头"
            } else {
                "互换前后画面，当前上方为前置镜头，下方为后置主摄"
            }
        } else {
            if (primaryIsBack) {
                "互换前后画面，当前左侧为后置主摄，右侧为前置镜头"
            } else {
                "互换前后画面，当前左侧为前置镜头，右侧为后置主摄"
            }
        }
    }
}

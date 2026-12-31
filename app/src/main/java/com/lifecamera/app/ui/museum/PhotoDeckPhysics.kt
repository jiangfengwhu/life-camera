package com.lifecamera.app.ui.museum

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tanh

/**
 * 首页画廊三向手势物理方向锁枚举（对标 `(Not Boring) Vibes` / `Cosmos` / `Retro`）：
 * - `UNDECIDED`：手指移动未越过死区或尚处于夹角滞回灰区，不抢占点击与子控件交互；
 * - `HORIZONTAL_DECK`：水平主导锁定，严格独占 3D 扇形照片卡组切换；
 * - `PULL_DOWN_DARKROOM`：向下主导锁定，平滑驱动顶部下拉暗房底片库；
 * - `PULL_UP_CAMERA`：向上主导锁定，平滑驱动底部上滑半屏 Pico / 全屏 Pro 相机。
 */
internal enum class GalleryGestureLock {
    UNDECIDED,
    HORIZONTAL_DECK,
    PULL_DOWN_DARKROOM,
    PULL_UP_CAMERA,
}

/**
 * 三向手势物理方向仲裁契约（纯 Kotlin，支持 JVM 单元测试校验）：
 * - 死区保护：总位移未超过 `touchSlopPx` 时保持 `UNDECIDED`，确保中央画框与底部铜牌短按 100% 灵敏穿透；
 * - 夹角滞回（Angle Hysteresis）：
 *   - 水平主导：`|dx| >= |dy| * 1.18f`（且位于 3D 卡组交互区 `allowHorizontal = true`）锁定 `HORIZONTAL_DECK`；
 *   - 向下主导：`dy > 0` 且 `|dy| > |dx| * 1.25f` 锁定 `PULL_DOWN_DARKROOM`；
 *   - 向上主导：`dy < 0` 且 `|dy| > |dx| * 1.25f` 锁定 `PULL_UP_CAMERA`；
 * - 锁定不可逆：一旦 `currentLock != UNDECIDED`，同一次手势周期内恒定返回 `currentLock`，绝不中途斜滑串台。
 */
internal object GalleryGestureArbitrationContract {
    const val HORIZONTAL_DOMINANCE_RATIO: Float = 1.18f
    const val VERTICAL_DOMINANCE_RATIO: Float = 1.25f

    fun resolveLockedAxis(
        dx: Float,
        dy: Float,
        touchSlopPx: Float,
        currentLock: GalleryGestureLock = GalleryGestureLock.UNDECIDED,
        allowHorizontal: Boolean = true,
    ): GalleryGestureLock {
        if (currentLock != GalleryGestureLock.UNDECIDED) {
            return currentLock
        }
        if (!dx.isFinite() || !dy.isFinite()) {
            return GalleryGestureLock.UNDECIDED
        }
        val slop = if (touchSlopPx.isFinite()) touchSlopPx.coerceAtLeast(1f) else 1f
        val absDx = abs(dx)
        val absDy = abs(dy)
        if (absDx <= slop && absDy <= slop) {
            return GalleryGestureLock.UNDECIDED
        }
        return when {
            absDx > slop && absDx >= absDy * HORIZONTAL_DOMINANCE_RATIO -> {
                if (allowHorizontal) GalleryGestureLock.HORIZONTAL_DECK else GalleryGestureLock.UNDECIDED
            }
            dy > slop && absDy > absDx * VERTICAL_DOMINANCE_RATIO -> {
                GalleryGestureLock.PULL_DOWN_DARKROOM
            }
            dy < -slop && absDy > absDx * VERTICAL_DOMINANCE_RATIO -> {
                GalleryGestureLock.PULL_UP_CAMERA
            }
            else -> GalleryGestureLock.UNDECIDED
        }
    }

    fun shouldPassThroughTap(dx: Float, dy: Float, touchSlopPx: Float): Boolean =
        resolveLockedAxis(
            dx = dx,
            dy = dy,
            touchSlopPx = touchSlopPx,
            currentLock = GalleryGestureLock.UNDECIDED,
            allowHorizontal = true,
        ) == GalleryGestureLock.UNDECIDED
}

/**
 * 3D 立体叠放照片卡组基础方向锁定枚举（保留向后兼容既有契约与单测）。
 */
internal enum class GalleryGestureAxis {
    NONE,
    HORIZONTAL_DECK,
    VERTICAL_PULL_DOWN,
    VERTICAL_PULL_UP,
    IGNORED,
}

internal object GalleryGestureLockContract {
    fun resolveAxis(
        totalDx: Float,
        totalDy: Float,
        touchSlopPx: Float,
        allowHorizontal: Boolean = true,
    ): GalleryGestureAxis {
        val slop = touchSlopPx.coerceAtLeast(1f)
        val absDx = abs(totalDx)
        val absDy = abs(totalDy)
        if (absDx <= slop && absDy <= slop) {
            return GalleryGestureAxis.NONE
        }
        return when {
            absDx > slop && absDx > absDy -> {
                if (allowHorizontal) GalleryGestureAxis.HORIZONTAL_DECK else GalleryGestureAxis.IGNORED
            }
            totalDy > slop && absDy > absDx -> GalleryGestureAxis.VERTICAL_PULL_DOWN
            totalDy < -slop && absDy > absDx -> GalleryGestureAxis.VERTICAL_PULL_UP
            else -> GalleryGestureAxis.NONE
        }
    }

    fun shouldPassThroughTap(totalDx: Float, totalDy: Float, touchSlopPx: Float): Boolean =
        resolveAxis(totalDx, totalDy, touchSlopPx, allowHorizontal = true) == GalleryGestureAxis.NONE
}

/**
 * 3D 立体叠放照片卡组 / 景深视差扇形滑动切换物理契约（对标 Retro / Cosmos / Not Boring Vibes，支持 JVM 单测校验）：
 * - 当前焦点画框居中满尺寸（`scale = 1.0f`、`rotationZ = 0°`、`zIndex = 20f`）；
 * - 左右相邻画框以精致的立体叠放扇形卡组衬于后方景深层：
 *   - 缩放 `SIDE_SCALE = 0.885f`（位于 `0.87–0.90` 区间）
 *   - 扇形物理倾角 `SIDE_FAN_ROTATION_Z_DEG = 5.5f`（左 `-5.5°` / 右 `+5.5°`，位于 `±4.5°–6.5°` 区间）
 *   - 适度水平错位露边 + 轻微垂直景深落差 + 柔和景深暗化压层（无任何假墙面）
 * - 左右跟手拖动时，焦点画框带自然跟手微倾角弧线滑离，下一张画框从后方景深层优雅升至前景中心（`zIndex` 于 `|delta| = 0.5` 平滑交接），
 *   越过切换阈值实时触发 `HapticCue.TICK`，首尾边缘采用双曲正切（`tanh`）柔和橡皮筋阻尼并支持速度感知惯性投影。
 */
internal object PhotoDeckPhysics {
    const val FRAME_WIDTH_FRACTION: Float = 0.78f
    const val SIDE_SCALE: Float = 0.885f
    const val SIDE_FAN_ROTATION_Z_DEG: Float = 5.5f
    const val MAX_CARD_ROTATION_Y_DEG: Float = 6.5f
    const val DRAG_TILT_BOOST_DEG: Float = 2.0f
    const val SIDE_PEEK_OFFSET_RATIO: Float = 0.235f
    const val SWIPE_FAN_ARC_RATIO: Float = 0.16f
    const val SIDE_VERTICAL_DROP_DP: Float = 14f
    const val MAX_DEPTH_DIM_ALPHA: Float = 0.42f
    const val MAX_OVERSCROLL_SLOTS: Float = 0.24f
    const val RUBBER_BAND_SOFTNESS: Float = 1.65f
    const val DRAG_STEP_WIDTH_RATIO: Float = 0.58f
    const val CAMERA_DISTANCE_FACTOR: Float = 12f
    const val FLING_VELOCITY_THRESHOLD_PX: Float = 460f
    const val HIGH_VELOCITY_PROJECTION_THRESHOLD_PX: Float = 1850f
    const val LOW_VELOCITY_SWITCH_THRESHOLD: Float = 0.35f

    val DEPTH_DIM_COLOR: Color = Color(0xFFF5EFE4)

    val SnapSpring = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 360f,
    )

    /** 越界橡皮筋回弹专用无回弹阻尼弹簧，确保首尾边界干脆收敛不抖动。 */
    val BoundaryReturnSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 440f,
    )

    /**
     * 计算卡组水平错位与拖拽扇形弧线位移（px）：
     * - `delta = 0`：严格居中 `0f`；
     * - `0 < |delta| < 1`：跟手划出柔和扇形滑离弧线，为后方新卡升格让出通透视野；
     * - `delta = ±1`：收束至 `±sidePeekOffsetRatio * stageWidthPx` 精致扇形露边叠放位。
     */
    fun computeTranslationXPx(
        delta: Float,
        stageWidthPx: Float,
        sidePeekOffsetRatio: Float = SIDE_PEEK_OFFSET_RATIO,
    ): Float {
        val w = stageWidthPx.coerceAtLeast(1f)
        val peek = sidePeekOffsetRatio.coerceIn(0.16f, 0.30f)
        val signDir = if (delta >= 0f) 1f else -1f
        val absD = abs(delta).coerceAtMost(1.5f)
        val baseOffset = peek * absD
        val swipeArc = sin(absD.coerceAtMost(1f) * PI).toFloat() * SWIPE_FAN_ARC_RATIO
        return signDir * w * (baseOffset + swipeArc)
    }

    /** 后方叠放卡组轻微垂直下沉偏移（dp），强化前景焦点与后景卡组的立体层次。 */
    fun computeTranslationYDp(delta: Float): Float {
        val absD = abs(delta).coerceIn(0f, 1.5f)
        return (SIDE_VERTICAL_DROP_DP * absD * (0.55f + 0.45f * absD.coerceAtMost(1f))).coerceIn(0f, 22f)
    }

    /**
     * 物理扇形倾角（`rotationZ`，单位：度）：
     * - `delta = 0`：严格 `0°`；
     * - `delta = ±1`：严格 `±5.5°`（落在 `±4.5°–6.5°` 区间）；
     * - 拖拽中段叠合柔和跟手微倾角增强触觉真实感。
     */
    fun computeRotationZDeg(delta: Float): Float {
        val signDir = if (delta >= 0f) 1f else -1f
        val absD = abs(delta).coerceIn(0f, 1.4f)
        val dragBoost = sin(absD.coerceAtMost(1f) * PI).toFloat() * DRAG_TILT_BOOST_DEG
        return signDir * (SIDE_FAN_ROTATION_Z_DEG * absD + dragBoost)
    }

    /**
     * 物理 3D 水平翻转倾角（`rotationY`，单位：度）：
     * - `delta = 0`：严格 `0°`；
     * - 向左/右滑离中心时由 `GalleryNavigationRhythmContract.computeDeckCardDepthSpec` 驱动克制 3D 倾角权重，
     *   严格钳位在 `[-MAX_CARD_ROTATION_Y_DEG, MAX_CARD_ROTATION_Y_DEG]`，
     *   并与 `MuseumLightingPhysicsContract` 实时联动驱动 PBR 外框高光、防眩玻璃微掠光与 45° 卡纸芯层受光。
     */
    fun computeRotationYDeg(delta: Float): Float {
        if (!delta.isFinite()) return 0f
        val depthSpec = GalleryNavigationRhythmContract.computeDeckCardDepthSpec(delta)
        return (-depthSpec.signedTiltWeight * MAX_CARD_ROTATION_Y_DEG)
            .coerceIn(-MAX_CARD_ROTATION_Y_DEG, MAX_CARD_ROTATION_Y_DEG)
    }

    /** 景深缩放：统一由 `GalleryNavigationRhythmContract.computeDeckCardDepthSpec` 驱动，焦点卡严格 `1.0f`，左右邻卡 `0.885f`。 */
    fun computeScale(delta: Float): Float =
        GalleryNavigationRhythmContract.computeDeckCardDepthSpec(delta).scale

    /** 后方卡组柔和景深压层暗角透明度：统一由 `GalleryNavigationRhythmContract.computeDeckCardDepthSpec` 驱动。 */
    fun computeDepthDimAlpha(delta: Float): Float =
        GalleryNavigationRhythmContract.computeDeckCardDepthSpec(delta).dimAlpha

    /** 景深渲染层级：在 `|delta| = 0.5` 处平滑交接，确保升格新卡自然浮至最前层。 */
    fun computeZIndex(delta: Float): Float = 20f - abs(delta) * 10f

    /** 检测拖拽是否实时跨越了卡片切换阈值（用于即时触发 `HapticCue.TICK` 触觉反馈）。 */
    fun didCrossSwitchThreshold(previousPos: Float, currentPos: Float, itemCount: Int): Boolean {
        if (itemCount <= 1) return false
        val maxIdx = itemCount - 1
        val prevIdx = previousPos.roundToInt().coerceIn(0, maxIdx)
        val currIdx = currentPos.roundToInt().coerceIn(0, maxIdx)
        return prevIdx != currIdx
    }

    /**
     * 双曲正切（`tanh`）首尾边界柔和橡皮筋阻尼曲线：
     * - 严格奇函数对称：`f(-x) = -f(x)`，`f(0) = 0`；
     * - 严格单调递增且 C∞ 平滑，彻底消除生硬截断；
     * - 任意大幅过拉均严格渐近收敛于 `(-maxOverscrollSlots, +maxOverscrollSlots)`。
     */
    fun applyBoundaryRubberBand(
        overshootSlots: Float,
        maxOverscrollSlots: Float = MAX_OVERSCROLL_SLOTS,
    ): Float {
        if (!overshootSlots.isFinite() || !maxOverscrollSlots.isFinite()) return 0f
        val maxBand = maxOverscrollSlots.coerceAtLeast(0.01f)
        if (abs(overshootSlots) < 1e-6f) return 0f
        val scaled = (abs(overshootSlots) / (maxBand * RUBBER_BAND_SOFTNESS)).toDouble()
        val damped = (maxBand * tanh(scaled)).toFloat().coerceIn(0f, maxBand)
        return sign(overshootSlots) * damped
    }

    /**
     * 对横向拖拽增量施加首尾边界 `tanh` 橡皮筋阻尼：
     * - 合法槽位 `[0, itemCount - 1]` 内 1:1 丝滑跟手；
     * - 越过首尾边界时基于 `tanh` 导数（`sech² = 1 - (u/max)²`）平滑递增阻尼，
     *   严格收敛在 `[-MAX_OVERSCROLL_SLOTS, lastIndex + MAX_OVERSCROLL_SLOTS]`。
     */
    fun applyDragDelta(
        currentPos: Float,
        deltaX: Float,
        dragStepPx: Float,
        itemCount: Int,
    ): Float {
        if (itemCount <= 1) return 0f
        val maxIndex = (itemCount - 1).toFloat()
        val step = -deltaX / dragStepPx.coerceAtLeast(1f)
        val pushingPastStart = currentPos <= 0f && step < 0f
        val pushingPastEnd = currentPos >= maxIndex && step > 0f
        val effectiveStep = if (pushingPastStart || pushingPastEnd) {
            val overshoot = if (pushingPastStart) (-currentPos).coerceAtLeast(0f) else (currentPos - maxIndex).coerceAtLeast(0f)
            val norm = (overshoot / MAX_OVERSCROLL_SLOTS).coerceIn(0f, 0.96f)
            // 与 tanh 曲线斜率一致的平滑二次衰减阻尼（1 - norm^2），近界柔和、远界渐近收敛
            val tanhSlope = (1f - norm * norm).coerceIn(0.04f, 1f)
            step * (0.36f * tanhSlope)
        } else {
            step
        }
        return (currentPos + effectiveStep).coerceIn(-MAX_OVERSCROLL_SLOTS, maxIndex + MAX_OVERSCROLL_SLOTS)
    }

    /**
     * 速度感知目标槽位解析（100% 兼容并增强第 1 轮最后两张照片零回弹竞态保证）：
     * - 轻推一格：慢速拖拽越过 `LOW_VELOCITY_SWITCH_THRESHOLD (0.35)` 精准落入邻卡，未过阈值稳健回弹至 `dragStartIndex`；
     * - 常规快甩（`|v| > 460px/s`）：结合 `dragStartIndex` 锚定确保首尾与最后两张切换零回弹；
     * - 果断高速快甩（`|v| >= 1850px/s`）：平滑惯性投影至多跨 2 格并严格钳位至 `[0, lastIndex]`，手感轻快不飞过头。
     */
    fun resolveTargetIndex(
        currentPos: Float,
        velocityPxPerSec: Float,
        itemCount: Int,
        dragStartIndex: Int? = null,
    ): Int {
        if (itemCount <= 1) return 0
        val lastIndex = itemCount - 1
        val startIdx = (dragStartIndex ?: currentPos.roundToInt()).coerceIn(0, lastIndex)
        val clampedPos = currentPos.coerceIn(0f, lastIndex.toFloat())
        val extraJump = if (abs(velocityPxPerSec) >= HIGH_VELOCITY_PROJECTION_THRESHOLD_PX) 1 else 0
        val target = when {
            velocityPxPerSec < -FLING_VELOCITY_THRESHOLD_PX -> {
                if (clampedPos < startIdx.toFloat() - 0.05f) {
                    maxOf(startIdx, floor(clampedPos).toInt() + 1)
                } else {
                    maxOf(startIdx + 1 + extraJump, floor(clampedPos).toInt() + 1)
                }
            }
            velocityPxPerSec > FLING_VELOCITY_THRESHOLD_PX -> {
                if (clampedPos > startIdx.toFloat() + 0.05f) {
                    minOf(startIdx, ceil(clampedPos).toInt() - 1)
                } else {
                    minOf(startIdx - 1 - extraJump, ceil(clampedPos).toInt() - 1)
                }
            }
            else -> {
                if (dragStartIndex == null) {
                    clampedPos.roundToInt()
                } else {
                    val delta = clampedPos - startIdx.toFloat()
                    when {
                        delta >= LOW_VELOCITY_SWITCH_THRESHOLD -> maxOf(startIdx + 1, clampedPos.roundToInt())
                        delta <= -LOW_VELOCITY_SWITCH_THRESHOLD -> minOf(startIdx - 1, clampedPos.roundToInt())
                        else -> startIdx
                    }
                }
            }
        }
        return target.coerceIn(0, lastIndex)
    }
}

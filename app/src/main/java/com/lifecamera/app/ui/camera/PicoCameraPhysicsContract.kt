package com.lifecamera.app.ui.camera

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pico Cam 全区域上滑收起手势仲裁决策结果。
 */
enum class PicoDismissGestureDecision {
    /** 位移未超过点击死区，放行给子控件完成对焦/快门/闪光/双摄/翻转点击 */
    TAP_PASSTHROUGH,

    /** 短促向上甩滑，上滑速度达到阈值即干脆收起 */
    DISMISS_FLICK,

    /** 慢速向上拖拽，行程达到机身高度比例阈值即平滑收起 */
    DISMISS_DRAG,

    /** 已进入拖拽态但行程与速度均未达收起标准，弹性归位保持展开 */
    SNAP_BACK,
}

/**
 * Pico Cam 橘橙釉面球冠快门物理压感行程度量（纯数值结构，零分配可单测）。
 *
 * @property pressProgress 归一化按压进度（0f..1f）
 * @property travelRatio 物理下陷行程比例（0f..1f，严格单调递增）
 * @property sinkDp 物理下陷位移（0f..2.5dp）
 * @property scale 球冠压缩缩放系数（1.0f..0.935f）
 * @property shadowCompression 底座接触阴影压缩系数（1.0f..0.48f，越小阴影越收窄贴底）
 * @property specularShiftX 球冠清漆高光水平微偏移（0f..0.08f）
 * @property specularShiftY 球冠清漆高光垂直下移量（0f..0.16f）
 * @property clearcoatRoughnessDelta 按压时清漆表面高光漫散增量（0f..0.08f）
 */
data class PicoShutterTravelMetrics(
    val pressProgress: Float,
    val travelRatio: Float,
    val sinkDp: Float,
    val scale: Float,
    val shadowCompression: Float,
    val specularShiftX: Float,
    val specularShiftY: Float,
    val clearcoatRoughnessDelta: Float,
)

/**
 * Pico Cam 便携相机物理微交互、双段快门压感行程、橄榄亚克力闪光灯充能脉冲
 * 与全区域上滑收起手势仲裁纯 Kotlin 契约（零 Android / Compose 依赖，支持 JVM 单测）。
 */
object PicoCameraPhysicsContract {

    /** 慢速上拖收起所需的机身高度比例阈值（18%） */
    const val DISMISS_HEIGHT_RATIO_THRESHOLD: Float = 0.18f

    /** 短促上甩收起的向上速度阈值（px/s，向上为正） */
    const val DISMISS_FLICK_VELOCITY_UP_PX_PER_SEC: Float = 420f

    /** 手指明显反向下滑取消收起的速度阈值（px/s，向下为负） */
    const val DISMISS_CANCEL_DOWN_VELOCITY_PX_PER_SEC: Float = -280f

    /** 默认点击死区回退值（px） */
    const val DEFAULT_TOUCH_SLOP_PX: Float = 16f

    /** 上滑跟手阻尼双曲正切增益系数 */
    const val SWIPE_UP_RUBBER_BAND_GAIN: Float = 1.25f

    /** 实体橘橙球冠快门满行程物理下陷深度（dp） */
    const val MAX_SHUTTER_TRAVEL_DP: Float = 2.5f

    /** 实体橘橙球冠快门满行程按压缩放比例 */
    const val MIN_SHUTTER_PRESS_SCALE: Float = 0.935f

    /** 底座接触阴影满行程最小压缩系数 */
    const val MIN_SHADOW_COMPRESSION: Float = 0.48f

    /** 球冠清漆高光水平最大偏移量 */
    const val MAX_SPECULAR_SHIFT_X: Float = 0.08f

    /** 球冠清漆高光垂直最大偏移量 */
    const val MAX_SPECULAR_SHIFT_Y: Float = 0.16f

    /** 橄榄亚克力闪光灯电容充能微脉冲默认总时长（ms） */
    const val FLASH_CHARGE_DURATION_MS: Float = 320f

    /** 电容充能包络峰值时间归一化位置（快起 22% / 缓落 78%） */
    const val FLASH_CHARGE_PEAK_FRACTION: Float = 0.22f

    /**
     * 仲裁底部锚定 Pico Cam 全区域下滑收起手势：
     * - 未超过 `touchSlopPx` 死区严格返回 [PicoDismissGestureDecision.TAP_PASSTHROUGH]，绝不吞掉点击对焦或快门/功能键；
     * - 超过死区且向下甩速达标返回 [PicoDismissGestureDecision.DISMISS_FLICK]；
     * - 超过死区且未反向上滑、下拖行程达到机身高度 `18%` 返回 [PicoDismissGestureDecision.DISMISS_DRAG]；
     * - 其余情形返回 [PicoDismissGestureDecision.SNAP_BACK] 弹性归位。
     */
    fun evaluateFullAreaSwipeDownDismiss(
        dragDownPx: Float,
        velocityDownPxPerSec: Float,
        containerHeightPx: Float,
        touchSlopPx: Float,
    ): PicoDismissGestureDecision = evaluateFullAreaSwipeUpDismiss(
        dragUpPx = dragDownPx,
        velocityUpPxPerSec = velocityDownPxPerSec,
        containerHeightPx = containerHeightPx,
        touchSlopPx = touchSlopPx,
    )

    /**
     * 使用双曲正切（`tanh`）将下滑位移平滑映射至跟手阻尼进度 `0f..1f`。
     */
    fun computeSwipeDownRubberBandProgress(
        dragDownPx: Float,
        containerHeightPx: Float,
    ): Float = computeSwipeUpRubberBandProgress(
        dragUpPx = dragDownPx,
        containerHeightPx = containerHeightPx,
    )

    /**
     * 仲裁 Pico Cam 全区域单向收起手势（通用内核，供向下收起及历史单测复用）：
     * - 未超过 `touchSlopPx` 死区严格返回 [PicoDismissGestureDecision.TAP_PASSTHROUGH]，绝不吞掉点击对焦或快门/功能键；
     * - 超过死区且同向甩速达标返回 [PicoDismissGestureDecision.DISMISS_FLICK]；
     * - 超过死区且未反向折返、拖拽行程达到机身高度 `18%` 返回 [PicoDismissGestureDecision.DISMISS_DRAG]；
     * - 其余情形返回 [PicoDismissGestureDecision.SNAP_BACK] 弹性归位。
     */
    fun evaluateFullAreaSwipeUpDismiss(
        dragUpPx: Float,
        velocityUpPxPerSec: Float,
        containerHeightPx: Float,
        touchSlopPx: Float,
    ): PicoDismissGestureDecision {
        val safeDragUp = if (dragUpPx.isFinite()) dragUpPx else 0f
        val safeVelocityUp = if (velocityUpPxPerSec.isFinite()) velocityUpPxPerSec else 0f
        val safeTouchSlop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) {
            touchSlopPx
        } else {
            DEFAULT_TOUCH_SLOP_PX
        }

        // 1. 点击死区或非上滑方向：严格放行，绝不误触发收起或吞掉子控件点击
        if (safeDragUp <= safeTouchSlop) {
            return PicoDismissGestureDecision.TAP_PASSTHROUGH
        }

        // 2. 短促上甩：向上速度达到阈值即干脆收起
        if (safeVelocityUp >= DISMISS_FLICK_VELOCITY_UP_PX_PER_SEC) {
            return PicoDismissGestureDecision.DISMISS_FLICK
        }

        // 3. 容器高度异常保护
        if (!containerHeightPx.isFinite() || containerHeightPx <= 0f) {
            return PicoDismissGestureDecision.SNAP_BACK
        }

        // 4. 慢速上拖：未明显反向折返且行程达到高度阈值 0.18f 即收起
        if (safeVelocityUp > DISMISS_CANCEL_DOWN_VELOCITY_PX_PER_SEC &&
            safeDragUp >= containerHeightPx * DISMISS_HEIGHT_RATIO_THRESHOLD
        ) {
            return PicoDismissGestureDecision.DISMISS_DRAG
        }

        return PicoDismissGestureDecision.SNAP_BACK
    }

    /**
     * 使用双曲正切（`tanh`）将上滑位移平滑映射至跟手阻尼进度 `0f..1f`。
     * 对 `NaN`、非有限值、负值或非法容器高度安全归零。
     */
    fun computeSwipeUpRubberBandProgress(
        dragUpPx: Float,
        containerHeightPx: Float,
    ): Float {
        if (!dragUpPx.isFinite() || dragUpPx <= 0f) return 0f
        if (!containerHeightPx.isFinite() || containerHeightPx <= 0f) return 0f
        val normalized = (dragUpPx / containerHeightPx).coerceAtLeast(0f)
        val damped = tanh((normalized * SWIPE_UP_RUBBER_BAND_GAIN).toDouble()).toFloat()
        return if (damped.isFinite()) damped.coerceIn(0f, 1f) else 0f
    }

    /**
     * 计算橘橙球冠快门在不同按压进度（`0f..1f`）下的物理下陷行程、底座阴影收窄与清漆高光偏移。
     * 所有输出分量均保持物理连续且严格单调，对 `NaN`/非有限输入安全归零。
     */
    fun computeShutterTravelMetrics(pressProgress: Float): PicoShutterTravelMetrics {
        val p = if (pressProgress.isFinite()) pressProgress.coerceIn(0f, 1f) else 0f
        // 前段轻巧触动、后段紧致触底的严格单调阻尼曲线（导数 1.22 - 0.44p 恒 > 0）
        val travel = (p * (1.22f - 0.22f * p)).coerceIn(0f, 1f)
        val sinkDp = travel * MAX_SHUTTER_TRAVEL_DP
        val scale = 1f - (1f - MIN_SHUTTER_PRESS_SCALE) * travel
        val shadowCompression = 1f - (1f - MIN_SHADOW_COMPRESSION) * travel
        val specularShiftX = travel * MAX_SPECULAR_SHIFT_X
        val specularShiftY = travel * MAX_SPECULAR_SHIFT_Y
        val clearcoatRoughnessDelta = travel * 0.08f
        return PicoShutterTravelMetrics(
            pressProgress = p,
            travelRatio = travel,
            sinkDp = sinkDp,
            scale = scale,
            shadowCompression = shadowCompression,
            specularShiftX = specularShiftX,
            specularShiftY = specularShiftY,
            clearcoatRoughnessDelta = clearcoatRoughnessDelta,
        )
    }

    /**
     * 计算橄榄透光亚克力闪光灯的物理电容充能微光包络（快起缓落，边界精确归零）：
     * - `elapsedMs <= 0f`、`elapsedMs >= durationMs` 或任意非有限/非法参数严格返回 `0f`；
     * - 前 `22%` 时长平滑快速抬升至峰值 `1.0f`，后 `78%` 时长按电容指数衰减缓落归零。
     */
    fun computeFlashChargePulse(
        elapsedMs: Float,
        durationMs: Float = FLASH_CHARGE_DURATION_MS,
    ): Float {
        if (!elapsedMs.isFinite() || !durationMs.isFinite()) return 0f
        if (durationMs <= 0f || elapsedMs <= 0f || elapsedMs >= durationMs) return 0f

        val t = (elapsedMs / durationMs).coerceIn(0f, 1f)
        val value = if (t < FLASH_CHARGE_PEAK_FRACTION) {
            val rise = t / FLASH_CHARGE_PEAK_FRACTION
            sin(rise * (PI * 0.5)).toFloat()
        } else {
            val u = ((t - FLASH_CHARGE_PEAK_FRACTION) / (1f - FLASH_CHARGE_PEAK_FRACTION)).coerceIn(0f, 1f)
            val oneMinusU = 1f - u
            (oneMinusU * oneMinusU * exp((-1.6f * u).toDouble()).toFloat())
        }
        return if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
    }
}

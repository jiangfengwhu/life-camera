package com.lifecamera.app.ui.camera.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 双形态纯摄影相机第二阶段统一物理动效常量与纯函数工具。
 * 所有弹簧阻尼、刚度、贝塞尔曲线与时序均反推自 60fps 标杆视频逐帧拆解：
 * - 零 fadeIn / fadeOut / Crossfade，全链路依靠可逆物理弹簧与 3D 实体形变驱动。
 * - 所有函数均为纯计算函数，支持在 graphicsLayer / drawBehind 渲染期零分配调用与 JVM 单元测试覆盖。
 */
object CameraMotionTokens {

    // ================= 1. Pico Cam 进出场与快门、拍立得吐片 =================

    /** Pico 弹出弹簧（~650ms 完整展开，带 ~2% 柔和过冲） */
    val PicoEntrySpring: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 340f,
    )

    /** Pico 收起弹簧（~200ms 干脆收起） */
    val PicoRetractSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 780f,
    )

    /** Pico 三键与专业拨片错峰浮出弹簧（+350ms 起步，40ms 错峰） */
    val PicoControlsPopSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.66f,
        stiffness = 560f,
    )

    /** Pico 橘橙快门按压下沉弹簧（33–50ms 下沉至 0.935× + 2.5dp） */
    val PicoShutterPressSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 1800f,
    )

    /** Pico 橘橙快门弹性回弹弹簧 */
    val PicoShutterReboundSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.58f,
        stiffness = 900f,
    )

    /** 拍立得顶部黑槽马达匀速带阻尼出纸缓动（1750ms） */
    val PolaroidMotorFeedEasing: CubicBezierEasing = CubicBezierEasing(0.18f, 0.04f, 0.82f, 0.96f)

    /** 拍立得末 50ms 脱槽拍平回弹弹簧 */
    val PolaroidReleaseSnapSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.62f,
        stiffness = 520f,
    )

    // ================= 2. Pico ↔ (Not Boring) 连续实体形变 =================

    /** 重质感 CNC 展开弹簧（~420ms） */
    val DualMorphExpandSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 360f,
    )

    /** 折叠回 Pico 弹簧（~340ms） */
    val DualMorphCollapseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 440f,
    )

    /** 专业机身控件错峰入槽弹簧 */
    val ProDeckSeatSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.72f,
        stiffness = 540f,
    )

    // ================= 3. (Not Boring) Camera 逐控件实测弹簧 =================

    /** 顶部紫色风格滚轮 & 右下琥珀曝光滚轮惯性滑行衰减 */
    val WheelFlingDecay: DecayAnimationSpec<Float> = exponentialDecay(
        frictionMultiplier = 2.8f,
    )

    /** 滚轮磁吸棘轮落槽弹簧 */
    val WheelDetentSnapSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.72f,
        stiffness = 700f,
    )

    /** 顶部右侧烈焰橙红闪光拨杆弹簧（167ms 行程 + 133ms 3% 机械止动过冲） */
    val FlashToggleThrowSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.68f,
        stiffness = 950f,
    )

    /** 底部左侧焦段滑槽滑帽滑移弹簧（150–167ms） */
    val ZoomTrackSlideSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.70f,
        stiffness = 850f,
    )

    /** 焦段切换时取景玻璃光学微弹弹簧（1.0 → 1.035 → 1.0 / 1.0 → 0.97 → 1.0） */
    val OpticalLensBounceSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.62f,
        stiffness = 600f,
    )

    /** 底部居中陶瓷白 `+` 快门按压弹簧（50ms 下沉至 0.92× + 3dp） */
    val ProShutterPressSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 1600f,
    )

    /** 底部居中陶瓷白 `+` 快门厚重回弹弹簧 */
    val ProShutterReboundSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.56f,
        stiffness = 880f,
    )

    /** 3D 珊瑚红手动对焦环外扩缩放弹簧 */
    val FocusRingScaleSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.65f,
        stiffness = 800f,
    )

    /** 3D 珊瑚红手动对焦环 24 齿径向挤出弹簧 */
    val FocusRingToothExtrudeSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.75f,
        stiffness = 900f,
    )

    /** 瞬态 HUD（STYLE / EV 刻度尺）弹出缓动 */
    val HudSnapInEasing: CubicBezierEasing = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f)

    /** 瞬态 HUD 退隐缓动 */
    val HudFadeOutEasing: CubicBezierEasing = CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f)

    // ================= 4. 关键实测时序与机械阈值常量 =================

    const val PICO_CONTROLS_BASE_DELAY_MS = 220L
    const val PICO_CONTROLS_STAGGER_MS = 40L
    const val PICO_SHUTTER_STROBE_DELAY_MS = 33L
    const val PICO_SHUTTER_STROBE_RAMP_MS = 33
    const val PICO_SHUTTER_STROBE_DECAY_MS = 110

    const val POLAROID_MOTOR_FEED_MS = 1750
    const val POLAROID_RELEASE_SNAP_MS = 50L
    const val POLAROID_HAPTIC_TICK_INTERVAL_MS = 140L
    const val POLAROID_EMULSION_DEVELOP_MS = 2200

    const val PRO_SEAT_PURPLE_WHEEL_DELAY_MS = 60L
    const val PRO_SEAT_FLASH_TOGGLE_DELAY_MS = 95L
    const val PRO_SEAT_GRAPHITE_BUTTONS_DELAY_MS = 110L
    const val PRO_SEAT_GRAPHITE_SECOND_STAGGER_MS = 25L
    const val PRO_SEAT_BOTTOM_SIDE_DELAY_MS = 130L
    const val PRO_SEAT_BOTTOM_HUD_DELAY_MS = 160L

    const val PRO_SHUTTER_CURTAIN_CLOSE_MS = 25
    const val PRO_SHUTTER_CURTAIN_HOLD_MS = 35L
    const val PRO_SHUTTER_CURTAIN_OPEN_MS = 50

    const val HUD_GRID_DIM_MS = 67
    const val HUD_HOLD_AFTER_STOP_MS = 200L
    const val HUD_FADE_OUT_MS = 180

    const val FOCUS_RING_SCALE_PHASE_MS = 67L
    const val FOCUS_RING_TOOTH_PHASE_MS = 33L

    /** 朱红壳体上下对开区间 [0.0, 0.72] */
    const val CLAMSHELL_SPLIT_START = 0.0f
    const val CLAMSHELL_SPLIT_END = 0.72f

    /** 快门位姿移动与缩放区间 [0.05, 0.85] */
    const val SHUTTER_MORPH_START = 0.05f
    const val SHUTTER_MORPH_END = 0.85f

    /** 快门 180° 3D 翻转区间 [0.15, 0.75]，过 0.45 翻出背面并触发卡扣反馈 */
    const val SHUTTER_FLIP_START = 0.15f
    const val SHUTTER_FLIP_END = 0.75f
    const val SHUTTER_LATCH_THRESHOLD = 0.45f

    /** 闪光拨杆点亮阈值与机械触觉中点 */
    const val FLASH_FLAME_IGNITE_THRESHOLD = 0.12f
    const val FLASH_DETENT_CROSS_THRESHOLD = 0.50f

    /** 滚轮单档棘轮角距（弧度） */
    const val PURPLE_WHEEL_DETENT_RAD = (PI / 5.0).toFloat() // 10 齿每半周 5 档
    const val AMBER_WHEEL_DETENT_RAD = (PI / 6.0).toFloat()  // 12 齿每半周 6 档

    // ================= 5. 纯函数物理计算工具（渲染期安全 & 可单测） =================

    /**
     * 将全局进度 [progress] 线性归一化映射至子区间 [start, end]，并钳位在 [0f, 1f]。
     */
    fun segmentProgress(progress: Float, start: Float, end: Float): Float {
        if (end <= start) return if (progress >= end) 1f else 0f
        return ((progress - start) / (end - start)).coerceIn(0f, 1f)
    }

    /**
     * 线性插值。
     */
    fun lerp(start: Float, end: Float, fraction: Float): Float {
        return start + (end - start) * fraction
    }

    /**
     * 计算朱红壳体上下对开剥离进度（p ∈ [0, 0.72] → [0, 1]）。
     */
    fun clamshellSplitProgress(morphP: Float): Float {
        return segmentProgress(morphP, CLAMSHELL_SPLIT_START, CLAMSHELL_SPLIT_END)
    }

    /**
     * 计算共享快门位移与直径放大进度（p ∈ [0.05, 0.85] → [0, 1]）。
     */
    fun shutterMorphProgress(morphP: Float): Float {
        return segmentProgress(morphP, SHUTTER_MORPH_START, SHUTTER_MORPH_END)
    }

    /**
     * 计算快门绕 X 轴 3D 翻转角度（p ∈ [0.15, 0.75] → 0°..180°）。
     */
    fun shutterFlipAngleDeg(morphP: Float): Float {
        return segmentProgress(morphP, SHUTTER_FLIP_START, SHUTTER_FLIP_END) * 180f
    }

    /**
     * 判断快门 180° 翻转是否已越过 90° 中点（p >= 0.45f），此时无缝翻出陶瓷白 `+` 背面。
     */
    fun isProShutterBackVisible(morphP: Float): Boolean {
        return morphP >= SHUTTER_LATCH_THRESHOLD
    }

    /**
     * 判断两次采样之间是否跨越了机械卡扣阈值（如 0.45f 或 0.50f），支持正反向双向触发。
     */
    fun didCrossThreshold(previous: Float, current: Float, threshold: Float): Boolean {
        return (previous < threshold && current >= threshold) ||
            (previous >= threshold && current < threshold)
    }

    /**
     * 将任意滚轮角度（弧度）磁吸吸附至最近的棘轮档位角度。
     */
    fun snapWheelAngleToDetent(angleRad: Float, detentStepRad: Float): Float {
        val safeStep = abs(detentStepRad).coerceAtLeast(1e-4f)
        val index = (angleRad / safeStep).roundToInt()
        return index * safeStep
    }

    /**
     * 将滚轮角度（弧度）转换为离散棘轮档位索引。
     */
    fun wheelAngleToDetentIndex(angleRad: Float, detentStepRad: Float): Int {
        val safeStep = abs(detentStepRad).coerceAtLeast(1e-4f)
        return (angleRad / safeStep).roundToInt()
    }

    /**
     * 焦段滑槽滑帽速度驱动的挤压形变：
     * scaleX = 1 - 0.04 * v，scaleY = 1 + 0.04 * v（v 归一化并安全钳位至 [0, 1.5]）。
     */
    fun computeZoomSquashScale(velocityNormalized: Float): Pair<Float, Float> {
        val v = abs(velocityNormalized).coerceIn(0f, 1.5f)
        val sx = (1f - 0.04f * v).coerceIn(0.92f, 1.0f)
        val sy = (1f + 0.04f * v).coerceIn(1.0f, 1.08f)
        return sx to sy
    }

    /**
     * 3D 珊瑚红手动对焦环角度（弧度）映射到归一化对焦距离 [0f, 1f]（对应 1.4m — ∞）。
     * 满行程为 240°（4π/3 弧度）。
     */
    fun focusAngleToDistanceNormalized(angleRad: Float): Float {
        val fullSpanRad = (4.0 * PI / 3.0).toFloat()
        return (angleRad / fullSpanRad).coerceIn(0f, 1f)
    }

    /**
     * 将归一化对焦距离 [0f, 1f] 映射为光学对焦环顶部标尺刻度文案（`1.4m` — `∞`）。
     */
    fun formatFocusDistanceLabel(normalized: Float): String {
        val t = normalized.coerceIn(0f, 1f)
        return when {
            t >= 0.94f -> "∞"
            t < 0.25f -> {
                val m = lerp(1.4f, 2.0f, t / 0.25f)
                String.format(java.util.Locale.US, "%.1fm", m)
            }
            t < 0.60f -> {
                val m = lerp(2.0f, 4.5f, (t - 0.25f) / 0.35f)
                String.format(java.util.Locale.US, "%.1fm", m)
            }
            else -> {
                val m = lerp(4.5f, 12.0f, (t - 0.60f) / 0.34f)
                String.format(java.util.Locale.US, "%.1fm", m)
            }
        }
    }

    /**
     * 拍立得 0–1750ms 出纸期 3D 梯形透视卷曲角：16° → 6°（随出纸渐趋平缓）。
     */
    fun polaroidFeedRotationX(feedProgress: Float): Float {
        return lerp(16f, 6f, feedProgress.coerceIn(0f, 1f))
    }
}

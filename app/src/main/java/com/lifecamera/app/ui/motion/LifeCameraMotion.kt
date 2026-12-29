package com.lifecamera.app.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.round

/**
 * 全应用统一物理动效常量（严禁使用 fadeIn / fadeOut / Crossfade）。
 * 所有曲线参数均来自 60fps 实测逐帧拆解（Pico Cam、Ben Journal、Retro、Apple Fitness、Any Distance）。
 */
object LifeCameraMotion {
    // 交互 A：快门与拍立得吐片（对标 Pico Cam）
    val ShutterReleaseSpring = spring<Float>(dampingRatio = 0.58f, stiffness = 700f)
    val SlotOpenSpring       = spring<Float>(dampingRatio = 0.78f, stiffness = 500f)
    val PrintDetachSpring    = spring<Float>(dampingRatio = 0.62f, stiffness = 360f)
    val PrintFeedEasing      = CubicBezierEasing(0.18f, 0.05f, 0.25f, 1.0f)
    const val ShutterBlackoutMs = 60
    const val PrintFeedMs       = 1750

    // 快门按压与黑幕脉冲细粒度时序（0–135ms 按压回弹 / 0–100ms 机械黑幕帘）
    const val ShutterPressDownMs       = 50
    const val ShutterCurtainCloseMs    = 25
    const val ShutterCurtainHoldMs     = 35
    const val ShutterCurtainOpenMs     = 40
    const val SlotOpenDurationMs       = 200L

    // 交互 B：首页叠卡与 3D 翻页（对标 Ben Journal + Retro）
    const val CardStaggerMs  = 100L
    val CardScaleSpring      = spring<Float>(dampingRatio = 0.64f, stiffness = 320f)
    val CardOffsetSpring     = spring<Float>(dampingRatio = 0.68f, stiffness = 300f)
    val CardTiltSpring       = spring<Float>(dampingRatio = 0.60f, stiffness = 280f)
    val PageCurlCommitSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 260f)
    val PageCurlCancelSpring = spring<Float>(dampingRatio = 0.76f, stiffness = 380f)
    const val CardDeblurDurationMs     = 320
    const val PageCurlCommitThreshold  = 0.35f
    const val PageCurlCommitVelocityDp = 900f

    // 交互 C：3D 金属勋章翻转与甩转（对标 Apple Fitness + Any Distance）
    val BadgeRevealSpinSpring = spring<Float>(dampingRatio = 0.68f, stiffness = 135f)
    val BadgeHeroScaleSpring  = spring<Float>(dampingRatio = 0.78f, stiffness = 240f)
    val BadgeFlingSnapSpring  = spring<Float>(dampingRatio = 0.64f, stiffness = 180f)
    const val BadgeFlingThresholdDp    = 400f
    const val BadgeFlingFriction       = 1.8f

    /**
     * 计算 3D 徽章在任意 180°/360° 归正面附近 [-8°, +8°] 过冲区的高斯扫光脉冲强度：
     * 峰值位于过冲 +4° 处（如 4°、184°、364°、544° 等），窗口外返回 0f。
     */
    fun computeBadgeSweepBoost(rotYDeg: Float): Float {
        val mod180 = ((rotYDeg % 180f) + 180f) % 180f
        val delta = if (mod180 > 90f) mod180 - 180f else mod180
        if (delta !in -8f..8f) return 0f
        val normalized = (delta - 4.0) / 5.5
        return exp(-normalized.pow(2.0)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * 将任意 Y 轴旋转角度磁吸归正至最近的 180° 正面或背面。
     */
    fun snapBadgeAngleToNearestFace(angleDeg: Float): Float {
        return round(angleDeg / 180f) * 180f
    }

    /**
     * 判断当前 Y 轴旋转角是否处于徽章背面可见区间（90°..270°）。
     */
    fun isBadgeBackFaceVisible(angleDeg: Float): Boolean {
        val mod = ((angleDeg % 360f) + 360f) % 360f
        return mod > 90f && mod < 270f
    }

    /**
     * 判断 3D 圆柱卷页释放后是否提交翻页：进度 > 0.35 或甩动速度 > 900 dp/s。
     */
    fun shouldCommitPageCurl(progress: Float, velocityDpPerSec: Float): Boolean {
        return progress > PageCurlCommitThreshold || velocityDpPerSec > PageCurlCommitVelocityDp
    }

    /**
     * 计算 3D 圆柱卷曲半径：
     * - 水平拖拽基准 0.11f * width
     * - 对角拖角时动态收紧（0.13f → 0.08f）
     */
    fun computeDynamicCurlRadius(width: Float, originY: Float, progress: Float): Float {
        val safeW = width.coerceAtLeast(1f)
        val cornerFactor = (abs(originY.coerceIn(0f, 1f) - 0.5f) * 2f).coerceIn(0f, 1f)
        val diagonalRatio = 0.13f - 0.05f * progress.coerceIn(0f, 1f)
        val baseRatio = 0.11f * (1f - cornerFactor) + diagonalRatio * cornerFactor
        return safeW * baseRatio.coerceIn(0.08f, 0.13f)
    }
}

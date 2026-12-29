package com.lifecamera.app.ui.motion

import kotlin.math.exp
import kotlin.math.hypot

/**
 * 陀螺仪/重力倾角低通滤波、微小死区防抖与省电生命周期纯 Kotlin 契约（零 Android 框架依赖，支持 JVM 单元测试）：
 * - **帧率无关指数低通平滑**：平滑系数 `alpha = 1 - exp(-dtMs / tauMs)`，确保 60Hz / 90Hz / 120Hz 屏幕下
 *   PBR 高光随倾角移动的物理阻尼与收敛曲线完全一致；
 * - **微小噪声死区防抖**：`DEADZONE = 0.004f`，手机平放静止时自动屏蔽 MEMS 传感器微颤，避免无效重绘与高光闪烁；
 * - **物理上限钳位与异常值安全归零**：严格钳位至 `[-1f, 1f]`，`NaN` / `Infinity` 自动安全归零；
 * - **生命周期省电复位**：宿主进入 `ON_PAUSE` / `ON_STOP` 立即反注册传感器并将倾角状态安全归零。
 */
object GyroTiltFilterContract {

    /** 静止微抖死区阈值（归一化倾角欧氏距离），小于该阈值直接保持当前态，杜绝平放高光微颤。 */
    const val DEADZONE: Float = 0.004f

    /** 指数低通滤波时间常数（毫秒），约对应 60Hz 下 alpha ≈ 0.16、120Hz 下 alpha ≈ 0.084。 */
    const val DEFAULT_TAU_MS: Float = 95f

    /** 物理倾角归一化下限。 */
    const val MIN_TILT: Float = -1f

    /** 物理倾角归一化上限。 */
    const val MAX_TILT: Float = 1f

    /** 单帧最大时间间隔钳位（毫秒），防止应用从后台恢复首帧 dt 跳变导致突兀瞬移。 */
    const val MAX_DT_MS: Float = 120f

    /** 地球标准重力加速度（m/s²）。 */
    const val GRAVITY_EARTH: Float = 9.81f

    /** 自然握持俯仰基准偏置（约 27° 仰角，使正常单手持机时 Y 轴倾角居中归零）。 */
    const val NATURAL_HOLDING_Y_BIAS: Float = 4.5f

    /** 归一化二维倾角采样值（x, y ∈ [-1f, 1f]）。 */
    data class TiltSample(
        val x: Float = 0f,
        val y: Float = 0f,
    )

    /** 清洗并钳位单个倾角分量：`NaN` / `Infinity` 归零，越界值钳位至 `[-1f, 1f]`。 */
    fun sanitizeAndClamp(value: Float): Float {
        if (!value.isFinite()) return 0f
        return value.coerceIn(MIN_TILT, MAX_TILT)
    }

    /** 将传感器原始重力/加速度值（m/s²）安全归一化至 `[-1f, 1f]` 物理倾角区间。 */
    fun normalizeGravitySensor(rawX: Float, rawY: Float): TiltSample {
        val safeRawX = if (rawX.isFinite()) rawX else 0f
        val safeRawY = if (rawY.isFinite()) rawY else NATURAL_HOLDING_Y_BIAS
        val nx = sanitizeAndClamp(-safeRawX / GRAVITY_EARTH)
        val ny = sanitizeAndClamp((safeRawY - NATURAL_HOLDING_Y_BIAS) / GRAVITY_EARTH)
        return TiltSample(x = nx, y = ny)
    }

    /**
     * 计算帧率无关的指数平滑系数：`alpha = 1 - exp(-dtMs / tauMs)`。
     * - `dtMs <= 0` 或非有限数返回 `0f`；
     * - `tauMs <= 0` 返回 `1f`（直通）。
     */
    fun computeAlpha(
        dtMs: Float,
        tauMs: Float = DEFAULT_TAU_MS,
    ): Float {
        if (!dtMs.isFinite() || dtMs <= 0f) return 0f
        if (!tauMs.isFinite() || tauMs <= 0f) return 1f
        val clampedDt = dtMs.coerceIn(0f, MAX_DT_MS)
        val alpha = 1.0 - exp(-(clampedDt / tauMs).toDouble())
        return alpha.toFloat().coerceIn(0f, 1f)
    }

    /**
     * 执行单步帧率无关指数低通滤波与微小死区防抖：
     * - 若目标与当前值欧氏距离小于 [deadzone]，直接返回当前干净值（不触发无效状态刷新）；
     * - 自动清洗 [current] 与 [rawTarget] 中的 `NaN` / `Infinity` 与越界值。
     */
    fun step(
        current: TiltSample,
        rawTarget: TiltSample,
        dtMs: Float,
        tauMs: Float = DEFAULT_TAU_MS,
        deadzone: Float = DEADZONE,
    ): TiltSample {
        val curX = sanitizeAndClamp(current.x)
        val curY = sanitizeAndClamp(current.y)
        val targetX = sanitizeAndClamp(rawTarget.x)
        val targetY = sanitizeAndClamp(rawTarget.y)

        val dx = targetX - curX
        val dy = targetY - curY
        val safeDeadzone = if (deadzone.isFinite() && deadzone >= 0f) deadzone else DEADZONE
        if (hypot(dx.toDouble(), dy.toDouble()).toFloat() < safeDeadzone) {
            return TiltSample(x = curX, y = curY)
        }

        val alpha = computeAlpha(dtMs = dtMs, tauMs = tauMs)
        if (alpha <= 0f) return TiltSample(x = curX, y = curY)

        val nextX = sanitizeAndClamp(curX + dx * alpha)
        val nextY = sanitizeAndClamp(curY + dy * alpha)
        return TiltSample(x = nextX, y = nextY)
    }

    /** 宿主进入 `ON_PAUSE` / `ON_STOP` 时的安全归零态。 */
    fun resetOnLifecyclePause(): TiltSample = TiltSample(x = 0f, y = 0f)
}

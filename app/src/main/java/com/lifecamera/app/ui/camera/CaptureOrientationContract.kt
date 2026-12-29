package com.lifecamera.app.ui.camera

import kotlin.math.abs
import kotlin.math.min

/**
 * 设备物理重力旋转滞回量化纯 Kotlin 契约（支持 JVM 单元测试）：
 * - 即使系统锁定竖屏，用户横持或倒持手机拍摄时，也能基于 `OrientationEventListener` 连续角度
 *   通过 ±15° 滞回死区稳定量化为 `0° / 90° / 180° / 270°`，杜绝斜持边界反复抖动；
 * - 精准映射为 `Surface.ROTATION_*`（`0 -> 0, 90 -> 3, 180 -> 2, 270 -> 1`），
 *   实时同步至 `ImageCapture.targetRotation`，保障成片与 EXIF 方向始终端正不歪倒。
 */
object CaptureOrientationContract {
    /** 与 `android.view.OrientationEventListener.ORIENTATION_UNKNOWN` 等价的未知角度常量。 */
    const val ORIENTATION_UNKNOWN: Int = -1

    /** 45° / 135° / 225° / 315° 切换边界默认 ±15° 滞回死区。 */
    const val DEFAULT_HYSTERESIS_DEGREES: Int = 15

    /** 合法四正交旋转角度集合。 */
    val CARDINAL_ROTATION_DEGREES: List<Int> = listOf(0, 90, 180, 270)

    /** Android `Surface.ROTATION_*` 整数常量镜像（零 Android 平台依赖便于 JVM 单测）。 */
    const val SURFACE_ROTATION_0: Int = 0
    const val SURFACE_ROTATION_90: Int = 1
    const val SURFACE_ROTATION_180: Int = 2
    const val SURFACE_ROTATION_270: Int = 3

    /**
     * 将连续物理重力角度 [rawDegrees] 结合当前稳定方向 [currentRotationDegrees] 与
     * ±[hysteresisDegrees] 滞回死区量化为 `{0, 90, 180, 270}`：
     * - 当 [rawDegrees] 为 `ORIENTATION_UNKNOWN (-1)`、负角度或 `>= 360` 越界值时，
     *   直接保持上一次稳定方向；
     * - 当 [rawDegrees] 相对当前稳定方向的最短圆周角距 `<= 45 + hysteresis` 时，
     *   保持当前稳定方向，防止 45° / 135° / 225° / 315° 边界反复抖动切换；
     * - 超出滞回死区后立即吸附至最近正交方向。
     */
    fun quantizeOrientationWithHysteresis(
        rawDegrees: Int,
        currentRotationDegrees: Int,
        hysteresisDegrees: Int = DEFAULT_HYSTERESIS_DEGREES,
    ): Int {
        val stableCurrent = sanitizeCardinalDegrees(currentRotationDegrees)
        if (rawDegrees == ORIENTATION_UNKNOWN || rawDegrees < 0 || rawDegrees >= 360) {
            return stableCurrent
        }
        val safeHysteresis = hysteresisDegrees.coerceIn(0, 44)
        val distFromCurrent = angularDistanceDegrees(rawDegrees, stableCurrent)
        if (distFromCurrent <= 45 + safeHysteresis) {
            return stableCurrent
        }
        return nearestCardinalDegrees(rawDegrees)
    }

    /**
     * 将设备顺时针物理旋转角度（`0 / 90 / 180 / 270`）精确映射至 `Surface.ROTATION_*`：
     * - `0°`（正竖屏）-> `0`（`Surface.ROTATION_0`）
     * - `90°`（顺时针横屏，顶部朝右）-> `3`（`Surface.ROTATION_270`）
     * - `180°`（倒竖屏）-> `2`（`Surface.ROTATION_180`）
     * - `270°`（逆时针横屏，顶部朝左）-> `1`（`Surface.ROTATION_90`）
     */
    fun degreesToSurfaceRotation(degrees: Int): Int = when (sanitizeCardinalDegrees(degrees)) {
        0 -> SURFACE_ROTATION_0
        90 -> SURFACE_ROTATION_270
        180 -> SURFACE_ROTATION_180
        270 -> SURFACE_ROTATION_90
        else -> SURFACE_ROTATION_0
    }

    /**
     * `Surface.ROTATION_*` 逆向映射至物理旋转角度（非法值安全兜底 `0`）。
     */
    fun surfaceRotationToDegrees(surfaceRotation: Int): Int = when (surfaceRotation) {
        SURFACE_ROTATION_0 -> 0
        SURFACE_ROTATION_90 -> 270
        SURFACE_ROTATION_180 -> 180
        SURFACE_ROTATION_270 -> 90
        else -> 0
    }

    internal fun sanitizeCardinalDegrees(degrees: Int): Int = when (degrees) {
        0, 90, 180, 270 -> degrees
        else -> 0
    }

    internal fun angularDistanceDegrees(a: Int, b: Int): Int {
        val diff = abs(a - b) % 360
        return min(diff, 360 - diff)
    }

    internal fun nearestCardinalDegrees(rawDegrees: Int): Int {
        val normalized = ((rawDegrees % 360) + 360) % 360
        return when {
            normalized >= 315 || normalized < 45 -> 0
            normalized < 135 -> 90
            normalized < 225 -> 180
            else -> 270
        }
    }
}

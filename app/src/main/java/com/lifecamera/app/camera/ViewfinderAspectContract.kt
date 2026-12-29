package com.lifecamera.app.camera

import kotlin.math.roundToInt

/**
 * 中心裁剪整数矩形区域（与 `PreviewView.ScaleType.FILL_CENTER` 几何 100% 同源，支持 JVM 单元测试校验）。
 */
data class ViewfinderCropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
    val aspectRatio: Float get() = width.toFloat() / height.toFloat()
}

/**
 * Pico Cam 与 (Not Boring) Pro Camera 统一取景框与出图宽高比契约：
 * - Pico Cam：严格 `1:1` 正方形（1.0f），100% 还原 `pico_cam.mp4` 原片光学取景器与拍立得正方画幅；
 * - Pro Camera：严格 `3:4` 竖幅（0.75f），100% 还原 `(Not Boring) Camera` 专业取景器；
 * - 首页 3D 画框：读取成片真实宽高比并安全夹紧在 `[0.72f, 1.35f]`，绝不二次裁切照片边缘。
 */
object ViewfinderAspectContract {
    const val PICO_ASPECT_RATIO: Float = 1.0f
    const val PRO_ASPECT_RATIO: Float = 3f / 4f

    const val MIN_FRAME_ASPECT_RATIO: Float = 0.72f
    const val MAX_FRAME_ASPECT_RATIO: Float = 1.35f
    const val DEFAULT_EMPTY_FRAME_ASPECT_RATIO: Float = 0.79f

    /** 根据当前相机形态返回对应的严格目标宽高比（Pro = 3:4，Pico = 1:1）。 */
    fun aspectRatioForMode(inProMode: Boolean): Float =
        if (inProMode) PRO_ASPECT_RATIO else PICO_ASPECT_RATIO

    /**
     * 计算与 `PreviewView.ScaleType.FILL_CENTER` 100% 几何同源的中心裁剪矩形。
     */
    fun computeCenterCropRect(
        srcWidth: Int,
        srcHeight: Int,
        targetAspectRatio: Float,
    ): ViewfinderCropRect {
        val sw = srcWidth.coerceAtLeast(1)
        val sh = srcHeight.coerceAtLeast(1)
        val target = targetAspectRatio.coerceAtLeast(0.01f)
        val srcAspect = sw.toFloat() / sh.toFloat()

        return if (srcAspect > target) {
            val cropW = (sh * target).roundToInt().coerceIn(1, sw)
            val left = ((sw - cropW) / 2).coerceAtLeast(0)
            ViewfinderCropRect(
                left = left,
                top = 0,
                right = left + cropW,
                bottom = sh,
            )
        } else {
            val cropH = (sw / target).roundToInt().coerceIn(1, sh)
            val top = ((sh - cropH) / 2).coerceAtLeast(0)
            ViewfinderCropRect(
                left = 0,
                top = top,
                right = sw,
                bottom = top + cropH,
            )
        }
    }

    /**
     * 将照片真实宽高比安全夹紧至 `[0.72f, 1.35f]` 供首页 3D 博物馆画框自适应展示：
     * - Pico `1:1` 成片映射为 `1.0f` 优雅正方画框；
     * - Pro `3:4` 成片映射为 `0.75f` 经典竖幅画框。
     */
    fun clampFrameAspectRatio(photoWidth: Int, photoHeight: Int): Float {
        if (photoWidth <= 0 || photoHeight <= 0) {
            return DEFAULT_EMPTY_FRAME_ASPECT_RATIO
        }
        val raw = photoWidth.toFloat() / photoHeight.toFloat()
        return raw.coerceIn(MIN_FRAME_ASPECT_RATIO, MAX_FRAME_ASPECT_RATIO)
    }
}

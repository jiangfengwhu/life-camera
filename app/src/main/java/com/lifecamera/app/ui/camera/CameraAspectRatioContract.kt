package com.lifecamera.app.ui.camera

import java.util.Locale
import kotlin.math.roundToInt

/**
 * 相机多画幅比例枚举（Pro 与 Pico 双形态全链路统一数据源）：
 * - 覆盖 `1:1`、`3:4`、`4:3`、`16:9` 四档经典摄影与电影画幅；
 * - 提供标准等宽铭牌标签与自然中文 TalkBack 无障碍朗读文案。
 */
enum class CameraAspectRatio(
    val id: String,
    val label: String,
    val widthRatio: Int,
    val heightRatio: Int,
    val talkBackLabel: String,
) {
    RATIO_1_1(
        id = "1:1",
        label = "1:1",
        widthRatio = 1,
        heightRatio = 1,
        talkBackLabel = "1 比 1 正方形画幅",
    ),
    RATIO_3_4(
        id = "3:4",
        label = "3:4",
        widthRatio = 3,
        heightRatio = 4,
        talkBackLabel = "3 比 4 竖拍画幅",
    ),
    RATIO_4_3(
        id = "4:3",
        label = "4:3",
        widthRatio = 4,
        heightRatio = 3,
        talkBackLabel = "4 比 3 横拍画幅",
    ),
    RATIO_16_9(
        id = "16:9",
        label = "16:9",
        widthRatio = 16,
        heightRatio = 9,
        talkBackLabel = "16 比 9 电影宽画幅",
    );

    /** 精确浮点宽高比（宽 / 高）。 */
    val ratioFloat: Float
        get() = widthRatio.toFloat() / heightRatio.toFloat()
}

/**
 * 相机多画幅比例纯 Kotlin 可单测契约（零 Android 运行时依赖）：
 * - 管理 Pico（默认 `1:1`）与 Pro（默认 `3:4`）画幅循环切换与损坏值安全回退；
 * - 提供任意可用取景容器内的严格等比内接尺寸计算，保证绝不越界或侵入 CNC 操控区；
 * - 提供与 `PreviewView.ScaleType.FILL_CENTER` 100% 几何同源的 WYSIWYG 中心裁剪矩形计算（误差 `< 1px`）。
 */
object CameraAspectRatioContract {

    /** Pico Cam 出厂默认画幅（经典 1:1 正方形）。 */
    val DEFAULT_PICO_RATIO: CameraAspectRatio = CameraAspectRatio.RATIO_1_1

    /** Pro 专业相机出厂默认画幅（经典 3:4 竖拍）。 */
    val DEFAULT_PRO_RATIO: CameraAspectRatio = CameraAspectRatio.RATIO_3_4

    /** 所有合法持久化画幅 ID 集合。 */
    val VALID_RATIO_IDS: Set<String> = CameraAspectRatio.entries.mapTo(LinkedHashSet()) { it.id }

    /**
     * 按 `1:1 -> 3:4 -> 4:3 -> 16:9 -> 1:1` 顺序循环切换至下一画幅。
     */
    fun nextRatio(current: CameraAspectRatio): CameraAspectRatio {
        val entries = CameraAspectRatio.entries
        return entries[(current.ordinal + 1) % entries.size]
    }

    /**
     * 从持久化字符串安全解析画幅枚举：
     * - 自动忽略首尾空白、大小写与冒号周边空白；
     * - 拒绝空值、控制字符、损坏值或未知标识并安全回退至 [default]，永不抛异常。
     */
    fun fromIdOrDefault(
        raw: String?,
        default: CameraAspectRatio,
    ): CameraAspectRatio {
        if (raw == null) return default
        if (raw.any { ch -> ch.code < 0x20 || ch.code == 0x7F }) return default
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return default

        val compact = trimmed.replace(" ", "").uppercase(Locale.US)
        for (candidate in CameraAspectRatio.entries) {
            if (candidate.id.equals(compact, ignoreCase = true) ||
                candidate.name.equals(compact, ignoreCase = true)
            ) {
                return candidate
            }
        }
        return default
    }

    /**
     * 计算指定画幅 [ratio] 在可用取景容器 `containerWidthDp × containerHeightDp` 内的最大严格等比内接尺寸：
     * - 严格保证 `0 <= widthDp <= containerWidthDp` 且 `0 <= heightDp <= containerHeightDp`；
     * - 绝不压进 Pico CNC 凹槽或 Pro 顶/底部控制区；
     * - 对 `<= 0`、`NaN`、`Infinity` 等异常输入安全返回 `0f to 0f`。
     */
    fun computeViewfinderBounds(
        containerWidthDp: Float,
        containerHeightDp: Float,
        ratio: CameraAspectRatio,
    ): Pair<Float, Float> {
        if (!containerWidthDp.isFinite() ||
            !containerHeightDp.isFinite() ||
            containerWidthDp <= 0f ||
            containerHeightDp <= 0f
        ) {
            return 0f to 0f
        }
        val target = ratio.ratioFloat
        val containerAspect = containerWidthDp / containerHeightDp
        val (fittedW, fittedH) = if (containerAspect > target) {
            val h = containerHeightDp
            val w = (h * target).coerceAtMost(containerWidthDp)
            w to h
        } else {
            val w = containerWidthDp
            val h = (w / target).coerceAtMost(containerHeightDp)
            w to h
        }
        return fittedW.coerceIn(0f, containerWidthDp) to fittedH.coerceIn(0f, containerHeightDp)
    }

    /**
     * 计算与实时 `PreviewView.ScaleType.FILL_CENTER` 100% 几何一致的所见即所得（WYSIWYG）中心裁剪矩形：
     * - 返回 `IntArray`：`[left, top, width, height]`；
     * - 保证裁剪矩形严格落在 `[0, sourceWidth] × [0, sourceHeight]` 内且宽高比误差 `< 1px`。
     */
    fun computeWysiwygCropRect(
        sourceWidth: Int,
        sourceHeight: Int,
        targetRatio: CameraAspectRatio,
    ): IntArray {
        val sw = sourceWidth.coerceAtLeast(1)
        val sh = sourceHeight.coerceAtLeast(1)
        val target = targetRatio.ratioFloat
        val srcAspect = sw.toFloat() / sh.toFloat()

        return if (srcAspect > target) {
            val cropW = (sh * target).roundToInt().coerceIn(1, sw)
            val left = ((sw - cropW) / 2).coerceAtLeast(0)
            intArrayOf(left, 0, cropW, sh)
        } else {
            val cropH = (sw / target).roundToInt().coerceIn(1, sh)
            val top = ((sh - cropH) / 2).coerceAtLeast(0)
            intArrayOf(0, top, sw, cropH)
        }
    }
}

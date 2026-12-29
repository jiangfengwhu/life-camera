package com.lifecamera.app.ui.camera

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * CameraX 底层曝光补偿硬件能力描述（纯 Kotlin，支持 JVM 单元测试）：
 * - [lowerIndex] / [upperIndex] 对应 `ExposureState.exposureCompensationRange`；
 * - [stepEv] 对应 `ExposureState.exposureCompensationStep`（常见为 `1/3 EV` ≈ `0.333f` 或 `1/6 EV` ≈ `0.167f`）。
 */
data class ExposureHardwareRange(
    val lowerIndex: Int,
    val upperIndex: Int,
    val stepEv: Float,
) {
    /** 硬件是否具备合法的曝光补偿调节区间。 */
    val isSupported: Boolean
        get() = upperIndex > lowerIndex && stepEv.isFinite() && stepEv > 0f

    /** 硬件合法整型索引闭区间（不支持时回退 `0..0`）。 */
    val indexRange: IntRange
        get() = if (isSupported) lowerIndex..upperIndex else 0..0

    /** 硬件最小 EV 值（不支持时安全返回 `0f`）。 */
    val minEv: Float
        get() = if (isSupported) ExposureCompensationContract.hardwareIndexToEv(lowerIndex, this) else 0f

    /** 硬件最大 EV 值（不支持时安全返回 `0f`）。 */
    val maxEv: Float
        get() = if (isSupported) ExposureCompensationContract.hardwareIndexToEv(upperIndex, this) else 0f
}

/**
 * Pro 相机光学取景器蚀刻构图参考线模式（默认收起，单键循环切换，零设置面板）：
 * - [OFF]：关闭（纯净光学视野）
 * - [RULE_OF_THIRDS]：经典三分法九宫格 `0.5.dp` 蚀刻细线
 * - [CENTER_CROSSHAIR]：中心精密光学十字准星
 */
enum class ViewfinderGridMode {
    OFF,
    RULE_OF_THIRDS,
    CENTER_CROSSHAIR,
    ;

    /** 循环切换下一构图辅助线状态：`OFF -> RULE_OF_THIRDS -> CENTER_CROSSHAIR -> OFF`。 */
    fun next(): ViewfinderGridMode = when (this) {
        OFF -> RULE_OF_THIRDS
        RULE_OF_THIRDS -> CENTER_CROSSHAIR
        CENTER_CROSSHAIR -> OFF
    }
}

/**
 * Halide Mark II / `(Not Boring) Camera` / Leica Q3 级曝光补偿精密映射与构图线契约（纯 Kotlin 可单测）：
 * - 双向精确映射连续物理 EV 值与 CameraX 整型硬件步进索引（支持 `1/3 EV`、`1/6 EV` 等任意正步长）；
 * - 提供 `0.0 EV` 中心机械磁吸零点区间（`|rawEv| <= 0.08f`），便于盲操精准回零；
 * - 输出等宽数字（`tnum`）友好专业读数（`0.0 EV`、`+0.7 EV`、`-1.3 EV`），彻底杜绝 `-0.0 EV` 符号抖动；
 * - 对 `NaN` / `Infinity` / 越界 / 不支持曝光补偿硬件提供全链路零崩溃兜底。
 */
object ExposureCompensationContract {
    const val DEFAULT_MIN_EV: Float = -2.0f
    const val DEFAULT_MAX_EV: Float = 2.0f

    /** `0.0 EV` 中心机械磁吸归零阈值（覆盖连续拖拽微偏，不影响 `1/6 EV ≈ 0.167f` 最小步进）。 */
    const val ZERO_SNAP_THRESHOLD_EV: Float = 0.08f

    /** 默认兜底硬件区间（`1/3 EV` 步进，`-6..+6` 对应 `-2.0 EV..+2.0 EV`）。 */
    val DEFAULT_HARDWARE_RANGE: ExposureHardwareRange = ExposureHardwareRange(
        lowerIndex = -6,
        upperIndex = 6,
        stepEv = 1f / 3f,
    )

    /** EV 读数微胶囊停止调节后驻留时长（与第 16 轮焦段胶囊统一为 900ms）。 */
    const val EV_CAPSULE_HOLD_AFTER_STOP_MS: Long = 900L

    /** 光学蚀刻构图线线宽（dp）。 */
    const val GRID_HAIRLINE_STROKE_DP: Float = 0.5f

    /**
     * 将目标 EV 精准量化至硬件合法整型索引并安全钳位：
     * - 硬件不支持（`lowerIndex >= upperIndex` 或 `stepEv <= 0f` 或非有限数）时安全返回 `0`；
     * - `targetEv` 为 `NaN` / `Infinity` 时安全回退至零点索引（并钳位于硬件合法区间内）。
     */
    fun evToHardwareIndex(
        targetEv: Float,
        range: ExposureHardwareRange,
    ): Int {
        if (!range.isSupported) return 0
        if (!targetEv.isFinite()) {
            return 0.coerceIn(range.lowerIndex, range.upperIndex)
        }
        val rawIndex = (targetEv / range.stepEv).roundToInt()
        return rawIndex.coerceIn(range.lowerIndex, range.upperIndex)
    }

    /**
     * 将硬件整型曝光索引反向还原为真实 EV 数值：
     * - 硬件不支持时安全返回 `0f`；
     * - 索引超出硬件上下界时先钳位再换算，并消除 `-0.0f` 负零残留。
     */
    fun hardwareIndexToEv(
        index: Int,
        range: ExposureHardwareRange,
    ): Float {
        if (!range.isSupported) return 0f
        val clamped = index.coerceIn(range.lowerIndex, range.upperIndex)
        val ev = clamped * range.stepEv
        return if (!ev.isFinite() || abs(ev) < 1e-4f) 0f else ev
    }

    /**
     * `0.0 EV` 中心机械磁吸零点：
     * - 当 `|rawEv| <= ZERO_SNAP_THRESHOLD_EV`（或非有限数）时磁吸归零返回 `0f`；
     * - 其余区间保留原始连续 EV 值。
     */
    fun applyZeroDetent(rawEv: Float): Float {
        if (!rawEv.isFinite()) return 0f
        return if (abs(rawEv) <= ZERO_SNAP_THRESHOLD_EV) 0f else rawEv
    }

    /**
     * 判断本次曝光调节是否恰好回落命中 `0.0 EV` 机械零点（用于触发更清脆的归零微震）。
     */
    fun didHitZeroDetent(prevIndex: Int, currentIndex: Int): Boolean =
        prevIndex != 0 && currentIndex == 0

    /**
     * 格式化为等宽数字（`tnum`）友好的标准专业 EV 读数：
     * - `0.0 EV`（严禁输出 `-0.0 EV`）
     * - `+0.7 EV`
     * - `-1.3 EV`
     */
    fun formatEvLabel(ev: Float): String {
        if (!ev.isFinite()) return "0.0 EV"
        val tenths = (ev * 10f).roundToInt()
        return when {
            tenths == 0 -> "0.0 EV"
            tenths > 0 -> String.format(Locale.US, "+%.1f EV", tenths / 10f)
            else -> String.format(Locale.US, "%.1f EV", tenths / 10f)
        }
    }

    /**
     * 供右侧竖向窄刻度尺使用的紧凑 EV 数值格式（`0.0` / `+0.7` / `-1.3`，杜绝 `-0.0`）。
     */
    fun formatCompactEv(ev: Float): String {
        if (!ev.isFinite()) return "0.0"
        val tenths = (ev * 10f).roundToInt()
        return when {
            tenths == 0 -> "0.0"
            tenths > 0 -> String.format(Locale.US, "+%.1f", tenths / 10f)
            else -> String.format(Locale.US, "%.1f", tenths / 10f)
        }
    }
}

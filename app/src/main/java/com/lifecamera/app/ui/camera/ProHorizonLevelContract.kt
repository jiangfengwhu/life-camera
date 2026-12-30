package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 帧率无关低通滤波后的重力横滚角采样快照（纯 Kotlin 不可变数据）：
 * - [rollOffsetDeg]：相对最近 90° 基准（竖拍 0° / 180° 或横拍 ±90°）的有符号倾斜偏差角，范围 `[-45f, +45f]`；
 *   平放态或非法输入时安全归零为 `0f`；
 * - [isFlat]：设备是否处于平放桌面（朝上或朝下 `|az| > 0.88g`）或传感器向量退化态，为 `true` 时水平仪优雅静默；
 * - [cardinalOrientationDeg]：当前匹配的最近 90° 基准方位（`0`、`90`、`180`、`270`）。
 */
data class FilteredRollSample(
    val rollOffsetDeg: Float = 0f,
    val isFlat: Boolean = true,
    val cardinalOrientationDeg: Int = 0,
)

/**
 * Pro 形态隐形重力水平仪状态机输出快照（纯 Kotlin 不可变数据）：
 * - [rollOffsetDeg]：平滑后的水平偏差角（度，对齐态仍保留真实滤波角用于平滑判断，绘制时按 [isAligned] 磁吸合二为一）；
 * - [isFlat]：设备是否平放静默；
 * - [isVisible]：当前是否应绘制水平准星线（`alpha > 0.001f`）；
 * - [alpha]：隐形按需显现包络透明度 `[0f, 1f]`（超过 `±14°`、平放或 `THERMAL_GUARD` 时严格为 `0f`）；
 * - [isAligned]：是否处于水平对齐锁死态（进入 `±1.2°` 锁死，离开 `±2.0°` 退出，`0.8°` 滞回带宽）；
 * - [alignmentBlend]：暖银分体微线（`0f`）向暖金合体微光（`1f`）的对齐权重；
 * - [shouldTriggerLevelHaptic]：单次边沿触发信号（仅在未对齐进入对齐态且满足 `450ms` 冷却防抖时为 `true`）；
 * - [lastHapticTriggeredAtMs]：最近一次触发水平对齐微触觉的单调时间戳（毫秒）。
 */
data class HorizonLevelState(
    val rollOffsetDeg: Float = 0f,
    val isFlat: Boolean = true,
    val isVisible: Boolean = false,
    val alpha: Float = 0f,
    val isAligned: Boolean = false,
    val alignmentBlend: Float = 0f,
    val shouldTriggerLevelHaptic: Boolean = false,
    val lastHapticTriggeredAtMs: Long = Long.MIN_VALUE,
)

/**
 * 对标 Halide Mark II / Leica LUX / Apple Camera 精密光学取景微工艺的
 * Pro 相机隐形重力水平仪与水平合焦棘轮触觉纯 Kotlin 契约（零 Android 硬件依赖，支持 JVM 单测）：
 *
 * 1. **帧率无关低通滤波与四向横滚角归一化（[computeFilteredRollDegrees]）**：
 *    - 基于重力/加速度向量 `(ax, ay, az)` 自动计算相对最近 90° 基准的偏差角 `rollOffsetDeg ∈ [-45°, +45°]`，
 *      无缝兼容竖拍（0° / 180°）与横拍（+90° / -90°）四向构图；
 *    - 当设备平放桌面朝上或朝下（`|az| / ||a|| > 0.88`）或输入包含 `NaN` / `Infinity` / 零向量时，
 *      优雅进入静默平放态（`isFlat = true`），绝不误触发水平线或触觉；
 *    - 采用帧率无关指数低通系数 `1 - exp(-dtMs / tauMs)` 并在 90° 周期环上按最短角距平滑，
 *      保证 60Hz / 90Hz / 120Hz 屏幕阻尼手感一致。
 * 2. **隐形按需显现与滞回水平锁死状态机（[evaluateHorizonLevelState]）**：
 *    - 倾斜超过 `±14°` 或设备平放时 `alpha = 0f` 完全隐身，绝不打扰自由构图；
 *    - 进入 `±14°` 后平滑浮现为极克制 `0.75.dp` 暖银分体光学微线；
 *    - 进入 `±1.2°` 时合二为一转为暖金微光，离开 `±2.0°` 才退出对齐态（`0.8°` 滞回带宽），
 *      彻底杜绝临界角反复闪烁与连续误震；
 *    - 单次边沿触发 [HorizonLevelState.shouldTriggerLevelHaptic] 并内置 `450ms` 最小冷却防抖；
 *    - `THERMAL_GUARD` 热降级档位自动暂停传感器并强制静默降载，保持零额外功耗。
 */
object ProHorizonLevelContract {

    /** 设备平放静默阈值：重力 Z 轴分量占比超过 `0.88`（约仰俯角 > 61.6°）即视为平放桌面朝上/朝下。 */
    const val FLAT_Z_RATIO_THRESHOLD: Float = 0.88f

    /** 最小有效重力向量模长，低于此阈值（如自由落体或传感器未就绪零向量）优雅静默。 */
    const val MIN_GRAVITY_MAGNITUDE: Float = 1e-3f

    /** 隐形按需显现阈值（度）：超过 `±14°` 时 `alpha = 0f` 完全隐身。 */
    const val VISIBILITY_THRESHOLD_DEG: Float = 14.0f

    /** 显现渐变过渡带宽（度）：`14° -> 10°` 之间采用 Hermite 曲线平滑浮现至 `alpha = 1f`。 */
    const val VISIBILITY_FADE_BAND_DEG: Float = 4.0f

    /** 进入水平对齐锁死态阈值（度）。 */
    const val ALIGN_ENTER_DEG: Float = 1.2f

    /** 退出水平对齐锁死态阈值（度），与 [ALIGN_ENTER_DEG] 形成 `0.8°` 滞回防抖带宽。 */
    const val ALIGN_EXIT_DEG: Float = 2.0f

    /** 水平对齐单次边沿微触觉最小冷却间隔（毫秒）。 */
    const val HAPTIC_COOLDOWN_MS: Long = 450L

    /** 相对最近 90° 基准的最大绝对偏差角（度）。 */
    const val MAX_ROLL_OFFSET_DEG: Float = 45.0f

    /** 帧率无关指数低通滤波默认时间常数（毫秒）。 */
    const val DEFAULT_FILTER_TAU_MS: Float = 85.0f

    /** 单步时间间隔上限钳位（毫秒），防止后台恢复首帧 dt 跳变造成突兀甩动。 */
    const val MAX_DT_MS: Float = 120.0f

    /** Pro 光学水平准星超细线宽（dp）。 */
    const val STROKE_WIDTH_DP: Float = 0.75f

    /** 水平仪处于完全隐藏态的不可变零分配快照。 */
    val HIDDEN_STATE: HorizonLevelState = HorizonLevelState()

    /**
     * 判断当前是否应启用 Pro 水平仪低功耗重力传感器监听：
     * - 仅当 Pro 形态相机活跃、处于前台且非 `THERMAL_GUARD` 热降级档位时返回 `true`；
     * - Pico 形态、后台或 `THERMAL_GUARD` 均返回 `false`，保持零功耗。
     */
    fun shouldEnableHorizonSensor(
        isProModeActive: Boolean,
        isForeground: Boolean,
        renderTier: CraftRenderTier,
    ): Boolean = isProModeActive && isForeground && renderTier != CraftRenderTier.THERMAL_GUARD

    /**
     * 计算帧率无关指数低通滤波系数 `1 - exp(-clampedDt / tauMs)`。
     * - `dtMs <= 0` 或非有限值返回 `0f`；
     * - `tauMs <= 0` 或非有限值返回 `1f`（直通）。
     */
    fun computeFilterAlpha(
        dtMs: Float,
        tauMs: Float = DEFAULT_FILTER_TAU_MS,
    ): Float {
        if (!dtMs.isFinite() || dtMs <= 0f) return 0f
        if (!tauMs.isFinite() || tauMs <= 0f) return 1f
        val clampedDt = dtMs.coerceIn(0f, MAX_DT_MS)
        val alpha = 1.0 - exp(-(clampedDt / tauMs).toDouble())
        return alpha.toFloat().coerceIn(0f, 1f)
    }

    /**
     * 基于重力/加速度向量 `(ax, ay, az)` 计算帧率无关低通滤波后的相对最近 90° 基准倾斜偏差角：
     * - 支持 m/s²（约 `9.81`）或归一化 `g`（约 `1.0`）输入，内部基于三维模长归一化判定 `|az| / ||a|| > 0.88`；
     * - 严格防御 `NaN` / `Infinity` / 零向量；
     * - 自动兼容竖拍（0° / 180°）与横拍（90° / 270°）四向构图，`rollOffsetDeg` 严格落于 `[-45°, +45°]`；
     * - 当 [previousFilteredDeg] 为 `NaN`（首帧或从平放恢复）时直接锚定当前测量值，消除冷启动拖尾。
     */
    fun computeFilteredRollDegrees(
        ax: Float,
        ay: Float,
        az: Float,
        previousFilteredDeg: Float = Float.NaN,
        dtMs: Float = 16.67f,
        tauMs: Float = DEFAULT_FILTER_TAU_MS,
    ): FilteredRollSample {
        if (!ax.isFinite() || !ay.isFinite() || !az.isFinite()) {
            return FilteredRollSample(rollOffsetDeg = 0f, isFlat = true, cardinalOrientationDeg = 0)
        }
        val magSq = ax.toDouble() * ax.toDouble() +
            ay.toDouble() * ay.toDouble() +
            az.toDouble() * az.toDouble()
        if (!magSq.isFinite() || magSq <= MIN_GRAVITY_MAGNITUDE.toDouble() * MIN_GRAVITY_MAGNITUDE.toDouble()) {
            return FilteredRollSample(rollOffsetDeg = 0f, isFlat = true, cardinalOrientationDeg = 0)
        }
        val magnitude = sqrt(magSq)
        val zRatio = abs(az.toDouble()) / magnitude
        if (!zRatio.isFinite() || zRatio > FLAT_Z_RATIO_THRESHOLD.toDouble()) {
            return FilteredRollSample(rollOffsetDeg = 0f, isFlat = true, cardinalOrientationDeg = 0)
        }

        // 竖拍直立时 Android 重力/加速度向量为 (0, +g, 0) -> atan2(ax, ay) = 0°；
        // 横拍左倾时为 (+g, 0, 0) -> +90°；横拍右倾时为 (-g, 0, 0) -> -90°；倒置竖拍为 (0, -g, 0) -> ±180°。
        val rawAngleDeg = atan2(ax.toDouble(), ay.toDouble()) * (180.0 / PI)
        if (!rawAngleDeg.isFinite()) {
            return FilteredRollSample(rollOffsetDeg = 0f, isFlat = true, cardinalOrientationDeg = 0)
        }
        val cardinalStep = (rawAngleDeg / 90.0).roundToInt()
        val nearestCardinalDeg = cardinalStep * 90.0
        val rawOffsetDeg = wrapQuarterTurn((rawAngleDeg - nearestCardinalDeg).toFloat())
        val normalizedCardinal = ((cardinalStep * 90) % 360 + 360) % 360

        val filteredDeg = if (!previousFilteredDeg.isFinite()) {
            rawOffsetDeg
        } else {
            val safePrev = wrapQuarterTurn(previousFilteredDeg)
            val alpha = computeFilterAlpha(dtMs = dtMs, tauMs = tauMs)
            val shortestDelta = wrapQuarterTurn(rawOffsetDeg - safePrev)
            wrapQuarterTurn(safePrev + shortestDelta * alpha)
        }

        return FilteredRollSample(
            rollOffsetDeg = normalizeZero(filteredDeg.coerceIn(-MAX_ROLL_OFFSET_DEG, MAX_ROLL_OFFSET_DEG)),
            isFlat = false,
            cardinalOrientationDeg = normalizedCardinal,
        )
    }

    /**
     * 评估 Pro 隐形重力水平仪的显隐包络、滞回水平锁死状态与单次边沿微触觉信号：
     * - 当 `!enabled`、`renderTier == CraftRenderTier.THERMAL_GUARD`、设备平放或 `|rollOffsetDeg| > 14°` 时，
     *   强制隐藏（`alpha = 0f`, `isVisible = false`, `isAligned = false`, `shouldTriggerLevelHaptic = false`），
     *   同时保留 [HorizonLevelState.lastHapticTriggeredAtMs] 防止短时抖动绕过 `450ms` 冷却；
     * - 进入 `±14°` 时平滑浮现，进入 `±1.2°` 时合二为一锁死对齐态，离开 `±2.0°` 才退出对齐态；
     * - 仅在从未对齐进入对齐态的上升沿且距上次触发已满 `450ms` 时输出 `shouldTriggerLevelHaptic = true`。
     */
    fun evaluateHorizonLevelState(
        sample: FilteredRollSample,
        previousState: HorizonLevelState = HIDDEN_STATE,
        nowMs: Long = 0L,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        enabled: Boolean = true,
    ): HorizonLevelState {
        val preservedLastHapticMs = previousState.lastHapticTriggeredAtMs
        if (!enabled ||
            renderTier == CraftRenderTier.THERMAL_GUARD ||
            sample.isFlat ||
            !sample.rollOffsetDeg.isFinite()
        ) {
            return HorizonLevelState(
                rollOffsetDeg = 0f,
                isFlat = sample.isFlat,
                isVisible = false,
                alpha = 0f,
                isAligned = false,
                alignmentBlend = 0f,
                shouldTriggerLevelHaptic = false,
                lastHapticTriggeredAtMs = preservedLastHapticMs,
            )
        }

        val clampedRoll = normalizeZero(sample.rollOffsetDeg.coerceIn(-MAX_ROLL_OFFSET_DEG, MAX_ROLL_OFFSET_DEG))
        val absRoll = abs(clampedRoll)

        if (absRoll > VISIBILITY_THRESHOLD_DEG) {
            return HorizonLevelState(
                rollOffsetDeg = clampedRoll,
                isFlat = false,
                isVisible = false,
                alpha = 0f,
                isAligned = false,
                alignmentBlend = 0f,
                shouldTriggerLevelHaptic = false,
                lastHapticTriggeredAtMs = preservedLastHapticMs,
            )
        }

        // 在 ±14° -> ±10° 区间内采用 Hermite Smoothstep 平滑浮现，±10° 内稳定为 1f
        val linearReveal = ((VISIBILITY_THRESHOLD_DEG - absRoll) / VISIBILITY_FADE_BAND_DEG).coerceIn(0f, 1f)
        val alpha = (linearReveal * linearReveal * (3f - 2f * linearReveal)).coerceIn(0f, 1f)
        val isVisible = alpha > 0.001f

        // 0.8° 滞回带宽：进入 ±1.2° 锁死水平对齐态，离开 ±2.0° 才退出，彻底杜绝临界角闪烁与连续震动
        val isAligned = if (previousState.isAligned) {
            absRoll <= ALIGN_EXIT_DEG
        } else {
            absRoll <= ALIGN_ENTER_DEG
        }

        val enteredAligned = isAligned && !previousState.isAligned
        val cooldownReady = preservedLastHapticMs == Long.MIN_VALUE ||
            nowMs < preservedLastHapticMs ||
            (nowMs - preservedLastHapticMs) >= HAPTIC_COOLDOWN_MS
        val triggerHaptic = enteredAligned && cooldownReady
        val nextLastHapticMs = if (triggerHaptic) nowMs else preservedLastHapticMs

        return HorizonLevelState(
            rollOffsetDeg = clampedRoll,
            isFlat = false,
            isVisible = isVisible,
            alpha = alpha,
            isAligned = isAligned,
            alignmentBlend = if (isAligned) 1f else 0f,
            shouldTriggerLevelHaptic = triggerHaptic,
            lastHapticTriggeredAtMs = nextLastHapticMs,
        )
    }

    /** 将任意角度折叠至 `[-45°, +45°]` 四分之一周最短等价角，保证跨 45° 切换象限时平滑无跳变。 */
    private fun wrapQuarterTurn(deg: Float): Float {
        if (!deg.isFinite()) return 0f
        var wrapped = deg % 90f
        if (wrapped > 45f) wrapped -= 90f
        if (wrapped < -45f) wrapped += 90f
        return wrapped
    }

    private fun normalizeZero(value: Float): Float =
        if (!value.isFinite() || abs(value) < 1e-4f) 0f else value
}

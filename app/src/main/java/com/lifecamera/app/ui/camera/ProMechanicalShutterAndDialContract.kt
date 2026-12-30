package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow

/**
 * 滚花拨盘速度自适应棘轮阻力与视觉微位移规格（纯 Kotlin 不可变数据，零每帧堆分配）：
 * - [debounceIntervalMs]：速度自适应棘轮触发防抖间隔（ms，低速细腻单响 `>= 45ms`，高速自然合并防高频蜂鸣）；
 * - [acousticGain]：机械棘轮声学增益权重（非静音模式钳位 `0.25f..1.0f`，静音模式严格 `0f`）；
 * - [hapticIntensity]：机械棘轮触觉增益权重（钳位 `0.25f..1.0f`，静音模式仍温柔保留实体触感）；
 * - [highlightMicroShiftDp]：拨盘高光微偏移（dp，`THERMAL_GUARD` 自动静态化为 `0f`）；
 * - [highlightMicroShiftNormalized]：归一化高光微偏移（`[-1f, 1f]`，可直接注入滚轮着色器 `uTilt`）；
 * - [knurlShadowBreath]：滚花齿影呼吸强度（`[0f, 1f]`，`THERMAL_GUARD` 自动静态化为 `0f`）；
 * - [normalizedVelocity]：归一化瞬时角速度（`[0f, 1f]`）；
 * - [detentResistance]：距离最近挡位中心的棘轮相位阻力系数（`[0f, 1f]`）；
 * - [isThermalStatic]：是否处于 `THERMAL_GUARD` 热降级静态化态。
 */
data class DialDetentFeedbackSpec(
    val debounceIntervalMs: Long,
    val acousticGain: Float,
    val hapticIntensity: Float,
    val highlightMicroShiftDp: Float,
    val highlightMicroShiftNormalized: Float,
    val knurlShadowBreath: Float,
    val normalizedVelocity: Float,
    val detentResistance: Float,
    val isThermalStatic: Boolean,
)

/**
 * Pro 釉面陶瓷快门两段式按压机械阶段：
 * - [IDLE]：未按压复位态；
 * - [HALF_PRESS]：半按预压阻尼行程段；
 * - [FULL_PRESS]：全按触发行程段；
 * - [CAPTURING_LOCKED]：捕获忙碌态物理锁止（防二次误触重入）。
 */
enum class CeramicShutterStage {
    IDLE,
    HALF_PRESS,
    FULL_PRESS,
    CAPTURING_LOCKED,
}

/**
 * Pro 釉面陶瓷快门两段式按压深度、微缩与内槽接触 AO 压影规格（纯 Kotlin 不可变数据）：
 * - [stage]：当前机械快门所处阶段；
 * - [sinkDepthDp]：物理下陷深度（严格钳位 `0.0f..2.8f` dp，捕获忙碌态锁止为 `0f`）；
 * - [buttonScale]：釉面陶瓷按钮微缩比（严格钳位 `0.93f..1.0f`，捕获忙碌态锁止为 `1.0f`）；
 * - [topHighlightShiftDp]：釉面顶光高光位移量（dp，按压越深高光越向下微妙收敛，`THERMAL_GUARD` 静态归零）；
 * - [recessContactAoDepth]：内槽接触 AO 压影加深比例（`[0f, 1f]`，按压越深凹槽暗影越紧凑真实）；
 * - [isCaptureLocked]：当前是否因捕获忙碌态触发防二次误触锁止；
 * - [isThermalStatic]：是否处于 `THERMAL_GUARD` 热降级态。
 */
data class CeramicShutterPressSpec(
    val stage: CeramicShutterStage,
    val sinkDepthDp: Float,
    val buttonScale: Float,
    val topHighlightShiftDp: Float,
    val recessContactAoDepth: Float,
    val isCaptureLocked: Boolean,
    val isThermalStatic: Boolean,
)

/**
 * 第 78 轮对标 **(Not Boring) Camera / Leica Q3 / Halide Mark II** 顶级实体机械操作手感的
 * Pro 相机胶片拨盘物理惯性阻尼与釉面陶瓷快门两段式物理触感纯 Kotlin 契约
 * （零 Android / Compose 运行时依赖，支持全量 JVM 单元测试）：
 *
 * 1. **滚花拨盘速度自适应棘轮阻力与视觉微位移（[computeDialDetentFeedbackSpec]）**：
 *    - 依据瞬时角速度（`angularVelocityDegPerSec`）、距离最近挡位中心的相位误差（`detentPhaseError ∈ [-0.5f, 0.5f]`）
 *      与热降级档位（`isThermalGuard`），输出速度自适应棘轮防抖间隔（低速细腻单响 `>= 45ms`，高速自然合并防高频蜂鸣）、
 *      声触觉增益权重（`0.25f..1.0f`，静音模式自动归零音频但保留触觉）、拨盘高光微偏移与滚花齿影呼吸强度；
 *    - `THERMAL_GUARD` 自动静态化视觉微偏移与齿影呼吸，全面防御 `NaN` / `Infinity` 与负值越界。
 * 2. **Pro 釉面陶瓷快门两段式按压深度与回弹曲线（[computeCeramicShutterPressSpec]）**：
 *    - 依据按压状态（`isPressed`）、按压持续时长（`pressDurationMs`）与捕获忙碌态（`isCapturing`），
 *      输出物理下陷深度 `0.0..2.8dp`（捕获忙碌态锁止防二次误触）、釉面陶瓷按钮微缩比 `0.93f..1.0f`、
 *      顶光高光偏移量与内槽接触 AO 压影加深比例。
 */
object ProMechanicalShutterAndDialContract {

    // ---- 滚花拨盘速度自适应棘轮物理常量 ----

    /** 低速细腻单响最小棘轮防抖间隔（毫秒，严格 `>= 45ms`）。 */
    const val MIN_DIAL_DEBOUNCE_MS: Long = 45L

    /** 高速快拨自然合并防高频蜂鸣的最大防抖间隔（毫秒）。 */
    const val MAX_DIAL_DEBOUNCE_MS: Long = 92L

    /** 拨盘角速度归一化参考上限（deg/s，超过后按高速满幅合并防蜂鸣）。 */
    const val DIAL_REFERENCE_MAX_VELOCITY_DEG_PER_SEC: Float = 720f

    /** 拨盘挡位相位误差合法范围半径（`[-0.5f, 0.5f]`）。 */
    const val DIAL_PHASE_ERROR_LIMIT: Float = 0.5f

    /** 声学/触觉增益权重下限（非静音态严格钳位 `0.25f..1.0f`）。 */
    const val MIN_FEEDBACK_GAIN: Float = 0.25f

    /** 声学/触觉增益权重上限（严格钳位 `0.25f..1.0f`）。 */
    const val MAX_FEEDBACK_GAIN: Float = 1.0f

    /** 拨盘高光最大微偏移（dp）。 */
    const val MAX_DIAL_HIGHLIGHT_SHIFT_DP: Float = 1.6f

    // ---- Pro 釉面陶瓷快门两段式物理行程常量 ----

    /** 快门最大物理下陷深度（dp，严格钳位 `0.0f..2.8f`）。 */
    const val MAX_SHUTTER_SINK_DEPTH_DP: Float = 2.8f

    /** 半按预压段结束下陷深度（dp）。 */
    const val HALF_PRESS_SINK_DEPTH_DP: Float = 1.15f

    /** 釉面陶瓷快门按钮最小微缩比（严格钳位 `0.93f..1.0f`）。 */
    const val MIN_SHUTTER_BUTTON_SCALE: Float = 0.93f

    /** 釉面陶瓷快门按钮未按压基准缩放比。 */
    const val MAX_SHUTTER_BUTTON_SCALE: Float = 1.0f

    /** 半按预压段目标时长（ms）。 */
    const val HALF_PRESS_DURATION_MS: Float = 70f

    /** 全按满行程收敛时长（ms）。 */
    const val FULL_PRESS_DURATION_MS: Float = 180f

    /** 釉面顶光高光最大下移量（dp）。 */
    const val MAX_TOP_HIGHLIGHT_SHIFT_DP: Float = 1.45f

    /** 内槽接触 AO 压影最小基础比例（未按压）。 */
    const val MIN_RECESS_AO_DEPTH: Float = 0f

    /** 内槽接触 AO 压影最大加深比例（全按满行程）。 */
    const val MAX_RECESS_AO_DEPTH: Float = 1.0f

    /**
     * 计算滚花拨盘速度自适应棘轮阻力、防抖间隔、声触觉增益与高光/齿影微位移规格：
     * - 防御 `NaN` / `Infinity` / 负角速度（取绝对值对称处理）与越界相位误差（安全钳位至 `-0.5f..0.5f`）；
     * - 低速输出 `45ms` 细腻单响防抖，高速沿平滑单调曲线放宽至最多 `92ms` 自然合并防高频蜂鸣；
     * - `acousticGain` / `hapticIntensity` 严格钳位在 `0.25f..1.0f`；当 `isSilentMode == true` 时，
     *   `acousticGain` 严格归 `0f`，同时保留 `hapticIntensity` 实体机械触感；
     * - `isThermalGuard == true` 时自动静态化拨盘高光微偏移（`0f`）与滚花齿影呼吸强度（`0f`）。
     */
    fun computeDialDetentFeedbackSpec(
        angularVelocityDegPerSec: Float,
        detentPhaseError: Float,
        isThermalGuard: Boolean = false,
        isSilentMode: Boolean = false,
    ): DialDetentFeedbackSpec {
        val safeAbsVelocity = if (angularVelocityDegPerSec.isFinite()) {
            abs(angularVelocityDegPerSec)
        } else {
            0f
        }
        val safePhaseError = if (detentPhaseError.isFinite()) {
            detentPhaseError.coerceIn(-DIAL_PHASE_ERROR_LIMIT, DIAL_PHASE_ERROR_LIMIT)
        } else {
            0f
        }

        val normalizedVel = (safeAbsVelocity / DIAL_REFERENCE_MAX_VELOCITY_DEG_PER_SEC)
            .coerceIn(0f, 1f)

        // 距离挡位中心（0f）越近阻力越低，越靠近挡位峰脊（±0.5f）棘轮微阻力越高（余弦平滑谷峰曲线）
        val absPhase = abs(safePhaseError) / DIAL_PHASE_ERROR_LIMIT // [0f, 1f]
        val detentResistance = (0.5 * (1.0 - cos(absPhase * Math.PI))).toFloat().coerceIn(0f, 1f)

        // 速度自适应防抖间隔：低速细腻单响 45ms，高速自然合并拉宽至 92ms 彻底防止高频蜂鸣
        val velocityMergeCurve = normalizedVel.toDouble().pow(1.15).toFloat().coerceIn(0f, 1f)
        val rawDebounce = MIN_DIAL_DEBOUNCE_MS +
            ((MAX_DIAL_DEBOUNCE_MS - MIN_DIAL_DEBOUNCE_MS) * velocityMergeCurve)
        val debounceIntervalMs = rawDebounce.toLong()
            .coerceIn(MIN_DIAL_DEBOUNCE_MS, MAX_DIAL_DEBOUNCE_MS)

        // 热降级下温和收敛增益，同时保持在 0.25f..1.0f 清晰可感知区间
        val thermalGainFactor = if (isThermalGuard) 0.80f else 1.0f
        val velocityGainCurve = normalizedVel.toDouble().pow(0.72).toFloat().coerceIn(0f, 1f)
        val baseHaptic = (0.38f + 0.50f * velocityGainCurve + 0.12f * detentResistance) * thermalGainFactor
        val hapticIntensity = baseHaptic.coerceIn(MIN_FEEDBACK_GAIN, MAX_FEEDBACK_GAIN)

        val baseAcoustic = (0.34f + 0.54f * velocityGainCurve + 0.10f * detentResistance) * thermalGainFactor
        val acousticGain = if (isSilentMode) {
            0f
        } else {
            baseAcoustic.coerceIn(MIN_FEEDBACK_GAIN, MAX_FEEDBACK_GAIN)
        }

        // 视觉微位移与滚花齿影呼吸：THERMAL_GUARD 自动静态化归零
        val highlightMicroShiftNormalized: Float
        val highlightMicroShiftDp: Float
        val knurlShadowBreath: Float
        if (isThermalGuard) {
            highlightMicroShiftNormalized = 0f
            highlightMicroShiftDp = 0f
            knurlShadowBreath = 0f
        } else {
            val signedDirection = when {
                safePhaseError > 1e-4f -> 1f
                safePhaseError < -1e-4f -> -1f
                angularVelocityDegPerSec.isFinite() && angularVelocityDegPerSec < -1e-4f -> -1f
                angularVelocityDegPerSec.isFinite() && angularVelocityDegPerSec > 1e-4f -> 1f
                else -> 0f
            }
            val shiftMagnitude = (absPhase * 0.55f + normalizedVel * 0.45f).coerceIn(0f, 1f)
            highlightMicroShiftNormalized = (signedDirection * shiftMagnitude).coerceIn(-1f, 1f)
            highlightMicroShiftDp = (highlightMicroShiftNormalized * MAX_DIAL_HIGHLIGHT_SHIFT_DP)
                .coerceIn(-MAX_DIAL_HIGHLIGHT_SHIFT_DP, MAX_DIAL_HIGHLIGHT_SHIFT_DP)
            knurlShadowBreath = (0.18f * detentResistance + 0.82f * normalizedVel)
                .coerceIn(0f, 1f)
        }

        return DialDetentFeedbackSpec(
            debounceIntervalMs = debounceIntervalMs,
            acousticGain = acousticGain,
            hapticIntensity = hapticIntensity,
            highlightMicroShiftDp = normalizeZero(highlightMicroShiftDp),
            highlightMicroShiftNormalized = normalizeZero(highlightMicroShiftNormalized),
            knurlShadowBreath = knurlShadowBreath,
            normalizedVelocity = normalizedVel,
            detentResistance = detentResistance,
            isThermalStatic = isThermalGuard,
        )
    }

    /**
     * 便捷重载：直接传入 [CraftRenderTier] 解析滚花拨盘棘轮阻力与视觉微位移规格。
     */
    fun computeDialDetentFeedbackSpec(
        angularVelocityDegPerSec: Float,
        detentPhaseError: Float,
        renderTier: CraftRenderTier,
        isSilentMode: Boolean = false,
    ): DialDetentFeedbackSpec = computeDialDetentFeedbackSpec(
        angularVelocityDegPerSec = angularVelocityDegPerSec,
        detentPhaseError = detentPhaseError,
        isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD,
        isSilentMode = isSilentMode,
    )

    /**
     * 基于滚轮当前弧度与单档步距弧度，计算距离最近挡位中心的归一化相位误差（`[-0.5f, 0.5f]`）：
     * - 防御 `NaN` / `Infinity` / 非正步距，异常输入安全归 `0f`。
     */
    fun computeDetentPhaseError(
        angleRad: Float,
        detentStepRad: Float,
    ): Float {
        if (!angleRad.isFinite() || !detentStepRad.isFinite() || detentStepRad <= 1e-5f) {
            return 0f
        }
        val cycles = angleRad / detentStepRad
        if (!cycles.isFinite()) return 0f
        val nearest = kotlin.math.round(cycles)
        val err = (cycles - nearest).coerceIn(-DIAL_PHASE_ERROR_LIMIT, DIAL_PHASE_ERROR_LIMIT)
        return normalizeZero(err)
    }

    /**
     * 依据速度自适应防抖规格判定本次滚花棘轮是否允许触发：
     * - 严格确保冷却间隔不低于 `45ms` 且遵守 `feedbackSpec.debounceIntervalMs`；
     * - 首次触发（`lastTriggerMs == Long.MIN_VALUE`）或单调时钟回绕时放行。
     */
    fun shouldAcceptDialDetentTrigger(
        nowMs: Long,
        lastTriggerMs: Long,
        feedbackSpec: DialDetentFeedbackSpec,
    ): Boolean {
        if (lastTriggerMs == Long.MIN_VALUE || nowMs < lastTriggerMs) return true
        val effectiveDebounce = feedbackSpec.debounceIntervalMs.coerceAtLeast(MIN_DIAL_DEBOUNCE_MS)
        return (nowMs - lastTriggerMs) >= effectiveDebounce
    }

    /**
     * 计算 Pro 釉面陶瓷快门两段式按压深度、微缩比、顶光高光位移与内槽接触 AO 压影规格：
     * - 当 `isCapturing == true` 时立即触发物理锁止（[CeramicShutterStage.CAPTURING_LOCKED]），
     *   `sinkDepthDp = 0f`、`buttonScale = 1.0f`、`recessContactAoDepth = 0f`、`isCaptureLocked = true`，防二次误触；
     * - 当 `!isPressed` 时返回干净复位态（`sinkDepthDp = 0f`、`buttonScale = 1.0f`）；
     * - 当 `isPressed && !isCapturing` 时沿两段式物理行程推进：
     *   - 半按预压段（`0..70ms`）：沉稳压入至 `1.15dp` / `0.972f`；
     *   - 全按触发段（`70..180ms`）：穿透阻尼节点至满行程 `2.8dp` / `0.93f`，内槽接触 AO 加深至 `1.0f`；
     * - 全面防御 `NaN` / `Infinity` / 负按压时长，且 `isThermalGuard == true` 时顶光高光偏移自动静态化为 `0f`。
     */
    fun computeCeramicShutterPressSpec(
        isPressed: Boolean,
        pressDurationMs: Float,
        isCapturing: Boolean,
        isThermalGuard: Boolean = false,
    ): CeramicShutterPressSpec {
        if (isCapturing) {
            return CeramicShutterPressSpec(
                stage = CeramicShutterStage.CAPTURING_LOCKED,
                sinkDepthDp = 0f,
                buttonScale = MAX_SHUTTER_BUTTON_SCALE,
                topHighlightShiftDp = 0f,
                recessContactAoDepth = MIN_RECESS_AO_DEPTH,
                isCaptureLocked = true,
                isThermalStatic = isThermalGuard,
            )
        }
        if (!isPressed) {
            return CeramicShutterPressSpec(
                stage = CeramicShutterStage.IDLE,
                sinkDepthDp = 0f,
                buttonScale = MAX_SHUTTER_BUTTON_SCALE,
                topHighlightShiftDp = 0f,
                recessContactAoDepth = MIN_RECESS_AO_DEPTH,
                isCaptureLocked = false,
                isThermalStatic = isThermalGuard,
            )
        }

        val safeDurationMs = if (pressDurationMs.isFinite() && pressDurationMs > 0f) {
            pressDurationMs.coerceAtMost(FULL_PRESS_DURATION_MS * 10f)
        } else {
            0f
        }

        val stage: CeramicShutterStage
        val normalizedDepth: Float
        if (safeDurationMs < HALF_PRESS_DURATION_MS) {
            stage = CeramicShutterStage.HALF_PRESS
            val u = (safeDurationMs / HALF_PRESS_DURATION_MS).coerceIn(0f, 1f)
            val halfFraction = HALF_PRESS_SINK_DEPTH_DP / MAX_SHUTTER_SINK_DEPTH_DP
            normalizedDepth = (smoothstep(u) * halfFraction).coerceIn(0f, halfFraction)
        } else {
            stage = CeramicShutterStage.FULL_PRESS
            val halfFraction = HALF_PRESS_SINK_DEPTH_DP / MAX_SHUTTER_SINK_DEPTH_DP
            val span = (FULL_PRESS_DURATION_MS - HALF_PRESS_DURATION_MS).coerceAtLeast(1f)
            val v = ((safeDurationMs - HALF_PRESS_DURATION_MS) / span).coerceIn(0f, 1f)
            normalizedDepth = (halfFraction + (1f - halfFraction) * smoothstep(v)).coerceIn(halfFraction, 1f)
        }

        return buildPressSpecFromNormalizedDepth(
            stage = stage,
            normalizedDepth = normalizedDepth,
            isThermalGuard = isThermalGuard,
        )
    }

    /**
     * 便捷重载：接受 `Long` 毫秒时长与 [CraftRenderTier]。
     */
    fun computeCeramicShutterPressSpec(
        isPressed: Boolean,
        pressDurationMs: Long,
        isCapturing: Boolean,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): CeramicShutterPressSpec = computeCeramicShutterPressSpec(
        isPressed = isPressed,
        pressDurationMs = pressDurationMs.coerceAtLeast(0L).toFloat(),
        isCapturing = isCapturing,
        isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD,
    )

    /**
     * 由连续弹簧按压进度 `pressProgress ∈ [0f, 1f]` 映射 Pro 釉面陶瓷快门视觉与几何规格
     * （供 Compose `graphicsLayer` 与 `drawWithCache` 零分配实时渲染使用）：
     * - 严格遵守下陷 `0.0..2.8dp`、微缩 `0.93f..1.0f`、内槽 AO `[0f, 1f]` 与捕获忙碌态物理锁止。
     */
    fun computeCeramicShutterPressSpecFromProgress(
        pressProgress: Float,
        isCapturing: Boolean,
        isThermalGuard: Boolean = false,
    ): CeramicShutterPressSpec {
        if (isCapturing) {
            return CeramicShutterPressSpec(
                stage = CeramicShutterStage.CAPTURING_LOCKED,
                sinkDepthDp = 0f,
                buttonScale = MAX_SHUTTER_BUTTON_SCALE,
                topHighlightShiftDp = 0f,
                recessContactAoDepth = MIN_RECESS_AO_DEPTH,
                isCaptureLocked = true,
                isThermalStatic = isThermalGuard,
            )
        }
        val safeProgress = if (pressProgress.isFinite()) pressProgress.coerceIn(0f, 1f) else 0f
        if (safeProgress <= 1e-4f) {
            return CeramicShutterPressSpec(
                stage = CeramicShutterStage.IDLE,
                sinkDepthDp = 0f,
                buttonScale = MAX_SHUTTER_BUTTON_SCALE,
                topHighlightShiftDp = 0f,
                recessContactAoDepth = MIN_RECESS_AO_DEPTH,
                isCaptureLocked = false,
                isThermalStatic = isThermalGuard,
            )
        }
        val stage = if (safeProgress < 0.45f) {
            CeramicShutterStage.HALF_PRESS
        } else {
            CeramicShutterStage.FULL_PRESS
        }
        return buildPressSpecFromNormalizedDepth(
            stage = stage,
            normalizedDepth = safeProgress,
            isThermalGuard = isThermalGuard,
        )
    }

    private fun buildPressSpecFromNormalizedDepth(
        stage: CeramicShutterStage,
        normalizedDepth: Float,
        isThermalGuard: Boolean,
    ): CeramicShutterPressSpec {
        val d = normalizedDepth.coerceIn(0f, 1f)
        val sinkDepthDp = (d * MAX_SHUTTER_SINK_DEPTH_DP)
            .coerceIn(0f, MAX_SHUTTER_SINK_DEPTH_DP)
        val scaleSpan = MAX_SHUTTER_BUTTON_SCALE - MIN_SHUTTER_BUTTON_SCALE
        val buttonScale = (MAX_SHUTTER_BUTTON_SCALE - scaleSpan * d)
            .coerceIn(MIN_SHUTTER_BUTTON_SCALE, MAX_SHUTTER_BUTTON_SCALE)
        val topHighlightShiftDp = if (isThermalGuard) {
            0f
        } else {
            (d * MAX_TOP_HIGHLIGHT_SHIFT_DP).coerceIn(0f, MAX_TOP_HIGHLIGHT_SHIFT_DP)
        }
        // 内槽接触 AO 随按压深度非线性收紧加深，越深阴影越紧凑真实
        val recessContactAoDepth = (0.35f * d + 0.65f * d * d)
            .coerceIn(MIN_RECESS_AO_DEPTH, MAX_RECESS_AO_DEPTH)

        return CeramicShutterPressSpec(
            stage = stage,
            sinkDepthDp = sinkDepthDp,
            buttonScale = buttonScale,
            topHighlightShiftDp = topHighlightShiftDp,
            recessContactAoDepth = recessContactAoDepth,
            isCaptureLocked = false,
            isThermalStatic = isThermalGuard,
        )
    }

    private fun smoothstep(t: Float): Float {
        val u = t.coerceIn(0f, 1f)
        return (u * u * (3f - 2f * u)).coerceIn(0f, 1f)
    }

    private fun normalizeZero(value: Float): Float =
        if (!value.isFinite() || abs(value) < 1e-5f) 0f else value
}

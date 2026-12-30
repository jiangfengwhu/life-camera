package com.lifecamera.app.ui.journal

import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.tactile.AudioModeRespectContract
import com.lifecamera.app.ui.tactile.TactileDispatchPolicy
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * 双指旋转 Rewind 手势当前方向。
 */
enum class PaperRewindDirection {
    NONE,
    UNDO,
    REDO,
}

/**
 * 双指旋转 Rewind 手势不可变状态快照（纯 Kotlin，支持 JVM 单元测试）。
 */
data class PaperRewindGestureState(
    val isActive: Boolean = false,
    val abortedByZoom: Boolean = false,
    val accumulatedEntryDeg: Float = 0f,
    val stepProgressDeg: Float = 0f,
    val cumulativeZoom: Float = 1f,
    val direction: PaperRewindDirection = PaperRewindDirection.NONE,
    val totalStepsApplied: Int = 0,
    val hitBoundary: Boolean = false,
) {
    companion object {
        val IDLE: PaperRewindGestureState = PaperRewindGestureState()
    }
}

/**
 * 单帧双指旋转 Rewind 手势推进结果。
 */
data class PaperRewindStepResult(
    val state: PaperRewindGestureState,
    val undoStepsToApply: Int = 0,
    val redoStepsToApply: Int = 0,
    val shouldConsumePointer: Boolean = false,
) {
    val hasTriggeredStep: Boolean
        get() = undoStepsToApply > 0 || redoStepsToApply > 0
}

/**
 * 双指旋转 Rewind 弧形微指示器几何快照（供 `drawWithCache` 零分配绘制）。
 */
data class PaperRewindArcGeometry(
    val isVisible: Boolean,
    val startAngleDeg: Float,
    val sweepAngleDeg: Float,
    val progressFraction: Float,
    val direction: PaperRewindDirection,
    val remainingSteps: Int,
    val tickCount: Int,
    val labelText: String,
    val hitBoundary: Boolean,
)

/**
 * iOS Paper（Paper by FiftyThree / WeTransfer）经典双指旋转 Rewind 撤销/重做物理手势契约。
 *
 * 仲裁与物理规范：
 * 1. **零冲突互斥仲裁**：仅当未选中任何贴纸/文字便签、画布处于 `1.0×` 未放大态、手账创作活跃且未打开浮层/编辑框时允许进入；
 * 2. **捏合缩放礼让**：启动前若双指缩放幅度超过 [ZOOM_CANCEL_THRESHOLD]（`8%`），立即礼让给放大镜缩放，绝不抢占；
 * 3. **滞回启动与棘轮步进**：双指旋转累计角位移超过 [START_ROTATION_THRESHOLD_DEG]（`22°`）进入 Rewind 模式，
 *    之后每累积 [STEP_ROTATION_INTERVAL_DEG]（`34°`）触发 1 步撤销（逆时针负角度）或重做（顺时针正角度）；
 * 4. **极端值全量防御**：对 `NaN` / `Infinity` 与单帧极端角速度跳变做安全钳制，防止抬指瞬间误触发多步撤销。
 */
object PaperRewindGestureSpec {

    /** 进入双指 Rewind 模式的滞回启动角位移阈值（度）。 */
    const val START_ROTATION_THRESHOLD_DEG: Float = 22f

    /** 每触发 1 步撤销或重做所需的累积旋转角步距（度）。 */
    const val STEP_ROTATION_INTERVAL_DEG: Float = 34f

    /** 单帧最大允许角位移钳制（度），防御双指起落瞬间的极端角速度跳变。 */
    const val MAX_SINGLE_FRAME_ROTATION_DEG: Float = 45f

    /** 启动前若双指缩放偏离 `1.0` 超过此阈值，判定为放大镜捏合手势并礼让。 */
    const val ZOOM_CANCEL_THRESHOLD: Float = 0.08f

    /** 判定画布已处于放大态的最小倍率阈值。 */
    const val CANVAS_ZOOMED_THRESHOLD: Float = 1.02f

    /** 启动前当单帧旋转角位移大于此值且无显著缩放时，提前拦截以防轻微抖动误触放大镜。 */
    const val PRE_ENGAGE_ROTATION_CLAIM_DEG: Float = 4.5f

    /** 弧形微指示器基准扫角上限（度）。 */
    const val ARC_MAX_SWEEP_DEG: Float = 156f

    /** 弧形微指示器起始锚角（顶部 12 点钟方向）。 */
    const val ARC_ANCHOR_TOP_DEG: Float = -90f

    /** 弧形微指示器最大刻度数。 */
    const val ARC_MAX_TICKS: Int = 12

    /**
     * 校验当前上下文是否满足进入双指 Rewind 模式的全部互斥条件。
     */
    fun canEngageRewind(
        selectedLayerId: String?,
        canvasScale: Float,
        isDrawingEnabled: Boolean,
        isEditingText: Boolean = false,
        isOverlayOpen: Boolean = false,
    ): Boolean {
        if (!isDrawingEnabled || isEditingText || isOverlayOpen) return false
        if (!selectedLayerId.isNullOrBlank()) return false
        if (!canvasScale.isFinite() || canvasScale > CANVAS_ZOOMED_THRESHOLD) return false
        return true
    }

    /**
     * 清洗单帧旋转角增量：过滤 `NaN`/`Infinity` 并钳制单帧极端跳变。
     */
    fun sanitizeRotationDeltaDeg(rawDeltaDeg: Float): Float {
        if (!rawDeltaDeg.isFinite()) return 0f
        return rawDeltaDeg.coerceIn(-MAX_SINGLE_FRAME_ROTATION_DEG, MAX_SINGLE_FRAME_ROTATION_DEG)
    }

    /**
     * 清洗单帧缩放倍率，过滤 `NaN`/`Infinity`/非正数。
     */
    fun sanitizeZoomFactor(rawZoom: Float): Float {
        if (!rawZoom.isFinite() || rawZoom <= 0f) return 1f
        return rawZoom.coerceIn(0.25f, 4.0f)
    }

    /**
     * 推进一帧双指旋转手势状态，返回更新后的状态与本帧需要执行的撤销/重做步数。
     *
     * 约定：
     * - 逆时针旋转为负角度（`rotationDeltaDeg < 0f`），触发 [PaperRewindDirection.UNDO]；
     * - 顺时针旋转为正角度（`rotationDeltaDeg > 0f`），触发 [PaperRewindDirection.REDO]。
     */
    fun advance(
        state: PaperRewindGestureState,
        rotationDeltaDeg: Float,
        zoomFactor: Float = 1f,
        canUndo: Boolean,
        canRedo: Boolean,
        undoDepth: Int = if (canUndo) 1 else 0,
        redoDepth: Int = if (canRedo) 1 else 0,
        eligible: Boolean = true,
    ): PaperRewindStepResult {
        if (!eligible || state.abortedByZoom) {
            return PaperRewindStepResult(
                state = if (!eligible) PaperRewindGestureState.IDLE else state,
                shouldConsumePointer = false,
            )
        }

        val safeRot = sanitizeRotationDeltaDeg(rotationDeltaDeg)
        val safeZoom = sanitizeZoomFactor(zoomFactor)

        if (!state.isActive) {
            val nextCumulativeZoom = (state.cumulativeZoom * safeZoom).coerceIn(0.25f, 4.0f)
            if (abs(nextCumulativeZoom - 1f) >= ZOOM_CANCEL_THRESHOLD) {
                return PaperRewindStepResult(
                    state = state.copy(
                        abortedByZoom = true,
                        cumulativeZoom = nextCumulativeZoom,
                    ),
                    shouldConsumePointer = false,
                )
            }

            val nextEntryDeg = state.accumulatedEntryDeg + safeRot
            if (abs(nextEntryDeg) < START_ROTATION_THRESHOLD_DEG) {
                val claimPointer = abs(nextEntryDeg) >= PRE_ENGAGE_ROTATION_CLAIM_DEG &&
                    abs(nextCumulativeZoom - 1f) < 0.03f
                return PaperRewindStepResult(
                    state = state.copy(
                        accumulatedEntryDeg = nextEntryDeg,
                        cumulativeZoom = nextCumulativeZoom,
                    ),
                    shouldConsumePointer = claimPointer,
                )
            }

            // 跨越 22° 启动滞回阈值，正式进入 Rewind 模式，保留超出部分的连续角位移
            val overflowDeg = nextEntryDeg - sign(nextEntryDeg) * START_ROTATION_THRESHOLD_DEG
            val initialDirection = if (nextEntryDeg < 0f) PaperRewindDirection.UNDO else PaperRewindDirection.REDO
            val enteredState = state.copy(
                isActive = true,
                accumulatedEntryDeg = nextEntryDeg,
                stepProgressDeg = 0f,
                cumulativeZoom = nextCumulativeZoom,
                direction = initialDirection,
                hitBoundary = false,
            )
            return applyActiveRotation(
                state = enteredState,
                deltaDeg = overflowDeg,
                canUndo = canUndo,
                canRedo = canRedo,
                undoDepth = undoDepth,
                redoDepth = redoDepth,
            )
        }

        return applyActiveRotation(
            state = state,
            deltaDeg = safeRot,
            canUndo = canUndo,
            canRedo = canRedo,
            undoDepth = undoDepth,
            redoDepth = redoDepth,
        )
    }

    private fun applyActiveRotation(
        state: PaperRewindGestureState,
        deltaDeg: Float,
        canUndo: Boolean,
        canRedo: Boolean,
        undoDepth: Int,
        redoDepth: Int,
    ): PaperRewindStepResult {
        var progress = state.stepProgressDeg + deltaDeg
        var remainingUndo = if (canUndo) undoDepth.coerceAtLeast(1) else 0
        var remainingRedo = if (canRedo) redoDepth.coerceAtLeast(1) else 0
        var undoSteps = 0
        var redoSteps = 0
        var direction = when {
            deltaDeg < -0.5f -> PaperRewindDirection.UNDO
            deltaDeg > 0.5f -> PaperRewindDirection.REDO
            else -> state.direction
        }
        var hitBoundary = false

        // 逆时针（负角度）：逐级撤销
        while (progress <= -STEP_ROTATION_INTERVAL_DEG) {
            direction = PaperRewindDirection.UNDO
            if (remainingUndo > 0) {
                progress += STEP_ROTATION_INTERVAL_DEG
                undoSteps++
                remainingUndo--
                remainingRedo++
            } else {
                progress = -STEP_ROTATION_INTERVAL_DEG * 0.45f
                hitBoundary = true
                break
            }
        }

        // 顺时针（正角度）：逐级重做
        while (progress >= STEP_ROTATION_INTERVAL_DEG) {
            direction = PaperRewindDirection.REDO
            if (remainingRedo > 0) {
                progress -= STEP_ROTATION_INTERVAL_DEG
                redoSteps++
                remainingRedo--
                remainingUndo++
            } else {
                progress = STEP_ROTATION_INTERVAL_DEG * 0.45f
                hitBoundary = true
                break
            }
        }

        // 即使未跨整步，若方向已无剩余历史也记录边界阻尼提示
        if (direction == PaperRewindDirection.UNDO && remainingUndo == 0 && progress < -4f) {
            hitBoundary = true
            progress = progress.coerceAtLeast(-STEP_ROTATION_INTERVAL_DEG * 0.45f)
        } else if (direction == PaperRewindDirection.REDO && remainingRedo == 0 && progress > 4f) {
            hitBoundary = true
            progress = progress.coerceAtMost(STEP_ROTATION_INTERVAL_DEG * 0.45f)
        }

        val nextState = state.copy(
            isActive = true,
            stepProgressDeg = if (progress.isFinite()) progress else 0f,
            direction = direction,
            totalStepsApplied = state.totalStepsApplied + undoSteps + redoSteps,
            hitBoundary = hitBoundary,
        )
        return PaperRewindStepResult(
            state = nextState,
            undoStepsToApply = undoSteps,
            redoStepsToApply = redoSteps,
            shouldConsumePointer = true,
        )
    }

    /**
     * 计算 Rewind 弧形微指示器的几何与等宽 `tnum` 刻度文案。
     */
    fun computeArcGeometry(
        state: PaperRewindGestureState,
        undoDepth: Int,
        redoDepth: Int,
    ): PaperRewindArcGeometry {
        val safeUndo = undoDepth.coerceAtLeast(0)
        val safeRedo = redoDepth.coerceAtLeast(0)
        if (!state.isActive) {
            return PaperRewindArcGeometry(
                isVisible = false,
                startAngleDeg = ARC_ANCHOR_TOP_DEG,
                sweepAngleDeg = 0f,
                progressFraction = 0f,
                direction = PaperRewindDirection.NONE,
                remainingSteps = safeUndo,
                tickCount = 0,
                labelText = "",
                hitBoundary = false,
            )
        }

        val safeProgress = if (state.stepProgressDeg.isFinite()) state.stepProgressDeg else 0f
        val progressFraction = (abs(safeProgress) / STEP_ROTATION_INTERVAL_DEG).coerceIn(0f, 1f)
        val effectiveDir = when (state.direction) {
            PaperRewindDirection.NONE -> if (safeProgress <= 0f) PaperRewindDirection.UNDO else PaperRewindDirection.REDO
            else -> state.direction
        }
        val remaining = when (effectiveDir) {
            PaperRewindDirection.UNDO -> safeUndo
            PaperRewindDirection.REDO -> safeRedo
            PaperRewindDirection.NONE -> safeUndo
        }
        val baseSweep = (28f + progressFraction * (ARC_MAX_SWEEP_DEG - 28f)).coerceIn(24f, ARC_MAX_SWEEP_DEG)
        val signedSweep = if (effectiveDir == PaperRewindDirection.UNDO) -baseSweep else baseSweep
        val tickCount = min(ARC_MAX_TICKS, (safeUndo + safeRedo).coerceIn(1, ARC_MAX_TICKS))
        val labelText = when {
            effectiveDir == PaperRewindDirection.UNDO && safeUndo > 0 -> "−$safeUndo"
            effectiveDir == PaperRewindDirection.REDO && safeRedo > 0 -> "+$safeRedo"
            else -> "0"
        }

        return PaperRewindArcGeometry(
            isVisible = true,
            startAngleDeg = ARC_ANCHOR_TOP_DEG,
            sweepAngleDeg = signedSweep,
            progressFraction = progressFraction,
            direction = effectiveDir,
            remainingSteps = remaining,
            tickCount = tickCount,
            labelText = labelText,
            hitBoundary = state.hitBoundary || remaining == 0,
        )
    }
}

/**
 * iOS Paper 手账场景实体画具触觉与轻柔声景语义枚举。
 */
enum class PaperTactileCue {
    /** 切换画具：清脆弹簧弹起微震。 */
    TOOL_SWITCH,

    /** 切换墨水色票：极轻点触确认。 */
    INK_SELECT,

    /** 贴纸/和纸胶带落纸：柔韧轻贴确认。 */
    STICKER_PLACE,

    /** 双指 Rewind 每步撤销/重做：精密机械棘轮单步微震（带防抖节流）。 */
    REWIND_STEP,

    /** 托盘收放吸附：柔和磁吸阻尼微震。 */
    TRAY_TOGGLE,
}

/**
 * 经防抖节流、系统音频模式礼貌规范与热降载仲裁后的触觉与声景触发计划。
 */
data class PaperTactileDispatchPlan(
    val cue: PaperTactileCue,
    val shouldPlayHaptic: Boolean,
    val shouldPlaySound: Boolean,
    val hapticIntensity: Float,
    val soundGain: Float,
    val isThrottled: Boolean,
    val minIntervalMs: Long,
    val primaryDurationMs: Long,
    val primaryAmplitude: Int,
    val secondaryDelayMs: Int,
    val secondaryAmplitude: Int,
    val soundRate: Float,
)

/**
 * 实体画具触觉与声景触发纯 Kotlin 契约（尊重 [AudioModeRespectContract] 与 [CraftRenderTier] 热/省电降载）。
 */
object PaperTactileCueSpec {

    /** 双指 Rewind 连续步进棘轮防抖节流窗口（ms），防止高速旋转造成马达过热与叠音。 */
    const val REWIND_STEP_MIN_INTERVAL_MS: Long = 48L

    /** 画具切换防抖窗口（ms）。 */
    const val TOOL_SWITCH_MIN_INTERVAL_MS: Long = 28L

    /** 墨水点选防抖窗口（ms）。 */
    const val INK_SELECT_MIN_INTERVAL_MS: Long = 24L

    /** 贴纸落纸防抖窗口（ms）。 */
    const val STICKER_PLACE_MIN_INTERVAL_MS: Long = 40L

    /** 托盘收放防抖窗口（ms）。 */
    const val TRAY_TOGGLE_MIN_INTERVAL_MS: Long = 60L

    /** 热降级（THERMAL_GUARD）时的礼貌触觉强度衰减倍率。 */
    const val THERMAL_GUARD_HAPTIC_SCALE: Float = 0.55f

    /** 热降级（THERMAL_GUARD）时的礼貌声景增益衰减倍率。 */
    const val THERMAL_GUARD_SOUND_SCALE: Float = 0.60f

    /** 返回指定手账触觉语义的防抖节流间隔（ms）。 */
    fun minIntervalMsFor(cue: PaperTactileCue): Long = when (cue) {
        PaperTactileCue.TOOL_SWITCH -> TOOL_SWITCH_MIN_INTERVAL_MS
        PaperTactileCue.INK_SELECT -> INK_SELECT_MIN_INTERVAL_MS
        PaperTactileCue.STICKER_PLACE -> STICKER_PLACE_MIN_INTERVAL_MS
        PaperTactileCue.REWIND_STEP -> REWIND_STEP_MIN_INTERVAL_MS
        PaperTactileCue.TRAY_TOGGLE -> TRAY_TOGGLE_MIN_INTERVAL_MS
    }

    /** 判断本次触发是否在防抖节流冷却窗口之外。 */
    fun shouldAllowAfterThrottle(
        nowMs: Long,
        lastTriggeredMs: Long,
        cue: PaperTactileCue,
    ): Boolean {
        if (lastTriggeredMs <= 0L) return true
        if (nowMs < lastTriggeredMs) return true
        return (nowMs - lastTriggeredMs) >= minIntervalMsFor(cue)
    }

    /**
     * 解析最终触觉与声景分发计划：
     * - 严格遵守 [AudioModeRespectContract]（静音/震动/免打扰/通话/媒体音量归零时自动静默声景，通话态静默触觉）；
     * - 在 [CraftRenderTier.THERMAL_GUARD] 热保护档位自动温和降低触觉与声景负载；
     * - 内置按 [PaperTactileCue] 独立防抖节流，彻底防御高频连发。
     */
    fun resolveDispatchPlan(
        cue: PaperTactileCue,
        dispatchPolicy: TactileDispatchPolicy,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        nowMs: Long = 0L,
        lastTriggeredMs: Long = 0L,
        hapticsEnabled: Boolean = true,
        soundEnabled: Boolean = true,
    ): PaperTactileDispatchPlan {
        val minInterval = minIntervalMsFor(cue)
        val allowedByThrottle = shouldAllowAfterThrottle(nowMs, lastTriggeredMs, cue)
        if (!allowedByThrottle) {
            return PaperTactileDispatchPlan(
                cue = cue,
                shouldPlayHaptic = false,
                shouldPlaySound = false,
                hapticIntensity = 0f,
                soundGain = 0f,
                isThrottled = true,
                minIntervalMs = minInterval,
                primaryDurationMs = 0L,
                primaryAmplitude = 0,
                secondaryDelayMs = 0,
                secondaryAmplitude = 0,
                soundRate = 1.0f,
            )
        }

        val (baseHaptic, baseSound, primaryMs, secondaryDelayMs, secondaryRatio, soundRate) = when (cue) {
            PaperTactileCue.TOOL_SWITCH -> CueProfile(
                haptic = 0.62f,
                sound = 0.64f,
                primaryMs = 10L,
                secondaryDelayMs = 18,
                secondaryRatio = 0.55f,
                soundRate = 1.08f,
            )
            PaperTactileCue.INK_SELECT -> CueProfile(
                haptic = 0.34f,
                sound = 0.44f,
                primaryMs = 7L,
                secondaryDelayMs = 0,
                secondaryRatio = 0f,
                soundRate = 1.18f,
            )
            PaperTactileCue.STICKER_PLACE -> CueProfile(
                haptic = 0.50f,
                sound = 0.58f,
                primaryMs = 12L,
                secondaryDelayMs = 16,
                secondaryRatio = 0.42f,
                soundRate = 0.96f,
            )
            PaperTactileCue.REWIND_STEP -> CueProfile(
                haptic = 0.56f,
                sound = 0.62f,
                primaryMs = 8L,
                secondaryDelayMs = 0,
                secondaryRatio = 0f,
                soundRate = 1.12f,
            )
            PaperTactileCue.TRAY_TOGGLE -> CueProfile(
                haptic = 0.48f,
                sound = 0.54f,
                primaryMs = 11L,
                secondaryDelayMs = 20,
                secondaryRatio = 0.50f,
                soundRate = 0.94f,
            )
        }

        val thermalHapticMul = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.82f
            CraftRenderTier.THERMAL_GUARD -> THERMAL_GUARD_HAPTIC_SCALE
        }
        val thermalSoundMul = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.85f
            CraftRenderTier.THERMAL_GUARD -> THERMAL_GUARD_SOUND_SCALE
        }

        val shouldPlayHaptic = hapticsEnabled && dispatchPolicy.playHaptics
        val effectiveHaptic = if (shouldPlayHaptic) {
            (baseHaptic * thermalHapticMul).coerceIn(0.10f, 1.0f)
        } else {
            0f
        }

        val rawSoundGain = AudioModeRespectContract.computeVelocityGainScale(
            baseGain = baseSound * thermalSoundMul,
            policyGain = dispatchPolicy.soundGainMultiplier,
        )
        val shouldPlaySound = soundEnabled && dispatchPolicy.playMechanicalSound && rawSoundGain > 0f
        val effectiveSoundGain = if (shouldPlaySound) rawSoundGain else 0f

        val primaryAmp = if (shouldPlayHaptic) {
            (effectiveHaptic * 220f).roundToInt().coerceIn(28, 220)
        } else {
            0
        }
        val secondaryAmp = if (shouldPlayHaptic && secondaryDelayMs > 0 && secondaryRatio > 0f) {
            (primaryAmp * secondaryRatio).roundToInt().coerceIn(20, 180)
        } else {
            0
        }

        return PaperTactileDispatchPlan(
            cue = cue,
            shouldPlayHaptic = shouldPlayHaptic,
            shouldPlaySound = shouldPlaySound,
            hapticIntensity = effectiveHaptic,
            soundGain = effectiveSoundGain,
            isThrottled = false,
            minIntervalMs = minInterval,
            primaryDurationMs = primaryMs,
            primaryAmplitude = primaryAmp,
            secondaryDelayMs = secondaryDelayMs,
            secondaryAmplitude = secondaryAmp,
            soundRate = soundRate,
        )
    }

    private data class CueProfile(
        val haptic: Float,
        val sound: Float,
        val primaryMs: Long,
        val secondaryDelayMs: Int,
        val secondaryRatio: Float,
        val soundRate: Float,
    )
}

/**
 * 角落极简 EXIF/稀有度微胶囊展示数据快照（纯 Kotlin 不可变模型）。
 */
data class PaperCornerMetadataPillModel(
    val rarity: PhotoRarity,
    val rarityDotDiameterDp: Float,
    val compactLabel: String,
    val expandedExifSummary: String,
    val expandedSecondaryMeta: String,
    val captureDateDisplay: String,
    val accessibilityDescription: String,
)

/**
 * 角落极简 EXIF/稀有度微胶囊纯 Kotlin 契约（支持 JVM 单元测试）。
 *
 * 产品与美学红线：
 * - 打开即 100% 满屏整图、零杂志栏栅；
 * - 默认收起态仅展示 `6dp` 稀有度微光点与极简日期/光圈微标，随沉浸态统一物理弹簧滑出屏幕；
 * - 复用 [PhotoExifContract]，严格过滤模拟器异常 `1mm`（`< 8mm` 未校准原生焦段）与悬孤 `·`；
 * - 展开态提供纯净 EXIF 光学参数、7 级稀有度色条与画框三色票快捷切换，轻点外侧立即收起，零 `fadeIn`/`fadeOut`/`Crossfade`。
 */
object PaperCornerMetadataPillSpec {

    /** 角落微胶囊内嵌稀有度微光点直径（dp）。 */
    const val RARITY_DOT_DIAMETER_DP: Float = 6f

    /** 最小可点击无障碍热区尺寸（dp）。 */
    const val MIN_TOUCH_TARGET_DP: Float = 48f

    /** 分隔符（仅在两端均存在非空有效项时拼接，严禁出现悬孤 `·`）。 */
    const val SEPARATOR: String = " · "

    private val DATE_FULL_REGEX = Regex("""^(\d{4})[.\-/](\d{2})[.\-/](\d{2})$""")

    /**
     * 判断顶部角落微胶囊是否应当可见：
     * - 沉浸态（工具托盘收起）、放大镜激活、双指 Rewind 激活或文字便签编辑中均返回 `false`，驱动物理弹簧滑出屏幕；
     * - 仅在常规手账界面且非沉浸态时返回 `true`。
     */
    fun shouldShowPill(
        isTrayExpanded: Boolean,
        isCanvasZoomed: Boolean,
        isRewindActive: Boolean,
        isEditingTextNote: Boolean = false,
    ): Boolean {
        if (!isTrayExpanded) return false
        if (isCanvasZoomed) return false
        if (isRewindActive) return false
        if (isEditingTextNote) return false
        return true
    }

    /**
     * 净化 EXIF 快照用于角落微胶囊展示：
     * - 过滤模拟器异常 `1mm` 及 `< 8mm` 未校准原生焦段（复用 [PhotoExifContract.sanitizeColophonFocalLength]）；
     * - 清洗所有字段空白、控制字符与悬孤分隔符 `·`。
     */
    fun sanitizeExifSnapshotForPill(snapshot: PhotoExifSnapshot?): PhotoExifSnapshot {
        if (snapshot == null) return PhotoExifSnapshot()
        return PhotoExifSnapshot(
            focalLengthMm = PhotoExifContract.sanitizeColophonFocalLength(snapshot.focalLengthMm),
            aperture = sanitizeToken(snapshot.aperture),
            shutterSpeed = sanitizeToken(snapshot.shutterSpeed),
            iso = sanitizeToken(snapshot.iso),
            cameraModel = PhotoExifContract.sanitizeCameraModel(snapshot.cameraModel),
            resolution = sanitizeToken(snapshot.resolution),
            captureDateTime = PhotoExifContract.sanitizeCaptureDateTime(snapshot.captureDateTime),
        )
    }

    /**
     * 生成收起态极简日期/光圈微标（如 `"12.30 · f/1.8"`、`"12.30"` 或 `"f/1.8"`），严格保证零悬孤 `·`。
     */
    fun buildCompactPillLabel(
        captureDateLabel: String?,
        exifSnapshot: PhotoExifSnapshot?,
    ): String {
        val cleanExif = sanitizeExifSnapshotForPill(exifSnapshot)
        val shortDate = formatShortDate(captureDateLabel)
            ?: formatShortDate(cleanExif.captureDateTime?.substringBefore(' '))
        val aperture = cleanExif.aperture
        return listOfNotNull(shortDate, aperture).joinToString(SEPARATOR)
    }

    /**
     * 生成展开态纯净 EXIF 光学主摘要行（过滤模拟器 `1mm` 异常焦段与悬孤 `·`）。
     */
    fun buildExpandedExifSummary(exifSnapshot: PhotoExifSnapshot?): String {
        val cleanExif = sanitizeExifSnapshotForPill(exifSnapshot)
        return PhotoExifContract.buildSummaryLine(cleanExif).orEmpty()
    }

    /**
     * 生成展开态可选次行元信息（机型与分辨率）。
     */
    fun buildExpandedSecondaryMeta(exifSnapshot: PhotoExifSnapshot?): String {
        val cleanExif = sanitizeExifSnapshotForPill(exifSnapshot)
        return PhotoExifContract.buildSecondaryMetaLine(cleanExif).orEmpty()
    }

    /**
     * 构建完整角落微胶囊展示模型与自然中文 TalkBack 无障碍描述。
     */
    fun buildModel(
        rarity: PhotoRarity?,
        captureDateLabel: String?,
        exifSnapshot: PhotoExifSnapshot?,
        isExpanded: Boolean,
    ): PaperCornerMetadataPillModel {
        val resolvedRarity = rarity ?: PhotoRarity.COMMON
        val cleanExif = sanitizeExifSnapshotForPill(exifSnapshot)
        val compactLabel = buildCompactPillLabel(captureDateLabel, cleanExif)
        val expandedExif = buildExpandedExifSummary(cleanExif)
        val secondaryMeta = buildExpandedSecondaryMeta(cleanExif)
        val cleanDate = sanitizeToken(captureDateLabel)
            ?: cleanExif.captureDateTime
            ?: ""

        val spokenExif = PhotoExifContract.buildAccessibilityDescription(cleanExif)
        val actionHint = if (isExpanded) "轻点收起展品信息浮层" else "轻点展开光学参数、稀有度与画框材质"
        val a11y = buildList {
            add("展品评级：${resolvedRarity.displayName}")
            if (compactLabel.isNotBlank()) add(compactLabel.replace(" · ", "，"))
            if (spokenExif.isNotBlank()) add(spokenExif)
            add(actionHint)
        }.joinToString("。")

        return PaperCornerMetadataPillModel(
            rarity = resolvedRarity,
            rarityDotDiameterDp = RARITY_DOT_DIAMETER_DP,
            compactLabel = compactLabel,
            expandedExifSummary = expandedExif,
            expandedSecondaryMeta = secondaryMeta,
            captureDateDisplay = cleanDate,
            accessibilityDescription = a11y,
        )
    }

    private fun formatShortDate(rawDate: String?): String? {
        val token = sanitizeToken(rawDate) ?: return null
        val match = DATE_FULL_REGEX.matchEntire(token)
        return if (match != null) {
            "${match.groupValues[2]}.${match.groupValues[3]}"
        } else {
            token
        }
    }

    private fun sanitizeToken(raw: String?): String? {
        if (raw == null) return null
        val cleaned = raw
            .replace("·", "")
            .trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }
}

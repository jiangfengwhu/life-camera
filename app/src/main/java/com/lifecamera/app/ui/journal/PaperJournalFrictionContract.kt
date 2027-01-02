package com.lifecamera.app.ui.journal

import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.pow

/**
 * 手账画布物理纸面微摩擦声学与离散节点触觉语义枚举。
 *
 * 严格遵循全站「震动克制、杜绝高频嗡鸣」原则：
 * - [STROKE_FRICTION_GRAIN]：连续书写期间经时间+位移双门限防抖后的极轻纯声学纸面摩擦微粒（绝不触发震动）；
 * - [STROKE_PEN_DOWN]：落笔起笔极轻声学触纸提示（可选，绝不连震）；
 * - [STICKER_PAPER_SETTLE]：贴纸/和纸胶带/火漆印落纸定格单次确认声触；
 * - [REWIND_BOUNDARY_DETENT]：双指 Rewind 撤销/重做回退刻度越界单次阻尼确认。
 */
enum class PaperFrictionFeedbackEvent {
    STROKE_FRICTION_GRAIN,
    STROKE_PEN_DOWN,
    STICKER_PAPER_SETTLE,
    REWIND_BOUNDARY_DETENT,
}

/**
 * 随笔速调制的纸面微摩擦声学参数快照（纯 Kotlin 不可变模型）。
 */
data class PaperFrictionAcousticParams(
    val volume: Float,
    val playbackRate: Float,
)

/**
 * 手账画布纸面摩擦与离散节点防抖状态快照（不可变纯 Kotlin 数据结构，零 Compose 重组依赖）。
 */
data class PaperStrokeFrictionState(
    val accumulatedDistanceDp: Float = 0f,
    val lastFrictionEmitMs: Long = Long.MIN_VALUE,
    val lastStrokeDownEmitMs: Long = Long.MIN_VALUE,
    val lastStickerSettleEmitMs: Long = Long.MIN_VALUE,
    val lastRewindBoundaryEmitMs: Long = Long.MIN_VALUE,
    val wasAtRewindBoundary: Boolean = false,
) {
    companion object {
        val INITIAL: PaperStrokeFrictionState = PaperStrokeFrictionState()
    }
}

/**
 * 单次纸面微摩擦或离散节点声触仲裁结果。
 */
data class PaperFrictionDecision(
    val shouldEmitAudio: Boolean = false,
    val shouldEmitHaptic: Boolean = false,
    val event: PaperFrictionFeedbackEvent? = null,
    val normalizedIntensity: Float = 0f,
    val audioVolume: Float = 0f,
    val audioRate: Float = 1.0f,
    val mechanicalSound: MechanicalSound? = null,
    val hapticCue: HapticCue? = null,
    val paperTactileCue: PaperTactileCue? = null,
    val nextState: PaperStrokeFrictionState,
) {
    val shouldEmitAnything: Boolean
        get() = shouldEmitAudio || shouldEmitHaptic
}

/**
 * Round 122 手账画布随笔速调制的微弱纸面摩擦声学反馈与离散节点触觉契约（纯 Kotlin，零 Android 运行时依赖）。
 *
 * 核心物理与防噪红线：
 * 1. **低速微颤静默**：书写速度低于 [SILENT_VELOCITY_THRESHOLD_DP_PER_SEC]（`24 dp/s`）时恒定静默，消除指尖微颤杂音；
 * 2. **笔速动态调制**：将 `[24 dp/s, 960 dp/s]` 平滑映射为 `0f..1f` 纸面摩擦强度，慢滑极轻柔和、快划略增颗粒感；
 * 3. **时间 + 位移双门限防抖**：同时满足冷却间隔 `>= 140ms` 且累计滑动位移 `>= 36dp` 才触发一次极轻纯声学微粒；
 * 4. **连续书写零震动**：[evaluateStrokeMove] 恒定输出 `shouldEmitHaptic = false`，严禁对连续拖动画笔逐帧或周期震动；
 * 5. **三类离散节点克制确认**：仅在落笔起笔（可选极轻声学）、贴纸/胶带/火漆印落纸定格、Rewind 刻度越界（边沿触发）输出单次克制反馈。
 */
object PaperJournalFrictionSpec {

    /** 低速微颤静默速度阈值（dp/s），低于此值绝不触发纸面摩擦反馈。 */
    const val SILENT_VELOCITY_THRESHOLD_DP_PER_SEC: Float = 24f

    /** 笔速归一化参考上限（dp/s），达到或超过此值摩擦强度趋近 1.0。 */
    const val MAX_VELOCITY_REFERENCE_DP_PER_SEC: Float = 960f

    /** 连续书写纸面微摩擦最小冷却间隔（ms），严格 >= 140ms。 */
    const val COOLDOWN_MS: Long = 140L

    /** 连续书写纸面微摩擦最小累计滑动位移门限（dp），严格 >= 36dp。 */
    const val MIN_ACCUMULATED_DISTANCE_DP: Float = 36f

    /** 纸面微摩擦极轻声学音量下限（慢滑轻柔）。 */
    const val MIN_FRICTION_AUDIO_VOLUME: Float = 0.06f

    /** 纸面微摩擦极轻声学音量上限（快划颗粒感克制封顶，防噪防刺耳）。 */
    const val MAX_FRICTION_AUDIO_VOLUME: Float = 0.24f

    /** 纸面微摩擦慢滑播放速率下限（偏柔和低沉）。 */
    const val MIN_FRICTION_PLAYBACK_RATE: Float = 0.86f

    /** 纸面微摩擦快划播放速率上限（略增纸纤维颗粒感）。 */
    const val MAX_FRICTION_PLAYBACK_RATE: Float = 1.24f

    /** 落笔起笔极轻声学冷却间隔（ms）。 */
    const val STROKE_PEN_DOWN_COOLDOWN_MS: Long = 160L

    /** 落笔起笔极轻触纸音量基准。 */
    const val STROKE_PEN_DOWN_VOLUME: Float = 0.09f

    /** 贴纸/和纸胶带/火漆印落纸定格冷却间隔（ms）。 */
    const val STICKER_SETTLE_COOLDOWN_MS: Long = 140L

    /** 火漆印/日期邮戳落纸定格声学音量基准。 */
    const val WAX_STAMP_SETTLE_VOLUME: Float = 0.34f

    /** 双指 Rewind 撤销/重做越界单次阻尼确认冷却间隔（ms）。 */
    const val REWIND_BOUNDARY_COOLDOWN_MS: Long = 180L

    /** Rewind 刻度越界声学音量基准。 */
    const val REWIND_BOUNDARY_VOLUME: Float = 0.26f

    /**
     * 安全计算当前笔画采样段移动速度（`dp/s`），对非有限值、负位移与非正耗时安全归零。
     */
    fun computeVelocityDpPerSec(
        distanceDp: Float,
        deltaTimeMs: Long,
    ): Float {
        if (!distanceDp.isFinite() || distanceDp <= 0f || deltaTimeMs <= 0L) return 0f
        val velocity = distanceDp / (deltaTimeMs.toFloat() / 1000f)
        return if (velocity.isFinite() && velocity > 0f) velocity else 0f
    }

    /**
     * 不同画具在棉纸表面的物理摩擦系数（铅笔颗粒感最明显，水彩最轻柔）。
     */
    fun toolFrictionFactor(tool: PaperBrushTool): Float = when (tool) {
        PaperBrushTool.PENCIL -> 1.00f
        PaperBrushTool.FOUNTAIN_PEN -> 0.84f
        PaperBrushTool.ERASER -> 0.78f
        PaperBrushTool.MARKER -> 0.66f
        PaperBrushTool.WATERCOLOR -> 0.46f
    }

    /**
     * 将笔画速度（`dp/s`）映射为归一化纸面摩擦强度（`0f..1f`）：
     * - `< 24 dp/s` 恒返回 `0f`（低速微颤静默）；
     * - `[24 dp/s, 960 dp/s]` 经幂次凹曲线平滑递增，慢滑柔和、快划略增颗粒感，并乘以画具物理摩擦系数。
     */
    fun computeNormalizedFrictionIntensity(
        velocityDpPerSec: Float,
        tool: PaperBrushTool = PaperBrushTool.PENCIL,
    ): Float {
        if (!velocityDpPerSec.isFinite() || velocityDpPerSec < SILENT_VELOCITY_THRESHOLD_DP_PER_SEC) {
            return 0f
        }
        val span = (MAX_VELOCITY_REFERENCE_DP_PER_SEC - SILENT_VELOCITY_THRESHOLD_DP_PER_SEC)
            .coerceAtLeast(1f)
        val linear = ((velocityDpPerSec - SILENT_VELOCITY_THRESHOLD_DP_PER_SEC) / span)
            .coerceIn(0f, 1f)
        val curved = linear.pow(0.75f)
        return (curved * toolFrictionFactor(tool)).coerceIn(0f, 1f)
    }

    /**
     * 将归一化纸面摩擦强度映射为极轻声学音量与播放速率（遵循热降级档位礼貌衰减）。
     */
    fun computeFrictionAcousticParams(
        normalizedIntensity: Float,
        tool: PaperBrushTool = PaperBrushTool.PENCIL,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): PaperFrictionAcousticParams {
        val safeIntensity = if (normalizedIntensity.isFinite()) {
            normalizedIntensity.coerceIn(0f, 1f)
        } else {
            0f
        }
        if (safeIntensity <= 0f) {
            return PaperFrictionAcousticParams(volume = 0f, playbackRate = MIN_FRICTION_PLAYBACK_RATE)
        }
        val tierScale = thermalAudioScale(renderTier)
        val rawVolume = MIN_FRICTION_AUDIO_VOLUME +
            (MAX_FRICTION_AUDIO_VOLUME - MIN_FRICTION_AUDIO_VOLUME) * safeIntensity
        val effectiveVolume = (rawVolume * tierScale).coerceIn(0f, MAX_FRICTION_AUDIO_VOLUME)
        val toolRateBias = when (tool) {
            PaperBrushTool.PENCIL -> 0.04f
            PaperBrushTool.FOUNTAIN_PEN -> 0.02f
            PaperBrushTool.MARKER -> -0.02f
            PaperBrushTool.WATERCOLOR -> -0.06f
            PaperBrushTool.ERASER -> -0.04f
        }
        val rate = (
            MIN_FRICTION_PLAYBACK_RATE +
                (MAX_FRICTION_PLAYBACK_RATE - MIN_FRICTION_PLAYBACK_RATE) * safeIntensity +
                toolRateBias
            ).coerceIn(0.75f, 1.35f)
        return PaperFrictionAcousticParams(
            volume = effectiveVolume,
            playbackRate = rate,
        )
    }

    /**
     * 离散节点 1：落笔起笔极轻触纸声学提示（可选，绝不震动），同时重置当前笔画的累计位移。
     */
    fun evaluateStrokePenDown(
        state: PaperStrokeFrictionState,
        nowMs: Long,
        tool: PaperBrushTool,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        enablePenDownFeedback: Boolean = true,
    ): PaperFrictionDecision {
        val resetState = state.copy(accumulatedDistanceDp = 0f)
        if (!enablePenDownFeedback) {
            return PaperFrictionDecision(nextState = resetState)
        }
        if (!isCooldownElapsed(nowMs, state.lastStrokeDownEmitMs, STROKE_PEN_DOWN_COOLDOWN_MS)) {
            return PaperFrictionDecision(nextState = resetState)
        }
        val volume = (STROKE_PEN_DOWN_VOLUME * toolFrictionFactor(tool) * thermalAudioScale(renderTier))
            .coerceIn(0.03f, MAX_FRICTION_AUDIO_VOLUME)
        val rate = when (tool) {
            PaperBrushTool.PENCIL -> 1.06f
            PaperBrushTool.FOUNTAIN_PEN -> 1.02f
            PaperBrushTool.MARKER -> 0.94f
            PaperBrushTool.WATERCOLOR -> 0.88f
            PaperBrushTool.ERASER -> 0.90f
        }
        return PaperFrictionDecision(
            shouldEmitAudio = true,
            shouldEmitHaptic = false,
            event = PaperFrictionFeedbackEvent.STROKE_PEN_DOWN,
            normalizedIntensity = 0.15f,
            audioVolume = volume,
            audioRate = rate,
            mechanicalSound = MechanicalSound.PAPER_FLIP,
            hapticCue = null,
            paperTactileCue = null,
            nextState = resetState.copy(lastStrokeDownEmitMs = nowMs),
        )
    }

    /**
     * 连续书写采样点评估：
     * - 低速微颤（`< 24 dp/s`）静默不触发；
     * - 严格要求冷却间隔 `>= 140ms` 且累计滑动位移 `>= 36dp` 双门限同时成立；
     * - 仅输出极轻纯声学纸面微粒，`shouldEmitHaptic` 恒为 `false`。
     */
    fun evaluateStrokeMove(
        state: PaperStrokeFrictionState,
        distanceDp: Float,
        deltaTimeMs: Long,
        nowMs: Long,
        tool: PaperBrushTool,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): PaperFrictionDecision {
        if (!distanceDp.isFinite() || distanceDp <= 0f || deltaTimeMs <= 0L) {
            return PaperFrictionDecision(nextState = state)
        }

        val velocityDpPerSec = computeVelocityDpPerSec(distanceDp, deltaTimeMs)
        val intensity = computeNormalizedFrictionIntensity(velocityDpPerSec, tool)
        if (intensity <= 0f) {
            return PaperFrictionDecision(
                normalizedIntensity = 0f,
                nextState = state,
            )
        }

        val safePrevAccum = if (state.accumulatedDistanceDp.isFinite() && state.accumulatedDistanceDp > 0f) {
            state.accumulatedDistanceDp
        } else {
            0f
        }
        val nextAccumulatedDp = safePrevAccum + distanceDp
        val cooldownReady = isCooldownElapsed(nowMs, state.lastFrictionEmitMs, COOLDOWN_MS)
        val distanceReady = nextAccumulatedDp >= MIN_ACCUMULATED_DISTANCE_DP

        if (!cooldownReady || !distanceReady) {
            return PaperFrictionDecision(
                normalizedIntensity = intensity,
                nextState = state.copy(accumulatedDistanceDp = nextAccumulatedDp),
            )
        }

        val acoustic = computeFrictionAcousticParams(
            normalizedIntensity = intensity,
            tool = tool,
            renderTier = renderTier,
        )
        return PaperFrictionDecision(
            shouldEmitAudio = acoustic.volume > 0f,
            shouldEmitHaptic = false,
            event = PaperFrictionFeedbackEvent.STROKE_FRICTION_GRAIN,
            normalizedIntensity = intensity,
            audioVolume = acoustic.volume,
            audioRate = acoustic.playbackRate,
            mechanicalSound = MechanicalSound.PAPER_FLIP,
            hapticCue = null,
            paperTactileCue = null,
            nextState = state.copy(
                accumulatedDistanceDp = 0f,
                lastFrictionEmitMs = nowMs,
            ),
        )
    }

    /**
     * 离散节点 2：贴纸 / 和纸胶带 / 火漆印落纸定格单次确认声触反馈。
     * - 火漆印（[JournalStickerKind.WAX_SEAL]）与日期邮戳（[JournalStickerKind.DATE_STAMP]）偏温润印章轻落；
     * - 和纸胶带、相角贴与其他贴纸复用 [PaperTactileCue.STICKER_PLACE] 柔韧轻贴确认。
     */
    fun evaluateStickerSettle(
        state: PaperStrokeFrictionState,
        stickerKind: JournalStickerKind,
        nowMs: Long,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): PaperFrictionDecision {
        if (!isCooldownElapsed(nowMs, state.lastStickerSettleEmitMs, STICKER_SETTLE_COOLDOWN_MS)) {
            return PaperFrictionDecision(nextState = state)
        }
        val isWaxOrStamp = stickerKind == JournalStickerKind.WAX_SEAL ||
            stickerKind == JournalStickerKind.DATE_STAMP
        val volume = (
            (if (isWaxOrStamp) WAX_STAMP_SETTLE_VOLUME else 0.28f) * thermalAudioScale(renderTier)
            ).coerceIn(0.08f, 0.42f)
        val rate = if (isWaxOrStamp) 0.94f else 1.02f
        return PaperFrictionDecision(
            shouldEmitAudio = true,
            shouldEmitHaptic = true,
            event = PaperFrictionFeedbackEvent.STICKER_PAPER_SETTLE,
            normalizedIntensity = if (isWaxOrStamp) 0.65f else 0.48f,
            audioVolume = volume,
            audioRate = rate,
            mechanicalSound = if (isWaxOrStamp) MechanicalSound.BRASS_STAMP_THUD else MechanicalSound.PAPER_FLIP,
            hapticCue = if (isWaxOrStamp) HapticCue.CLICK else HapticCue.TICK,
            paperTactileCue = if (isWaxOrStamp) null else PaperTactileCue.STICKER_PLACE,
            nextState = state.copy(lastStickerSettleEmitMs = nowMs),
        )
    }

    /**
     * 离散节点 3：双指 Rewind 撤销/重做回退刻度越界边沿确认（仅在首次触达边界时触发一次，持续停留在边界绝不连震）。
     */
    fun evaluateRewindBoundary(
        state: PaperStrokeFrictionState,
        hitBoundary: Boolean,
        nowMs: Long,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): PaperFrictionDecision {
        if (!hitBoundary) {
            return PaperFrictionDecision(
                nextState = if (state.wasAtRewindBoundary) {
                    state.copy(wasAtRewindBoundary = false)
                } else {
                    state
                },
            )
        }
        if (state.wasAtRewindBoundary) {
            return PaperFrictionDecision(nextState = state)
        }
        if (!isCooldownElapsed(nowMs, state.lastRewindBoundaryEmitMs, REWIND_BOUNDARY_COOLDOWN_MS)) {
            return PaperFrictionDecision(
                nextState = state.copy(wasAtRewindBoundary = true),
            )
        }
        val volume = (REWIND_BOUNDARY_VOLUME * thermalAudioScale(renderTier)).coerceIn(0.08f, 0.34f)
        return PaperFrictionDecision(
            shouldEmitAudio = true,
            shouldEmitHaptic = true,
            event = PaperFrictionFeedbackEvent.REWIND_BOUNDARY_DETENT,
            normalizedIntensity = 0.50f,
            audioVolume = volume,
            audioRate = 0.90f,
            mechanicalSound = MechanicalSound.DIAL_TICK,
            hapticCue = HapticCue.TICK,
            paperTactileCue = null,
            nextState = state.copy(
                lastRewindBoundaryEmitMs = nowMs,
                wasAtRewindBoundary = true,
            ),
        )
    }

    /** 双指 Rewind 手势结束时复位越界边沿标记。 */
    fun resetRewindBoundary(state: PaperStrokeFrictionState): PaperStrokeFrictionState =
        if (state.wasAtRewindBoundary) state.copy(wasAtRewindBoundary = false) else state

    private fun isCooldownElapsed(
        nowMs: Long,
        lastEmitMs: Long,
        cooldownMs: Long,
    ): Boolean {
        if (lastEmitMs == Long.MIN_VALUE) return true
        if (nowMs < lastEmitMs) return true
        return (nowMs - lastEmitMs) >= cooldownMs
    }

    private fun thermalAudioScale(renderTier: CraftRenderTier): Float = when (renderTier) {
        CraftRenderTier.ULTRA -> 1.0f
        CraftRenderTier.BALANCED -> 0.85f
        CraftRenderTier.THERMAL_GUARD -> 0.60f
    }
}

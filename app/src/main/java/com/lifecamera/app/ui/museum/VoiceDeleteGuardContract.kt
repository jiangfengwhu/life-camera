package com.lifecamera.app.ui.museum

import com.lifecamera.app.audio.HapticCue

/**
 * 语音留声防误删二段确认状态（纯 Kotlin，供 UI 与 JVM 单测共用）。
 */
enum class VoiceDeleteGuardState {
    /** 常态：首次点击删除/重录微键不会直接清空录音，而是进入 3000ms 待确认武装态。 */
    IDLE,

    /** 待确认武装态：3000ms 内再次点击同一展品的删除/重录微键才真正执行删除。 */
    ARMED_CONFIRM,
}

/**
 * 语音留声防误删状态快照（不可变值对象）。
 */
data class VoiceDeleteGuardSnapshot(
    val state: VoiceDeleteGuardState = VoiceDeleteGuardState.IDLE,
    val armedAtMs: Long? = null,
    val recordId: String? = null,
)

/**
 * 点击删除/重录微键后的状态转移与触觉决策结果。
 */
data class VoiceDeleteTapResult(
    val nextSnapshot: VoiceDeleteGuardSnapshot,
    val shouldExecuteDelete: Boolean,
    val hapticCue: HapticCue,
)

/**
 * R118 录音防误删二段确认纯 Kotlin 状态机契约（对应 Suggestion #8）：
 * - 首次点击删除/重录微键进入 [VoiceDeleteGuardState.ARMED_CONFIRM]（有效期 [CONFIRM_WINDOW_MS] = `3000ms`），
 *   伴随轻触觉 [HapticCue.TICK] 与克制暖赤陶红高亮提示「再点确认」；
 * - 在 `3000ms` 内再次点击同一展品的删除键才真正执行删除，并触发 [HapticCue.CONFIRM] 且立即回落 [VoiceDeleteGuardState.IDLE]；
 * - 超时未点、切卡、翻回正面或无语音时自动回落 [VoiceDeleteGuardState.IDLE]，彻底杜绝单次误触清空珍贵留声。
 */
object VoiceDeleteGuardContract {
    const val CONFIRM_WINDOW_MS: Long = 3_000L

    // 克制暖赤陶红武装态视觉规格（纯常量契约，零高度变更，100% 遵循 R109 锁高）
    const val ARMED_KEYCAP_TOP_ARGB: Long = 0xFFD95338L
    const val ARMED_KEYCAP_BOTTOM_ARGB: Long = 0xFFA63420L
    const val ARMED_RING_COLOR_ARGB: Long = 0xFFE35A3EL
    const val ARMED_ICON_TINT_ARGB: Long = 0xFFFFF5EEL
    const val ARMED_WINDOW_LABEL_ARGB: Long = 0xFFF28B72L
    const val ARMED_RING_STROKE_DP: Float = 1.25f
    const val ARMED_RING_PULSE_ALPHA_MIN: Float = 0.42f
    const val ARMED_RING_PULSE_ALPHA_MAX: Float = 0.92f
    const val ARMED_RING_REDUCED_MOTION_ALPHA: Float = 0.78f
    const val ARMED_PULSE_HALF_DURATION_MS: Int = 560

    const val IDLE_CONTENT_DESCRIPTION: String = "重新录制"
    const val ARMED_CONTENT_DESCRIPTION: String = "再点确认删除录音"
    const val ARMED_WINDOW_HINT_TEXT: String = "再点确认"
    const val ARMED_TOAST_MESSAGE: String = "再点一次确认删除录音"

    /**
     * 解析当前快照在给定展品 ID 与时间戳下的有效状态（超时或切卡自动视为 [VoiceDeleteGuardState.IDLE]）。
     */
    fun resolveEffectiveState(
        current: VoiceDeleteGuardSnapshot,
        activeRecordId: String,
        nowMs: Long,
    ): VoiceDeleteGuardState {
        if (current.state != VoiceDeleteGuardState.ARMED_CONFIRM) return VoiceDeleteGuardState.IDLE
        if (current.recordId != activeRecordId) return VoiceDeleteGuardState.IDLE
        val armedAt = current.armedAtMs ?: return VoiceDeleteGuardState.IDLE
        val elapsed = nowMs - armedAt
        return if (elapsed in 0L..CONFIRM_WINDOW_MS) {
            VoiceDeleteGuardState.ARMED_CONFIRM
        } else {
            VoiceDeleteGuardState.IDLE
        }
    }

    /**
     * 计算剩余确认窗口毫秒数；非武装态、切卡或已超时严格返回 `0L`。
     */
    fun remainingConfirmWindowMs(
        current: VoiceDeleteGuardSnapshot,
        activeRecordId: String,
        nowMs: Long,
    ): Long {
        if (resolveEffectiveState(current, activeRecordId, nowMs) != VoiceDeleteGuardState.ARMED_CONFIRM) {
            return 0L
        }
        val armedAt = current.armedAtMs ?: return 0L
        return (CONFIRM_WINDOW_MS - (nowMs - armedAt)).coerceAtLeast(0L)
    }

    /**
     * 处理删除/重录微键的一次点击事件：
     * - 若当前已处于同一展品且在 3000ms 窗口内的 [VoiceDeleteGuardState.ARMED_CONFIRM]：
     *   确认删除（`shouldExecuteDelete = true`、`hapticCue = HapticCue.CONFIRM`）并复位 [VoiceDeleteGuardState.IDLE]；
     * - 否则（常态 / 已超时 / 切卡后首次点击）：
     *   进入 [VoiceDeleteGuardState.ARMED_CONFIRM]（`shouldExecuteDelete = false`、`hapticCue = HapticCue.TICK`）。
     */
    fun onDeleteKeyTapped(
        current: VoiceDeleteGuardSnapshot,
        recordId: String,
        nowMs: Long,
    ): VoiceDeleteTapResult {
        val isStillArmed = resolveEffectiveState(
            current = current,
            activeRecordId = recordId,
            nowMs = nowMs,
        ) == VoiceDeleteGuardState.ARMED_CONFIRM

        return if (isStillArmed) {
            VoiceDeleteTapResult(
                nextSnapshot = reset(),
                shouldExecuteDelete = true,
                hapticCue = HapticCue.CONFIRM,
            )
        } else {
            VoiceDeleteTapResult(
                nextSnapshot = VoiceDeleteGuardSnapshot(
                    state = VoiceDeleteGuardState.ARMED_CONFIRM,
                    armedAtMs = nowMs,
                    recordId = recordId,
                ),
                shouldExecuteDelete = false,
                hapticCue = HapticCue.TICK,
            )
        }
    }

    /**
     * 立即复位为常态 [VoiceDeleteGuardState.IDLE]（供超时、切卡、翻面或删除完成后调用）。
     */
    fun reset(): VoiceDeleteGuardSnapshot = VoiceDeleteGuardSnapshot()

    /**
     * 解析按钮无障碍语义文案。
     */
    fun resolveContentDescription(isArmed: Boolean): String =
        if (isArmed) ARMED_CONTENT_DESCRIPTION else IDLE_CONTENT_DESCRIPTION
}

/**
 * 详情页正面只读态相邻明信片切换可用性快照。
 */
data class AdjacentExhibitAvailability(
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    val previousIndex: Int?,
    val nextIndex: Int?,
) {
    val hasAnyAdjacent: Boolean get() = hasPrevious || hasNext
}

/**
 * R118 详情页相邻明信片切换门控契约（对应 Suggestion #1）：
 * - 仅在正面只读态（非背面、非翻面拖拽中、非编辑态、非手账态、非晒图预览态、非放回动画中、非录音中）启用；
 * - 若调用方未传入显式 `hasPreviousExhibit`/`hasNextExhibit` 且当前仅 1 张展品，UI 零额外占位、保持原样简洁；
 * - 若调用方显式传入 `false`，严格遵循调用方关闭对应方向入口。
 */
object DetailAdjacentNavigationContract {
    const val EDGE_BUTTON_SIZE_DP: Float = 36f
    const val EDGE_BUTTON_HORIZONTAL_MARGIN_DP: Float = 10f
    const val PREVIOUS_CONTENT_DESCRIPTION: String = "上一张明信片"
    const val NEXT_CONTENT_DESCRIPTION: String = "下一张明信片"

    fun resolveAvailability(
        currentIndex: Int,
        totalCount: Int,
        hasPreviousOverride: Boolean? = null,
        hasNextOverride: Boolean? = null,
    ): AdjacentExhibitAvailability {
        val safeTotal = totalCount.coerceAtLeast(0)
        val validCurrent = currentIndex in 0 until safeTotal
        val computedPrev = validCurrent && currentIndex > 0
        val computedNext = validCurrent && currentIndex < safeTotal - 1

        val hasPrev = hasPreviousOverride ?: computedPrev
        val hasNext = hasNextOverride ?: computedNext

        return AdjacentExhibitAvailability(
            hasPrevious = hasPrev,
            hasNext = hasNext,
            previousIndex = if (hasPrev && validCurrent && currentIndex > 0) currentIndex - 1 else null,
            nextIndex = if (hasNext && validCurrent && currentIndex < safeTotal - 1) currentIndex + 1 else null,
        )
    }

    fun canShowAdjacentControls(
        isShowingBackFace: Boolean,
        isFlipDragging: Boolean,
        isBackEditing: Boolean,
        isJournalEditing: Boolean,
        isSharePreviewOpen: Boolean,
        isReturningToRack: Boolean,
        isRecording: Boolean,
        availability: AdjacentExhibitAvailability,
    ): Boolean {
        if (!availability.hasAnyAdjacent) return false
        return !isShowingBackFace &&
            !isFlipDragging &&
            !isBackEditing &&
            !isJournalEditing &&
            !isSharePreviewOpen &&
            !isReturningToRack &&
            !isRecording
    }
}

/**
 * R118 配置变更草稿与翻面态持久化辅助契约（对应 Suggestion #24）：
 * - 配合 `rememberSaveable(activeRecord.id)` 在旋转/分屏/进程重建后首帧无缝恢复翻面角与未保存编辑草稿。
 */
object DetailDraftPersistenceContract {
    const val FRONT_FACE_ANGLE_DEG: Float = 0f
    const val BACK_FACE_ANGLE_DEG: Float = 180f

    fun resolveInitialFlipAngleDeg(isFlippedToBack: Boolean): Float =
        if (isFlippedToBack) BACK_FACE_ANGLE_DEG else FRONT_FACE_ANGLE_DEG

    fun hasUnsavedDraftChanges(
        recordNote: String,
        recordLocation: String,
        storyDraft: String,
        locationDraft: String,
    ): Boolean = storyDraft != recordNote || locationDraft != recordLocation
}

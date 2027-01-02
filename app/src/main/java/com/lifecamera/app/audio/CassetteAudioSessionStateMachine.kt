package com.lifecamera.app.audio

/**
 * 磁带机音频焦点占用模式：
 * - [PLAYBACK]：播放明信片背面留声，申请 `AUDIOFOCUS_GAIN_TRANSIENT`（短时播放，允许背景音乐暂停并在释放后恢复）；
 * - [RECORDING]：录制明信片留声，申请 `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`（短时独占，抑制系统提示音干扰录音）。
 */
enum class CassetteAudioFocusMode {
    NONE,
    PLAYBACK,
    RECORDING,
}

/**
 * 与 `AudioManager.AUDIOFOCUS_*` 一一对应的纯 Kotlin 焦点变化事件，便于 JVM 单元测试确定性驱动。
 */
enum class CassetteAudioFocusChange {
    GAIN,
    LOSS,
    LOSS_TRANSIENT,
    LOSS_TRANSIENT_CAN_DUCK,
}

/**
 * 焦点变化或外放静音事件经状态机裁决后输出的控制指令。
 */
enum class CassetteAudioSessionDirective {
    NONE,
    PAUSE_PLAYBACK_AND_ABANDON_FOCUS,
    PAUSE_PLAYBACK_KEEP_FOCUS,
    RESUME_PLAYBACK,
    PAUSE_RECORDING_AND_ABANDON_FOCUS,
    PAUSE_RECORDING_KEEP_FOCUS,
    ABANDON_FOCUS_ONLY,
}

/**
 * 磁带机录制/播放运行时阶段（纯 Kotlin 状态机契约）。
 */
enum class CassetteAudioSessionMode {
    IDLE,
    PLAYING,
    PLAYBACK_PAUSED,
    RECORDING,
    RECORDING_PAUSED,
}

/**
 * 纯 Kotlin 有效录音时长累计器：
 * - 仅累计真正处于采集态（`RECORDING`）的时间段，自动扣除所有暂停（`RECORDING_PAUSED`）区间；
 * - 防御时钟回跳（负增量钳位为 0）与重复暂停/重复续录幂等保护；
 * - 在停录（包括暂停态直接停录）时冻结并保留最终有效录音时长。
 */
class CassetteRecordingDurationTracker {
    private var accumulatedMs: Long = 0L
    private var activeSegmentStartMs: Long? = null

    var isTracking: Boolean = false
        private set

    var isPaused: Boolean = false
        private set

    var lastFinalDurationMs: Long = 0L
        private set

    fun start(nowMs: Long) {
        accumulatedMs = 0L
        activeSegmentStartMs = nowMs
        isTracking = true
        isPaused = false
    }

    fun pause(nowMs: Long): Boolean {
        if (!isTracking || isPaused) return false
        val startMs = activeSegmentStartMs
        if (startMs != null) {
            accumulatedMs += (nowMs - startMs).coerceAtLeast(0L)
        }
        activeSegmentStartMs = null
        isPaused = true
        return true
    }

    fun resume(nowMs: Long): Boolean {
        if (!isTracking || !isPaused) return false
        activeSegmentStartMs = nowMs
        isPaused = false
        return true
    }

    fun currentDurationMs(nowMs: Long): Long {
        if (!isTracking) return 0L
        val runningSegmentMs = if (!isPaused) {
            val startMs = activeSegmentStartMs
            if (startMs != null) (nowMs - startMs).coerceAtLeast(0L) else 0L
        } else {
            0L
        }
        return accumulatedMs + runningSegmentMs
    }

    fun stop(nowMs: Long): Long {
        if (!isTracking) return lastFinalDurationMs
        val total = currentDurationMs(nowMs)
        accumulatedMs = 0L
        activeSegmentStartMs = null
        isTracking = false
        isPaused = false
        lastFinalDurationMs = total
        return total
    }

    fun reset() {
        accumulatedMs = 0L
        activeSegmentStartMs = null
        isTracking = false
        isPaused = false
    }
}

/**
 * 磁带机音频焦点与录音暂停/续录纯 Kotlin 状态机契约：
 * - 统一仲裁播放/录音焦点申请与释放、焦点丢失暂停、耳机拔出（`ACTION_AUDIO_BECOMING_NOISY`）隐私保护暂停；
 * - 内部协同 [CassetteRecordingDurationTracker] 精确累计扣除暂停区间后的有效录音时长；
 * - 零 Android 框架依赖，可在纯 JVM 单元测试中 100% 确定性验证所有状态迁移。
 */
class CassetteAudioSessionStateMachine {
    private val durationTracker = CassetteRecordingDurationTracker()

    var sessionMode: CassetteAudioSessionMode = CassetteAudioSessionMode.IDLE
        private set

    var heldFocusMode: CassetteAudioFocusMode = CassetteAudioFocusMode.NONE
        private set

    var pausedByTransientFocusLoss: Boolean = false
        private set

    var noisyReceiverActive: Boolean = false
        private set

    val isRecording: Boolean
        get() = sessionMode == CassetteAudioSessionMode.RECORDING ||
            sessionMode == CassetteAudioSessionMode.RECORDING_PAUSED

    val isRecordingPaused: Boolean
        get() = sessionMode == CassetteAudioSessionMode.RECORDING_PAUSED

    val isPlaying: Boolean
        get() = sessionMode == CassetteAudioSessionMode.PLAYING

    val isPlaybackPaused: Boolean
        get() = sessionMode == CassetteAudioSessionMode.PLAYBACK_PAUSED

    val hasAudioFocus: Boolean
        get() = heldFocusMode != CassetteAudioFocusMode.NONE

    val lastRecordedDurationMs: Long
        get() = durationTracker.lastFinalDurationMs

    fun onFocusGranted(mode: CassetteAudioFocusMode) {
        if (mode != CassetteAudioFocusMode.NONE) {
            heldFocusMode = mode
        }
    }

    fun onFocusAbandoned() {
        heldFocusMode = CassetteAudioFocusMode.NONE
        pausedByTransientFocusLoss = false
    }

    fun onPlaybackStarted() {
        sessionMode = CassetteAudioSessionMode.PLAYING
        pausedByTransientFocusLoss = false
        noisyReceiverActive = true
    }

    fun onPlaybackPausedByUser(): Boolean {
        if (sessionMode != CassetteAudioSessionMode.PLAYING) return false
        sessionMode = CassetteAudioSessionMode.PLAYBACK_PAUSED
        pausedByTransientFocusLoss = false
        noisyReceiverActive = false
        return true
    }

    fun onPlaybackCompletedOrStopped() {
        if (sessionMode == CassetteAudioSessionMode.PLAYING ||
            sessionMode == CassetteAudioSessionMode.PLAYBACK_PAUSED
        ) {
            sessionMode = CassetteAudioSessionMode.IDLE
        }
        pausedByTransientFocusLoss = false
        noisyReceiverActive = false
    }

    fun onRecordingStarted(nowMs: Long) {
        sessionMode = CassetteAudioSessionMode.RECORDING
        pausedByTransientFocusLoss = false
        noisyReceiverActive = false
        durationTracker.start(nowMs)
    }

    fun onRecordingPausedByUser(nowMs: Long): Boolean {
        if (sessionMode != CassetteAudioSessionMode.RECORDING) return false
        if (!durationTracker.pause(nowMs)) return false
        sessionMode = CassetteAudioSessionMode.RECORDING_PAUSED
        pausedByTransientFocusLoss = false
        return true
    }

    fun onRecordingResumed(nowMs: Long): Boolean {
        if (sessionMode != CassetteAudioSessionMode.RECORDING_PAUSED) return false
        if (!durationTracker.resume(nowMs)) return false
        sessionMode = CassetteAudioSessionMode.RECORDING
        pausedByTransientFocusLoss = false
        return true
    }

    fun onRecordingStopped(nowMs: Long): Long {
        val total = if (durationTracker.isTracking) durationTracker.stop(nowMs) else 0L
        if (sessionMode == CassetteAudioSessionMode.RECORDING ||
            sessionMode == CassetteAudioSessionMode.RECORDING_PAUSED
        ) {
            sessionMode = CassetteAudioSessionMode.IDLE
        }
        pausedByTransientFocusLoss = false
        return total
    }

    fun currentRecordingDurationMs(nowMs: Long): Long = durationTracker.currentDurationMs(nowMs)

    /**
     * 响应系统 `OnAudioFocusChangeListener` 回调，返回控制器应执行的原子动作。
     */
    fun onAudioFocusChange(
        change: CassetteAudioFocusChange,
        nowMs: Long,
    ): CassetteAudioSessionDirective {
        return when (change) {
            CassetteAudioFocusChange.LOSS -> {
                pausedByTransientFocusLoss = false
                noisyReceiverActive = false
                when (sessionMode) {
                    CassetteAudioSessionMode.PLAYING -> {
                        sessionMode = CassetteAudioSessionMode.PLAYBACK_PAUSED
                        CassetteAudioSessionDirective.PAUSE_PLAYBACK_AND_ABANDON_FOCUS
                    }
                    CassetteAudioSessionMode.RECORDING -> {
                        durationTracker.pause(nowMs)
                        sessionMode = CassetteAudioSessionMode.RECORDING_PAUSED
                        CassetteAudioSessionDirective.PAUSE_RECORDING_AND_ABANDON_FOCUS
                    }
                    else -> {
                        if (hasAudioFocus) {
                            CassetteAudioSessionDirective.ABANDON_FOCUS_ONLY
                        } else {
                            CassetteAudioSessionDirective.NONE
                        }
                    }
                }
            }

            CassetteAudioFocusChange.LOSS_TRANSIENT,
            CassetteAudioFocusChange.LOSS_TRANSIENT_CAN_DUCK,
            -> {
                when (sessionMode) {
                    CassetteAudioSessionMode.PLAYING -> {
                        sessionMode = CassetteAudioSessionMode.PLAYBACK_PAUSED
                        pausedByTransientFocusLoss = true
                        noisyReceiverActive = false
                        CassetteAudioSessionDirective.PAUSE_PLAYBACK_KEEP_FOCUS
                    }
                    CassetteAudioSessionMode.RECORDING -> {
                        // 录音遇到短时焦点丢失（如来电）立即安全暂停，且后续恢复焦点不自动续录以保护隐私
                        durationTracker.pause(nowMs)
                        sessionMode = CassetteAudioSessionMode.RECORDING_PAUSED
                        pausedByTransientFocusLoss = false
                        CassetteAudioSessionDirective.PAUSE_RECORDING_KEEP_FOCUS
                    }
                    else -> CassetteAudioSessionDirective.NONE
                }
            }

            CassetteAudioFocusChange.GAIN -> {
                if (sessionMode == CassetteAudioSessionMode.PLAYBACK_PAUSED && pausedByTransientFocusLoss) {
                    sessionMode = CassetteAudioSessionMode.PLAYING
                    pausedByTransientFocusLoss = false
                    noisyReceiverActive = true
                    CassetteAudioSessionDirective.RESUME_PLAYBACK
                } else {
                    CassetteAudioSessionDirective.NONE
                }
            }
        }
    }

    /**
     * 响应系统 `ACTION_AUDIO_BECOMING_NOISY`（如耳机拔出/蓝牙断开），仅在外放播放时自动暂停保护隐私。
     */
    fun onAudioBecomingNoisy(): CassetteAudioSessionDirective {
        if (sessionMode != CassetteAudioSessionMode.PLAYING) {
            return CassetteAudioSessionDirective.NONE
        }
        sessionMode = CassetteAudioSessionMode.PLAYBACK_PAUSED
        pausedByTransientFocusLoss = false
        noisyReceiverActive = false
        return CassetteAudioSessionDirective.PAUSE_PLAYBACK_AND_ABANDON_FOCUS
    }

    fun onReleaseAll(nowMs: Long) {
        if (durationTracker.isTracking) {
            durationTracker.stop(nowMs)
        } else {
            durationTracker.reset()
        }
        sessionMode = CassetteAudioSessionMode.IDLE
        heldFocusMode = CassetteAudioFocusMode.NONE
        pausedByTransientFocusLoss = false
        noisyReceiverActive = false
    }
}

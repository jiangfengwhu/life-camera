package com.lifecamera.app.ui.tactile

/**
 * 系统响铃模式枚举（纯 Kotlin 抽象，解耦 Android `AudioManager` 常量以支持 JVM 单测）。
 */
enum class SystemRingerMode {
    NORMAL,
    VIBRATE,
    SILENT,
}

/**
 * 系统音频与触觉环境轻量快照。
 */
data class AudioEnvironmentSnapshot(
    val ringerMode: SystemRingerMode = SystemRingerMode.NORMAL,
    val isDndBlockingSounds: Boolean = false,
    val isMusicActive: Boolean = false,
    val isInCommunicationCall: Boolean = false,
    val mediaVolumeFraction: Float = 1f,
    val hapticsEnabledBySystem: Boolean = true,
)

/**
 * 机械声景与多段触觉的分发决策结果。
 */
data class TactileDispatchPolicy(
    val playMechanicalSound: Boolean,
    val soundGainMultiplier: Float,
    val playHaptics: Boolean,
    val suppressReason: String?,
)

/**
 * 面向事件级别（关键实体确认 vs 非关键微交互）的统一声学与触觉礼貌裁决快照。
 * 由 [AudioModeRespectContract.resolveEventPoliteness] 作为全站唯一权威规则输出，
 * 供 [UnifiedTactileAndAcousticChoreographyContract] 等上层编排契约直接委托复用，消除策略冲突。
 */
data class EventPolitenessResolution(
    val allowAudio: Boolean,
    val audioGainMultiplier: Float,
    val allowHaptic: Boolean,
    val hapticPolitenessScale: Float,
    val suppressReason: String?,
)

/**
 * 声景与触觉系统的唯一权威声学礼貌与路由契约（纯 Kotlin，零 Android 硬件依赖）：
 * - **音频单一权威规则（USAGE_MEDIA）**：
 *   1. 通话/语音态（`isInCommunicationCall == true`）：100% 静默音频与触觉；
 *   2. 媒体音量为 0（`mediaVolumeFraction <= MIN_AUDIBLE_MEDIA_VOLUME`）：100% 静默音频；
 *   3. 只要媒体音量 > 0 且未处于通话中，无论系统处于常规、震动、静音或勿扰模式，均按硬件 `STREAM_MUSIC` 媒体音量
 *      正常播放清晰机械声景（不再叠加二次软件衰减，尊重用户真机实测体验）；后台音乐活跃时柔和衰减至 `0.42f` 共处，
 *      绝不抢占独占音频焦点；
 * - **触觉单一权威规则**：
 *   1. 通话态或系统触觉开关关闭（`!hapticsEnabledBySystem`）：100% 静默触觉；
 *   2. 系统静音模式（`SILENT`）或勿扰模式（`isDndBlockingSounds`）：关闭全部非关键事件震动，仅关键实体确认
 *      （`isCriticalHaptic == true`）保留极克制确认微触觉；
 *   3. 震动模式（`VIBRATE`）：保留克制物理触觉（`VIBRATE_MODE_HAPTIC_SCALE`）；
 * - 全面防御 `NaN`、`Infinity` 与越界音量参数。
 */
object AudioModeRespectContract {

    /** 低于或等于此阈值的媒体音量视为静音，严格跳过机械音频播放。 */
    const val MIN_AUDIBLE_MEDIA_VOLUME = 0.001f

    /** 后台播放音乐或播客时的机械声景柔声衰减系数（绝不抢占独占音频焦点）。 */
    const val MUSIC_COEXIST_GAIN_MULTIPLIER = 0.42f

    /** 后台音乐共处时的最小可感知柔声下限。 */
    const val MUSIC_COEXIST_GAIN_MIN = 0.08f

    /** 常规交互模式下机械声景增益钳位下限（清晰基准增益，避免硬件音量外二次衰减）。 */
    const val NORMAL_GAIN_MIN = 0.65f

    /** 常规交互模式下机械声景增益钳位上限。 */
    const val NORMAL_GAIN_MAX = 1.0f

    /** 震动模式下的克制物理触觉强度缩放系数。 */
    const val VIBRATE_MODE_HAPTIC_SCALE = 0.78f

    /** 静音/勿扰模式下关键实体确认的极克制触觉强度缩放系数。 */
    const val SILENT_CRITICAL_HAPTIC_SCALE = 0.52f

    /** 高频交互热路径下的环境快照节流刷新间隔（ms），避免 120Hz 滚轮拖拽频繁跨进程 IPC。 */
    const val ENVIRONMENT_REFRESH_INTERVAL_MS = 350L

    const val REASON_COMMUNICATION_CALL = "communication_call"
    const val REASON_DND_BLOCKING = "dnd_blocking"
    const val REASON_SILENT_MODE = "silent_mode"
    const val REASON_VIBRATE_MODE = "vibrate_mode"
    const val REASON_MEDIA_VOLUME_MUTED = "media_volume_muted"

    /**
     * 根据系统环境快照解析机械声景与触觉的基础分发策略（兼容旧调用方）。
     */
    fun resolveTactilePolicy(env: AudioEnvironmentSnapshot): TactileDispatchPolicy {
        val playHaptics = env.hapticsEnabledBySystem && !env.isInCommunicationCall

        if (env.isInCommunicationCall) {
            return TactileDispatchPolicy(
                playMechanicalSound = false,
                soundGainMultiplier = 0f,
                playHaptics = false,
                suppressReason = REASON_COMMUNICATION_CALL,
            )
        }

        val safeMediaVolume = sanitizeVolumeFraction(env.mediaVolumeFraction)
        if (safeMediaVolume <= MIN_AUDIBLE_MEDIA_VOLUME) {
            return TactileDispatchPolicy(
                playMechanicalSound = false,
                soundGainMultiplier = 0f,
                playHaptics = playHaptics,
                suppressReason = REASON_MEDIA_VOLUME_MUTED,
            )
        }

        // 在 USAGE_MEDIA 通道下硬件 STREAM_MUSIC 已负责实际响度控制，
        // 软件侧直接给出清晰基准增益（1.0f），不再叠加 mediaVolumeFraction 二次衰减。
        val normalGain = NORMAL_GAIN_MAX

        if (env.isMusicActive) {
            val duckedGain = (normalGain * MUSIC_COEXIST_GAIN_MULTIPLIER)
                .coerceIn(MUSIC_COEXIST_GAIN_MIN, MUSIC_COEXIST_GAIN_MULTIPLIER)
            return TactileDispatchPolicy(
                playMechanicalSound = true,
                soundGainMultiplier = duckedGain,
                playHaptics = playHaptics,
                suppressReason = null,
            )
        }

        return TactileDispatchPolicy(
            playMechanicalSound = true,
            soundGainMultiplier = normalGain,
            playHaptics = playHaptics,
            suppressReason = null,
        )
    }

    /**
     * 统一事件级声学与触觉礼貌裁决（全站唯一权威规则）：
     * - 音频裁决 100% 与 [resolveTactilePolicy] 保持一致；
     * - 触觉裁决在静音/勿扰模式下仅放行 [isCriticalHaptic] 关键确认并按 [SILENT_CRITICAL_HAPTIC_SCALE] 克制收敛。
     */
    fun resolveEventPoliteness(
        env: AudioEnvironmentSnapshot,
        isCriticalHaptic: Boolean,
        soundEnabledByApp: Boolean = true,
        hapticsEnabledByApp: Boolean = true,
    ): EventPolitenessResolution {
        val base = resolveTactilePolicy(env)
        if (env.isInCommunicationCall) {
            return EventPolitenessResolution(
                allowAudio = false,
                audioGainMultiplier = 0f,
                allowHaptic = false,
                hapticPolitenessScale = 0f,
                suppressReason = REASON_COMMUNICATION_CALL,
            )
        }

        val allowAudio = soundEnabledByApp && base.playMechanicalSound && base.soundGainMultiplier > 0f
        val audioGainMultiplier = if (allowAudio) base.soundGainMultiplier else 0f

        val canHardwareHaptic = hapticsEnabledByApp && base.playHaptics
        val allowHaptic = when {
            !canHardwareHaptic -> false
            env.ringerMode == SystemRingerMode.SILENT -> isCriticalHaptic
            env.isDndBlockingSounds -> isCriticalHaptic
            else -> true
        }
        val hapticPolitenessScale = when {
            !allowHaptic -> 0f
            env.ringerMode == SystemRingerMode.SILENT || env.isDndBlockingSounds -> SILENT_CRITICAL_HAPTIC_SCALE
            env.ringerMode == SystemRingerMode.VIBRATE -> VIBRATE_MODE_HAPTIC_SCALE
            else -> 1.0f
        }

        val suppressReason = when {
            !allowAudio && base.suppressReason != null -> base.suppressReason
            !allowHaptic && env.isDndBlockingSounds -> REASON_DND_BLOCKING
            !allowHaptic && env.ringerMode == SystemRingerMode.SILENT -> REASON_SILENT_MODE
            else -> null
        }

        return EventPolitenessResolution(
            allowAudio = allowAudio,
            audioGainMultiplier = audioGainMultiplier,
            allowHaptic = allowHaptic,
            hapticPolitenessScale = hapticPolitenessScale,
            suppressReason = suppressReason,
        )
    }

    /**
     * 将既有速度映射响度与系统礼貌增益相乘并安全钳位至 `[0f, 1f]`，防御 `NaN`/`Infinity`/负值。
     */
    fun computeVelocityGainScale(baseGain: Float, policyGain: Float): Float {
        if (!baseGain.isFinite() || !policyGain.isFinite()) return 0f
        val safeBase = baseGain.coerceIn(0f, 1f)
        val safePolicy = policyGain.coerceIn(0f, 1f)
        val combined = safeBase * safePolicy
        return if (combined.isFinite()) combined.coerceIn(0f, 1f) else 0f
    }

    /**
     * 判断节流窗口是否到期，控制跨进程系统服务查询频率。
     */
    fun shouldRefreshSnapshot(
        nowMs: Long,
        lastRefreshMs: Long,
        minIntervalMs: Long = ENVIRONMENT_REFRESH_INTERVAL_MS,
    ): Boolean {
        if (lastRefreshMs <= 0L) return true
        if (nowMs < lastRefreshMs) return true
        return (nowMs - lastRefreshMs) >= minIntervalMs.coerceAtLeast(0L)
    }

    private fun sanitizeVolumeFraction(raw: Float): Float {
        if (!raw.isFinite()) return 0f
        return raw.coerceIn(0f, 1f)
    }
}

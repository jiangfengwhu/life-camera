package com.lifecamera.app.ui.tactile

import kotlin.math.pow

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
 * 声景与触觉系统的声学礼貌与路由契约（纯 Kotlin，零 Android 硬件依赖）：
 * - 对标 iOS Camera / Halide Mark II / `(Not Boring) Camera` 对真实使用场景的礼貌与克制；
 * - 在静音、震动、免打扰、通话中或媒体音量为零时自动静默机械快门与滚轮声景，绝不抢占音频焦点；
 * - 在静音/震动/免打扰模式下温柔保留细腻微触觉（受系统触觉开关与通话态尊重约束）；
 * - 当后台正在播放音乐或播客且处于响铃态时，柔和衰减机械声景增益以实现不打断共处；
 * - 全面防御 `NaN`、`Infinity` 与越界音量参数。
 */
object AudioModeRespectContract {

    /** 低于或等于此阈值的媒体音量视为静音，严格跳过机械音频播放。 */
    const val MIN_AUDIBLE_MEDIA_VOLUME = 0.001f

    /** 后台播放音乐或播客时的机械声景柔声衰减系数（绝不抢占独占音频焦点）。 */
    const val MUSIC_COEXIST_GAIN_MULTIPLIER = 0.42f

    /** 后台音乐共处时的最小可感知柔声下限。 */
    const val MUSIC_COEXIST_GAIN_MIN = 0.08f

    /** 常规响铃模式下机械声景增益钳位下限。 */
    const val NORMAL_GAIN_MIN = 0.15f

    /** 常规响铃模式下机械声景增益钳位上限。 */
    const val NORMAL_GAIN_MAX = 1.0f

    /** 高频交互热路径下的环境快照节流刷新间隔（ms），避免 120Hz 滚轮拖拽频繁跨进程 IPC。 */
    const val ENVIRONMENT_REFRESH_INTERVAL_MS = 350L

    const val REASON_COMMUNICATION_CALL = "communication_call"
    const val REASON_DND_BLOCKING = "dnd_blocking"
    const val REASON_SILENT_MODE = "silent_mode"
    const val REASON_VIBRATE_MODE = "vibrate_mode"
    const val REASON_MEDIA_VOLUME_MUTED = "media_volume_muted"

    /**
     * 根据系统环境快照解析机械声景与触觉的分发策略。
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

        if (env.isDndBlockingSounds) {
            return TactileDispatchPolicy(
                playMechanicalSound = false,
                soundGainMultiplier = 0f,
                playHaptics = playHaptics,
                suppressReason = REASON_DND_BLOCKING,
            )
        }

        if (env.ringerMode == SystemRingerMode.SILENT) {
            return TactileDispatchPolicy(
                playMechanicalSound = false,
                soundGainMultiplier = 0f,
                playHaptics = playHaptics,
                suppressReason = REASON_SILENT_MODE,
            )
        }

        if (env.ringerMode == SystemRingerMode.VIBRATE) {
            return TactileDispatchPolicy(
                playMechanicalSound = false,
                soundGainMultiplier = 0f,
                playHaptics = playHaptics,
                suppressReason = REASON_VIBRATE_MODE,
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

        // 常规响铃模式：采用柔和感知响度曲线并钳位至 [0.15f, 1.0f]
        val perceptualCurve = safeMediaVolume.toDouble().pow(0.72).toFloat()
        val normalGain = (NORMAL_GAIN_MIN + (NORMAL_GAIN_MAX - NORMAL_GAIN_MIN) * perceptualCurve)
            .coerceIn(NORMAL_GAIN_MIN, NORMAL_GAIN_MAX)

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

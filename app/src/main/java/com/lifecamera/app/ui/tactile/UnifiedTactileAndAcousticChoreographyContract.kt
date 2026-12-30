package com.lifecamera.app.ui.tactile

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 触觉与机械声景的物理音频通道划分：
 * - [MECHANICAL_TRANSIENT]：快门、滚花拨盘、磁吸落位、翻卡与笔尖等瞬态机械声景通道（同通道防叠音破音）；
 * - [CHIME_RESONANCE]：像素针显影收束等温润共鸣提示音通道（与机械瞬态解耦，互不互相截断）。
 */
enum class TactileAcousticChannel {
    MECHANICAL_TRANSIENT,
    CHIME_RESONANCE,
}

/**
 * 全应用 8 类物理交互事件的统一触觉与声景语义表：
 * - 覆盖画廊 3D 翻卡、相机形态切换、机械快门释放、滚花拨盘微步进、双摄 PiP 磁吸落位、
 *   像素针显影收束、Paper 手账笔尖切换/撤销与暗房底片轻点；
 * - 携带明确优先级（[priority]，数值越大优先级越高）、通道归属（[channel]）、
 *   是否属于静音态唯一可保留克制确认触觉的关键物理动作（[isCriticalHaptic]）以及高频事件标识（[isHighFrequency]）。
 */
enum class TactileAcousticEvent(
    val priority: Int,
    val channel: TactileAcousticChannel,
    val isCriticalHaptic: Boolean,
    val isHighFrequency: Boolean,
    val baseCooldownMs: Long,
    val channelOverlapGuardMs: Long,
    val baseAudioGain: Float,
    val baseHapticIntensity: Float,
) {
    /** 1. 画廊 3D 翻卡落位（高频连续手势，低优先级，热降级下自动拉长冷却）。 */
    GALLERY_CARD_SETTLE(
        priority = 20,
        channel = TactileAcousticChannel.MECHANICAL_TRANSIENT,
        isCriticalHaptic = false,
        isHighFrequency = true,
        baseCooldownMs = 40L,
        channelOverlapGuardMs = 26L,
        baseAudioGain = 0.62f,
        baseHapticIntensity = 0.38f,
    ),

    /** 2. 相机形态展开/收起（Pico ↔ Pro 形态转换，中高优先级）。 */
    CAMERA_FORM_SHIFT(
        priority = 75,
        channel = TactileAcousticChannel.MECHANICAL_TRANSIENT,
        isCriticalHaptic = false,
        isHighFrequency = false,
        baseCooldownMs = 70L,
        channelOverlapGuardMs = 36L,
        baseAudioGain = 0.78f,
        baseHapticIntensity = 0.62f,
    ),

    /** 3. 机械快门释放（全应用最高优先级与关键物理触觉，永不被低优先级棘轮误吞）。 */
    SHUTTER_RELEASE(
        priority = 100,
        channel = TactileAcousticChannel.MECHANICAL_TRANSIENT,
        isCriticalHaptic = true,
        isHighFrequency = false,
        baseCooldownMs = 32L,
        channelOverlapGuardMs = 16L,
        baseAudioGain = 0.88f,
        baseHapticIntensity = 0.85f,
    ),

    /** 4. 滚花拨盘 1/3 EV / 变焦 / 对焦微步进棘轮（最高频连扫事件，最低优先级）。 */
    DIAL_MICRO_DETENT(
        priority = 10,
        channel = TactileAcousticChannel.MECHANICAL_TRANSIENT,
        isCriticalHaptic = false,
        isHighFrequency = true,
        baseCooldownMs = 22L,
        channelOverlapGuardMs = 20L,
        baseAudioGain = 0.72f,
        baseHapticIntensity = 0.48f,
    ),

    /** 5. 双摄 PiP 四角磁吸贴靠落位（中高优先级）。 */
    PIP_MAGNETIC_SNAP(
        priority = 70,
        channel = TactileAcousticChannel.MECHANICAL_TRANSIENT,
        isCriticalHaptic = false,
        isHighFrequency = false,
        baseCooldownMs = 55L,
        channelOverlapGuardMs = 30L,
        baseAudioGain = 0.76f,
        baseHapticIntensity = 0.64f,
    ),

    /** 6. 像素针显影收束落定（独立共鸣通道，不与机械瞬态互抢）。 */
    DEVELOP_COALESCE_LOCK(
        priority = 80,
        channel = TactileAcousticChannel.CHIME_RESONANCE,
        isCriticalHaptic = false,
        isHighFrequency = false,
        baseCooldownMs = 120L,
        channelOverlapGuardMs = 90L,
        baseAudioGain = 0.64f,
        baseHapticIntensity = 0.36f,
    ),

    /** 7. Paper 手账笔尖切换 / 贴纸 / 双指撤销轻触（中频操作）。 */
    PAPER_TOOL_CLICK(
        priority = 45,
        channel = TactileAcousticChannel.MECHANICAL_TRANSIENT,
        isCriticalHaptic = false,
        isHighFrequency = true,
        baseCooldownMs = 36L,
        channelOverlapGuardMs = 24L,
        baseAudioGain = 0.60f,
        baseHapticIntensity = 0.46f,
    ),

    /** 8. 暗房底片轻点 / 多选 / 抽屉锁扣（中频操作）。 */
    DARKROOM_FILM_TAP(
        priority = 40,
        channel = TactileAcousticChannel.MECHANICAL_TRANSIENT,
        isCriticalHaptic = false,
        isHighFrequency = true,
        baseCooldownMs = 42L,
        channelOverlapGuardMs = 26L,
        baseAudioGain = 0.66f,
        baseHapticIntensity = 0.48f,
    ),
}

/**
 * 系统静音礼貌、勿扰态、系统减弱动效与热降级环境规范快照（纯 Kotlin，零 Android 依赖）。
 */
data class SystemAudioPolitenessSpec(
    val ringerMode: SystemRingerMode = SystemRingerMode.NORMAL,
    val isDndActive: Boolean = false,
    val isReducedMotion: Boolean = false,
    val renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    val mediaVolumeFraction: Float = 1.0f,
    val isMusicActive: Boolean = false,
    val isInCommunicationCall: Boolean = false,
    val hapticsEnabledBySystem: Boolean = true,
    val soundEnabledByApp: Boolean = true,
    val hapticsEnabledByApp: Boolean = true,
) {
    companion object {
        /** 镜像 `AudioManager.RINGER_MODE_SILENT` 整数常量。 */
        const val RINGER_MODE_SILENT: Int = 0

        /** 镜像 `AudioManager.RINGER_MODE_VIBRATE` 整数常量。 */
        const val RINGER_MODE_VIBRATE: Int = 1

        /** 镜像 `AudioManager.RINGER_MODE_NORMAL` 整数常量。 */
        const val RINGER_MODE_NORMAL: Int = 2

        /** 将 Android `AudioManager.ringerMode` 安全映射为纯 Kotlin [SystemRingerMode]。 */
        fun ringerModeFromAndroid(rawMode: Int): SystemRingerMode = when (rawMode) {
            RINGER_MODE_SILENT -> SystemRingerMode.SILENT
            RINGER_MODE_VIBRATE -> SystemRingerMode.VIBRATE
            else -> SystemRingerMode.NORMAL
        }

        /** 从既有 [AudioEnvironmentSnapshot] 构建系统礼貌规范快照。 */
        fun fromAudioEnvironment(
            env: AudioEnvironmentSnapshot,
            isReducedMotion: Boolean = false,
            renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
            soundEnabledByApp: Boolean = true,
            hapticsEnabledByApp: Boolean = true,
        ): SystemAudioPolitenessSpec = SystemAudioPolitenessSpec(
            ringerMode = env.ringerMode,
            isDndActive = env.isDndBlockingSounds,
            isReducedMotion = isReducedMotion,
            renderTier = renderTier,
            mediaVolumeFraction = env.mediaVolumeFraction,
            isMusicActive = env.isMusicActive,
            isInCommunicationCall = env.isInCommunicationCall,
            hapticsEnabledBySystem = env.hapticsEnabledBySystem,
            soundEnabledByApp = soundEnabledByApp,
            hapticsEnabledByApp = hapticsEnabledByApp,
        )
    }
}

/**
 * 触觉与机械声景输出的零分配决策快照。
 */
data class TactileAcousticOutputPolicy(
    val allowAudio: Boolean,
    val audioGain: Float,
    val allowHaptic: Boolean,
    val hapticIntensity: Float,
    val minCooldownMs: Long,
    val suppressReason: String? = null,
)

/**
 * 手势/拨盘速度分桶后的声景增益与音高微调快照。
 */
data class VelocityAcousticProfile(
    val velocityNormalized: Float,
    val velocityBucket: Int,
    val gainMultiplier: Float,
    val pitchMultiplier: Float,
)

/**
 * 经过礼貌门控 + 优先级抢占 + 冷却防叠音限流后的最终分发决策。
 */
data class TactileAcousticDispatchDecision(
    val event: TactileAcousticEvent,
    val allowAudio: Boolean,
    val audioGain: Float,
    val pitchMultiplier: Float,
    val allowHaptic: Boolean,
    val hapticIntensity: Float,
    val velocityBucket: Int,
    val minCooldownMs: Long,
    val suppressedByCooldown: Boolean,
    val preemptedLowerPriority: Boolean,
    val suppressReason: String?,
) {
    val shouldEmitAnything: Boolean
        get() = allowAudio || allowHaptic
}

/**
 * 全链路触觉与机械声景全域协调、系统静音礼貌与热降级限流纯 Kotlin 契约：
 * - 统一管理 8 类物理交互事件的优先级、通道归属、静音礼貌门控、热降级冷却放大与速度分桶音高/增益；
 * - 严守礼貌铁律：
 *   1. `RINGER_MODE_SILENT` 下 100% 静音且关闭全部非关键事件震动（仅关键快门保留极克制确认微触觉）；
 *   2. `RINGER_MODE_VIBRATE` 下 100% 静音，仅保留克制物理触觉；
 *   3. 勿扰态下 100% 静音且关闭非关键事件震动；通话态下 100% 静音且 100% 关闭震动；
 *   4. `THERMAL_GUARD` 热降级下自动显著拉长高频拨盘/翻卡等事件冷却窗，防线性马达过热与主线程抖动；
 * - 速度映射音高严格收敛在 `[0.88f, 1.15f]`，全面防御 `NaN` / `Infinity` / 负速度 / 负时间戳。
 */
object UnifiedTactileAndAcousticChoreographyContract {

    /** 速度分桶总数（与预合成 PCM 分桶对齐，热路径零分配）。 */
    const val VELOCITY_BUCKET_COUNT: Int = 8

    /** 速度映射音高微调严格收敛下限。 */
    const val PITCH_MULTIPLIER_MIN: Float = 0.88f

    /** 速度映射音高微调严格收敛上限。 */
    const val PITCH_MULTIPLIER_MAX: Float = 1.15f

    /** 速度映射响度增益下限。 */
    const val VELOCITY_GAIN_MIN: Float = 0.45f

    /** 速度映射响度增益上限。 */
    const val VELOCITY_GAIN_MAX: Float = 1.0f

    /** 振动模式下的克制物理触觉强度缩放系数。 */
    const val VIBRATE_MODE_HAPTIC_SCALE: Float = 0.78f

    /** 静音/勿扰模式下关键快门释放的极克制确认触觉强度缩放系数。 */
    const val SILENT_CRITICAL_HAPTIC_SCALE: Float = 0.52f

    /** 系统减弱动效模式下的触觉柔化缩放系数。 */
    const val REDUCED_MOTION_HAPTIC_SCALE: Float = 0.74f

    /** 系统减弱动效模式下的高频冷却倍率。 */
    const val REDUCED_MOTION_HIGH_FREQ_COOLDOWN_MULTIPLIER: Float = 1.35f

    /** `BALANCED` 档位下高频事件冷却倍率。 */
    const val BALANCED_HIGH_FREQ_COOLDOWN_MULTIPLIER: Float = 1.45f

    /** `THERMAL_GUARD` 热降级下高频事件冷却倍率（防马达过热与主线程抖动）。 */
    const val THERMAL_GUARD_HIGH_FREQ_COOLDOWN_MULTIPLIER: Float = 2.60f

    /** `THERMAL_GUARD` 热降级下普通非关键事件冷却倍率。 */
    const val THERMAL_GUARD_NORMAL_COOLDOWN_MULTIPLIER: Float = 1.40f

    /** `BALANCED` 档位下非关键触觉衰减系数。 */
    const val BALANCED_HAPTIC_SCALE: Float = 0.86f

    /** `THERMAL_GUARD` 档位下非关键触觉衰减系数。 */
    const val THERMAL_GUARD_HAPTIC_SCALE: Float = 0.65f

    /** `THERMAL_GUARD` 档位下关键快门触觉保底系数（仍保持清晰实体回馈）。 */
    const val THERMAL_GUARD_CRITICAL_HAPTIC_SCALE: Float = 0.82f

    const val REASON_COMMUNICATION_CALL: String = AudioModeRespectContract.REASON_COMMUNICATION_CALL
    const val REASON_DND_ACTIVE: String = AudioModeRespectContract.REASON_DND_BLOCKING
    const val REASON_SILENT_MODE: String = AudioModeRespectContract.REASON_SILENT_MODE
    const val REASON_VIBRATE_MODE: String = AudioModeRespectContract.REASON_VIBRATE_MODE
    const val REASON_MEDIA_VOLUME_MUTED: String = AudioModeRespectContract.REASON_MEDIA_VOLUME_MUTED
    const val REASON_COOLDOWN_THROTTLED: String = "cooldown_throttled"
    const val REASON_CHANNEL_OVERLAP_GUARD: String = "channel_overlap_guard"
    const val REASON_INVALID_TIMESTAMP: String = "invalid_timestamp"

    /** 预分配的全静默策略快照池（热路径零分配复用）。 */
    private val SILENT_CALL_POLICIES: Array<TactileAcousticOutputPolicy> =
        Array(TactileAcousticEvent.entries.size) { index ->
            val event = TactileAcousticEvent.entries[index]
            TactileAcousticOutputPolicy(
                allowAudio = false,
                audioGain = 0f,
                allowHaptic = false,
                hapticIntensity = 0f,
                minCooldownMs = event.baseCooldownMs,
                suppressReason = REASON_COMMUNICATION_CALL,
            )
        }

    /** 预分配的静态速度分桶表，供热路径查询与零分配音高/增益计算。 */
    private val PRECOMPUTED_VELOCITY_PROFILES: Array<VelocityAcousticProfile> =
        Array(VELOCITY_BUCKET_COUNT) { idx ->
            val norm = idx.toFloat() / (VELOCITY_BUCKET_COUNT - 1).coerceAtLeast(1)
            buildVelocityProfile(norm)
        }

    /**
     * 安全清洗归一化速度输入至 `[0f, 1f]`，防御 `NaN` / `Infinity` / 负速度。
     */
    fun sanitizeVelocity(velocityNormalized: Float): Float {
        if (!velocityNormalized.isFinite() || velocityNormalized <= 0f) return 0f
        return velocityNormalized.coerceIn(0f, 1f)
    }

    /**
     * 依据归一化速度计算单调平滑的音量增益与音高微调：
     * - [VelocityAcousticProfile.pitchMultiplier] 严格收敛在 `[0.88f, 1.15f]`；
     * - [VelocityAcousticProfile.gainMultiplier] 严格收敛在 `[0.45f, 1.0f]`；
     * - `NaN` / `Infinity` / 负值安全回退至零速基线（`pitchMultiplier = 0.88f`, `gainMultiplier = 0.45f`）。
     */
    fun computeVelocityAcousticProfile(velocityNormalized: Float): VelocityAcousticProfile {
        val safeV = sanitizeVelocity(velocityNormalized)
        if (safeV == 0f) return PRECOMPUTED_VELOCITY_PROFILES[0]
        if (safeV == 1f) return PRECOMPUTED_VELOCITY_PROFILES[VELOCITY_BUCKET_COUNT - 1]
        return buildVelocityProfile(safeV)
    }

    /**
     * 零分配查询预计算速度分桶快照（直接复用启动期常量表）。
     */
    fun velocityProfileForBucket(bucketIndex: Int): VelocityAcousticProfile {
        val safeIdx = bucketIndex.coerceIn(0, VELOCITY_BUCKET_COUNT - 1)
        return PRECOMPUTED_VELOCITY_PROFILES[safeIdx]
    }

    /**
     * 计算指定事件在当前系统热降级与减弱动效下的有效冷却窗口（毫秒）。
     */
    fun computeEffectiveCooldownMs(
        event: TactileAcousticEvent,
        renderTier: CraftRenderTier,
        isReducedMotion: Boolean,
    ): Long {
        val thermalMultiplier = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> if (event.isHighFrequency) {
                BALANCED_HIGH_FREQ_COOLDOWN_MULTIPLIER
            } else {
                1.0f
            }
            CraftRenderTier.THERMAL_GUARD -> when {
                event.isHighFrequency -> THERMAL_GUARD_HIGH_FREQ_COOLDOWN_MULTIPLIER
                event.isCriticalHaptic -> 1.0f
                else -> THERMAL_GUARD_NORMAL_COOLDOWN_MULTIPLIER
            }
        }
        val motionMultiplier = if (isReducedMotion && event.isHighFrequency) {
            REDUCED_MOTION_HIGH_FREQ_COOLDOWN_MULTIPLIER
        } else {
            1.0f
        }
        return (event.baseCooldownMs * thermalMultiplier * motionMultiplier)
            .roundToInt()
            .toLong()
            .coerceAtLeast(event.baseCooldownMs)
    }

    /**
     * 依据事件类别与系统礼貌环境规范，评估触觉与声景的输出门控决策快照：
     * - 通话态：100% 静音且 100% 静默触觉（零分配复用常量快照）；
     * - `RINGER_MODE_SILENT` / 勿扰态：100% 静音且关闭全部非关键事件震动，仅 `SHUTTER_RELEASE` 保留克制确认触觉；
     * - `RINGER_MODE_VIBRATE`：100% 静音，仅保留克制物理触觉；
     * - `THERMAL_GUARD`：自动拉长高频拨盘/翻卡等事件冷却窗并柔化非关键触觉，防马达过热与主线程抖动；
     * - 全面防御 `NaN` / `Infinity` / 负音量等异常输入。
     */
    fun evaluateOutputPolicy(
        event: TactileAcousticEvent,
        spec: SystemAudioPolitenessSpec,
    ): TactileAcousticOutputPolicy {
        if (spec.isInCommunicationCall) {
            return SILENT_CALL_POLICIES[event.ordinal]
        }

        val minCooldownMs = computeEffectiveCooldownMs(
            event = event,
            renderTier = spec.renderTier,
            isReducedMotion = spec.isReducedMotion,
        )

        val baseAudioEnv = AudioEnvironmentSnapshot(
            ringerMode = spec.ringerMode,
            isDndBlockingSounds = spec.isDndActive,
            isMusicActive = spec.isMusicActive,
            isInCommunicationCall = false,
            mediaVolumeFraction = if (spec.mediaVolumeFraction.isFinite()) spec.mediaVolumeFraction else 0f,
            hapticsEnabledBySystem = spec.hapticsEnabledBySystem,
        )
        val audioDispatch = AudioModeRespectContract.resolveTactilePolicy(baseAudioEnv)

        val allowAudio = spec.soundEnabledByApp &&
            audioDispatch.playMechanicalSound &&
            spec.ringerMode == SystemRingerMode.NORMAL &&
            !spec.isDndActive

        val thermalAudioScale = when (spec.renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.94f
            CraftRenderTier.THERMAL_GUARD -> if (event.isHighFrequency) 0.80f else 0.92f
        }
        val audioGain = if (allowAudio) {
            val combined = AudioModeRespectContract.computeVelocityGainScale(
                baseGain = event.baseAudioGain * thermalAudioScale,
                policyGain = audioDispatch.soundGainMultiplier,
            )
            if (combined.isFinite()) combined.coerceIn(0f, 1f) else 0f
        } else {
            0f
        }
        val finalAllowAudio = allowAudio && audioGain > 0f

        val canHardwareHaptic = spec.hapticsEnabledByApp && spec.hapticsEnabledBySystem
        val allowHapticByPoliteness = when {
            !canHardwareHaptic -> false
            spec.ringerMode == SystemRingerMode.SILENT -> event.isCriticalHaptic
            spec.isDndActive -> event.isCriticalHaptic
            else -> true
        }

        val politenessHapticScale = when {
            spec.ringerMode == SystemRingerMode.SILENT || spec.isDndActive -> SILENT_CRITICAL_HAPTIC_SCALE
            spec.ringerMode == SystemRingerMode.VIBRATE -> VIBRATE_MODE_HAPTIC_SCALE
            else -> 1.0f
        }
        val thermalHapticScale = when (spec.renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> if (event.isCriticalHaptic) 0.94f else BALANCED_HAPTIC_SCALE
            CraftRenderTier.THERMAL_GUARD -> if (event.isCriticalHaptic) {
                THERMAL_GUARD_CRITICAL_HAPTIC_SCALE
            } else {
                THERMAL_GUARD_HAPTIC_SCALE
            }
        }
        val reducedMotionScale = if (spec.isReducedMotion) REDUCED_MOTION_HAPTIC_SCALE else 1.0f

        val hapticIntensity = if (allowHapticByPoliteness) {
            val raw = event.baseHapticIntensity * politenessHapticScale * thermalHapticScale * reducedMotionScale
            if (raw.isFinite()) raw.coerceIn(0.15f, 1f) else 0f
        } else {
            0f
        }
        val finalAllowHaptic = allowHapticByPoliteness && hapticIntensity > 0f

        val suppressReason = when {
            spec.isDndActive -> REASON_DND_ACTIVE
            spec.ringerMode == SystemRingerMode.SILENT -> REASON_SILENT_MODE
            spec.ringerMode == SystemRingerMode.VIBRATE -> REASON_VIBRATE_MODE
            !finalAllowAudio && audioDispatch.suppressReason != null -> audioDispatch.suppressReason
            else -> null
        }

        return TactileAcousticOutputPolicy(
            allowAudio = finalAllowAudio,
            audioGain = audioGain,
            allowHaptic = finalAllowHaptic,
            hapticIntensity = hapticIntensity,
            minCooldownMs = minCooldownMs,
            suppressReason = suppressReason,
        )
    }

    private fun buildVelocityProfile(safeVelocity: Float): VelocityAcousticProfile {
        val pitchCurve = safeVelocity.toDouble().pow(0.86).toFloat()
        val gainCurve = safeVelocity.toDouble().pow(0.75).toFloat()
        val pitchMultiplier = (
            PITCH_MULTIPLIER_MIN + (PITCH_MULTIPLIER_MAX - PITCH_MULTIPLIER_MIN) * pitchCurve
            ).coerceIn(PITCH_MULTIPLIER_MIN, PITCH_MULTIPLIER_MAX)
        val gainMultiplier = (
            VELOCITY_GAIN_MIN + (VELOCITY_GAIN_MAX - VELOCITY_GAIN_MIN) * gainCurve
            ).coerceIn(VELOCITY_GAIN_MIN, VELOCITY_GAIN_MAX)
        val bucket = (safeVelocity * (VELOCITY_BUCKET_COUNT - 1))
            .roundToInt()
            .coerceIn(0, VELOCITY_BUCKET_COUNT - 1)
        return VelocityAcousticProfile(
            velocityNormalized = safeVelocity,
            velocityBucket = bucket,
            gainMultiplier = gainMultiplier,
            pitchMultiplier = pitchMultiplier,
        )
    }
}

/**
 * 全域触觉与声景优先级抢占及防叠音限流器（纯 Kotlin 线程安全，热路径零集合/装箱分配）：
 * - 使用固定长度原始数组记录每类事件与每个物理通道的最近触发时间与优先级；
 * - 同类高频连击在 [TactileAcousticOutputPolicy.minCooldownMs] 内自动静默拦截，防马达打手与叠音破音；
 * - 同通道防叠音窗口内：低优先级或同优先级事件会被防叠音门控拦截，而严格更高优先级事件
 *   （例如 `SHUTTER_RELEASE` 相对 `DIAL_MICRO_DETENT`）可立即抢占放行，永不被低优先级棘轮误吞；
 * - 严格防御负时间戳（拒绝且不污染内部状态）与时钟回拨（自动重置窗口安全恢复）。
 */
class TactileAcousticRateLimiter {

    private val eventCount = TactileAcousticEvent.entries.size
    private val channelCount = TactileAcousticChannel.entries.size

    private val lastEventTimestampMs = LongArray(eventCount) { NEVER_EMITTED }
    private val lastChannelTimestampMs = LongArray(channelCount) { NEVER_EMITTED }
    private val lastChannelPriority = IntArray(channelCount) { Int.MIN_VALUE }

    /**
     * 综合系统静音礼貌门控、速度声景分桶与防叠音限流，输出最终分发决策。
     *
     * @param event 物理交互事件类别
     * @param nowMs 单调递增毫秒时间戳（负数视为非法输入直接拒绝）
     * @param spec 当前系统音频礼貌与热降级规范快照
     * @param velocityNormalized 归一化手势/拨盘速度 `[0f, 1f]`（自动防御 `NaN`/`Infinity`/负值）
     */
    @Synchronized
    fun evaluate(
        event: TactileAcousticEvent,
        nowMs: Long,
        spec: SystemAudioPolitenessSpec = SystemAudioPolitenessSpec(),
        velocityNormalized: Float = 0.5f,
    ): TactileAcousticDispatchDecision {
        val velocityProfile = UnifiedTactileAndAcousticChoreographyContract.computeVelocityAcousticProfile(velocityNormalized)
        val policy = UnifiedTactileAndAcousticChoreographyContract.evaluateOutputPolicy(event, spec)

        // 1. 严格防御负时间戳：不污染内部限流槽位，直接安全静默拒绝
        if (nowMs < 0L) {
            return TactileAcousticDispatchDecision(
                event = event,
                allowAudio = false,
                audioGain = 0f,
                pitchMultiplier = velocityProfile.pitchMultiplier,
                allowHaptic = false,
                hapticIntensity = 0f,
                velocityBucket = velocityProfile.velocityBucket,
                minCooldownMs = policy.minCooldownMs,
                suppressedByCooldown = true,
                preemptedLowerPriority = false,
                suppressReason = UnifiedTactileAndAcousticChoreographyContract.REASON_INVALID_TIMESTAMP,
            )
        }

        // 2. 礼貌策略已完全静默音频与触觉时，无需占用限流槽位
        if (!policy.allowAudio && !policy.allowHaptic) {
            return TactileAcousticDispatchDecision(
                event = event,
                allowAudio = false,
                audioGain = 0f,
                pitchMultiplier = velocityProfile.pitchMultiplier,
                allowHaptic = false,
                hapticIntensity = 0f,
                velocityBucket = velocityProfile.velocityBucket,
                minCooldownMs = policy.minCooldownMs,
                suppressedByCooldown = false,
                preemptedLowerPriority = false,
                suppressReason = policy.suppressReason,
            )
        }

        val eventIdx = event.ordinal
        val channelIdx = event.channel.ordinal
        val lastSameEventMs = lastEventTimestampMs[eventIdx]
        val lastChannelMs = lastChannelTimestampMs[channelIdx]
        val lastChanPriority = lastChannelPriority[channelIdx]

        // 3. 同事件冷却窗校验（时钟回拨时视为已过期以防死锁）
        if (lastSameEventMs != NEVER_EMITTED && nowMs >= lastSameEventMs) {
            val elapsedSame = nowMs - lastSameEventMs
            if (elapsedSame < policy.minCooldownMs) {
                return TactileAcousticDispatchDecision(
                    event = event,
                    allowAudio = false,
                    audioGain = 0f,
                    pitchMultiplier = velocityProfile.pitchMultiplier,
                    allowHaptic = false,
                    hapticIntensity = 0f,
                    velocityBucket = velocityProfile.velocityBucket,
                    minCooldownMs = policy.minCooldownMs,
                    suppressedByCooldown = true,
                    preemptedLowerPriority = false,
                    suppressReason = UnifiedTactileAndAcousticChoreographyContract.REASON_COOLDOWN_THROTTLED,
                )
            }
        }

        // 4. 同通道防叠音窗校验：严格更高优先级事件可立即抢占，低/同优先级事件避让防破音
        var preemptedLowerPriority = false
        if (lastChannelMs != NEVER_EMITTED && nowMs >= lastChannelMs) {
            val elapsedChannel = nowMs - lastChannelMs
            val effectiveChannelGuardMs = computeChannelGuardMs(event, spec)
            if (elapsedChannel < effectiveChannelGuardMs) {
                if (event.priority > lastChanPriority) {
                    preemptedLowerPriority = true
                } else {
                    return TactileAcousticDispatchDecision(
                        event = event,
                        allowAudio = false,
                        audioGain = 0f,
                        pitchMultiplier = velocityProfile.pitchMultiplier,
                        allowHaptic = false,
                        hapticIntensity = 0f,
                        velocityBucket = velocityProfile.velocityBucket,
                        minCooldownMs = policy.minCooldownMs,
                        suppressedByCooldown = true,
                        preemptedLowerPriority = false,
                        suppressReason = UnifiedTactileAndAcousticChoreographyContract.REASON_CHANNEL_OVERLAP_GUARD,
                    )
                }
            }
        }

        // 5. 放行并更新事件槽位与通道槽位
        lastEventTimestampMs[eventIdx] = nowMs
        lastChannelTimestampMs[channelIdx] = nowMs
        lastChannelPriority[channelIdx] = event.priority

        val finalAudioGain = if (policy.allowAudio) {
            val scaled = if (event.isHighFrequency) {
                policy.audioGain * velocityProfile.gainMultiplier
            } else {
                policy.audioGain * (0.85f + 0.15f * velocityProfile.gainMultiplier)
            }
            if (scaled.isFinite()) scaled.coerceIn(0f, 1f) else 0f
        } else {
            0f
        }

        return TactileAcousticDispatchDecision(
            event = event,
            allowAudio = policy.allowAudio && finalAudioGain > 0f,
            audioGain = finalAudioGain,
            pitchMultiplier = velocityProfile.pitchMultiplier,
            allowHaptic = policy.allowHaptic,
            hapticIntensity = policy.hapticIntensity,
            velocityBucket = velocityProfile.velocityBucket,
            minCooldownMs = policy.minCooldownMs,
            suppressedByCooldown = false,
            preemptedLowerPriority = preemptedLowerPriority,
            suppressReason = policy.suppressReason,
        )
    }

    /**
     * 重置全部限流与通道状态（生命周期暂停或单元测试复原时调用）。
     */
    @Synchronized
    fun reset() {
        lastEventTimestampMs.fill(NEVER_EMITTED)
        lastChannelTimestampMs.fill(NEVER_EMITTED)
        lastChannelPriority.fill(Int.MIN_VALUE)
    }

    private fun computeChannelGuardMs(
        event: TactileAcousticEvent,
        spec: SystemAudioPolitenessSpec,
    ): Long {
        val base = event.channelOverlapGuardMs
        if (spec.renderTier == CraftRenderTier.THERMAL_GUARD && event.isHighFrequency) {
            return (base * 1.6f).roundToInt().toLong().coerceAtLeast(base)
        }
        return base
    }

    private companion object {
        const val NEVER_EMITTED: Long = Long.MIN_VALUE
    }
}

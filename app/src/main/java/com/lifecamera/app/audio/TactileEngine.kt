package com.lifecamera.app.audio

import android.app.NotificationManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lifecamera.app.R
import com.lifecamera.app.data.IdempotentResourceGuard
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.ResourceLifecycleController
import com.lifecamera.app.data.ResourceLifecyclePhase
import com.lifecamera.app.ui.camera.HorizonLevelState
import com.lifecamera.app.ui.camera.ProHorizonLevelContract
import com.lifecamera.app.ui.camera.ProOpticalDialAndHapticsContract
import com.lifecamera.app.ui.camera.ShutterPressStage
import com.lifecamera.app.ui.darkroom.DarkroomScrollPerformanceAndTactileContract
import com.lifecamera.app.ui.darkroom.DarkroomTactileEvent
import com.lifecamera.app.ui.journal.PaperTactileCue
import com.lifecamera.app.ui.journal.PaperTactileCueSpec
import com.lifecamera.app.ui.motion.GyroTiltFilterContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract
import com.lifecamera.app.ui.tactile.AudioEnvironmentSnapshot
import com.lifecamera.app.ui.tactile.AudioModeRespectContract
import com.lifecamera.app.ui.tactile.SystemAudioPolitenessSpec
import com.lifecamera.app.ui.tactile.SystemRingerMode
import com.lifecamera.app.ui.tactile.TactileAcousticDispatchDecision
import com.lifecamera.app.ui.tactile.TactileAcousticEvent
import com.lifecamera.app.ui.tactile.TactileAcousticRateLimiter
import com.lifecamera.app.ui.tactile.TactileDispatchPolicy
import com.lifecamera.app.ui.tactile.UnifiedTactileAndAcousticChoreographyContract
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

enum class MechanicalSound {
    SHUTTER_CLACK,
    DIAL_TICK,
    PAPER_FLIP,
    VELVET_LATCH,
    BRASS_STAMP_THUD,
}

enum class HapticCue {
    TICK,
    CLICK,
    CONFIRM,
    HEAVY_THUD,
}

/**
 * 第 9 轮物理机械声景与多段触觉语义词汇表。
 */
enum class TactileCueKind {
    PICO_SHUTTER,
    PRO_LEAF_SHUTTER,
    KNURLED_WHEEL_TICK,
    MAGNETIC_CORNER_SNAP,
    DECK_CARD_DETENT,
    DARKROOM_DRAWER_LATCH_EXPAND,
    DARKROOM_DRAWER_LATCH_COLLAPSE,
    DEVELOP_COMPLETE_CHIME,
}

/**
 * CNC 金属滚花滚轮速度映射后的声学与触觉参数快照。
 */
data class WheelTickAcousticParams(
    val velocityNormalized: Float,
    val pitchHz: Float,
    val gain: Float,
    val bucketIndex: Int,
    val useCrispTick: Boolean,
)

/**
 * 纯 Kotlin 机械声景合成、速度映射与节流防爆音契约（零 Android 硬件依赖，支持 JVM 独立单元测试）。
 *
 * 声学对标基准：
 * - Pico Cam 轻脆弹簧撞针快门（18ms 高音瞬态 + 极短腔体共鸣）
 * - (Not Boring) Camera / Leica M11 专业两段式镜间叶片快门（14ms 低频金属撞击 + 28ms 延迟叶片回弹轻响）
 * - Teenage Engineering TP-7 / CNC 滚花滚轮速度映射棘轮刻槽音（低速沉稳精密，高速细腻连贯 + 节流防爆音）
 * - 双摄 PiP 四角磁吸低频软阻尼落位、3D 卡组纸卡微阻尼、暗房滑轨 58%↔92% 锁扣与显影落定温润轻响
 */
object TactileAcousticContract {
    const val SAMPLE_RATE = 44100

    /** CNC 滚轮/变焦棘轮最小触发间隔（ms），防止高速连续拨动时叠音爆音。 */
    const val WHEEL_TICK_MIN_INTERVAL_MS = 22L

    /** 预合成速度分桶数量，运行时直接按桶复用 PCM 缓冲，零 GC 抖动。 */
    const val WHEEL_VELOCITY_BUCKET_COUNT = 8

    const val WHEEL_PITCH_MIN_HZ = 1480f
    const val WHEEL_PITCH_MAX_HZ = 3120f
    const val WHEEL_GAIN_MIN = 0.24f
    const val WHEEL_GAIN_MAX = 0.72f

    /** Pro 镜间叶片快门第二段回弹延迟（ms），音频包络与 Android 13+ 组合触觉严格对齐。 */
    const val PRO_SHUTTER_REBOUND_DELAY_MS = 28

    /** Pico 弹簧撞针快门前段瞬态时长（ms）。 */
    const val PICO_SHUTTER_TRANSIENT_MS = 18

    /**
     * 将任意拖拽速度（px/s 或 rad/s）安全归一化至 [0f, 1f]，过滤 NaN / Infinity。
     */
    fun normalizeDragVelocity(velocityMagnitude: Float, referenceMax: Float = 2400f): Float {
        if (!velocityMagnitude.isFinite() || !referenceMax.isFinite() || referenceMax <= 0f) {
            return 0f
        }
        return (abs(velocityMagnitude) / referenceMax).coerceIn(0f, 1f)
    }

    /**
     * 将归一化滑动角速度 [0f, 1f] 单调映射为 CNC 金属滚轮的音高、增益、缓存分桶与触觉原语档位。
     * - 音高严格单调递增于 [WHEEL_PITCH_MIN_HZ, WHEEL_PITCH_MAX_HZ]
     * - 增益严格单调递增于 [WHEEL_GAIN_MIN, WHEEL_GAIN_MAX]
     */
    fun mapWheelVelocity(velocityNormalized: Float): WheelTickAcousticParams {
        val v = if (velocityNormalized.isFinite()) velocityNormalized.coerceIn(0f, 1f) else 0f
        val pitchCurve = v.toDouble().pow(0.88).toFloat()
        val gainCurve = v.toDouble().pow(0.75).toFloat()
        val pitchHz = (WHEEL_PITCH_MIN_HZ + (WHEEL_PITCH_MAX_HZ - WHEEL_PITCH_MIN_HZ) * pitchCurve)
            .coerceIn(WHEEL_PITCH_MIN_HZ, WHEEL_PITCH_MAX_HZ)
        val gain = (WHEEL_GAIN_MIN + (WHEEL_GAIN_MAX - WHEEL_GAIN_MIN) * gainCurve)
            .coerceIn(WHEEL_GAIN_MIN, WHEEL_GAIN_MAX)
        val bucketIndex = (v * (WHEEL_VELOCITY_BUCKET_COUNT - 1))
            .roundToInt()
            .coerceIn(0, WHEEL_VELOCITY_BUCKET_COUNT - 1)
        return WheelTickAcousticParams(
            velocityNormalized = v,
            pitchHz = pitchHz,
            gain = gain,
            bucketIndex = bucketIndex,
            useCrispTick = v >= 0.42f,
        )
    }

    /**
     * 节流窗口校验：防止滚轮高速惯性滑行时在极短时间内连续重触发造成音频截断爆音。
     */
    fun shouldEmitThrottledTick(
        nowMs: Long,
        lastEmitMs: Long,
        minIntervalMs: Long = WHEEL_TICK_MIN_INTERVAL_MS,
    ): Boolean {
        if (lastEmitMs <= 0L) return true
        if (nowMs < lastEmitMs) return true
        return (nowMs - lastEmitMs) >= minIntervalMs.coerceAtLeast(0L)
    }

    /**
     * 1. Pico Cam 轻脆机械快门（总长 56ms）：
     *    - 0..18ms：清脆弹簧撞针高音瞬态（2680Hz + 4920Hz + 柔和带通机械冲击噪声）
     *    - 4..44ms：极短注塑/阳极铝腔体共鸣（540Hz 快速阻尼衰减）
     */
    fun synthesizePicoShutterFloatPcm(): FloatArray {
        val totalSamples = (SAMPLE_RATE * 0.056).roundToInt()
        val raw = FloatArray(totalSamples)
        val twoPi = 2.0 * PI
        val noiseBand = BiquadBandpass(centerHz = 3400.0, q = 2.2)
        val rng = DeterministicNoise(seed = 0x5049434F)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val strikerEnv = exp(-t / 0.0052) * if (t <= 0.022) 1.0 else exp(-(t - 0.022) / 0.004)
            val strikerTone = (
                sin(twoPi * 2680.0 * t) * 0.52 +
                    sin(twoPi * 4920.0 * t) * 0.28 +
                    noiseBand.process(rng.nextFloat().toDouble()) * 0.55
                ) * strikerEnv

            val cavityT = (t - 0.0025).coerceAtLeast(0.0)
            val cavityEnv = if (t >= 0.0025) exp(-cavityT / 0.0115) else 0.0
            val cavityTone = (
                sin(twoPi * 540.0 * cavityT) * 0.44 +
                    sin(twoPi * 1180.0 * cavityT) * 0.18
                ) * cavityEnv

            raw[i] = ((strikerTone + cavityTone) * 0.82).toFloat()
        }
        return finalizeClickFreePcm(
            raw = raw,
            fadeInSamples = (SAMPLE_RATE * 0.0012).roundToInt(),
            fadeOutSamples = (SAMPLE_RATE * 0.008).roundToInt(),
            softClipDrive = 1.25,
        )
    }

    /**
     * 2. (Not Boring) Camera 专业镜间叶片快门（两段式物理节拍，总长 92ms）：
     *    - 第一段（0ms 起 14ms 主冲击）：低频沉稳金属撞击（285Hz + 760Hz + 带通机械阻尼）
     *    - 第二段（+28ms 延迟）：镜间叶片回弹轻响（1920Hz + 3380Hz + 440Hz 黄铜机身微共鸣）
     */
    fun synthesizeProLeafShutterFloatPcm(): FloatArray {
        val totalSamples = (SAMPLE_RATE * 0.092).roundToInt()
        val raw = FloatArray(totalSamples)
        val twoPi = 2.0 * PI
        val stage1Band = BiquadBandpass(centerHz = 1150.0, q = 1.6)
        val stage2Band = BiquadBandpass(centerHz = 2750.0, q = 2.4)
        val rng = DeterministicNoise(seed = 0x50524F32)
        val reboundStartSec = PRO_SHUTTER_REBOUND_DELAY_MS / 1000.0

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val n = rng.nextFloat().toDouble()

            // 第一段：14ms 沉稳低频金属镜间撞击
            val impactEnv = exp(-t / 0.0072)
            val pitchDrop = 285.0 * exp(-t * 18.0) + 155.0
            val stage1 = (
                sin(twoPi * pitchDrop * t) * 0.62 +
                    sin(twoPi * 760.0 * t) * 0.30 * exp(-t / 0.0055) +
                    stage1Band.process(n) * 0.48 * exp(-t / 0.0042)
                ) * impactEnv

            // 第二段：28ms 后叶片回弹清脆轻响
            var stage2 = 0.0
            if (t >= reboundStartSec) {
                val rt = t - reboundStartSec
                val reboundEnv = exp(-rt / 0.0095)
                val reboundAttack = (rt / 0.0014).coerceIn(0.0, 1.0)
                stage2 = (
                    sin(twoPi * 1920.0 * rt) * 0.36 * exp(-rt / 0.0062) +
                        sin(twoPi * 3380.0 * rt) * 0.18 * exp(-rt / 0.0040) +
                        sin(twoPi * 440.0 * rt) * 0.28 * reboundEnv +
                        stage2Band.process(n) * 0.34 * exp(-rt / 0.0038)
                    ) * reboundAttack
            }

            raw[i] = ((stage1 * 0.88 + stage2 * 0.72)).toFloat()
        }
        return finalizeClickFreePcm(
            raw = raw,
            fadeInSamples = (SAMPLE_RATE * 0.0015).roundToInt(),
            fadeOutSamples = (SAMPLE_RATE * 0.012).roundToInt(),
            softClipDrive = 1.30,
        )
    }

    /**
     * 3. CNC 金属滚花滚轮棘轮刻槽音（速度映射音高与增益，总长 18ms）：
     *    - 低速：沉稳精密金属咔嗒
     *    - 高速：细腻连贯棘轮微鸣
     */
    fun synthesizeKnurledWheelTickFloatPcm(velocityNormalized: Float): FloatArray {
        val params = mapWheelVelocity(velocityNormalized)
        val totalSamples = (SAMPLE_RATE * 0.018).roundToInt()
        val raw = FloatArray(totalSamples)
        val twoPi = 2.0 * PI
        val band = BiquadBandpass(centerHz = params.pitchHz.toDouble().coerceIn(900.0, 5200.0), q = 3.1)
        val rng = DeterministicNoise(seed = 0x5748454C xor (params.bucketIndex * 7919))

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val decaySec = 0.0034 - params.velocityNormalized * 0.0009
            val env = exp(-t / decaySec.coerceAtLeast(0.0020))
            val fund = sin(twoPi * params.pitchHz * t) * 0.56
            // 2.38x 非整数倍精密铝镁合金泛音
            val overtone = sin(twoPi * params.pitchHz * 2.38 * t) * 0.24 * exp(-t / 0.0018)
            val ratchetNoise = band.process(rng.nextFloat().toDouble()) * 0.42 * exp(-t / 0.0016)
            raw[i] = ((fund + overtone + ratchetNoise) * env * params.gain).toFloat()
        }
        return finalizeClickFreePcm(
            raw = raw,
            fadeInSamples = (SAMPLE_RATE * 0.0008).roundToInt(),
            fadeOutSamples = (SAMPLE_RATE * 0.0042).roundToInt(),
            softClipDrive = 1.15,
        )
    }

    /**
     * 4. 双摄 PiP 四角磁吸落位声（总长 40ms）：
     *    - 低频软阻尼磁吸「嗒」声，155Hz → 88Hz 柔和下潜 + 340Hz 磁芯落座微响
     */
    fun synthesizeMagneticCornerSnapFloatPcm(): FloatArray {
        val totalSamples = (SAMPLE_RATE * 0.040).roundToInt()
        val raw = FloatArray(totalSamples)
        val twoPi = 2.0 * PI
        val band = BiquadBandpass(centerHz = 420.0, q = 1.8)
        val rng = DeterministicNoise(seed = 0x4D41474E)

        var phase = 0.0
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val freq = 88.0 + 67.0 * exp(-t / 0.009)
            phase += twoPi * freq / SAMPLE_RATE
            val env = exp(-t / 0.0105)
            val thud = sin(phase) * 0.72 * env
            val seatClick = sin(twoPi * 340.0 * t) * 0.22 * exp(-t / 0.0045)
            val dampedAir = band.process(rng.nextFloat().toDouble()) * 0.16 * exp(-t / 0.0040)
            raw[i] = ((thud + seatClick + dampedAir) * 0.68).toFloat()
        }
        return finalizeClickFreePcm(
            raw = raw,
            fadeInSamples = (SAMPLE_RATE * 0.0016).roundToInt(),
            fadeOutSamples = (SAMPLE_RATE * 0.0085).roundToInt(),
            softClipDrive = 1.15,
        )
    }

    /**
     * 5. 首页 3D 照片卡组切卡落位声（总长 28ms）：
     *    - 极克制厚相纸翻页微阻尼与轻柔落槽感
     */
    fun synthesizeDeckCardDetentFloatPcm(): FloatArray {
        val totalSamples = (SAMPLE_RATE * 0.028).roundToInt()
        val raw = FloatArray(totalSamples)
        val twoPi = 2.0 * PI
        val paperBand = BiquadBandpass(centerHz = 1280.0, q = 1.4)
        val rng = DeterministicNoise(seed = 0x4445434B)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val paperEnv = exp(-t / 0.0075)
            val paperBrush = paperBand.process(rng.nextFloat().toDouble()) * 0.45 * paperEnv
            val cardSettle = sin(twoPi * 390.0 * t) * 0.34 * exp(-t / 0.0052)
            raw[i] = ((paperBrush + cardSettle) * 0.36).toFloat()
        }
        return finalizeClickFreePcm(
            raw = raw,
            fadeInSamples = (SAMPLE_RATE * 0.0020).roundToInt(),
            fadeOutSamples = (SAMPLE_RATE * 0.0075).roundToInt(),
            softClipDrive = 1.10,
        )
    }

    /**
     * 6. 暗房抽屉 58%↔92% 金属滑轨锁扣轻响（总长 34ms）：
     *    - expanded = true（92% 全屏灯箱）：清亮上行滑轨入锁
     *    - expanded = false（58% 半屏快选）：沉稳下行阻尼回槽
     */
    fun synthesizeDarkroomDrawerLatchFloatPcm(expanded: Boolean): FloatArray {
        val totalSamples = (SAMPLE_RATE * 0.034).roundToInt()
        val raw = FloatArray(totalSamples)
        val twoPi = 2.0 * PI
        val baseHz = if (expanded) 1280.0 else 920.0
        val overtoneHz = if (expanded) 2440.0 else 1760.0
        val bodyHz = if (expanded) 275.0 else 210.0
        val band = BiquadBandpass(centerHz = baseHz, q = 2.6)
        val rng = DeterministicNoise(seed = if (expanded) 0x4C415431 else 0x4C415430)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val click = (
                sin(twoPi * baseHz * t) * 0.42 * exp(-t / 0.0055) +
                    sin(twoPi * overtoneHz * t) * 0.20 * exp(-t / 0.0032) +
                    band.process(rng.nextFloat().toDouble()) * 0.28 * exp(-t / 0.0035)
                )
            val railBody = sin(twoPi * bodyHz * t) * 0.36 * exp(-t / 0.0095)
            raw[i] = ((click + railBody) * 0.48).toFloat()
        }
        return finalizeClickFreePcm(
            raw = raw,
            fadeInSamples = (SAMPLE_RATE * 0.0014).roundToInt(),
            fadeOutSamples = (SAMPLE_RATE * 0.0080).roundToInt(),
            softClipDrive = 1.12,
        )
    }

    /**
     * 7. 显影入框落定温润提示（总长 260ms）：
     *    - 极克制纯五度双音（C5 523.25Hz + G5 783.99Hz，错峰 24ms），温暖无打扰
     */
    fun synthesizeDevelopCompleteChimeFloatPcm(): FloatArray {
        val totalSamples = (SAMPLE_RATE * 0.260).roundToInt()
        val raw = FloatArray(totalSamples)
        val twoPi = 2.0 * PI
        val notes = doubleArrayOf(523.25, 783.99)
        val staggerSec = 0.024

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            var sum = 0.0
            for (n in notes.indices) {
                val lt = t - n * staggerSec
                if (lt < 0.0) continue
                val attack = (lt / 0.008).coerceIn(0.0, 1.0)
                val fund = sin(twoPi * notes[n] * lt) * exp(-lt * 11.5)
                val warmHarmonic = sin(twoPi * notes[n] * 2.0 * lt) * 0.18 * exp(-lt * 20.0)
                sum += attack * (fund + warmHarmonic)
            }
            raw[i] = (sum * 0.30).toFloat()
        }
        return finalizeClickFreePcm(
            raw = raw,
            fadeInSamples = (SAMPLE_RATE * 0.0040).roundToInt(),
            fadeOutSamples = (SAMPLE_RATE * 0.036).roundToInt(),
            softClipDrive = 1.08,
        )
    }

    /**
     * 去直流偏移 + `tanh` 软削波 + Raised-Cosine（Hann）无爆音淡入淡出 + 首尾强制零交叉。
     */
    internal fun finalizeClickFreePcm(
        raw: FloatArray,
        fadeInSamples: Int,
        fadeOutSamples: Int,
        softClipDrive: Double = 1.15,
    ): FloatArray {
        if (raw.isEmpty()) return raw
        val n = raw.size
        var sum = 0.0
        for (i in 0 until n) {
            val s = raw[i]
            if (s.isFinite()) sum += s.toDouble()
        }
        val dcOffset = sum / n.toDouble()
        val normDenom = tanh(softClipDrive).coerceAtLeast(0.001)
        val safeFadeIn = fadeInSamples.coerceIn(1, n / 2)
        val safeFadeOut = fadeOutSamples.coerceIn(1, n / 2)

        val out = FloatArray(n)
        for (i in 0 until n) {
            val rawVal = if (raw[i].isFinite()) raw[i].toDouble() - dcOffset else 0.0
            var shaped = tanh(rawVal * softClipDrive) / normDenom
            if (i < safeFadeIn) {
                val u = i.toDouble() / safeFadeIn.toDouble()
                shaped *= 0.5 * (1.0 - cos(PI * u))
            }
            val distFromEnd = n - 1 - i
            if (distFromEnd < safeFadeOut) {
                val u = distFromEnd.toDouble() / safeFadeOut.toDouble()
                shaped *= 0.5 * (1.0 - cos(PI * u))
            }
            out[i] = if (shaped.isFinite()) shaped.toFloat().coerceIn(-1f, 1f) else 0f
        }
        // 严格保证首尾零交叉，彻底消除硬件缓冲起止点击爆音
        out[0] = 0f
        out[n - 1] = 0f
        return out
    }

    /**
     * 将归一化 [-1f, 1f] 浮点 PCM 转换为 16-bit Signed ShortArray。
     */
    fun floatPcmToShortArray(samples: FloatArray): ShortArray {
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val clamped = if (samples[i].isFinite()) samples[i].coerceIn(-1f, 1f) else 0f
            out[i] = (clamped * Short.MAX_VALUE).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /**
     * 轻量恒定峰值增益二阶带通滤波器（Audio EQ Cookbook，纯 Kotlin 零分配）。
     */
    private class BiquadBandpass(centerHz: Double, q: Double) {
        private val b0: Double
        private val b1: Double = 0.0
        private val b2: Double
        private val a1: Double
        private val a2: Double
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        init {
            val safeFreq = centerHz.coerceIn(60.0, SAMPLE_RATE * 0.45)
            val safeQ = q.coerceIn(0.4, 12.0)
            val w0 = 2.0 * PI * safeFreq / SAMPLE_RATE
            val alpha = sin(w0) / (2.0 * safeQ)
            val a0 = 1.0 + alpha
            b0 = alpha / a0
            b2 = -alpha / a0
            a1 = (-2.0 * cos(w0)) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun process(input: Double): Double {
            val y0 = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = input
            y2 = y1
            y1 = if (y0.isFinite()) y0 else 0.0
            return y1
        }
    }

    /**
     * 确定性 Xorshift32 白噪声发生器，保证每次预合成声学包络与单元测试完全可复现。
     */
    private class DeterministicNoise(seed: Int) {
        private var state = if (seed == 0) 0x13579BDF else seed

        fun nextFloat(): Float {
            var x = state
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            state = x
            return (x.toDouble() / Int.MAX_VALUE.toDouble()).toFloat().coerceIn(-1f, 1f)
        }
    }
}

/**
 * 预合成 PCM 缓冲区缓存库（一次性生成，高频交互零分配复用）。
 */
private class TactilePcmBank {
    val picoShutter: ShortArray = TactileAcousticContract.floatPcmToShortArray(
        TactileAcousticContract.synthesizePicoShutterFloatPcm(),
    )
    val proLeafShutter: ShortArray = TactileAcousticContract.floatPcmToShortArray(
        TactileAcousticContract.synthesizeProLeafShutterFloatPcm(),
    )
    val wheelTickBuckets: Array<ShortArray> = Array(TactileAcousticContract.WHEEL_VELOCITY_BUCKET_COUNT) { idx ->
        val normV = idx.toFloat() / (TactileAcousticContract.WHEEL_VELOCITY_BUCKET_COUNT - 1).coerceAtLeast(1)
        TactileAcousticContract.floatPcmToShortArray(
            TactileAcousticContract.synthesizeKnurledWheelTickFloatPcm(normV),
        )
    }
    val magneticCornerSnap: ShortArray = TactileAcousticContract.floatPcmToShortArray(
        TactileAcousticContract.synthesizeMagneticCornerSnapFloatPcm(),
    )
    val deckCardDetent: ShortArray = TactileAcousticContract.floatPcmToShortArray(
        TactileAcousticContract.synthesizeDeckCardDetentFloatPcm(),
    )
    val darkroomLatchExpand: ShortArray = TactileAcousticContract.floatPcmToShortArray(
        TactileAcousticContract.synthesizeDarkroomDrawerLatchFloatPcm(expanded = true),
    )
    val darkroomLatchCollapse: ShortArray = TactileAcousticContract.floatPcmToShortArray(
        TactileAcousticContract.synthesizeDarkroomDrawerLatchFloatPcm(expanded = false),
    )
    val developCompleteChime: ShortArray = TactileAcousticContract.floatPcmToShortArray(
        TactileAcousticContract.synthesizeDevelopCompleteChimeFloatPcm(),
    )
}

/**
 * 全站触觉震动克制分级定义：
 * - [HIGH_FREQUENCY_MICRO]：高频微交互（刻度/滑动/轻触/3D 书架旋转/滚轮拨盘），实施 `96ms` 严格最小冷却窗口
 *   （落在 `85ms~110ms` 区间）并显著压低振幅与时长，杜绝连续嗡嗡震；
 * - [CRITICAL_MECHANICAL]：关键实体机械确认（快门按压、关键开关落锁、明信片翻面/放回入槽落定、长按识别），
 *   保留克制、清晰、不打扰的单次短促质感回弹（全局最小防重间隔 `>= 35ms`）。
 */
enum class HapticRestraintTier(
    val minCooldownMs: Long,
    val maxPrimitiveScale: Float,
    val maxWaveformAmplitude: Int,
    val maxPulseDurationMs: Long,
    val intensityScaleFactor: Float,
) {
    HIGH_FREQUENCY_MICRO(
        minCooldownMs = 96L,
        maxPrimitiveScale = 0.34f,
        maxWaveformAmplitude = 78,
        maxPulseDurationMs = 6L,
        intensityScaleFactor = 0.52f,
    ),
    CRITICAL_MECHANICAL(
        minCooldownMs = 40L,
        maxPrimitiveScale = 0.72f,
        maxWaveformAmplitude = 168,
        maxPulseDurationMs = 14L,
        intensityScaleFactor = 0.80f,
    ),
}

/**
 * 触觉克制门控决策结果（纯 Kotlin，零 Android 依赖）。
 */
data class HapticRestraintDecision(
    val allowed: Boolean,
    val tier: HapticRestraintTier,
    val effectiveCooldownMs: Long,
    val burstAttenuation: Float,
    val suppressReason: String? = null,
)

/**
 * 全站触觉震动克制与分级防抖冷却纯 Kotlin 契约（零 Android 硬件依赖，支持 JVM 独立单元测试）。
 */
object HapticRestraintPolicy {
    /** 全局任意两次震动之间的最小防重间隔（ms），严格 `>= 35ms` 杜绝马达叠加嗡鸣。 */
    const val GLOBAL_MIN_INTERVAL_MS: Long = 38L

    /** 高频微交互最小冷却下界（ms）。 */
    const val HIGH_FREQ_MIN_COOLDOWN_FLOOR_MS: Long = 85L

    /** 高频微交互基础冷却上界（ms）。 */
    const val HIGH_FREQ_MIN_COOLDOWN_CEILING_MS: Long = 110L

    /** 高频连发突发检测滑动时间窗（ms）。 */
    const val BURST_WINDOW_MS: Long = 600L

    /** 滑动窗内触发次数达到此阈值时启动连发克制降频与振幅衰减。 */
    const val BURST_SUPPRESSION_THRESHOLD: Int = 4

    /** 连发克制态冷却倍率。 */
    const val BURST_COOLDOWN_MULTIPLIER: Float = 1.45f

    /** 连发克制态振幅衰减倍率。 */
    const val BURST_AMPLITUDE_ATTENUATION: Float = 0.78f

    /** `BALANCED` 档位下高频微交互冷却倍率。 */
    const val BALANCED_MICRO_COOLDOWN_MULTIPLIER: Float = 1.25f

    /** `THERMAL_GUARD` 热降级档位下高频微交互冷却倍率。 */
    const val THERMAL_GUARD_MICRO_COOLDOWN_MULTIPLIER: Float = 1.75f

    /** 系统减弱动效模式下高频微交互冷却倍率。 */
    const val REDUCED_MOTION_MICRO_COOLDOWN_MULTIPLIER: Float = 1.25f

    /** 原语强度最小可感知底线。 */
    const val MIN_PRIMITIVE_SCALE: Float = 0.12f

    /** 波形振幅最小可感知底线。 */
    const val MIN_WAVEFORM_AMPLITUDE: Int = 24

    /** 单脉冲最小时长（ms）。 */
    const val MIN_PULSE_DURATION_MS: Long = 4L

    const val REASON_GLOBAL_MIN_INTERVAL: String = "haptic_global_min_interval"
    const val REASON_TIER_COOLDOWN: String = "haptic_tier_cooldown"
    const val REASON_INVALID_TIMESTAMP: String = "haptic_invalid_timestamp"

    fun tierForCue(cue: HapticCue): HapticRestraintTier = when (cue) {
        HapticCue.TICK -> HapticRestraintTier.HIGH_FREQUENCY_MICRO
        HapticCue.CLICK,
        HapticCue.CONFIRM,
        HapticCue.HEAVY_THUD,
        -> HapticRestraintTier.CRITICAL_MECHANICAL
    }

    fun tierForEvent(event: TactileAcousticEvent): HapticRestraintTier = when (event) {
        TactileAcousticEvent.DIAL_MICRO_DETENT,
        TactileAcousticEvent.GALLERY_CARD_SETTLE,
        TactileAcousticEvent.PAPER_TOOL_CLICK,
        TactileAcousticEvent.DARKROOM_FILM_TAP,
        -> HapticRestraintTier.HIGH_FREQUENCY_MICRO
        TactileAcousticEvent.SHUTTER_RELEASE,
        TactileAcousticEvent.CAMERA_FORM_SHIFT,
        TactileAcousticEvent.PIP_MAGNETIC_SNAP,
        TactileAcousticEvent.DEVELOP_COALESCE_LOCK,
        -> HapticRestraintTier.CRITICAL_MECHANICAL
    }

    /**
     * 计算指定分级在热降级、减弱动效与连发态下的有效冷却窗口（ms）。
     */
    fun computeEffectiveCooldownMs(
        tier: HapticRestraintTier,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        isReducedMotion: Boolean = false,
        burstActive: Boolean = false,
    ): Long {
        if (tier == HapticRestraintTier.CRITICAL_MECHANICAL) {
            return tier.minCooldownMs.coerceAtLeast(GLOBAL_MIN_INTERVAL_MS)
        }
        val thermalMult = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> BALANCED_MICRO_COOLDOWN_MULTIPLIER
            CraftRenderTier.THERMAL_GUARD -> THERMAL_GUARD_MICRO_COOLDOWN_MULTIPLIER
        }
        val motionMult = if (isReducedMotion) REDUCED_MOTION_MICRO_COOLDOWN_MULTIPLIER else 1.0f
        val burstMult = if (burstActive) BURST_COOLDOWN_MULTIPLIER else 1.0f
        return (tier.minCooldownMs * thermalMult * motionMult * burstMult)
            .roundToInt()
            .toLong()
            .coerceAtLeast(tier.minCooldownMs)
    }

    /**
     * 收敛 Android 13+ 原语触觉强度至该分级上限内，防御 `NaN`/`Infinity`/负值。
     */
    fun restrainPrimitiveScale(
        rawScale: Float,
        tier: HapticRestraintTier,
        burstAttenuation: Float = 1.0f,
    ): Float {
        if (!rawScale.isFinite() || rawScale <= 0f) return MIN_PRIMITIVE_SCALE
        val safeAtten = if (burstAttenuation.isFinite()) burstAttenuation.coerceIn(0.4f, 1.0f) else 1.0f
        val scaled = rawScale.coerceIn(0f, 1f) * tier.intensityScaleFactor * safeAtten
        return scaled.coerceIn(MIN_PRIMITIVE_SCALE, tier.maxPrimitiveScale)
    }

    /**
     * 收敛波形振幅至该分级上限内（0 保持为静音停顿段）。
     */
    fun restrainWaveformAmplitude(
        rawAmplitude: Int,
        tier: HapticRestraintTier,
        burstAttenuation: Float = 1.0f,
    ): Int {
        if (rawAmplitude <= 0) return 0
        val safeAtten = if (burstAttenuation.isFinite()) burstAttenuation.coerceIn(0.4f, 1.0f) else 1.0f
        val scaled = (rawAmplitude.coerceIn(1, 255) * tier.intensityScaleFactor * safeAtten).roundToInt()
        return scaled.coerceIn(MIN_WAVEFORM_AMPLITUDE, tier.maxWaveformAmplitude)
    }

    /**
     * 收敛单段有效震动脉冲时长至该分级上限内，避免长脉冲嗡鸣。
     */
    fun restrainPulseDurationMs(
        rawDurationMs: Long,
        tier: HapticRestraintTier,
    ): Long {
        if (rawDurationMs <= 0L) return 0L
        return rawDurationMs.coerceIn(MIN_PULSE_DURATION_MS, tier.maxPulseDurationMs)
    }

    /**
     * 收敛完整波形时长数组（奇数下标为有效震动段，偶数下标为起始/间隔停顿）。
     */
    fun restrainWaveformTimings(
        timings: LongArray,
        tier: HapticRestraintTier,
    ): LongArray {
        return LongArray(timings.size) { index ->
            val raw = timings[index].coerceAtLeast(0L)
            if (index % 2 == 1) restrainPulseDurationMs(raw, tier) else raw
        }
    }

    /**
     * 收敛完整波形振幅数组。
     */
    fun restrainWaveformAmplitudes(
        amplitudes: IntArray,
        tier: HapticRestraintTier,
        burstAttenuation: Float = 1.0f,
    ): IntArray {
        return IntArray(amplitudes.size) { index ->
            restrainWaveformAmplitude(amplitudes[index], tier, burstAttenuation)
        }
    }
}

/**
 * 线程安全的全站触觉克制防抖门控器（纯 Kotlin，热路径零分配）：
 * - 对全站所有震动出口实施全局最小间隔（`>= 38ms`）与分级最小冷却窗口（高频微交互 `>= 96ms`）；
 * - 对连续高频滚动/旋转连发自动触发连发克制降频与振幅衰减，超密调用静默丢弃；
 * - 防御负时间戳与系统时钟回拨。
 */
class HapticRestraintGate {
    private var lastAnyHapticMs: Long = NEVER_EMITTED
    private var lastMicroHapticMs: Long = NEVER_EMITTED
    private var lastCriticalHapticMs: Long = NEVER_EMITTED
    private var microBurstWindowStartMs: Long = NEVER_EMITTED
    private var microBurstCount: Int = 0

    @Synchronized
    fun tryAcquire(
        tier: HapticRestraintTier,
        nowMs: Long,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        isReducedMotion: Boolean = false,
    ): HapticRestraintDecision {
        if (nowMs < 0L) {
            return HapticRestraintDecision(
                allowed = false,
                tier = tier,
                effectiveCooldownMs = tier.minCooldownMs,
                burstAttenuation = 1.0f,
                suppressReason = HapticRestraintPolicy.REASON_INVALID_TIMESTAMP,
            )
        }

        val isBurstActive = tier == HapticRestraintTier.HIGH_FREQUENCY_MICRO &&
            microBurstWindowStartMs != NEVER_EMITTED &&
            nowMs >= microBurstWindowStartMs &&
            (nowMs - microBurstWindowStartMs) <= HapticRestraintPolicy.BURST_WINDOW_MS &&
            microBurstCount >= HapticRestraintPolicy.BURST_SUPPRESSION_THRESHOLD

        val effectiveCooldownMs = HapticRestraintPolicy.computeEffectiveCooldownMs(
            tier = tier,
            renderTier = renderTier,
            isReducedMotion = isReducedMotion,
            burstActive = isBurstActive,
        )

        // 1. 全局防重底线：任意两次震动至少间隔 GLOBAL_MIN_INTERVAL_MS（38ms >= 35ms）
        if (lastAnyHapticMs != NEVER_EMITTED && nowMs >= lastAnyHapticMs) {
            val elapsedAny = nowMs - lastAnyHapticMs
            if (elapsedAny < HapticRestraintPolicy.GLOBAL_MIN_INTERVAL_MS) {
                return HapticRestraintDecision(
                    allowed = false,
                    tier = tier,
                    effectiveCooldownMs = effectiveCooldownMs,
                    burstAttenuation = 1.0f,
                    suppressReason = HapticRestraintPolicy.REASON_GLOBAL_MIN_INTERVAL,
                )
            }
            // 高频微交互相对任意前次震动也必须满足至少其分级冷却窗，避免紧随确认震动产生拖尾嗡鸣
            if (tier == HapticRestraintTier.HIGH_FREQUENCY_MICRO && elapsedAny < effectiveCooldownMs) {
                return HapticRestraintDecision(
                    allowed = false,
                    tier = tier,
                    effectiveCooldownMs = effectiveCooldownMs,
                    burstAttenuation = if (isBurstActive) HapticRestraintPolicy.BURST_AMPLITUDE_ATTENUATION else 1.0f,
                    suppressReason = HapticRestraintPolicy.REASON_TIER_COOLDOWN,
                )
            }
        }

        // 2. 分级冷却窗校验（时钟回拨时视为已过期以防死锁）
        val lastSameTierMs = when (tier) {
            HapticRestraintTier.HIGH_FREQUENCY_MICRO -> lastMicroHapticMs
            HapticRestraintTier.CRITICAL_MECHANICAL -> lastCriticalHapticMs
        }
        if (lastSameTierMs != NEVER_EMITTED && nowMs >= lastSameTierMs) {
            val elapsedSame = nowMs - lastSameTierMs
            if (elapsedSame < effectiveCooldownMs) {
                return HapticRestraintDecision(
                    allowed = false,
                    tier = tier,
                    effectiveCooldownMs = effectiveCooldownMs,
                    burstAttenuation = if (isBurstActive) HapticRestraintPolicy.BURST_AMPLITUDE_ATTENUATION else 1.0f,
                    suppressReason = HapticRestraintPolicy.REASON_TIER_COOLDOWN,
                )
            }
        }

        // 3. 放行并更新门控时间槽与连发窗口
        lastAnyHapticMs = nowMs
        when (tier) {
            HapticRestraintTier.HIGH_FREQUENCY_MICRO -> {
                lastMicroHapticMs = nowMs
                if (microBurstWindowStartMs == NEVER_EMITTED ||
                    nowMs < microBurstWindowStartMs ||
                    (nowMs - microBurstWindowStartMs) > HapticRestraintPolicy.BURST_WINDOW_MS
                ) {
                    microBurstWindowStartMs = nowMs
                    microBurstCount = 1
                } else {
                    microBurstCount += 1
                }
            }
            HapticRestraintTier.CRITICAL_MECHANICAL -> {
                lastCriticalHapticMs = nowMs
            }
        }

        val attenuation = if (isBurstActive) HapticRestraintPolicy.BURST_AMPLITUDE_ATTENUATION else 1.0f
        return HapticRestraintDecision(
            allowed = true,
            tier = tier,
            effectiveCooldownMs = effectiveCooldownMs,
            burstAttenuation = attenuation,
            suppressReason = null,
        )
    }

    @Synchronized
    fun reset() {
        lastAnyHapticMs = NEVER_EMITTED
        lastMicroHapticMs = NEVER_EMITTED
        lastCriticalHapticMs = NEVER_EMITTED
        microBurstWindowStartMs = NEVER_EMITTED
        microBurstCount = 0
    }

    private companion object {
        const val NEVER_EMITTED: Long = Long.MIN_VALUE
    }
}

/**
 * 高频机械声景防爆音与短轨并发限流纯 Kotlin 契约（零 Android 硬件依赖）：
 * - 短促机械音支持最多 [MAX_CONCURRENT_MECHANICAL_TRACKS] 条安全并发短轨自然衰减至零，
 *   避免每次新触发硬截断正在播放的 `AudioTrack` 产生直流台阶咔哒爆音；
 * - 当并发短轨池满需要提前回收最旧轨道时，采用余弦平滑降音曲线 [computeSoftRampVolumes] 柔和收尾；
 * - 对所有程序化 PCM 强制施加 `3~5ms`（默认 `4ms`）尾部余弦归零斜坡与严格首尾零交叉。
 */
object AntiPopAudioContract {
    /** 机械短轨最大安全并发数（允许短促棘轮/快门自然衰减至零交叉，避免硬截断爆音）。 */
    const val MAX_CONCURRENT_MECHANICAL_TRACKS: Int = 3

    /** 尾部归零斜坡最小安全时长（ms）。 */
    const val TAIL_RAMP_MIN_MS: Double = 3.0

    /** 尾部归零斜坡最大默认时长（ms）。 */
    const val TAIL_RAMP_MAX_MS: Double = 5.0

    /** 默认尾部余弦归零斜坡时长（ms，落在 3~5ms 推荐区间）。 */
    const val DEFAULT_TAIL_RAMP_MS: Double = 4.0

    /** 并发池满抢占旧轨道时的平滑降音步数。 */
    const val SOFT_RAMP_STEPS: Int = 4

    /** 每步平滑降音间隔（ms），总时长约 4ms。 */
    const val SOFT_RAMP_STEP_DELAY_MS: Long = 1L

    /** 轨道自然播放完成回收的尾部安全裕量（ms）。 */
    const val TRACK_NATURAL_END_MARGIN_MS: Long = 16L

    /**
     * 对 16-bit PCM 样本施加 `3~5ms` 尾部 Raised-Cosine（Hann）归零斜坡并强制首尾零交叉，
     * 彻底消除缓冲区结束时的直流台阶爆音。
     */
    fun applyAntiPopTailRamp(
        samples: ShortArray,
        sampleRate: Int = TactileAcousticContract.SAMPLE_RATE,
        rampMs: Double = DEFAULT_TAIL_RAMP_MS,
    ): ShortArray {
        if (samples.isEmpty()) return samples
        val safeRate = sampleRate.coerceAtLeast(8000)
        val clampedRampMs = if (rampMs.isFinite()) {
            rampMs.coerceIn(TAIL_RAMP_MIN_MS, TAIL_RAMP_MAX_MS)
        } else {
            DEFAULT_TAIL_RAMP_MS
        }
        val rampSamples = ((safeRate * clampedRampMs) / 1000.0)
            .roundToInt()
            .coerceIn(1, (samples.size / 2).coerceAtLeast(1))
        val out = samples.copyOf()
        val n = out.size
        for (k in 0 until rampSamples) {
            val idx = n - 1 - k
            val u = k.toDouble() / rampSamples.toDouble()
            val gain = 0.5 * (1.0 - cos(PI * u))
            out[idx] = (out[idx].toDouble() * gain)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        out[0] = 0
        out[n - 1] = 0
        return out
    }

    /**
     * 生成从 [initialVolume] 平滑余弦衰减至 `0f` 的音量步进序列，用于满池回收旧轨前防直流爆音。
     */
    fun computeSoftRampVolumes(
        initialVolume: Float,
        steps: Int = SOFT_RAMP_STEPS,
    ): FloatArray {
        val safeSteps = steps.coerceIn(2, 16)
        val startVol = if (initialVolume.isFinite()) initialVolume.coerceIn(0f, 1f) else 0f
        return FloatArray(safeSteps) { idx ->
            if (idx == safeSteps - 1) {
                0f
            } else {
                val u = (idx + 1).toDouble() / safeSteps.toDouble()
                val factor = 0.5 * (1.0 + cos(PI * u))
                (startVol * factor).toFloat().coerceIn(0f, 1f)
            }
        }
    }

    /**
     * 根据采样点数量与采样率估算自然播放时长（ms），含安全尾裕量。
     */
    fun estimateDurationMs(
        sampleCount: Int,
        sampleRate: Int = TactileAcousticContract.SAMPLE_RATE,
    ): Long {
        if (sampleCount <= 0) return TRACK_NATURAL_END_MARGIN_MS
        val safeRate = sampleRate.coerceAtLeast(8000)
        val rawMs = ((sampleCount.toLong() * 1000L) / safeRate.toLong()).coerceAtLeast(1L)
        return rawMs + TRACK_NATURAL_END_MARGIN_MS
    }
}

/**
 * 机械声景合成与原生 Android 13+ 多段组合触觉引擎 v2：
 * - 完整保留 SoundPool + 7 级稀有度金属泛音和弦兼容接口；
 * - 新增物理声景预合成缓冲复用（零高频 GC 抖动）与 `VibrationEffect.Composition` 多段原语组合，
 *   并在不支持指定原语的设备上通过 `vibrator.areAllPrimitivesSupported(...)` 自动优雅降级至精细波形/单脉冲。
 */
class TactileEngine(context: Context) {

    private val appContext = context.applicationContext
    private val vibrator: Vibrator? = runCatching {
        (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    }.getOrNull()
    private val audioManager: AudioManager? = runCatching {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }.getOrNull()
    private val notificationManager: NotificationManager? = runCatching {
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    }.getOrNull()

    private data class PooledAudioTrack(
        val track: AudioTrack,
        val volume: Float,
        val estimatedEndMs: Long,
    )

    private val audioSynthExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "life-camera-tactile-synth").apply { isDaemon = true }
    }
    private val trackPoolLock = Any()
    private val mechanicalTrackPool = ArrayDeque<PooledAudioTrack>(AntiPopAudioContract.MAX_CONCURRENT_MECHANICAL_TRACKS)
    private val activeChimeTrack = AtomicReference<PooledAudioTrack?>(null)
    private val lastWheelTickMs = AtomicLong(0L)
    private val lastPaperCueTimestampsMs = AtomicLongArray(PaperTactileCue.entries.size)
    private val lastDarkroomCueTimestampsMs = AtomicLongArray(DarkroomTactileEvent.entries.size)
    private val darkroomBurstWindowStartMs = AtomicLong(0L)
    private val darkroomBurstPulseCount = AtomicInteger(0)
    private val cachedAudioEnvironment = AtomicReference(AudioEnvironmentSnapshot())
    private val lastEnvRefreshMs = AtomicLong(0L)
    private val choreographyLimiter = TactileAcousticRateLimiter()
    private val hapticRestraintGate = HapticRestraintGate()
    private val releaseGuard = IdempotentResourceGuard()
    private val lifecycleController = ResourceLifecycleController(ResourceLifecyclePhase.ACTIVE)

    val isReleased: Boolean
        get() = releaseGuard.isReleased || lifecycleController.isDisposed

    val lifecyclePhase: ResourceLifecyclePhase
        get() = lifecycleController.phase

    private val pcmBank: TactilePcmBank by lazy { TactilePcmBank() }

    private val soundPool: SoundPool? = runCatching {
        SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
    }.onFailure { error ->
        Log.w(TAG, "SoundPool 初始化失败", error)
    }.getOrNull()

    private data class PendingSoundPlay(
        val volume: Float,
        val rate: Float,
    )

    private val loadedSoundIds = ConcurrentHashMap.newKeySet<Int>()
    private val pendingSoundPlays = ConcurrentHashMap<Int, PendingSoundPlay>()
    private val pendingUnmappedSounds = ConcurrentHashMap<MechanicalSound, PendingSoundPlay>()

    @Volatile
    private var soundIds: Map<MechanicalSound, Int> = emptyMap()

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var hapticsEnabled: Boolean = true

    @Volatile
    var activeRenderTier: CraftRenderTier = CraftRenderTier.ULTRA

    @Volatile
    var reducedMotionEnabled: Boolean = false

    init {
        soundPool?.setOnLoadCompleteListener { pool, sampleId, status ->
            if (status == 0) {
                loadedSoundIds.add(sampleId)
                val pending = pendingSoundPlays.remove(sampleId)
                if (pending != null && soundEnabled && lifecycleController.isActive && !isReleased) {
                    runCatching {
                        val vol = pending.volume.coerceIn(0f, 1f)
                        val streamId = pool.play(sampleId, vol, vol, 1, 0, pending.rate.coerceIn(0.7f, 1.4f))
                        if (streamId == 0) {
                            Log.w(TAG, "SoundPool 补播失败: sampleId=$sampleId")
                        }
                    }.onFailure { error ->
                        Log.w(TAG, "SoundPool 补播异常: sampleId=$sampleId", error)
                    }
                }
            } else {
                pendingSoundPlays.remove(sampleId)
                Log.w(TAG, "SoundPool 样本加载失败: sampleId=$sampleId, status=$status")
            }
        }
        // 全部启动期的 SoundPool 音频资源解码、系统音频环境跨进程查询与预合成 PCM 缓冲初始化
        // 统一异步迁移至后台线程执行，彻底消除首屏启动主线程 I/O 与 Binder IPC 阻塞
        runCatching {
            if (!audioSynthExecutor.isShutdown) {
                audioSynthExecutor.execute {
                    if (isReleased) return@execute
                    runCatching { refreshAudioEnvironment() }
                    if (isReleased) return@execute
                    soundPool?.let { pool ->
                        val loaded = runCatching {
                            mapOf(
                                MechanicalSound.SHUTTER_CLACK to pool.load(appContext, R.raw.shutter_clack, 1),
                                MechanicalSound.DIAL_TICK to pool.load(appContext, R.raw.dial_tick, 1),
                                MechanicalSound.PAPER_FLIP to pool.load(appContext, R.raw.paper_flip, 1),
                                MechanicalSound.VELVET_LATCH to pool.load(appContext, R.raw.velvet_latch, 1),
                                MechanicalSound.BRASS_STAMP_THUD to pool.load(appContext, R.raw.brass_stamp_thud, 1),
                            )
                        }.onFailure { error ->
                            Log.w(TAG, "SoundPool 资源加载异常", error)
                        }.getOrDefault(emptyMap())
                        if (!isReleased) {
                            soundIds = loaded
                            drainPendingUnmappedSounds(pool, loaded)
                        }
                    }
                    if (isReleased) return@execute
                    runCatching { pcmBank }
                }
            }
        }
    }

    /**
     * 立即刷新系统音频与触觉环境快照（响铃/静音/震动、免打扰、背景音乐、通话态、媒体音量与系统触觉开关）。
     * 全部跨进程系统服务查询均做了异常与权限降级防护，绝不崩溃。
     */
    fun refreshAudioEnvironment(): AudioEnvironmentSnapshot {
        val ringerMode = runCatching {
            when (audioManager?.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> SystemRingerMode.SILENT
                AudioManager.RINGER_MODE_VIBRATE -> SystemRingerMode.VIBRATE
                else -> SystemRingerMode.NORMAL
            }
        }.getOrDefault(SystemRingerMode.NORMAL)

        val isDndBlockingSounds = runCatching {
            when (notificationManager?.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_NONE,
                NotificationManager.INTERRUPTION_FILTER_ALARMS,
                NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                -> true
                else -> false
            }
        }.getOrDefault(false)

        val isMusicActive = runCatching {
            audioManager?.isMusicActive == true
        }.getOrDefault(false)

        val isInCommunicationCall = runCatching {
            when (audioManager?.mode) {
                AudioManager.MODE_IN_CALL,
                AudioManager.MODE_IN_COMMUNICATION,
                AudioManager.MODE_RINGTONE,
                AudioManager.MODE_CALL_SCREENING,
                -> true
                else -> false
            }
        }.getOrDefault(false)

        val mediaVolumeFraction = runCatching {
            val am = audioManager ?: return@runCatching 1f
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (maxVol <= 0) {
                1f
            } else {
                val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
            }
        }.getOrDefault(1f)

        val hapticsEnabledBySystem = runCatching {
            Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
        }.getOrDefault(true)

        val snapshot = AudioEnvironmentSnapshot(
            ringerMode = ringerMode,
            isDndBlockingSounds = isDndBlockingSounds,
            isMusicActive = isMusicActive,
            isInCommunicationCall = isInCommunicationCall,
            mediaVolumeFraction = mediaVolumeFraction,
            hapticsEnabledBySystem = hapticsEnabledBySystem,
        )
        cachedAudioEnvironment.set(snapshot)
        lastEnvRefreshMs.set(System.nanoTime() / 1_000_000L)
        return snapshot
    }

    private fun currentTactilePolicy(): TactileDispatchPolicy {
        val nowMs = System.nanoTime() / 1_000_000L
        val lastMs = lastEnvRefreshMs.get()
        if (AudioModeRespectContract.shouldRefreshSnapshot(nowMs, lastMs)) {
            if (lastEnvRefreshMs.compareAndSet(lastMs, nowMs)) {
                refreshAudioEnvironment()
            }
        }
        return AudioModeRespectContract.resolveTactilePolicy(cachedAudioEnvironment.get())
    }

    private fun currentPolitenessSpec(renderTier: CraftRenderTier = activeRenderTier): SystemAudioPolitenessSpec {
        // 触发热路径节流刷新并复用最新系统音频环境快照
        currentTactilePolicy()
        return SystemAudioPolitenessSpec.fromAudioEnvironment(
            env = cachedAudioEnvironment.get(),
            isReducedMotion = reducedMotionEnabled,
            renderTier = renderTier,
            soundEnabledByApp = soundEnabled,
            hapticsEnabledByApp = hapticsEnabled,
        )
    }

    private fun evaluateChoreography(
        event: TactileAcousticEvent,
        velocityNormalized: Float = 0.5f,
        renderTier: CraftRenderTier = activeRenderTier,
    ): TactileAcousticDispatchDecision {
        val nowMs = System.nanoTime() / 1_000_000L
        return choreographyLimiter.evaluate(
            event = event,
            nowMs = nowMs,
            spec = currentPolitenessSpec(renderTier),
            velocityNormalized = velocityNormalized,
        )
    }

    private fun mapMechanicalSoundEvent(sound: MechanicalSound): TactileAcousticEvent = when (sound) {
        MechanicalSound.SHUTTER_CLACK -> TactileAcousticEvent.SHUTTER_RELEASE
        MechanicalSound.DIAL_TICK -> TactileAcousticEvent.DIAL_MICRO_DETENT
        MechanicalSound.PAPER_FLIP -> TactileAcousticEvent.GALLERY_CARD_SETTLE
        MechanicalSound.VELVET_LATCH -> TactileAcousticEvent.CAMERA_FORM_SHIFT
        MechanicalSound.BRASS_STAMP_THUD -> TactileAcousticEvent.DARKROOM_FILM_TAP
    }

    private fun mapHapticCueEvent(cue: HapticCue): TactileAcousticEvent = when (cue) {
        HapticCue.HEAVY_THUD -> TactileAcousticEvent.CAMERA_FORM_SHIFT
        HapticCue.CLICK -> TactileAcousticEvent.PIP_MAGNETIC_SNAP
        HapticCue.CONFIRM -> TactileAcousticEvent.PIP_MAGNETIC_SNAP
        HapticCue.TICK -> TactileAcousticEvent.DARKROOM_FILM_TAP
    }

    /**
     * 退后台 / 暂停态释放瞬态播放中的 AudioTrack，保留引擎可恢复性（幂等防重入）。
     */
    fun onPause() {
        lifecycleController.onPause {
            choreographyLimiter.reset()
            hapticRestraintGate.reset()
            releaseTransientAudioTracks()
        }
    }

    /**
     * 回到前台恢复音频与触觉活跃态并刷新环境快照（若已 [release] 销毁则严格拒绝恢复）。
     */
    fun onResume() {
        lifecycleController.onResume()
        if (!isReleased) {
            refreshAudioEnvironment()
        }
    }

    private fun drainPendingUnmappedSounds(
        pool: SoundPool,
        loadedMap: Map<MechanicalSound, Int>,
    ) {
        if (pendingUnmappedSounds.isEmpty() || !soundEnabled || !lifecycleController.isActive || isReleased) {
            pendingUnmappedSounds.clear()
            return
        }
        val entries = pendingUnmappedSounds.entries.toList()
        pendingUnmappedSounds.clear()
        for ((sound, pending) in entries) {
            val sampleId = loadedMap[sound] ?: continue
            if (sampleId == 0) continue
            if (loadedSoundIds.contains(sampleId)) {
                playLoadedSampleDirect(pool, sound, sampleId, pending.volume, pending.rate)
            } else {
                pendingSoundPlays[sampleId] = pending
                // 双重校验防止 OnLoadCompleteListener 竞态导致冷启动首秒丢音
                if (loadedSoundIds.contains(sampleId)) {
                    val raced = pendingSoundPlays.remove(sampleId)
                    if (raced != null) {
                        playLoadedSampleDirect(pool, sound, sampleId, raced.volume, raced.rate)
                    }
                }
            }
        }
    }

    private fun playLoadedSampleDirect(
        pool: SoundPool,
        sound: MechanicalSound,
        sampleId: Int,
        volume: Float,
        rate: Float,
    ) {
        if (!soundEnabled || !lifecycleController.isActive || isReleased) return
        val clampedVol = volume.coerceIn(0f, 1f)
        val clampedRate = rate.coerceIn(0.7f, 1.4f)
        runCatching {
            val streamId = pool.play(sampleId, clampedVol, clampedVol, 1, 0, clampedRate)
            if (streamId == 0) {
                Log.w(TAG, "SoundPool.play 返回 0: sound=$sound, sampleId=$sampleId, vol=$clampedVol")
            }
        }.onFailure { error ->
            Log.w(TAG, "SoundPool.play 异常: sound=$sound", error)
        }
    }

    private fun playSoundPoolInternal(sound: MechanicalSound, effectiveVolume: Float, rate: Float) {
        if (!soundEnabled || !lifecycleController.isActive || isReleased) return
        if (!effectiveVolume.isFinite() || effectiveVolume <= 0f) return
        val pool = soundPool ?: return
        val clampedVol = effectiveVolume.coerceIn(0f, 1f)
        val clampedRate = rate.coerceIn(0.7f, 1.4f)
        val id = soundIds[sound]
        if (id == null || id == 0) {
            // 冷启动首秒后台尚未完成 pool.load 时先入队挂起，加载完毕立即补播，杜绝首秒丢音
            pendingUnmappedSounds[sound] = PendingSoundPlay(volume = clampedVol, rate = clampedRate)
            val recheckedId = soundIds[sound]
            if (recheckedId != null && recheckedId != 0) {
                val pending = pendingUnmappedSounds.remove(sound) ?: return
                if (loadedSoundIds.contains(recheckedId)) {
                    playLoadedSampleDirect(pool, sound, recheckedId, pending.volume, pending.rate)
                } else {
                    pendingSoundPlays[recheckedId] = pending
                }
            }
            return
        }
        if (!loadedSoundIds.contains(id)) {
            pendingSoundPlays[id] = PendingSoundPlay(volume = clampedVol, rate = clampedRate)
            if (loadedSoundIds.contains(id)) {
                val raced = pendingSoundPlays.remove(id)
                if (raced != null) {
                    playLoadedSampleDirect(pool, sound, id, raced.volume, raced.rate)
                }
            }
            return
        }
        playLoadedSampleDirect(pool, sound, id, clampedVol, clampedRate)
    }

    private fun vibratePredefinedFallback(cue: HapticCue) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            val effect = when (cue) {
                HapticCue.TICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                HapticCue.CLICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                HapticCue.CONFIRM -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                HapticCue.HEAVY_THUD -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            }
            v.vibrate(effect)
        }
    }

    private fun hapticInternal(cue: HapticCue) {
        if (!hapticsEnabled || !lifecycleController.isActive || isReleased) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val tier = HapticRestraintPolicy.tierForCue(cue)
        val nowMs = System.nanoTime() / 1_000_000L
        val gate = hapticRestraintGate.tryAcquire(
            tier = tier,
            nowMs = nowMs,
            renderTier = activeRenderTier,
            isReducedMotion = reducedMotionEnabled,
        )
        if (!gate.allowed) return

        runCatching {
            val primitiveId = when (cue) {
                HapticCue.TICK -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                HapticCue.CLICK -> VibrationEffect.Composition.PRIMITIVE_CLICK
                HapticCue.CONFIRM -> VibrationEffect.Composition.PRIMITIVE_CLICK
                HapticCue.HEAVY_THUD -> VibrationEffect.Composition.PRIMITIVE_THUD
            }
            val rawScale = when (cue) {
                HapticCue.TICK -> 0.44f
                HapticCue.CLICK -> 0.62f
                HapticCue.CONFIRM -> 0.68f
                HapticCue.HEAVY_THUD -> 0.78f
            }
            val restrainedScale = HapticRestraintPolicy.restrainPrimitiveScale(
                rawScale = rawScale,
                tier = tier,
                burstAttenuation = gate.burstAttenuation,
            )
            if (v.areAllPrimitivesSupported(primitiveId)) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(primitiveId, restrainedScale, 0)
                    .compose()
                v.vibrate(comp)
            } else if (v.hasAmplitudeControl()) {
                val durationMs = HapticRestraintPolicy.restrainPulseDurationMs(
                    rawDurationMs = if (cue == HapticCue.TICK) 5L else 11L,
                    tier = tier,
                )
                val rawAmp = when (cue) {
                    HapticCue.TICK -> 96
                    HapticCue.CLICK -> 148
                    HapticCue.CONFIRM -> 160
                    HapticCue.HEAVY_THUD -> 188
                }
                val restrainedAmp = HapticRestraintPolicy.restrainWaveformAmplitude(
                    rawAmplitude = rawAmp,
                    tier = tier,
                    burstAttenuation = gate.burstAttenuation,
                )
                v.vibrate(VibrationEffect.createOneShot(durationMs, restrainedAmp))
            } else {
                vibratePredefinedFallback(cue)
            }
        }.onFailure {
            vibratePredefinedFallback(cue)
        }
    }

    fun play(sound: MechanicalSound, volume: Float = 0.85f, rate: Float = 1.0f) {
        if (!soundEnabled || !lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(event = mapMechanicalSoundEvent(sound), velocityNormalized = 0.5f)
        if (!decision.allowAudio) return
        val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(volume, decision.audioGain)
        if (effectiveVolume <= 0f) return
        playSoundPoolInternal(sound, effectiveVolume, rate)
    }

    fun haptic(cue: HapticCue) {
        if (!hapticsEnabled || !lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(event = mapHapticCueEvent(cue), velocityNormalized = 0.5f)
        if (!decision.allowHaptic) return
        hapticInternal(cue)
    }

    fun feedback(sound: MechanicalSound, cue: HapticCue, volume: Float = 0.85f, rate: Float = 1.0f) {
        if ((!soundEnabled && !hapticsEnabled) || !lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(event = mapMechanicalSoundEvent(sound), velocityNormalized = 0.55f)
        if (decision.allowAudio) {
            val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(volume, decision.audioGain)
            if (effectiveVolume > 0f) {
                playSoundPoolInternal(sound, effectiveVolume, rate)
            }
        }
        if (decision.allowHaptic) {
            hapticInternal(cue)
        }
    }

    /**
     * 1. Pico Cam 轻脆机械快门：18ms 弹簧撞针高音瞬态 + 清脆 PRIMITIVE_CLICK + 18ms 微延迟 PRIMITIVE_TICK。
     */
    fun playPicoShutter() {
        if (!lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(
            event = TactileAcousticEvent.SHUTTER_RELEASE,
            velocityNormalized = 0.85f,
        )
        if (!decision.shouldEmitAnything) return
        if (hapticsEnabled && decision.allowHaptic) {
            val primaryScale = (0.78f * decision.hapticIntensity / TactileAcousticEvent.SHUTTER_RELEASE.baseHapticIntensity)
                .coerceIn(0.25f, 1.0f)
            val secondaryScale = (0.42f * decision.hapticIntensity / TactileAcousticEvent.SHUTTER_RELEASE.baseHapticIntensity)
                .coerceIn(0.18f, 0.85f)
            vibrateCompositionWithFallback(
                primitives = listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, primaryScale, 0),
                    HapticPrimitiveStep(
                        VibrationEffect.Composition.PRIMITIVE_TICK,
                        secondaryScale,
                        TactileAcousticContract.PICO_SHUTTER_TRANSIENT_MS,
                    ),
                ),
                fallbackTimings = longArrayOf(0L, 14L, 14L, 8L),
                fallbackAmplitudes = intArrayOf(
                    0,
                    (primaryScale * 250f).roundToInt().coerceIn(56, 220),
                    0,
                    (secondaryScale * 240f).roundToInt().coerceIn(42, 160),
                ),
                fallbackCue = HapticCue.CLICK,
                tier = HapticRestraintTier.CRITICAL_MECHANICAL,
            )
        }
        if (soundEnabled && decision.allowAudio) {
            val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(0.96f, decision.audioGain)
            if (effectiveVolume > 0f) {
                playMechanicalPcmAsync(volume = effectiveVolume) { pcmBank.picoShutter }
            }
        }
    }

    /**
     * 2A. Pro 机械快门半按预压微触觉：轻柔阻尼预张力脉冲（严格零快门音，受热降级与系统触觉开关约束）。
     */
    fun playProShutterHalfPress(renderTier: CraftRenderTier = activeRenderTier) {
        if (!lifecycleController.isActive || isReleased) return
        val policy = currentTactilePolicy()
        val outputPolicy = UnifiedTactileAndAcousticChoreographyContract.evaluateOutputPolicy(
            event = TactileAcousticEvent.SHUTTER_RELEASE,
            spec = currentPolitenessSpec(renderTier),
        )
        if (!outputPolicy.allowHaptic) return
        val profile = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
            stage = ShutterPressStage.HALF_PRESS_PRELOAD,
            dispatchPolicy = policy,
            renderTier = renderTier,
            isProMode = true,
        )
        if (hapticsEnabled && profile.enableHaptics && profile.hapticScale > 0f) {
            val gatedScale = (profile.hapticScale * (outputPolicy.hapticIntensity / TactileAcousticEvent.SHUTTER_RELEASE.baseHapticIntensity))
                .coerceIn(0.18f, 1.0f)
            val amp = (gatedScale * 180f).roundToInt().coerceIn(36, 180)
            vibrateCompositionWithFallback(
                primitives = listOf(
                    HapticPrimitiveStep(
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                        gatedScale,
                        0,
                    ),
                ),
                fallbackTimings = longArrayOf(0L, 7L),
                fallbackAmplitudes = intArrayOf(0, amp),
                fallbackCue = HapticCue.TICK,
                tier = HapticRestraintTier.CRITICAL_MECHANICAL,
            )
        }
    }

    /**
     * 2B. (Not Boring) Camera 专业镜间叶片快门：两段式金属撞击与回弹 + 静音/热降级耦合包络。
     */
    fun playProLeafShutter(renderTier: CraftRenderTier = activeRenderTier) {
        if (!lifecycleController.isActive || isReleased) return
        val policy = currentTactilePolicy()
        val decision = evaluateChoreography(
            event = TactileAcousticEvent.SHUTTER_RELEASE,
            velocityNormalized = 1.0f,
            renderTier = renderTier,
        )
        if (!decision.shouldEmitAnything) return
        val profile = ProOpticalDialAndHapticsContract.resolveShutterTactileProfile(
            stage = ShutterPressStage.FULL_PRESS_RELEASE,
            dispatchPolicy = policy,
            renderTier = renderTier,
            isProMode = true,
        )
        if (hapticsEnabled && profile.enableHaptics && decision.allowHaptic) {
            val intensityRatio = (decision.hapticIntensity / TactileAcousticEvent.SHUTTER_RELEASE.baseHapticIntensity)
                .coerceIn(0.35f, 1.0f)
            val primaryScale = (profile.hapticScale * intensityRatio).coerceIn(0.28f, 1.0f)
            val reboundScale = (profile.reboundHapticScale * intensityRatio).coerceIn(0.22f, 0.92f)
            val primaryAmp = (primaryScale * 255f).roundToInt().coerceIn(64, 240)
            val reboundAmp = (reboundScale * 240f).roundToInt().coerceIn(48, 200)
            vibrateCompositionWithFallback(
                primitives = listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_THUD, primaryScale, 0),
                    HapticPrimitiveStep(
                        VibrationEffect.Composition.PRIMITIVE_CLICK,
                        reboundScale,
                        profile.reboundDelayMs,
                    ),
                ),
                fallbackTimings = longArrayOf(0L, 18L, profile.reboundDelayMs.toLong().coerceAtLeast(16L), 12L),
                fallbackAmplitudes = intArrayOf(0, primaryAmp, 0, reboundAmp),
                fallbackCue = HapticCue.HEAVY_THUD,
                tier = HapticRestraintTier.CRITICAL_MECHANICAL,
            )
        }
        if (soundEnabled && profile.enableAudio && decision.allowAudio) {
            val effectiveGain = AudioModeRespectContract.computeVelocityGainScale(profile.audioGain, decision.audioGain)
            if (effectiveGain > 0f) {
                playMechanicalPcmAsync(volume = effectiveGain) { pcmBank.proLeafShutter }
            }
        }
    }

    /**
     * 2C. 光学刻度滚轮磁吸归零中心清脆双击确认（如 `0.0 EV` 或 `1.0×` 基准锚点）：
     * - 独特双段清脆微脉冲（`PRIMITIVE_CLICK` + 22ms `PRIMITIVE_TICK`）区分普通棘轮细刻度；
     * - 声学严格遵守 `AudioModeRespectContract` 与 `UnifiedTactileAndAcousticChoreographyContract` 唯一权威礼貌策略。
     */
    fun playDialZeroCenterConfirm() {
        if (!lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(
            event = TactileAcousticEvent.DIAL_MICRO_DETENT,
            velocityNormalized = 0.72f,
        )
        if (!decision.shouldEmitAnything) return
        if (hapticsEnabled && decision.allowHaptic) {
            vibrateCompositionWithFallback(
                primitives = listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, (0.72f * decision.hapticIntensity / 0.48f).coerceIn(0.24f, 0.85f), 0),
                    HapticPrimitiveStep(
                        VibrationEffect.Composition.PRIMITIVE_TICK,
                        (0.48f * decision.hapticIntensity / 0.48f).coerceIn(0.18f, 0.65f),
                        ProOpticalDialAndHapticsContract.ZERO_CENTER_DOUBLE_CLICK_DELAY_MS,
                    ),
                ),
                fallbackTimings = longArrayOf(
                    0L,
                    10L,
                    ProOpticalDialAndHapticsContract.ZERO_CENTER_DOUBLE_CLICK_DELAY_MS.toLong(),
                    8L,
                ),
                fallbackAmplitudes = intArrayOf(0, 186, 0, 128),
                fallbackCue = HapticCue.CLICK,
                tier = HapticRestraintTier.CRITICAL_MECHANICAL,
            )
        }
        if (soundEnabled && decision.allowAudio) {
            val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(0.76f, decision.audioGain)
            if (effectiveVolume > 0f) {
                playSoundPoolInternal(MechanicalSound.VELVET_LATCH, effectiveVolume = effectiveVolume, rate = decision.pitchMultiplier)
            }
        }
    }

    /**
     * 3. CNC 金属滚花滚轮 / 变焦 / 对焦环速度映射棘轮刻槽音（内置热降级自适应冷却窗、触觉克制门控与零 GC 缓冲复用）。
     */
    fun playKnurledWheelTick(velocityNormalized: Float) {
        if ((!soundEnabled && !hapticsEnabled) || !lifecycleController.isActive || isReleased) return
        val nowMs = System.nanoTime() / 1_000_000L
        val decision = choreographyLimiter.evaluate(
            event = TactileAcousticEvent.DIAL_MICRO_DETENT,
            nowMs = nowMs,
            spec = currentPolitenessSpec(),
            velocityNormalized = velocityNormalized,
        )
        if (!decision.shouldEmitAnything) return
        if (!tryAcquireWheelTickSlot(nowMs, decision.minCooldownMs)) return

        val params = TactileAcousticContract.mapWheelVelocity(velocityNormalized)
        if (hapticsEnabled && decision.allowHaptic) {
            val primitive = if (params.useCrispTick) {
                VibrationEffect.Composition.PRIMITIVE_TICK
            } else {
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            }
            val scale = ((0.26f + 0.44f * params.velocityNormalized) * (decision.hapticIntensity / TactileAcousticEvent.DIAL_MICRO_DETENT.baseHapticIntensity))
                .coerceIn(0.18f, 0.74f)
            val amp = (scale * 220f).roundToInt().coerceIn(42, 220)
            vibrateCompositionWithFallback(
                primitives = listOf(HapticPrimitiveStep(primitive, scale, 0)),
                fallbackTimings = longArrayOf(0L, 6L),
                fallbackAmplitudes = intArrayOf(0, amp),
                fallbackCue = HapticCue.TICK,
                tier = HapticRestraintTier.HIGH_FREQUENCY_MICRO,
            )
        }
        if (soundEnabled && decision.allowAudio) {
            val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(0.88f, decision.audioGain)
            if (effectiveVolume > 0f) {
                val bucket = decision.velocityBucket.coerceIn(0, pcmBank.wheelTickBuckets.lastIndex)
                playMechanicalPcmAsync(volume = effectiveVolume) {
                    pcmBank.wheelTickBuckets[bucket]
                }
            }
        }
    }

    /**
     * 4. 双摄 PiP 四角磁吸落位：低频软阻尼磁吸「嗒」声 + PRIMITIVE_THUD 组合触觉。
     */
    fun playMagneticCornerSnap() {
        if (!lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(
            event = TactileAcousticEvent.PIP_MAGNETIC_SNAP,
            velocityNormalized = 0.65f,
        )
        if (!decision.shouldEmitAnything) return
        if (hapticsEnabled && decision.allowHaptic) {
            vibrateCompositionWithFallback(
                primitives = listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_THUD, decision.hapticIntensity.coerceIn(0.24f, 0.85f), 0),
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, (decision.hapticIntensity * 0.48f).coerceIn(0.15f, 0.50f), 16),
                ),
                fallbackTimings = longArrayOf(0L, 14L, 12L, 8L),
                fallbackAmplitudes = intArrayOf(0, 168, 0, 82),
                fallbackCue = HapticCue.CLICK,
                tier = HapticRestraintTier.CRITICAL_MECHANICAL,
            )
        }
        if (soundEnabled && decision.allowAudio) {
            val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(0.88f, decision.audioGain)
            if (effectiveVolume > 0f) {
                playMechanicalPcmAsync(volume = effectiveVolume) { pcmBank.magneticCornerSnap }
            }
        }
    }

    /**
     * 5. 首页 3D 照片卡组切卡落位：极轻柔纸卡微阻尼与克制触觉。
     */
    fun playDeckCardDetent() {
        if (!lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(
            event = TactileAcousticEvent.GALLERY_CARD_SETTLE,
            velocityNormalized = 0.50f,
        )
        if (!decision.shouldEmitAnything) return
        if (hapticsEnabled && decision.allowHaptic) {
            vibrateCompositionWithFallback(
                primitives = listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, decision.hapticIntensity.coerceIn(0.16f, 0.55f), 0),
                ),
                fallbackTimings = longArrayOf(0L, 6L),
                fallbackAmplitudes = intArrayOf(0, (decision.hapticIntensity * 220f).roundToInt().coerceIn(42, 128)),
                fallbackCue = HapticCue.TICK,
                tier = HapticRestraintTier.HIGH_FREQUENCY_MICRO,
            )
        }
        if (soundEnabled && decision.allowAudio) {
            val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(0.82f, decision.audioGain)
            if (effectiveVolume > 0f) {
                playMechanicalPcmAsync(volume = effectiveVolume) { pcmBank.deckCardDetent }
            }
        }
    }

    /**
     * 6. 暗房底片库抽屉 58%↔92% 档位金属滑轨锁扣微触觉与轻响。
     */
    fun playDarkroomDrawerLatch(expanded: Boolean) {
        if (!lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(
            event = TactileAcousticEvent.DARKROOM_FILM_TAP,
            velocityNormalized = if (expanded) 0.70f else 0.45f,
        )
        if (!decision.shouldEmitAnything) return
        if (hapticsEnabled && decision.allowHaptic) {
            val ratio = (decision.hapticIntensity / TactileAcousticEvent.DARKROOM_FILM_TAP.baseHapticIntensity).coerceIn(0.35f, 1.0f)
            val primitives = if (expanded) {
                listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, (0.36f * ratio).coerceIn(0.16f, 0.60f), 0),
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, (0.48f * ratio).coerceIn(0.20f, 0.72f), 22),
                )
            } else {
                listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, (0.42f * ratio).coerceIn(0.18f, 0.64f), 0),
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_THUD, (0.32f * ratio).coerceIn(0.15f, 0.56f), 18),
                )
            }
            vibrateCompositionWithFallback(
                primitives = primitives,
                fallbackTimings = longArrayOf(0L, 10L, 16L, 10L),
                fallbackAmplitudes = if (expanded) intArrayOf(0, 110, 0, 148) else intArrayOf(0, 128, 0, 96),
                fallbackCue = HapticCue.TICK,
                tier = HapticRestraintTier.CRITICAL_MECHANICAL,
            )
        }
        if (soundEnabled && decision.allowAudio) {
            val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(0.84f, decision.audioGain)
            if (effectiveVolume > 0f) {
                playMechanicalPcmAsync(volume = effectiveVolume) {
                    if (expanded) pcmBank.darkroomLatchExpand else pcmBank.darkroomLatchCollapse
                }
            }
        }
    }

    /**
     * 7. 显影入框落定温润克制提示音与微触觉。
     */
    fun playDevelopCompleteChime() {
        if (!lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(
            event = TactileAcousticEvent.DEVELOP_COALESCE_LOCK,
            velocityNormalized = 0.60f,
        )
        if (!decision.shouldEmitAnything) return
        if (hapticsEnabled && decision.allowHaptic) {
            vibrateCompositionWithFallback(
                primitives = listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, decision.hapticIntensity.coerceIn(0.16f, 0.55f), 0),
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, (decision.hapticIntensity * 0.80f).coerceIn(0.14f, 0.48f), 24),
                ),
                fallbackTimings = longArrayOf(0L, 10L, 20L, 12L),
                fallbackAmplitudes = intArrayOf(0, 92, 0, 76),
                fallbackCue = HapticCue.TICK,
                tier = HapticRestraintTier.CRITICAL_MECHANICAL,
            )
        }
        if (soundEnabled && decision.allowAudio) {
            val effectiveVolume = AudioModeRespectContract.computeVelocityGainScale(0.86f, decision.audioGain)
            if (effectiveVolume > 0f) {
                playChimePcmAsync(volume = effectiveVolume) { pcmBank.developCompleteChime }
            }
        }
    }

    /**
     * 8. iOS Paper 手账实体画具触觉与轻柔声景分发：
     *    - 严格经 [PaperTactileCueSpec.resolveDispatchPlan] 联合 [UnifiedTactileAndAcousticChoreographyContract]
     *      静音/震动礼貌规范、[CraftRenderTier] 热/省电降载与防抖节流仲裁；
     *    - 分别映射画具切换弹起、墨水轻触、贴纸柔韧落纸、Rewind 机械棘轮步进与托盘磁吸阻尼。
     */
    fun playPaperJournalCue(
        cue: PaperTactileCue,
        renderTier: CraftRenderTier = activeRenderTier,
    ) {
        if ((!soundEnabled && !hapticsEnabled) || !lifecycleController.isActive || isReleased) return
        val nowMs = System.nanoTime() / 1_000_000L
        val decision = choreographyLimiter.evaluate(
            event = TactileAcousticEvent.PAPER_TOOL_CLICK,
            nowMs = nowMs,
            spec = currentPolitenessSpec(renderTier),
            velocityNormalized = 0.55f,
        )
        if (!decision.shouldEmitAnything) return
        val slotIndex = cue.ordinal
        val lastMs = lastPaperCueTimestampsMs.get(slotIndex)
        val policy = currentTactilePolicy()
        val plan = PaperTactileCueSpec.resolveDispatchPlan(
            cue = cue,
            dispatchPolicy = policy,
            renderTier = renderTier,
            nowMs = nowMs,
            lastTriggeredMs = lastMs,
            hapticsEnabled = hapticsEnabled && decision.allowHaptic,
            soundEnabled = soundEnabled && decision.allowAudio,
        )
        if (plan.isThrottled) return
        if (!lastPaperCueTimestampsMs.compareAndSet(slotIndex, lastMs, nowMs)) return

        if (plan.shouldPlayHaptic && decision.allowHaptic) {
            val intensity = plan.hapticIntensity
            val primitives = when (cue) {
                PaperTactileCue.TOOL_SWITCH -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, (intensity * 0.72f).coerceIn(0.15f, 1f), 0),
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, intensity, plan.secondaryDelayMs),
                )
                PaperTactileCue.INK_SELECT -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, intensity, 0),
                )
                PaperTactileCue.STICKER_PLACE -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_THUD, (intensity * 0.76f).coerceIn(0.15f, 1f), 0),
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, (intensity * 0.55f).coerceIn(0.12f, 1f), plan.secondaryDelayMs),
                )
                PaperTactileCue.REWIND_STEP -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, intensity, 0),
                )
                PaperTactileCue.TRAY_TOGGLE -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, (intensity * 0.78f).coerceIn(0.15f, 1f), 0),
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_THUD, (intensity * 0.58f).coerceIn(0.12f, 1f), plan.secondaryDelayMs),
                )
            }
            val fallbackTimings = if (plan.secondaryDelayMs > 0 && plan.secondaryAmplitude > 0) {
                longArrayOf(0L, plan.primaryDurationMs, plan.secondaryDelayMs.toLong(), 8L)
            } else {
                longArrayOf(0L, plan.primaryDurationMs)
            }
            val fallbackAmplitudes = if (plan.secondaryDelayMs > 0 && plan.secondaryAmplitude > 0) {
                intArrayOf(0, plan.primaryAmplitude, 0, plan.secondaryAmplitude)
            } else {
                intArrayOf(0, plan.primaryAmplitude)
            }
            val paperTier = when (cue) {
                PaperTactileCue.STICKER_PLACE,
                PaperTactileCue.TRAY_TOGGLE,
                -> HapticRestraintTier.CRITICAL_MECHANICAL
                PaperTactileCue.TOOL_SWITCH,
                PaperTactileCue.INK_SELECT,
                PaperTactileCue.REWIND_STEP,
                -> HapticRestraintTier.HIGH_FREQUENCY_MICRO
            }
            vibrateCompositionWithFallback(
                primitives = primitives,
                fallbackTimings = fallbackTimings,
                fallbackAmplitudes = fallbackAmplitudes,
                fallbackCue = HapticCue.TICK,
                tier = paperTier,
            )
        }

        if (plan.shouldPlaySound && decision.allowAudio && plan.soundGain > 0f) {
            val gatedGain = AudioModeRespectContract.computeVelocityGainScale(plan.soundGain, decision.audioGain)
            if (gatedGain > 0f) {
                when (cue) {
                    PaperTactileCue.TOOL_SWITCH -> {
                        playMechanicalPcmAsync(volume = gatedGain) {
                            pcmBank.wheelTickBuckets[5.coerceAtMost(pcmBank.wheelTickBuckets.lastIndex)]
                        }
                    }
                    PaperTactileCue.INK_SELECT -> {
                        playMechanicalPcmAsync(volume = gatedGain) {
                            pcmBank.wheelTickBuckets[2.coerceAtMost(pcmBank.wheelTickBuckets.lastIndex)]
                        }
                    }
                    PaperTactileCue.STICKER_PLACE -> {
                        playSoundPoolInternal(MechanicalSound.PAPER_FLIP, effectiveVolume = gatedGain, rate = plan.soundRate)
                    }
                    PaperTactileCue.REWIND_STEP -> {
                        playMechanicalPcmAsync(volume = gatedGain) {
                            pcmBank.wheelTickBuckets[4.coerceAtMost(pcmBank.wheelTickBuckets.lastIndex)]
                        }
                    }
                    PaperTactileCue.TRAY_TOGGLE -> {
                        playSoundPoolInternal(MechanicalSound.VELVET_LATCH, effectiveVolume = gatedGain, rate = plan.soundRate)
                    }
                }
            }
        }
    }

    /**
     * 9. 暗房接触印相底片库统一触觉与声景防抖分发：
     *    - 经 [DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse] 与
     *      [UnifiedTactileAndAcousticChoreographyContract] 联合仲裁最小防抖、静音礼貌及热降级风暴抑制。
     */
    fun playDarkroomTactileEvent(
        event: DarkroomTactileEvent,
        renderTier: CraftRenderTier = activeRenderTier,
        scrollVelocityPxPerSec: Float = 0f,
    ) {
        if ((!soundEnabled && !hapticsEnabled) || !lifecycleController.isActive || isReleased) return
        val nowMs = System.nanoTime() / 1_000_000L
        val velocityNorm = TactileAcousticContract.normalizeDragVelocity(scrollVelocityPxPerSec)
        val decision = choreographyLimiter.evaluate(
            event = TactileAcousticEvent.DARKROOM_FILM_TAP,
            nowMs = nowMs,
            spec = currentPolitenessSpec(renderTier),
            velocityNormalized = velocityNorm,
        )
        if (!decision.shouldEmitAnything) return
        val slotIndex = event.ordinal
        val lastMs = lastDarkroomCueTimestampsMs.get(slotIndex)
        val policy = currentTactilePolicy()
        val isSilentMode = !policy.playMechanicalSound

        val windowStart = darkroomBurstWindowStartMs.get()
        val recentPulses = if (windowStart > 0L && nowMs - windowStart in 0L..600L) {
            darkroomBurstPulseCount.get()
        } else {
            0
        }

        val cadence = DarkroomScrollPerformanceAndTactileContract.evaluateDarkroomTactilePulse(
            event = event,
            nowMs = nowMs,
            lastTriggeredMs = lastMs,
            renderTier = renderTier,
            isSilentMode = isSilentMode,
            hapticsEnabled = hapticsEnabled && policy.playHaptics && decision.allowHaptic,
            soundEnabled = soundEnabled && policy.playMechanicalSound && decision.allowAudio,
            scrollVelocityPxPerSec = scrollVelocityPxPerSec,
            recentPulseCountInWindow = recentPulses,
        )
        if (cadence.suppressedByDebounce || cadence.suppressedByThermalStorm) return
        if (!lastDarkroomCueTimestampsMs.compareAndSet(slotIndex, lastMs, nowMs)) return

        if (windowStart <= 0L || nowMs - windowStart > 600L || nowMs < windowStart) {
            darkroomBurstWindowStartMs.set(nowMs)
            darkroomBurstPulseCount.set(1)
        } else {
            darkroomBurstPulseCount.incrementAndGet()
        }

        if (cadence.shouldEmitHaptic && decision.allowHaptic) {
            val intensity = cadence.hapticIntensity
            val amp = (intensity * 220f).roundToInt().coerceIn(36, 220)
            val primitives = when (event) {
                DarkroomTactileEvent.MULTI_SELECT_TOGGLE -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, intensity, 0),
                )
                DarkroomTactileEvent.SELECT_ALL_OR_CLEAR -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, intensity, 0),
                )
                DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, intensity, 0),
                )
                DarkroomTactileEvent.DELETE_CONFIRM -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_THUD, intensity, 0),
                )
                DarkroomTactileEvent.BATCH_IMPORT_COMPLETE -> listOf(
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_CLICK, (intensity * 0.85f).coerceIn(0.2f, 1f), 0),
                    HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, intensity, 26),
                )
            }
            val fallbackTimings = if (event == DarkroomTactileEvent.BATCH_IMPORT_COMPLETE) {
                longArrayOf(0L, 12L, 26L, 9L)
            } else {
                longArrayOf(0L, 9L)
            }
            val fallbackAmplitudes = if (event == DarkroomTactileEvent.BATCH_IMPORT_COMPLETE) {
                intArrayOf(0, amp, 0, (amp * 0.72f).roundToInt().coerceIn(32, 180))
            } else {
                intArrayOf(0, amp)
            }
            val fallbackCue = when (event) {
                DarkroomTactileEvent.DELETE_CONFIRM -> HapticCue.HEAVY_THUD
                DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE,
                DarkroomTactileEvent.BATCH_IMPORT_COMPLETE,
                -> HapticCue.CLICK
                else -> HapticCue.TICK
            }
            val darkroomTier = when (event) {
                DarkroomTactileEvent.MULTI_SELECT_TOGGLE,
                DarkroomTactileEvent.SELECT_ALL_OR_CLEAR,
                -> HapticRestraintTier.HIGH_FREQUENCY_MICRO
                DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE,
                DarkroomTactileEvent.DELETE_CONFIRM,
                DarkroomTactileEvent.BATCH_IMPORT_COMPLETE,
                -> HapticRestraintTier.CRITICAL_MECHANICAL
            }
            vibrateCompositionWithFallback(
                primitives = primitives,
                fallbackTimings = fallbackTimings,
                fallbackAmplitudes = fallbackAmplitudes,
                fallbackCue = fallbackCue,
                tier = darkroomTier,
            )
        }

        if (cadence.shouldEmitSound && decision.allowAudio && cadence.soundVolume > 0f) {
            val effectiveVol = AudioModeRespectContract.computeVelocityGainScale(
                cadence.soundVolume,
                decision.audioGain,
            )
            if (effectiveVol > 0f) {
                when (event) {
                    DarkroomTactileEvent.MULTI_SELECT_TOGGLE -> {
                        playSoundPoolInternal(MechanicalSound.DIAL_TICK, effectiveVolume = effectiveVol, rate = 1.04f)
                    }
                    DarkroomTactileEvent.SELECT_ALL_OR_CLEAR -> {
                        playSoundPoolInternal(MechanicalSound.DIAL_TICK, effectiveVolume = effectiveVol, rate = 0.94f)
                    }
                    DarkroomTactileEvent.LOUPE_PEEK_ACTIVATE -> {
                        playSoundPoolInternal(MechanicalSound.DIAL_TICK, effectiveVolume = effectiveVol, rate = 1.0f)
                    }
                    DarkroomTactileEvent.DELETE_CONFIRM -> {
                        playSoundPoolInternal(MechanicalSound.BRASS_STAMP_THUD, effectiveVolume = effectiveVol, rate = 0.96f)
                    }
                    DarkroomTactileEvent.BATCH_IMPORT_COMPLETE -> {
                        playSoundPoolInternal(MechanicalSound.VELVET_LATCH, effectiveVolume = effectiveVol, rate = 1.02f)
                    }
                }
            }
        }
    }

    /**
     * 播放 7 级照片评级专属程序化金属钟磐泛音和弦（零音频资源依赖，基于 AudioTrack MODE_STATIC）
     * 并协同 Android 13+ VibrationEffect.Composition 多段复合触觉。
     */
    fun playRatingChimeCue(rarity: PhotoRarity) {
        if (!lifecycleController.isActive || isReleased) return
        val decision = evaluateChoreography(
            event = TactileAcousticEvent.DEVELOP_COALESCE_LOCK,
            velocityNormalized = 0.75f,
        )
        if (!decision.shouldEmitAnything) return
        if (hapticsEnabled && decision.allowHaptic) {
            playRarityHapticComposition(rarity)
        }
        if (soundEnabled && decision.allowAudio && !audioSynthExecutor.isShutdown) {
            val stampVol = AudioModeRespectContract.computeVelocityGainScale(0.62f, decision.audioGain)
            if (stampVol > 0f) {
                playSoundPoolInternal(MechanicalSound.BRASS_STAMP_THUD, effectiveVolume = stampVol, rate = 0.96f + rarity.ordinal * 0.03f)
            }
            val effectiveChimeVolume = AudioModeRespectContract.computeVelocityGainScale(0.76f, decision.audioGain)
            if (effectiveChimeVolume > 0f) {
                runCatching {
                    audioSynthExecutor.execute {
                        if (!lifecycleController.isActive || isReleased) return@execute
                        runCatching {
                            val pcm = synthesizeMetallicChordPcm(rarity)
                            playChimePcmSoftReplace(pcm, volume = effectiveChimeVolume)
                        }
                    }
                }
            }
        }
    }

    private fun tryAcquireWheelTickSlot(
        nowMs: Long,
        minIntervalMs: Long = TactileAcousticContract.WHEEL_TICK_MIN_INTERVAL_MS,
    ): Boolean {
        while (true) {
            val last = lastWheelTickMs.get()
            if (!TactileAcousticContract.shouldEmitThrottledTick(nowMs, last, minIntervalMs)) {
                return false
            }
            if (lastWheelTickMs.compareAndSet(last, nowMs)) {
                return true
            }
        }
    }

    private fun playRarityHapticComposition(rarity: PhotoRarity) {
        val steps = mutableListOf(
            HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.42f, 0),
            HapticPrimitiveStep(
                VibrationEffect.Composition.PRIMITIVE_THUD,
                (0.68f + rarity.ordinal * 0.05f).coerceIn(0.68f, 1.0f),
                42,
            ),
        )
        if (rarity.ordinal >= PhotoRarity.RARE.ordinal) {
            steps.add(HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, 0.52f, 95))
        }
        if (rarity.ordinal >= PhotoRarity.EPIC.ordinal) {
            steps.add(HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.58f, 80))
        }
        if (rarity.ordinal >= PhotoRarity.LEGENDARY.ordinal) {
            steps.add(HapticPrimitiveStep(VibrationEffect.Composition.PRIMITIVE_TICK, 0.44f, 110))
        }
        vibrateCompositionWithFallback(
            primitives = steps,
            fallbackTimings = longArrayOf(0L, 12L, 38L, 14L),
            fallbackAmplitudes = intArrayOf(0, 110, 0, 180),
            fallbackCue = HapticCue.HEAVY_THUD,
            tier = HapticRestraintTier.CRITICAL_MECHANICAL,
        )
    }

    private data class HapticPrimitiveStep(
        val primitiveId: Int,
        val scale: Float,
        val delayMs: Int,
    )

    private fun vibrateCompositionWithFallback(
        primitives: List<HapticPrimitiveStep>,
        fallbackTimings: LongArray,
        fallbackAmplitudes: IntArray,
        fallbackCue: HapticCue,
        tier: HapticRestraintTier = HapticRestraintTier.CRITICAL_MECHANICAL,
    ) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val nowMs = System.nanoTime() / 1_000_000L
        val gate = hapticRestraintGate.tryAcquire(
            tier = tier,
            nowMs = nowMs,
            renderTier = activeRenderTier,
            isReducedMotion = reducedMotionEnabled,
        )
        if (!gate.allowed) return

        val restrainedTimings = HapticRestraintPolicy.restrainWaveformTimings(fallbackTimings, tier)
        val restrainedAmplitudes = HapticRestraintPolicy.restrainWaveformAmplitudes(
            amplitudes = fallbackAmplitudes,
            tier = tier,
            burstAttenuation = gate.burstAttenuation,
        )

        runCatching {
            val primitiveIds = IntArray(primitives.size) { primitives[it].primitiveId }
            if (v.areAllPrimitivesSupported(*primitiveIds)) {
                val comp = VibrationEffect.startComposition()
                for (step in primitives) {
                    val restrainedScale = HapticRestraintPolicy.restrainPrimitiveScale(
                        rawScale = step.scale,
                        tier = tier,
                        burstAttenuation = gate.burstAttenuation,
                    )
                    comp.addPrimitive(
                        step.primitiveId,
                        restrainedScale,
                        step.delayMs.coerceAtLeast(0),
                    )
                }
                v.vibrate(comp.compose())
            } else if (v.hasAmplitudeControl() && restrainedTimings.size == restrainedAmplitudes.size && restrainedTimings.isNotEmpty()) {
                v.vibrate(VibrationEffect.createWaveform(restrainedTimings, restrainedAmplitudes, -1))
            } else {
                val totalMs = HapticRestraintPolicy.restrainPulseDurationMs(
                    rawDurationMs = restrainedTimings.sum(),
                    tier = tier,
                )
                v.vibrate(VibrationEffect.createOneShot(totalMs, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }.onFailure {
            vibratePredefinedFallback(fallbackCue)
        }
    }

    private inline fun playMechanicalPcmAsync(
        volume: Float,
        crossinline provider: () -> ShortArray,
    ) {
        if (!lifecycleController.isActive || isReleased || audioSynthExecutor.isShutdown) return
        runCatching {
            audioSynthExecutor.execute {
                if (!lifecycleController.isActive || isReleased) return@execute
                runCatching {
                    val samples = provider()
                    if (samples.isNotEmpty() && lifecycleController.isActive && !isReleased) {
                        playMechanicalPcmPooled(samples, volume)
                    }
                }
            }
        }
    }

    private inline fun playChimePcmAsync(
        volume: Float,
        crossinline provider: () -> ShortArray,
    ) {
        if (!lifecycleController.isActive || isReleased || audioSynthExecutor.isShutdown) return
        runCatching {
            audioSynthExecutor.execute {
                if (!lifecycleController.isActive || isReleased) return@execute
                runCatching {
                    val samples = provider()
                    if (samples.isNotEmpty() && lifecycleController.isActive && !isReleased) {
                        playChimePcmSoftReplace(samples, volume)
                    }
                }
            }
        }
    }

    private fun buildInitializedStaticTrack(samples: ShortArray): AudioTrack? {
        val bufferBytes = samples.size * 2
        if (bufferBytes <= 0) return null
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SYNTH_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(bufferBytes)
            .build()

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            Log.w(TAG, "AudioTrack 初始化未就绪: state=${track.state}, bufferBytes=$bufferBytes")
            runCatching { track.release() }
            return null
        }
        return track
    }

    /**
     * 安全平滑回收正在播放的旧轨道：若轨道仍在播放且允许短斜坡，先按余弦曲线在 ~4ms 内归零再停止释放，
     * 避免直流台阶咔哒爆音；已自然播完的轨道直接零延迟释放。
     */
    private fun softRampDownAndRelease(entry: PooledAudioTrack, allowShortRamp: Boolean) {
        runCatching {
            val track = entry.track
            val isStillPlaying = track.playState == AudioTrack.PLAYSTATE_PLAYING &&
                (System.nanoTime() / 1_000_000L) < entry.estimatedEndMs
            if (isStillPlaying && allowShortRamp && entry.volume > 0.01f) {
                val volumes = AntiPopAudioContract.computeSoftRampVolumes(entry.volume)
                for (i in volumes.indices) {
                    track.setVolume(volumes[i])
                    if (i < volumes.lastIndex) {
                        runCatching { Thread.sleep(AntiPopAudioContract.SOFT_RAMP_STEP_DELAY_MS) }
                    }
                }
            } else {
                track.setVolume(0f)
            }
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
            track.release()
        }
    }

    /**
     * 短促机械声景安全并发短轨池播放：
     * - 最多允许 [AntiPopAudioContract.MAX_CONCURRENT_MECHANICAL_TRACKS] 条短轨自然播完至 3~5ms 归零尾斜坡；
     * - 仅在并发池满时对最旧轨道执行平滑降音回收，彻底消除高频操作硬截断爆音。
     */
    private fun playMechanicalPcmPooled(
        samples: ShortArray,
        volume: Float,
    ) {
        if (!lifecycleController.isActive || isReleased) return
        if (!volume.isFinite() || volume <= 0f) return
        val clampedVolume = volume.coerceIn(0f, 1f)
        val nowMs = System.nanoTime() / 1_000_000L

        val finishedTracks = mutableListOf<PooledAudioTrack>()
        var evictedTrack: PooledAudioTrack? = null
        synchronized(trackPoolLock) {
            val iter = mechanicalTrackPool.iterator()
            while (iter.hasNext()) {
                val existing = iter.next()
                val ended = nowMs >= existing.estimatedEndMs ||
                    runCatching { existing.track.playState != AudioTrack.PLAYSTATE_PLAYING }.getOrDefault(true)
                if (ended) {
                    iter.remove()
                    finishedTracks.add(existing)
                }
            }
            if (mechanicalTrackPool.size >= AntiPopAudioContract.MAX_CONCURRENT_MECHANICAL_TRACKS) {
                evictedTrack = mechanicalTrackPool.removeFirst()
            }
        }

        for (done in finishedTracks) {
            softRampDownAndRelease(done, allowShortRamp = false)
        }
        evictedTrack?.let { oldest ->
            softRampDownAndRelease(oldest, allowShortRamp = true)
        }

        if (!lifecycleController.isActive || isReleased) return
        val track = buildInitializedStaticTrack(samples) ?: return
        val written = track.write(samples, 0, samples.size)
        if (written <= 0) {
            Log.w(TAG, "AudioTrack.write 失败: written=$written, samples=${samples.size}")
            runCatching { track.release() }
            return
        }

        val entry = PooledAudioTrack(
            track = track,
            volume = clampedVolume,
            estimatedEndMs = (System.nanoTime() / 1_000_000L) + AntiPopAudioContract.estimateDurationMs(samples.size, SYNTH_SAMPLE_RATE),
        )
        var addedToPool = false
        synchronized(trackPoolLock) {
            if (lifecycleController.isActive && !isReleased) {
                mechanicalTrackPool.addLast(entry)
                addedToPool = true
            }
        }
        if (!addedToPool) {
            runCatching { track.release() }
            return
        }

        track.setVolume(clampedVolume)
        track.play()
    }

    /**
     * 共鸣提示音通道平滑替换播放：替换前对旧共鸣轨施加短斜坡降音，消除切音咔哒声。
     */
    private fun playChimePcmSoftReplace(
        samples: ShortArray,
        volume: Float,
    ) {
        if (!lifecycleController.isActive || isReleased) return
        if (!volume.isFinite() || volume <= 0f) return
        val clampedVolume = volume.coerceIn(0f, 1f)
        val track = buildInitializedStaticTrack(samples) ?: return
        if (!lifecycleController.isActive || isReleased) {
            runCatching { track.release() }
            return
        }

        val written = track.write(samples, 0, samples.size)
        if (written <= 0) {
            Log.w(TAG, "AudioTrack.write 失败: written=$written, samples=${samples.size}")
            runCatching { track.release() }
            return
        }

        val entry = PooledAudioTrack(
            track = track,
            volume = clampedVolume,
            estimatedEndMs = (System.nanoTime() / 1_000_000L) + AntiPopAudioContract.estimateDurationMs(samples.size, SYNTH_SAMPLE_RATE),
        )
        val prev = activeChimeTrack.getAndSet(entry)
        if (prev != null) {
            softRampDownAndRelease(prev, allowShortRamp = true)
        }

        if (isReleased || !lifecycleController.isActive) {
            if (activeChimeTrack.compareAndSet(entry, null)) {
                runCatching { track.release() }
            }
            return
        }

        track.setVolume(clampedVolume)
        track.play()
    }

    private fun releaseTransientAudioTracks() {
        val toRelease = mutableListOf<PooledAudioTrack>()
        synchronized(trackPoolLock) {
            toRelease.addAll(mechanicalTrackPool)
            mechanicalTrackPool.clear()
        }
        for (entry in toRelease) {
            softRampDownAndRelease(entry, allowShortRamp = false)
        }
        activeChimeTrack.getAndSet(null)?.let { entry ->
            softRampDownAndRelease(entry, allowShortRamp = false)
        }
    }

    /**
     * 幂等释放全部底层音频资源与合成线程池：
     * 无论被 `onDestroy`、`onDispose` 或并发路径调用多少次，底层 `SoundPool`/`AudioTrack`/`Executor` 精确仅释放一次。
     */
    fun release() {
        releaseGuard.releaseOnce {
            lifecycleController.onDispose {
                hapticRestraintGate.reset()
                loadedSoundIds.clear()
                pendingSoundPlays.clear()
                pendingUnmappedSounds.clear()
                runCatching { soundPool?.release() }
                releaseTransientAudioTracks()
                runCatching { audioSynthExecutor.shutdownNow() }
            }
        }
    }

    companion object {
        private const val TAG = "TactileEngine"
        private const val SYNTH_SAMPLE_RATE = TactileAcousticContract.SAMPLE_RATE

        /**
         * 程序化合成 7 级稀有度金属钟磐泛音和弦 PCM（纯数学合成，支持 JVM 单元测试验证）。
         * - COMMON：单音精钢叮鸣
         * - UNCOMMON：纯五度古铜双音
         * - RARE：晴空大三和弦
         * - ARTIFACT：星辉大七和弦
         * - EPIC：熔铜宏阔九和弦
         * - LEGENDARY：鎏金错峰琶音钟磐
         * - MYTHIC：极光全泛音拍频颤音共鸣
         */
        internal fun synthesizeMetallicChordPcm(rarity: PhotoRarity): ShortArray {
            val durationSec = when (rarity) {
                PhotoRarity.COMMON -> 0.56f
                PhotoRarity.UNCOMMON -> 0.68f
                PhotoRarity.RARE -> 0.80f
                PhotoRarity.ARTIFACT -> 0.92f
                PhotoRarity.EPIC -> 1.04f
                PhotoRarity.LEGENDARY -> 1.18f
                PhotoRarity.MYTHIC -> 1.36f
            }
            val notesHz = when (rarity) {
                PhotoRarity.COMMON -> doubleArrayOf(523.25) // C5 精钢单音
                PhotoRarity.UNCOMMON -> doubleArrayOf(523.25, 783.99) // C5 + G5 古铜五度
                PhotoRarity.RARE -> doubleArrayOf(523.25, 659.25, 783.99) // C5 + E5 + G5
                PhotoRarity.ARTIFACT -> doubleArrayOf(523.25, 659.25, 783.99, 987.77) // Cmaj7
                PhotoRarity.EPIC -> doubleArrayOf(261.63, 392.00, 587.33, 659.25, 987.77) // Cmaj9
                PhotoRarity.LEGENDARY -> doubleArrayOf(261.63, 392.00, 523.25, 659.25, 783.99, 1174.66)
                PhotoRarity.MYTHIC -> doubleArrayOf(261.63, 392.00, 523.25, 659.25, 783.99, 987.77, 1318.51, 1567.98)
            }
            val staggerSec = when (rarity) {
                PhotoRarity.COMMON -> 0.0
                PhotoRarity.UNCOMMON -> 0.022
                PhotoRarity.RARE -> 0.028
                PhotoRarity.ARTIFACT -> 0.032
                PhotoRarity.EPIC -> 0.036
                PhotoRarity.LEGENDARY -> 0.040
                PhotoRarity.MYTHIC -> 0.038
            }
            val shimmerDepth = if (rarity == PhotoRarity.MYTHIC) 0.16 else if (rarity == PhotoRarity.LEGENDARY) 0.08 else 0.0

            val totalSamples = (SYNTH_SAMPLE_RATE * durationSec).roundToInt().coerceAtLeast(1)
            val out = ShortArray(totalSamples)
            val twoPi = 2.0 * PI
            val normGain = 0.78 / notesHz.size.toDouble().coerceAtLeast(1.0)

            for (i in 0 until totalSamples) {
                val t = i.toDouble() / SYNTH_SAMPLE_RATE
                var sum = 0.0
                for (n in notesHz.indices) {
                    val localT = t - n * staggerSec
                    if (localT < 0.0) continue
                    val freq = notesHz[n]
                    // 极短起振消除爆音，钟磐指数自然余韵
                    val attack = (localT / 0.0045).coerceIn(0.0, 1.0)
                    val decayFund = exp(-localT * (4.6 - rarity.ordinal * 0.34))
                    val decayOvertone = exp(-localT * (8.4 - rarity.ordinal * 0.45))
                    val decayBell = exp(-localT * 13.5)

                    val fundamental = sin(twoPi * freq * localT) * decayFund
                    // 非整数倍金属钟磐泛音（2.0x 谐波 + 2.756x 钟体泛音）
                    val secondHarmonic = sin(twoPi * freq * 2.0 * localT) * 0.34 * decayOvertone
                    val metallicBell = sin(twoPi * freq * 2.756 * localT) * 0.22 * decayBell
                    val shimmer = if (shimmerDepth > 0.0) {
                        1.0 + shimmerDepth * sin(twoPi * (5.6 + n * 0.45) * localT)
                    } else {
                        1.0
                    }
                    sum += attack * (fundamental + secondHarmonic + metallicBell) * shimmer
                }
                // 尾部平滑收束
                val tailFade = ((totalSamples - 1 - i) / (SYNTH_SAMPLE_RATE * 0.04)).coerceIn(0.0, 1.0)
                val sample = (sum * normGain * tailFade).coerceIn(-0.98, 0.98)
                out[i] = (sample * Short.MAX_VALUE).roundToInt().toShort()
            }
            return AntiPopAudioContract.applyAntiPopTailRamp(
                samples = out,
                sampleRate = SYNTH_SAMPLE_RATE,
                rampMs = AntiPopAudioContract.DEFAULT_TAIL_RAMP_MS,
            )
        }
    }
}

/**
 * 提供经过帧率无关指数低通滤波与微抖死区抑制的归一化设备倾角（`-1f..1f`），用于驱动全仓 AGSL PBR 高光与微倾视差：
 * - 接入 [GyroTiltFilterContract] 实现 60Hz/90Hz/120Hz 一致阻尼曲线与 `0.004f` 静止死区防抖；
 * - 绑定 [LocalLifecycleOwner]：宿主进入 `ON_PAUSE` / `ON_STOP` 立即反注册 `SensorEventListener` 并归零，
 *   `ON_RESUME` 自动恢复注册，杜绝后台电量泄漏与发热；
 * - 在不支持重力/加速度传感器的设备上优雅零崩溃保持归零。
 */
@Composable
fun rememberGyroTilt(
    enabled: Boolean,
    minSampleIntervalMs: Long = ThermalAndBatteryCraftContract.ULTRA_GYRO_MIN_INTERVAL_MS,
): State<Offset> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tiltState = remember { mutableStateOf(Offset.Zero) }
    val safeMinIntervalMs = minSampleIntervalMs.coerceAtLeast(ThermalAndBatteryCraftContract.ULTRA_GYRO_MIN_INTERVAL_MS)

    DisposableEffect(context, lifecycleOwner, enabled, safeMinIntervalMs) {
        if (!enabled) {
            tiltState.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            tiltState.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }

        val activeBudget = ThermalAndBatteryCraftContract.budgetFor(
            if (safeMinIntervalMs >= ThermalAndBatteryCraftContract.BALANCED_GYRO_MIN_INTERVAL_MS) {
                CraftRenderTier.BALANCED
            } else {
                CraftRenderTier.ULTRA
            },
        ).copy(
            gyroMinIntervalMs = safeMinIntervalMs,
            enableGyroParallax = true,
        )

        var filtered = GyroTiltFilterContract.resetOnLifecyclePause()
        var lastTimestampNs = 0L
        var isRegistered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val values = event.values
                if (values.size < 2) return
                val nowNs = event.timestamp
                if (lastTimestampNs > 0L && nowNs > lastTimestampNs) {
                    val elapsedMs = (nowNs - lastTimestampNs) / 1_000_000L
                    if (!ThermalAndBatteryCraftContract.shouldAcceptGyroSample(elapsedMs, activeBudget)) {
                        return
                    }
                }
                val dtMs = if (lastTimestampNs > 0L && nowNs > lastTimestampNs) {
                    (nowNs - lastTimestampNs) / 1_000_000f
                } else {
                    safeMinIntervalMs.toFloat().coerceAtLeast(16.67f)
                }
                lastTimestampNs = nowNs

                val rawTarget = GyroTiltFilterContract.normalizeGravitySensor(
                    rawX = values[0],
                    rawY = values[1],
                )
                val next = GyroTiltFilterContract.step(
                    current = filtered,
                    rawTarget = rawTarget,
                    dtMs = dtMs,
                )
                if (next != filtered) {
                    filtered = next
                    tiltState.value = Offset(next.x, next.y)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val samplingPeriodUs = if (safeMinIntervalMs <= 20L) {
            SensorManager.SENSOR_DELAY_GAME
        } else {
            (safeMinIntervalMs * 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }

        fun registerSensorIfNeeded() {
            if (!isRegistered) {
                lastTimestampNs = 0L
                val ok = runCatching {
                    sensorManager.registerListener(listener, sensor, samplingPeriodUs)
                }.getOrDefault(false)
                isRegistered = ok
            }
        }

        fun unregisterSensorAndReset() {
            if (isRegistered) {
                runCatching { sensorManager.unregisterListener(listener) }
                isRegistered = false
            }
            lastTimestampNs = 0L
            filtered = GyroTiltFilterContract.resetOnLifecyclePause()
            if (tiltState.value != Offset.Zero) {
                tiltState.value = Offset.Zero
            }
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerSensorIfNeeded()
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                -> unregisterSensorAndReset()
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerSensorIfNeeded()
        }

        val disposeGuard = IdempotentResourceGuard()
        onDispose {
            disposeGuard.releaseOnce {
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                unregisterSensorAndReset()
            }
        }
    }

    return tiltState
}

/**
 * Pro 形态专属低功耗隐形重力水平仪传感器订阅（复用 `TYPE_GRAVITY` / 回退 `TYPE_ACCELEROMETER`）：
 * - 仅在 Pro 形态相机活跃且非 `THERMAL_GUARD` 热降级档位时注册传感器，Pico 形态与 `THERMAL_GUARD` 保持零功耗；
 * - 绑定 [LocalLifecycleOwner]：`ON_RESUME` 自动注册、`ON_PAUSE` / `ON_STOP` 立即反注册并静默重置，`onDispose` 幂等清理；
 * - 经 [ProHorizonLevelContract.computeFilteredRollDegrees] 帧率无关低通滤波与 [ProHorizonLevelContract.evaluateHorizonLevelState]
 *   滞回状态机处理，在水平对齐上升沿且满足 `450ms` 冷却防抖时回调 [onLevelAlignedHaptic]。
 */
@Composable
fun rememberProHorizonLevelState(
    enabled: Boolean,
    renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    onLevelAlignedHaptic: () -> Unit = {},
): State<HorizonLevelState> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val levelState = remember { mutableStateOf(ProHorizonLevelContract.HIDDEN_STATE) }
    val latestOnLevelAlignedHaptic by rememberUpdatedState(onLevelAlignedHaptic)
    val shouldRun = ProHorizonLevelContract.shouldEnableHorizonSensor(
        isProModeActive = enabled,
        isForeground = true,
        renderTier = renderTier,
    )

    DisposableEffect(context, lifecycleOwner, shouldRun, renderTier) {
        if (!shouldRun) {
            levelState.value = ProHorizonLevelContract.HIDDEN_STATE
            return@DisposableEffect onDispose { }
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            levelState.value = ProHorizonLevelContract.HIDDEN_STATE
            return@DisposableEffect onDispose { }
        }

        val activeBudget = ThermalAndBatteryCraftContract.budgetFor(renderTier)
        val minIntervalMs = activeBudget.gyroMinIntervalMs
            .coerceAtLeast(ThermalAndBatteryCraftContract.ULTRA_GYRO_MIN_INTERVAL_MS)

        var previousFilteredDeg = Float.NaN
        var currentState = ProHorizonLevelContract.HIDDEN_STATE
        var lastTimestampNs = 0L
        var isRegistered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val values = event.values
                if (values.size < 3) return
                val nowNs = event.timestamp
                if (lastTimestampNs > 0L && nowNs > lastTimestampNs) {
                    val elapsedMs = (nowNs - lastTimestampNs) / 1_000_000L
                    if (!ThermalAndBatteryCraftContract.shouldAcceptGyroSample(elapsedMs, activeBudget)) {
                        return
                    }
                }
                val dtMs = if (lastTimestampNs > 0L && nowNs > lastTimestampNs) {
                    (nowNs - lastTimestampNs) / 1_000_000f
                } else {
                    minIntervalMs.toFloat().coerceAtLeast(16.67f)
                }
                lastTimestampNs = nowNs

                val sample = ProHorizonLevelContract.computeFilteredRollDegrees(
                    ax = values[0],
                    ay = values[1],
                    az = values[2],
                    previousFilteredDeg = previousFilteredDeg,
                    dtMs = dtMs,
                )
                previousFilteredDeg = if (sample.isFlat) Float.NaN else sample.rollOffsetDeg

                val nextState = ProHorizonLevelContract.evaluateHorizonLevelState(
                    sample = sample,
                    previousState = currentState,
                    nowMs = SystemClock.elapsedRealtime(),
                    renderTier = renderTier,
                    enabled = true,
                )
                currentState = nextState
                if (levelState.value != nextState) {
                    levelState.value = nextState
                }
                if (nextState.shouldTriggerLevelHaptic) {
                    latestOnLevelAlignedHaptic()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val samplingPeriodUs = if (minIntervalMs <= 20L) {
            SensorManager.SENSOR_DELAY_GAME
        } else {
            (minIntervalMs * 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }

        fun registerSensorIfNeeded() {
            if (!isRegistered) {
                lastTimestampNs = 0L
                previousFilteredDeg = Float.NaN
                val ok = runCatching {
                    sensorManager.registerListener(listener, sensor, samplingPeriodUs)
                }.getOrDefault(false)
                isRegistered = ok
            }
        }

        fun unregisterSensorAndReset() {
            if (isRegistered) {
                runCatching { sensorManager.unregisterListener(listener) }
                isRegistered = false
            }
            lastTimestampNs = 0L
            previousFilteredDeg = Float.NaN
            currentState = ProHorizonLevelContract.HIDDEN_STATE
            if (levelState.value != ProHorizonLevelContract.HIDDEN_STATE) {
                levelState.value = ProHorizonLevelContract.HIDDEN_STATE
            }
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerSensorIfNeeded()
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                -> unregisterSensorAndReset()
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerSensorIfNeeded()
        }

        val disposeGuard = IdempotentResourceGuard()
        onDispose {
            disposeGuard.releaseOnce {
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                unregisterSensorAndReset()
            }
        }
    }

    return levelState
}

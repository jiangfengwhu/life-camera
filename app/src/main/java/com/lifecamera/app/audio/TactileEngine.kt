package com.lifecamera.app.audio

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import com.lifecamera.app.R
import com.lifecamera.app.data.PhotoRarity
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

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
    HEAVY_THUD,
}

/**
 * 低延迟机械微音效引擎（SoundPool + 程序化 AudioTrack 7 级金属泛音和弦）与原生 Android 13+ 复合触觉引擎。
 */
class TactileEngine(context: Context) {

    private val appContext = context.applicationContext
    private val vibrator = (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    private val audioSynthExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "life-camera-chime-synth").apply { isDaemon = true }
    }
    private val activeChimeTrack = AtomicReference<AudioTrack?>(null)

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val soundIds: Map<MechanicalSound, Int> = mapOf(
        MechanicalSound.SHUTTER_CLACK to soundPool.load(appContext, R.raw.shutter_clack, 1),
        MechanicalSound.DIAL_TICK to soundPool.load(appContext, R.raw.dial_tick, 1),
        MechanicalSound.PAPER_FLIP to soundPool.load(appContext, R.raw.paper_flip, 1),
        MechanicalSound.VELVET_LATCH to soundPool.load(appContext, R.raw.velvet_latch, 1),
        MechanicalSound.BRASS_STAMP_THUD to soundPool.load(appContext, R.raw.brass_stamp_thud, 1),
    )

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var hapticsEnabled: Boolean = true

    fun play(sound: MechanicalSound, volume: Float = 0.85f, rate: Float = 1.0f) {
        if (!soundEnabled) return
        val id = soundIds[sound] ?: return
        if (id != 0) {
            soundPool.play(id, volume, volume, 1, 0, rate.coerceIn(0.7f, 1.4f))
        }
    }

    fun haptic(cue: HapticCue) {
        if (!hapticsEnabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val effect = when (cue) {
            HapticCue.TICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            HapticCue.CLICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            HapticCue.HEAVY_THUD -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
        }
        v.vibrate(effect)
    }

    fun feedback(sound: MechanicalSound, cue: HapticCue, volume: Float = 0.85f, rate: Float = 1.0f) {
        play(sound, volume, rate)
        haptic(cue)
    }

    /**
     * 播放 7 级照片评级专属程序化金属钟磐泛音和弦（零音频资源依赖，基于 AudioTrack MODE_STATIC）
     * 并协同 Android 13+ VibrationEffect.Composition 多段复合触觉。
     */
    fun playRatingChimeCue(rarity: PhotoRarity) {
        if (hapticsEnabled) {
            playRarityHapticComposition(rarity)
        }
        if (soundEnabled) {
            play(MechanicalSound.BRASS_STAMP_THUD, volume = 0.62f, rate = 0.96f + rarity.ordinal * 0.03f)
            audioSynthExecutor.execute {
                runCatching {
                    val pcm = synthesizeMetallicChordPcm(rarity)
                    playStaticPcm(pcm)
                }
            }
        }
    }

    private fun playRarityHapticComposition(rarity: PhotoRarity) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            val comp = VibrationEffect.startComposition()
            comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.42f, 0)
            val impactScale = (0.68f + rarity.ordinal * 0.05f).coerceIn(0.68f, 1.0f)
            comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, impactScale, 42)
            if (rarity.ordinal >= PhotoRarity.RARE.ordinal) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.52f, 95)
            }
            if (rarity.ordinal >= PhotoRarity.EPIC.ordinal) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.58f, 80)
            }
            if (rarity.ordinal >= PhotoRarity.LEGENDARY.ordinal) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.44f, 110)
            }
            v.vibrate(comp.compose())
        }.onFailure {
            haptic(HapticCue.HEAVY_THUD)
        }
    }

    private fun playStaticPcm(samples: ShortArray) {
        val bufferBytes = samples.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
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

        val prev = activeChimeTrack.getAndSet(track)
        runCatching {
            prev?.stop()
            prev?.release()
        }

        track.write(samples, 0, samples.size)
        track.setVolume(0.76f)
        track.play()
    }

    fun release() {
        soundPool.release()
        activeChimeTrack.getAndSet(null)?.let { track ->
            runCatching {
                track.stop()
                track.release()
            }
        }
        audioSynthExecutor.shutdownNow()
    }

    companion object {
        private const val SYNTH_SAMPLE_RATE = 44100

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
            return out
        }
    }
}

/**
 * Provides smoothed normalized device tilt (-1..1, -1..1) from SensorManager gravity/accelerometer
 * to drive AGSL specular lighting on frames and camera hardware.
 */
@Composable
fun rememberGyroTilt(enabled: Boolean): State<Offset> {
    val context = LocalContext.current
    val tiltState = remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            tiltState.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            return@DisposableEffect onDispose { }
        }

        var smoothX = 0f
        var smoothY = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val nx = (-event.values[0] / 9.81f).coerceIn(-1f, 1f)
                val ny = ((event.values[1] - 4.5f) / 9.81f).coerceIn(-1f, 1f)
                smoothX += (nx - smoothX) * 0.14f
                smoothY += (ny - smoothY) * 0.14f
                tiltState.value = Offset(smoothX, smoothY)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    return tiltState
}

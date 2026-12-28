package com.lifecamera.app.audio

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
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
 * Low-latency mechanical micro-sound engine (SoundPool) paired with native Android VibrationEffect.
 */
class TactileEngine(context: Context) {

    private val appContext = context.applicationContext
    private val vibrator = (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator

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

    fun release() {
        soundPool.release()
    }
}

/**
 * Provides smoothed normalized device tilt (-1..1, -1..1) from SensorManager gravity/accelerometer
 * to drive AGSL specular lighting on desk, brushed metal, and medallions.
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

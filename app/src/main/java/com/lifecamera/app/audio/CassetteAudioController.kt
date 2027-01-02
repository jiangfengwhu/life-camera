package com.lifecamera.app.audio

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import java.io.File

/**
 * 「像诉」拟物微型磁带机真实 Android 录音与播放控制器：
 * - 使用 `MediaRecorder`（AAC / MPEG-4，44.1kHz / 128kbps）录制到私有临时文件，支持暂停/续录（API 24+）与有效时长精确累计，正常停录后原子替换正式留声文件；
 * - 使用 `MediaPlayer` 播放本地留声文件，支持播放/暂停/续播、拖动进度与自然播完回调；
 * - 完整接入系统 `AudioFocusRequest`（API 26+）与 `OnAudioFocusChangeListener`：播放申请 `AUDIOFOCUS_GAIN_TRANSIENT`，录音申请 `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`，丢失焦点安全暂停，停止/释放 100% 释放焦点；
 * - 监听 `ACTION_AUDIO_BECOMING_NOISY`（耳机拔出/蓝牙断开）自动暂停外放保护隐私；
 * - 完整防御无麦克风、未授权 `RECORD_AUDIO`、极短录音停录异常与并发冲突；
 * - 提供确定性 [stopAndReleaseAll]，在 `ON_PAUSE`、`ON_STOP`、切换照片与离场时彻底释放系统硬件与焦点资源（零泄漏）。
 */
class CassetteAudioController internal constructor(
    context: Context,
    private val clockMs: () -> Long,
) {
    constructor(context: Context) : this(
        context = context,
        clockMs = ::defaultMonotonicClockMs,
    )

    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager? = runCatching {
        appContext.getSystemService(AudioManager::class.java)
    }.getOrNull()
    private val mainHandler: Handler? = runCatching {
        Looper.getMainLooper()?.let { Handler(it) }
    }.getOrNull()

    private val stateLock = Any()
    private val sessionState = CassetteAudioSessionStateMachine()

    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var recordingPhotoId: String? = null
    private var playingPhotoId: String? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    private var isBecomingNoisyRegistered: Boolean = false

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    var isRecordingPaused: Boolean = false
        private set

    @Volatile
    var isPlaying: Boolean = false
        private set

    @Volatile
    var isPaused: Boolean = false
        private set

    @Volatile
    var hasAudioFocus: Boolean = false
        private set

    @Volatile
    var lastRecordedDurationMs: Long = 0L
        private set

    /**
     * 可选回调：当系统音频焦点丢失或耳机拔出导致播放被自动暂停时通知上层（默认 null，100% 向后兼容）。
     */
    @Volatile
    var onPlaybackPausedBySystem: (() -> Unit)? = null

    /**
     * 可选回调：当系统音频焦点丢失导致录音被自动暂停时通知上层（默认 null，100% 向后兼容）。
     */
    @Volatile
    var onRecordingPausedBySystem: (() -> Unit)? = null

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        handleAudioFocusChange(focusChange)
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                handleAudioBecomingNoisy()
            }
        }
    }

    fun hasMicrophoneHardware(): Boolean =
        appContext.packageManager?.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) ?: true

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * 开始为指定 [photoId] 录制留声磁带，并向系统申请 `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE` 独占音频焦点。
     * @return `true` 表示录制成功启动；`false` 表示失败（已自动清理硬件与焦点资源）。
     */
    fun startRecording(photoId: String): Boolean {
        stopPlayback()
        if (isRecording) {
            stopRecording(commit = false)
        }
        if (!hasMicrophoneHardware() || !hasRecordAudioPermission()) {
            return false
        }
        val baseDir = VoiceMemoStorage.voiceMemosDirectory(appContext)
        if (!baseDir.exists()) {
            runCatching { baseDir.mkdirs() }
        }
        val tempFile = VoiceMemoStorage.tempRecordingFile(baseDir, photoId)
        if (tempFile.exists()) {
            runCatching { tempFile.delete() }
        }

        val recorder = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
        }.getOrNull() ?: return false

        synchronized(stateLock) {
            if (!requestAudioFocusLocked(CassetteAudioFocusMode.RECORDING)) {
                runCatching { recorder.reset() }
                runCatching { recorder.release() }
                return false
            }
            return try {
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioSamplingRate(44100)
                recorder.setAudioEncodingBitRate(128000)
                recorder.setMaxDuration(PostcardFlipAndCassetteContract.MAX_RECORDING_DURATION_MS.toInt())
                recorder.setOutputFile(tempFile.absolutePath)
                recorder.prepare()
                recorder.start()
                mediaRecorder = recorder
                recordingPhotoId = photoId
                sessionState.onRecordingStarted(clockMs())
                syncPublicFlagsLocked()
                true
            } catch (_: Throwable) {
                runCatching { recorder.reset() }
                runCatching { recorder.release() }
                VoiceMemoStorage.discardTempRecordingSync(appContext, photoId)
                mediaRecorder = null
                recordingPhotoId = null
                sessionState.onRecordingStopped(clockMs())
                abandonAudioFocusLocked()
                syncPublicFlagsLocked()
                false
            }
        }
    }

    /**
     * 暂停当前录音（API 24+ `MediaRecorder.pause()`），冻结有效录音时长累计并释放系统音频焦点。
     * @return `true` 表示成功进入暂停态；`false` 表示当前未在活跃录音或设备暂停失败。
     */
    fun pauseRecording(): Boolean = synchronized(stateLock) {
        pauseRecordingLocked(abandonFocus = true)
    }

    /**
     * 从暂停态恢复录音（API 24+ `MediaRecorder.resume()`），重新申请 `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE` 焦点并继续累计有效录音时长。
     * @return `true` 表示成功恢复录制；`false` 表示当前非录音暂停态、焦点申请失败或设备续录失败。
     */
    fun resumeRecording(): Boolean = synchronized(stateLock) {
        val recorder = mediaRecorder ?: return@synchronized false
        if (!sessionState.isRecordingPaused) return@synchronized false
        if (!requestAudioFocusLocked(CassetteAudioFocusMode.RECORDING)) {
            return@synchronized false
        }
        return@synchronized try {
            recorder.resume()
            sessionState.onRecordingResumed(clockMs())
            syncPublicFlagsLocked()
            true
        } catch (_: Throwable) {
            abandonAudioFocusLocked()
            syncPublicFlagsLocked()
            false
        }
    }

    /**
     * 返回当前会话已累计的有效录音时长（毫秒，已自动扣除所有暂停区间）。非录音状态返回 `0L`。
     */
    fun currentRecordingDurationMs(): Long = synchronized(stateLock) {
        sessionState.currentRecordingDurationMs(clockMs())
    }

    /**
     * 读取当前录音实时最大振幅（`0..32767`），非活跃录音态（含已暂停）或异常时安全返回 `0`。
     */
    fun pollRecordingAmplitude(): Int {
        val recorder = synchronized(stateLock) {
            if (!sessionState.isRecording || sessionState.isRecordingPaused) null else mediaRecorder
        } ?: return 0
        return runCatching { recorder.maxAmplitude }.getOrDefault(0).coerceIn(0, 32767)
    }

    /**
     * 停止录音并确定性释放 `MediaRecorder` 与系统音频焦点（支持在录音态或录音暂停态直接停录）。
     * @param commit 为 `true` 时将临时文件原子提交为正式留声文件；为 `false` 时丢弃临时文件。
     * @return 成功落盘的正式音频文件，或 `null`。
     */
    fun stopRecording(commit: Boolean = true): File? {
        val recorder: MediaRecorder?
        val activePhotoId: String?
        synchronized(stateLock) {
            recorder = mediaRecorder
            activePhotoId = recordingPhotoId
            mediaRecorder = null
            recordingPhotoId = null
            lastRecordedDurationMs = sessionState.onRecordingStopped(clockMs())
            abandonAudioFocusIfModeLocked(CassetteAudioFocusMode.RECORDING)
            syncPublicFlagsLocked()
        }

        var stoppedCleanly = false
        if (recorder != null) {
            try {
                recorder.stop()
                stoppedCleanly = true
            } catch (_: Throwable) {
                // 极短录音（< 300ms）在部分设备上可能抛出 RuntimeException，安全兜底丢弃临时文件
                stoppedCleanly = false
            } finally {
                runCatching { recorder.reset() }
                runCatching { recorder.release() }
            }
        }
        if (activePhotoId == null) return null
        return if (commit && stoppedCleanly) {
            VoiceMemoStorage.commitTempRecordingSync(appContext, activePhotoId)
        } else {
            VoiceMemoStorage.discardTempRecordingSync(appContext, activePhotoId)
            null
        }
    }

    /**
     * 开始或恢复播放指定 [photoId] 的留声磁带，申请 `AUDIOFOCUS_GAIN_TRANSIENT` 音频焦点并注册耳机拔出静音监听。
     */
    fun startOrResumePlayback(
        photoId: String,
        onCompletion: () -> Unit,
        onError: () -> Unit,
    ): Boolean {
        if (isRecording) {
            stopRecording(commit = true)
        }
        // 若当前已暂停且为同一张照片，重新确保焦点后直接续播
        val resumeResult: Boolean? = synchronized(stateLock) {
            val existingPlayer = mediaPlayer
            if (existingPlayer != null && sessionState.isPlaybackPaused && playingPhotoId == photoId) {
                if (!requestAudioFocusLocked(CassetteAudioFocusMode.PLAYBACK)) {
                    return@synchronized false
                }
                return@synchronized try {
                    existingPlayer.start()
                    sessionState.onPlaybackStarted()
                    registerBecomingNoisyReceiverLocked()
                    syncPublicFlagsLocked()
                    true
                } catch (_: Throwable) {
                    null
                }
            }
            null
        }
        if (resumeResult == true) return true
        if (resumeResult == false) return false

        // 若续播时 existingPlayer.start() 抛异常，先清理再走错误回调
        val failedResume = synchronized(stateLock) {
            mediaPlayer != null && sessionState.isPlaybackPaused && playingPhotoId == photoId
        }
        if (failedResume) {
            stopPlayback()
            onError()
            return false
        }

        stopPlayback()
        val audioFile = VoiceMemoStorage.voiceMemoFile(appContext, photoId)
        if (!audioFile.isFile || audioFile.length() <= 0L) {
            return false
        }

        val player = MediaPlayer()
        val started = synchronized(stateLock) {
            if (!requestAudioFocusLocked(CassetteAudioFocusMode.PLAYBACK)) {
                runCatching { player.reset() }
                runCatching { player.release() }
                return@synchronized false
            }
            try {
                player.setAudioAttributes(buildVoiceAudioAttributes())
                player.setDataSource(audioFile.absolutePath)
                player.setOnCompletionListener {
                    synchronized(stateLock) {
                        sessionState.onPlaybackCompletedOrStopped()
                        unregisterBecomingNoisyReceiverLocked()
                        abandonAudioFocusIfModeLocked(CassetteAudioFocusMode.PLAYBACK)
                        syncPublicFlagsLocked()
                    }
                    onCompletion()
                }
                player.setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    onError()
                    true
                }
                player.prepare()
                player.start()
                mediaPlayer = player
                playingPhotoId = photoId
                sessionState.onPlaybackStarted()
                registerBecomingNoisyReceiverLocked()
                syncPublicFlagsLocked()
                true
            } catch (_: Throwable) {
                runCatching { player.reset() }
                runCatching { player.release() }
                mediaPlayer = null
                playingPhotoId = null
                sessionState.onPlaybackCompletedOrStopped()
                unregisterBecomingNoisyReceiverLocked()
                abandonAudioFocusIfModeLocked(CassetteAudioFocusMode.PLAYBACK)
                syncPublicFlagsLocked()
                null
            }
        }
        if (started == null) {
            onError()
            return false
        }
        return started
    }

    fun pausePlayback(): Boolean {
        val pausedOrError = synchronized(stateLock) {
            pausePlaybackLocked(abandonFocus = true)
        }
        if (pausedOrError == null) {
            stopPlayback()
            return false
        }
        return pausedOrError
    }

    fun currentPlaybackPositionMs(): Long {
        val player = synchronized(stateLock) { mediaPlayer } ?: return 0L
        return runCatching { player.currentPosition.toLong().coerceAtLeast(0L) }.getOrDefault(0L)
    }

    fun currentPlaybackDurationMs(): Long {
        val player = synchronized(stateLock) { mediaPlayer } ?: return 0L
        return runCatching { player.duration.toLong().coerceAtLeast(0L) }.getOrDefault(0L)
    }

    /**
     * 配合 TP-7 金属旋转唱片盘手指搓盘交互，实时跳转播放进度（安全钳位在合法区间内）。
     */
    fun seekToPositionMs(positionMs: Long): Boolean {
        val player = synchronized(stateLock) { mediaPlayer } ?: return false
        val duration = currentPlaybackDurationMs()
        val clamped = if (duration > 0L) {
            positionMs.coerceIn(0L, duration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        return runCatching {
            player.seekTo(clamped.toInt())
            true
        }.getOrDefault(false)
    }

    fun stopPlayback() {
        val player: MediaPlayer?
        synchronized(stateLock) {
            player = mediaPlayer
            mediaPlayer = null
            playingPhotoId = null
            sessionState.onPlaybackCompletedOrStopped()
            unregisterBecomingNoisyReceiverLocked()
            abandonAudioFocusIfModeLocked(CassetteAudioFocusMode.PLAYBACK)
            syncPublicFlagsLocked()
        }
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            runCatching { player.reset() }
            runCatching { player.release() }
        }
    }

    /**
     * 确定性停止并释放全部录音、播放硬件、广播接收器与系统音频焦点资源（用于 `ON_PAUSE` / `ON_STOP` / 切换展品 / `onDispose`）。
     * 若当前正在录音（含录音暂停态）且 [commitActiveRecording] 为 `true`，会在释放前尝试保存已录制内容。
     */
    fun stopAndReleaseAll(commitActiveRecording: Boolean = true): File? {
        val committed = if (isRecording) stopRecording(commit = commitActiveRecording) else null
        stopPlayback()
        synchronized(stateLock) {
            unregisterBecomingNoisyReceiverLocked()
            abandonAudioFocusLocked()
            sessionState.onReleaseAll(clockMs())
            syncPublicFlagsLocked()
        }
        return committed
    }

    internal fun handleAudioFocusChange(focusChange: Int) {
        val mappedChange = when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> CassetteAudioFocusChange.GAIN
            AudioManager.AUDIOFOCUS_LOSS -> CassetteAudioFocusChange.LOSS
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> CassetteAudioFocusChange.LOSS_TRANSIENT
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> CassetteAudioFocusChange.LOSS_TRANSIENT_CAN_DUCK
            else -> return
        }

        var notifyPlaybackPaused = false
        var notifyRecordingPaused = false
        var shouldStopPlayback = false

        synchronized(stateLock) {
            val directive = sessionState.onAudioFocusChange(mappedChange, clockMs())
            when (directive) {
                CassetteAudioSessionDirective.PAUSE_PLAYBACK_AND_ABANDON_FOCUS -> {
                    val pausedOk = pauseMediaPlayerSafelyLocked()
                    unregisterBecomingNoisyReceiverLocked()
                    abandonAudioFocusLocked()
                    if (!pausedOk) {
                        shouldStopPlayback = true
                    } else {
                        notifyPlaybackPaused = true
                    }
                }

                CassetteAudioSessionDirective.PAUSE_PLAYBACK_KEEP_FOCUS -> {
                    val pausedOk = pauseMediaPlayerSafelyLocked()
                    unregisterBecomingNoisyReceiverLocked()
                    if (!pausedOk) {
                        shouldStopPlayback = true
                    } else {
                        notifyPlaybackPaused = true
                    }
                }

                CassetteAudioSessionDirective.RESUME_PLAYBACK -> {
                    val player = mediaPlayer
                    if (player != null) {
                        val resumed = runCatching {
                            player.start()
                            true
                        }.getOrDefault(false)
                        if (resumed) {
                            registerBecomingNoisyReceiverLocked()
                        } else {
                            shouldStopPlayback = true
                        }
                    } else {
                        sessionState.onPlaybackCompletedOrStopped()
                        abandonAudioFocusIfModeLocked(CassetteAudioFocusMode.PLAYBACK)
                    }
                }

                CassetteAudioSessionDirective.PAUSE_RECORDING_AND_ABANDON_FOCUS -> {
                    pauseMediaRecorderSafelyLocked()
                    abandonAudioFocusLocked()
                    notifyRecordingPaused = true
                }

                CassetteAudioSessionDirective.PAUSE_RECORDING_KEEP_FOCUS -> {
                    pauseMediaRecorderSafelyLocked()
                    notifyRecordingPaused = true
                }

                CassetteAudioSessionDirective.ABANDON_FOCUS_ONLY -> {
                    abandonAudioFocusLocked()
                }

                CassetteAudioSessionDirective.NONE -> Unit
            }
            syncPublicFlagsLocked()
        }

        if (shouldStopPlayback) {
            stopPlayback()
        }
        if (notifyPlaybackPaused) {
            onPlaybackPausedBySystem?.invoke()
        }
        if (notifyRecordingPaused) {
            onRecordingPausedBySystem?.invoke()
        }
    }

    internal fun handleAudioBecomingNoisy() {
        var notifyPlaybackPaused = false
        var shouldStopPlayback = false
        synchronized(stateLock) {
            val directive = sessionState.onAudioBecomingNoisy()
            if (directive == CassetteAudioSessionDirective.PAUSE_PLAYBACK_AND_ABANDON_FOCUS) {
                val pausedOk = pauseMediaPlayerSafelyLocked()
                unregisterBecomingNoisyReceiverLocked()
                abandonAudioFocusIfModeLocked(CassetteAudioFocusMode.PLAYBACK)
                if (!pausedOk) {
                    shouldStopPlayback = true
                } else {
                    notifyPlaybackPaused = true
                }
                syncPublicFlagsLocked()
            }
        }
        if (shouldStopPlayback) {
            stopPlayback()
        }
        if (notifyPlaybackPaused) {
            onPlaybackPausedBySystem?.invoke()
        }
    }

    private fun pausePlaybackLocked(abandonFocus: Boolean): Boolean? {
        val player = mediaPlayer ?: return false
        if (!sessionState.isPlaying) return false
        return try {
            player.pause()
            sessionState.onPlaybackPausedByUser()
            unregisterBecomingNoisyReceiverLocked()
            if (abandonFocus) {
                abandonAudioFocusIfModeLocked(CassetteAudioFocusMode.PLAYBACK)
            }
            syncPublicFlagsLocked()
            true
        } catch (_: Throwable) {
            null
        }
    }

    private fun pauseRecordingLocked(abandonFocus: Boolean): Boolean {
        val recorder = mediaRecorder ?: return false
        if (!sessionState.isRecording || sessionState.isRecordingPaused) return false
        return try {
            recorder.pause()
            sessionState.onRecordingPausedByUser(clockMs())
            if (abandonFocus) {
                abandonAudioFocusIfModeLocked(CassetteAudioFocusMode.RECORDING)
            }
            syncPublicFlagsLocked()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun pauseMediaPlayerSafelyLocked(): Boolean {
        val player = mediaPlayer ?: return false
        return runCatching {
            if (player.isPlaying) {
                player.pause()
            }
            true
        }.getOrDefault(false)
    }

    private fun pauseMediaRecorderSafelyLocked() {
        val recorder = mediaRecorder ?: return
        runCatching { recorder.pause() }
    }

    private fun requestAudioFocusLocked(mode: CassetteAudioFocusMode): Boolean {
        if (mode == CassetteAudioFocusMode.NONE) return true
        if (sessionState.heldFocusMode == mode && activeFocusRequest != null) {
            return true
        }
        if (activeFocusRequest != null) {
            abandonAudioFocusLocked()
        }
        val manager = audioManager
        if (manager == null) {
            sessionState.onFocusGranted(mode)
            syncPublicFlagsLocked()
            return true
        }
        val focusGain = when (mode) {
            CassetteAudioFocusMode.PLAYBACK -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            CassetteAudioFocusMode.RECORDING -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
            CassetteAudioFocusMode.NONE -> return true
        }
        val requestBuilder = AudioFocusRequest.Builder(focusGain)
            .setAudioAttributes(buildVoiceAudioAttributes())
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(mode == CassetteAudioFocusMode.PLAYBACK)
        val handler = mainHandler
        if (handler != null) {
            requestBuilder.setOnAudioFocusChangeListener(audioFocusChangeListener, handler)
        } else {
            requestBuilder.setOnAudioFocusChangeListener(audioFocusChangeListener)
        }
        val request = requestBuilder.build()
        val result = runCatching { manager.requestAudioFocus(request) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        return if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            activeFocusRequest = request
            sessionState.onFocusGranted(mode)
            syncPublicFlagsLocked()
            true
        } else {
            activeFocusRequest = null
            sessionState.onFocusAbandoned()
            syncPublicFlagsLocked()
            false
        }
    }

    private fun abandonAudioFocusIfModeLocked(mode: CassetteAudioFocusMode) {
        if (sessionState.heldFocusMode == mode) {
            abandonAudioFocusLocked()
        }
    }

    private fun abandonAudioFocusLocked() {
        val request = activeFocusRequest
        activeFocusRequest = null
        if (request != null) {
            runCatching { audioManager?.abandonAudioFocusRequest(request) }
        }
        sessionState.onFocusAbandoned()
        syncPublicFlagsLocked()
    }

    private fun registerBecomingNoisyReceiverLocked() {
        if (isBecomingNoisyRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        val registered = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                becomingNoisyReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            true
        }.getOrDefault(false)
        isBecomingNoisyRegistered = registered
    }

    private fun unregisterBecomingNoisyReceiverLocked() {
        if (!isBecomingNoisyRegistered) return
        isBecomingNoisyRegistered = false
        runCatching { appContext.unregisterReceiver(becomingNoisyReceiver) }
    }

    private fun buildVoiceAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    private fun syncPublicFlagsLocked() {
        isRecording = sessionState.isRecording
        isRecordingPaused = sessionState.isRecordingPaused
        isPlaying = sessionState.isPlaying
        isPaused = sessionState.isPlaybackPaused
        hasAudioFocus = sessionState.hasAudioFocus
    }

    companion object {
        private fun defaultMonotonicClockMs(): Long =
            runCatching { SystemClock.elapsedRealtime() }.getOrElse { System.currentTimeMillis() }
    }
}

package com.lifecamera.app.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import com.lifecamera.app.data.VoiceMemoStorage
import com.lifecamera.app.ui.detail.PostcardFlipAndCassetteContract
import java.io.File

/**
 * 「像诉」拟物微型磁带机真实 Android 录音与播放控制器：
 * - 使用 `MediaRecorder`（AAC / MPEG-4，44.1kHz / 128kbps）录制到私有临时文件，正常停录后原子替换正式留声文件；
 * - 使用 `MediaPlayer` 播放本地留声文件，支持播放/暂停/续播与自然播完回调；
 * - 完整防御无麦克风、未授权 `RECORD_AUDIO`、极短录音停录异常与并发冲突；
 * - 提供确定性 [stopAndReleaseAll]，在 `ON_PAUSE`、`ON_STOP`、切换照片与离场时彻底释放系统硬件资源（零泄漏）。
 */
class CassetteAudioController(
    context: Context,
) {
    private val appContext: Context = context.applicationContext
    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var recordingPhotoId: String? = null
    private var playingPhotoId: String? = null

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    var isPlaying: Boolean = false
        private set

    @Volatile
    var isPaused: Boolean = false
        private set

    fun hasMicrophoneHardware(): Boolean =
        appContext.packageManager?.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) ?: true

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * 开始为指定 [photoId] 录制留声磁带。
     * @return `true` 表示录制成功启动；`false` 表示失败（已自动清理资源）。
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
            isRecording = true
            true
        } catch (_: Throwable) {
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
            VoiceMemoStorage.discardTempRecordingSync(appContext, photoId)
            mediaRecorder = null
            recordingPhotoId = null
            isRecording = false
            false
        }
    }

    /**
     * 读取当前录音实时最大振幅（`0..32767`），非录音状态或异常时安全返回 `0`。
     */
    fun pollRecordingAmplitude(): Int {
        val recorder = mediaRecorder ?: return 0
        if (!isRecording) return 0
        return runCatching { recorder.maxAmplitude }.getOrDefault(0).coerceIn(0, 32767)
    }

    /**
     * 停止录音并确定性释放 `MediaRecorder`。
     * @param commit 为 `true` 时将临时文件原子提交为正式留声文件；为 `false` 时丢弃临时文件。
     * @return 成功落盘的正式音频文件，或 `null`。
     */
    fun stopRecording(commit: Boolean = true): File? {
        val recorder = mediaRecorder
        val activePhotoId = recordingPhotoId
        mediaRecorder = null
        recordingPhotoId = null
        isRecording = false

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
     * 开始或恢复播放指定 [photoId] 的留声磁带。
     */
    fun startOrResumePlayback(
        photoId: String,
        onCompletion: () -> Unit,
        onError: () -> Unit,
    ): Boolean {
        if (isRecording) {
            stopRecording(commit = true)
        }
        // 若当前已暂停且为同一张照片，直接续播
        val existingPlayer = mediaPlayer
        if (existingPlayer != null && isPaused && playingPhotoId == photoId) {
            return try {
                existingPlayer.start()
                isPlaying = true
                isPaused = false
                true
            } catch (_: Throwable) {
                stopPlayback()
                onError()
                false
            }
        }

        stopPlayback()
        val audioFile = VoiceMemoStorage.voiceMemoFile(appContext, photoId)
        if (!audioFile.isFile || audioFile.length() <= 0L) {
            return false
        }

        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            player.setDataSource(audioFile.absolutePath)
            player.setOnCompletionListener {
                isPlaying = false
                isPaused = false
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
            isPlaying = true
            isPaused = false
            true
        } catch (_: Throwable) {
            runCatching { player.reset() }
            runCatching { player.release() }
            mediaPlayer = null
            playingPhotoId = null
            isPlaying = false
            isPaused = false
            onError()
            false
        }
    }

    fun pausePlayback(): Boolean {
        val player = mediaPlayer ?: return false
        if (!isPlaying) return false
        return try {
            player.pause()
            isPlaying = false
            isPaused = true
            true
        } catch (_: Throwable) {
            stopPlayback()
            false
        }
    }

    fun currentPlaybackPositionMs(): Long {
        val player = mediaPlayer ?: return 0L
        return runCatching { player.currentPosition.toLong().coerceAtLeast(0L) }.getOrDefault(0L)
    }

    fun currentPlaybackDurationMs(): Long {
        val player = mediaPlayer ?: return 0L
        return runCatching { player.duration.toLong().coerceAtLeast(0L) }.getOrDefault(0L)
    }

    /**
     * 配合 TP-7 金属旋转唱片盘手指搓盘交互，实时跳转播放进度（安全钳位在合法区间内）。
     */
    fun seekToPositionMs(positionMs: Long): Boolean {
        val player = mediaPlayer ?: return false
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
        val player = mediaPlayer
        mediaPlayer = null
        playingPhotoId = null
        isPlaying = false
        isPaused = false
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
     * 确定性停止并释放全部录音与播放硬件资源（用于 `ON_PAUSE` / `ON_STOP` / 切换展品 / `onDispose`）。
     * 若当前正在录音且 [commitActiveRecording] 为 `true`，会在释放前尝试保存已录制内容。
     */
    fun stopAndReleaseAll(commitActiveRecording: Boolean = true): File? {
        val committed = if (isRecording) stopRecording(commit = commitActiveRecording) else null
        stopPlayback()
        return committed
    }
}

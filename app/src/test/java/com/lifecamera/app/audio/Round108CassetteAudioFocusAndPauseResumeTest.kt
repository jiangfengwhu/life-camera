package com.lifecamera.app.audio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import com.lifecamera.app.data.VoiceMemoStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.io.File

/**
 * Round 108 CassetteAudioController 音频焦点管理与录音暂停/续录单元测试套件：
 * 1. 纯 Kotlin [CassetteRecordingDurationTracker] 有效录音时长累计与暂停扣除验证；
 * 2. 纯 Kotlin [CassetteAudioSessionStateMachine] 焦点申请/丢失暂停/耳机拔出静音/释放状态机验证；
 * 3. Robolectric 真实 Android `AudioManager` / `AudioFocusRequest` / `ACTION_AUDIO_BECOMING_NOISY` /
 *    `MediaRecorder.pause()/resume()` 集成验证；
 * 4. `CassetteAudioController.kt` 源码契约与向后兼容接口守恒验证。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Round108CassetteAudioFocusAndPauseResumeTest {

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/audio/CassetteAudioController.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    // -------------------------------------------------------------------------
    // 1. 纯 Kotlin 有效录音时长累计器测试
    // -------------------------------------------------------------------------

    @Test
    fun durationTracker_deductsMultiplePauseIntervalsAccurately() {
        val tracker = CassetteRecordingDurationTracker()
        tracker.start(nowMs = 1_000L)
        assertEquals(3_000L, tracker.currentDurationMs(4_000L))

        // 第一次暂停 5 秒
        assertTrue(tracker.pause(4_000L))
        assertTrue(tracker.isPaused)
        // 暂停期间时长保持冻结
        assertEquals(3_000L, tracker.currentDurationMs(9_000L))
        // 重复暂停幂等返回 false，不重复累计
        assertFalse(tracker.pause(9_000L))

        // 第一次续录 2 秒
        assertTrue(tracker.resume(9_000L))
        assertFalse(tracker.isPaused)
        assertEquals(5_000L, tracker.currentDurationMs(11_000L))
        // 重复续录幂等返回 false
        assertFalse(tracker.resume(11_000L))

        // 第二次暂停 10 秒
        assertTrue(tracker.pause(11_000L))
        assertEquals(5_000L, tracker.currentDurationMs(21_000L))

        // 第二次续录 4 秒后停录
        assertTrue(tracker.resume(21_000L))
        val finalDuration = tracker.stop(25_000L)
        assertEquals(9_000L, finalDuration)
        assertEquals(9_000L, tracker.lastFinalDurationMs)
        assertFalse(tracker.isTracking)
        assertFalse(tracker.isPaused)
        assertEquals(0L, tracker.currentDurationMs(30_000L))
    }

    @Test
    fun durationTracker_stopWhilePausedDoesNotIncludePausedTime() {
        val tracker = CassetteRecordingDurationTracker()
        tracker.start(nowMs = 10_000L)
        assertTrue(tracker.pause(14_500L))
        // 暂停 60 秒后直接停录，最终时长应精确为 4500ms
        val finalDuration = tracker.stop(74_500L)
        assertEquals(4_500L, finalDuration)
        assertEquals(4_500L, tracker.lastFinalDurationMs)
    }

    @Test
    fun durationTracker_clampsNegativeClockDeltaSafely() {
        val tracker = CassetteRecordingDurationTracker()
        tracker.start(nowMs = 5_000L)
        assertEquals(0L, tracker.currentDurationMs(4_000L))
        assertTrue(tracker.pause(4_000L))
        assertEquals(0L, tracker.currentDurationMs(6_000L))
        assertTrue(tracker.resume(6_000L))
        assertEquals(1_200L, tracker.stop(7_200L))
    }

    // -------------------------------------------------------------------------
    // 2. 纯 Kotlin 焦点与会话状态机测试
    // -------------------------------------------------------------------------

    @Test
    fun stateMachine_playbackPermanentFocusLossPausesAndAbandonsWithoutAutoResume() {
        val sm = CassetteAudioSessionStateMachine()
        sm.onFocusGranted(CassetteAudioFocusMode.PLAYBACK)
        sm.onPlaybackStarted()
        assertTrue(sm.isPlaying)
        assertTrue(sm.hasAudioFocus)
        assertTrue(sm.noisyReceiverActive)

        val directive = sm.onAudioFocusChange(CassetteAudioFocusChange.LOSS, nowMs = 2_000L)
        assertEquals(CassetteAudioSessionDirective.PAUSE_PLAYBACK_AND_ABANDON_FOCUS, directive)
        sm.onFocusAbandoned()
        assertFalse(sm.isPlaying)
        assertTrue(sm.isPlaybackPaused)
        assertFalse(sm.hasAudioFocus)
        assertFalse(sm.noisyReceiverActive)
        assertFalse(sm.pausedByTransientFocusLoss)

        // 永久丢失焦点后即使后续收到 GAIN 也不得自动恢复外放
        assertEquals(
            CassetteAudioSessionDirective.NONE,
            sm.onAudioFocusChange(CassetteAudioFocusChange.GAIN, nowMs = 3_000L),
        )
        assertTrue(sm.isPlaybackPaused)
    }

    @Test
    fun stateMachine_playbackTransientLossPausesAndResumesOnGain() {
        val sm = CassetteAudioSessionStateMachine()
        sm.onFocusGranted(CassetteAudioFocusMode.PLAYBACK)
        sm.onPlaybackStarted()

        val pauseDirective = sm.onAudioFocusChange(CassetteAudioFocusChange.LOSS_TRANSIENT, nowMs = 1_000L)
        assertEquals(CassetteAudioSessionDirective.PAUSE_PLAYBACK_KEEP_FOCUS, pauseDirective)
        assertTrue(sm.isPlaybackPaused)
        assertTrue(sm.pausedByTransientFocusLoss)
        assertFalse(sm.noisyReceiverActive)

        val resumeDirective = sm.onAudioFocusChange(CassetteAudioFocusChange.GAIN, nowMs = 5_000L)
        assertEquals(CassetteAudioSessionDirective.RESUME_PLAYBACK, resumeDirective)
        assertTrue(sm.isPlaying)
        assertFalse(sm.pausedByTransientFocusLoss)
        assertTrue(sm.noisyReceiverActive)
    }

    @Test
    fun stateMachine_playbackDuckLossPausesSpeechAndResumesOnGain() {
        val sm = CassetteAudioSessionStateMachine()
        sm.onFocusGranted(CassetteAudioFocusMode.PLAYBACK)
        sm.onPlaybackStarted()

        val directive = sm.onAudioFocusChange(CassetteAudioFocusChange.LOSS_TRANSIENT_CAN_DUCK, nowMs = 1_000L)
        assertEquals(CassetteAudioSessionDirective.PAUSE_PLAYBACK_KEEP_FOCUS, directive)
        assertTrue(sm.isPlaybackPaused)
        assertTrue(sm.pausedByTransientFocusLoss)

        assertEquals(
            CassetteAudioSessionDirective.RESUME_PLAYBACK,
            sm.onAudioFocusChange(CassetteAudioFocusChange.GAIN, nowMs = 2_500L),
        )
        assertTrue(sm.isPlaying)
    }

    @Test
    fun stateMachine_becomingNoisyPausesPlaybackOnlyAndPreventsAutoResume() {
        val sm = CassetteAudioSessionStateMachine()
        sm.onFocusGranted(CassetteAudioFocusMode.PLAYBACK)
        sm.onPlaybackStarted()

        val directive = sm.onAudioBecomingNoisy()
        assertEquals(CassetteAudioSessionDirective.PAUSE_PLAYBACK_AND_ABANDON_FOCUS, directive)
        sm.onFocusAbandoned()
        assertTrue(sm.isPlaybackPaused)
        assertFalse(sm.noisyReceiverActive)
        assertFalse(sm.pausedByTransientFocusLoss)
        assertEquals(
            CassetteAudioSessionDirective.NONE,
            sm.onAudioFocusChange(CassetteAudioFocusChange.GAIN, nowMs = 4_000L),
        )

        // 录音态收到 BECOMING_NOISY 不应中断录音
        sm.onFocusGranted(CassetteAudioFocusMode.RECORDING)
        sm.onRecordingStarted(nowMs = 5_000L)
        assertEquals(CassetteAudioSessionDirective.NONE, sm.onAudioBecomingNoisy())
        assertTrue(sm.isRecording)
        assertFalse(sm.isRecordingPaused)
    }

    @Test
    fun stateMachine_recordingFocusLossPausesFreezesDurationAndNeverAutoResumes() {
        val sm = CassetteAudioSessionStateMachine()
        sm.onFocusGranted(CassetteAudioFocusMode.RECORDING)
        sm.onRecordingStarted(nowMs = 1_000L)
        assertEquals(2_500L, sm.currentRecordingDurationMs(3_500L))

        // 来电等短时焦点丢失：暂停录音、冻结有效时长，且焦点恢复不自动续录保护隐私
        val transientDirective = sm.onAudioFocusChange(CassetteAudioFocusChange.LOSS_TRANSIENT, nowMs = 3_500L)
        assertEquals(CassetteAudioSessionDirective.PAUSE_RECORDING_KEEP_FOCUS, transientDirective)
        assertTrue(sm.isRecording)
        assertTrue(sm.isRecordingPaused)
        assertEquals(2_500L, sm.currentRecordingDurationMs(10_000L))

        assertEquals(
            CassetteAudioSessionDirective.NONE,
            sm.onAudioFocusChange(CassetteAudioFocusChange.GAIN, nowMs = 10_000L),
        )
        assertTrue(sm.isRecordingPaused)

        // 用户手动续录 1500ms 后遭遇永久焦点丢失
        assertTrue(sm.onRecordingResumed(nowMs = 10_000L))
        val lossDirective = sm.onAudioFocusChange(CassetteAudioFocusChange.LOSS, nowMs = 11_500L)
        assertEquals(CassetteAudioSessionDirective.PAUSE_RECORDING_AND_ABANDON_FOCUS, lossDirective)
        sm.onFocusAbandoned()
        assertTrue(sm.isRecordingPaused)
        assertFalse(sm.hasAudioFocus)
        assertEquals(4_000L, sm.onRecordingStopped(nowMs = 20_000L))
        assertEquals(4_000L, sm.lastRecordedDurationMs)
    }

    // -------------------------------------------------------------------------
    // 3. Robolectric Android 集成测试（AudioManager / FocusRequest / Noisy / MediaRecorder）
    // -------------------------------------------------------------------------

    @Test
    fun controller_recordingRequestsExclusiveFocusSupportsPauseResumeAndAbandonsFocus() {
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        Shadows.shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_MICROPHONE, true)

        val audioManager = app.getSystemService(AudioManager::class.java)
        val shadowAudioManager = Shadows.shadowOf(audioManager)
        shadowAudioManager.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)

        var fakeNowMs = 1_000L
        val controller = CassetteAudioController(app, clockMs = { fakeNowMs })

        assertTrue(controller.startRecording("photo_r108_rec"))
        assertTrue(controller.isRecording)
        assertFalse(controller.isRecordingPaused)
        assertTrue(controller.hasAudioFocus)

        val requested = shadowAudioManager.lastAudioFocusRequest
        assertNotNull("录音启动必须通过 AudioFocusRequest 向系统申请焦点", requested)
        assertEquals(
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE,
            requested.audioFocusRequest.focusGain,
        )

        // 录制 3 秒后暂停
        fakeNowMs = 4_000L
        assertEquals(3_000L, controller.currentRecordingDurationMs())
        assertTrue(controller.pauseRecording())
        assertTrue(controller.isRecording)
        assertTrue(controller.isRecordingPaused)
        assertFalse("暂停录音后应释放独占焦点", controller.hasAudioFocus)
        assertEquals("暂停态振幅应安全返回 0", 0, controller.pollRecordingAmplitude())
        assertNotNull("暂停录音时必须调用 abandonAudioFocusRequest", shadowAudioManager.lastAbandonedAudioFocusRequest)

        // 暂停 7 秒期间有效时长冻结在 3000ms
        fakeNowMs = 11_000L
        assertEquals(3_000L, controller.currentRecordingDurationMs())

        // 续录 2 秒后停录
        shadowAudioManager.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        assertTrue(controller.resumeRecording())
        assertTrue(controller.isRecording)
        assertFalse(controller.isRecordingPaused)
        assertTrue(controller.hasAudioFocus)

        fakeNowMs = 13_000L
        assertEquals(5_000L, controller.currentRecordingDurationMs())

        controller.stopRecording(commit = false)
        assertFalse(controller.isRecording)
        assertFalse(controller.isRecordingPaused)
        assertFalse(controller.hasAudioFocus)
        assertEquals(5_000L, controller.lastRecordedDurationMs)
        assertNotNull(shadowAudioManager.lastAbandonedAudioFocusRequest)
    }

    @Test
    fun controller_recordingRefusesStartWhenAudioFocusDenied() {
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        Shadows.shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_MICROPHONE, true)

        val audioManager = app.getSystemService(AudioManager::class.java)
        Shadows.shadowOf(audioManager).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)

        val controller = CassetteAudioController(app, clockMs = { 1_000L })
        assertFalse(controller.startRecording("photo_r108_denied"))
        assertFalse(controller.isRecording)
        assertFalse(controller.hasAudioFocus)
    }

    @Test
    fun controller_playbackRequestsTransientFocusAndAutoPausesOnBecomingNoisyAndFocusLoss() {
        val app = RuntimeEnvironment.getApplication()
        val audioManager = app.getSystemService(AudioManager::class.java)
        val shadowAudioManager = Shadows.shadowOf(audioManager)
        shadowAudioManager.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)

        // 准备一份非空本地留声文件并配置 Robolectric ShadowMediaPlayer
        val photoId = "photo_r108_play"
        val memoFile = VoiceMemoStorage.voiceMemoFile(app, photoId)
        memoFile.parentFile?.mkdirs()
        memoFile.writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x03))
        val dataSource = DataSource.toDataSource(memoFile.absolutePath)
        ShadowMediaPlayer.addMediaInfo(
            dataSource,
            ShadowMediaPlayer.MediaInfo(6_000, 0),
        )

        val controller = CassetteAudioController(app, clockMs = { 1_000L })
        var systemPausedCount = 0
        controller.onPlaybackPausedBySystem = { systemPausedCount++ }

        assertTrue(
            controller.startOrResumePlayback(
                photoId = photoId,
                onCompletion = {},
                onError = {},
            ),
        )
        assertTrue(controller.isPlaying)
        assertFalse(controller.isPaused)
        assertTrue(controller.hasAudioFocus)

        val requested = shadowAudioManager.lastAudioFocusRequest
        assertNotNull("播放留声必须申请 AudioFocusRequest", requested)
        assertEquals(
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
            requested.audioFocusRequest.focusGain,
        )

        // 模拟耳机拔出 ACTION_AUDIO_BECOMING_NOISY 广播：应立即暂停外放并释放焦点
        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        Shadows.shadowOf(app.mainLooper).idle()
        assertFalse("耳机拔出后必须自动暂停外放", controller.isPlaying)
        assertTrue(controller.isPaused)
        assertFalse("耳机拔出暂停后应释放音频焦点", controller.hasAudioFocus)
        assertEquals(1, systemPausedCount)

        // 重新续播后模拟短时焦点丢失与恢复
        shadowAudioManager.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        assertTrue(
            controller.startOrResumePlayback(
                photoId = photoId,
                onCompletion = {},
                onError = {},
            ),
        )
        assertTrue(controller.isPlaying)

        controller.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(controller.isPlaying)
        assertTrue(controller.isPaused)
        assertEquals(2, systemPausedCount)

        controller.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue("短时焦点恢复后应安全续播", controller.isPlaying)
        assertFalse(controller.isPaused)

        // 永久焦点丢失应暂停并释放焦点
        controller.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(controller.isPlaying)
        assertTrue(controller.isPaused)
        assertFalse(controller.hasAudioFocus)
        assertEquals(3, systemPausedCount)

        // 彻底释放所有资源
        controller.stopAndReleaseAll(commitActiveRecording = false)
        assertFalse(controller.isPlaying)
        assertFalse(controller.isPaused)
        assertFalse(controller.hasAudioFocus)
        assertNotNull(shadowAudioManager.lastAbandonedAudioFocusRequest)
        memoFile.delete()
    }

    // -------------------------------------------------------------------------
    // 4. 源码契约与向后兼容守恒测试
    // -------------------------------------------------------------------------

    @Test
    fun sourceContract_containsRequiredAudioFocusBecomingNoisyAndPauseResumeApis() {
        val controllerSrc = File(
            resolveRepoRoot(),
            "app/src/main/java/com/lifecamera/app/audio/CassetteAudioController.kt",
        ).readText()

        listOf(
            "AudioFocusRequest",
            "AUDIOFOCUS_GAIN_TRANSIENT",
            "AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE",
            "OnAudioFocusChangeListener",
            "AUDIOFOCUS_LOSS",
            "AUDIOFOCUS_LOSS_TRANSIENT",
            "abandonAudioFocusRequest",
            "ACTION_AUDIO_BECOMING_NOISY",
            "fun pauseRecording()",
            "fun resumeRecording()",
            "var isRecordingPaused: Boolean",
            "fun currentRecordingDurationMs()",
            "recorder.pause()",
            "recorder.resume()",
            "constructor(context: Context)",
        ).forEach { token ->
            assertTrue(
                "CassetteAudioController.kt 必须包含关键契约标记: $token",
                controllerSrc.contains(token),
            )
        }
    }
}

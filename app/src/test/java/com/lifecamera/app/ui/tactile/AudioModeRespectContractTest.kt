package com.lifecamera.app.ui.tactile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AudioModeRespectContractTest {

    private val contract = AudioModeRespectContract

    @Test
    fun silentAndVibrateModesForceMechanicalSilenceWhilePreservingHaptics() {
        val silentPolicy = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.SILENT,
                isDndBlockingSounds = false,
                isMusicActive = false,
                isInCommunicationCall = false,
                mediaVolumeFraction = 0.85f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertFalse("静音模式下必须严禁播放机械快门与滚轮声景", silentPolicy.playMechanicalSound)
        assertEquals(0f, silentPolicy.soundGainMultiplier, 1e-6f)
        assertTrue("静音模式下应温柔保留细腻微触觉", silentPolicy.playHaptics)
        assertEquals(contract.REASON_SILENT_MODE, silentPolicy.suppressReason)

        val vibratePolicy = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.VIBRATE,
                isDndBlockingSounds = false,
                isMusicActive = false,
                isInCommunicationCall = false,
                mediaVolumeFraction = 0.9f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertFalse("震动模式下必须严禁播放机械声景", vibratePolicy.playMechanicalSound)
        assertEquals(0f, vibratePolicy.soundGainMultiplier, 1e-6f)
        assertTrue("震动模式下应继续保留细腻微触觉", vibratePolicy.playHaptics)
        assertEquals(contract.REASON_VIBRATE_MODE, vibratePolicy.suppressReason)
    }

    @Test
    fun dndAndCommunicationCallEnforceStrictSilenceAndCallSuppressesHaptics() {
        val dndPolicy = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                isDndBlockingSounds = true,
                isMusicActive = false,
                isInCommunicationCall = false,
                mediaVolumeFraction = 0.8f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertFalse("免打扰阻塞态必须静默机械声景", dndPolicy.playMechanicalSound)
        assertEquals(0f, dndPolicy.soundGainMultiplier, 1e-6f)
        assertTrue("免打扰下若系统触觉开启仍应保留柔和微触觉", dndPolicy.playHaptics)
        assertEquals(contract.REASON_DND_BLOCKING, dndPolicy.suppressReason)

        val callPolicy = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                isDndBlockingSounds = false,
                isMusicActive = false,
                isInCommunicationCall = true,
                mediaVolumeFraction = 1.0f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertFalse("通话/语音态必须静默机械声景", callPolicy.playMechanicalSound)
        assertEquals(0f, callPolicy.soundGainMultiplier, 1e-6f)
        assertFalse("通话阻塞态必须同时静默触觉", callPolicy.playHaptics)
        assertEquals(contract.REASON_COMMUNICATION_CALL, callPolicy.suppressReason)
    }

    @Test
    fun systemHapticsDisabledAlwaysSuppressesHapticsIndependentlyOfSound() {
        val normalNoHaptics = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                isDndBlockingSounds = false,
                isMusicActive = false,
                isInCommunicationCall = false,
                mediaVolumeFraction = 0.7f,
                hapticsEnabledBySystem = false,
            ),
        )
        assertTrue("常规响铃下仅关闭系统触觉时仍可发声", normalNoHaptics.playMechanicalSound)
        assertFalse("系统关闭触觉时必须静默触觉", normalNoHaptics.playHaptics)

        val silentNoHaptics = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.SILENT,
                isDndBlockingSounds = false,
                isMusicActive = false,
                isInCommunicationCall = false,
                mediaVolumeFraction = 0.7f,
                hapticsEnabledBySystem = false,
            ),
        )
        assertFalse(silentNoHaptics.playMechanicalSound)
        assertFalse("静音且系统关闭触觉时必须静默触觉", silentNoHaptics.playHaptics)
    }

    @Test
    fun backgroundMusicCoexistsWithGentleAttenuationAndSilentOverridesMusic() {
        val normalFull = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                isDndBlockingSounds = false,
                isMusicActive = false,
                isInCommunicationCall = false,
                mediaVolumeFraction = 1.0f,
                hapticsEnabledBySystem = true,
            ),
        )
        val musicFull = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                isDndBlockingSounds = false,
                isMusicActive = true,
                isInCommunicationCall = false,
                mediaVolumeFraction = 1.0f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertTrue("后台播放音乐且非静音时允许柔声共处", musicFull.playMechanicalSound)
        assertTrue("后台音乐活跃时仍保留微触觉", musicFull.playHaptics)
        assertNull(musicFull.suppressReason)
        assertEquals(
            "满音量音乐共处增益应柔和衰减至 0.42f",
            contract.MUSIC_COEXIST_GAIN_MULTIPLIER,
            musicFull.soundGainMultiplier,
            1e-5f,
        )
        assertTrue(
            "音乐共处增益必须显著低于同音量无音乐态",
            musicFull.soundGainMultiplier < normalFull.soundGainMultiplier * 0.5f,
        )

        val musicMid = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                isDndBlockingSounds = false,
                isMusicActive = true,
                isInCommunicationCall = false,
                mediaVolumeFraction = 0.4f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertTrue(musicMid.playMechanicalSound)
        assertTrue(musicMid.soundGainMultiplier in contract.MUSIC_COEXIST_GAIN_MIN..contract.MUSIC_COEXIST_GAIN_MULTIPLIER)
        assertTrue(musicMid.soundGainMultiplier < musicFull.soundGainMultiplier)

        // 若后台有音乐但系统处于静音模式，静音优先级高于音乐共处
        val musicWhileSilent = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.SILENT,
                isDndBlockingSounds = false,
                isMusicActive = true,
                isInCommunicationCall = false,
                mediaVolumeFraction = 0.8f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertFalse("静音模式下即使后台播放音乐也必须静默机械音效", musicWhileSilent.playMechanicalSound)
        assertEquals(0f, musicWhileSilent.soundGainMultiplier, 1e-6f)
    }

    @Test
    fun normalModeLoudnessCurveIsMonotonicAndClampedAndDefendsInvalidVolumes() {
        val sampleVolumes = floatArrayOf(0.01f, 0.1f, 0.25f, 0.5f, 0.75f, 1.0f)
        var prevGain = 0f
        for (v in sampleVolumes) {
            val policy = contract.resolveTactilePolicy(
                AudioEnvironmentSnapshot(
                    ringerMode = SystemRingerMode.NORMAL,
                    isDndBlockingSounds = false,
                    isMusicActive = false,
                    isInCommunicationCall = false,
                    mediaVolumeFraction = v,
                    hapticsEnabledBySystem = true,
                ),
            )
            assertTrue("常规响铃且音量=$v 应允许发声", policy.playMechanicalSound)
            assertNull(policy.suppressReason)
            assertTrue(
                "常规增益必须严格钳位于 [0.15f, 1.0f]，实际=${policy.soundGainMultiplier}",
                policy.soundGainMultiplier in contract.NORMAL_GAIN_MIN..contract.NORMAL_GAIN_MAX,
            )
            assertTrue("响度曲线应随媒体音量严格单调递增", policy.soundGainMultiplier > prevGain)
            prevGain = policy.soundGainMultiplier
        }

        // 超出上限的有限音量应安全钳位至 1.0f
        val overflowVol = contract.resolveTactilePolicy(
            AudioEnvironmentSnapshot(
                ringerMode = SystemRingerMode.NORMAL,
                isDndBlockingSounds = false,
                isMusicActive = false,
                isInCommunicationCall = false,
                mediaVolumeFraction = 3.5f,
                hapticsEnabledBySystem = true,
            ),
        )
        assertTrue(overflowVol.playMechanicalSound)
        assertEquals(1.0f, overflowVol.soundGainMultiplier, 1e-5f)

        // 零值、极小阈值、负值与非有限值（NaN / +Inf / -Inf）必须严格静默
        val silentVolumes = floatArrayOf(
            0f,
            0.0005f,
            0.001f,
            -0.5f,
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
        )
        for (bad in silentVolumes) {
            val policy = contract.resolveTactilePolicy(
                AudioEnvironmentSnapshot(
                    ringerMode = SystemRingerMode.NORMAL,
                    isDndBlockingSounds = false,
                    isMusicActive = false,
                    isInCommunicationCall = false,
                    mediaVolumeFraction = bad,
                    hapticsEnabledBySystem = true,
                ),
            )
            assertFalse("异常/零媒体音量($bad)必须静默机械声景", policy.playMechanicalSound)
            assertEquals(0f, policy.soundGainMultiplier, 1e-6f)
            assertTrue(policy.soundGainMultiplier.isFinite())
            assertNotNull(policy.suppressReason)
        }
    }

    @Test
    fun computeVelocityGainScaleAndThrottleWindowAreSafeAndClamped() {
        assertEquals(0.3024f, contract.computeVelocityGainScale(0.72f, 0.42f), 1e-5f)
        assertEquals(1f, contract.computeVelocityGainScale(2.5f, 1.8f), 1e-6f)
        assertEquals(0f, contract.computeVelocityGainScale(-0.4f, 0.8f), 1e-6f)
        assertEquals(0f, contract.computeVelocityGainScale(0.8f, -0.2f), 1e-6f)
        assertEquals(0f, contract.computeVelocityGainScale(Float.NaN, 0.8f), 1e-6f)
        assertEquals(0f, contract.computeVelocityGainScale(0.8f, Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(0f, contract.computeVelocityGainScale(Float.NEGATIVE_INFINITY, 0.5f), 1e-6f)

        assertTrue("初始未刷新过时应立即允许刷新", contract.shouldRefreshSnapshot(nowMs = 100L, lastRefreshMs = 0L))
        assertFalse("350ms 节流窗口内应跳过重复 IPC 查询", contract.shouldRefreshSnapshot(nowMs = 300L, lastRefreshMs = 100L))
        assertTrue("达到 350ms 窗口后应触发刷新", contract.shouldRefreshSnapshot(nowMs = 450L, lastRefreshMs = 100L))
        assertTrue("时钟回拨时应安全允许刷新", contract.shouldRefreshSnapshot(nowMs = 50L, lastRefreshMs = 100L))
    }

    @Test
    fun staticSourceAuditVerifiesTactileEngineAndMainActivityWiring() {
        val engineSrc = File("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        assertTrue(
            "TactileEngine 必须接入 AudioModeRespectContract.resolveTactilePolicy",
            engineSrc.contains("AudioModeRespectContract.resolveTactilePolicy("),
        )
        assertTrue(
            "TactileEngine 必须接入 AudioModeRespectContract.computeVelocityGainScale",
            engineSrc.contains("AudioModeRespectContract.computeVelocityGainScale("),
        )
        assertTrue(
            "TactileEngine 必须通过 AudioModeRespectContract.shouldRefreshSnapshot 实现热路径节流",
            engineSrc.contains("AudioModeRespectContract.shouldRefreshSnapshot("),
        )
        assertTrue(
            "TactileEngine 必须提供 refreshAudioEnvironment() 刷新入口",
            engineSrc.contains("fun refreshAudioEnvironment()"),
        )
        assertTrue(
            "TactileEngine 必须安全读取响铃模式、背景音乐、通话态、免打扰与系统触觉设置",
            engineSrc.contains("audioManager?.ringerMode") &&
                engineSrc.contains("audioManager?.isMusicActive") &&
                engineSrc.contains("audioManager?.mode") &&
                engineSrc.contains("notificationManager?.currentInterruptionFilter") &&
                engineSrc.contains("Settings.System.HAPTIC_FEEDBACK_ENABLED"),
        )
        assertTrue(
            "TactileEngine 必须继续使用 USAGE_ASSISTANCE_SONIFICATION 与 CONTENT_TYPE_SONIFICATION 共处通道",
            engineSrc.contains("AudioAttributes.USAGE_ASSISTANCE_SONIFICATION") &&
                engineSrc.contains("AudioAttributes.CONTENT_TYPE_SONIFICATION"),
        )
        assertFalse(
            "TactileEngine 绝不可请求会打断音乐播放的独占音频焦点",
            engineSrc.contains("requestAudioFocus"),
        )
        assertTrue(
            "TactileEngine 必须保留第 29 轮 IdempotentResourceGuard 与 ResourceLifecycleController 架构",
            engineSrc.contains("IdempotentResourceGuard") &&
                engineSrc.contains("ResourceLifecycleController"),
        )

        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        assertTrue(
            "MainActivity 必须在 ON_RESUME 中触发 tactile.refreshAudioEnvironment()",
            mainActivitySrc.contains("Lifecycle.Event.ON_RESUME") &&
                mainActivitySrc.contains("tactile.refreshAudioEnvironment()"),
        )
    }
}

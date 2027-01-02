package com.lifecamera.app.ui.tactile

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UnifiedTactileAndAcousticChoreographyContractTest {

    private val contract = UnifiedTactileAndAcousticChoreographyContract

    @Test
    fun allEightPhysicalEventsAreDefinedWithValidPrioritiesAndMetadata() {
        val events = TactileAcousticEvent.entries
        assertEquals("必须完整覆盖全部 8 类全域物理事件", 8, events.size)

        val expectedNames = setOf(
            "GALLERY_CARD_SETTLE",
            "CAMERA_FORM_SHIFT",
            "SHUTTER_RELEASE",
            "DIAL_MICRO_DETENT",
            "PIP_MAGNETIC_SNAP",
            "DEVELOP_COALESCE_LOCK",
            "PAPER_TOOL_CLICK",
            "DARKROOM_FILM_TAP",
        )
        assertEquals(expectedNames, events.map { it.name }.toSet())

        for (event in events) {
            assertTrue("${event.name} 基础冷却窗必须为正", event.baseCooldownMs > 0L)
            assertTrue("${event.name} 同通道防叠音窗必须为正", event.channelOverlapGuardMs > 0L)
            assertTrue("${event.name} 基础增益必须在 (0, 1]", event.baseAudioGain in 0.01f..1.0f)
            assertTrue("${event.name} 基础触觉强度必须在 (0, 1]", event.baseHapticIntensity in 0.01f..1.0f)
        }

        // 机械快门释放必须拥有全场最高优先级且为唯一静音关键触觉事件
        val maxPriority = events.maxOf { it.priority }
        assertEquals(maxPriority, TactileAcousticEvent.SHUTTER_RELEASE.priority)
        assertTrue(TactileAcousticEvent.SHUTTER_RELEASE.priority > TactileAcousticEvent.DIAL_MICRO_DETENT.priority)
        assertTrue(TactileAcousticEvent.SHUTTER_RELEASE.isCriticalHaptic)
        assertEquals(1, events.count { it.isCriticalHaptic })
    }

    @Test
    fun allEightEventsRespectNormalVibrateSilentDndAndCallPolitenessLaws() {
        val normalSpec = SystemAudioPolitenessSpec(
            ringerMode = SystemRingerMode.NORMAL,
            isDndActive = false,
            isReducedMotion = false,
            renderTier = CraftRenderTier.ULTRA,
            mediaVolumeFraction = 0.85f,
            hapticsEnabledBySystem = true,
        )
        val vibrateSpec = normalSpec.copy(ringerMode = SystemRingerMode.VIBRATE)
        val silentSpec = normalSpec.copy(ringerMode = SystemRingerMode.SILENT)
        val dndSpec = normalSpec.copy(isDndActive = true)
        val callSpec = normalSpec.copy(isInCommunicationCall = true)

        for (event in TactileAcousticEvent.entries) {
            // 1. 常规响铃模式：音频与触觉均放行
            val normalPolicy = contract.evaluateOutputPolicy(event, normalSpec)
            assertTrue("${event.name} 正常模式下应允许音频", normalPolicy.allowAudio)
            assertTrue("${event.name} 正常模式下音频增益应大于 0", normalPolicy.audioGain > 0f)
            assertTrue("${event.name} 正常模式下应允许触觉", normalPolicy.allowHaptic)
            assertTrue("${event.name} 正常模式下触觉强度应大于 0", normalPolicy.hapticIntensity > 0f)
            assertNull("${event.name} 正常模式下不应有抑制原因", normalPolicy.suppressReason)

            // 2. 振动模式：媒体音量 > 0 且未通话时允许清晰机械音效，同时保留克制物理触觉
            val vibratePolicy = contract.evaluateOutputPolicy(event, vibrateSpec)
            assertTrue("${event.name} 振动模式媒体音量 > 0 时应允许机械音效", vibratePolicy.allowAudio)
            assertTrue("${event.name} 振动模式音频增益应大于 0", vibratePolicy.audioGain > 0f)
            assertTrue("${event.name} 振动模式应保留克制触觉", vibratePolicy.allowHaptic)
            assertTrue(
                "${event.name} 振动模式触觉强度应低于正常模式",
                vibratePolicy.hapticIntensity < normalPolicy.hapticIntensity,
            )
            assertNull("${event.name} 振动模式音触均正常放行时不应有抑制原因", vibratePolicy.suppressReason)

            // 3. 静音模式：媒体音量 > 0 且未通话时允许清晰机械音效，非关键事件关闭震动，仅关键快门保留极克制确认微触觉
            val silentPolicy = contract.evaluateOutputPolicy(event, silentSpec)
            assertTrue("${event.name} 静音模式媒体音量 > 0 时应允许机械音效", silentPolicy.allowAudio)
            assertTrue("${event.name} 静音模式音频增益应大于 0", silentPolicy.audioGain > 0f)
            if (event.isCriticalHaptic) {
                assertTrue("静音模式下关键快门可保留极克制确认触觉", silentPolicy.allowHaptic)
                assertTrue(silentPolicy.hapticIntensity < vibratePolicy.hapticIntensity)
                assertNull(silentPolicy.suppressReason)
            } else {
                assertFalse("${event.name} 静音模式必须关闭非关键震动", silentPolicy.allowHaptic)
                assertEquals(0f, silentPolicy.hapticIntensity, 1e-6f)
                assertEquals(contract.REASON_SILENT_MODE, silentPolicy.suppressReason)
            }

            // 4. 勿扰模式：媒体音量 > 0 且未通话时允许清晰机械音效，关闭非关键事件震动
            val dndPolicy = contract.evaluateOutputPolicy(event, dndSpec)
            assertTrue("${event.name} 勿扰模式媒体音量 > 0 时应允许机械音效", dndPolicy.allowAudio)
            assertTrue("${event.name} 勿扰模式音频增益应大于 0", dndPolicy.audioGain > 0f)
            if (event.isCriticalHaptic) {
                assertTrue(dndPolicy.allowHaptic)
                assertNull(dndPolicy.suppressReason)
            } else {
                assertFalse("${event.name} 勿扰模式必须关闭非关键震动", dndPolicy.allowHaptic)
                assertEquals(0f, dndPolicy.hapticIntensity, 1e-6f)
                assertEquals(contract.REASON_DND_ACTIVE, dndPolicy.suppressReason)
            }

            // 5. 媒体音量为 0：全部 8 类事件 100% 静音
            val mutedMediaPolicy = contract.evaluateOutputPolicy(event, normalSpec.copy(mediaVolumeFraction = 0f))
            assertFalse("${event.name} 媒体音量为 0 时必须静音", mutedMediaPolicy.allowAudio)
            assertEquals(0f, mutedMediaPolicy.audioGain, 1e-6f)
            assertEquals(AudioModeRespectContract.REASON_MEDIA_VOLUME_MUTED, mutedMediaPolicy.suppressReason)

            // 6. 通话态：全部 8 类事件 100% 静音且 100% 静默触觉
            val callPolicy = contract.evaluateOutputPolicy(event, callSpec)
            assertFalse("${event.name} 通话态必须静音", callPolicy.allowAudio)
            assertEquals(0f, callPolicy.audioGain, 1e-6f)
            assertFalse("${event.name} 通话态必须静默触觉", callPolicy.allowHaptic)
            assertEquals(0f, callPolicy.hapticIntensity, 1e-6f)
            assertEquals(contract.REASON_COMMUNICATION_CALL, callPolicy.suppressReason)
        }

        // Android AudioManager 常量映射验证
        assertEquals(SystemRingerMode.SILENT, SystemAudioPolitenessSpec.ringerModeFromAndroid(SystemAudioPolitenessSpec.RINGER_MODE_SILENT))
        assertEquals(SystemRingerMode.VIBRATE, SystemAudioPolitenessSpec.ringerModeFromAndroid(SystemAudioPolitenessSpec.RINGER_MODE_VIBRATE))
        assertEquals(SystemRingerMode.NORMAL, SystemAudioPolitenessSpec.ringerModeFromAndroid(SystemAudioPolitenessSpec.RINGER_MODE_NORMAL))
        assertEquals(SystemRingerMode.NORMAL, SystemAudioPolitenessSpec.ringerModeFromAndroid(999))
    }

    @Test
    fun thermalGuardAndReducedMotionElongateHighFrequencyCooldownsAndSoftenHaptics() {
        val ultraSpec = SystemAudioPolitenessSpec(renderTier = CraftRenderTier.ULTRA, isReducedMotion = false)
        val balancedSpec = SystemAudioPolitenessSpec(renderTier = CraftRenderTier.BALANCED, isReducedMotion = false)
        val thermalGuardSpec = SystemAudioPolitenessSpec(renderTier = CraftRenderTier.THERMAL_GUARD, isReducedMotion = false)
        val reducedMotionSpec = SystemAudioPolitenessSpec(renderTier = CraftRenderTier.ULTRA, isReducedMotion = true)

        // 高频事件（滚花拨盘、画廊 3D 翻卡）在 BALANCED 与 THERMAL_GUARD 下冷却窗严格递增
        val highFreqEvents = listOf(
            TactileAcousticEvent.DIAL_MICRO_DETENT,
            TactileAcousticEvent.GALLERY_CARD_SETTLE,
            TactileAcousticEvent.PAPER_TOOL_CLICK,
            TactileAcousticEvent.DARKROOM_FILM_TAP,
        )
        for (event in highFreqEvents) {
            val ultra = contract.evaluateOutputPolicy(event, ultraSpec)
            val balanced = contract.evaluateOutputPolicy(event, balancedSpec)
            val guard = contract.evaluateOutputPolicy(event, thermalGuardSpec)
            val reduced = contract.evaluateOutputPolicy(event, reducedMotionSpec)

            assertTrue("${event.name} BALANCED 冷却应大于 ULTRA", balanced.minCooldownMs > ultra.minCooldownMs)
            assertTrue("${event.name} THERMAL_GUARD 冷却应显著大于 BALANCED", guard.minCooldownMs > balanced.minCooldownMs)
            assertTrue("${event.name} THERMAL_GUARD 冷却应至少达到基础值 2 倍", guard.minCooldownMs >= event.baseCooldownMs * 2L)
            assertTrue("${event.name} THERMAL_GUARD 触觉应低于 ULTRA", guard.hapticIntensity < ultra.hapticIntensity)
            assertTrue("${event.name} 减弱动效下冷却应拉长", reduced.minCooldownMs > ultra.minCooldownMs)
            assertTrue("${event.name} 减弱动效下触觉应更柔和", reduced.hapticIntensity < ultra.hapticIntensity)
        }

        // 关键快门释放在 THERMAL_GUARD 下不额外拉长冷却窗，确保拍照响应即时
        val shutterUltra = contract.evaluateOutputPolicy(TactileAcousticEvent.SHUTTER_RELEASE, ultraSpec)
        val shutterGuard = contract.evaluateOutputPolicy(TactileAcousticEvent.SHUTTER_RELEASE, thermalGuardSpec)
        assertEquals(shutterUltra.minCooldownMs, shutterGuard.minCooldownMs)
        assertTrue(shutterGuard.allowAudio && shutterGuard.allowHaptic)
    }

    @Test
    fun rateLimiterThrottlesBurstsPreemptsLowPriorityForShutterAndPreventsOverlap() {
        val limiter = TactileAcousticRateLimiter()
        val normalSpec = SystemAudioPolitenessSpec(
            ringerMode = SystemRingerMode.NORMAL,
            renderTier = CraftRenderTier.ULTRA,
        )

        // 1. 首次滚花拨盘棘轮放行
        val firstDial = limiter.evaluate(
            event = TactileAcousticEvent.DIAL_MICRO_DETENT,
            nowMs = 1000L,
            spec = normalSpec,
            velocityNormalized = 0.6f,
        )
        assertTrue(firstDial.allowAudio && firstDial.allowHaptic)
        assertFalse(firstDial.suppressedByCooldown)

        // 2. 冷却窗内（+10ms < 22ms）连击滚花拨盘必须被拦截防叠音
        val burstDial = limiter.evaluate(
            event = TactileAcousticEvent.DIAL_MICRO_DETENT,
            nowMs = 1010L,
            spec = normalSpec,
            velocityNormalized = 0.8f,
        )
        assertFalse("冷却窗内高频拨盘必须静音防叠音", burstDial.allowAudio)
        assertFalse("冷却窗内高频拨盘必须抑制震动防打手", burstDial.allowHaptic)
        assertTrue(burstDial.suppressedByCooldown)
        assertEquals(contract.REASON_COOLDOWN_THROTTLED, burstDial.suppressReason)

        // 3. 高优先级快门释放在棘轮之后仅 5ms（1015ms）触发，必须抢占放行，绝不被低优先级棘轮误吞
        val shutterPreempt = limiter.evaluate(
            event = TactileAcousticEvent.SHUTTER_RELEASE,
            nowMs = 1015L,
            spec = normalSpec,
            velocityNormalized = 1.0f,
        )
        assertTrue("高优先级快门释放永不可被低优先级棘轮误吞（音频）", shutterPreempt.allowAudio)
        assertTrue("高优先级快门释放永不可被低优先级棘轮误吞（触觉）", shutterPreempt.allowHaptic)
        assertTrue("应标记抢占了低优先级事件", shutterPreempt.preemptedLowerPriority)
        assertFalse(shutterPreempt.suppressedByCooldown)

        // 4. 快门刚触发后 5ms（1020ms）收到低优先级画廊翻卡（同通道），必须被同通道防叠音窗拦截
        val lowerPriorityOverlap = limiter.evaluate(
            event = TactileAcousticEvent.GALLERY_CARD_SETTLE,
            nowMs = 1020L,
            spec = normalSpec,
            velocityNormalized = 0.5f,
        )
        assertFalse("低优先级同通道事件不得与刚触发的快门叠音", lowerPriorityOverlap.allowAudio)
        assertFalse(lowerPriorityOverlap.allowHaptic)
        assertTrue(lowerPriorityOverlap.suppressedByCooldown)
        assertEquals(contract.REASON_CHANNEL_OVERLAP_GUARD, lowerPriorityOverlap.suppressReason)

        // 5. 独立共鸣通道（显影收束提示音）不受机械瞬态通道占用的影响
        val chimeIndependent = limiter.evaluate(
            event = TactileAcousticEvent.DEVELOP_COALESCE_LOCK,
            nowMs = 1022L,
            spec = normalSpec,
            velocityNormalized = 0.5f,
        )
        assertTrue("独立共鸣通道事件应正常放行", chimeIndependent.allowAudio)
        assertTrue(chimeIndependent.allowHaptic)
        assertFalse(chimeIndependent.suppressedByCooldown)

        // 6. 热降级模式下，滚花拨盘冷却窗显著拉长（22ms * 2.6 = 57ms）
        limiter.reset()
        val thermalSpec = normalSpec.copy(renderTier = CraftRenderTier.THERMAL_GUARD)
        val thermalFirst = limiter.evaluate(TactileAcousticEvent.DIAL_MICRO_DETENT, nowMs = 2000L, spec = thermalSpec)
        assertTrue(thermalFirst.allowAudio && thermalFirst.allowHaptic)
        val thermalTooSoon = limiter.evaluate(TactileAcousticEvent.DIAL_MICRO_DETENT, nowMs = 2040L, spec = thermalSpec)
        assertFalse("THERMAL_GUARD 下 40ms 间隔仍应被拉长冷却窗拦截", thermalTooSoon.shouldEmitAnything)
        assertTrue(thermalTooSoon.suppressedByCooldown)
        val thermalReady = limiter.evaluate(TactileAcousticEvent.DIAL_MICRO_DETENT, nowMs = 2065L, spec = thermalSpec)
        assertTrue("THERMAL_GUARD 下超过拉长冷却窗后应放行", thermalReady.allowAudio && thermalReady.allowHaptic)
    }

    @Test
    fun velocityMappingIsMonotonicAndPitchStrictlyClampedWithinBounds() {
        val velocities = floatArrayOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1.0f)
        var prevPitch = Float.NEGATIVE_INFINITY
        var prevGain = Float.NEGATIVE_INFINITY
        var prevBucket = -1

        for (v in velocities) {
            val profile = contract.computeVelocityAcousticProfile(v)
            assertTrue("pitchMultiplier 必须严格收敛在 [0.88f, 1.15f]，实际=${profile.pitchMultiplier}",
                profile.pitchMultiplier in contract.PITCH_MULTIPLIER_MIN..contract.PITCH_MULTIPLIER_MAX)
            assertTrue("gainMultiplier 必须严格收敛在 [0.45f, 1.0f]，实际=${profile.gainMultiplier}",
                profile.gainMultiplier in contract.VELOCITY_GAIN_MIN..contract.VELOCITY_GAIN_MAX)
            assertTrue("速度分桶必须在 0..7", profile.velocityBucket in 0 until contract.VELOCITY_BUCKET_COUNT)

            assertTrue("音高应随速度严格单调递增", profile.pitchMultiplier > prevPitch)
            assertTrue("增益应随速度严格单调递增", profile.gainMultiplier > prevGain)
            assertTrue("分桶索引应单调非递减", profile.velocityBucket >= prevBucket)

            prevPitch = profile.pitchMultiplier
            prevGain = profile.gainMultiplier
            prevBucket = profile.velocityBucket
        }

        // 边界精确检查与超界夹紧
        val zeroProfile = contract.computeVelocityAcousticProfile(0f)
        assertEquals(contract.PITCH_MULTIPLIER_MIN, zeroProfile.pitchMultiplier, 1e-5f)
        assertEquals(contract.VELOCITY_GAIN_MIN, zeroProfile.gainMultiplier, 1e-5f)
        assertEquals(0, zeroProfile.velocityBucket)

        val maxProfile = contract.computeVelocityAcousticProfile(1f)
        assertEquals(contract.PITCH_MULTIPLIER_MAX, maxProfile.pitchMultiplier, 1e-5f)
        assertEquals(contract.VELOCITY_GAIN_MAX, maxProfile.gainMultiplier, 1e-5f)
        assertEquals(contract.VELOCITY_BUCKET_COUNT - 1, maxProfile.velocityBucket)

        val overflowProfile = contract.computeVelocityAcousticProfile(999f)
        assertEquals(contract.PITCH_MULTIPLIER_MAX, overflowProfile.pitchMultiplier, 1e-5f)
        assertEquals(contract.VELOCITY_GAIN_MAX, overflowProfile.gainMultiplier, 1e-5f)

        // 预计算分桶表边界安全防御
        assertEquals(0, contract.velocityProfileForBucket(-10).velocityBucket)
        assertEquals(contract.VELOCITY_BUCKET_COUNT - 1, contract.velocityProfileForBucket(100).velocityBucket)
    }

    @Test
    fun abnormalInputsNanInfinityNegativeVelocityAndNegativeTimestampsAreSafelyDefended() {
        val badFloats = floatArrayOf(
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
            -0.01f,
            -100f,
        )

        // 1. 速度映射异常防御
        for (bad in badFloats) {
            val profile = contract.computeVelocityAcousticProfile(bad)
            assertTrue(profile.pitchMultiplier.isFinite())
            assertTrue(profile.gainMultiplier.isFinite())
            assertTrue(profile.pitchMultiplier in contract.PITCH_MULTIPLIER_MIN..contract.PITCH_MULTIPLIER_MAX)
            assertEquals(contract.PITCH_MULTIPLIER_MIN, profile.pitchMultiplier, 1e-5f)
            assertEquals(contract.VELOCITY_GAIN_MIN, profile.gainMultiplier, 1e-5f)
            assertEquals(0, profile.velocityBucket)
        }

        // 2. 异常媒体音量防御
        for (bad in badFloats) {
            val policy = contract.evaluateOutputPolicy(
                event = TactileAcousticEvent.SHUTTER_RELEASE,
                spec = SystemAudioPolitenessSpec(
                    ringerMode = SystemRingerMode.NORMAL,
                    mediaVolumeFraction = bad,
                ),
            )
            assertFalse("异常媒体音量($bad)必须静默音频", policy.allowAudio)
            assertEquals(0f, policy.audioGain, 1e-6f)
            assertTrue(policy.audioGain.isFinite())
            assertTrue(policy.hapticIntensity.isFinite())
            assertNotNull(policy.suppressReason)
        }

        // 3. 负时间戳防御：直接安全拒绝且不污染限流器，后续合法时间戳（含 0ms）正常放行
        val limiter = TactileAcousticRateLimiter()
        val normalSpec = SystemAudioPolitenessSpec()
        for (badTs in longArrayOf(-1L, -500L, Long.MIN_VALUE)) {
            val rejected = limiter.evaluate(
                event = TactileAcousticEvent.SHUTTER_RELEASE,
                nowMs = badTs,
                spec = normalSpec,
                velocityNormalized = Float.NaN,
            )
            assertFalse("负时间戳($badTs)必须拒绝音频", rejected.allowAudio)
            assertFalse("负时间戳($badTs)必须拒绝触觉", rejected.allowHaptic)
            assertEquals(contract.REASON_INVALID_TIMESTAMP, rejected.suppressReason)
            assertTrue(rejected.pitchMultiplier in contract.PITCH_MULTIPLIER_MIN..contract.PITCH_MULTIPLIER_MAX)
        }

        // 合法 0ms 首帧应立即正常放行
        val validZeroTs = limiter.evaluate(
            event = TactileAcousticEvent.SHUTTER_RELEASE,
            nowMs = 0L,
            spec = normalSpec,
        )
        assertTrue("合法 0ms 时间戳应正常放行", validZeroTs.allowAudio && validZeroTs.allowHaptic)

        // 时钟回拨（例如系统时钟从 5000ms 回拨至 100ms）应安全放行不死锁
        assertTrue(limiter.evaluate(TactileAcousticEvent.GALLERY_CARD_SETTLE, nowMs = 5000L, spec = normalSpec).allowAudio)
        val rollbackDecision = limiter.evaluate(TactileAcousticEvent.GALLERY_CARD_SETTLE, nowMs = 100L, spec = normalSpec)
        assertTrue("时钟回拨时应安全恢复放行而不死锁", rollbackDecision.allowAudio && rollbackDecision.allowHaptic)
    }

    @Test
    fun staticSourceAuditVerifiesTactileEngineAndMainActivityChoreographyWiring() {
        val tactileSrc = File("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        assertTrue(
            "TactileEngine 必须实例化 TactileAcousticRateLimiter",
            tactileSrc.contains("TactileAcousticRateLimiter()"),
        )
        assertTrue(
            "TactileEngine 必须接入 UnifiedTactileAndAcousticChoreographyContract",
            tactileSrc.contains("UnifiedTactileAndAcousticChoreographyContract"),
        )
        assertTrue(
            "TactileEngine 必须通过 SystemAudioPolitenessSpec.fromAudioEnvironment 同步礼貌策略",
            tactileSrc.contains("SystemAudioPolitenessSpec.fromAudioEnvironment("),
        )
        assertTrue(
            "TactileEngine 必须暴露 reducedMotionEnabled 字段供主宿主同步减弱动效态",
            tactileSrc.contains("var reducedMotionEnabled: Boolean"),
        )
        for (eventName in listOf(
            "TactileAcousticEvent.SHUTTER_RELEASE",
            "TactileAcousticEvent.DIAL_MICRO_DETENT",
            "TactileAcousticEvent.PIP_MAGNETIC_SNAP",
            "TactileAcousticEvent.GALLERY_CARD_SETTLE",
            "TactileAcousticEvent.DEVELOP_COALESCE_LOCK",
            "TactileAcousticEvent.PAPER_TOOL_CLICK",
            "TactileAcousticEvent.DARKROOM_FILM_TAP",
            "TactileAcousticEvent.CAMERA_FORM_SHIFT",
        )) {
            assertTrue("TactileEngine 必须接入 $eventName", tactileSrc.contains(eventName))
        }

        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        assertTrue(
            "MainActivity 必须同步 craftRenderBudget.tier 至 tactile.activeRenderTier",
            mainActivitySrc.contains("tactile.activeRenderTier = craftRenderBudget.tier"),
        )
        assertTrue(
            "MainActivity 必须同步 motionPolicy.isReducedMotion 至 tactile.reducedMotionEnabled",
            mainActivitySrc.contains("tactile.reducedMotionEnabled = motionPolicy.isReducedMotion"),
        )

        val choreoSrc = File("src/main/java/com/lifecamera/app/ui/tactile/UnifiedTactileAndAcousticChoreographyContract.kt").readText()
        assertTrue(
            "UnifiedTactileAndAcousticChoreographyContract 必须委托 AudioModeRespectContract.resolveEventPoliteness 统一礼貌裁决",
            choreoSrc.contains("AudioModeRespectContract.resolveEventPoliteness("),
        )
    }
}

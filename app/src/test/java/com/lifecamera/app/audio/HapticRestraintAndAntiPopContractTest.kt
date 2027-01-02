package com.lifecamera.app.audio

import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.tactile.TactileAcousticEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class HapticRestraintAndAntiPopContractTest {

    @Test
    fun hapticRestraintPolicyLocksTierCooldownWindowsAndAmplitudeCaps() {
        val micro = HapticRestraintTier.HIGH_FREQUENCY_MICRO
        val critical = HapticRestraintTier.CRITICAL_MECHANICAL

        // 高频微交互冷却窗口严格落在 85ms~110ms 克制区间
        assertTrue(
            "高频微交互最小冷却窗必须 >= 85ms，实际=${micro.minCooldownMs}",
            micro.minCooldownMs in HapticRestraintPolicy.HIGH_FREQ_MIN_COOLDOWN_FLOOR_MS..HapticRestraintPolicy.HIGH_FREQ_MIN_COOLDOWN_CEILING_MS,
        )
        // 关键实体机械确认全局防重间隔 >= 35ms
        assertTrue("全局最小防重间隔必须 >= 35ms", HapticRestraintPolicy.GLOBAL_MIN_INTERVAL_MS >= 35L)
        assertTrue("关键机械确认冷却窗必须 >= 35ms", critical.minCooldownMs >= 35L)
        assertTrue("高频微交互冷却窗必须显著长于关键确认", micro.minCooldownMs > critical.minCooldownMs * 2L)

        // 高频微交互振幅、原语强度与脉冲时长必须显著低于关键机械确认
        assertTrue("高频微交互原语上限必须压低至 <= 0.36f", micro.maxPrimitiveScale <= 0.36f)
        assertTrue("高频微交互波形振幅上限必须压低至 <= 84", micro.maxWaveformAmplitude <= 84)
        assertTrue("高频微交互单脉冲时长必须 <= 6ms 杜绝嗡鸣", micro.maxPulseDurationMs <= 6L)
        assertTrue(micro.maxPrimitiveScale < critical.maxPrimitiveScale)
        assertTrue(micro.maxWaveformAmplitude < critical.maxWaveformAmplitude)
        assertTrue(micro.maxPulseDurationMs < critical.maxPulseDurationMs)

        // 极端输入（满幅、超界、NaN、Infinity、负值）均严格收敛在分级上限内
        for (tier in HapticRestraintTier.entries) {
            assertTrue(HapticRestraintPolicy.restrainPrimitiveScale(1.0f, tier) <= tier.maxPrimitiveScale)
            assertTrue(HapticRestraintPolicy.restrainPrimitiveScale(5.0f, tier) <= tier.maxPrimitiveScale)
            assertEquals(
                HapticRestraintPolicy.MIN_PRIMITIVE_SCALE,
                HapticRestraintPolicy.restrainPrimitiveScale(Float.NaN, tier),
                1e-6f,
            )
            assertEquals(
                HapticRestraintPolicy.MIN_PRIMITIVE_SCALE,
                HapticRestraintPolicy.restrainPrimitiveScale(-1.0f, tier),
                1e-6f,
            )
            assertTrue(HapticRestraintPolicy.restrainWaveformAmplitude(255, tier) <= tier.maxWaveformAmplitude)
            assertEquals(0, HapticRestraintPolicy.restrainWaveformAmplitude(0, tier))
            assertEquals(0, HapticRestraintPolicy.restrainWaveformAmplitude(-10, tier))
            assertTrue(HapticRestraintPolicy.restrainPulseDurationMs(50L, tier) <= tier.maxPulseDurationMs)
            assertEquals(0L, HapticRestraintPolicy.restrainPulseDurationMs(0L, tier))
        }

        // 波形数组仅收敛奇数下标的有效震动段，保留偶数下标的停顿间隙
        val restrainedTimings = HapticRestraintPolicy.restrainWaveformTimings(
            longArrayOf(0L, 28L, 22L, 18L),
            HapticRestraintTier.HIGH_FREQUENCY_MICRO,
        )
        assertEquals(0L, restrainedTimings[0])
        assertEquals(micro.maxPulseDurationMs, restrainedTimings[1])
        assertEquals(22L, restrainedTimings[2])
        assertEquals(micro.maxPulseDurationMs, restrainedTimings[3])

        // 映射分级语义校验
        assertEquals(HapticRestraintTier.HIGH_FREQUENCY_MICRO, HapticRestraintPolicy.tierForCue(HapticCue.TICK))
        assertEquals(HapticRestraintTier.CRITICAL_MECHANICAL, HapticRestraintPolicy.tierForCue(HapticCue.CLICK))
        assertEquals(HapticRestraintTier.CRITICAL_MECHANICAL, HapticRestraintPolicy.tierForCue(HapticCue.CONFIRM))
        assertEquals(HapticRestraintTier.CRITICAL_MECHANICAL, HapticRestraintPolicy.tierForCue(HapticCue.HEAVY_THUD))
        assertEquals(HapticRestraintTier.HIGH_FREQUENCY_MICRO, HapticRestraintPolicy.tierForEvent(TactileAcousticEvent.DIAL_MICRO_DETENT))
        assertEquals(HapticRestraintTier.HIGH_FREQUENCY_MICRO, HapticRestraintPolicy.tierForEvent(TactileAcousticEvent.GALLERY_CARD_SETTLE))
        assertEquals(HapticRestraintTier.CRITICAL_MECHANICAL, HapticRestraintPolicy.tierForEvent(TactileAcousticEvent.SHUTTER_RELEASE))
    }

    @Test
    fun hapticRestraintGateThrottlesHighFrequencyBurstsAndEnforcesGlobalFloor() {
        val gate = HapticRestraintGate()

        // 1. 首次高频微交互放行
        val first = gate.tryAcquire(HapticRestraintTier.HIGH_FREQUENCY_MICRO, nowMs = 1000L)
        assertTrue(first.allowed)
        assertNull(first.suppressReason)

        // 2. 模拟 3D 书架/滚轮超密调用（每 20ms 触发一次）：96ms 冷却窗内全部静默丢弃
        for (ts in listOf(1020L, 1040L, 1060L, 1080L, 1095L)) {
            val blocked = gate.tryAcquire(HapticRestraintTier.HIGH_FREQUENCY_MICRO, nowMs = ts)
            assertFalse("冷却窗内 ($ts ms) 必须静默丢弃超密微震", blocked.allowed)
            assertNotNull(blocked.suppressReason)
        }

        // 3. 达到 96ms 冷却窗后放行
        val second = gate.tryAcquire(HapticRestraintTier.HIGH_FREQUENCY_MICRO, nowMs = 1096L)
        assertTrue("达到 96ms 冷却窗后应放行单次轻触", second.allowed)

        // 4. 连续高频连发达到突发阈值（>= 4 次 / 600ms）后，自动拉长冷却窗并启用振幅衰减
        assertTrue(gate.tryAcquire(HapticRestraintTier.HIGH_FREQUENCY_MICRO, nowMs = 1200L).allowed)
        assertTrue(gate.tryAcquire(HapticRestraintTier.HIGH_FREQUENCY_MICRO, nowMs = 1300L).allowed)
        // 第 5 次在 +100ms（1400ms）处于突发降频冷却窗（96 * 1.45 ≈ 139ms）内应被拦截
        val burstThrottled = gate.tryAcquire(HapticRestraintTier.HIGH_FREQUENCY_MICRO, nowMs = 1400L)
        assertFalse("连发突发态下 100ms 间隔必须进一步降频拦截", burstThrottled.allowed)
        val burstAllowed = gate.tryAcquire(HapticRestraintTier.HIGH_FREQUENCY_MICRO, nowMs = 1445L)
        assertTrue("超过突发降频冷却窗后应放行", burstAllowed.allowed)
        assertTrue("突发态放行应叠加振幅衰减", burstAllowed.burstAttenuation < 1.0f)

        // 5. 全局最小防重间隔（>= 35ms）：即使切换到关键机械确认也不得在 38ms 内叠加震动
        gate.reset()
        assertTrue(gate.tryAcquire(HapticRestraintTier.CRITICAL_MECHANICAL, nowMs = 2000L).allowed)
        val tooSoonCritical = gate.tryAcquire(HapticRestraintTier.CRITICAL_MECHANICAL, nowMs = 2030L)
        assertFalse("30ms < 38ms 全局最小防重间隔必须拦截", tooSoonCritical.allowed)
        assertEquals(HapticRestraintPolicy.REASON_GLOBAL_MIN_INTERVAL, tooSoonCritical.suppressReason)
        val readyCritical = gate.tryAcquire(HapticRestraintTier.CRITICAL_MECHANICAL, nowMs = 2040L)
        assertTrue("40ms 达到关键机械确认最小间隔后应放行", readyCritical.allowed)

        // 6. 热降级与减弱动效下高频微交互冷却窗进一步拉长
        val ultraCooldown = HapticRestraintPolicy.computeEffectiveCooldownMs(
            HapticRestraintTier.HIGH_FREQUENCY_MICRO,
            renderTier = CraftRenderTier.ULTRA,
        )
        val balancedCooldown = HapticRestraintPolicy.computeEffectiveCooldownMs(
            HapticRestraintTier.HIGH_FREQUENCY_MICRO,
            renderTier = CraftRenderTier.BALANCED,
        )
        val thermalCooldown = HapticRestraintPolicy.computeEffectiveCooldownMs(
            HapticRestraintTier.HIGH_FREQUENCY_MICRO,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        val reducedCooldown = HapticRestraintPolicy.computeEffectiveCooldownMs(
            HapticRestraintTier.HIGH_FREQUENCY_MICRO,
            isReducedMotion = true,
        )
        assertTrue(balancedCooldown > ultraCooldown)
        assertTrue(thermalCooldown > balancedCooldown)
        assertTrue(reducedCooldown > ultraCooldown)

        // 7. 负时间戳与时钟回拨安全防御
        gate.reset()
        val negative = gate.tryAcquire(HapticRestraintTier.CRITICAL_MECHANICAL, nowMs = -50L)
        assertFalse(negative.allowed)
        assertEquals(HapticRestraintPolicy.REASON_INVALID_TIMESTAMP, negative.suppressReason)
        assertTrue("负时间戳不得污染门控状态", gate.tryAcquire(HapticRestraintTier.CRITICAL_MECHANICAL, nowMs = 5000L).allowed)
        assertTrue("时钟回拨应安全恢复不死锁", gate.tryAcquire(HapticRestraintTier.CRITICAL_MECHANICAL, nowMs = 100L).allowed)
    }

    @Test
    fun antiPopAudioContractGuaranteesTailZeroRampAndSoftVolumeCurve() {
        // 1. 3~5ms 尾部余弦归零斜坡与严格首尾零交叉验证
        val sampleCount = 1000
        val constantDc = ShortArray(sampleCount) { 20000.toShort() }
        val ramped = AntiPopAudioContract.applyAntiPopTailRamp(
            samples = constantDc,
            sampleRate = TactileAcousticContract.SAMPLE_RATE,
            rampMs = AntiPopAudioContract.DEFAULT_TAIL_RAMP_MS,
        )
        assertEquals(sampleCount, ramped.size)
        assertEquals("首样本必须严格零交叉防起音咔哒", 0.toShort(), ramped.first())
        assertEquals("尾样本必须严格零交叉防直流台阶爆音", 0.toShort(), ramped.last())

        // 尾部 4ms（约 176 样本）必须平滑单调衰减归零
        val rampSamples = ((TactileAcousticContract.SAMPLE_RATE * AntiPopAudioContract.DEFAULT_TAIL_RAMP_MS) / 1000.0).toInt()
        val midTail = ramped[sampleCount - 1 - rampSamples / 2].toInt()
        val nearEnd = ramped[sampleCount - 1 - 5].toInt()
        assertTrue("尾部中段应衰减至约一半振幅，实际=$midTail", midTail in 8000..12000)
        assertTrue("临近尾部应接近 0，实际=$nearEnd", abs(nearEnd) < 500)

        // 空数组与异常斜坡参数安全防御
        assertEquals(0, AntiPopAudioContract.applyAntiPopTailRamp(ShortArray(0)).size)
        val nanRamped = AntiPopAudioContract.applyAntiPopTailRamp(constantDc, rampMs = Double.NaN)
        assertEquals(0.toShort(), nanRamped.last())

        // 2. 平滑余弦降音曲线严格单调递减并归零
        val curve = AntiPopAudioContract.computeSoftRampVolumes(0.85f)
        assertEquals(AntiPopAudioContract.SOFT_RAMP_STEPS, curve.size)
        assertEquals(0f, curve.last(), 1e-6f)
        var prev = 0.85f
        for (v in curve) {
            assertTrue("降音曲线必须严格单调递减: prev=$prev, v=$v", v < prev)
            assertTrue(v in 0f..1f)
            prev = v
        }
        assertEquals(0f, AntiPopAudioContract.computeSoftRampVolumes(Float.NaN).first(), 1e-6f)

        // 3. 全部预合成机械声景与 7 级稀有度和弦均满足首尾零交叉防爆音
        val mechanicalWaveforms = listOf(
            TactileAcousticContract.floatPcmToShortArray(TactileAcousticContract.synthesizePicoShutterFloatPcm()),
            TactileAcousticContract.floatPcmToShortArray(TactileAcousticContract.synthesizeProLeafShutterFloatPcm()),
            TactileAcousticContract.floatPcmToShortArray(TactileAcousticContract.synthesizeKnurledWheelTickFloatPcm(0.5f)),
            TactileAcousticContract.floatPcmToShortArray(TactileAcousticContract.synthesizeMagneticCornerSnapFloatPcm()),
            TactileAcousticContract.floatPcmToShortArray(TactileAcousticContract.synthesizeDeckCardDetentFloatPcm()),
            TactileAcousticContract.floatPcmToShortArray(TactileAcousticContract.synthesizeDarkroomDrawerLatchFloatPcm(true)),
            TactileAcousticContract.floatPcmToShortArray(TactileAcousticContract.synthesizeDevelopCompleteChimeFloatPcm()),
        )
        for (pcm in mechanicalWaveforms) {
            assertTrue(pcm.isNotEmpty())
            assertEquals("机械声景首样本必须为 0", 0.toShort(), pcm.first())
            assertEquals("机械声景尾样本必须为 0", 0.toShort(), pcm.last())
        }
        for (rarity in PhotoRarity.entries) {
            val chord = TactileEngine.synthesizeMetallicChordPcm(rarity)
            assertTrue(chord.isNotEmpty())
            assertEquals("${rarity.name} 和弦首样本必须为 0", 0.toShort(), chord.first())
            assertEquals("${rarity.name} 和弦尾样本必须为 0", 0.toShort(), chord.last())
        }
    }

    @Test
    fun staticSourceAuditVerifiesHapticRestraintAntiPopPoolAndColdStartQueue() {
        val tactileSrc = File("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        assertTrue(
            "TactileEngine 必须接入 HapticRestraintGate 全站触觉克制门控",
            tactileSrc.contains("private val hapticRestraintGate = HapticRestraintGate()"),
        )
        assertTrue(
            "TactileEngine 必须使用并发短轨池替代单槽硬截断",
            tactileSrc.contains("mechanicalTrackPool") &&
                tactileSrc.contains("softRampDownAndRelease("),
        )
        assertFalse(
            "TactileEngine 不得保留旧版 activeMechanicalTrack 单槽硬截断逻辑",
            tactileSrc.contains("activeMechanicalTrack.getAndSet("),
        )
        assertTrue(
            "TactileEngine 必须保留冷启动首秒未映射音效挂起队列以防丢音",
            tactileSrc.contains("pendingUnmappedSounds") &&
                tactileSrc.contains("drainPendingUnmappedSounds("),
        )
    }
}

package com.lifecamera.app.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ManualFocusOpticsContractTest {

    @Test
    fun nonlinearDiopterMappingIsMonotonicWithHigherMacroResolutionThanFarRange() {
        val contract = ManualFocusOpticsContract
        val minDiopters = 10.0f

        assertEquals(minDiopters, contract.mapNormalizedToDiopters(0.0f, minDiopters), 1e-4f)
        assertEquals(0.0f, contract.mapNormalizedToDiopters(1.0f, minDiopters), 1e-6f)

        var prevDiopters = Float.MAX_VALUE
        for (step in 0..100) {
            val t = step / 100f
            val d = contract.mapNormalizedToDiopters(t, minDiopters)
            assertTrue("屈光度必须有限且非负: t=$t, d=$d", d.isFinite() && d >= 0f)
            assertTrue("屈光度随 normalized 增大必须严格单调不增: t=$t, prev=$prevDiopters, d=$d", d <= prevDiopters)
            if (step > 0) {
                assertTrue("屈光度在 [0, 1] 内应严格递减: t=$t, prev=$prevDiopters, d=$d", d < prevDiopters)
            }
            prevDiopters = d
        }

        // 微距段（t = 0.05 -> 0.15）距离步长应远小于远景段（t = 0.70 -> 0.80），体现微距精密行程
        val macroDistA = requireNotNull(contract.dioptersToDistanceMeters(contract.mapNormalizedToDiopters(0.05f, minDiopters)))
        val macroDistB = requireNotNull(contract.dioptersToDistanceMeters(contract.mapNormalizedToDiopters(0.15f, minDiopters)))
        val farDistA = requireNotNull(contract.dioptersToDistanceMeters(contract.mapNormalizedToDiopters(0.70f, minDiopters)))
        val farDistB = requireNotNull(contract.dioptersToDistanceMeters(contract.mapNormalizedToDiopters(0.80f, minDiopters)))

        val macroDeltaMeters = macroDistB - macroDistA
        val farDeltaMeters = farDistB - farDistA
        assertTrue(
            "微距段距离变化量 ($macroDeltaMeters m) 必须显著小于远景段 ($farDeltaMeters m)",
            macroDeltaMeters > 0f && farDeltaMeters > macroDeltaMeters * 10f,
        )
    }

    @Test
    fun dioptersToDistanceMetersAppliesInfinityThresholdAndExactInverse() {
        val contract = ManualFocusOpticsContract

        assertNull(contract.dioptersToDistanceMeters(0.0f))
        assertNull(contract.dioptersToDistanceMeters(0.05f))
        assertNull(contract.dioptersToDistanceMeters(ManualFocusOpticsContract.INFINITY_DIOPTER_THRESHOLD))
        assertNull(contract.dioptersToDistanceMeters(-2.0f))
        assertNull(contract.dioptersToDistanceMeters(Float.NaN))
        assertNull(contract.dioptersToDistanceMeters(Float.POSITIVE_INFINITY))
        assertNull(contract.dioptersToDistanceMeters(Float.NEGATIVE_INFINITY))

        val nearMeters = contract.dioptersToDistanceMeters(5.0f)
        assertNotNull(nearMeters)
        assertEquals(0.20f, nearMeters!!, 1e-4f)

        val midMeters = contract.dioptersToDistanceMeters(0.5f)
        assertNotNull(midMeters)
        assertEquals(2.0f, midMeters!!, 1e-4f)

        val justAboveThreshold = contract.dioptersToDistanceMeters(0.09f)
        assertNotNull(justAboveThreshold)
        assertEquals(1.0f / 0.09f, justAboveThreshold!!, 1e-3f)
    }

    @Test
    fun focusZonesAndTelemetryFormattingFollowOpticalSpecAndAccessibilityRedlines() {
        val contract = ManualFocusOpticsContract

        // 1. 三区边界精确分类
        assertEquals(FocusZone.MACRO, contract.resolveFocusZone(0.18f))
        assertEquals(FocusZone.MACRO, contract.resolveFocusZone(0.349f))
        assertEquals(FocusZone.STANDARD, contract.resolveFocusZone(0.35f))
        assertEquals(FocusZone.STANDARD, contract.resolveFocusZone(1.2f))
        assertEquals(FocusZone.STANDARD, contract.resolveFocusZone(4.5f))
        assertEquals(FocusZone.HYPERFOCAL_INFINITY, contract.resolveFocusZone(4.51f))
        assertEquals(FocusZone.HYPERFOCAL_INFINITY, contract.resolveFocusZone(null))

        // 2. tnum 格式化精确校验
        assertEquals("0.18m", contract.formatDistanceLabel(0.18f))
        assertEquals("0.42m", contract.formatDistanceLabel(0.42f))
        assertEquals("1.2m", contract.formatDistanceLabel(1.2f))
        assertEquals("3.5m", contract.formatDistanceLabel(3.5f))
        assertEquals("12m", contract.formatDistanceLabel(12.0f))
        assertEquals("∞", contract.formatDistanceLabel(null))

        // 3. TalkBack 中文无障碍描述校验
        assertEquals("手动对焦，微距 0.18 米", contract.buildAccessibilityLabel(FocusZone.MACRO, "0.18m"))
        assertEquals("手动对焦，常规 1.2 米", contract.buildAccessibilityLabel(FocusZone.STANDARD, "1.2m"))
        assertEquals("手动对焦，超焦距 6.5 米", contract.buildAccessibilityLabel(FocusZone.HYPERFOCAL_INFINITY, "6.5m"))
        assertEquals("手动对焦，无穷远", contract.buildAccessibilityLabel(FocusZone.HYPERFOCAL_INFINITY, "∞"))

        // 4. 全行程遥测校验 + 文案红线守卫（严禁 /100 与老气文案）
        val forbidden = listOf("/100", "第一次", "初次", "首次", "乌丝栏", "宣纸", "朱砂", "跋文", "展签", "入馆", "合匣")
        var sawMacro = false
        var sawStandard = false
        var sawHyperfocal = false
        var sawInfinity = false

        for (step in 0..100) {
            val t = step / 100f
            val telemetry = contract.resolveFocusTelemetry(t)
            when (telemetry.zone) {
                FocusZone.MACRO -> {
                    sawMacro = true
                    assertFalse(telemetry.hyperfocalPulse)
                }
                FocusZone.STANDARD -> {
                    sawStandard = true
                    assertFalse(telemetry.hyperfocalPulse)
                }
                FocusZone.HYPERFOCAL_INFINITY -> {
                    sawHyperfocal = true
                    assertTrue(telemetry.hyperfocalPulse)
                    if (telemetry.distanceMeters == null) {
                        sawInfinity = true
                        assertEquals("∞", telemetry.displayLabel)
                        assertEquals("手动对焦，无穷远", telemetry.accessibilityLabel)
                    }
                }
            }
            val capsule = contract.formatCapsuleLabel(telemetry)
            assertTrue("微浮标必须以 MF · 开头: $capsule", capsule.startsWith("MF · "))
            for (word in forbidden) {
                assertFalse("displayLabel 严禁包含 '$word': ${telemetry.displayLabel}", telemetry.displayLabel.contains(word))
                assertFalse("accessibilityLabel 严禁包含 '$word': ${telemetry.accessibilityLabel}", telemetry.accessibilityLabel.contains(word))
                assertFalse("capsule 严禁包含 '$word': $capsule", capsule.contains(word))
            }
        }
        assertTrue("全行程必须覆盖微距区", sawMacro)
        assertTrue("全行程必须覆盖常规区", sawStandard)
        assertTrue("全行程必须覆盖超焦距区", sawHyperfocal)
        assertTrue("全行程必须覆盖无穷远", sawInfinity)
    }

    @Test
    fun focusPullBreathingScaleIsClampedAndResetsToUnityOnRelease() {
        val contract = ManualFocusOpticsContract

        // 松手态恒为 1.0f
        assertEquals(1.0f, contract.computeFocusPullBreathingScale(0.0f, isDragging = false), 1e-6f)
        assertEquals(1.0f, contract.computeFocusPullBreathingScale(0.25f, isDragging = false), 1e-6f)
        assertEquals(1.0f, contract.computeFocusPullBreathingScale(-0.5f, isDragging = false), 1e-6f)

        // 拖拽微小变化产生克制呼吸增量，严格在 (1.0f, 1.012f] 内
        val gentle = contract.computeFocusPullBreathingScale(0.02f, isDragging = true)
        assertTrue("轻微旋动应产生克制呼吸增量: $gentle", gentle > 1.0f && gentle < ManualFocusOpticsContract.BREATHING_MAX_SCALE)

        // 负方向对称一致
        val gentleNeg = contract.computeFocusPullBreathingScale(-0.02f, isDragging = true)
        assertEquals(gentle, gentleNeg, 1e-6f)

        // 极速大幅拉焦严格钳位在 1.012f，零眩晕感
        val extreme = contract.computeFocusPullBreathingScale(0.95f, isDragging = true)
        assertEquals(ManualFocusOpticsContract.BREATHING_MAX_SCALE, extreme, 1e-6f)
        val overflow = contract.computeFocusPullBreathingScale(999f, isDragging = true)
        assertEquals(ManualFocusOpticsContract.BREATHING_MAX_SCALE, overflow, 1e-6f)

        // 非有限值安全回退 1.0f
        assertEquals(1.0f, contract.computeFocusPullBreathingScale(Float.NaN, isDragging = true), 1e-6f)
        assertEquals(1.0f, contract.computeFocusPullBreathingScale(Float.POSITIVE_INFINITY, isDragging = true), 1e-6f)
        assertEquals(1.0f, contract.computeFocusPullBreathingScale(Float.NEGATIVE_INFINITY, isDragging = true), 1e-6f)
    }

    @Test
    fun depthOfFieldBandWidensMonotonicallyWithDistanceAndStaysWithinBounds() {
        val contract = ManualFocusOpticsContract

        var prevWidth = 0f
        for (step in 0..100) {
            val t = step / 100f
            val (start, end) = contract.computeDepthOfFieldBand(t)
            val width = end - start
            assertTrue("景深起点必须在 [0, 1] 内: t=$t, start=$start", start in 0f..1f)
            assertTrue("景深终点必须在 [0, 1] 内: t=$t, end=$end", end in 0f..1f)
            assertTrue("景深区间必须有效且包含合焦点: t=$t, band=[$start, $end]", start <= t + 1e-5f && t <= end + 1e-5f)
            assertTrue("景深带宽必须随对焦距离单调拓宽: t=$t, prev=$prevWidth, width=$width", width >= prevWidth - 1e-5f)
            prevWidth = width
        }

        val (macroStart, macroEnd) = contract.computeDepthOfFieldBand(0.0f)
        val (infStart, infEnd) = contract.computeDepthOfFieldBand(1.0f)
        assertTrue("无穷远景深带宽必须显著宽于微距景深", (infEnd - infStart) > (macroEnd - macroStart) * 4f)
    }

    @Test
    fun nonFiniteAndInvalidInputsAreDefendedSafely() {
        val contract = ManualFocusOpticsContract

        // minFocusDiopters <= 0 或非有限值防御
        assertEquals(0f, contract.mapNormalizedToDiopters(0.2f, 0f), 1e-6f)
        assertEquals(0f, contract.mapNormalizedToDiopters(0.2f, -5f), 1e-6f)
        assertEquals(0f, contract.mapNormalizedToDiopters(0.2f, Float.NaN), 1e-6f)
        assertEquals(0f, contract.mapNormalizedToDiopters(0.2f, Float.POSITIVE_INFINITY), 1e-6f)

        // normalized 非有限与越界防御
        assertEquals(10.0f, contract.mapNormalizedToDiopters(-10f, 10.0f), 1e-4f)
        assertEquals(10.0f, contract.mapNormalizedToDiopters(Float.NEGATIVE_INFINITY, 10.0f), 1e-4f)
        assertEquals(0f, contract.mapNormalizedToDiopters(10f, 10.0f), 1e-6f)
        assertEquals(0f, contract.mapNormalizedToDiopters(Float.POSITIVE_INFINITY, 10.0f), 1e-6f)

        val nanTelemetry = contract.resolveFocusTelemetry(Float.NaN, 10.0f)
        assertTrue(nanTelemetry.normalizedPosition.isFinite())
        assertTrue(nanTelemetry.diopters.isFinite())
        assertFalse(nanTelemetry.displayLabel.isBlank())

        val fixedLensTelemetry = contract.resolveFocusTelemetry(0.3f, 0f)
        assertEquals(0f, fixedLensTelemetry.diopters, 1e-6f)
        assertNull(fixedLensTelemetry.distanceMeters)
        assertEquals("∞", fixedLensTelemetry.displayLabel)
        assertEquals(FocusZone.HYPERFOCAL_INFINITY, fixedLensTelemetry.zone)
        assertTrue(fixedLensTelemetry.hyperfocalPulse)

        // 机械限位穿越判定
        val standardTelemetry = contract.resolveFocusTelemetry(0.55f)
        val macroTelemetry = contract.resolveFocusTelemetry(0.15f)
        val hyperfocalTelemetry = contract.resolveFocusTelemetry(0.95f)
        assertTrue("常规切入微距应触发机械限位", contract.didCrossMechanicalDetent(standardTelemetry, macroTelemetry))
        assertTrue("常规切入超焦距/无穷远应触发机械限位", contract.didCrossMechanicalDetent(standardTelemetry, hyperfocalTelemetry))
        assertFalse("同区微调不应误触机械限位", contract.didCrossMechanicalDetent(standardTelemetry, contract.resolveFocusTelemetry(0.58f)))

        // CameraHardwareSession 优雅降级状态更新（无绑定设备时不崩溃）
        val session = CameraHardwareSession(initialHasPermission = false)
        session.configureHardwareManualFocus(minFocusDiopters = 0f, supported = false)
        assertFalse(session.manualFocusHardwareSupported)
        val fallbackTelemetry = session.updateManualFocus(0.25f, previewView = null)
        assertEquals(0.25f, session.manualFocusNormalized, 1e-4f)
        assertEquals(fallbackTelemetry.diopters, session.manualFocusDiopters, 1e-4f)
    }

    @Test
    fun staticSourceWiringAndRedlinesAuditPasses() {
        val sessionSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt").readText()
        assertTrue(
            "CameraHardwareSession 必须接入 ManualFocusOpticsContract.mapNormalizedToDiopters",
            sessionSrc.contains("ManualFocusOpticsContract.mapNormalizedToDiopters("),
        )
        assertTrue(
            "CameraHardwareSession 必须支持 Camera2 LENS_FOCUS_DISTANCE 下发",
            sessionSrc.contains("CaptureRequest.LENS_FOCUS_DISTANCE"),
        )
        assertTrue(
            "CameraHardwareSession 必须检测 LENS_INFO_MINIMUM_FOCUS_DISTANCE 并支持优雅降级",
            sessionSrc.contains("CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE"),
        )

        val screenSrc = File("src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        assertTrue(
            "NotBoringCameraScreen 必须包含 ProFloatingManualFocusCapsuleHud",
            screenSrc.contains("internal fun ProFloatingManualFocusCapsuleHud("),
        )
        assertTrue(
            "NotBoringCameraScreen 必须包含 ProManualFocusDofRulerBar",
            screenSrc.contains("internal fun ProManualFocusDofRulerBar("),
        )
        assertTrue(
            "NotBoringCameraScreen 必须接入 ManualFocusOpticsContract.resolveFocusTelemetry",
            screenSrc.contains("ManualFocusOpticsContract.resolveFocusTelemetry("),
        )
        assertTrue(
            "NotBoringCameraScreen 必须接入 ManualFocusOpticsContract.computeDepthOfFieldBand",
            screenSrc.contains("ManualFocusOpticsContract.computeDepthOfFieldBand("),
        )
        assertTrue(
            "NotBoringCameraScreen 必须在微距/超焦距临界点触发机械限位微震",
            screenSrc.contains("ManualFocusOpticsContract.didCrossMechanicalDetent("),
        )
        assertFalse("NotBoringCameraScreen 严禁使用 fadeIn(", screenSrc.contains("fadeIn("))
        assertFalse("NotBoringCameraScreen 严禁使用 fadeOut(", screenSrc.contains("fadeOut("))
        assertFalse("NotBoringCameraScreen 严禁使用 Crossfade(", screenSrc.contains("Crossfade("))

        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue(
            "DualFormCameraHost 必须接入 ManualFocusOpticsContract.computeFocusPullBreathingScale",
            hostSrc.contains("ManualFocusOpticsContract.computeFocusPullBreathingScale("),
        )
        assertTrue(
            "DualFormCameraHost 必须挂载 ProFloatingManualFocusCapsuleHud",
            hostSrc.contains("ProFloatingManualFocusCapsuleHud("),
        )
        assertTrue(
            "DualFormCameraHost 必须挂载 ProManualFocusDofRulerBar",
            hostSrc.contains("ProManualFocusDofRulerBar("),
        )
        assertTrue(
            "DualFormCameraHost 必须使用 900ms 对焦微浮标驻留时长常量",
            hostSrc.contains("ManualFocusOpticsContract.FOCUS_CAPSULE_HOLD_AFTER_STOP_MS"),
        )
        assertFalse("DualFormCameraHost 严禁使用 fadeIn(", hostSrc.contains("fadeIn("))
        assertFalse("DualFormCameraHost 严禁使用 fadeOut(", hostSrc.contains("fadeOut("))
        assertFalse("DualFormCameraHost 严禁使用 Crossfade(", hostSrc.contains("Crossfade("))
    }
}

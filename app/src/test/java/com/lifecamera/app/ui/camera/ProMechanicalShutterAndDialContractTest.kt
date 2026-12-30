package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 78 轮 Pro 相机胶片拨盘物理惯性阻尼与快门半按/全按两段式物理触感契约
 * （[ProMechanicalShutterAndDialContract]）单元测试：
 * 覆盖拨盘速度自适应防抖与静音零音频守卫、快门按压深度 `0..2.8dp` 与 `0.93f..1.0f` 缩放边界、
 * 捕获中防重入锁止、`THERMAL_GUARD` 静态化与 `NaN`/`Infinity`/负值防御，
 * 以及源码零 `fadeIn`/`fadeOut`/`Crossfade` 与 `drawWithCache` 零每帧分配断言。
 */
class ProMechanicalShutterAndDialContractTest {

    @Test
    fun dialDetentFeedback_enforcesSpeedAdaptiveDebounceAndSilentZeroAudioGuard() {
        // 1. 低速细腻单响：防抖间隔 >= 45ms
        val slowSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
            angularVelocityDegPerSec = 30f,
            detentPhaseError = 0.1f,
            isThermalGuard = false,
            isSilentMode = false,
        )
        assertTrue(
            "低速拨盘防抖间隔必须 >= 45ms，实测=${slowSpec.debounceIntervalMs}",
            slowSpec.debounceIntervalMs >= ProMechanicalShutterAndDialContract.MIN_DIAL_DEBOUNCE_MS,
        )
        assertTrue(
            "非静音声学增益必须钳位在 0.25f..1.0f，实测=${slowSpec.acousticGain}",
            slowSpec.acousticGain in 0.25f..1.0f,
        )
        assertTrue(
            "触觉增益必须钳位在 0.25f..1.0f，实测=${slowSpec.hapticIntensity}",
            slowSpec.hapticIntensity in 0.25f..1.0f,
        )

        // 2. 高速快拨自然合并防高频蜂鸣：防抖间隔严格宽于低速
        val fastSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
            angularVelocityDegPerSec = 680f,
            detentPhaseError = -0.35f,
            isThermalGuard = false,
            isSilentMode = false,
        )
        assertTrue(
            "高速拨盘防抖间隔必须大于低速以自然合并防高频蜂鸣: slow=${slowSpec.debounceIntervalMs}, fast=${fastSpec.debounceIntervalMs}",
            fastSpec.debounceIntervalMs > slowSpec.debounceIntervalMs,
        )
        assertTrue(
            "高速拨盘防抖间隔必须保持在合理上限内",
            fastSpec.debounceIntervalMs <= ProMechanicalShutterAndDialContract.MAX_DIAL_DEBOUNCE_MS,
        )
        assertTrue("高速声学增益钳位 0.25f..1.0f", fastSpec.acousticGain in 0.25f..1.0f)
        assertTrue("高速触觉增益钳位 0.25f..1.0f", fastSpec.hapticIntensity in 0.25f..1.0f)
        assertTrue("高速滚花齿影呼吸强度应高于低速", fastSpec.knurlShadowBreath > slowSpec.knurlShadowBreath)

        // 3. 防抖触发判定：冷却窗内严格拦截，满冷却窗放行
        assertTrue(
            "首次触发应放行",
            ProMechanicalShutterAndDialContract.shouldAcceptDialDetentTrigger(
                nowMs = 1000L,
                lastTriggerMs = Long.MIN_VALUE,
                feedbackSpec = fastSpec,
            ),
        )
        assertFalse(
            "高速冷却窗内严禁重触发以防高频蜂鸣",
            ProMechanicalShutterAndDialContract.shouldAcceptDialDetentTrigger(
                nowMs = 1000L + fastSpec.debounceIntervalMs - 1L,
                lastTriggerMs = 1000L,
                feedbackSpec = fastSpec,
            ),
        )
        assertTrue(
            "达到高速自适应防抖间隔后放行",
            ProMechanicalShutterAndDialContract.shouldAcceptDialDetentTrigger(
                nowMs = 1000L + fastSpec.debounceIntervalMs,
                lastTriggerMs = 1000L,
                feedbackSpec = fastSpec,
            ),
        )

        // 4. 静音模式红线：自动归零音频但温柔保留触觉（0.25f..1.0f）
        val silentSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
            angularVelocityDegPerSec = 420f,
            detentPhaseError = 0.25f,
            isThermalGuard = false,
            isSilentMode = true,
        )
        assertEquals("静音模式音频增益必须严格为 0f", 0f, silentSpec.acousticGain, 1e-6f)
        assertTrue(
            "静音模式必须保留清晰实体触觉 (0.25f..1.0f)，实测=${silentSpec.hapticIntensity}",
            silentSpec.hapticIntensity in 0.25f..1.0f,
        )
    }

    @Test
    fun dialDetentFeedback_thermalGuardStaticizesAndDefendsNonFiniteAndNegativeInputs() {
        // THERMAL_GUARD 下自动静态化高光微偏移与滚花齿影呼吸
        val thermalSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
            angularVelocityDegPerSec = 540f,
            detentPhaseError = 0.42f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
            isSilentMode = false,
        )
        assertTrue("THERMAL_GUARD 必须标记 isThermalStatic", thermalSpec.isThermalStatic)
        assertEquals("THERMAL_GUARD 下高光微偏移必须静态归零", 0f, thermalSpec.highlightMicroShiftDp, 1e-6f)
        assertEquals("THERMAL_GUARD 下归一化高光微偏移必须静态归零", 0f, thermalSpec.highlightMicroShiftNormalized, 1e-6f)
        assertEquals("THERMAL_GUARD 下滚花齿影呼吸必须静态归零", 0f, thermalSpec.knurlShadowBreath, 1e-6f)
        assertTrue("THERMAL_GUARD 下仍保持有效触觉区间", thermalSpec.hapticIntensity in 0.25f..1.0f)
        assertTrue("THERMAL_GUARD 下仍保持有效声学区间", thermalSpec.acousticGain in 0.25f..1.0f)

        // 负角速度（反向旋转）对称处理，NaN / Infinity / 越界相位误差全面防御
        val negVelSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
            angularVelocityDegPerSec = -360f,
            detentPhaseError = -0.25f,
            isThermalGuard = false,
            isSilentMode = false,
        )
        val posVelSpec = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
            angularVelocityDegPerSec = 360f,
            detentPhaseError = 0.25f,
            isThermalGuard = false,
            isSilentMode = false,
        )
        assertEquals("正反向角速度防抖间隔应对称一致", posVelSpec.debounceIntervalMs, negVelSpec.debounceIntervalMs)
        assertEquals("正反向触觉强度应对称一致", posVelSpec.hapticIntensity, negVelSpec.hapticIntensity, 1e-5f)

        val corruptedPairs = listOf(
            Float.NaN to Float.NaN,
            Float.POSITIVE_INFINITY to Float.NEGATIVE_INFINITY,
            Float.NEGATIVE_INFINITY to 99f,
            -99999f to -99f,
        )
        for ((vel, phase) in corruptedPairs) {
            val safe = ProMechanicalShutterAndDialContract.computeDialDetentFeedbackSpec(
                angularVelocityDegPerSec = vel,
                detentPhaseError = phase,
                isThermalGuard = false,
                isSilentMode = false,
            )
            assertTrue("debounceIntervalMs 必须 >= 45ms", safe.debounceIntervalMs >= 45L)
            assertTrue("acousticGain 必须有限且在 0.25f..1.0f", safe.acousticGain.isFinite() && safe.acousticGain in 0.25f..1.0f)
            assertTrue("hapticIntensity 必须有限且在 0.25f..1.0f", safe.hapticIntensity.isFinite() && safe.hapticIntensity in 0.25f..1.0f)
            assertTrue("highlightMicroShiftDp 必须有限", safe.highlightMicroShiftDp.isFinite())
            assertTrue("knurlShadowBreath 必须有限且在 0f..1f", safe.knurlShadowBreath.isFinite() && safe.knurlShadowBreath in 0f..1f)
            assertTrue("detentResistance 必须有限且在 0f..1f", safe.detentResistance.isFinite() && safe.detentResistance in 0f..1f)
        }

        // 相位误差计算防御 NaN / Infinity / 非正步距
        assertEquals(0f, ProMechanicalShutterAndDialContract.computeDetentPhaseError(Float.NaN, 0.5f), 1e-6f)
        assertEquals(0f, ProMechanicalShutterAndDialContract.computeDetentPhaseError(1.0f, 0f), 1e-6f)
        assertEquals(0f, ProMechanicalShutterAndDialContract.computeDetentPhaseError(Float.POSITIVE_INFINITY, 0.5f), 1e-6f)
    }

    @Test
    fun ceramicShutterPressSpec_enforcesTwoStageDepthScaleBoundsAndMonotonicAo() {
        // 1. 未按压复位态
        val idle = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpec(
            isPressed = false,
            pressDurationMs = 120f,
            isCapturing = false,
        )
        assertEquals(CeramicShutterStage.IDLE, idle.stage)
        assertFalse(idle.isCaptureLocked)
        assertEquals(0f, idle.sinkDepthDp, 1e-6f)
        assertEquals(1.0f, idle.buttonScale, 1e-6f)
        assertEquals(0f, idle.recessContactAoDepth, 1e-6f)

        // 2. 半按 -> 全按全行程曲线单调且严格钳位在 0..2.8dp 与 0.93f..1.0f
        var prevDepth = -1f
        var prevScale = 2f
        var prevAo = -1f
        val sampleDurations = listOf(0f, 15f, 35f, 65f, 70f, 110f, 150f, 180f, 300f)
        for (ms in sampleDurations) {
            val spec = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpec(
                isPressed = true,
                pressDurationMs = ms,
                isCapturing = false,
            )
            assertFalse(spec.isCaptureLocked)
            assertTrue("下陷深度必须钳位在 0.0..2.8dp，ms=$ms 实测=${spec.sinkDepthDp}", spec.sinkDepthDp in 0f..2.8f)
            assertTrue("按钮缩放比必须钳位在 0.93f..1.0f，ms=$ms 实测=${spec.buttonScale}", spec.buttonScale in 0.93f..1.0f)
            assertTrue("内槽接触 AO 必须在 0f..1f，ms=$ms 实测=${spec.recessContactAoDepth}", spec.recessContactAoDepth in 0f..1f)
            assertTrue("顶光高光位移必须非负且有限", spec.topHighlightShiftDp.isFinite() && spec.topHighlightShiftDp >= 0f)
            assertTrue("按压越久下陷深度单调非递减", spec.sinkDepthDp >= prevDepth - 1e-5f)
            assertTrue("按压越久按钮缩放单调非递增", spec.buttonScale <= prevScale + 1e-5f)
            assertTrue("按压越深内槽接触 AO 压影单调非递减", spec.recessContactAoDepth >= prevAo - 1e-5f)
            prevDepth = spec.sinkDepthDp
            prevScale = spec.buttonScale
            prevAo = spec.recessContactAoDepth
        }

        val halfPress = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpec(
            isPressed = true,
            pressDurationMs = 40f,
            isCapturing = false,
        )
        assertEquals(CeramicShutterStage.HALF_PRESS, halfPress.stage)

        val fullPress = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpec(
            isPressed = true,
            pressDurationMs = 200f,
            isCapturing = false,
        )
        assertEquals(CeramicShutterStage.FULL_PRESS, fullPress.stage)
        assertEquals(2.8f, fullPress.sinkDepthDp, 1e-5f)
        assertEquals(0.93f, fullPress.buttonScale, 1e-5f)
        assertEquals(1.0f, fullPress.recessContactAoDepth, 1e-5f)
        assertTrue("全按顶光高光偏移应为正", fullPress.topHighlightShiftDp > 0f)
    }

    @Test
    fun ceramicShutterPressSpec_locksDuringCaptureAndDefendsThermalAndNonFiniteInputs() {
        // 捕获忙碌态严格锁止防二次误触
        val locked = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpec(
            isPressed = true,
            pressDurationMs = 180f,
            isCapturing = true,
        )
        assertEquals(CeramicShutterStage.CAPTURING_LOCKED, locked.stage)
        assertTrue("捕获中必须锁止防重入", locked.isCaptureLocked)
        assertEquals(0f, locked.sinkDepthDp, 1e-6f)
        assertEquals(1.0f, locked.buttonScale, 1e-6f)
        assertEquals(0f, locked.topHighlightShiftDp, 1e-6f)
        assertEquals(0f, locked.recessContactAoDepth, 1e-6f)

        val lockedFromProgress = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpecFromProgress(
            pressProgress = 1.0f,
            isCapturing = true,
        )
        assertTrue(lockedFromProgress.isCaptureLocked)
        assertEquals(0f, lockedFromProgress.sinkDepthDp, 1e-6f)
        assertEquals(1.0f, lockedFromProgress.buttonScale, 1e-6f)

        // THERMAL_GUARD 下顶光高光位移静态归零，但保留核心下陷与缩放物理反馈
        val thermalPress = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpec(
            isPressed = true,
            pressDurationMs = 180L,
            isCapturing = false,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue(thermalPress.isThermalStatic)
        assertEquals("THERMAL_GUARD 下顶光高光位移应静态归零", 0f, thermalPress.topHighlightShiftDp, 1e-6f)
        assertEquals(2.8f, thermalPress.sinkDepthDp, 1e-5f)
        assertEquals(0.93f, thermalPress.buttonScale, 1e-5f)

        // NaN / Infinity / 负值防御
        val badDurations = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -50f)
        for (d in badDurations) {
            val safe = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpec(
                isPressed = true,
                pressDurationMs = d,
                isCapturing = false,
            )
            assertTrue("异常时长下 sinkDepthDp 必须有限且在 0..2.8dp", safe.sinkDepthDp.isFinite() && safe.sinkDepthDp in 0f..2.8f)
            assertTrue("异常时长下 buttonScale 必须有限且在 0.93f..1.0f", safe.buttonScale.isFinite() && safe.buttonScale in 0.93f..1.0f)
            assertTrue("异常时长下 recessContactAoDepth 必须有限且在 0..1", safe.recessContactAoDepth.isFinite() && safe.recessContactAoDepth in 0f..1f)
        }
        val badProgress = ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpecFromProgress(
            pressProgress = Float.NaN,
            isCapturing = false,
        )
        assertEquals(0f, badProgress.sinkDepthDp, 1e-6f)
        assertEquals(1.0f, badProgress.buttonScale, 1e-6f)
    }

    @Test
    fun staticRedlineGuard_zeroForbiddenTransitionsAndUiWiringPreserved() {
        val projectRoot = locateProjectRoot()
        val contractSrc = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/ProMechanicalShutterAndDialContract.kt",
        ).readText()
        val screenSrc = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt",
        ).readText()
        val hostSrc = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
        ).readText()
        val picoSrc = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt",
        ).readText()

        // 1. 源码零 fadeIn / fadeOut / Crossfade 红线断言
        val forbiddenTokens = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (token in forbiddenTokens) {
            assertFalse("ProMechanicalShutterAndDialContract 严禁使用 $token", contractSrc.contains(token))
            assertFalse("NotBoringCameraScreen 严禁使用 $token", screenSrc.contains(token))
            assertFalse("DualFormCameraHost 严禁使用 $token", hostSrc.contains(token))
        }

        // 2. Pro 快门按钮必须使用 drawWithCache 零每帧分配渲染并接入契约
        val shutterStart = screenSrc.indexOf("internal fun ProCeramicWhiteShutterCap(")
        val hudStart = screenSrc.indexOf("internal fun ProViewfinderBottomHud(")
        assertTrue("NotBoringCameraScreen 必须包含 ProCeramicWhiteShutterCap", shutterStart >= 0 && hudStart > shutterStart)
        val shutterBody = screenSrc.substring(shutterStart, hudStart)
        assertTrue("ProCeramicWhiteShutterCap 必须使用 drawWithCache 零每帧分配", shutterBody.contains("drawWithCache"))
        assertTrue(
            "ProCeramicWhiteShutterCap 必须接入 ProMechanicalShutterAndDialContract",
            shutterBody.contains("ProMechanicalShutterAndDialContract.computeCeramicShutterPressSpecFromProgress("),
        )

        // 3. 滚花滚轮与宿主正确接入且完整保留第 65/67/71/74 轮既有工艺
        assertTrue("滚花滚轮必须接入 computeDialDetentFeedbackSpec", screenSrc.contains("computeDialDetentFeedbackSpec("))
        assertTrue("DualFormCameraHost 必须接入 computeCeramicShutterPressSpec 锁止防重入", hostSrc.contains("computeCeramicShutterPressSpec("))
        assertTrue("保留第 65 轮隐形光学重力水平仪", hostSrc.contains("ProHorizonLevelOverlay("))
        assertTrue("保留第 67 轮镜间机械快门曜石黑瞬暗", hostSrc.contains("LeafShutterBlackoutOverlay("))
        assertTrue("保留第 71 轮 CNC 光学取景窗微工艺", hostSrc.contains("ProOpticalBezelOverlay("))
        assertFalse("Pico 取景覆层严禁被 Pro 机械快门契约侵入", picoSrc.contains("ProMechanicalShutterAndDialContract"))
    }

    private fun locateProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main/java").exists()) cwd else cwd.parentFile ?: cwd
    }
}

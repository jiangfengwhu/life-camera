package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 79 轮 Pico Cam 便携相机底盘微喷砂漆面物理反光、橄榄亚克力闪光灯光学充放电
 * 与底部上滑无缝变形契约（[PicoPortableChassisCraftContract]）单元测试：
 * 覆盖机身倒角掠射高光上限 `<= 0.22f`、胶囊凹槽接触 AO 加深、闪光灯亚克力辉光 `<= 0.35f`
 * 与 `0.93f..1.0f` 按压区间、上滑变形临界点单调性、`>= 48dp` 热区与 `>= 12dp` 零重叠间距、
 * `THERMAL_GUARD` 与 `NaN`/`Infinity`/负值防御，以及源码零 `fadeIn`/`fadeOut`/`Crossfade`
 * 与 Pico 取景框零文字断言。
 */
class PicoPortableChassisCraftContractTest {

    @Test
    fun chassisLightingSpec_enforcesBevelAlphaCapAndCapsuleContactAoMonotonicity() {
        val tiltSamples = listOf(-2.5f, -1.0f, -0.5f, 0f, 0.5f, 1.0f, 2.5f)
        val pressSamples = listOf(0f, 0.25f, 0.5f, 0.75f, 1.0f)

        // 1. 全组合采样：顶部 CNC 弧面倒角掠射高光严格 <= 0.22f，绝不泛白成塑料反光
        for (tx in tiltSamples) {
            for (ty in tiltSamples) {
                for (press in pressSamples) {
                    val spec = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(
                        gyroTiltX = tx,
                        gyroTiltY = ty,
                        shutterPressProgress = press,
                        isThermalGuard = false,
                    )
                    assertTrue(
                        "倒角掠射高光必须严格 <= 0.22f，实测=${spec.bevelGrazingAlpha}",
                        spec.bevelGrazingAlpha in PicoPortableChassisCraftContract.MIN_BEVEL_GRAZING_ALPHA..PicoPortableChassisCraftContract.MAX_BEVEL_GRAZING_ALPHA,
                    )
                    assertTrue("bevelHighlightShiftX 必须有限且受控", spec.bevelHighlightShiftX.isFinite() && spec.bevelHighlightShiftX in -0.35f..0.35f)
                    assertTrue("bevelHighlightShiftY 必须有限且受控", spec.bevelHighlightShiftY.isFinite() && spec.bevelHighlightShiftY in -0.20f..0.20f)
                    assertTrue("bevelHighlightShiftDp 必须有限且受控", spec.bevelHighlightShiftDp.isFinite() && spec.bevelHighlightShiftDp in -6f..6f)
                    assertTrue("胶囊接触 AO 系数必须在 1.0f..1.45f", spec.capsuleContactAoMultiplier in 1.0f..1.45f)
                    assertFalse(spec.isThermalStatic)
                }
            }
        }

        // 2. 陀螺仪 X 倾角单调平滑驱动倒角掠射高光位移
        var prevShiftDp = Float.NEGATIVE_INFINITY
        for (step in -10..10) {
            val tilt = step / 10f
            val spec = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(
                gyroTiltX = tilt,
                gyroTiltY = 0f,
                shutterPressProgress = 0f,
            )
            if (step > -10) {
                assertTrue("倒角高光位移必须随 tiltX 严格单调递增", spec.bevelHighlightShiftDp > prevShiftDp)
            }
            prevShiftDp = spec.bevelHighlightShiftDp
        }

        // 3. 快门按压进度单调加深胶囊凹槽底部接触 AO 压影系数
        var prevAoMult = 0f
        for (press in pressSamples) {
            val spec = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(
                gyroTiltX = 0f,
                gyroTiltY = 0f,
                shutterPressProgress = press,
            )
            assertTrue("胶囊接触 AO 系数必须随快门按压单调非递减", spec.capsuleContactAoMultiplier >= prevAoMult)
            prevAoMult = spec.capsuleContactAoMultiplier
        }
        val idleAo = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(0f, 0f, 0f)
        val fullAo = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(0f, 0f, 1f)
        assertTrue(
            "满按快门胶囊接触 AO 必须显著深于静止态: idle=${idleAo.capsuleContactAoMultiplier}, full=${fullAo.capsuleContactAoMultiplier}",
            fullAo.capsuleContactAoMultiplier > idleAo.capsuleContactAoMultiplier,
        )
    }

    @Test
    fun flashCapacitorSpec_enforcesGlowCapTirRimAndPressScaleBounds() {
        // 1. 关闭且无充放电脉冲时，亚克力内部辉光为 0f，按压微缩为 1.0f
        val offIdle = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
            isEnabled = false,
            chargeProgress = 0f,
            dischargePulse = 0f,
            pressProgress = 0f,
        )
        assertEquals(0f, offIdle.internalGlowAlpha, 1e-6f)
        assertEquals(1.0f, offIdle.pressScale, 1e-6f)
        assertFalse(offIdle.isEnergized)

        // 2. 开启/充能/放电全组合：亚克力内部辉光严格 <= 0.35f，按压微缩严格在 0.93f..1.0f
        val phases = listOf(-0.5f, 0f, 0.25f, 0.6f, 1.0f, 2.5f)
        for (enabled in listOf(false, true)) {
            for (charge in phases) {
                for (discharge in phases) {
                    for (press in phases) {
                        val spec = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
                            isEnabled = enabled,
                            chargeProgress = charge,
                            dischargePulse = discharge,
                            pressProgress = press,
                        )
                        assertTrue(
                            "闪光灯亚克力内部辉光必须严格 <= 0.35f，实测=${spec.internalGlowAlpha}",
                            spec.internalGlowAlpha in 0f..PicoPortableChassisCraftContract.MAX_FLASH_INTERNAL_GLOW_ALPHA,
                        )
                        assertTrue(
                            "边缘全内反射微亮边必须在 0f..0.48f，实测=${spec.tirRimAlpha}",
                            spec.tirRimAlpha in 0f..PicoPortableChassisCraftContract.MAX_FLASH_TIR_RIM_ALPHA,
                        )
                        assertTrue(
                            "闪光灯按压微缩必须在 0.93f..1.0f，实测=${spec.pressScale}",
                            spec.pressScale in PicoPortableChassisCraftContract.MIN_FLASH_PRESS_SCALE..PicoPortableChassisCraftContract.MAX_FLASH_PRESS_SCALE,
                        )
                        assertTrue("按压下沉位移必须在 0f..1.6f", spec.pressSinkDp in 0f..1.6f)
                    }
                }
            }
        }

        // 3. 充能与放电提升内部柔和透光辉光与边缘全内反射亮边
        val enabledIdle = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
            isEnabled = true,
            chargeProgress = 0f,
            dischargePulse = 0f,
        )
        val enabledCharged = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
            isEnabled = true,
            chargeProgress = 0.85f,
            dischargePulse = 0f,
        )
        val enabledDischarged = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
            isEnabled = true,
            chargeProgress = 0.5f,
            dischargePulse = 1.0f,
        )
        assertTrue("开启态应激发柔和透光微辉", enabledIdle.internalGlowAlpha > 0f && enabledIdle.isEnergized)
        assertTrue("电容充能应提升亚克力内部微辉", enabledCharged.internalGlowAlpha > enabledIdle.internalGlowAlpha)
        assertTrue("闪光放电应达到受控峰值微辉 (<= 0.35f)", enabledDischarged.internalGlowAlpha >= enabledCharged.internalGlowAlpha)
        assertTrue("充放电应提亮全内反射微亮边", enabledDischarged.tirRimAlpha > enabledIdle.tirRimAlpha)

        // 4. 按压微缩单调递减，端点精确覆盖 1.0f -> 0.93f
        var prevScale = 2f
        for (step in 0..10) {
            val p = step / 10f
            val spec = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
                isEnabled = true,
                chargeProgress = 0.2f,
                dischargePulse = 0f,
                pressProgress = p,
            )
            assertTrue("按压越深 pressScale 必须单调非递增", spec.pressScale <= prevScale + 1e-6f)
            prevScale = spec.pressScale
        }
        val fullPress = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
            isEnabled = true,
            chargeProgress = 0f,
            dischargePulse = 0f,
            pressProgress = 1.0f,
        )
        assertEquals(0.93f, fullPress.pressScale, 1e-5f)
    }

    @Test
    fun picoToProMorphThresholdSpec_isMonotonicSmoothWithLatchInflectionAndHotzoneGuards() {
        val screenHeightPx = 2400f
        val latchPx = screenHeightPx * PicoPortableChassisCraftContract.LATCH_THRESHOLD_SCREEN_RATIO

        // 1. 从 0px 到 1200px 细粒度采样：变形进度严格单调非递减、平滑无跳变
        var prevProgress = -1f
        for (px in 0..1200 step 12) {
            val spec = PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec(
                dragUpPx = px.toFloat(),
                screenHeightPx = screenHeightPx,
            )
            assertTrue("morphProgress 必须在 0f..1f，px=$px 实测=${spec.morphProgress}", spec.morphProgress in 0f..1f)
            assertTrue("dampingResistance 必须在 0f..1f", spec.dampingResistance in 0f..1f)
            assertEquals("热区守卫必须 >= 48dp", 48f, spec.minTouchTargetDp, 1e-5f)
            assertEquals("零重叠间距守卫必须 >= 12dp", 12f, spec.minClearanceGapDp, 1e-5f)
            if (px > 0) {
                assertTrue(
                    "morphProgress 必须单调递增: px=$px prev=$prevProgress cur=${spec.morphProgress}",
                    spec.morphProgress >= prevProgress - 1e-6f,
                )
                assertTrue(
                    "单步 12px 位移下变形进度必须平滑无跳变: delta=${spec.morphProgress - prevProgress}",
                    (spec.morphProgress - prevProgress) < 0.04f,
                )
            }
            prevProgress = spec.morphProgress
        }

        // 2. 机械卡扣临界点前后无跳变、阻尼拐点在临界点达峰并在越过后回落
        val beforeLatch = PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec(latchPx - 1f, screenHeightPx)
        val atLatch = PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec(latchPx, screenHeightPx)
        val afterLatch = PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec(latchPx + 1f, screenHeightPx)
        val deepPull = PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec(latchPx * 2.6f, screenHeightPx)

        assertFalse("临界点前不应标记 hasReachedLatch", beforeLatch.hasReachedLatch)
        assertTrue("抵达临界点必须标记 hasReachedLatch", atLatch.hasReachedLatch)
        assertTrue("越过临界点保持 hasReachedLatch", afterLatch.hasReachedLatch)
        assertTrue(
            "临界点处连续无跳变: before=${beforeLatch.morphProgress}, at=${atLatch.morphProgress}, after=${afterLatch.morphProgress}",
            kotlin.math.abs(atLatch.morphProgress - beforeLatch.morphProgress) < 0.01f &&
                kotlin.math.abs(afterLatch.morphProgress - atLatch.morphProgress) < 0.01f,
        )
        assertTrue(
            "机械卡扣临界点阻尼应高于深拉释放区: at=${atLatch.dampingResistance}, deep=${deepPull.dampingResistance}",
            atLatch.dampingResistance > deepPull.dampingResistance,
        )
        assertTrue("触觉棘轮步进档位随深拉递增", deepPull.ratchetStepIndex >= atLatch.ratchetStepIndex && atLatch.ratchetStepIndex > 0)

        // 3. 双向跨越卡扣临界点检测
        assertTrue(
            "上拉跨越临界点必须触发棘轮",
            PicoPortableChassisCraftContract.didCrossLatchThreshold(latchPx - 5f, latchPx + 5f, screenHeightPx),
        )
        assertTrue(
            "回撤跨越临界点必须触发棘轮",
            PicoPortableChassisCraftContract.didCrossLatchThreshold(latchPx + 5f, latchPx - 5f, screenHeightPx),
        )
        assertFalse(
            "同侧移动不得误触发棘轮",
            PicoPortableChassisCraftContract.didCrossLatchThreshold(latchPx - 40f, latchPx - 10f, screenHeightPx),
        )

        // 4. >= 48dp 热区与 >= 12dp 零重叠间距守卫（与 PicoChassisLayoutContract 实测几何联动校验）
        val geo = PicoChassisLayoutContract.computePicoChassisGeometry(390f, 472f, 24f)
        assertTrue(
            "标准 Pico 控件（>= 48dp）与布局间隙（>= 12dp）必须通过守卫",
            PicoPortableChassisCraftContract.verifyTouchTargetsAndClearance(
                controlTouchTargetDps = listOf(48f, 48f, 70f, 48f, 48f),
                topBarToViewfinderGapDp = 12f,
                viewfinderToWellGapDp = geo.gapDp,
            ),
        )
        assertFalse(
            "小于 48dp 的触控热区必须被守卫拦截",
            PicoPortableChassisCraftContract.verifyTouchTargetsAndClearance(
                controlTouchTargetDps = listOf(48f, 42f, 70f),
                topBarToViewfinderGapDp = 14f,
                viewfinderToWellGapDp = 16f,
            ),
        )
        assertFalse(
            "小于 12dp 的零重叠间距必须被守卫拦截",
            PicoPortableChassisCraftContract.verifyTouchTargetsAndClearance(
                controlTouchTargetDps = listOf(48f, 48f, 70f),
                topBarToViewfinderGapDp = 10f,
                viewfinderToWellGapDp = 16f,
            ),
        )
        assertFalse(
            "空控件列表或 NaN 间距必须被守卫拦截",
            PicoPortableChassisCraftContract.verifyTouchTargetsAndClearance(
                controlTouchTargetDps = emptyList(),
                topBarToViewfinderGapDp = Float.NaN,
                viewfinderToWellGapDp = 16f,
            ),
        )
    }

    @Test
    fun thermalGuardStaticizesAndNonFiniteNegativeInputsAreDefended() {
        // 1. THERMAL_GUARD 下机身倒角高光位移自动静态化归零，强度保持保守 <= 0.22f
        val thermalLighting = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(
            gyroTiltX = 0.85f,
            gyroTiltY = -0.65f,
            shutterPressProgress = 0.7f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue(thermalLighting.isThermalStatic)
        assertEquals(0f, thermalLighting.bevelHighlightShiftX, 1e-6f)
        assertEquals(0f, thermalLighting.bevelHighlightShiftY, 1e-6f)
        assertEquals(0f, thermalLighting.bevelHighlightShiftDp, 1e-6f)
        assertTrue(thermalLighting.bevelGrazingAlpha <= PicoPortableChassisCraftContract.MAX_BEVEL_GRAZING_ALPHA)

        // 2. THERMAL_GUARD 下闪光灯动态充放电脉冲静态化，保留按压缩放与开启指示
        val thermalFlash = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
            isEnabled = true,
            chargeProgress = 1.0f,
            dischargePulse = 1.0f,
            pressProgress = 0.5f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue(thermalFlash.isThermalStatic)
        assertTrue(thermalFlash.internalGlowAlpha in 0f..PicoPortableChassisCraftContract.MAX_FLASH_INTERNAL_GLOW_ALPHA)
        assertTrue(thermalFlash.pressScale in 0.93f..1.0f)

        // 3. NaN / ±Infinity / 负值全面防御
        val badFloats = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -9999f, 9999f)
        for (bad in badFloats) {
            val l = PicoPortableChassisCraftContract.computePicoChassisLightingSpec(bad, bad, bad)
            assertTrue(l.bevelGrazingAlpha.isFinite() && l.bevelGrazingAlpha in 0.05f..0.22f)
            assertTrue(l.bevelHighlightShiftDp.isFinite() && l.bevelHighlightShiftDp in -6f..6f)
            assertTrue(l.capsuleContactAoMultiplier.isFinite() && l.capsuleContactAoMultiplier in 1.0f..1.45f)

            val f = PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec(
                isEnabled = true,
                chargeProgress = bad,
                dischargePulse = bad,
                pressProgress = bad,
            )
            assertTrue(f.internalGlowAlpha.isFinite() && f.internalGlowAlpha in 0f..0.35f)
            assertTrue(f.tirRimAlpha.isFinite() && f.tirRimAlpha in 0f..0.48f)
            assertTrue(f.pressScale.isFinite() && f.pressScale in 0.93f..1.0f)

            val m = PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec(bad, bad)
            assertTrue(m.morphProgress.isFinite() && m.morphProgress in 0f..1f)
            assertTrue(m.dampingResistance.isFinite() && m.dampingResistance in 0f..1f)
            assertTrue(m.latchThresholdPx.isFinite() && m.latchThresholdPx >= 0f)
            assertFalse(PicoPortableChassisCraftContract.didCrossLatchThreshold(bad, bad, bad))
        }
    }

    @Test
    fun staticRedlineGuard_zeroForbiddenTransitionsZeroPicoViewfinderTextAndDrawWithCacheWired() {
        val projectRoot = locateProjectRoot()
        val contractSrc = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/PicoPortableChassisCraftContract.kt",
        ).readText()
        val overlaySrc = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt",
        ).readText()
        val hostSrc = File(
            projectRoot,
            "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
        ).readText()

        // 1. 源码零 fadeIn / fadeOut / Crossfade 红线断言
        val forbiddenTokens = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (token in forbiddenTokens) {
            assertFalse("PicoPortableChassisCraftContract 严禁使用 $token", contractSrc.contains(token))
            assertFalse("PicoCamPortableOverlay 严禁使用 $token", overlaySrc.contains(token))
            assertFalse("DualFormCameraHost 严禁使用 $token", hostSrc.contains(token))
        }

        // 2. Pico 取景框覆层与按键零可见文字断言
        assertFalse("PicoCamPortableOverlay 严禁渲染任何可见 Text(", overlaySrc.contains("Text("))

        // 3. PicoOliveFlashButton 必须使用 drawWithCache 零每帧分配并接入契约
        val flashStart = overlaySrc.indexOf("internal fun PicoOliveFlashButton(")
        val shutterStart = overlaySrc.indexOf("internal fun PicoOrangeShutterCap(", flashStart)
        assertTrue("必须定位到 PicoOliveFlashButton 函数体", flashStart >= 0 && shutterStart > flashStart)
        val flashBody = overlaySrc.substring(flashStart, shutterStart)
        assertTrue("PicoOliveFlashButton 必须使用 drawWithCache 零每帧分配", flashBody.contains(".drawWithCache {"))
        assertTrue(
            "PicoOliveFlashButton 必须接入 computePicoFlashCapacitorSpec",
            flashBody.contains("PicoPortableChassisCraftContract.computePicoFlashCapacitorSpec("),
        )
        val flashOnDrawStart = flashBody.indexOf("onDrawBehind {")
        assertTrue("PicoOliveFlashButton 必须包含 onDrawBehind", flashOnDrawStart >= 0)
        val flashOnDrawBody = flashBody.substring(flashOnDrawStart)
        assertFalse("PicoOliveFlashButton onDrawBehind 热路径严禁每帧分配 Brush", flashOnDrawBody.contains("Brush."))
        assertFalse(
            "PicoOliveFlashButton onDrawBehind 热路径严禁每帧分配 Path()",
            Regex("\\bPath\\(").containsMatchIn(flashOnDrawBody),
        )

        // 4. DualFormCameraHost 接线与既有第 48/49/67/74 轮工艺完整保留断言
        assertTrue(
            "DualFormCameraHost 必须接入 computePicoChassisLightingSpec",
            hostSrc.contains("PicoPortableChassisCraftContract.computePicoChassisLightingSpec("),
        )
        assertTrue(
            "DualFormCameraHost 必须接入 computePicoToProMorphThresholdSpec",
            hostSrc.contains("PicoPortableChassisCraftContract.computePicoToProMorphThresholdSpec("),
        )
        assertTrue("保留第 48 轮底部锚定收窄胶囊 CNC 凹槽布局", hostSrc.contains("PicoChassisLayoutContract"))
        assertTrue("保留第 49 轮多画幅切换", hostSrc.contains("PicoAspectRatioCapsuleButton("))
        assertTrue("保留第 67 轮镜间机械快门曜石黑瞬暗", hostSrc.contains("LeafShutterBlackoutOverlay("))
        assertTrue("保留第 74 轮双摄物理镜框", hostSrc.contains("DualViewfinderToggleButton("))
    }

    private fun locateProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main/java").exists()) cwd else cwd.parentFile ?: cwd
    }
}

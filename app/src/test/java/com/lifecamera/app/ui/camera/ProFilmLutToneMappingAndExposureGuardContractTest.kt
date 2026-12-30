package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 94 轮 `ProFilmLutToneMappingAndExposureGuardContract` 完备 JVM 单元测试：
 * 1. 胶片高光滚降严格单调性与上限保护（任意正负 EV 与过曝输入永不死白）；
 * 2. 暗部黑位保底与趾区提亮（任意色系与负 EV 永不死黑）；
 * 3. 肤色区域饱和度安全收敛（不偏脏、不溢色，黑白卷严格保持 `R == G == B`）；
 * 4. `ULTRA` / `BALANCED` / `THERMAL_GUARD` 三档热降级实时预览预算（热降级关闭重型颗粒/色散而保留核心色准与 120fps）；
 * 5. `1/3 EV` 滚花拨盘滞回死区防边界抖动、归零零点检测与 `tnum` 文案同步；
 * 6. 手动对焦齿环微步进「近密远疏」单调性、滞回防抖与无穷远 `∞` 平滑锁止；
 * 7. 全量 `NaN` / `±Infinity` / 越界与非法参数防御。
 */
class ProFilmLutToneMappingAndExposureGuardContractTest {

    @Test
    fun highlightRollOff_isStrictlyMonotonicAndNeverClipsToPureWhiteAcrossAllStylesAndEv() {
        val sampleInputs = listOf(0.0f, 0.05f, 0.18f, 0.35f, 0.55f, 0.72f, 0.85f, 0.95f, 1.0f, 1.5f, 2.5f, 6.0f)
        val evLevels = listOf(-2.0f, -1.0f, 0.0f, 1.0f, 2.0f)

        for (style in FilmStyle.entries) {
            for (ev in evLevels) {
                val spec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
                    style = style,
                    exposureEv = ev,
                    renderTier = CraftRenderTier.ULTRA,
                )
                var prevOut = -1f
                for (x in sampleInputs) {
                    val out = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOff(x, spec)
                    assertTrue("输出必须为有限值: style=$style ev=$ev x=$x", out.isFinite())
                    assertTrue(
                        "色调映射必须严格单调递增: style=$style ev=$ev x=$x prev=$prevOut out=$out",
                        out > prevOut,
                    )
                    assertTrue(
                        "高光必须严格受限于 ceiling < 1.0f 杜绝死白: style=$style ev=$ev x=$x out=$out",
                        out <= spec.highlightCeiling && out < 1.0f,
                    )
                    prevOut = out
                }
            }
        }
    }

    @Test
    fun shadowBlackFloor_neverCrushesToPureBlackAndLiftsUnderNegativeEv() {
        for (style in FilmStyle.entries) {
            val neutralSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
                style = style,
                exposureEv = 0f,
            )
            val underExposedSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
                style = style,
                exposureEv = -2.0f,
            )

            val blackOutNeutral = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOff(0f, neutralSpec)
            val blackOutUnder = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOff(0f, underExposedSpec)

            assertTrue("零亮度暗部必须严格高于 0 杜绝死黑: style=$style out=$blackOutNeutral", blackOutNeutral > 0f)
            assertEquals(neutralSpec.shadowBlackFloor, blackOutNeutral, 1e-6f)
            assertTrue(
                "负 EV 欠曝下暗部黑位保底应温和抬升以保留暗部细节: style=$style",
                blackOutUnder > blackOutNeutral,
            )
        }
    }

    @Test
    fun positiveEv_pullsShoulderKneeEarlierAndStrengthensHighlightProtection() {
        val neutralSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
            style = FilmStyle.WES,
            exposureEv = 0f,
        )
        val overExposedSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
            style = FilmStyle.WES,
            exposureEv = 2.0f,
        )

        assertTrue(
            "正 EV 下肩部拐点应前移以提前承接高光",
            overExposedSpec.highlightShoulderKnee < neutralSpec.highlightShoulderKnee,
        )
        assertTrue(
            "正 EV 下滚降斜率系数应增强",
            overExposedSpec.highlightRollOffSlope > neutralSpec.highlightRollOffSlope,
        )
        assertTrue(
            "正 EV 下高光天花板应更克制以防死白",
            overExposedSpec.highlightCeiling < neutralSpec.highlightCeiling,
        )

        val overHighlightNeutral = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOff(1.2f, neutralSpec)
        val overHighlightPosEv = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOff(1.2f, overExposedSpec)
        assertTrue(
            "正 EV 保护规格对过曝高光应压得更柔和安全",
            overHighlightPosEv < overHighlightNeutral,
        )
    }

    @Test
    fun skinToneGuard_keepsSkinToneCleanWithoutOversaturationAndBwRemainsStrictlyMonochrome() {
        val wesSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
            style = FilmStyle.WES,
            exposureEv = 0.7f,
        )
        val skinResult = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOffRgb(
            r = 0.82f,
            g = 0.58f,
            b = 0.44f,
            spec = wesSpec,
        )
        assertTrue("暖调人像肤色区域应触发肤色饱和度安全保护", skinResult.skinToneGuardApplied)
        val inputChroma = 0.82f - 0.44f
        val outputChroma = skinResult.mappedRgb.r - skinResult.mappedRgb.b
        assertTrue(
            "肤色保护后色度应温和收敛防溢色: in=$inputChroma out=$outputChroma",
            outputChroma < inputChroma && outputChroma > 0.05f,
        )
        assertTrue(
            "肤色映射后保持自然暖色序 R > G > B 不偏脏",
            skinResult.mappedRgb.r > skinResult.mappedRgb.g && skinResult.mappedRgb.g > skinResult.mappedRgb.b,
        )

        val bwSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
            style = FilmStyle.BW,
            exposureEv = 0.3f,
        )
        val bwResult = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOffRgb(
            r = 0.82f,
            g = 0.58f,
            b = 0.44f,
            spec = bwSpec,
        )
        assertFalse("黑白卷不触发彩色肤色饱和度通道调制", bwResult.skinToneGuardApplied)
        assertEquals(bwResult.mappedRgb.r, bwResult.mappedRgb.g, 1e-6f)
        assertEquals(bwResult.mappedRgb.g, bwResult.mappedRgb.b, 1e-6f)
    }

    @Test
    fun thermalPipelineBudgets_disableHeavyOverlaysInThermalGuardWhilePreservingCoreColorAccuracyAt120Fps() {
        val ultra = ProFilmLutToneMappingAndExposureGuardContract.budgetFor(CraftRenderTier.ULTRA)
        val balanced = ProFilmLutToneMappingAndExposureGuardContract.budgetFor(CraftRenderTier.BALANCED)
        val thermalGuard = ProFilmLutToneMappingAndExposureGuardContract.budgetFor(CraftRenderTier.THERMAL_GUARD)

        // 全三档必须确保 120fps 流畅取景与核心胶片色准保留
        for (budget in listOf(ultra, balanced, thermalGuard)) {
            assertEquals(120, budget.targetPreviewFps)
            assertTrue(budget.enableCoreFilmColorMatrix)
            assertTrue(budget.enableToneRollOffGuard)
            assertEquals(1, budget.colorMatrix4x5PrecisionPassCount)
        }

        // ULTRA 全开
        assertTrue(ultra.enableFilmGrainOverlay)
        assertTrue(ultra.enableChromaticDispersionAndHalation)
        assertEquals(1.0f, ultra.grainBudgetScale, 1e-6f)
        assertEquals(1.0f, ultra.halationBudgetScale, 1e-6f)

        // BALANCED 关闭重型色散/微晕，颗粒半幅降载
        assertTrue(balanced.enableFilmGrainOverlay)
        assertFalse(balanced.enableChromaticDispersionAndHalation)
        assertEquals(0.5f, balanced.grainBudgetScale, 1e-6f)
        assertEquals(0.0f, balanced.halationBudgetScale, 1e-6f)

        // THERMAL_GUARD 关闭全部重型颗粒与色散/微晕附加层
        assertFalse(thermalGuard.enableFilmGrainOverlay)
        assertFalse(thermalGuard.enableChromaticDispersionAndHalation)
        assertEquals(0.0f, thermalGuard.grainBudgetScale, 1e-6f)
        assertEquals(0.0f, thermalGuard.halationBudgetScale, 1e-6f)

        val wesThermalSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
            style = FilmStyle.WES,
            exposureEv = 0f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertEquals(0f, wesThermalSpec.effectiveGrainStrength, 1e-6f)
        assertEquals(0f, wesThermalSpec.effectiveHalationStrength, 1e-6f)

        // 零分配：重复读取返回同一预算常量实例
        assertTrue(ultra === ProFilmLutToneMappingAndExposureGuardContract.budgetFor(CraftRenderTier.ULTRA))
        assertTrue(thermalGuard === ProFilmLutToneMappingAndExposureGuardContract.budgetFor(CraftRenderTier.THERMAL_GUARD))

        // 构建的 4×5 保护矩阵严格 20 元素且全部有限
        for (style in FilmStyle.entries) {
            val matrix = ProFilmLutToneMappingAndExposureGuardContract.buildGuardedColorMatrix4x5(
                style = style,
                exposureEv = 0.7f,
                renderTier = CraftRenderTier.THERMAL_GUARD,
            )
            assertEquals(FilmColorScienceContract.COLOR_MATRIX_SIZE, matrix.size)
            assertTrue(matrix.all { it.isFinite() })
        }
    }

    @Test
    fun exposureQuantization_hysteresisDeadbandPreventsBoundaryJitterAndSyncsTnumLabels() {
        val stepEv = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_EV_STEP_SIZE // 1/3 EV

        // 在 0 档与 +1 档的中点边界（0.55 档 ≈ 0.183 EV）微颤时，滞回死区锁定在 0 档不跳变
        val jitterUp = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = 0.55f * stepEv,
            previousStepIndex = 0,
        )
        assertEquals(0, jitterUp.stepIndex)
        assertFalse(jitterUp.didStepChange)
        assertEquals("0.0 EV", jitterUp.displayLabel)
        assertEquals("0.0", jitterUp.compactLabel)
        assertTrue(jitterUp.isMajorStop)

        // 明确越过滞回门槛（0.76 档 > 0.72 档）后干净切换至 +1 档（+0.3 EV）
        val commitUp = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = 0.76f * stepEv,
            previousStepIndex = 0,
        )
        assertEquals(1, commitUp.stepIndex)
        assertTrue(commitUp.didStepChange)
        assertFalse(commitUp.didCrossZeroDetent)
        assertFalse(commitUp.isMajorStop)
        assertEquals("+0.3 EV", commitUp.displayLabel)
        assertEquals("+0.3", commitUp.compactLabel)

        // 切到 +1 档后，手指略微回颤至 0.45 档（相对 +1 档仅偏离 -0.55 < 0.72）不会回弹抖回 0 档
        val jitterBack = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = 0.45f * stepEv,
            previousStepIndex = 1,
        )
        assertEquals(1, jitterBack.stepIndex)
        assertFalse(jitterBack.didStepChange)

        // 明确回拨越过滞回区回到 0 档时，精确触发归零零点检测
        val backToZero = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = 0.20f * stepEv,
            previousStepIndex = 1,
        )
        assertEquals(0, backToZero.stepIndex)
        assertTrue(backToZero.didStepChange)
        assertTrue(backToZero.didCrossZeroDetent)
        assertEquals("0.0 EV", backToZero.displayLabel)

        // 整档（±3 步 = ±1.0 EV）标记为主棘轮刻度
        val minusOneStop = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = -1.0f,
            previousStepIndex = -2,
        )
        assertEquals(-3, minusOneStop.stepIndex)
        assertTrue(minusOneStop.isMajorStop)
        assertEquals("-1.0 EV", minusOneStop.displayLabel)
    }

    @Test
    fun focusDistanceQuantization_isNearDenseFarFastMonotonicAndSnapsToInfinity() {
        val macro0 = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(0.0f)
        val macro1 = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(0.20f)
        val mid = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(0.55f)
        val far = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(0.80f)
        val inf = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(0.98f)

        assertNotNull(macro0.distanceMeters)
        assertNotNull(macro1.distanceMeters)
        assertNotNull(mid.distanceMeters)
        assertNotNull(far.distanceMeters)
        assertNull("超过无穷远吸附阈值应直达光学 ∞", inf.distanceMeters)
        assertTrue(inf.isInfinity)
        assertEquals(ManualFocusOpticsContract.INFINITY_SYMBOL, inf.displayLabel)
        assertEquals(1.0f, inf.quantizedNormalized, 1e-6f)
        assertEquals(0.0f, inf.diopters, 1e-6f)

        // 严格单调：屈光度递减、物距递增
        assertTrue(macro0.diopters > macro1.diopters)
        assertTrue(macro1.diopters > mid.diopters)
        assertTrue(mid.diopters > far.diopters)
        assertTrue(far.diopters > inf.diopters)

        val macroSpanMeters = macro1.distanceMeters!! - macro0.distanceMeters!!
        val farSpanMeters = far.distanceMeters!! - mid.distanceMeters!!
        assertTrue(
            "对焦曲线必须近密远疏（微距步距细腻、远景更快直达 ∞）: macroSpan=$macroSpanMeters farSpan=$farSpanMeters",
            macroSpanMeters < farSpanMeters * 0.25f,
        )

        // 微小抖动（小于死区 0.004f）被滞回死区吸收，避免 tnum 读数跳字
        val stable = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(
            rawNormalized = mid.quantizedNormalized + 0.0015f,
            previousNormalized = mid.quantizedNormalized,
        )
        assertFalse("微小手抖不应触发跳步", stable.didStepChange)
        assertEquals(mid.quantizedNormalized, stable.quantizedNormalized, 1e-6f)
        assertEquals(mid.displayLabel, stable.displayLabel)
    }

    @Test
    fun defensiveGuards_handleNanInfinityAndOutOfRangeInputsSafely() {
        // 1. 色调规格与标量/RGB 求值防御
        val nanEvSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
            style = FilmStyle.FUJI,
            exposureEv = Float.NaN,
        )
        assertEquals(0f, nanEvSpec.exposureEv, 1e-6f)

        val posInfEvSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
            style = FilmStyle.FUJI,
            exposureEv = Float.POSITIVE_INFINITY,
        )
        assertEquals(0f, posInfEvSpec.exposureEv, 1e-6f)

        val clampedEvSpec = ProFilmLutToneMappingAndExposureGuardContract.resolveFilmToneRollOffSpec(
            style = FilmStyle.FUJI,
            exposureEv = 999f,
        )
        assertEquals(ProFilmLutToneMappingAndExposureGuardContract.MAX_EXPOSURE_EV_CLAMP, clampedEvSpec.exposureEv, 1e-6f)

        // 恶意非法 FilmToneRollOffSpec 字段防御
        val corruptSpec = FilmToneRollOffSpec(
            style = FilmStyle.WES,
            exposureEv = Float.NaN,
            highlightShoulderKnee = Float.NaN,
            highlightRollOffSlope = Float.NEGATIVE_INFINITY,
            highlightCeiling = Float.POSITIVE_INFINITY,
            shadowBlackFloor = -5f,
            shadowToeLift = 99f,
            skinToneSaturationGuard = Float.NaN,
            effectiveGrainStrength = Float.NaN,
            effectiveHalationStrength = Float.NaN,
            renderTier = CraftRenderTier.ULTRA,
        )
        val outNan = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOff(Float.NaN, corruptSpec)
        val outNegInf = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOff(Float.NEGATIVE_INFINITY, corruptSpec)
        val outPosInf = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOff(Float.POSITIVE_INFINITY, corruptSpec)
        assertTrue(outNan.isFinite() && outNan > 0f && outNan < 1f)
        assertTrue(outNegInf.isFinite() && outNegInf > 0f && outNegInf < 1f)
        assertTrue(outPosInf.isFinite() && outPosInf > 0f && outPosInf < 1f)
        assertTrue(outPosInf > outNegInf)

        val rgbNan = ProFilmLutToneMappingAndExposureGuardContract.evaluateFilmToneRollOffRgb(
            r = Float.NaN,
            g = Float.NEGATIVE_INFINITY,
            b = Float.POSITIVE_INFINITY,
            spec = nanEvSpec,
        )
        assertTrue(rgbNan.outputLuma.isFinite())
        assertTrue(rgbNan.mappedRgb.r.isFinite() && rgbNan.mappedRgb.g.isFinite() && rgbNan.mappedRgb.b.isFinite())

        // 2. 曝光量化防御 NaN / ±Infinity / 非法 spec
        val badSpec = ProDialMicroStepSpec(
            evStepSize = -0.5f,
            minEvStepIndex = 6,
            maxEvStepIndex = -6,
            evHysteresisDeadbandRatio = Float.NaN,
            focusMacroExponent = Float.NaN,
            focusStepCount = -10,
            focusHysteresisDeadband = Float.POSITIVE_INFINITY,
            focusInfinitySnapThreshold = Float.NaN,
        )
        val evNan = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = Float.NaN,
            previousStepIndex = 2,
            spec = badSpec,
        )
        assertEquals(2, evNan.stepIndex)
        assertFalse(evNan.didStepChange)

        val evPosInf = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = Float.POSITIVE_INFINITY,
            previousStepIndex = 0,
            spec = badSpec,
        )
        assertEquals(6, evPosInf.stepIndex)

        val evNegInf = ProFilmLutToneMappingAndExposureGuardContract.quantizeExposureStep(
            continuousEv = Float.NEGATIVE_INFINITY,
            previousStepIndex = 0,
            spec = badSpec,
        )
        assertEquals(-6, evNegInf.stepIndex)

        // 3. 对焦量化防御 NaN / ±Infinity / 负屈光度
        val focusNan = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(
            rawNormalized = Float.NaN,
            previousNormalized = 0.4f,
            minFocusDiopters = -3f,
            spec = badSpec,
        )
        assertTrue(focusNan.quantizedNormalized.isFinite())
        assertTrue(focusNan.diopters.isFinite() && focusNan.diopters >= 0f)

        val focusNegInf = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(
            rawNormalized = Float.NEGATIVE_INFINITY,
            spec = badSpec,
        )
        assertEquals(0f, focusNegInf.quantizedNormalized, 1e-6f)

        val focusPosInf = ProFilmLutToneMappingAndExposureGuardContract.quantizeFocusDistance(
            rawNormalized = Float.POSITIVE_INFINITY,
            spec = badSpec,
        )
        assertTrue(focusPosInf.isInfinity)
        assertEquals(1f, focusPosInf.quantizedNormalized, 1e-6f)
    }
}

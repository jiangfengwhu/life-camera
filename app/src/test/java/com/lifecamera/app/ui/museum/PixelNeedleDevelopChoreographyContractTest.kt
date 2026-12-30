package com.lifecamera.app.ui.museum

import com.lifecamera.app.shaders.PhotoDissolveRebuildShader
import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 第 93 轮 RGB 像素针显影瀑布仪式感编排与热降级零掉帧预算契约单元测试：
 * 1. 验证 `0f..1f` 全程三段式阶段划分与单调连续性（无负值、无跳变、终点 `1f` 精确落位清晰成片且瀑布归零）；
 * 2. 验证 3D 画框内窗安全裁切内缩像素不变量与极端/非法尺寸防御；
 * 3. 验证微水泥展墙 3600K 轨道射灯同步微呼吸增益 `<= 0.06f` 红线；
 * 4. 验证 `ULTRA` / `BALANCED` / `THERMAL_GUARD` 像素针密度预算单调性（`1.0f` / `0.75f` / `0.5f`）与抖动开关；
 * 5. 验证中途打断收尾契约（横滑/相机/暗房/详情/退后台）零状态泄漏与手账叠层恢复；
 * 6. 验证 `NaN` / `Infinity` / `-Infinity` / 负值 / 超 `1f` 全量防御与源码 AGSL/无胶片带红线。
 */
class PixelNeedleDevelopChoreographyContractTest {

    @Test
    fun developCurveIsMonotonicContinuousAndSettlesCleanlyAcrossFullRange() {
        val contract = PixelNeedleDevelopChoreographyContract
        val steps = 200
        var prevFrame = contract.computeDevelopChoreographyFrame(0f)

        // 起点状态断言
        assertEquals(PixelNeedleDevelopPhase.CASCADE_DESCENT, prevFrame.phase)
        assertEquals(0f, prevFrame.cascadeIntensity, 0.0001f)
        assertEquals(0f, prevFrame.coalesceClarity, 0.0001f)
        assertEquals(0f, prevFrame.wallSpotlightBreathGain, 0.0001f)
        assertFalse("起点 0f 必须零开销跳过着色器", prevFrame.isEffectActive)
        assertFalse("起点 0f 不应为定影完成态", prevFrame.isSettled)

        var maxCascadeSeen = 0f
        var maxBreathSeen = 0f
        var sawCascadePhase = false
        var sawCoalescePhase = false
        var sawSettlePhase = false

        for (i in 1..steps) {
            val p = i / steps.toFloat()
            val frame = contract.computeDevelopChoreographyFrame(p)

            assertTrue("进度 $p 时所有输出必须为有限非负值", frame.progress.isFinite() && frame.progress in 0f..1f)
            assertTrue("进度 $p 时瀑布强度必须在 [0, 1]，实际=${frame.cascadeIntensity}", frame.cascadeIntensity in 0f..1f)
            assertTrue("进度 $p 时清晰度必须在 [0, 1]，实际=${frame.coalesceClarity}", frame.coalesceClarity in 0f..1f)
            assertTrue(
                "进度 $p 时 3600K 墙灯微呼吸增益必须严格 <= 0.06f，实际=${frame.wallSpotlightBreathGain}",
                frame.wallSpotlightBreathGain in 0f..contract.MAX_WALL_SPOTLIGHT_BREATH_GAIN,
            )

            // 清晰度全程单调非减且无硬切跳变（单步 Δp=0.005 变化量严格有界）
            assertTrue(
                "清晰度必须单调非减: p=$p, prev=${prevFrame.coalesceClarity}, curr=${frame.coalesceClarity}",
                frame.coalesceClarity >= prevFrame.coalesceClarity - 0.00001f,
            )
            assertTrue(
                "清晰度曲线不得出现硬切跳变: p=$p, delta=${frame.coalesceClarity - prevFrame.coalesceClarity}",
                frame.coalesceClarity - prevFrame.coalesceClarity <= 0.025f,
            )
            assertTrue(
                "瀑布强度曲线不得出现硬切跳变: p=$p, delta=${abs(frame.cascadeIntensity - prevFrame.cascadeIntensity)}",
                abs(frame.cascadeIntensity - prevFrame.cascadeIntensity) <= 0.08f,
            )
            assertTrue(
                "射灯微呼吸增益不得出现突变: p=$p, delta=${abs(frame.wallSpotlightBreathGain - prevFrame.wallSpotlightBreathGain)}",
                abs(frame.wallSpotlightBreathGain - prevFrame.wallSpotlightBreathGain) <= 0.005f,
            )

            when (frame.phase) {
                PixelNeedleDevelopPhase.CASCADE_DESCENT -> sawCascadePhase = true
                PixelNeedleDevelopPhase.COALESCE_LOCK -> sawCoalescePhase = true
                PixelNeedleDevelopPhase.SETTLE_FINISH -> sawSettlePhase = true
            }
            if (frame.cascadeIntensity > maxCascadeSeen) maxCascadeSeen = frame.cascadeIntensity
            if (frame.wallSpotlightBreathGain > maxBreathSeen) maxBreathSeen = frame.wallSpotlightBreathGain
            prevFrame = frame
        }

        // 三段阶段全覆盖且中段存在明显瀑布与克制射灯微呼吸
        assertTrue("应覆盖 CASCADE_DESCENT 阶段", sawCascadePhase)
        assertTrue("应覆盖 COALESCE_LOCK 阶段", sawCoalescePhase)
        assertTrue("应覆盖 SETTLE_FINISH 阶段", sawSettlePhase)
        assertTrue("中段像素针瀑布应充分活跃 (> 0.95)，实际=$maxCascadeSeen", maxCascadeSeen > 0.95f)
        assertTrue(
            "中段 3600K 射灯微呼吸应在 (0.03, 0.06] 克制区间，实际=$maxBreathSeen",
            maxBreathSeen > 0.03f && maxBreathSeen <= contract.MAX_WALL_SPOTLIGHT_BREATH_GAIN,
        )

        // 终点 1f 精确落位清晰成片且瀑布与射灯呼吸归零
        assertEquals(PixelNeedleDevelopPhase.SETTLE_FINISH, prevFrame.phase)
        assertEquals(1f, prevFrame.coalesceClarity, 0.0001f)
        assertEquals(0f, prevFrame.cascadeIntensity, 0.0001f)
        assertEquals(0f, prevFrame.wallSpotlightBreathGain, 0.0001f)
        assertFalse("终点 1f 必须关闭着色器直出清晰原图", prevFrame.isEffectActive)
        assertTrue("终点 1f 必须标记为已定影", prevFrame.isSettled)
    }

    @Test
    fun innerApertureSafeInsetPreservesBoundsAcrossDensitiesAndExtremeSizes() {
        val contract = PixelNeedleDevelopChoreographyContract

        val normalInset = contract.computeInnerApertureSafeInsetPx(
            density = 3f,
            apertureWidthPx = 900f,
            apertureHeightPx = 1200f,
        )
        assertTrue(
            "常规 3x 屏内窗安全裁切内缩应在 [1.0, 3.0]px，实际=$normalInset",
            normalInset in contract.MIN_INNER_APERTURE_SAFE_INSET_PX..contract.MAX_INNER_APERTURE_SAFE_INSET_PX,
        )

        val highDpiInset = contract.computeInnerApertureSafeInsetPx(
            density = 8f,
            apertureWidthPx = 1440f,
            apertureHeightPx = 1920f,
        )
        assertEquals("高 DPI 上限应钳位在 3.0px", contract.MAX_INNER_APERTURE_SAFE_INSET_PX, highDpiInset, 0.0001f)

        val tinyInset = contract.computeInnerApertureSafeInsetPx(
            density = 3f,
            apertureWidthPx = 20f,
            apertureHeightPx = 20f,
        )
        assertTrue("极小尺寸下内缩不得超过最小边的 4% (0.8px)，实际=$tinyInset", tinyInset in 0f..0.8001f)

        val invalidInset = contract.computeInnerApertureSafeInsetPx(
            density = Float.NaN,
            apertureWidthPx = -10f,
            apertureHeightPx = Float.POSITIVE_INFINITY,
        )
        assertEquals(
            "非法尺寸/密度应安全回退至最小安全内缩",
            contract.MIN_INNER_APERTURE_SAFE_INSET_PX,
            invalidInset,
            0.0001f,
        )

        // 与 ArtworkFrameProportions 3D 画框内窗孔径契约协同校验
        val aperture = ArtworkFrameProportions.computeInnerApertureBounds(frameWidthDp = 320f, frameHeightDp = 400f)
        assertTrue("内窗宽度必须严格小于画框外宽", aperture.widthDp > 0f && aperture.widthDp < 320f)
        assertTrue("内窗高度必须严格小于画框外高", aperture.heightDp > 0f && aperture.heightDp < 400f)
        assertTrue("内窗孔径安全内缩在像素尺度上严格小于内窗半宽", normalInset * 2f < aperture.widthDp * 3f)
    }

    @Test
    fun renderBudgetScalesMonotonicallyAcrossThermalTiersAndReusesImmutableInstances() {
        val contract = PixelNeedleDevelopChoreographyContract
        val ultra = contract.resolvePixelNeedleRenderBudget(CraftRenderTier.ULTRA)
        val balanced = contract.resolvePixelNeedleRenderBudget(CraftRenderTier.BALANCED)
        val thermal = contract.resolvePixelNeedleRenderBudget(CraftRenderTier.THERMAL_GUARD)

        // 零分配预建常量复用
        assertSame(ultra, contract.resolvePixelNeedleRenderBudget(CraftRenderTier.ULTRA))
        assertSame(balanced, contract.resolvePixelNeedleRenderBudget(CraftRenderTier.BALANCED))
        assertSame(thermal, contract.resolvePixelNeedleRenderBudget(CraftRenderTier.THERMAL_GUARD))

        // 密度倍率精确对标 1.0f / 0.75f / 0.5f 且严格单调递减
        assertEquals(1.0f, ultra.densityScale, 0.0001f)
        assertEquals(0.75f, balanced.densityScale, 0.0001f)
        assertEquals(0.5f, thermal.densityScale, 0.0001f)
        assertTrue(ultra.densityScale > balanced.densityScale && balanced.densityScale > thermal.densityScale)

        // 三层视差列数严格按倍率同步单调收缩
        assertTrue(ultra.farColumns > balanced.farColumns && balanced.farColumns > thermal.farColumns)
        assertTrue(ultra.midColumns > balanced.midColumns && balanced.midColumns > thermal.midColumns)
        assertTrue(ultra.nearColumns > balanced.nearColumns && balanced.nearColumns > thermal.nearColumns)
        assertEquals(180f, ultra.farColumns, 0.001f)
        assertEquals(90f, thermal.farColumns, 0.001f)

        // 色彩抖动保护开关与 3600K 射灯呼吸开关按热态合理降载
        assertTrue(ultra.enableColorDitherGuard)
        assertTrue(balanced.enableColorDitherGuard)
        assertFalse("THERMAL_GUARD 应关闭抖动保护以降低片元开销", thermal.enableColorDitherGuard)
        assertTrue(ultra.enableWallSpotlightBreath)
        assertTrue(balanced.enableWallSpotlightBreath)
        assertFalse("THERMAL_GUARD 应关闭展墙射灯额外叠加层", thermal.enableWallSpotlightBreath)

        // 全档位坚守 120fps 目标帧率
        assertEquals(120, ultra.targetFps)
        assertEquals(120, balanced.targetFps)
        assertEquals(120, thermal.targetFps)
    }

    @Test
    fun interruptionResolutionSettlesCleanlyAndRestoresJournalOverlay() {
        val contract = PixelNeedleDevelopChoreographyContract

        for (trigger in DevelopInterruptionTrigger.entries) {
            val activeInterrupt = contract.resolveDevelopInterruption(
                isDeveloping = true,
                progress = 0.42f,
                trigger = trigger,
            )
            assertEquals("显影中途触发 $trigger 必须立即安全收尾", DevelopInterruptionAction.FAST_SETTLE_AND_CLEAR, activeInterrupt.action)
            assertEquals(1f, activeInterrupt.settledProgress, 0.0001f)
            assertTrue("必须清除 developingRecordId 防止状态泄漏", activeInterrupt.shouldClearDevelopingId)
            assertTrue("必须恢复手账叠层可见", activeInterrupt.shouldRestoreJournalOverlay)

            val idleInterrupt = contract.resolveDevelopInterruption(
                isDeveloping = false,
                progress = 0.42f,
                trigger = trigger,
            )
            assertEquals("非显影态触发 $trigger 无需干预", DevelopInterruptionAction.CONTINUE, idleInterrupt.action)
            assertFalse(idleInterrupt.shouldClearDevelopingId)
            assertTrue(idleInterrupt.shouldRestoreJournalOverlay)
        }

        // 已完成态（>= 0.995f）触发打断无需重复收尾
        val alreadySettled = contract.resolveDevelopInterruption(
            isDeveloping = true,
            progress = 0.998f,
            trigger = DevelopInterruptionTrigger.HORIZONTAL_DECK_SWIPE,
        )
        assertEquals(DevelopInterruptionAction.CONTINUE, alreadySettled.action)
        assertFalse(alreadySettled.shouldClearDevelopingId)
    }

    @Test
    fun nonFiniteAndOutOfRangeProgressInputsAreSafelyDefended() {
        val contract = PixelNeedleDevelopChoreographyContract
        val abnormalInputs = listOf(
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
            -100f,
            -0.01f,
            1.01f,
            999f,
        )

        for (raw in abnormalInputs) {
            val frame = contract.computeDevelopChoreographyFrame(raw)
            assertTrue("输入 $raw 的清洗进度必须有限且在 [0, 1]", frame.progress.isFinite() && frame.progress in 0f..1f)
            assertTrue("输入 $raw 的瀑布强度必须有限且在 [0, 1]", frame.cascadeIntensity.isFinite() && frame.cascadeIntensity in 0f..1f)
            assertTrue("输入 $raw 的清晰度必须有限且在 [0, 1]", frame.coalesceClarity.isFinite() && frame.coalesceClarity in 0f..1f)
            assertTrue(
                "输入 $raw 的墙灯呼吸增益必须有限且 <= 0.06f",
                frame.wallSpotlightBreathGain.isFinite() &&
                    frame.wallSpotlightBreathGain in 0f..contract.MAX_WALL_SPOTLIGHT_BREATH_GAIN,
            )
            assertTrue("输入 $raw 的安全内缩必须有限非负", frame.innerApertureSafeInsetPx.isFinite() && frame.innerApertureSafeInsetPx >= 0f)
            assertFalse("异常边界输入 $raw 不应挂载显影着色器", frame.isEffectActive)
        }

        // NaN 必须安全落位至 1f 清晰成片，杜绝卡死伪影
        val nanFrame = contract.computeDevelopChoreographyFrame(Float.NaN)
        assertEquals(1f, nanFrame.progress, 0.0001f)
        assertEquals(1f, nanFrame.coalesceClarity, 0.0001f)
        assertEquals(0f, nanFrame.cascadeIntensity, 0.0001f)
        assertTrue(nanFrame.isSettled)

        // PhotoDissolveRebuildShader.clampProgress 与契约一致防御 NaN
        assertEquals(1f, PhotoDissolveRebuildShader.clampProgress(Float.NaN), 0.0001f)
        assertEquals(0f, PhotoDissolveRebuildShader.clampProgress(Float.NEGATIVE_INFINITY), 0.0001f)
        assertEquals(1f, PhotoDissolveRebuildShader.clampProgress(Float.POSITIVE_INFINITY), 0.0001f)
    }

    @Test
    fun sourceAuditVerifiesAgslRedlinesZeroFilmstripAndDrawPhaseIntegration() {
        val agslSrc = PhotoDissolveRebuildShader.SOURCE
        val lowerAgsl = agslSrc.lowercase()

        // 1. AGSL 热降级预算 uniform 与严格零偏导红线
        assertTrue("PhotoDissolveRebuildShader 必须声明 uDensityScale uniform", agslSrc.contains("uniform float uDensityScale;"))
        assertTrue("PhotoDissolveRebuildShader 必须声明 uDitherEnabled uniform", agslSrc.contains("uniform float uDitherEnabled;"))
        assertFalse("AGSL 严禁使用 dFdx", agslSrc.contains("dFdx"))
        assertFalse("AGSL 严禁使用 dFdy", agslSrc.contains("dFdy"))
        assertFalse("AGSL 严禁使用 fwidth", agslSrc.contains("fwidth"))

        // 2. 严禁胶片带、齿孔、散景与丁达尔光束残留
        val forbiddenShaderTokens = listOf("sprocket", "filmstrip", "godray", "volumetric", "bokeh")
        for (token in forbiddenShaderTokens) {
            assertFalse("显影着色器严禁包含 $token", lowerAgsl.contains(token))
        }

        // 3. 验证绘制期延迟读取与热降级预算已在画框、画廊与展墙无感接入
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val wallSrc = File("src/main/java/com/lifecamera/app/shaders/MuseumMicroCementWallShader.kt").readText()
        val activitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/museum/PixelNeedleDevelopChoreographyContract.kt").readText()

        assertTrue("MuseumArtworkFrame 必须提供绘制期 developProgressProvider", frameSrc.contains("developProgressProvider: () -> Float"))
        assertTrue(
            "MuseumArtworkFrame 必须接入 computeDevelopChoreographyFrame",
            frameSrc.contains("PixelNeedleDevelopChoreographyContract.computeDevelopChoreographyFrame("),
        )
        assertTrue(
            "MuseumArtworkFrame 必须接入 resolvePixelNeedleRenderBudget",
            frameSrc.contains("PixelNeedleDevelopChoreographyContract.resolvePixelNeedleRenderBudget("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 spotlightBreathGainProvider",
            gallerySrc.contains("spotlightBreathGainProvider = developSpotlightBreathProvider"),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 resolveDevelopInterruption 横滑打断收尾",
            gallerySrc.contains("PixelNeedleDevelopChoreographyContract.resolveDevelopInterruption("),
        )
        assertTrue(
            "MuseumMicroCementWallShader 必须支持绘制期 spotlightBreathGainProvider",
            wallSrc.contains("spotlightBreathGainProvider: (() -> Float)? = null"),
        )
        assertTrue(
            "MainActivity 必须提供绘制期 developProgressProvider 避免顶层高频重组",
            activitySrc.contains("developProgressProvider = { inFrameDevelopAnim.value }"),
        )

        // 4. 严禁 fadeIn/fadeOut/Crossfade 出现于新增契约源码
        assertFalse(contractSrc.contains("fadeIn("))
        assertFalse(contractSrc.contains("fadeOut("))
        assertFalse(contractSrc.contains("Crossfade("))
    }
}

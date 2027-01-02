package com.lifecamera.app.ui.journal

import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.audio.MechanicalSound
import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Round 122 专属单测：手账画布随笔速调制的微弱纸面摩擦声学反馈与贴纸/火漆印落纸轻触觉（严格克制防噪）。
 *
 * 覆盖核心契约：
 * 1. 低速微颤静默（`< 24 dp/s`、非有限值、负值与零位移恒定不触发）；
 * 2. 笔速归一化曲线（单调递增、严格钳位 `0f..1f`、画具摩擦权重与声学音量/速率调制）；
 * 3. 时间（`>= 140ms`）+ 位移（`>= 36dp`）双门限防抖，以及连续书写笔画绝不触发震动红线；
 * 4. 落笔起笔、贴纸/和纸胶带/火漆印落纸定格、双指 Rewind 刻度越界三大离散节点克制单次触发；
 * 5. 静态源码守卫：零 `by animate*AsState` 回归、零新增 Compose 绘制画布、零禁用渐隐转场与契约接入校验。
 */
class Round122PaperFrictionFeedbackTest {

    private fun resolveRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt").isFile) {
                return dir
            }
            dir = dir.parentFile
        }
        return File(".").absoluteFile
    }

    @Test
    fun lowVelocityMicroTremorAndInvalidInputsRemainStrictlySilent() {
        assertEquals(0f, PaperJournalFrictionSpec.computeVelocityDpPerSec(0f, 16L), 1e-6f)
        assertEquals(0f, PaperJournalFrictionSpec.computeVelocityDpPerSec(-12f, 16L), 1e-6f)
        assertEquals(0f, PaperJournalFrictionSpec.computeVelocityDpPerSec(Float.NaN, 16L), 1e-6f)
        assertEquals(0f, PaperJournalFrictionSpec.computeVelocityDpPerSec(Float.POSITIVE_INFINITY, 16L), 1e-6f)
        assertEquals(0f, PaperJournalFrictionSpec.computeVelocityDpPerSec(10f, 0L), 1e-6f)
        assertEquals(0f, PaperJournalFrictionSpec.computeVelocityDpPerSec(10f, -5L), 1e-6f)

        // 低于 24 dp/s 微颤静默阈值
        val belowThresholdVelocities = listOf(0f, 4f, 12f, 23.9f, -50f, Float.NaN, Float.NEGATIVE_INFINITY)
        for (v in belowThresholdVelocities) {
            assertEquals(
                "速度 $v dp/s 应严格静默",
                0f,
                PaperJournalFrictionSpec.computeNormalizedFrictionIntensity(v, PaperBrushTool.PENCIL),
                1e-6f,
            )
        }

        // 即使连续很多帧低速微颤，也绝不触发任何声学或触觉反馈
        var state = PaperStrokeFrictionState.INITIAL
        var nowMs = 1_000L
        repeat(40) {
            // 1.5 dp / 100ms = 15 dp/s (< 24 dp/s)
            val decision = PaperJournalFrictionSpec.evaluateStrokeMove(
                state = state,
                distanceDp = 1.5f,
                deltaTimeMs = 100L,
                nowMs = nowMs,
                tool = PaperBrushTool.PENCIL,
            )
            assertFalse("低速微颤严禁触发音频", decision.shouldEmitAudio)
            assertFalse("低速微颤严禁触发震动", decision.shouldEmitHaptic)
            assertNull("低速微颤事件应为空", decision.event)
            state = decision.nextState
            nowMs += 100L
        }
    }

    @Test
    fun velocityNormalizationCurveAndAcousticModulationAreMonotonicAndBounded() {
        val slow = PaperJournalFrictionSpec.computeNormalizedFrictionIntensity(48f, PaperBrushTool.PENCIL)
        val medium = PaperJournalFrictionSpec.computeNormalizedFrictionIntensity(260f, PaperBrushTool.PENCIL)
        val fast = PaperJournalFrictionSpec.computeNormalizedFrictionIntensity(760f, PaperBrushTool.PENCIL)
        val superFast = PaperJournalFrictionSpec.computeNormalizedFrictionIntensity(5_000f, PaperBrushTool.PENCIL)

        assertTrue("慢滑应有微弱非零强度: $slow", slow in 0.01f..0.30f)
        assertTrue("中速应高于慢速: $medium > $slow", medium > slow)
        assertTrue("快速应高于中速: $fast > $medium", fast > medium)
        assertTrue("超高速应安全封顶 <= 1f: $superFast", superFast in fast..1f)

        // 铅笔纸面颗粒感高于水彩湿画
        val pencilIntensity = PaperJournalFrictionSpec.computeNormalizedFrictionIntensity(400f, PaperBrushTool.PENCIL)
        val watercolorIntensity = PaperJournalFrictionSpec.computeNormalizedFrictionIntensity(400f, PaperBrushTool.WATERCOLOR)
        assertTrue("铅笔摩擦强度应高于水彩笔刷", pencilIntensity > watercolorIntensity)

        // 声学参数随速度柔和递增，音量严格受克制上限约束
        val slowAcoustic = PaperJournalFrictionSpec.computeFrictionAcousticParams(slow, PaperBrushTool.PENCIL)
        val fastAcoustic = PaperJournalFrictionSpec.computeFrictionAcousticParams(fast, PaperBrushTool.PENCIL)
        assertTrue("快划音量略高于慢滑", fastAcoustic.volume > slowAcoustic.volume)
        assertTrue("快划音高/速率略高于慢滑以增强颗粒感", fastAcoustic.playbackRate > slowAcoustic.playbackRate)
        assertTrue(
            "纸面摩擦音量须严格受限于极轻上限 ${PaperJournalFrictionSpec.MAX_FRICTION_AUDIO_VOLUME}",
            fastAcoustic.volume <= PaperJournalFrictionSpec.MAX_FRICTION_AUDIO_VOLUME,
        )

        // 热降级档位礼貌衰减音量
        val thermalAcoustic = PaperJournalFrictionSpec.computeFrictionAcousticParams(
            normalizedIntensity = fast,
            tool = PaperBrushTool.PENCIL,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue("热降级档位应降低纸面摩擦音量", thermalAcoustic.volume < fastAcoustic.volume)
    }

    @Test
    fun dualGateCooldownAndDistanceDebounceSuppressesNoiseAndNeverVibratesDuringStroke() {
        assertTrue("冷却防抖常量须 >= 140ms", PaperJournalFrictionSpec.COOLDOWN_MS >= 140L)
        assertTrue("累计位移门限须 >= 36dp", PaperJournalFrictionSpec.MIN_ACCUMULATED_DISTANCE_DP >= 36f)

        var state = PaperStrokeFrictionState.INITIAL

        // 第 1 步：位移仅 20dp（< 36dp），即使首次无冷却也不能触发
        val d1 = PaperJournalFrictionSpec.evaluateStrokeMove(
            state = state,
            distanceDp = 20f,
            deltaTimeMs = 40L, // 500 dp/s
            nowMs = 1_000L,
            tool = PaperBrushTool.FOUNTAIN_PEN,
        )
        assertFalse("累计位移不足 36dp 不得触发", d1.shouldEmitAudio)
        assertFalse("连续书写绝不得触发震动", d1.shouldEmitHaptic)
        state = d1.nextState

        // 第 2 步：再滑 18dp（累计 38dp >= 36dp），首次冷却已满足 -> 触发一次极轻纯声学微粒
        val d2 = PaperJournalFrictionSpec.evaluateStrokeMove(
            state = state,
            distanceDp = 18f,
            deltaTimeMs = 40L, // 450 dp/s
            nowMs = 1_040L,
            tool = PaperBrushTool.FOUNTAIN_PEN,
        )
        assertTrue("满足双门限后应触发极轻声学反馈", d2.shouldEmitAudio)
        assertFalse("连续书写笔画中严禁触发震动", d2.shouldEmitHaptic)
        assertEquals(PaperFrictionFeedbackEvent.STROKE_FRICTION_GRAIN, d2.event)
        assertEquals(MechanicalSound.PAPER_FLIP, d2.mechanicalSound)
        assertNull("连续书写不得携带 HapticCue", d2.hapticCue)
        state = d2.nextState

        // 第 3 步：仅过去 80ms（< 140ms），即使一次猛划 60dp（>= 36dp）也必须被时间冷却拦截
        val d3 = PaperJournalFrictionSpec.evaluateStrokeMove(
            state = state,
            distanceDp = 60f,
            deltaTimeMs = 80L, // 750 dp/s
            nowMs = 1_120L,
            tool = PaperBrushTool.FOUNTAIN_PEN,
        )
        assertFalse("未满 140ms 冷却窗不得触发", d3.shouldEmitAudio)
        assertFalse("连续书写绝不得触发震动", d3.shouldEmitHaptic)
        state = d3.nextState

        // 第 4 步：再过 70ms（距上次触发已 150ms >= 140ms，累计位移 >= 36dp）-> 允许下一次极轻声学触发
        val d4 = PaperJournalFrictionSpec.evaluateStrokeMove(
            state = state,
            distanceDp = 14f,
            deltaTimeMs = 70L, // 200 dp/s
            nowMs = 1_190L,
            tool = PaperBrushTool.FOUNTAIN_PEN,
        )
        assertTrue("满足冷却与位移双门限后允许再次触发纯声学微粒", d4.shouldEmitAudio)
        assertFalse("连续书写笔画中严禁触发震动", d4.shouldEmitHaptic)
    }

    @Test
    fun discreteNodesPenDownStickerSettleAndRewindBoundaryTriggerRestrainedOnce() {
        // 1. 落笔起笔：可选极轻声学，不震动，并重置累计位移
        val dirtyState = PaperStrokeFrictionState(accumulatedDistanceDp = 30f)
        val penDown = PaperJournalFrictionSpec.evaluateStrokePenDown(
            state = dirtyState,
            nowMs = 500L,
            tool = PaperBrushTool.PENCIL,
        )
        assertTrue("落笔起笔应触发极轻声学触纸", penDown.shouldEmitAudio)
        assertFalse("落笔起笔默认不触发震动", penDown.shouldEmitHaptic)
        assertEquals(PaperFrictionFeedbackEvent.STROKE_PEN_DOWN, penDown.event)
        assertEquals(0f, penDown.nextState.accumulatedDistanceDp, 1e-6f)

        // 2. 贴纸/和纸胶带/火漆印落纸定格：单次克制声触确认 + 防抖冷却
        val waxSettle = PaperJournalFrictionSpec.evaluateStickerSettle(
            state = penDown.nextState,
            stickerKind = JournalStickerKind.WAX_SEAL,
            nowMs = 800L,
        )
        assertTrue("火漆印落纸应触发声学反馈", waxSettle.shouldEmitAudio)
        assertTrue("火漆印落纸应触发单次确认触觉", waxSettle.shouldEmitHaptic)
        assertEquals(PaperFrictionFeedbackEvent.STICKER_PAPER_SETTLE, waxSettle.event)
        assertEquals(MechanicalSound.BRASS_STAMP_THUD, waxSettle.mechanicalSound)
        assertEquals(HapticCue.CLICK, waxSettle.hapticCue)

        // 50ms 内连发贴纸定格被防抖拦截
        val throttledSticker = PaperJournalFrictionSpec.evaluateStickerSettle(
            state = waxSettle.nextState,
            stickerKind = JournalStickerKind.WASHI_TAPE_WARM,
            nowMs = 850L,
        )
        assertFalse("冷却窗内重复落纸应被防抖拦截", throttledSticker.shouldEmitAnything)

        // 超过冷却后和纸胶带落纸复用 PaperTactileCue.STICKER_PLACE
        val tapeSettle = PaperJournalFrictionSpec.evaluateStickerSettle(
            state = waxSettle.nextState,
            stickerKind = JournalStickerKind.WASHI_TAPE_WARM,
            nowMs = 1_000L,
        )
        assertTrue("和纸胶带落纸应触发声学与触觉", tapeSettle.shouldEmitAudio && tapeSettle.shouldEmitHaptic)
        assertEquals(PaperTactileCue.STICKER_PLACE, tapeSettle.paperTactileCue)

        // 3. 双指 Rewind 撤销回退刻度越界：边沿单次触发，持续顶在边界绝不连震
        val boundaryEnter = PaperJournalFrictionSpec.evaluateRewindBoundary(
            state = tapeSettle.nextState,
            hitBoundary = true,
            nowMs = 1_200L,
        )
        assertTrue("首次越界应触发单次阻尼确认", boundaryEnter.shouldEmitAudio && boundaryEnter.shouldEmitHaptic)
        assertEquals(PaperFrictionFeedbackEvent.REWIND_BOUNDARY_DETENT, boundaryEnter.event)
        assertNotNull(boundaryEnter.hapticCue)

        val boundaryHeld = PaperJournalFrictionSpec.evaluateRewindBoundary(
            state = boundaryEnter.nextState,
            hitBoundary = true,
            nowMs = 1_500L,
        )
        assertFalse("持续停留在边界严禁重复连震", boundaryHeld.shouldEmitAnything)

        // 离开边界并复位后，再次越界可重新单次触发
        val leftBoundary = PaperJournalFrictionSpec.evaluateRewindBoundary(
            state = boundaryHeld.nextState,
            hitBoundary = false,
            nowMs = 1_600L,
        )
        val boundaryReEnter = PaperJournalFrictionSpec.evaluateRewindBoundary(
            state = leftBoundary.nextState,
            hitBoundary = true,
            nowMs = 1_850L,
        )
        assertTrue("离开边界后再次越界应允许单次确认", boundaryReEnter.shouldEmitAudio && boundaryReEnter.shouldEmitHaptic)
    }

    @Test
    fun staticSourceGuardsZeroAnimateDelegatesZeroNewCanvasAndWiredContract() {
        val repoRoot = resolveRepoRoot()
        val overlayFile = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
        )
        val contractFile = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalFrictionContract.kt",
        )
        assertTrue("PaperJournalCanvasOverlay.kt 须存在", overlayFile.isFile)
        assertTrue("PaperJournalFrictionContract.kt 须存在", contractFile.isFile)

        val overlaySrc = overlayFile.readText()
        val contractSrc = contractFile.readText()

        // 1. 零 by animate*AsState 回归
        val compositionAnimateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\b""")
        assertFalse(
            "PaperJournalCanvasOverlay.kt 不得引入组合期 by animate*AsState",
            compositionAnimateRegex.containsMatchIn(overlaySrc),
        )
        assertFalse(
            "PaperJournalFrictionContract.kt 不得引入组合期 by animate*AsState",
            compositionAnimateRegex.containsMatchIn(contractSrc),
        )

        // 2. 零新增 Compose Canvas(（基线 <= 2 处）
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Can""" + """vas\s*\(""")
        val canvasCount = composeCanvasRegex.findAll(overlaySrc).count()
        assertTrue(
            "PaperJournalCanvasOverlay.kt 不得新增 Compose 绘制画布（基线 2 处，实测 $canvasCount 处）",
            canvasCount <= 2,
        )

        // 3. 零禁用渐隐转场
        val bannedTransitions = listOf("fade" + "In(", "fade" + "Out(", "Cross" + "fade(")
        for (banned in bannedTransitions) {
            assertFalse("PaperJournalCanvasOverlay.kt 严禁包含 $banned", overlaySrc.contains(banned))
            assertFalse("PaperJournalFrictionContract.kt 严禁包含 $banned", contractSrc.contains(banned))
        }

        // 4. 验证画布已接入 PaperJournalFrictionSpec 全部核心节点
        assertTrue("画布须接入 evaluateStrokePenDown", overlaySrc.contains("PaperJournalFrictionSpec.evaluateStrokePenDown("))
        assertTrue("画布须接入 evaluateStrokeMove", overlaySrc.contains("PaperJournalFrictionSpec.evaluateStrokeMove("))
        assertTrue("画布须接入 evaluateStickerSettle", overlaySrc.contains("PaperJournalFrictionSpec.evaluateStickerSettle("))
        assertTrue("画布须接入 evaluateRewindBoundary", overlaySrc.contains("PaperJournalFrictionSpec.evaluateRewindBoundary("))
    }
}

package com.lifecamera.app.ui.journal

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.hypot

/**
 * 第 92 轮：iOS Paper 手账画布高刷触控低延迟预测与长篇手账渲染预算契约单元测试：
 * - 高速/中速/低速/静止预测位移上限（`<= 0.015f`）与低速自动归零规则；
 * - `THERMAL_GUARD` 热降级档位强制关闭预测；
 * - 越界坐标自动钳位 `0f..1f` 与 `NaN` / `Infinity` / 零时间差 / 负时间差 / 停顿超时全量防御；
 * - 不同笔数（`0` / `30` / `120` / `250` 笔）与三档热降级（`ULTRA` / `BALANCED` / `THERMAL_GUARD`）渲染预算单调性验证；
 * - 源码红线守卫（零 `fadeIn`/`fadeOut`/`Crossfade`、零「人生相机」、画布零分配接入且预测点不污染持久化笔迹）。
 */
class PaperCanvasTouchLatencyAndRenderBudgetContractTest {

    @Test
    fun highSpeedTouchPredictionExtrapolatesForwardAndStrictlyClampsDisplacement() {
        val prev = JournalStrokePoint(x = 0.20f, y = 0.30f, widthRatio = 0.72f, timestampMs = 1000L)
        val curr = JournalStrokePoint(x = 0.28f, y = 0.36f, widthRatio = 0.65f, timestampMs = 1008L) // 高速斜向连笔

        val tip = computePredictedStrokeTip(
            previousPoint = prev,
            latestPoint = curr,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertNotNull("高速连笔在 ULTRA 档位必须生成预测笔尖", tip)
        tip!!

        // 必须沿书写前进方向外推
        assertTrue("预测笔尖 X 应继续向右前进 (${tip.x} > ${curr.x})", tip.x > curr.x)
        assertTrue("预测笔尖 Y 应继续向下前进 (${tip.y} > ${curr.y})", tip.y > curr.y)

        // 严格钳位归一化前瞻位移 <= 0.015f
        val displacement = hypot(tip.x - curr.x, tip.y - curr.y)
        assertTrue(
            "预测位移 ($displacement) 必须 > 0 且 <= 0.015f",
            displacement > 0f && displacement <= PaperTouchPredictionSpec.MAX_PREDICTION_DISPLACEMENT_NORMALIZED + 1e-6f,
        )
        assertTrue("预测笔尖 X 必须落在 0f..1f", tip.x in 0f..1f)
        assertTrue("预测笔尖 Y 必须落在 0f..1f", tip.y in 0f..1f)
        assertTrue("预测笔尖时间戳必须领先最新采样点", tip.timestampMs > curr.timestampMs)

        // 极端超高速度甩笔仍严格受 0.015f 上限钳位
        val ultraFastPrev = JournalStrokePoint(x = 0.10f, y = 0.50f, widthRatio = 0.5f, timestampMs = 2000L)
        val ultraFastCurr = JournalStrokePoint(x = 0.60f, y = 0.50f, widthRatio = 0.5f, timestampMs = 2002L)
        val ultraFastTip = PaperTouchPredictionSpec.computePredictedStrokeTip(
            previousPoint = ultraFastPrev,
            latestPoint = ultraFastCurr,
            renderTier = CraftRenderTier.ULTRA,
            predictionHorizonMs = 16f,
            maxDisplacementNormalized = 0.5f, // 试图传入超界上限，应被强制钳制在 0.015f
        )
        assertNotNull(ultraFastTip)
        val ultraDisp = hypot(ultraFastTip!!.x - ultraFastCurr.x, ultraFastTip.y - ultraFastCurr.y)
        assertTrue(
            "超高速甩笔前瞻位移 ($ultraDisp) 必须严格 <= 0.015f",
            ultraDisp <= PaperTouchPredictionSpec.MAX_PREDICTION_DISPLACEMENT_NORMALIZED + 1e-6f,
        )

        // 列表便捷重载绝不修改原列表内容
        val activeList = mutableListOf(prev, curr)
        val listTip = PaperTouchPredictionSpec.computePredictedStrokeTip(
            activePoints = activeList,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertNotNull(listTip)
        assertEquals("计算预测笔尖绝不可修改原始采样点列表", 2, activeList.size)
        assertEquals(curr, activeList.last())
    }

    @Test
    fun lowSpeedStationaryPauseAndThermalGuardReturnNullWithoutJitter() {
        // 1. 静止重合点 -> 归零
        val p0 = JournalStrokePoint(x = 0.50f, y = 0.50f, widthRatio = 1.0f, timestampMs = 100L)
        val pSame = JournalStrokePoint(x = 0.50f, y = 0.50f, widthRatio = 1.0f, timestampMs = 108L)
        assertNull("静止重合点必须归零返回 null", computePredictedStrokeTip(p0, pSame, CraftRenderTier.ULTRA))

        // 2. 低速微调（速度 <= 0.12/s）-> 自动归零不抖动
        val slowPrev = JournalStrokePoint(x = 0.5000f, y = 0.5000f, widthRatio = 1.0f, timestampMs = 1000L)
        val slowCurr = JournalStrokePoint(x = 0.5015f, y = 0.5000f, widthRatio = 1.0f, timestampMs = 1020L) // 0.075/s
        assertNull("低速微调必须自动归零防抖动", computePredictedStrokeTip(slowPrev, slowCurr, CraftRenderTier.ULTRA))

        // 3. 手指停顿超时（dt > 80ms）-> 自动归零
        val pausePrev = JournalStrokePoint(x = 0.20f, y = 0.20f, widthRatio = 1.0f, timestampMs = 1000L)
        val pauseCurr = JournalStrokePoint(x = 0.25f, y = 0.20f, widthRatio = 1.0f, timestampMs = 1120L)
        assertNull("采样间隔超过停顿阈值必须归零", computePredictedStrokeTip(pausePrev, pauseCurr, CraftRenderTier.ULTRA))

        // 4. THERMAL_GUARD 档位强制关闭预测（即使高速连笔）
        val fastPrev = JournalStrokePoint(x = 0.20f, y = 0.30f, widthRatio = 0.7f, timestampMs = 1000L)
        val fastCurr = JournalStrokePoint(x = 0.30f, y = 0.35f, widthRatio = 0.6f, timestampMs = 1008L)
        assertNull(
            "THERMAL_GUARD 热降级档位必须关闭触控预测",
            computePredictedStrokeTip(fastPrev, fastCurr, CraftRenderTier.THERMAL_GUARD),
        )

        // 5. BALANCED 档位仍启用平滑预测且位移不大于 ULTRA 档
        val ultraTip = computePredictedStrokeTip(fastPrev, fastCurr, CraftRenderTier.ULTRA)
        val balancedTip = computePredictedStrokeTip(fastPrev, fastCurr, CraftRenderTier.BALANCED)
        assertNotNull(ultraTip)
        assertNotNull(balancedTip)
        val ultraDisp = hypot(ultraTip!!.x - fastCurr.x, ultraTip.y - fastCurr.y)
        val balancedDisp = hypot(balancedTip!!.x - fastCurr.x, balancedTip.y - fastCurr.y)
        assertTrue("BALANCED 预测位移应 <= ULTRA ($balancedDisp <= $ultraDisp)", balancedDisp <= ultraDisp + 1e-6f)
    }

    @Test
    fun touchPredictionDefendsNaNInfinityZeroDeltaTimeAndClampsOutOfBounds() {
        val valid = JournalStrokePoint(x = 0.5f, y = 0.5f, widthRatio = 1.0f, timestampMs = 1000L)

        // NaN / Infinity 坐标全量防御
        val corruptedPoints = listOf(
            JournalStrokePoint(Float.NaN, 0.5f, 1.0f, 1008L),
            JournalStrokePoint(0.5f, Float.POSITIVE_INFINITY, 1.0f, 1008L),
            JournalStrokePoint(Float.NEGATIVE_INFINITY, Float.NaN, Float.NaN, 1008L),
        )
        for (bad in corruptedPoints) {
            assertNull("非法最新点必须安全返回 null", computePredictedStrokeTip(valid, bad, CraftRenderTier.ULTRA))
            assertNull("非法前驱点必须安全返回 null", computePredictedStrokeTip(bad, valid, CraftRenderTier.ULTRA))
        }

        // 零时间差与负时间差防御
        val sameTime = JournalStrokePoint(x = 0.6f, y = 0.6f, widthRatio = 1.0f, timestampMs = 1000L)
        val backwardTime = JournalStrokePoint(x = 0.6f, y = 0.6f, widthRatio = 1.0f, timestampMs = 992L)
        assertNull("零时间差必须防御返回 null", computePredictedStrokeTip(valid, sameTime, CraftRenderTier.ULTRA))
        assertNull("负时间差必须防御返回 null", computePredictedStrokeTip(valid, backwardTime, CraftRenderTier.ULTRA))

        // 非法预测时长与位移参数防御
        val fastNext = JournalStrokePoint(x = 0.6f, y = 0.5f, widthRatio = 1.0f, timestampMs = 1008L)
        assertNull(computePredictedStrokeTip(valid, fastNext, CraftRenderTier.ULTRA, predictionHorizonMs = Float.NaN))
        assertNull(computePredictedStrokeTip(valid, fastNext, CraftRenderTier.ULTRA, predictionHorizonMs = -5f))
        assertNull(computePredictedStrokeTip(valid, fastNext, CraftRenderTier.ULTRA, maxDisplacementNormalized = Float.POSITIVE_INFINITY))
        assertNull(computePredictedStrokeTip(valid, fastNext, CraftRenderTier.ULTRA, maxDisplacementNormalized = 0f))

        // 越界坐标自动钳位至 0f..1f
        val edgePrev = JournalStrokePoint(x = 0.96f, y = 0.97f, widthRatio = 1.0f, timestampMs = 2000L)
        val edgeCurr = JournalStrokePoint(x = 0.992f, y = 0.995f, widthRatio = 1.0f, timestampMs = 2008L)
        val edgeTip = computePredictedStrokeTip(edgePrev, edgeCurr, CraftRenderTier.ULTRA)
        assertNotNull("贴近右边界高速划动应生成钳位在 1.0f 内的预测点", edgeTip)
        assertTrue("预测 X 必须钳位在 0f..1f", edgeTip!!.x in 0f..1f)
        assertTrue("预测 Y 必须钳位在 0f..1f", edgeTip.y in 0f..1f)

        val negativeEdgePrev = JournalStrokePoint(x = 0.04f, y = 0.03f, widthRatio = 1.0f, timestampMs = 3000L)
        val negativeEdgeCurr = JournalStrokePoint(x = 0.008f, y = 0.005f, widthRatio = 1.0f, timestampMs = 3008L)
        val negativeEdgeTip = computePredictedStrokeTip(negativeEdgePrev, negativeEdgeCurr, CraftRenderTier.ULTRA)
        assertNotNull("贴近左边界高速划动应生成钳位在 0.0f 内的预测点", negativeEdgeTip)
        assertTrue("预测 X 必须钳位在 0f..1f", negativeEdgeTip!!.x in 0f..1f)
        assertTrue("预测 Y 必须钳位在 0f..1f", negativeEdgeTip.y in 0f..1f)
    }

    @Test
    fun renderBudgetRespectsBoundsUltraFullQualityAndDualAxisMonotonicity() {
        val sampleStrokeCounts = listOf(0, 30, 120, 250)
        val orderedTiers = listOf(
            CraftRenderTier.ULTRA,
            CraftRenderTier.BALANCED,
            CraftRenderTier.THERMAL_GUARD,
        )

        // 1. 合法区间校验 + 负笔数防御
        val negativeBudget = resolvePaperCanvasRenderBudget(-42, CraftRenderTier.ULTRA)
        assertEquals("负笔数必须安全归零", 0, negativeBudget.committedStrokeCount)
        assertEquals(5, negativeBudget.bezierSubdivisionSteps)
        assertEquals(1.0f, negativeBudget.pencilGrainDensityMultiplier, 1e-6f)
        assertEquals(3, negativeBudget.watercolorWetEdgeLayers)
        assertTrue(negativeBudget.enableTouchPrediction)

        // 2. ULTRA 档低中笔数（0 / 30 笔）100% 保持原样最高质感
        for (lowCount in listOf(0, 30)) {
            val ultraLow = resolvePaperCanvasRenderBudget(lowCount, CraftRenderTier.ULTRA)
            assertEquals("ULTRA 低中笔数细分步数必须满配 5", 5, ultraLow.bezierSubdivisionSteps)
            assertEquals("ULTRA 低中笔数铅笔颗粒倍率必须满配 1.0f", 1.0f, ultraLow.pencilGrainDensityMultiplier, 1e-6f)
            assertEquals("ULTRA 低中笔数水彩湿边层数必须满配 3", 3, ultraLow.watercolorWetEdgeLayers)
            assertEquals("ULTRA 低中笔数钢笔批合并步长必须为 1（逐段原样）", 1, PaperCanvasRenderBudgetSpec.resolveFountainSegmentBatchSize(ultraLow.bezierSubdivisionSteps))
            assertTrue(ultraLow.enableTouchPrediction)
        }

        // 3. 笔数维度单调性验证（0 -> 30 -> 120 -> 250）
        for (tier in orderedTiers) {
            val budgets = sampleStrokeCounts.map { resolvePaperCanvasRenderBudget(it, tier) }
            for (b in budgets) {
                assertTrue("bezierSubdivisionSteps 必须在 2..5，实际=${b.bezierSubdivisionSteps}", b.bezierSubdivisionSteps in 2..5)
                assertTrue("pencilGrainDensityMultiplier 必须在 0.45f..1.0f，实际=${b.pencilGrainDensityMultiplier}", b.pencilGrainDensityMultiplier in 0.45f..1.0f)
                assertTrue("watercolorWetEdgeLayers 必须在 2..3，实际=${b.watercolorWetEdgeLayers}", b.watercolorWetEdgeLayers in 2..3)
                assertTrue("minSampleDistanceNormalized 必须 > 0", b.minSampleDistanceNormalized > 0f && b.minSampleDistanceNormalized.isFinite())
                assertEquals(tier != CraftRenderTier.THERMAL_GUARD, b.enableTouchPrediction)
            }
            for (i in 0 until budgets.lastIndex) {
                val lighter = budgets[i]
                val heavier = budgets[i + 1]
                assertTrue(
                    "$tier 笔数增多时细分步数必须单调不增 (${lighter.bezierSubdivisionSteps} >= ${heavier.bezierSubdivisionSteps})",
                    lighter.bezierSubdivisionSteps >= heavier.bezierSubdivisionSteps,
                )
                assertTrue(
                    "$tier 笔数增多时铅笔颗粒倍率必须单调不增 (${lighter.pencilGrainDensityMultiplier} >= ${heavier.pencilGrainDensityMultiplier})",
                    lighter.pencilGrainDensityMultiplier >= heavier.pencilGrainDensityMultiplier,
                )
                assertTrue(
                    "$tier 笔数增多时水彩湿边层数必须单调不增 (${lighter.watercolorWetEdgeLayers} >= ${heavier.watercolorWetEdgeLayers})",
                    lighter.watercolorWetEdgeLayers >= heavier.watercolorWetEdgeLayers,
                )
                assertTrue(
                    "$tier 笔数增多时最小采样点距阈值必须单调不减 (${lighter.minSampleDistanceNormalized} <= ${heavier.minSampleDistanceNormalized})",
                    lighter.minSampleDistanceNormalized <= heavier.minSampleDistanceNormalized,
                )
            }
        }

        // 4. 热降级档位维度单调性验证（ULTRA -> BALANCED -> THERMAL_GUARD）
        for (count in sampleStrokeCounts) {
            val ultra = resolvePaperCanvasRenderBudget(count, CraftRenderTier.ULTRA)
            val balanced = resolvePaperCanvasRenderBudget(count, CraftRenderTier.BALANCED)
            val thermal = resolvePaperCanvasRenderBudget(count, CraftRenderTier.THERMAL_GUARD)

            assertTrue(ultra.bezierSubdivisionSteps >= balanced.bezierSubdivisionSteps)
            assertTrue(balanced.bezierSubdivisionSteps >= thermal.bezierSubdivisionSteps)

            assertTrue(ultra.pencilGrainDensityMultiplier >= balanced.pencilGrainDensityMultiplier)
            assertTrue(balanced.pencilGrainDensityMultiplier >= thermal.pencilGrainDensityMultiplier)

            assertTrue(ultra.watercolorWetEdgeLayers >= balanced.watercolorWetEdgeLayers)
            assertTrue(balanced.watercolorWetEdgeLayers >= thermal.watercolorWetEdgeLayers)

            assertTrue(ultra.minSampleDistanceNormalized <= balanced.minSampleDistanceNormalized)
            assertTrue(balanced.minSampleDistanceNormalized <= thermal.minSampleDistanceNormalized)
        }

        // 5. 采样点距滤波与渲染辅助函数防御性校验
        val heavyThermal = resolvePaperCanvasRenderBudget(250, CraftRenderTier.THERMAL_GUARD)
        assertFalse(
            "微抖 1px 点在超长篇热降级预算下必须被过滤",
            PaperCanvasRenderBudgetSpec.shouldAcceptSamplePoint(1.0f, 0.0f, 1080f, heavyThermal),
        )
        assertTrue(
            "足够位移（6px）采样点必须被放行",
            PaperCanvasRenderBudgetSpec.shouldAcceptSamplePoint(6.0f, 0.0f, 1080f, heavyThermal),
        )
        assertFalse(
            "NaN 位移必须被拒绝",
            PaperCanvasRenderBudgetSpec.shouldAcceptSamplePoint(Float.NaN, 5.0f, 1080f, heavyThermal),
        )
        // 水彩层数裁剪：3 层满配保留全部 4 层，2 层预算仅保留湿边与主色 2 层
        val fullLayerCount = (0 until 4).count {
            PaperCanvasRenderBudgetSpec.shouldDrawWatercolorLayer(it, 4, 3)
        }
        val reducedLayerCount = (0 until 4).count {
            PaperCanvasRenderBudgetSpec.shouldDrawWatercolorLayer(it, 4, 2)
        }
        assertEquals(4, fullLayerCount)
        assertEquals(2, reducedLayerCount)
    }

    @Test
    fun sourceRedlineAndZeroAllocationIntegrationGuardPass() {
        val auditedFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/journal/PaperCanvasTouchLatencyAndRenderBudgetContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        for (path in auditedFiles) {
            val file = File(path)
            assertTrue("源码文件必须存在: $path", file.exists())
            val src = file.readText(Charsets.UTF_8)
            assertFalse("$path 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$path 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$path 严禁使用 Crossfade(", src.contains("Crossfade("))
            assertFalse("$path 严禁出现旧品牌名「人生相机」", src.contains("人生相机"))
            assertFalse("$path 严禁出现 PICO · 35MM", src.contains("PICO · 35MM"))
        }

        val overlaySrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt").readText()
        assertTrue("PaperJournalCanvasOverlay 必须接入 resolvePaperCanvasRenderBudget", overlaySrc.contains("resolvePaperCanvasRenderBudget("))
        assertTrue("PaperJournalCanvasOverlay 必须接入 computePredictedStrokeTip", overlaySrc.contains("computePredictedStrokeTip("))
        assertTrue("PaperJournalCanvasOverlay 必须接入 shouldAcceptSamplePoint 点距滤波", overlaySrc.contains("PaperCanvasRenderBudgetSpec.shouldAcceptSamplePoint("))
        assertTrue("PaperJournalCanvasOverlay 必须保持 drawWithCache 缓存已提交笔迹", overlaySrc.contains("drawWithCache"))
        assertTrue("松手提交前必须清空 predictedTipPoint 且仅提交 activePoints.toList()", overlaySrc.contains("predictedTipPoint = null") && overlaySrc.contains("points = activePoints.toList()"))

        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("MuseumExhibitDetailScreen 必须向画布透传 renderTier = craftRenderBudget.tier", detailSrc.contains("renderTier = craftRenderBudget.tier"))
    }
}

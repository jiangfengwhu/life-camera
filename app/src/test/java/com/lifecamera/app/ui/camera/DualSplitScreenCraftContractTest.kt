package com.lifecamera.app.ui.camera

import com.lifecamera.app.data.DualCompositeGeometryContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class DualSplitScreenCraftContractTest {

    @Test
    fun resolveDividerOrientationAndSpecCoverAllFiveDualShapes() {
        val contract = DualSplitScreenCraftContract

        assertEquals(SplitDividerOrientation.NONE, contract.resolveDividerOrientation(DualLayoutShape.CIRCLE))
        assertEquals(SplitDividerOrientation.NONE, contract.resolveDividerOrientation(DualLayoutShape.SQUIRCLE))
        assertEquals(SplitDividerOrientation.NONE, contract.resolveDividerOrientation(DualLayoutShape.CAPSULE))
        assertEquals(
            SplitDividerOrientation.HORIZONTAL_TOP_BOTTOM,
            contract.resolveDividerOrientation(DualLayoutShape.SPLIT_VERTICAL),
        )
        assertEquals(
            SplitDividerOrientation.VERTICAL_LEFT_RIGHT,
            contract.resolveDividerOrientation(DualLayoutShape.SPLIT_HORIZONTAL),
        )

        val vSpec = contract.resolveSplitDividerSpec(DualLayoutShape.SPLIT_VERTICAL, seamInsetPx = 1.5f)
        assertEquals(SplitDividerOrientation.HORIZONTAL_TOP_BOTTOM, vSpec.orientation)
        assertEquals(1.0f, vSpec.dividerThicknessDp, 0.001f)
        assertEquals(0.5f, vSpec.highlightLineDp, 0.001f)
        assertEquals(0.5f, vSpec.shadowEdgeDp, 0.001f)
        assertEquals(1.5f, vSpec.seamInsetPx, 0.001f)
        assertEquals(32.0f, vSpec.swapButtonDiameterDp, 0.001f)
        assertEquals(6.0f, vSpec.swapButtonElevationDp, 0.001f)

        val hSpec = contract.resolveSplitDividerSpec(DualLayoutShape.SPLIT_HORIZONTAL, seamInsetPx = Float.NaN)
        assertEquals(SplitDividerOrientation.VERTICAL_LEFT_RIGHT, hSpec.orientation)
        assertEquals(0f, hSpec.seamInsetPx, 0.001f)

        val nonSplitSpec = contract.resolveSplitDividerSpec(DualLayoutShape.SQUIRCLE, seamInsetPx = 2f)
        assertEquals(SplitDividerOrientation.NONE, nonSplitSpec.orientation)
        assertEquals(0f, nonSplitSpec.dividerThicknessDp, 0.001f)
    }

    @Test
    fun resolveSplitPanesNormalizedMaintainsSymmetryNonOverlapSeamPrecisionAndPrimaryIsBackToggle() {
        val contract = DualSplitScreenCraftContract
        val seam = 0.004f

        // 1. 上下 50/50 分屏（primaryIsBack = true：后置在上，前置在下）
        val (vBackTop, vFrontBot) = contract.resolveSplitPanesNormalized(
            isVerticalSplit = true,
            primaryIsBack = true,
            seamNormalizedThickness = seam,
        )
        assertEquals(0f, vBackTop.left, 1e-5f)
        assertEquals(1f, vBackTop.right, 1e-5f)
        assertEquals(0f, vBackTop.top, 1e-5f)
        assertEquals(1f, vFrontBot.bottom, 1e-5f)
        assertEquals("上下分屏两半高度必须严格对称", vBackTop.height, vFrontBot.height, 1e-5f)
        assertTrue("上下分屏两半严禁重叠", vBackTop.bottom <= vFrontBot.top + 1e-6f)
        assertEquals("上下分屏中缝扣除必须精确等于 seam", seam, vFrontBot.top - vBackTop.bottom, 1e-5f)
        assertEquals("两半加中缝应严丝合缝铺满 1.0", 1f, vBackTop.height + seam + vFrontBot.height, 1e-5f)

        // 2. 上下 50/50 分屏切换 primaryIsBack = false：后置切至下方，前置切至上方
        val (vBackBot, vFrontTop) = contract.resolveSplitPanesNormalized(
            isVerticalSplit = true,
            primaryIsBack = false,
            seamNormalizedThickness = seam,
        )
        assertEquals("primaryIsBack=false 时后置应落入下半区", vFrontBot, vBackBot)
        assertEquals("primaryIsBack=false 时前置应落入上半区", vBackTop, vFrontTop)

        // 3. 左右 50/50 分屏（primaryIsBack = true：后置在左，前置在右）
        val (hBackLeft, hFrontRight) = contract.resolveSplitPanesNormalized(
            isVerticalSplit = false,
            primaryIsBack = true,
            seamNormalizedThickness = seam,
        )
        assertEquals(0f, hBackLeft.top, 1e-5f)
        assertEquals(1f, hBackLeft.bottom, 1e-5f)
        assertEquals(0f, hBackLeft.left, 1e-5f)
        assertEquals(1f, hFrontRight.right, 1e-5f)
        assertEquals("左右分屏两半宽度必须严格对称", hBackLeft.width, hFrontRight.width, 1e-5f)
        assertTrue("左右分屏两半严禁重叠", hBackLeft.right <= hFrontRight.left + 1e-6f)
        assertEquals("左右分屏中缝扣除必须精确等于 seam", seam, hFrontRight.left - hBackLeft.right, 1e-5f)
        assertEquals("两半加中缝应严丝合缝铺满 1.0", 1f, hBackLeft.width + seam + hFrontRight.width, 1e-5f)

        // 4. 左右 50/50 分屏切换 primaryIsBack = false：后置切至右侧，前置切至左侧
        val (hBackRight, hFrontLeft) = contract.resolveSplitPanesNormalized(
            isVerticalSplit = false,
            primaryIsBack = false,
            seamNormalizedThickness = seam,
        )
        assertEquals("primaryIsBack=false 时后置应落入右半区", hFrontRight, hBackRight)
        assertEquals("primaryIsBack=false 时前置应落入左半区", hBackLeft, hFrontLeft)

        // 5. 异常中缝厚度防御（NaN / 负数 / 极大越界）
        val (nanFirst, nanSecond) = contract.resolveSplitPanesNormalized(
            isVerticalSplit = true,
            primaryIsBack = true,
            seamNormalizedThickness = Float.NaN,
        )
        assertEquals(0.5f, nanFirst.height, 1e-5f)
        assertEquals(0.5f, nanSecond.height, 1e-5f)

        val (negFirst, negSecond) = contract.resolveSplitPanesNormalized(
            isVerticalSplit = false,
            primaryIsBack = true,
            seamNormalizedThickness = -0.25f,
        )
        assertEquals(0.5f, negFirst.width, 1e-5f)
        assertEquals(0.5f, negSecond.width, 1e-5f)

        val (overFirst, overSecond) = contract.resolveSplitPanesNormalized(
            isVerticalSplit = true,
            primaryIsBack = true,
            seamNormalizedThickness = 5.0f,
        )
        assertEquals(
            "超大中缝应安全钳位至 MAX_NORMALIZED_SEAM_THICKNESS",
            DualSplitScreenCraftContract.MAX_NORMALIZED_SEAM_THICKNESS,
            overSecond.top - overFirst.bottom,
            1e-5f,
        )
        assertTrue(overFirst.height > 0.4f && overSecond.height > 0.4f)
    }

    @Test
    fun evaluateSwapAnimationSatisfiesBoundaryValuesSymmetryAndNonFiniteDefense() {
        val contract = DualSplitScreenCraftContract

        // 起点 progress = 0f
        val start = contract.evaluateSwapAnimation(0f)
        assertEquals(0f, start.rotationDegrees, 1e-4f)
        assertEquals(1.0f, start.scaleDip, 1e-4f)
        assertEquals(0f, start.seamPulseAlpha, 1e-4f)

        // 中点 progress = 0.5f：旋转 90°、呼吸微缩至 0.965f、中缝微光脉冲达峰值 0.28f
        val mid = contract.evaluateSwapAnimation(0.5f)
        assertEquals(90f, mid.rotationDegrees, 1e-4f)
        assertEquals(0.965f, mid.scaleDip, 1e-4f)
        assertEquals(0.28f, mid.seamPulseAlpha, 1e-4f)

        // 终点 progress = 1f：旋转满 180°、缩放归位 1.0f、中缝微光脉冲归零 0f
        val end = contract.evaluateSwapAnimation(1f)
        assertEquals(180f, end.rotationDegrees, 1e-4f)
        assertEquals(1.0f, end.scaleDip, 1e-4f)
        assertEquals(0f, end.seamPulseAlpha, 1e-4f)

        // 对称性校验：0.25f 与 0.75f 的呼吸微缩与光脉冲严格对称
        val q1 = contract.evaluateSwapAnimation(0.25f)
        val q3 = contract.evaluateSwapAnimation(0.75f)
        assertEquals(q1.scaleDip, q3.scaleDip, 1e-4f)
        assertEquals(q1.seamPulseAlpha, q3.seamPulseAlpha, 1e-4f)
        assertTrue(q1.scaleDip in 0.965f..1.0f)
        assertTrue(q1.seamPulseAlpha in 0f..0.28f)

        // 越界输入防御（< 0f 与 > 1f）
        val under = contract.evaluateSwapAnimation(-0.75f)
        assertEquals(start, under)
        val over = contract.evaluateSwapAnimation(2.5f)
        assertEquals(end, over)

        // 非有限值输入防御（NaN / +Infinity / -Infinity）
        val nonFiniteInputs = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (bad in nonFiniteInputs) {
            val spec = contract.evaluateSwapAnimation(bad)
            assertTrue("rotationDegrees 必须有限", spec.rotationDegrees.isFinite())
            assertTrue("scaleDip 必须有限", spec.scaleDip.isFinite())
            assertTrue("seamPulseAlpha 必须有限", spec.seamPulseAlpha.isFinite())
            assertEquals(0f, spec.rotationDegrees, 1e-4f)
            assertEquals(1.0f, spec.scaleDip, 1e-4f)
            assertEquals(0f, spec.seamPulseAlpha, 1e-4f)
        }
    }

    @Test
    fun computeCompositeSeamWidthPxScalesProportionallyAndClampsStrictlyTo2To10Px() {
        val contract = DualSplitScreenCraftContract

        // 异常 <= 0 输入安全回退至下界 2px
        assertEquals(2, contract.computeCompositeSeamWidthPx(0))
        assertEquals(2, contract.computeCompositeSeamWidthPx(-1080))
        assertEquals(2, contract.computeCompositeSeamWidthPx(Int.MIN_VALUE))

        // 低/中/高分辨率比例与钳位校验
        assertEquals(2, contract.computeCompositeSeamWidthPx(360))
        assertEquals(2, contract.computeCompositeSeamWidthPx(720))
        assertEquals(3, contract.computeCompositeSeamWidthPx(1080))
        assertEquals(4, contract.computeCompositeSeamWidthPx(1440))
        assertEquals(6, contract.computeCompositeSeamWidthPx(2048))
        assertEquals(8, contract.computeCompositeSeamWidthPx(3024))
        assertEquals(10, contract.computeCompositeSeamWidthPx(4000))
        assertEquals(10, contract.computeCompositeSeamWidthPx(8000))

        // 单调非递减且始终严格落在 2..10px 区间
        var prev = 0
        for (edge in listOf(-10, 0, 240, 480, 720, 1080, 1440, 2048, 3024, 4032, 6000)) {
            val px = contract.computeCompositeSeamWidthPx(edge)
            assertTrue("中缝像素宽必须钳位在 2..10px ($edge -> $px)", px in 2..10)
            assertTrue("中缝像素宽随短边分辨率应单调非递减", px >= prev)
            prev = px
        }
    }

    @Test
    fun compositeGeometryIntegratesSplitScreenCraftContractWithWysiwygPrecision() {
        val resolutions = listOf(1080 to 1080, 1440 to 1920, 3024 to 4032)
        val splitShapes = listOf(DualLayoutShape.SPLIT_VERTICAL, DualLayoutShape.SPLIT_HORIZONTAL)

        for ((outW, outH) in resolutions) {
            val expectedSeamPx = DualSplitScreenCraftContract.computeCompositeSeamWidthPx(minOf(outW, outH))
            for (shape in splitShapes) {
                for (primaryIsBack in listOf(true, false)) {
                    val layout = DualCompositeGeometryContract.computeLayoutForOutputSize(
                        outputWidth = outW,
                        outputHeight = outH,
                        shape = shape,
                        anchor = PipAnchor.TOP_END,
                        primaryIsBack = primaryIsBack,
                    )
                    val first = requireNotNull(layout.splitPrimaryRect)
                    val second = requireNotNull(layout.splitSecondaryRect)
                    val divider = requireNotNull(layout.splitDividerRect)

                    if (shape == DualLayoutShape.SPLIT_VERTICAL) {
                        assertEquals(first.height, second.height, 0.5f)
                        assertEquals(expectedSeamPx.toFloat(), divider.height, 0.5f)
                        assertTrue("上下分屏首尾严禁重叠", first.bottom <= second.top + 0.01f)
                        assertTrue(
                            "上下分屏总高度应精确覆盖输出画布",
                            abs((first.height + divider.height + second.height) - outH.toFloat()) <= 1.0f,
                        )
                    } else {
                        assertEquals(first.width, second.width, 0.5f)
                        assertEquals(expectedSeamPx.toFloat(), divider.width, 0.5f)
                        assertTrue("左右分屏首尾严禁重叠", first.right <= second.left + 0.01f)
                        assertTrue(
                            "左右分屏总宽度应精确覆盖输出画布",
                            abs((first.width + divider.width + second.width) - outW.toFloat()) <= 1.0f,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun splitSwapAccessibilityCopyIsNaturalChineseAndRedlineClean() {
        val forbidden = listOf("/100", "第一次", "初次", "首次", "乌丝栏", "宣纸", "朱砂", "跋文", "展签", "入馆", "合匣")

        val vBack = DualSplitScreenCraftContract.buildSplitSwapAccessibilityDescription(
            isVerticalSplit = true,
            primaryIsBack = true,
        )
        assertTrue(vBack.contains("互换前后画面"))
        assertTrue(vBack.contains("当前上方为后置主摄"))

        val vFront = DualSplitScreenCraftContract.buildSplitSwapAccessibilityDescription(
            isVerticalSplit = true,
            primaryIsBack = false,
        )
        assertTrue(vFront.contains("互换前后画面"))
        assertTrue(vFront.contains("当前上方为前置镜头"))

        val hBack = DualSplitScreenCraftContract.buildSplitSwapAccessibilityDescription(
            isVerticalSplit = false,
            primaryIsBack = true,
        )
        assertTrue(hBack.contains("当前左侧为后置主摄"))

        val hFront = DualSplitScreenCraftContract.buildSplitSwapAccessibilityDescription(
            isVerticalSplit = false,
            primaryIsBack = false,
        )
        assertTrue(hFront.contains("当前左侧为前置镜头"))

        for (copy in listOf(vBack, vFront, hBack, hFront)) {
            for (word in forbidden) {
                assertFalse("中文无障碍文案严禁包含 '$word': $copy", copy.contains(word))
            }
        }
    }

    @Test
    fun staticSourceWiringAndZeroCrossfadeRedlineChecksPass() {
        val compositorSrc = File("src/main/java/com/lifecamera/app/data/DualPhotoCompositor.kt").readText()
        assertTrue(
            "DualPhotoCompositor.kt 必须接入 DualSplitScreenCraftContract.resolveSplitPanesNormalized",
            compositorSrc.contains("DualSplitScreenCraftContract.resolveSplitPanesNormalized("),
        )
        assertTrue(
            "DualPhotoCompositor.kt 必须接入 DualSplitScreenCraftContract.computeCompositeSeamWidthPx",
            compositorSrc.contains("DualSplitScreenCraftContract.computeCompositeSeamWidthPx("),
        )
        assertTrue(
            "DualPhotoCompositor.kt 必须使用 #08080A 深黑精密隔断条",
            compositorSrc.contains("#08080A"),
        )
        assertFalse("DualPhotoCompositor.kt 严禁引入 fadeIn(", compositorSrc.contains("fadeIn("))
        assertFalse("DualPhotoCompositor.kt 严禁引入 fadeOut(", compositorSrc.contains("fadeOut("))
        assertFalse("DualPhotoCompositor.kt 严禁引入 Crossfade(", compositorSrc.contains("Crossfade("))

        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue(
            "DualFormCameraHost.kt 必须接入 DualSplitScreenCraftContract.resolveSplitPanesNormalized",
            hostSrc.contains("DualSplitScreenCraftContract.resolveSplitPanesNormalized("),
        )
        assertTrue(
            "DualFormCameraHost.kt 必须接入 DualSplitScreenCraftContract.evaluateSwapAnimation",
            hostSrc.contains("DualSplitScreenCraftContract.evaluateSwapAnimation("),
        )
        assertTrue(
            "DualFormCameraHost.kt 必须使用 drawWithCache 零每帧分配绘制精密中缝隔断条",
            hostSrc.contains("drawWithCache"),
        )
        assertFalse("DualFormCameraHost.kt 严禁引入 fadeIn(", hostSrc.contains("fadeIn("))
        assertFalse("DualFormCameraHost.kt 严禁引入 fadeOut(", hostSrc.contains("fadeOut("))
        assertFalse("DualFormCameraHost.kt 严禁引入 Crossfade(", hostSrc.contains("Crossfade("))

        val overlaySrc = File("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt").readText()
        assertTrue(
            "DualCameraViewfinderOverlay.kt 必须接入 DualSplitScreenCraftContract.evaluateSwapAnimation",
            overlaySrc.contains("DualSplitScreenCraftContract.evaluateSwapAnimation("),
        )
        assertTrue(
            "DualCameraViewfinderOverlay.kt 必须接入 DualSplitScreenCraftContract.buildSplitSwapAccessibilityDescription",
            overlaySrc.contains("DualSplitScreenCraftContract.buildSplitSwapAccessibilityDescription("),
        )
        assertTrue(
            "DualCameraViewfinderOverlay.kt 必须保留 minimumInteractiveComponentSize() 隐形热区",
            overlaySrc.contains("minimumInteractiveComponentSize()"),
        )
        assertFalse("DualCameraViewfinderOverlay.kt 严禁引入 fadeIn(", overlaySrc.contains("fadeIn("))
        assertFalse("DualCameraViewfinderOverlay.kt 严禁引入 fadeOut(", overlaySrc.contains("fadeOut("))
        assertFalse("DualCameraViewfinderOverlay.kt 严禁引入 Crossfade(", overlaySrc.contains("Crossfade("))
    }
}

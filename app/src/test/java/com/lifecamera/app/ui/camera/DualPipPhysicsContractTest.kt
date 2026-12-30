package com.lifecamera.app.ui.camera

import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.data.DualCompositeGeometryContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class DualPipPhysicsContractTest {

    @Test
    fun computePipBoundsAndClampDragPositionEnforceSafeEnvelopeAndTinyContainerDefense() {
        val contract = DualPipPhysicsContract

        // 标准 3:4 容器（1080 × 1440），PiP 尺寸 324 × 432，安全边距 24px
        val bounds = contract.computePipBounds(
            containerWidthPx = 1080f,
            containerHeightPx = 1440f,
            pipWidthPx = 324f,
            pipHeightPx = 432f,
            marginPx = 24f,
        )
        assertEquals(24f, bounds.minX, 0.01f)
        assertEquals(1080f - 324f - 24f, bounds.maxX, 0.01f)
        assertEquals(24f, bounds.minY, 0.01f)
        assertEquals(1440f - 432f - 24f, bounds.maxY, 0.01f)
        assertTrue("PiP 右边界绝不可越出容器", bounds.maxX + 324f <= 1080f)
        assertTrue("PiP 底边界绝不可越出容器", bounds.maxY + 432f <= 1440f)

        // 越界拖拽坐标严格钳位在安全包络内，零抖动
        val (clampedNegX, clampedNegY) = contract.clampDragPosition(-500f, -999f, bounds)
        assertEquals(bounds.minX, clampedNegX, 0.001f)
        assertEquals(bounds.minY, clampedNegY, 0.001f)

        val (clampedOverX, clampedOverY) = contract.clampDragPosition(9999f, 9999f, bounds)
        assertEquals(bounds.maxX, clampedOverX, 0.001f)
        assertEquals(bounds.maxY, clampedOverY, 0.001f)

        val (clampedMidX, clampedMidY) = contract.clampDragPosition(300f, 500f, bounds)
        assertEquals(300f, clampedMidX, 0.001f)
        assertEquals(500f, clampedMidY, 0.001f)

        // 极小容器（PiP 大于容器）与紧凑容器防御：min <= max 且全部有限
        val tinyBounds = contract.computePipBounds(
            containerWidthPx = 80f,
            containerHeightPx = 60f,
            pipWidthPx = 300f,
            pipHeightPx = 400f,
            marginPx = 20f,
        )
        assertEquals(0f, tinyBounds.minX, 0.001f)
        assertEquals(0f, tinyBounds.maxX, 0.001f)
        assertEquals(0f, tinyBounds.minY, 0.001f)
        assertEquals(0f, tinyBounds.maxY, 0.001f)

        val tightBounds = contract.computePipBounds(
            containerWidthPx = 310f,
            containerHeightPx = 410f,
            pipWidthPx = 300f,
            pipHeightPx = 400f,
            marginPx = 20f,
        )
        assertEquals(5f, tightBounds.minX, 0.001f)
        assertEquals(5f, tightBounds.maxX, 0.001f)
        assertEquals(5f, tightBounds.minY, 0.001f)
        assertEquals(5f, tightBounds.maxY, 0.001f)

        // 非有限值输入防御（NaN / Infinity / 负值）
        val nanBounds = contract.computePipBounds(
            containerWidthPx = Float.NaN,
            containerHeightPx = Float.POSITIVE_INFINITY,
            pipWidthPx = Float.NEGATIVE_INFINITY,
            pipHeightPx = -100f,
            marginPx = Float.NaN,
        )
        assertTrue(nanBounds.minX.isFinite() && nanBounds.maxX.isFinite())
        assertTrue(nanBounds.minY.isFinite() && nanBounds.maxY.isFinite())
        assertTrue(nanBounds.minX <= nanBounds.maxX && nanBounds.minY <= nanBounds.maxY)

        // 非有限坐标与倒置包络钳位防御
        val invertedBounds = PipBounds(minX = 500f, maxX = 100f, minY = 600f, maxY = 200f)
        val (safeNanX, safeNanY) = contract.clampDragPosition(Float.NaN, Float.POSITIVE_INFINITY, invertedBounds)
        assertEquals(100f, safeNanX, 0.001f)
        assertEquals(200f, safeNanY, 0.001f)
    }

    @Test
    fun computeCornerPositionAndAnchorRoundTripAreExact() {
        val contract = DualPipPhysicsContract
        val bounds = PipBounds(minX = 20f, maxX = 720f, minY = 64f, maxY = 980f)

        assertEquals(20f to 64f, contract.computeCornerPosition(PipCorner.TOP_START, bounds))
        assertEquals(720f to 64f, contract.computeCornerPosition(PipCorner.TOP_END, bounds))
        assertEquals(20f to 980f, contract.computeCornerPosition(PipCorner.BOTTOM_START, bounds))
        assertEquals(720f to 980f, contract.computeCornerPosition(PipCorner.BOTTOM_END, bounds))

        for (corner in PipCorner.entries) {
            val anchor = corner.toPipAnchor()
            assertEquals("PipCorner <-> PipAnchor 双向映射必须无损", corner, PipCorner.fromPipAnchor(anchor))
            val normalized = contract.computeNormalizedCorner(corner)
            assertEquals(corner, normalized.corner)
            assertTrue(normalized.normalizedX == 0f || normalized.normalizedX == 1f)
            assertTrue(normalized.normalizedY == 0f || normalized.normalizedY == 1f)
        }
    }

    @Test
    fun predictSnapCornerHandlesStationaryNearestAndVelocityProjectedFlickAcrossQuadrants() {
        val contract = DualPipPhysicsContract
        val bounds = PipBounds(minX = 20f, maxX = 720f, minY = 60f, maxY = 960f)
        // centerX = 370f, centerY = 510f

        // 1. 静止态（速度为 0）严格吸附至最近象限角
        assertEquals(
            PipCorner.TOP_START,
            contract.predictSnapCorner(currentX = 120f, currentY = 180f, velocityXPxPerSec = 0f, velocityYPxPerSec = 0f, bounds = bounds),
        )
        assertEquals(
            PipCorner.TOP_END,
            contract.predictSnapCorner(currentX = 600f, currentY = 180f, velocityXPxPerSec = 0f, velocityYPxPerSec = 0f, bounds = bounds),
        )
        assertEquals(
            PipCorner.BOTTOM_START,
            contract.predictSnapCorner(currentX = 120f, currentY = 820f, velocityXPxPerSec = 0f, velocityYPxPerSec = 0f, bounds = bounds),
        )
        assertEquals(
            PipCorner.BOTTOM_END,
            contract.predictSnapCorner(currentX = 600f, currentY = 820f, velocityXPxPerSec = 0f, velocityYPxPerSec = 0f, bounds = bounds),
        )

        // 2. 仍在左上象限（x=180 < 370, y=260 < 510），但向右轻甩（vx=2200px/s, 0.14s 外推 +308px -> 488 > 370），应自然跨象限吸合右上角
        assertEquals(
            PipCorner.TOP_END,
            contract.predictSnapCorner(
                currentX = 180f,
                currentY = 260f,
                velocityXPxPerSec = 2200f,
                velocityYPxPerSec = 0f,
                bounds = bounds,
            ),
        )

        // 3. 左上象限向下轻甩（vy=2500px/s, 0.14s 外推 +350px -> 610 > 510），应自然跨象限吸合左下角
        assertEquals(
            PipCorner.BOTTOM_START,
            contract.predictSnapCorner(
                currentX = 180f,
                currentY = 260f,
                velocityXPxPerSec = 0f,
                velocityYPxPerSec = 2500f,
                bounds = bounds,
            ),
        )

        // 4. 左上象限对角线甩向右下角
        assertEquals(
            PipCorner.BOTTOM_END,
            contract.predictSnapCorner(
                currentX = 180f,
                currentY = 260f,
                velocityXPxPerSec = 2400f,
                velocityYPxPerSec = 2600f,
                bounds = bounds,
            ),
        )

        // 5. 右下象限极轻反向抖动（不足以跨越中线）仍保留在右下角
        assertEquals(
            PipCorner.BOTTOM_END,
            contract.predictSnapCorner(
                currentX = 680f,
                currentY = 900f,
                velocityXPxPerSec = -300f,
                velocityYPxPerSec = -200f,
                bounds = bounds,
            ),
        )

        // 6. 极端速度钳位与 NaN/Infinity 防御
        assertEquals(
            PipCorner.BOTTOM_END,
            contract.predictSnapCorner(
                currentX = 20f,
                currentY = 60f,
                velocityXPxPerSec = 1_000_000f,
                velocityYPxPerSec = 1_000_000f,
                bounds = bounds,
            ),
        )
        assertEquals(
            PipCorner.TOP_START,
            contract.predictSnapCorner(
                currentX = 100f,
                currentY = 120f,
                velocityXPxPerSec = Float.NaN,
                velocityYPxPerSec = Float.POSITIVE_INFINITY,
                bounds = bounds,
                projectionSeconds = Float.NaN,
            ),
        )
    }

    @Test
    fun computeDragFeedbackProducesLiftedScaleClampedTiltAndZeroesOnRelease() {
        val contract = DualPipPhysicsContract
        val bounds = PipBounds(minX = 20f, maxX = 720f, minY = 60f, maxY = 960f)

        // 静止拖拽起手：抬升至 1.04f，零倾角
        val dragStart = contract.computeDragFeedback(
            rawX = 300f,
            rawY = 400f,
            velocityXPxPerSec = 0f,
            velocityYPxPerSec = 0f,
            bounds = bounds,
            isDragging = true,
        )
        assertEquals(300f, dragStart.xPx, 0.001f)
        assertEquals(400f, dragStart.yPx, 0.001f)
        assertEquals(1.04f, dragStart.elevationScale, 0.001f)
        assertEquals(0f, dragStart.tiltXDeg, 0.001f)
        assertEquals(0f, dragStart.tiltYDeg, 0.001f)

        // 高速拖拽：3D 空气阻力倾角严格钳位在 ±3.5° 内，且坐标仍受安全边界钳位
        val fastDrag = contract.computeDragFeedback(
            rawX = 9999f,
            rawY = -500f,
            velocityXPxPerSec = 9500f,
            velocityYPxPerSec = -9500f,
            bounds = bounds,
            isDragging = true,
        )
        assertEquals(bounds.maxX, fastDrag.xPx, 0.001f)
        assertEquals(bounds.minY, fastDrag.yPx, 0.001f)
        assertEquals(1.04f, fastDrag.elevationScale, 0.001f)
        assertTrue("tiltXDeg 必须严格钳位在 ±3.5°", abs(fastDrag.tiltXDeg) <= DualPipPhysicsContract.MAX_TILT_DEG + 1e-4f)
        assertTrue("tiltYDeg 必须严格钳位在 ±3.5°", abs(fastDrag.tiltYDeg) <= DualPipPhysicsContract.MAX_TILT_DEG + 1e-4f)
        assertEquals(DualPipPhysicsContract.MAX_TILT_DEG, fastDrag.tiltYDeg, 0.001f)
        assertEquals(DualPipPhysicsContract.MAX_TILT_DEG, fastDrag.tiltXDeg, 0.001f)

        // 反向拖拽倾角符号反转且严格钳位
        val reverseDrag = contract.computeDragFeedback(
            rawX = 350f,
            rawY = 450f,
            velocityXPxPerSec = -900f,
            velocityYPxPerSec = 900f,
            bounds = bounds,
            isDragging = true,
        )
        assertTrue("向左拖拽 tiltYDeg 应为负值", reverseDrag.tiltYDeg < 0f)
        assertTrue("向下拖拽 tiltXDeg 应为负值", reverseDrag.tiltXDeg < 0f)
        assertTrue(abs(reverseDrag.tiltXDeg) < DualPipPhysicsContract.MAX_TILT_DEG)
        assertTrue(abs(reverseDrag.tiltYDeg) < DualPipPhysicsContract.MAX_TILT_DEG)

        // 松手态：缩放归位 1.0f，3D 倾角归零
        val released = contract.computeDragFeedback(
            rawX = 350f,
            rawY = 450f,
            velocityXPxPerSec = 4000f,
            velocityYPxPerSec = -4000f,
            bounds = bounds,
            isDragging = false,
        )
        assertEquals(1.0f, released.elevationScale, 0.001f)
        assertEquals(0f, released.tiltXDeg, 0.001f)
        assertEquals(0f, released.tiltYDeg, 0.001f)

        // 非有限速度防御
        val nanVel = contract.computeDragFeedback(
            rawX = 350f,
            rawY = 450f,
            velocityXPxPerSec = Float.NaN,
            velocityYPxPerSec = Float.NEGATIVE_INFINITY,
            bounds = bounds,
            isDragging = true,
        )
        assertEquals(0f, nanVel.tiltXDeg, 0.001f)
        assertEquals(0f, nanVel.tiltYDeg, 0.001f)
        assertEquals(1.04f, nanVel.elevationScale, 0.001f)
    }

    @Test
    fun resolveShapeGeometryMatchesDualCompositeGeometryContractAcrossAllFiveShapes() {
        val contract = DualPipPhysicsContract
        val geom = DualCompositeGeometryContract

        // 5 种形态按枚举与按索引解析完全一致，且越界/负数索引安全循环
        for ((idx, shape) in DualLayoutShape.entries.withIndex()) {
            val byShape = contract.resolveShapeGeometry(shape, ViewfinderAspectContract.PRO_ASPECT_RATIO)
            val byIdx = contract.resolveShapeGeometry(idx, ViewfinderAspectContract.PRO_ASPECT_RATIO)
            assertEquals(byShape, byIdx)
            assertEquals(shape.isSplit, byShape.isSplitMode)
        }
        assertEquals(
            contract.resolveShapeGeometry(DualLayoutShape.entries.last()),
            contract.resolveShapeGeometry(-1),
        )
        assertEquals(
            contract.resolveShapeGeometry(DualLayoutShape.entries.first()),
            contract.resolveShapeGeometry(DualLayoutShape.entries.size),
        )

        // 校验 Pro 3:4 (3000×4000) 与 Pico 1:1 (1080×1080) 成片合成与物理契约几何 100% 一致
        val sizes = listOf(3000 to 4000, 1080 to 1080)
        for ((outW, outH) in sizes) {
            val aspect = outW.toFloat() / outH.toFloat()
            for (shape in DualLayoutShape.entries) {
                val targetGeom = contract.resolveShapeGeometry(shape, aspect)
                for (corner in PipCorner.entries) {
                    val layout = geom.computeLayoutForOutputSize(
                        outputWidth = outW,
                        outputHeight = outH,
                        shape = shape,
                        anchor = corner.toPipAnchor(),
                        pipCorner = corner,
                    )
                    assertEquals(corner, layout.pipCorner)
                    assertEquals(corner.normalizedX, layout.normalizedPipCorner.normalizedX, 0.001f)
                    assertEquals(corner.normalizedY, layout.normalizedPipCorner.normalizedY, 0.001f)

                    if (shape.isSplit) {
                        assertTrue(targetGeom.isSplitMode)
                        assertEquals(0f, targetGeom.cornerRadiusFraction, 0.001f)
                        if (shape == DualLayoutShape.SPLIT_VERTICAL) {
                            assertEquals(1.0f, targetGeom.widthFraction, 0.001f)
                            assertEquals(0.5f, targetGeom.heightFraction, 0.001f)
                        } else {
                            assertEquals(0.5f, targetGeom.widthFraction, 0.001f)
                            assertEquals(1.0f, targetGeom.heightFraction, 0.001f)
                        }
                    } else {
                        assertFalse(targetGeom.isSplitMode)
                        val pip = requireNotNull(layout.pipRect)
                        assertEquals(
                            "PiP 宽度占比应与成片合成完全一致 (${shape.code}, ${outW}x${outH})",
                            targetGeom.widthFraction,
                            pip.width / outW.toFloat(),
                            0.01f,
                        )
                        assertEquals(
                            "PiP 高度占比应与成片合成完全一致 (${shape.code}, ${outW}x${outH})",
                            targetGeom.heightFraction,
                            pip.height / outH.toFloat(),
                            0.01f,
                        )
                        val expectedRadius = minOf(pip.width, pip.height) * targetGeom.cornerRadiusFraction
                        assertEquals(expectedRadius, layout.pipCornerRadiusPx, 0.5f)
                    }
                }
            }
        }
    }

    @Test
    fun accessibilityDescriptionFollowsChineseNaturalCopyAndRedlines() {
        val forbidden = listOf("/100", "第一次", "初次", "首次", "乌丝栏", "宣纸", "朱砂", "跋文", "展签", "入馆", "合匣")
        for (corner in PipCorner.entries) {
            for (shape in DualLayoutShape.entries) {
                val desc = DualPipPhysicsContract.buildPipAccessibilityDescription(corner, shape)
                assertTrue("无障碍描述必须包含画中画副镜头", desc.contains("画中画副镜头"))
                assertTrue("无障碍描述必须包含当前四角方位", desc.contains(corner.chineseLabel))
                for (word in forbidden) {
                    assertFalse("无障碍描述严禁包含 '$word': $desc", desc.contains(word))
                }
            }
        }
    }

    @Test
    fun dualPipPhysicsStaticWiringAndRedlinesAuditPasses() {
        val overlaySrc = File("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt").readText()
        assertTrue("DualCameraViewfinderOverlay 必须接入 DualPipPhysicsContract.computePipBounds", overlaySrc.contains("DualPipPhysicsContract.computePipBounds("))
        assertTrue("DualCameraViewfinderOverlay 必须接入 DualPipPhysicsContract.computeDragFeedback", overlaySrc.contains("DualPipPhysicsContract.computeDragFeedback("))
        assertTrue("DualCameraViewfinderOverlay 必须接入 DualPipPhysicsContract.predictSnapCorner", overlaySrc.contains("DualPipPhysicsContract.predictSnapCorner("))
        assertTrue("DualCameraViewfinderOverlay 必须接入 DualPipPhysicsContract.computeCornerPosition", overlaySrc.contains("DualPipPhysicsContract.computeCornerPosition("))
        assertTrue("DualCameraViewfinderOverlay 必须接入 DualPipPhysicsContract.resolveShapeGeometry", overlaySrc.contains("DualPipPhysicsContract.resolveShapeGeometry("))
        assertTrue("DualCameraViewfinderOverlay 必须接入 DualPipPhysicsContract.buildPipAccessibilityDescription", overlaySrc.contains("DualPipPhysicsContract.buildPipAccessibilityDescription("))
        assertTrue("DualCameraViewfinderOverlay 必须使用 VelocityTracker 追踪手势速度", overlaySrc.contains("VelocityTracker()"))
        assertTrue("DualCameraViewfinderOverlay 必须在落位时触发 tactile.playMagneticCornerSnap()", overlaySrc.contains("tactile.playMagneticCornerSnap()"))
        assertTrue("DualCameraViewfinderOverlay 必须保留 48dp minimumInteractiveComponentSize()", overlaySrc.contains("minimumInteractiveComponentSize()"))
        assertFalse("DualCameraViewfinderOverlay 严禁使用 fadeIn(", overlaySrc.contains("fadeIn("))
        assertFalse("DualCameraViewfinderOverlay 严禁使用 fadeOut(", overlaySrc.contains("fadeOut("))
        assertFalse("DualCameraViewfinderOverlay 严禁使用 Crossfade(", overlaySrc.contains("Crossfade("))

        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost 必须接入 DualPipPhysicsContract.resolveShapeGeometry 实现分屏连续微变形", hostSrc.contains("DualPipPhysicsContract.resolveShapeGeometry("))
        assertFalse("DualFormCameraHost 严禁使用 fadeIn(", hostSrc.contains("fadeIn("))
        assertFalse("DualFormCameraHost 严禁使用 fadeOut(", hostSrc.contains("fadeOut("))
        assertFalse("DualFormCameraHost 严禁使用 Crossfade(", hostSrc.contains("Crossfade("))

        val sessionSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt").readText()
        assertTrue("CameraHardwareSession 必须透传 pipCorner 至 DualPhotoCompositor", sessionSrc.contains("pipCorner = capturedPipCorner"))
        assertTrue("CameraHardwareSession 必须保留 HARDWARE_CONCURRENT 链路", sessionSrc.contains("DualCaptureMode.HARDWARE_CONCURRENT"))
        assertTrue("CameraHardwareSession 必须保留 DUAL_STAGE_SMART_CAPTURE 降级链路", sessionSrc.contains("DUAL_STAGE_SMART_CAPTURE"))

        val compositorSrc = File("src/main/java/com/lifecamera/app/data/DualPhotoCompositor.kt").readText()
        assertTrue("DualPhotoCompositor 必须接入 DualPipPhysicsContract 保证取景器与成片所见即所得一致", compositorSrc.contains("DualPipPhysicsContract.resolveShapeGeometry("))
        assertTrue("DualPhotoCompositor 必须接入 DualPipPhysicsContract.computeCornerPosition", compositorSrc.contains("DualPipPhysicsContract.computeCornerPosition("))
    }
}

package com.lifecamera.app.ui.camera

import com.lifecamera.app.data.DualCompositeGeometryContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DualCameraSeamlessHandoffAndCompositeContractTest {

    // ================= 1. PiP 悬浮镜框安全磁吸与禁区避让 =================

    @Test
    fun computeSafePipSnapTargetRespectsTopHudCutoutAndBottomControlExclusionZones() {
        val containerW = 1080f
        val containerH = 1920f
        val pipW = 300f
        val pipH = 400f
        val topHud = 180f
        val cutoutTop = 120f
        val bottomControl = 360f
        val sideMargin = 36f

        val positions = listOf(
            // 左上、右上、左下、右下
            100f to 220f,
            720f to 220f,
            100f to 1300f,
            720f to 1300f,
        )
        val expectedCorners = listOf(
            PipCorner.TOP_START,
            PipCorner.TOP_END,
            PipCorner.BOTTOM_START,
            PipCorner.BOTTOM_END,
        )

        positions.zip(expectedCorners).forEach { (pos, expectedCorner) ->
            val spec = DualCameraSeamlessHandoffAndCompositeContract.computeSafePipSnapTarget(
                containerWidthPx = containerW,
                containerHeightPx = containerH,
                pipWidthPx = pipW,
                pipHeightPx = pipH,
                currentXPx = pos.first,
                currentYPx = pos.second,
                velocityXPxPerSec = 0f,
                velocityYPxPerSec = 0f,
                topHudExclusionPx = topHud,
                bottomControlExclusionPx = bottomControl,
                sideMarginPx = sideMargin,
                displayCutoutTopPx = cutoutTop,
            )

            assertEquals(expectedCorner, spec.targetCorner)
            assertEquals(expectedCorner.toPipAnchor(), spec.targetAnchor)
            assertTrue("PiP 必须严格位于安全视区内", spec.isWithinSafeViewport)
            assertTrue("PiP 绝不遮挡顶部 HUD 或系统挖孔", spec.didAvoidTopHudZone)
            assertTrue("PiP 绝不遮挡底部快门/闪光灯控制区", spec.didAvoidBottomControlZone)
            assertTrue(spec.targetX >= sideMargin - 0.01f)
            assertTrue(spec.targetX + spec.pipWidthPx <= containerW - sideMargin + 0.01f)
            assertTrue(spec.targetY >= topHud - 0.01f)
            assertTrue(spec.targetY + spec.pipHeightPx <= containerH - bottomControl + 0.01f)
        }
    }

    @Test
    fun computeSafePipSnapTargetHonorsDisplayCutoutWhenLargerThanTopHud() {
        val spec = DualCameraSeamlessHandoffAndCompositeContract.computeSafePipSnapTarget(
            containerWidthPx = 1080f,
            containerHeightPx = 1920f,
            pipWidthPx = 280f,
            pipHeightPx = 360f,
            currentXPx = 60f,
            currentYPx = 20f, // 故意拖入系统挖孔区
            velocityXPxPerSec = 0f,
            velocityYPxPerSec = -500f,
            topHudExclusionPx = 90f,
            bottomControlExclusionPx = 280f,
            sideMarginPx = 32f,
            displayCutoutTopPx = 156f, // 系统挖孔高于顶部 HUD
        )

        assertEquals(PipCorner.TOP_START, spec.targetCorner)
        assertTrue(spec.isWithinSafeViewport)
        assertTrue(spec.didAvoidTopHudZone)
        assertEquals(156f, spec.targetY, 0.05f)
        assertEquals(156f, spec.effectiveTopExclusionPx, 0.05f)
    }

    @Test
    fun computeSafePipSnapTargetArbitratesFlickVelocityAcrossQuadrantsAndClampsExtremeSpeed() {
        val containerW = 1080f
        val containerH = 1440f
        val pipW = 280f
        val pipH = 360f

        // 当前位于左上象限，向右下方轻甩 -> 应跨象限吸合右下角
        val flickSpec = DualCameraSeamlessHandoffAndCompositeContract.computeSafePipSnapTarget(
            containerWidthPx = containerW,
            containerHeightPx = containerH,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            currentXPx = 260f,
            currentYPx = 340f,
            velocityXPxPerSec = 2600f,
            velocityYPxPerSec = 3200f,
            topHudExclusionPx = 140f,
            bottomControlExclusionPx = 220f,
            sideMarginPx = 30f,
        )
        assertEquals(PipCorner.BOTTOM_END, flickSpec.targetCorner)
        assertEquals(1f, flickSpec.normalizedX, 0.0001f)
        assertEquals(1f, flickSpec.normalizedY, 0.0001f)

        // 极端超高甩动速度必须被严格钳位至 ±MAX_SNAP_VELOCITY_PX_PER_SEC
        val extremeSpec = DualCameraSeamlessHandoffAndCompositeContract.computeSafePipSnapTarget(
            containerWidthPx = containerW,
            containerHeightPx = containerH,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            currentXPx = 500f,
            currentYPx = 500f,
            velocityXPxPerSec = -99999f,
            velocityYPxPerSec = 99999f,
            topHudExclusionPx = 140f,
            bottomControlExclusionPx = 220f,
            sideMarginPx = 30f,
        )
        assertEquals(
            -DualCameraSeamlessHandoffAndCompositeContract.MAX_SNAP_VELOCITY_PX_PER_SEC,
            extremeSpec.clampedVelocityXPxPerSec,
            0.01f,
        )
        assertEquals(
            DualCameraSeamlessHandoffAndCompositeContract.MAX_SNAP_VELOCITY_PX_PER_SEC,
            extremeSpec.clampedVelocityYPxPerSec,
            0.01f,
        )
        assertEquals(PipCorner.BOTTOM_START, extremeSpec.targetCorner)
        assertTrue(extremeSpec.isWithinSafeViewport)
    }

    @Test
    fun computeSafePipSnapTargetGuardsAgainstNaNInfinityZeroAndNegativeDimensions() {
        val badCases = listOf(
            // NaN / Infinity / 零 / 负容器
            listOf(Float.NaN, 1440f, 300f, 400f),
            listOf(1080f, Float.POSITIVE_INFINITY, 300f, 400f),
            listOf(0f, 1440f, 300f, 400f),
            listOf(-1080f, -1440f, -300f, -400f),
        )

        badCases.forEach { dims ->
            val spec = DualCameraSeamlessHandoffAndCompositeContract.computeSafePipSnapTarget(
                containerWidthPx = dims[0],
                containerHeightPx = dims[1],
                pipWidthPx = dims[2],
                pipHeightPx = dims[3],
                currentXPx = Float.NaN,
                currentYPx = Float.NEGATIVE_INFINITY,
                velocityXPxPerSec = Float.POSITIVE_INFINITY,
                velocityYPxPerSec = Float.NaN,
                topHudExclusionPx = Float.NaN,
                bottomControlExclusionPx = -100f,
                sideMarginPx = Float.POSITIVE_INFINITY,
                displayCutoutTopPx = Float.NaN,
                projectionSeconds = Float.NaN,
            )
            assertTrue(spec.targetX.isFinite())
            assertTrue(spec.targetY.isFinite())
            assertTrue(spec.pipWidthPx.isFinite())
            assertTrue(spec.pipHeightPx.isFinite())
            assertTrue(spec.clampedVelocityXPxPerSec.isFinite())
            assertTrue(spec.clampedVelocityYPxPerSec.isFinite())
            assertFalse(spec.isWithinSafeViewport)
        }

        // 合法容器但禁区和 PiP 高度总和超出容器高度：应平滑收束且绝不越出容器边界
        val tightSpec = DualCameraSeamlessHandoffAndCompositeContract.computeSafePipSnapTarget(
            containerWidthPx = 400f,
            containerHeightPx = 500f,
            pipWidthPx = 600f, // 大于容器宽
            pipHeightPx = 300f,
            currentXPx = Float.NaN,
            currentYPx = Float.NaN,
            velocityXPxPerSec = Float.NaN,
            velocityYPxPerSec = Float.NaN,
            topHudExclusionPx = 300f,
            bottomControlExclusionPx = 300f,
            sideMarginPx = 80f,
        )
        assertTrue(tightSpec.isWithinSafeViewport)
        assertTrue(tightSpec.targetX >= 0f && tightSpec.targetX + tightSpec.pipWidthPx <= 400.01f)
        assertTrue(tightSpec.targetY >= 0f && tightSpec.targetY + tightSpec.pipHeightPx <= 500.01f)
    }

    // ================= 2. 模式切换 200ms 稳定窗与两段式超时自愈状态机 =================

    @Test
    fun modeSwitchEnforces200msShutterStabilizeWindowAcrossSinglePipAndSplit() {
        var state = DualCaptureHandoffState(mode = DualViewMode.SINGLE, phase = DualCaptureHandoffPhase.IDLE)

        // SINGLE -> PIP
        val toPip = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = state,
            event = DualCaptureHandoffEvent.ModeSwitched(targetMode = DualViewMode.PIP, nowMs = 1000L),
        )
        state = toPip.state
        assertEquals(DualViewMode.PIP, state.mode)
        assertEquals(DualCaptureHandoffPhase.MODE_STABILIZING, state.phase)
        assertFalse(toPip.canFireShutter)
        assertEquals(200L, toPip.remainingStabilizeWindowMs)

        // 199ms 内按快门必须被拦截
        val blockedAt199 = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = state,
            event = DualCaptureHandoffEvent.RequestShutter(nowMs = 1199L, supportsHardwareConcurrent = true),
        )
        assertFalse(blockedAt199.canFireShutter)
        assertEquals(1L, blockedAt199.remainingStabilizeWindowMs)
        assertFalse(
            DualCameraSeamlessHandoffAndCompositeContract.canFireShutterAfterModeSwitch(
                modeSwitchedAtMs = 1000L,
                nowMs = 1199L,
            ),
        )

        // 200ms 整点放行（并发双摄直接可拍）
        val allowedAt200 = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = state,
            event = DualCaptureHandoffEvent.RequestShutter(nowMs = 1200L, supportsHardwareConcurrent = true),
        )
        assertTrue(allowedAt200.canFireShutter)
        assertEquals(DualCaptureHandoffPhase.IDLE, allowedAt200.state.phase)
        assertTrue(
            DualCameraSeamlessHandoffAndCompositeContract.canFireShutterAfterModeSwitch(
                modeSwitchedAtMs = 1000L,
                nowMs = 1200L,
            ),
        )

        // PIP -> SPLIT 同样开启 200ms 稳定窗，Tick 到期自动回归 IDLE
        val toSplit = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = allowedAt200.state,
            event = DualCaptureHandoffEvent.ModeSwitched(targetMode = DualViewMode.SPLIT, nowMs = 2000L),
        )
        assertEquals(DualCaptureHandoffPhase.MODE_STABILIZING, toSplit.state.phase)
        val settled = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = toSplit.state,
            event = DualCaptureHandoffEvent.Tick(nowMs = 2200L),
        )
        assertEquals(DualCaptureHandoffPhase.IDLE, settled.state.phase)
        assertTrue(settled.canFireShutter)
        assertEquals(0L, settled.remainingStabilizeWindowMs)
    }

    @Test
    fun nonConcurrentTwoStageCaptureHappyPathTransitionsCleanlyToIdle() {
        val initial = DualCaptureHandoffState(mode = DualViewMode.PIP, phase = DualCaptureHandoffPhase.IDLE)

        // 1. 按下快门 -> 进入第一段主摄捕获
        val stage1 = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = initial,
            event = DualCaptureHandoffEvent.RequestShutter(nowMs = 5000L, supportsHardwareConcurrent = false),
        )
        assertTrue(stage1.canFireShutter)
        assertTrue(stage1.isTwoStageInProgress)
        assertEquals(DualCaptureHandoffPhase.STAGE_ONE_PRIMARY, stage1.state.phase)
        assertEquals(4500L, stage1.remainingStageTimeoutMs)

        // 两段式进行中防重入快门拦截
        val duplicateShutter = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = stage1.state,
            event = DualCaptureHandoffEvent.RequestShutter(nowMs = 5300L, supportsHardwareConcurrent = false),
        )
        assertFalse(duplicateShutter.canFireShutter)
        assertEquals(DualCaptureHandoffPhase.STAGE_ONE_PRIMARY, duplicateShutter.state.phase)

        // 2. 第一段主摄完成 -> 切换副摄并重置 4500ms 计时
        val stage2 = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = stage1.state,
            event = DualCaptureHandoffEvent.PrimaryStageCompleted(nowMs = 5600L, primarySucceeded = true),
        )
        assertEquals(DualCaptureHandoffPhase.STAGE_TWO_SWITCHING_SECONDARY, stage2.state.phase)
        assertTrue(stage2.state.primaryFrameReady)
        assertTrue(stage2.isTwoStageInProgress)
        assertEquals(4500L, stage2.remainingStageTimeoutMs)

        // 3. 第二段副摄完成 -> 进入离线合成
        val compositing = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = stage2.state,
            event = DualCaptureHandoffEvent.SecondaryStageCompleted(nowMs = 6400L, secondarySucceeded = true),
        )
        assertEquals(DualCaptureHandoffPhase.COMPOSITING, compositing.state.phase)
        assertTrue(compositing.state.secondaryFrameReady)

        // 4. 合成完成 -> 回归 IDLE 且释放快门锁
        val done = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = compositing.state,
            event = DualCaptureHandoffEvent.CompositeCompleted(nowMs = 6900L),
        )
        assertEquals(DualCaptureHandoffPhase.IDLE, done.state.phase)
        assertTrue(done.canFireShutter)
        assertTrue(done.shouldReleaseShutterLock)
        assertFalse(done.isTwoStageInProgress)
    }

    @Test
    fun twoStageTimeoutSelfHealsCleanlyOnStageOneAndFallsBackToSingleOnStageTwo() {
        val pipIdle = DualCaptureHandoffState(mode = DualViewMode.PIP, phase = DualCaptureHandoffPhase.IDLE)

        // 场景 A：第一段主摄超过 4500ms 超时 -> ABORTED_CLEAN_RESET + 清理临时缓冲 + 解锁快门，绝不卡死
        val s1 = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = pipIdle,
            event = DualCaptureHandoffEvent.RequestShutter(nowMs = 10_000L, supportsHardwareConcurrent = false),
        )
        val s1TickBefore = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = s1.state,
            event = DualCaptureHandoffEvent.Tick(nowMs = 14_499L),
        )
        assertEquals(DualCaptureHandoffPhase.STAGE_ONE_PRIMARY, s1TickBefore.state.phase)
        assertEquals(1L, s1TickBefore.remainingStageTimeoutMs)

        val s1Timeout = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = s1.state,
            event = DualCaptureHandoffEvent.Tick(nowMs = 14_500L),
        )
        assertEquals(DualCaptureHandoffPhase.ABORTED_CLEAN_RESET, s1Timeout.state.phase)
        assertTrue(s1Timeout.shouldAbortAndCleanupTempBuffers)
        assertTrue(s1Timeout.shouldReleaseShutterLock)
        assertFalse(s1Timeout.shouldFallbackToSinglePhoto)
        assertTrue("超时自愈后快门必须立即解锁可重拍", s1Timeout.canFireShutter)

        // 自愈复位后再次按快门可正常发起新一轮拍录
        val retryAfterS1 = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = s1Timeout.state,
            event = DualCaptureHandoffEvent.RequestShutter(nowMs = 14_600L, supportsHardwareConcurrent = false),
        )
        assertTrue(retryAfterS1.canFireShutter)
        assertEquals(DualCaptureHandoffPhase.STAGE_ONE_PRIMARY, retryAfterS1.state.phase)

        // 场景 B：第一段成功、第二段切换副摄超过 4500ms 超时 -> FALLBACK_SINGLE_RECOVERY 安全回退单摄成片
        val s2 = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = retryAfterS1.state,
            event = DualCaptureHandoffEvent.PrimaryStageCompleted(nowMs = 15_000L, primarySucceeded = true),
        )
        val s2Timeout = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = s2.state,
            event = DualCaptureHandoffEvent.Tick(nowMs = 19_500L),
        )
        assertEquals(DualCaptureHandoffPhase.FALLBACK_SINGLE_RECOVERY, s2Timeout.state.phase)
        assertTrue(s2Timeout.shouldFallbackToSinglePhoto)
        assertTrue(s2Timeout.shouldReleaseShutterLock)
        assertTrue(s2Timeout.canFireShutter)
        assertFalse(s2Timeout.isTwoStageInProgress)
    }

    @Test
    fun lifecyclePauseOrExitImmediatelyAbortsInFlightTwoStageCaptureAndCleansTempBuffers() {
        val started = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = DualCaptureHandoffState(mode = DualViewMode.SPLIT, phase = DualCaptureHandoffPhase.IDLE),
            event = DualCaptureHandoffEvent.RequestShutter(nowMs = 20_000L, supportsHardwareConcurrent = false),
        )
        val stageTwo = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = started.state,
            event = DualCaptureHandoffEvent.PrimaryStageCompleted(nowMs = 20_500L, primarySucceeded = true),
        )
        assertEquals(DualCaptureHandoffPhase.STAGE_TWO_SWITCHING_SECONDARY, stageTwo.state.phase)

        // ON_PAUSE 或退场关闭相机 -> 立即中止并清理临时缓冲、释放快门锁
        val aborted = DualCameraSeamlessHandoffAndCompositeContract.evaluateDualCaptureHandoff(
            state = stageTwo.state,
            event = DualCaptureHandoffEvent.LifecyclePauseOrExit(nowMs = 20_700L),
        )
        assertEquals(DualCaptureHandoffPhase.ABORTED_CLEAN_RESET, aborted.state.phase)
        assertTrue(aborted.shouldAbortAndCleanupTempBuffers)
        assertTrue(aborted.shouldReleaseShutterLock)
        assertFalse(aborted.isTwoStageInProgress)
        assertFalse(aborted.state.primaryFrameReady)
        assertFalse(aborted.state.secondaryFrameReady)
    }

    // ================= 3. 双摄预览↔成片几何一致校验 =================

    @Test
    fun previewAndCompositeAlignedDualLayoutHaveZeroNormalizedDriftAcrossResolutionsAndAspects() {
        // 测试 1:1、3:4、4:5、16:9 四种典型画幅的「预览低分 vs 成片高分」严格零漂移
        val aspectPairs = listOf(
            (360f to 360f) to (2048f to 2048f),     // 1:1
            (360f to 480f) to (1536f to 2048f),     // 3:4
            (400f to 500f) to (1600f to 2000f),     // 4:5
            (360f to 640f) to (1152f to 2048f),     // 9:16
        )

        for ((previewSize, compositeSize) in aspectPairs) {
            for (shape in DualLayoutShape.entries) {
                for (corner in PipCorner.entries) {
                    val previewSpec = DualCameraSeamlessHandoffAndCompositeContract.computeAlignedDualLayout(
                        shape = shape,
                        corner = corner,
                        containerWidth = previewSize.first,
                        containerHeight = previewSize.second,
                        primaryIsBack = true,
                    )
                    val compositeSpec = DualCameraSeamlessHandoffAndCompositeContract.computeAlignedDualLayout(
                        shape = shape,
                        corner = corner,
                        containerWidth = compositeSize.first,
                        containerHeight = compositeSize.second,
                        primaryIsBack = true,
                    )

                    assertTrue(previewSpec.isGeometryAligned)
                    assertTrue(compositeSpec.isGeometryAligned)
                    val drift = DualCameraSeamlessHandoffAndCompositeContract.measurePreviewToCompositeDrift(
                        previewSpec = previewSpec,
                        compositeSpec = compositeSpec,
                    )
                    assertTrue(
                        "形态=${shape.name} 角落=${corner.name} 预览↔成片偏移=$drift 超过允许阈值",
                        drift <= DualCameraSeamlessHandoffAndCompositeContract.MAX_ALLOWED_NORMALIZED_DRIFT,
                    )

                    if (shape.isSplit) {
                        assertNull(previewSpec.pipNormalizedRect)
                        assertNotNull(previewSpec.splitPrimaryNormalizedRect)
                        assertNotNull(previewSpec.splitSecondaryNormalizedRect)
                        assertNotNull(previewSpec.splitDividerNormalizedRect)
                    } else {
                        val pipNorm = previewSpec.pipNormalizedRect!!
                        assertTrue(pipNorm.left >= 0f && pipNorm.right <= 1.0001f)
                        assertTrue(pipNorm.top >= 0f && pipNorm.bottom <= 1.0001f)
                        assertNull(previewSpec.splitPrimaryNormalizedRect)
                    }
                }
            }
        }
    }

    @Test
    fun alignedDualLayoutMatchesDualCompositeGeometryContractPixelForPixel() {
        val outW = 1536
        val outH = 2048
        for (shape in listOf(DualLayoutShape.CIRCLE, DualLayoutShape.SQUIRCLE, DualLayoutShape.CAPSULE)) {
            for (corner in PipCorner.entries) {
                val aligned = DualCameraSeamlessHandoffAndCompositeContract.computeAlignedDualLayout(
                    shape = shape,
                    corner = corner,
                    containerWidth = outW.toFloat(),
                    containerHeight = outH.toFloat(),
                )
                val compositorLayout = DualCompositeGeometryContract.computeLayoutForOutputSize(
                    outputWidth = outW,
                    outputHeight = outH,
                    shape = shape,
                    anchor = corner.toPipAnchor(),
                    pipCorner = corner,
                )
                val expectedRect = aligned.pipNormalizedRect!!.toViewportRect(outW.toFloat(), outH.toFloat())
                val actualRect = compositorLayout.pipRect!!
                assertEquals(expectedRect.left, actualRect.left, 0.05f)
                assertEquals(expectedRect.top, actualRect.top, 0.05f)
                assertEquals(expectedRect.width, actualRect.width, 0.05f)
                assertEquals(expectedRect.height, actualRect.height, 0.05f)
            }
        }
    }

    @Test
    fun computeAlignedDualLayoutDefendsAgainstInvalidDimensionsAndRatios() {
        val spec = DualCameraSeamlessHandoffAndCompositeContract.computeAlignedDualLayout(
            shape = DualLayoutShape.SQUIRCLE,
            corner = PipCorner.TOP_END,
            containerWidth = Float.NaN,
            containerHeight = -500f,
            safeSideRatio = Float.POSITIVE_INFINITY,
            safeTopRatio = Float.NaN,
            safeBottomRatio = -1f,
        )
        assertTrue(spec.isGeometryAligned)
        assertTrue(spec.containerAspectRatio.isFinite() && spec.containerAspectRatio > 0f)
        val pip = spec.pipNormalizedRect!!
        assertTrue(pip.left.isFinite() && pip.top.isFinite() && pip.right.isFinite() && pip.bottom.isFinite())
        assertTrue(pip.width > 0f && pip.height > 0f)
        assertEquals(
            DualViewMode.SPLIT,
            DualCameraSeamlessHandoffAndCompositeContract.resolveDualViewMode(true, DualLayoutShape.SPLIT_VERTICAL),
        )
        assertEquals(
            DualViewMode.PIP,
            DualCameraSeamlessHandoffAndCompositeContract.resolveDualViewMode(true, DualLayoutShape.CIRCLE),
        )
        assertEquals(
            DualViewMode.SINGLE,
            DualCameraSeamlessHandoffAndCompositeContract.resolveDualViewMode(false, DualLayoutShape.SPLIT_HORIZONTAL),
        )
        assertTrue(abs(pip.right - pip.left) <= 1f)
    }
}

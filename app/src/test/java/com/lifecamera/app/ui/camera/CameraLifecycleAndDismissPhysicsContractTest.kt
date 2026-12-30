package com.lifecamera.app.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 88 轮：相机双形态无缝退场物理与 CameraX 延迟释放零掉帧契约 JVM 单元测试。
 */
class CameraLifecycleAndDismissPhysicsContractTest {

    // ================= 一、双形态无缝下拉退场物理契约测试 =================

    @Test
    fun interactiveDismiss_scaleMapsSmoothlyFromOneToZeroPointNineFourAndIsMonotonic() {
        val containerH = 1000f
        val start = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
            dragDownPx = 0f,
            velocityDownPxPerSec = 0f,
            containerHeightPx = containerH,
            isProMode = true,
        )
        assertEquals(1.0f, start.dampedScale, 1e-4f)
        assertEquals(0f, start.dampedProgress, 1e-4f)
        assertEquals(0f, start.topBounceOffsetPx, 1e-4f)
        assertFalse(start.shouldDismiss)
        assertEquals(CameraDismissTarget.SNAP_BACK, start.target)

        var prevScale = start.dampedScale
        var prevProgress = start.dampedProgress
        val samples = listOf(40f, 120f, 240f, 480f, 900f, 2400f, 8000f)
        for (dragPx in samples) {
            val spec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
                dragDownPx = dragPx,
                velocityDownPxPerSec = 0f,
                containerHeightPx = containerH,
                isProMode = true,
            )
            assertTrue("阻尼进度必须单调递增: drag=$dragPx", spec.dampedProgress >= prevProgress)
            assertTrue("微缩阻尼缩放必须单调递减: drag=$dragPx", spec.dampedScale <= prevScale)
            assertTrue(
                "缩放必须严格约束在 [0.94f, 1.0f]: actual=${spec.dampedScale}",
                spec.dampedScale in CameraLifecycleAndDismissPhysicsContract.MIN_DISMISS_DAMPED_SCALE..1.0f,
            )
            prevProgress = spec.dampedProgress
            prevScale = spec.dampedScale
        }
        assertEquals(
            CameraLifecycleAndDismissPhysicsContract.MIN_DISMISS_DAMPED_SCALE,
            prevScale,
            0.001f,
        )
    }

    @Test
    fun interactiveDismiss_topOverscrollTriggersBounceProtectionWithoutScaleDistortion() {
        val spec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
            dragDownPx = -180f,
            velocityDownPxPerSec = -600f,
            containerHeightPx = 1000f,
            isProMode = true,
        )
        assertEquals(0f, spec.clampedDragDownPx, 1e-4f)
        assertEquals(0f, spec.dampedProgress, 1e-4f)
        assertEquals(1.0f, spec.dampedScale, 1e-4f)
        assertTrue("顶部反向过拉应产生温和负向回弹偏移", spec.topBounceOffsetPx < 0f)
        assertTrue(
            "顶部回弹偏移绝不能突破最大保护边界",
            spec.topBounceOffsetPx >= -1000f * CameraLifecycleAndDismissPhysicsContract.MAX_TOP_BOUNCE_RATIO - 1e-3f,
        )
        assertFalse(spec.shouldDismiss)
        assertEquals(CameraDismissTarget.SNAP_BACK, spec.target)
    }

    @Test
    fun interactiveDismiss_proAndPicoAlwaysResolveToCloseToGalleryNeverPicoIntermediate() {
        // Pro 慢速下拉超 18% 位移阈值 → 唯一目标 CLOSE_TO_GALLERY
        val proDragDismiss = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
            dragDownPx = 220f,
            velocityDownPxPerSec = 50f,
            containerHeightPx = 1000f,
            isProMode = true,
        )
        assertTrue(proDragDismiss.shouldDismiss)
        assertEquals(CameraDismissTarget.CLOSE_TO_GALLERY, proDragDismiss.target)
        assertEquals(CameraDismissTriggerReason.DISPLACEMENT_THRESHOLD, proDragDismiss.triggerReason)

        // Pro 短促快速下甩 → 唯一目标 CLOSE_TO_GALLERY
        val proFlickDismiss = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
            dragDownPx = 42f,
            velocityDownPxPerSec = 520f,
            containerHeightPx = 1000f,
            isProMode = true,
        )
        assertTrue(proFlickDismiss.shouldDismiss)
        assertEquals(CameraDismissTarget.CLOSE_TO_GALLERY, proFlickDismiss.target)
        assertEquals(CameraDismissTriggerReason.FLICK_VELOCITY, proFlickDismiss.triggerReason)

        // Pico 下拉超阈值与快速下甩 → CLOSE_TO_GALLERY
        val picoFlickDismiss = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
            dragDownPx = 45f,
            velocityDownPxPerSec = 480f,
            containerHeightPx = 600f,
            isProMode = false,
        )
        assertTrue(picoFlickDismiss.shouldDismiss)
        assertEquals(CameraDismissTarget.CLOSE_TO_GALLERY, picoFlickDismiss.target)
        assertEquals(CameraDismissTriggerReason.FLICK_VELOCITY, picoFlickDismiss.triggerReason)

        // 超过位移阈值但手指明显反向上滑取消 → 回弹 SNAP_BACK
        val cancelledByUpwardFlick = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
            dragDownPx = 260f,
            velocityDownPxPerSec = -400f,
            containerHeightPx = 1000f,
            isProMode = true,
        )
        assertFalse(cancelledByUpwardFlick.shouldDismiss)
        assertEquals(CameraDismissTarget.SNAP_BACK, cancelledByUpwardFlick.target)

        // 未超过点击死区 → 回弹 SNAP_BACK（绝不误关）
        val insideTouchSlop = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
            dragDownPx = 10f,
            velocityDownPxPerSec = 900f,
            containerHeightPx = 1000f,
            isProMode = true,
            touchSlopPx = 16f,
        )
        assertFalse(insideTouchSlop.shouldDismiss)
        assertEquals(CameraDismissTarget.SNAP_BACK, insideTouchSlop.target)
    }

    @Test
    fun interactiveDismiss_defendsAgainstNanInfinityAndInvalidDimensions() {
        val badInputs = listOf(
            Triple(Float.NaN, Float.NaN, 1000f),
            Triple(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, 1000f),
            Triple(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, 1000f),
            Triple(200f, 500f, 0f),
            Triple(200f, 500f, -500f),
            Triple(200f, 500f, Float.NaN),
        )
        for ((drag, vel, height) in badInputs) {
            val spec = CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec(
                dragDownPx = drag,
                velocityDownPxPerSec = vel,
                containerHeightPx = height,
                isProMode = true,
                touchSlopPx = Float.NaN,
            )
            assertTrue("dampedScale 必须为有限值", spec.dampedScale.isFinite())
            assertTrue("dampedProgress 必须为有限值", spec.dampedProgress.isFinite())
            assertTrue("topBounceOffsetPx 必须为有限值", spec.topBounceOffsetPx.isFinite())
            assertTrue(
                "dampedScale 必须安全处于 [0.94f, 1.0f]",
                spec.dampedScale in CameraLifecycleAndDismissPhysicsContract.MIN_DISMISS_DAMPED_SCALE..1.0f,
            )
            assertFalse("非法或非有限输入不得误触发关闭", spec.shouldDismiss)
            assertEquals(CameraDismissTarget.SNAP_BACK, spec.target)
        }
    }

    // ================= 二、CameraX 退场延迟释放护盾契约测试 =================

    @Test
    fun releaseGraceWindow_foregroundHealthyDismissDefers320MsWithoutImmediateUnbind() {
        val nowMs = 10_000L
        val spec = CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
            trigger = CameraReleaseTrigger.DISMISS_TO_GALLERY,
            isAppForeground = true,
            isLowMemory = false,
            isThermalGuard = false,
            nowMs = nowMs,
        )
        assertEquals(CameraReleaseStrategy.DEFER_WITH_GRACE_WINDOW, spec.strategy)
        assertEquals(CameraLifecycleAndDismissPhysicsContract.DEFAULT_RELEASE_GRACE_WINDOW_MS, spec.graceWindowMs)
        assertFalse("退场动画首帧严禁同步立即 unbindAll", spec.shouldUnbindImmediately)
        assertEquals(nowMs + 320L, spec.deadlineMs)

        // 缓冲窗未到期与已到期边界校验
        assertFalse(CameraLifecycleAndDismissPhysicsContract.isGraceWindowElapsed(spec, nowMs + 160L))
        assertFalse(CameraLifecycleAndDismissPhysicsContract.isGraceWindowElapsed(spec, nowMs + 319L))
        assertTrue(CameraLifecycleAndDismissPhysicsContract.isGraceWindowElapsed(spec, nowMs + 320L))
        // 系统时钟回拨防御
        assertFalse(CameraLifecycleAndDismissPhysicsContract.isGraceWindowElapsed(spec, nowMs - 500L))
    }

    @Test
    fun releaseGraceWindow_rapidReentryCancelsPendingReleaseAndReusesBoundSession() {
        val nowMs = 20_000L
        val deferred = CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
            trigger = CameraReleaseTrigger.DISMISS_TO_GALLERY,
            isAppForeground = true,
            isLowMemory = false,
            isThermalGuard = false,
            nowMs = nowMs,
        )

        // 缓冲窗内（+120ms）再次上滑呼出相机 → 立即取消待释放并零延迟复用已绑定会话
        val reentryWithinWindow = CameraLifecycleAndDismissPhysicsContract.resolveReentryDuringGraceWindow(
            pendingSpec = deferred,
            hasBoundSession = true,
            nowMs = nowMs + 120L,
        )
        assertEquals(CameraReleaseStrategy.CANCEL_AND_REUSE, reentryWithinWindow.strategy)
        assertTrue(reentryWithinWindow.shouldCancelPendingRelease)
        assertFalse(reentryWithinWindow.shouldUnbindImmediately)
        assertTrue(reentryWithinWindow.canReuseBoundSession)

        // 缓冲窗已超时（+400ms）后重进 → 仍取消残留任务但不再错误标记为可复用
        val reentryAfterWindow = CameraLifecycleAndDismissPhysicsContract.resolveReentryDuringGraceWindow(
            pendingSpec = deferred,
            hasBoundSession = true,
            nowMs = nowMs + 400L,
        )
        assertEquals(CameraReleaseStrategy.CANCEL_AND_REUSE, reentryAfterWindow.strategy)
        assertTrue(reentryAfterWindow.shouldCancelPendingRelease)
        assertFalse(reentryAfterWindow.canReuseBoundSession)
    }

    @Test
    fun releaseGraceWindow_backgroundLowMemoryAndThermalGuardForceImmediateRelease() {
        val forceCases = listOf(
            CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
                trigger = CameraReleaseTrigger.LIFECYCLE_ON_PAUSE,
                isAppForeground = true,
                isLowMemory = false,
                isThermalGuard = false,
                nowMs = 1_000L,
            ),
            CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
                trigger = CameraReleaseTrigger.LIFECYCLE_ON_STOP,
                isAppForeground = true,
                isLowMemory = false,
                isThermalGuard = false,
                nowMs = 1_000L,
            ),
            CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
                trigger = CameraReleaseTrigger.DISMISS_TO_GALLERY,
                isAppForeground = false,
                isLowMemory = false,
                isThermalGuard = false,
                nowMs = 1_000L,
            ),
            CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
                trigger = CameraReleaseTrigger.DISMISS_TO_GALLERY,
                isAppForeground = true,
                isLowMemory = true,
                isThermalGuard = false,
                nowMs = 1_000L,
            ),
            CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
                trigger = CameraReleaseTrigger.DISMISS_TO_GALLERY,
                isAppForeground = true,
                isLowMemory = false,
                isThermalGuard = true,
                nowMs = 1_000L,
            ),
            CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow(
                trigger = CameraReleaseTrigger.LOW_MEMORY,
                isAppForeground = true,
                isLowMemory = true,
                isThermalGuard = false,
                nowMs = 1_000L,
            ),
        )
        for (spec in forceCases) {
            assertEquals(CameraReleaseStrategy.FORCE_IMMEDIATE, spec.strategy)
            assertEquals(0L, spec.graceWindowMs)
            assertTrue("后台/低内存/热降级必须立即强制释放", spec.shouldUnbindImmediately)
            assertTrue(spec.shouldCancelPendingRelease)
            assertFalse(spec.canReuseBoundSession)
        }
    }

    // ================= 三、变形态快门防误触与安全发射契约测试 =================

    @Test
    fun shutterMorphGuard_blocksMidMorphAspectSettlingAndDismissDraggingAllowsSettledStates() {
        // 稳定 Pico 态放行
        val settledPico = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.PICO_PORTABLE,
            picoOpenProgress = 1.0f,
            proExpandProgress = 0.0f,
            isCapturing = false,
            isInteractiveDismissDragging = false,
            lastAspectChangeAtMs = 1_000L,
            nowMs = 2_000L,
        )
        assertTrue(settledPico.canFireShutter)
        assertEquals(ShutterMorphBlockReason.NONE, settledPico.blockReason)

        // 稳定 Pro 态放行
        val settledPro = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.PRO_FULLSCREEN,
            picoOpenProgress = 1.0f,
            proExpandProgress = 1.0f,
            isCapturing = false,
            isInteractiveDismissDragging = false,
            lastAspectChangeAtMs = 1_000L,
            nowMs = 2_000L,
        )
        assertTrue(settledPro.canFireShutter)
        assertEquals(ShutterMorphBlockReason.NONE, settledPro.blockReason)

        // Pico <-> Pro 半变形态（0.52f）拦截
        val midMorph = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.PRO_FULLSCREEN,
            picoOpenProgress = 1.0f,
            proExpandProgress = 0.52f,
            isCapturing = false,
            isInteractiveDismissDragging = false,
            lastAspectChangeAtMs = 0L,
            nowMs = 2_000L,
        )
        assertFalse(midMorph.canFireShutter)
        assertEquals(ShutterMorphBlockReason.MORPH_IN_PROGRESS, midMorph.blockReason)

        // 画幅切换后 180ms 稳定窗内拦截
        val aspectSettling = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.PRO_FULLSCREEN,
            picoOpenProgress = 1.0f,
            proExpandProgress = 1.0f,
            isCapturing = false,
            isInteractiveDismissDragging = false,
            lastAspectChangeAtMs = 1_900L,
            nowMs = 2_000L,
        )
        assertFalse(aspectSettling.canFireShutter)
        assertEquals(ShutterMorphBlockReason.ASPECT_RATIO_SETTLING, aspectSettling.blockReason)
        assertEquals(80L, aspectSettling.remainingAspectSettleMs)

        // 展开/收起半途拦截
        val openingInFlight = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.PICO_PORTABLE,
            picoOpenProgress = 0.72f,
            proExpandProgress = 0.0f,
            isCapturing = false,
            isInteractiveDismissDragging = false,
            lastAspectChangeAtMs = 0L,
            nowMs = 2_000L,
        )
        assertFalse(openingInFlight.canFireShutter)
        assertEquals(ShutterMorphBlockReason.OPEN_OR_DISMISS_IN_FLIGHT, openingInFlight.blockReason)

        // 下拉退场拖拽中拦截
        val dismissDragging = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.PRO_FULLSCREEN,
            picoOpenProgress = 1.0f,
            proExpandProgress = 1.0f,
            isCapturing = false,
            isInteractiveDismissDragging = true,
            lastAspectChangeAtMs = 0L,
            nowMs = 2_000L,
        )
        assertFalse(dismissDragging.canFireShutter)
        assertEquals(ShutterMorphBlockReason.DISMISS_DRAGGING, dismissDragging.blockReason)

        // 关闭态拦截
        val closed = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.CLOSED,
            picoOpenProgress = 0f,
            proExpandProgress = 0f,
            isCapturing = false,
            isInteractiveDismissDragging = false,
            lastAspectChangeAtMs = 0L,
            nowMs = 2_000L,
        )
        assertFalse(closed.canFireShutter)
        assertEquals(ShutterMorphBlockReason.CAMERA_CLOSED, closed.blockReason)

        // NaN 防御拦截
        val nanGuard = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.PRO_FULLSCREEN,
            picoOpenProgress = Float.NaN,
            proExpandProgress = Float.POSITIVE_INFINITY,
            isCapturing = false,
            isInteractiveDismissDragging = false,
            lastAspectChangeAtMs = 0L,
            nowMs = 2_000L,
        )
        assertFalse(nanGuard.canFireShutter)
        assertEquals(ShutterMorphBlockReason.MORPH_IN_PROGRESS, nanGuard.blockReason)

        // 时钟回拨时绝不永久锁死快门
        val clockRollback = CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard(
            cameraMode = CameraFormMode.PRO_FULLSCREEN,
            picoOpenProgress = 1.0f,
            proExpandProgress = 1.0f,
            isCapturing = false,
            isInteractiveDismissDragging = false,
            lastAspectChangeAtMs = 5_000L,
            nowMs = 2_000L,
        )
        assertTrue(clockRollback.canFireShutter)
        assertEquals(ShutterMorphBlockReason.NONE, clockRollback.blockReason)
    }

    // ================= 四、源码接入与红线审计 =================

    @Test
    fun sourceWiringAndRedlineAudit_zeroForbiddenTransitionsAndZeroPico35mm() {
        val contractFile = File("src/main/java/com/lifecamera/app/ui/camera/CameraLifecycleAndDismissPhysicsContract.kt")
        val hostFile = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        val sessionFile = File("src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt")
        val mainFile = File("src/main/java/com/lifecamera/app/MainActivity.kt")

        assertTrue("契约文件必须存在", contractFile.exists())
        assertTrue("DualFormCameraHost.kt 必须存在", hostFile.exists())
        assertTrue("CameraHardwareSession.kt 必须存在", sessionFile.exists())
        assertTrue("MainActivity.kt 必须存在", mainFile.exists())

        val contractSrc = contractFile.readText()
        val hostSrc = hostFile.readText()
        val sessionSrc = sessionFile.readText()
        val mainSrc = mainFile.readText()

        // 验证三处全链路接入
        assertTrue(
            "DualFormCameraHost.kt 必须接入 CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec",
            hostSrc.contains("CameraLifecycleAndDismissPhysicsContract.computeInteractiveDismissSpec("),
        )
        assertTrue(
            "DualFormCameraHost.kt 必须接入 CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard",
            hostSrc.contains("CameraLifecycleAndDismissPhysicsContract.evaluateShutterMorphGuard("),
        )
        assertTrue(
            "CameraHardwareSession.kt 必须接入 CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow",
            sessionSrc.contains("CameraLifecycleAndDismissPhysicsContract.resolveReleaseGraceWindow("),
        )
        assertTrue(
            "CameraHardwareSession.kt 必须接入 CameraLifecycleAndDismissPhysicsContract.resolveReentryDuringGraceWindow",
            sessionSrc.contains("CameraLifecycleAndDismissPhysicsContract.resolveReentryDuringGraceWindow("),
        )
        assertTrue(
            "MainActivity.kt 必须在 ON_PAUSE / ON_STOP / 低内存触发 forceImmediateRelease",
            mainSrc.contains("cameraSession.forceImmediateRelease(CameraReleaseTrigger.LIFECYCLE_ON_PAUSE)") &&
                mainSrc.contains("cameraSession.forceImmediateRelease(CameraReleaseTrigger.LIFECYCLE_ON_STOP)") &&
                mainSrc.contains("cameraSession.forceImmediateRelease(CameraReleaseTrigger.LOW_MEMORY)"),
        )

        // 源码红线审计：零 fadeIn( / fadeOut( / Crossfade(，零 PICO · 35MM
        val forbiddenTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(", "PICO · 35MM")
        val auditedFiles = listOf(
            "CameraLifecycleAndDismissPhysicsContract.kt" to contractSrc,
            "DualFormCameraHost.kt" to hostSrc,
            "CameraHardwareSession.kt" to sessionSrc,
            "MainActivity.kt" to mainSrc,
        )
        for ((name, src) in auditedFiles) {
            for (token in forbiddenTokens) {
                assertFalse("$name 严禁包含违禁符号 '$token'", src.contains(token))
            }
        }
    }
}

package com.lifecamera.app.ui.camera

import androidx.camera.view.PreviewView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CameraWarmupAndHandoffContractTest {

    @Test
    fun shouldTriggerPrewarmRespectsPermissionForegroundIdempotencyBackoffAndClockRollback() {
        val contract = CameraWarmupAndHandoffContract
        val coldState = CameraWarmupState(phase = CameraWarmupPhase.COLD)

        // 1. 无权限或后台严格拦截
        assertFalse(
            "无相机权限时严禁触发预热",
            contract.shouldTriggerPrewarm(coldState, hasCameraPermission = false, isAppForeground = true, nowMs = 1_000L),
        )
        assertFalse(
            "后台态严禁触发预热",
            contract.shouldTriggerPrewarm(coldState, hasCameraPermission = true, isAppForeground = false, nowMs = 1_000L),
        )
        assertFalse(
            "无权限且后台严禁触发预热",
            contract.shouldTriggerPrewarm(coldState, hasCameraPermission = false, isAppForeground = false, nowMs = 1_000L),
        )

        // 2. COLD 且有权限前台允许触发
        assertTrue(
            "有权限且前台 COLD 状态应允许静默预热",
            contract.shouldTriggerPrewarm(coldState, hasCameraPermission = true, isAppForeground = true, nowMs = 1_000L),
        )

        // 3. WARMING 与 READY 重复预热幂等拦截
        val warmingState = contract.markWarming(coldState, hasCameraPermission = true, nowMs = 1_000L)
        assertEquals(CameraWarmupPhase.WARMING, warmingState.phase)
        assertFalse(
            "WARMING 状态重复触发必须幂等拦截",
            contract.shouldTriggerPrewarm(warmingState, hasCameraPermission = true, isAppForeground = true, nowMs = 10_000L),
        )

        val readyState = contract.markReady(warmingState, hasCameraPermission = true, nowMs = 1_200L)
        assertEquals(CameraWarmupPhase.READY, readyState.phase)
        assertEquals(0, readyState.failureCount)
        assertFalse(
            "READY 状态重复触发必须零成本幂等拦截",
            contract.shouldTriggerPrewarm(readyState, hasCameraPermission = true, isAppForeground = true, nowMs = 99_999L),
        )

        // 4. FAILED_BACKOFF 退避时长与时钟回拨防御
        val failedState = contract.markFailed(warmingState, hasCameraPermission = true, nowMs = 10_000L)
        assertEquals(CameraWarmupPhase.FAILED_BACKOFF, failedState.phase)
        assertEquals(1, failedState.failureCount)

        assertFalse(
            "退避期未满（4999ms < 5000ms）应保持拦截",
            contract.shouldTriggerPrewarm(failedState, hasCameraPermission = true, isAppForeground = true, nowMs = 14_999L),
        )
        assertTrue(
            "退避期恰好满 5000ms 应允许再次预热",
            contract.shouldTriggerPrewarm(failedState, hasCameraPermission = true, isAppForeground = true, nowMs = 15_000L),
        )
        assertTrue(
            "超过退避期应允许再次预热",
            contract.shouldTriggerPrewarm(failedState, hasCameraPermission = true, isAppForeground = true, nowMs = 20_000L),
        )
        assertFalse(
            "FAILED_BACKOFF 下失去相机权限仍严禁触发",
            contract.shouldTriggerPrewarm(failedState, hasCameraPermission = false, isAppForeground = true, nowMs = 20_000L),
        )

        // 时钟回拨防御（nowMs < lastAttemptMs 不溢出、不触发重试风暴）
        assertFalse(
            "系统时钟回拨时应安全拦截不触发风暴重试",
            contract.shouldTriggerPrewarm(failedState, hasCameraPermission = true, isAppForeground = true, nowMs = 9_500L),
        )
        assertFalse(
            "极端负时间戳回拨应安全拦截且不发生 Long 溢出",
            contract.shouldTriggerPrewarm(
                failedState.copy(lastAttemptMs = Long.MAX_VALUE),
                hasCameraPermission = true,
                isAppForeground = true,
                nowMs = Long.MIN_VALUE,
            ),
        )

        // 5. 协程取消恢复防卡死在 WARMING
        val recovered = contract.recoverFromCancellation(warmingState, hasCameraPermission = true)
        assertEquals(CameraWarmupPhase.COLD, recovered.phase)
        assertTrue(
            "取消恢复后再次进入前台应允许重新预热",
            contract.shouldTriggerPrewarm(recovered, hasCameraPermission = true, isAppForeground = true, nowMs = 2_000L),
        )
    }

    @Test
    fun shouldTriggerGestureIntentPrewarmHandlesNaNNegativeAndThresholdBoundaries() {
        val contract = CameraWarmupAndHandoffContract

        // 非有限值与负值/零值全部拦截
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(Float.NaN))
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(Float.POSITIVE_INFINITY))
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(Float.NEGATIVE_INFINITY))
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(-0.5f))
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(0.0f))

        // 默认 8% 阈值边界
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(0.079f))
        assertTrue(contract.shouldTriggerGestureIntentPrewarm(0.08f))
        assertTrue(contract.shouldTriggerGestureIntentPrewarm(0.25f))
        assertTrue(contract.shouldTriggerGestureIntentPrewarm(1.0f))
        assertTrue(contract.shouldTriggerGestureIntentPrewarm(1.35f))

        // 自定义阈值与非有限阈值防御
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(0.15f, threshold = Float.NaN))
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(0.15f, threshold = Float.POSITIVE_INFINITY))
        assertFalse(contract.shouldTriggerGestureIntentPrewarm(0.14f, threshold = 0.15f))
        assertTrue(contract.shouldTriggerGestureIntentPrewarm(0.15f, threshold = 0.15f))
    }

    @Test
    fun handoffCurtainEnforcesMinStabilityWindowStreamingReleaseAndMaxTimeoutAntiBlackScreen() {
        val contract = CameraWarmupAndHandoffContract

        // 1. LIVE 与 FIRST_FRAME_LOCKED 态无遮幕且可直接释放
        val liveState = LensSwitchHandoffState(phase = LensSwitchHandoffPhase.LIVE)
        assertTrue(contract.shouldReleaseHandoffCurtain(liveState, isStreamStreaming = false, nowMs = 1_000L))
        assertEquals(0f, contract.computeHandoffCurtainAlpha(liveState, nowMs = 1_000L), 1e-6f)

        val lockedState = LensSwitchHandoffState(
            phase = LensSwitchHandoffPhase.FIRST_FRAME_LOCKED,
            targetLensId = "single_front",
            startedAtMs = 1_000L,
        )
        assertTrue(contract.shouldReleaseHandoffCurtain(lockedState, isStreamStreaming = true, nowMs = 1_120L))
        assertEquals(0f, contract.computeHandoffCurtainAlpha(lockedState, nowMs = 1_120L), 1e-6f)

        // 2. SWITCHING_CURTAIN 最小稳定窗（110ms）保护：即使提前收到 STREAMING 也暂不揭幕，消除半帧拉伸/绿闪
        val switching = contract.beginHandoff(targetLensId = "single_front", nowMs = 5_000L)
        assertEquals(LensSwitchHandoffPhase.SWITCHING_CURTAIN, switching.phase)
        assertFalse(
            "未满 110ms 最小稳定窗时即使 STREAMING 已到也应保持光学帘遮幕",
            contract.shouldReleaseHandoffCurtain(switching, isStreamStreaming = true, nowMs = 5_050L),
        )
        assertFalse(
            "109ms 边界仍应受最小稳定窗保护",
            contract.shouldReleaseHandoffCurtain(switching, isStreamStreaming = true, nowMs = 5_109L),
        )
        val activeAlpha = contract.computeHandoffCurtainAlpha(switching, nowMs = 5_050L)
        assertTrue("遮幕期 alpha 应保持温和深黑且在 (0.9f, 1.0f]", activeAlpha in 0.90f..1.0f)

        // 3. 首帧 STREAMING 抵达且满 110ms 立即释放
        assertTrue(
            "达到 110ms 且已 STREAMING 必须立即释放",
            contract.shouldReleaseHandoffCurtain(switching, isStreamStreaming = true, nowMs = 5_110L),
        )

        // 4. 未收到 STREAMING 时在 1400ms 内保持遮幕，达到 1400ms 兜底超时强制释放防永久黑屏
        assertFalse(
            "未收到 STREAMING 且未超时（500ms）应保持遮幕",
            contract.shouldReleaseHandoffCurtain(switching, isStreamStreaming = false, nowMs = 5_500L),
        )
        assertFalse(
            "未收到 STREAMING 且 1399ms 仍保持遮幕",
            contract.shouldReleaseHandoffCurtain(switching, isStreamStreaming = false, nowMs = 6_399L),
        )
        assertTrue(
            "达到 1400ms 兜底超时即使未回调 STREAMING 也必须强制释放，杜绝永久黑屏",
            contract.shouldReleaseHandoffCurtain(switching, isStreamStreaming = false, nowMs = 6_400L),
        )
        assertEquals(
            "达到 1400ms 兜底超时目标透明度必须归零",
            0f,
            contract.computeHandoffCurtainAlpha(switching, nowMs = 6_400L),
            1e-6f,
        )

        // 5. 时钟回拨与非法越界输入防御
        assertFalse(
            "时钟回拨（nowMs < startedAtMs）时经过时长钳位为 0ms，不提前放行",
            contract.shouldReleaseHandoffCurtain(switching, isStreamStreaming = true, nowMs = 4_900L),
        )
        assertTrue(
            "时钟回拨时 alpha 仍保持有限值且在 [0f, 1f]",
            contract.computeHandoffCurtainAlpha(switching, nowMs = 4_900L) in 0f..1f,
        )

        val invalidStart = switching.copy(startedAtMs = 0L)
        assertTrue("非法 startedAtMs <= 0L 必须兜底释放防永久黑屏", contract.shouldReleaseHandoffCurtain(invalidStart, false, 100L))
        assertEquals(0f, contract.computeHandoffCurtainAlpha(invalidStart, 100L), 1e-6f)

        val invertedBounds = LensSwitchHandoffState(
            phase = LensSwitchHandoffPhase.SWITCHING_CURTAIN,
            targetLensId = "dual_back",
            startedAtMs = 2_000L,
            minCurtainMs = -50L,
            maxCurtainTimeoutMs = -10L,
        )
        assertTrue(
            "负值越界配置应被安全钳位并兜底释放",
            contract.shouldReleaseHandoffCurtain(invertedBounds, isStreamStreaming = false, nowMs = 2_000L),
        )
        assertEquals(0f, contract.computeHandoffCurtainAlpha(invertedBounds, nowMs = 2_000L), 1e-6f)
    }

    @Test
    fun cameraHardwareSessionHandoffLifecycleTransitionsWorkOnJvm() {
        val session = CameraHardwareSession(initialHasPermission = true)
        assertEquals(LensSwitchHandoffPhase.LIVE, session.handoffState.phase)

        session.beginLensSwitchHandoff(targetLensId = "single_front", nowMs = 1_000L)
        assertEquals(LensSwitchHandoffPhase.SWITCHING_CURTAIN, session.handoffState.phase)
        assertFalse(session.isPreviewStreaming)

        // 50ms 收到 STREAMING：尚在最小稳定窗内，维持 SWITCHING_CURTAIN
        session.onPreviewStreamStateChanged(PreviewView.StreamState.STREAMING, nowMs = 1_050L)
        assertTrue(session.isPreviewStreaming)
        assertEquals(LensSwitchHandoffPhase.SWITCHING_CURTAIN, session.handoffState.phase)
        assertFalse(session.evaluateHandoffCurtainRelease(nowMs = 1_080L))

        // 满 110ms 后评估释放：进入 FIRST_FRAME_LOCKED
        assertTrue(session.evaluateHandoffCurtainRelease(nowMs = 1_110L))
        assertEquals(LensSwitchHandoffPhase.FIRST_FRAME_LOCKED, session.handoffState.phase)

        // 弹簧揭幕完成后归位 LIVE
        session.settleHandoffToLive()
        assertEquals(LensSwitchHandoffPhase.LIVE, session.handoffState.phase)
    }

    @Test
    fun staticSourceWiringAndRedlinesAuditPasses() {
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraWarmupAndHandoffContract.kt").readText()
        val sessionSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt").readText()
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()

        // 1. 源码接线校验
        assertTrue(
            "CameraHardwareSession.kt 必须接入 CameraWarmupAndHandoffContract",
            sessionSrc.contains("CameraWarmupAndHandoffContract.shouldTriggerPrewarm(") &&
                sessionSrc.contains("CameraWarmupAndHandoffContract.shouldReleaseHandoffCurtain("),
        )
        assertTrue(
            "CameraHardwareSession.kt 必须保持 CameraBindingGenerationGuard 与 runSuspendCatching 契约",
            sessionSrc.contains("CameraBindingGenerationGuard") &&
                sessionSrc.contains("runSuspendCatching"),
        )
        assertTrue(
            "MainActivity.kt 必须接入空闲预热与顶部下拉意图预触发",
            mainActivitySrc.contains("CameraWarmupAndHandoffContract.shouldTriggerGestureIntentPrewarm(") &&
                mainActivitySrc.contains("cameraSession.prewarmProviderAsync("),
        )
        assertTrue(
            "DualFormCameraHost.kt 必须监听 previewStreamState 并接入 CameraWarmupAndHandoffContract",
            hostSrc.contains("previewStreamState") &&
                hostSrc.contains("CameraWarmupAndHandoffContract.computeHandoffCurtainAlpha(") &&
                hostSrc.contains("session.evaluateHandoffCurtainRelease("),
        )

        // 2. 全量红线守卫：严禁 fadeIn(/fadeOut(/Crossfade( 与 GlobalScope
        val forbiddenTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(", "GlobalScope")
        val auditedFiles = listOf(
            "CameraWarmupAndHandoffContract.kt" to contractSrc,
            "CameraHardwareSession.kt" to sessionSrc,
            "MainActivity.kt" to mainActivitySrc,
            "DualFormCameraHost.kt" to hostSrc,
        )
        for ((name, src) in auditedFiles) {
            for (token in forbiddenTokens) {
                assertFalse("$name 严禁包含禁用符号 $token", src.contains(token))
            }
        }
    }

    @Test
    fun picoToProMorphNeverTriggersHandoffCurtainOrOffscreenRenderEffectAndSharesSinglePreviewView() {
        val contract = CameraWarmupAndHandoffContract
        // 1. Pico ↔ Pro 形态切换期间绝不触发黑屏光学快门帘
        assertFalse(
            "Pico -> Pro 切换期间严禁拉起黑屏光学快门帘",
            contract.shouldTriggerModeSwitchHandoffCurtain(
                isSwitchingBetweenPicoAndPro = true,
                isPreviewStreaming = false,
                isSharedSurfaceBound = true,
                hasCameraPermission = true,
            ),
        )
        assertFalse(
            "已处于 STREAMING 实时流态时严禁拉起黑屏光学快门帘",
            contract.shouldTriggerModeSwitchHandoffCurtain(
                isSwitchingBetweenPicoAndPro = false,
                isPreviewStreaming = true,
                isSharedSurfaceBound = true,
                hasCameraPermission = true,
            ),
        )
        assertTrue(
            "冷启动从关闭态进入且尚未 STREAMING/未绑定时允许启用光学快门帘",
            contract.shouldTriggerModeSwitchHandoffCurtain(
                isSwitchingBetweenPicoAndPro = false,
                isPreviewStreaming = false,
                isSharedSurfaceBound = false,
                hasCameraPermission = true,
            ),
        )

        // 2. Pico ↔ Pro 活流变形阶段（openP >= 0.92f 且 morphP > 0）严禁挂载离屏 OpticalLensTransitionShader
        for (morphP in listOf(0.05f, 0.25f, 0.5f, 0.75f, 0.95f, 1.0f)) {
            assertFalse(
                "Pico -> Pro 活流变形(morphP=$morphP)严禁触发离屏 RenderEffect 防止闪屏",
                contract.shouldApplyMorphOpticalRenderEffect(picoOpenProgress = 1.0f, proExpandProgress = morphP),
            )
        }
        assertFalse(
            "画廊上滑拉起 Pico 过程同样禁用离屏 RenderEffect，杜绝八角形裁切与模糊闪烁",
            contract.shouldApplyMorphOpticalRenderEffect(picoOpenProgress = 0.5f, proExpandProgress = 0f),
        )

        // 3. 静态架构审计：DualFormCameraHost 必须仅存在单一共享主 PreviewView 构造，并接入形态切换零黑幕守卫
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        val previewViewFactoryCount = Regex("PreviewView\\(ctx\\)").findAll(hostSrc).count()
        assertEquals(
            "DualFormCameraHost 必须让 Pico 与 Pro 共享唯一持久化的主 PreviewView 实例（绝不双分支重建）",
            1,
            previewViewFactoryCount,
        )
        assertTrue(
            "DualFormCameraHost 必须接入 shouldTriggerModeSwitchHandoffCurtain 防止 Pico->Pro 黑屏遮幕",
            hostSrc.contains("CameraWarmupAndHandoffContract.shouldTriggerModeSwitchHandoffCurtain("),
        )
        assertTrue(
            "DualFormCameraHost 必须接入 shouldApplyMorphOpticalRenderEffect 防止 Pico->Pro 离屏 RenderEffect 闪烁",
            hostSrc.contains("CameraWarmupAndHandoffContract.shouldApplyMorphOpticalRenderEffect("),
        )
    }
}

package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 第 88 轮（双摄副镜头取景层 `DualCameraViewfinderOverlay.kt` 消灭待机态 60fps 无限重组、
 * PiP 拖拽缩放与 3D 倾角下沉至 `graphicsLayer` 延迟读值，并补齐减弱动效 `snap()` 与静态高亮闭环）单测：
 * 1. 源码静态契约断言：验证不再残留 `by infiniteTransition.animateFloat(` 以及
 *    `dragScale` / `animatedTiltXDeg` / `animatedTiltYDeg` 的组合期 `by animateFloatAsState`；
 *    验证条件门控 `if (isCapturingStageTwo && !resolvedReducedMotion)`、`snap()` 与
 *    `ReducedMotionAdaptationSpec` 接入、零新增 Compose 绘制画布与零禁用淡入淡出转场；
 * 2. 待机 30 帧 `@ 60fps` 零重组实测：渲染 `DualSecondaryPreviewContent(isCapturingStageTwo = false)`
 *    并连续推进 30 帧（`16ms/帧`），实测宿主与副镜头容器均为严格 0 次额外重组；
 * 3. 二段合拍呼吸态 20 帧零重组 + 减弱动效静态高亮实测：`isCapturingStageTwo = true, isReducedMotion = false`
 *    推进 20 帧严格 0 次额外重组且琥珀呼吸透明度平滑变化；`isCapturingStageTwo = true, isReducedMotion = true`
 *    下停用无限动画并恒定绘制静态高亮 `0.78f`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round88DualCameraOverlayZeroRecompAndReducedMotionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    private fun pumpDraw(view: View?) {
        val target = view ?: return
        composeRule.runOnIdle {
            val w = target.width.coerceAtLeast(1)
            val h = target.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                target.draw(AndroidCanvas(bmp))
            } finally {
                bmp.recycle()
            }
        }
    }

    @Test
    fun sourceContractVerifiesZeroIdleInfiniteRecompDeferredPipTransformsAndReducedMotion() {
        val src = readSource("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt")

        // 1. 不得残留组合期 by infiniteTransition.animateFloat( 委托
        val infiniteDelegateRegex = Regex("""by\s+infiniteTransition\.animateFloat\s*\(""")
        assertFalse(
            "DualCameraViewfinderOverlay.kt 不得残留 by infiniteTransition.animateFloat(",
            infiniteDelegateRegex.containsMatchIn(src),
        )

        // 2. 不得残留 dragScale / animatedTiltXDeg / animatedTiltYDeg 的组合期 by animateFloatAsState 委托
        val forbiddenPipDelegates = listOf("dragScale", "animatedTiltXDeg", "animatedTiltYDeg")
        for (name in forbiddenPipDelegates) {
            val regex = Regex("""\b$name\s+by\s+animateFloatAsState\s*\(""")
            assertFalse(
                "DualCameraViewfinderOverlay.kt 不得残留 $name by animateFloatAsState(",
                regex.containsMatchIn(src),
            )
        }

        // 3. 验证 DualSecondaryPreviewContent 条件门控 + 延迟绘制 + 静态高亮 0.78f
        assertTrue(
            "DualSecondaryPreviewContent 须提供条件门控 if (isCapturingStageTwo && !resolvedReducedMotion)",
            src.contains("if (isCapturingStageTwo && !resolvedReducedMotion)"),
        )
        assertTrue(
            "DualSecondaryPreviewContent 须持有可空 val stageTwoPulseState: State<Float>?",
            src.contains("val stageTwoPulseState: State<Float>? = if (isCapturingStageTwo && !resolvedReducedMotion)"),
        )
        assertTrue(
            "DualSecondaryPreviewContent 须通过 Modifier.drawBehind 延迟读取 stageTwoPulseState?.value",
            src.contains(".drawBehind {") && src.contains("stageTwoPulseState?.value"),
        )
        assertTrue(
            "DualSecondaryPreviewContent 在减弱动效下须恒定绘制静态高亮 0.78f",
            src.contains("0.78f"),
        )

        // 4. 验证 PiP 拖拽缩放与 3D 倾角升级为 State<Float> 并在 graphicsLayer 内延迟读值
        assertTrue(
            "DualSecondaryPipWindow 须定义 dragScaleState: State<Float> = animateFloatAsState(",
            src.contains("val dragScaleState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualSecondaryPipWindow 须定义 animatedTiltXDegState: State<Float> = animateFloatAsState(",
            src.contains("val animatedTiltXDegState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualSecondaryPipWindow 须定义 animatedTiltYDegState: State<Float> = animateFloatAsState(",
            src.contains("val animatedTiltYDegState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualSecondaryPipWindow 须在 graphicsLayer 内延迟读取 dragScaleState.value / animatedTiltXDegState.value / animatedTiltYDegState.value",
            src.contains("dragScaleState.value") &&
                src.contains("animatedTiltXDegState.value") &&
                src.contains("animatedTiltYDegState.value"),
        )

        // 5. 验证 ReducedMotionAdaptationSpec 接入、向后兼容参数与 3 处 snap()
        assertTrue(
            "DualCameraViewfinderOverlay.kt 须接入 Settings.Global.ANIMATOR_DURATION_SCALE 与 ReducedMotionAdaptationSpec",
            src.contains("Settings.Global.ANIMATOR_DURATION_SCALE") &&
                src.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy(") &&
                src.contains("ReducedMotionAdaptationSpec.DEFAULT_DURATION_SCALE"),
        )
        val previewFnStart = src.indexOf("internal fun DualSecondaryPreviewContent(")
        val pipFnStart = src.indexOf("internal fun DualSecondaryPipWindow(")
        val splitFnStart = src.indexOf("internal fun DualSplitDividerSwapButton(")
        assertTrue("应定位到 DualSecondaryPreviewContent 与 DualSecondaryPipWindow 定义", previewFnStart > 0 && pipFnStart > previewFnStart && splitFnStart > pipFnStart)

        val previewFnSrc = src.substring(previewFnStart, pipFnStart)
        val pipFnSrc = src.substring(pipFnStart, splitFnStart)
        assertTrue(
            "DualSecondaryPreviewContent 须向后兼容新增可选参数 isReducedMotion: Boolean? = null",
            previewFnSrc.contains("isReducedMotion: Boolean? = null"),
        )
        assertTrue(
            "DualSecondaryPipWindow 须向后兼容新增可选参数 isReducedMotion: Boolean? = null",
            pipFnSrc.contains("isReducedMotion: Boolean? = null"),
        )
        val pipSnapCount = Regex("""\bsnap\s*\(\s*\)""").findAll(pipFnSrc).count()
        assertTrue(
            "DualSecondaryPipWindow 至少须为 dragScale/animatedTiltXDeg/animatedTiltYDeg 提供 3 处 snap()，当前为 $pipSnapCount 处",
            pipSnapCount >= 3,
        )

        // 6. 工程红线：零新增 Compose 绘制画布（维持原有 4 处不变）、零 fadeIn/fadeOut/Crossfade
        val canvasToken = "Can" + "vas("
        val canvasCount = Regex(Regex.escape(canvasToken)).findAll(src).count()
        assertEquals(
            "DualCameraViewfinderOverlay.kt 严禁新增 Compose 绘制画布，应维持原有 4 处不变，当前为 $canvasCount 处",
            4,
            canvasCount,
        )
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用淡入转场", src.contains(forbiddenFadeIn))
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用淡出转场", src.contains(forbiddenFadeOut))
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用交叉淡入淡出", src.contains(forbiddenCrossfade))
    }

    @Test
    fun idleSecondaryPreviewHasZeroRecompositionAcrossThirtySixtyFpsFrames() {
        var hostComposeCount = 0
        var previewComposeCount = 0
        var hostView: View? = null
        val sampledPulseAlphas = mutableListOf<Float>()

        dualOverlayComposeProbe = { tag ->
            if (tag == "dualSecondaryPreview") previewComposeCount += 1
        }
        dualOverlayStageTwoPulseProbe = { alpha ->
            sampledPulseAlphas += alpha
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostComposeCount += 1
                hostView = LocalView.current
                LifeCameraTheme {
                    DualSecondaryPreviewContent(
                        captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                        fallbackBitmap = null,
                        isCapturingStageTwo = false,
                        showSyncLabel = true,
                        onSecondaryPreviewReady = {},
                        modifier = Modifier.size(width = 140.dp, height = 180.dp),
                        isReducedMotion = false,
                    )
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineHostCount = hostComposeCount
            val baselinePreviewCount = previewComposeCount
            assertTrue(
                "首帧渲染后宿主与副镜头容器应至少完成 1 次组合",
                baselineHostCount >= 1 && baselinePreviewCount >= 1,
            )

            // 日常待机取景态连续推进 30 帧（16ms/帧，约 480ms @ 60fps），宿主与副镜头容器均须严格 0 次额外重组
            repeat(30) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }

            assertEquals(
                "待机态 30 帧 @ 60fps 期间，宿主须严格保持 0 次额外重组",
                baselineHostCount,
                hostComposeCount,
            )
            assertEquals(
                "待机态 30 帧 @ 60fps 期间，DualSecondaryPreviewContent 须严格保持 0 次额外重组",
                baselinePreviewCount,
                previewComposeCount,
            )
            assertTrue(
                "待机态不应绘制二段合拍脉冲层",
                sampledPulseAlphas.isEmpty(),
            )
        } finally {
            dualOverlayComposeProbe = null
            dualOverlayStageTwoPulseProbe = null
        }
    }

    @Test
    fun stageTwoBreathingHasZeroRecompositionAndSmoothPulseAcrossTwentyFrames() {
        var hostComposeCount = 0
        var previewComposeCount = 0
        var hostView: View? = null
        val sampledPulseAlphas = mutableListOf<Float>()

        dualOverlayComposeProbe = { tag ->
            if (tag == "dualSecondaryPreview") previewComposeCount += 1
        }
        dualOverlayStageTwoPulseProbe = { alpha ->
            sampledPulseAlphas += alpha
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostComposeCount += 1
                hostView = LocalView.current
                LifeCameraTheme {
                    DualSecondaryPreviewContent(
                        captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                        fallbackBitmap = null,
                        isCapturingStageTwo = true,
                        showSyncLabel = true,
                        onSecondaryPreviewReady = {},
                        modifier = Modifier.size(width = 140.dp, height = 180.dp),
                        isReducedMotion = false,
                    )
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineHostCount = hostComposeCount
            val baselinePreviewCount = previewComposeCount
            assertTrue(
                "二段合拍首帧渲染后宿主与副镜头容器应至少完成 1 次组合",
                baselineHostCount >= 1 && baselinePreviewCount >= 1,
            )

            // 连续推进 20 帧（16ms/帧，320ms），验证严格 0 次额外重组且琥珀呼吸透明度平滑演进
            sampledPulseAlphas.clear()
            repeat(20) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }

            assertEquals(
                "二段合拍呼吸态 20 帧期间，宿主须严格保持 0 次额外重组",
                baselineHostCount,
                hostComposeCount,
            )
            assertEquals(
                "二段合拍呼吸态 20 帧期间，DualSecondaryPreviewContent 须严格保持 0 次额外重组",
                baselinePreviewCount,
                previewComposeCount,
            )
            assertTrue(
                "20 帧绘制期间应采样到琥珀脉冲透明度帧数据，实际采样数=${sampledPulseAlphas.size}",
                sampledPulseAlphas.size >= 20,
            )
            val minPulse = sampledPulseAlphas.minOrNull() ?: 0f
            val maxPulse = sampledPulseAlphas.maxOrNull() ?: 0f
            assertTrue(
                "二段合拍呼吸透明度应在 [0.35f, 1.0f] 区间内平滑演进，实际 min=$minPulse, max=$maxPulse, samples=$sampledPulseAlphas",
                minPulse >= 0.34f && maxPulse <= 1.01f && (maxPulse - minPulse) > 0.20f,
            )
        } finally {
            dualOverlayComposeProbe = null
            dualOverlayStageTwoPulseProbe = null
        }
    }

    @Test
    fun stageTwoReducedMotionDisablesInfiniteAnimationAndDrawsConstantStaticHighlight() {
        var hostComposeCount = 0
        var previewComposeCount = 0
        var hostView: View? = null
        val sampledPulseAlphas = mutableListOf<Float>()

        dualOverlayComposeProbe = { tag ->
            if (tag == "dualSecondaryPreview") previewComposeCount += 1
        }
        dualOverlayStageTwoPulseProbe = { alpha ->
            sampledPulseAlphas += alpha
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostComposeCount += 1
                hostView = LocalView.current
                LifeCameraTheme {
                    DualSecondaryPreviewContent(
                        captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                        fallbackBitmap = null,
                        isCapturingStageTwo = true,
                        showSyncLabel = true,
                        onSecondaryPreviewReady = {},
                        modifier = Modifier.size(width = 140.dp, height = 180.dp),
                        isReducedMotion = true,
                    )
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineHostCount = hostComposeCount
            val baselinePreviewCount = previewComposeCount
            assertTrue(
                "减弱动效二段合拍首帧渲染后宿主与副镜头容器应至少完成 1 次组合",
                baselineHostCount >= 1 && baselinePreviewCount >= 1,
            )

            sampledPulseAlphas.clear()
            repeat(20) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }

            assertEquals(
                "减弱动效二段合拍 20 帧期间，宿主须严格保持 0 次额外重组",
                baselineHostCount,
                hostComposeCount,
            )
            assertEquals(
                "减弱动效二段合拍 20 帧期间，DualSecondaryPreviewContent 须严格保持 0 次额外重组",
                baselinePreviewCount,
                previewComposeCount,
            )
            assertTrue(
                "减弱动效二段合拍应采样到静态高亮绘制帧数据",
                sampledPulseAlphas.size >= 20,
            )
            for (alpha in sampledPulseAlphas) {
                assertEquals(
                    "减弱动效下二段合拍须恒定绘制静态高亮 0.78f",
                    0.78f,
                    alpha,
                    0.0001f,
                )
            }
        } finally {
            dualOverlayComposeProbe = null
            dualOverlayStageTwoPulseProbe = null
        }
    }
}

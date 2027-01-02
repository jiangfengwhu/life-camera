package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.shaders.AgslRuntimeGuard
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * R113/130 双摄画中画副窗 AGSL 光学镜片着色器、首次轻量可发现微提示与去假镜像占位测试套件：
 * 1. AGSL 着色器与源码静态契约守卫（API 33 守卫、低版本优雅降级、零偏导、零组合期委托、零新增 Canvas、去假镜像）；
 * 2. 纯 Kotlin 契约单测（陀螺仪高光角演进、减弱动效与热降级严格锁定 0°、NaN/Infinity 防御、微提示安全区锚定防遮挡）；
 * 3. Robolectric 运行时实测（60fps AGSL 零重组、减弱动效锁定 0°、2.8 秒自动收起与持久化、交互一次即刻收起、副摄预热中暗房微磨砂占位）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round113DualPipAgslLensAndHintTest {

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

    private fun readOverlaySource(): String {
        val file = File(resolveAppRoot(), "src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt")
        assertTrue("Expected overlay source to exist: ${file.absolutePath}", file.isFile)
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
    fun agslShaderSourceAndOverlayStaticRedlinesHold() {
        // 1. AGSL 着色器源码规范与 API 33 降级守卫
        assertTrue(
            "DualPipSapphireLensShader.SOURCE 须满足 AgslRuntimeGuard 生产契约",
            AgslRuntimeGuard.isValidAgslSource(DualPipSapphireLensShader.SOURCE),
        )
        assertFalse(
            "DualPipSapphireLensShader.SOURCE 严禁包含 fwidth",
            DualPipSapphireLensShader.SOURCE.contains("fw" + "idth"),
        )
        assertTrue(
            "DualPipSapphireLensShader.SOURCE 须包含 0.018 TPDF 防色带抖动与 uHighlightAngleRad",
            DualPipSapphireLensShader.SOURCE.contains("0.018") &&
                DualPipSapphireLensShader.SOURCE.contains("uHighlightAngleRad"),
        )
        assertFalse("API 32 不应启用 AGSL", DualPipSapphireLensShader.isAgslSupported(sdkInt = 32))
        assertTrue("API 33+ 应启用 AGSL", DualPipSapphireLensShader.isAgslSupported(sdkInt = 33))
        assertNull("API 32 创建 RuntimeShader 须优雅回退 null", DualPipSapphireLensShader.createRuntimeShaderOrNull(sdkInt = 32))

        // 2. DualCameraViewfinderOverlay.kt 红线：零假镜像 scaleX = -1f、零 by animate*AsState、精确 4 处 Canvas(、零 fadeIn/fadeOut/Crossfade
        val src = readOverlaySource()
        assertFalse(
            "DualCameraViewfinderOverlay.kt 须彻底清理预览层水平假镜像 scaleX = -1f",
            src.contains("scaleX = -1f"),
        )
        val animateAsStateDelegateRegex = Regex("""\bby\s+animate(Float|Dp|Color|Int|Offset)AsState\s*\(""")
        assertEquals(
            "DualCameraViewfinderOverlay.kt 全文件 by animate*AsState 须严格保持 0 处",
            0,
            animateAsStateDelegateRegex.findAll(src).count(),
        )
        val canvasToken = "Can" + "vas("
        assertEquals(
            "DualCameraViewfinderOverlay.kt 全文件 Canvas( 须严格保持 4 处（零新增）",
            4,
            Regex(Regex.escape(canvasToken)).findAll(src).count(),
        )
        assertFalse("严禁 fadeIn(", src.contains("fade" + "In("))
        assertFalse("严禁 fadeOut(", src.contains("fade" + "Out("))
        assertFalse("严禁 Crossfade(", src.contains("Cross" + "fade("))
    }

    @Test
    fun pureKotlinLensUniformsAndHintPlacementContractsHold() {
        // 1. 正常陀螺仪倾角应驱动高光角在 [-36°, +36°] 内平滑变化
        val tiltPos = DualPipAgslLensContract.computeLensUniforms(
            gyroTiltX = 0.8f,
            gyroTiltY = -0.6f,
            dragLiftProgress = 0.5f,
            isReducedMotion = false,
        )
        val tiltNeg = DualPipAgslLensContract.computeLensUniforms(
            gyroTiltX = -0.8f,
            gyroTiltY = 0.6f,
            dragLiftProgress = 0.5f,
            isReducedMotion = false,
        )
        assertTrue("正倾角高光角应 > 0°", tiltPos.highlightAngleDeg > 10f)
        assertTrue("负倾角高光角应 < 0°", tiltNeg.highlightAngleDeg < -10f)
        assertTrue(
            "高光角须限制在 [-36°, 36°]",
            abs(tiltPos.highlightAngleDeg) <= DualPipAgslLensContract.MAX_GYRO_HIGHLIGHT_ANGLE_DEG &&
                abs(tiltNeg.highlightAngleDeg) <= DualPipAgslLensContract.MAX_GYRO_HIGHLIGHT_ANGLE_DEG,
        )
        assertFalse("正常态不应被静态锁定", tiltPos.isStaticLocked)

        // 2. 减弱动效与热降级严格锁定静态高光角 0°
        val reduced = DualPipAgslLensContract.computeLensUniforms(
            gyroTiltX = 0.95f,
            gyroTiltY = -0.95f,
            dragLiftProgress = 1f,
            isReducedMotion = true,
        )
        assertEquals("减弱动效必须锁定静态高光角 0°", 0f, reduced.highlightAngleDeg, 0.0001f)
        assertEquals("减弱动效弧度须为 0f", 0f, reduced.highlightAngleRad, 0.0001f)
        assertTrue("减弱动效须标记 isStaticLocked", reduced.isStaticLocked)

        val thermal = DualPipAgslLensContract.computeLensUniforms(
            gyroTiltX = 0.95f,
            gyroTiltY = -0.95f,
            isThermalGuard = true,
        )
        assertEquals("热降级必须锁定静态高光角 0°", 0f, thermal.highlightAngleDeg, 0.0001f)
        assertTrue("热降级须标记 isStaticLocked", thermal.isStaticLocked)

        // 3. NaN / Infinity 输入安全防御
        val nonFinite = DualPipAgslLensContract.computeLensUniforms(
            gyroTiltX = Float.NaN,
            gyroTiltY = Float.POSITIVE_INFINITY,
            dragLiftProgress = Float.NEGATIVE_INFINITY,
        )
        assertTrue("NaN/Infinity 输入后所有 uniform 须有限", nonFinite.highlightAngleDeg.isFinite() && nonFinite.glintAlpha.isFinite())

        // 4. 微提示安全区防遮挡位置计算：上角副窗放下方、下角副窗放上方，且均不与副窗重叠
        val topCornerPlacement = DualPipHintContract.computeHintPlacement(
            pipLeftPx = 220f,
            pipTopPx = 60f,
            pipWidthPx = 120f,
            pipHeightPx = 150f,
            hintWidthPx = 200f,
            hintHeightPx = 28f,
            containerWidthPx = 360f,
            containerHeightPx = 640f,
            safeTopPx = 52f,
            safeBottomPx = 86f,
            safeSidePx = 12f,
            gapPx = 8f,
        )
        assertTrue("上角副窗微提示应位于副窗下方", topCornerPlacement.placedBelowPip)
        assertTrue("上角副窗微提示应与副窗保持至少 gap 间距", topCornerPlacement.topPx >= 60f + 150f + 8f - 0.1f)
        assertTrue("微提示左侧须不越出安全边距", topCornerPlacement.leftPx >= 12f)
        assertTrue("微提示右侧须不越出安全边距", topCornerPlacement.leftPx + 200f <= 360f - 12f + 0.1f)

        val bottomCornerPlacement = DualPipHintContract.computeHintPlacement(
            pipLeftPx = 220f,
            pipTopPx = 400f,
            pipWidthPx = 120f,
            pipHeightPx = 150f,
            hintWidthPx = 200f,
            hintHeightPx = 28f,
            containerWidthPx = 360f,
            containerHeightPx = 640f,
            safeTopPx = 52f,
            safeBottomPx = 86f,
            safeSidePx = 12f,
            gapPx = 8f,
        )
        assertFalse("下角副窗微提示应位于副窗上方", bottomCornerPlacement.placedBelowPip)
        assertTrue("下角副窗微提示底边须位于副窗顶边之上", bottomCornerPlacement.topPx + 28f <= 400f - 8f + 0.1f)
    }

    @Test
    fun agslLensUpdatesDeferredWithZeroRecompAndLocksZeroDegInReducedMotion() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        DualPipDiscoverabilityHintStore.clearForTests(appContext)
        val tactile = TactileEngine(appContext)

        var gyroX by mutableFloatStateOf(-0.8f)
        var gyroY by mutableFloatStateOf(0.5f)
        var reducedMotion by mutableStateOf(false)
        var pipComposeCount = 0
        var hostView: View? = null
        val sampledAngles = mutableListOf<Float>()

        dualOverlayComposeProbe = { tag ->
            if (tag == "dualSecondaryPipWindow") pipComposeCount += 1
        }
        dualOverlayPipAgslLensProbe = { angleDeg, _, _ ->
            sampledAngles += angleDeg
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostView = LocalView.current
                val density = LocalDensity.current
                LifeCameraTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        DualSecondaryPipWindow(
                            shape = DualLayoutShape.SQUIRCLE,
                            anchor = PipAnchor.TOP_END,
                            captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                            fallbackBitmap = null,
                            isCapturingStageTwo = false,
                            swapGeneration = 0,
                            showSyncLabel = true,
                            containerWidthPx = with(density) { 360.dp.toPx() },
                            containerHeightPx = with(density) { 640.dp.toPx() },
                            safeTopPx = with(density) { 52.dp.toPx() },
                            safeBottomPx = with(density) { 86.dp.toPx() },
                            safeSidePx = with(density) { 12.dp.toPx() },
                            tactile = tactile,
                            onSecondaryPreviewReady = {},
                            onSwapPrimarySecondary = {},
                            onCycleLayoutShape = {},
                            onAnchorCommitted = {},
                            onPipBoundsInRootChanged = {},
                            gyroTiltXProvider = { gyroX },
                            gyroTiltYProvider = { gyroY },
                            isReducedMotion = reducedMotion,
                            showFirstUseHintOverride = false,
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baseline = pipComposeCount
            sampledAngles.clear()

            for (i in 1..16) {
                val t = i / 16f
                composeRule.runOnIdle {
                    Snapshot.withMutableSnapshot {
                        gyroX = -0.8f + 1.6f * t
                        gyroY = 0.5f - 1.0f * t
                    }
                }
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }

            assertEquals("AGSL 陀螺仪高光角更新期间 DualSecondaryPipWindow 额外重组须为 0", baseline, pipComposeCount)
            val angleSpan = (sampledAngles.maxOrNull() ?: 0f) - (sampledAngles.minOrNull() ?: 0f)
            assertTrue("陀螺仪倾角变化期间高光角应平滑演进，实际 span=$angleSpan, samples=$sampledAngles", angleSpan > 20f)

            // 切换减弱动效，验证高光角恒定锁定 0°
            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot {
                    reducedMotion = true
                    gyroX = 0.9f
                    gyroY = -0.8f
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            sampledAngles.clear()
            repeat(5) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }
            assertTrue("减弱动效应采样到 AGSL 高光角探针", sampledAngles.isNotEmpty())
            assertTrue(
                "减弱动效下高光角须严格锁定 0°，实际=$sampledAngles",
                sampledAngles.all { abs(it) < 0.0001f },
            )
        } finally {
            dualOverlayComposeProbe = null
            dualOverlayPipAgslLensProbe = null
        }
    }

    @Test
    fun firstUseHintAutoDismissesAfter2800msAndPersistsSeenFlag() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        DualPipDiscoverabilityHintStore.clearForTests(appContext)
        assertFalse("初始不应存在已阅标记", DualPipDiscoverabilityHintStore.hasSeenHint(appContext))
        val tactile = TactileEngine(appContext)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val density = LocalDensity.current
            LifeCameraTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    DualSecondaryPipWindow(
                        shape = DualLayoutShape.CIRCLE,
                        anchor = PipAnchor.TOP_END,
                        captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                        fallbackBitmap = null,
                        isCapturingStageTwo = false,
                        swapGeneration = 0,
                        showSyncLabel = true,
                        containerWidthPx = with(density) { 360.dp.toPx() },
                        containerHeightPx = with(density) { 640.dp.toPx() },
                        safeTopPx = with(density) { 52.dp.toPx() },
                        safeBottomPx = with(density) { 86.dp.toPx() },
                        safeSidePx = with(density) { 12.dp.toPx() },
                        tactile = tactile,
                        onSecondaryPreviewReady = {},
                        onSwapPrimarySecondary = {},
                        onCycleLayoutShape = {},
                        onAnchorCommitted = {},
                        onPipBoundsInRootChanged = {},
                        isReducedMotion = true,
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(DualPipHintContract.HINT_TEXT).assertCountEquals(1)
        assertFalse("2.8 秒前不应提前写入已阅标记", DualPipDiscoverabilityHintStore.hasSeenHint(appContext))

        // 推进至超过 2800ms，微提示自动收起并持久化
        composeRule.mainClock.advanceTimeBy(DualPipHintContract.AUTO_DISMISS_DELAY_MS + 120L)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(DualPipHintContract.HINT_TEXT).assertCountEquals(0)
        assertTrue("2.8 秒后须持久化已阅标记", DualPipDiscoverabilityHintStore.hasSeenHint(appContext))
    }

    @Test
    fun firstUseHintDismissesImmediatelyOnPipInteractionAndPreviewShowsWarmupPlaceholder() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        DualPipDiscoverabilityHintStore.clearForTests(appContext)
        val tactile = TactileEngine(appContext)
        val fakePrimaryBitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.MAGENTA)
        }
        var swapCount = 0

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                val density = LocalDensity.current
                LifeCameraTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        DualSecondaryPipWindow(
                            shape = DualLayoutShape.SQUIRCLE,
                            anchor = PipAnchor.TOP_END,
                            captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                            fallbackBitmap = fakePrimaryBitmap,
                            isCapturingStageTwo = false,
                            swapGeneration = 0,
                            showSyncLabel = true,
                            containerWidthPx = with(density) { 360.dp.toPx() },
                            containerHeightPx = with(density) { 640.dp.toPx() },
                            safeTopPx = with(density) { 52.dp.toPx() },
                            safeBottomPx = with(density) { 86.dp.toPx() },
                            safeSidePx = with(density) { 12.dp.toPx() },
                            tactile = tactile,
                            onSecondaryPreviewReady = {},
                            onSwapPrimarySecondary = { swapCount += 1 },
                            onCycleLayoutShape = {},
                            onAnchorCommitted = {},
                            onPipBoundsInRootChanged = {},
                            modifier = Modifier.testTag("pip_interactive_r113"),
                            isReducedMotion = true,
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()

            // 1. 即使传入非空 fallbackBitmap，预览层仍展示柔和「副摄预热中」占位（绝不假镜像）
            composeRule.onAllNodesWithText("副摄预热中").assertCountEquals(1)
            // 2. 首次进入展示微提示
            composeRule.onAllNodesWithText(DualPipHintContract.HINT_TEXT).assertCountEquals(1)

            // 3. 交互一次（点击副窗互换），越过双击判别窗口后微提示立即收起并持久化已阅标记
            composeRule.onNodeWithTag("pip_interactive_r113").performClick()
            composeRule.mainClock.advanceTimeBy(450L)
            composeRule.waitForIdle()
            assertEquals("点击副窗应触发主副互换回调", 1, swapCount)
            composeRule.onAllNodesWithText(DualPipHintContract.HINT_TEXT).assertCountEquals(0)
            assertTrue("交互一次后须持久化已阅标记", DualPipDiscoverabilityHintStore.hasSeenHint(appContext))
        } finally {
            fakePrimaryBitmap.recycle()
        }
    }
}

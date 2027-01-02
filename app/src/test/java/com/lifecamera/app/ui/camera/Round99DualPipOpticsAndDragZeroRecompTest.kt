package com.lifecamera.app.ui.camera

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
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
import kotlin.math.abs

/**
 * 第 99 轮（双摄画中画五形态变形、拖拽抬升阴影与陀螺仪光学零重组下沉及全链路减弱动效闭环）单测：
 * 1. 静态契约守卫：断言 `DualCameraViewfinderOverlay.kt` 全文件 `by animate(Float|Dp|Color|Int|Offset)AsState`
 *    与 `by .*animateFloat(` 严格为 `0` 处；组合期不再直接调用 `gyroTiltXProvider()` / `gyroTiltYProvider()`；
 *    全文件 `Canvas(` 数量精确维持 `4` 处，且零 `fadeIn(` / `fadeOut(` / `Crossfade(`；
 * 2. 60fps 陀螺仪高频刷新与拖拽浮起零重组实测：使用 Robolectric `mainClock` 按 16ms 步进推进 20 帧（320ms），
 *    期间持续更新 `gyroTiltX`/`gyroTiltY` 与拖拽浮起状态，验证 `DualSecondaryPipWindow` 组合计数额外增量为 `0`，
 *    且合成层阴影高度与绘制层光学反射探针平滑演进；并验证形态切换 20 帧零重组；
 * 3. 减弱动效全链路 `snap()` / `snapTo()` 收敛实测：验证 `isReducedMotion = true` 时，形态切换、主副互换
 *    （`swapGeneration` 递增）与锚点切换首帧即刻落位目标尺寸/坐标，且陀螺仪输入收敛为 `0f` 无晃动。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w412dp-h915dp-420dpi",
    application = Application::class,
)
class Round99DualPipOpticsAndDragZeroRecompTest {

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
    fun staticContractVerifiesZeroAnimateDelegatesDeferredGyroOpticsAndRedlines() {
        val src = readSource("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt")

        // 1. 全文件 by animate(Float|Dp|Color|Int|Offset)AsState 与 by .*animateFloat( 必须严格为 0 处
        val animateAsStateDelegateRegex = Regex("""\bby\s+animate(Float|Dp|Color|Int|Offset)AsState\s*\(""")
        val animateAsStateMatches = animateAsStateDelegateRegex.findAll(src).map { it.value }.toList()
        assertEquals(
            "DualCameraViewfinderOverlay.kt 全文件 by animate*AsState 必须严格清零，当前残留=$animateAsStateMatches",
            0,
            animateAsStateMatches.size,
        )

        val animateFloatDelegateRegex = Regex("""\bby\s+[^\n]*animateFloat\s*\(""")
        val animateFloatMatches = animateFloatDelegateRegex.findAll(src).map { it.value }.toList()
        assertEquals(
            "DualCameraViewfinderOverlay.kt 全文件 by .*animateFloat( 必须严格清零，当前残留=$animateFloatMatches",
            0,
            animateFloatMatches.size,
        )

        // 2. 定位 DualSecondaryPipWindow，验证零组合期陀螺仪直读、移除冗余阴影弹簧与组合期 .shadow/.clip
        val pipFnStart = src.indexOf("internal fun DualSecondaryPipWindow(")
        val splitFnStart = src.indexOf("internal fun DualSplitDividerSwapButton(")
        assertTrue("应定位到 DualSecondaryPipWindow 定义", pipFnStart > 0 && splitFnStart > pipFnStart)
        val pipFnSrc = src.substring(pipFnStart, splitFnStart)

        assertFalse(
            "DualSecondaryPipWindow 须彻底移除组合期 latestOpticsSpec",
            pipFnSrc.contains("latestOpticsSpec"),
        )
        assertFalse(
            "DualSecondaryPipWindow 须彻底移除冗余二次弹簧 pipShadowElevationDp",
            pipFnSrc.contains("pipShadowElevationDp"),
        )
        assertFalse(
            "DualSecondaryPipWindow 不得残留组合期 .shadow(",
            pipFnSrc.contains(".shadow("),
        )
        assertFalse(
            "DualSecondaryPipWindow 不得残留组合期 .clip(",
            pipFnSrc.contains(".clip("),
        )

        // 验证 DualSecondaryPipWindow 内 gyroTiltXProvider() / gyroTiltYProvider() 仅出现在 onDrawWithContent 绘制阶段
        val drawContentIdx = pipFnSrc.indexOf("onDrawWithContent {")
        assertTrue("DualSecondaryPipWindow 倒角框须使用 drawWithCache { ... onDrawWithContent { ... } }", drawContentIdx > 0)
        val beforeDrawContent = pipFnSrc.substring(0, drawContentIdx)
        val insideDrawContent = pipFnSrc.substring(drawContentIdx)
        assertFalse(
            "DualSecondaryPipWindow 组合期不得直接调用 gyroTiltXProvider()",
            beforeDrawContent.contains("gyroTiltXProvider()"),
        )
        assertFalse(
            "DualSecondaryPipWindow 组合期不得直接调用 gyroTiltYProvider()",
            beforeDrawContent.contains("gyroTiltYProvider()"),
        )
        assertTrue(
            "DualSecondaryPipWindow 须在 onDrawWithContent 绘制阶段延迟读取 gyroTiltXProvider() 与 gyroTiltYProvider()",
            insideDrawContent.contains("gyroTiltXProvider()") && insideDrawContent.contains("gyroTiltYProvider()"),
        )

        // 3. 验证 4 个 State<Float>、Modifier.layout、graphicsLayer 阴影/裁切与 latestReducedMotion + snapTo 闭环
        assertTrue(
            "DualSecondaryPipWindow 须升级 animatedWidthPxState: State<Float>",
            pipFnSrc.contains("val animatedWidthPxState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualSecondaryPipWindow 须升级 animatedHeightPxState: State<Float>",
            pipFnSrc.contains("val animatedHeightPxState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualSecondaryPipWindow 须升级 animatedCornerFractionState: State<Float>",
            pipFnSrc.contains("val animatedCornerFractionState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualSecondaryPipWindow 须升级 dragLiftProgressState: State<Float>",
            pipFnSrc.contains("val dragLiftProgressState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "DualSecondaryPipWindow 须在 Modifier.layout 中延迟读取宽高并保留 resolvePipTouchTargetSizeDp",
            pipFnSrc.contains(".layout {") &&
                pipFnSrc.contains("DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp("),
        )
        assertTrue(
            "DualSecondaryPipWindow 须在 graphicsLayer 内设置 shadowElevation / ambientShadowColor / spotShadowColor / clip = true",
            pipFnSrc.contains("shadowElevation =") &&
                pipFnSrc.contains("ambientShadowColor =") &&
                pipFnSrc.contains("spotShadowColor =") &&
                pipFnSrc.contains("clip = true"),
        )
        assertTrue(
            "DualSecondaryPipWindow 须使用 rememberUpdatedState(resolvedReducedMotion) 同步最新减弱动效状态",
            pipFnSrc.contains("val latestReducedMotion by rememberUpdatedState(resolvedReducedMotion)"),
        )
        val pipSnapCount = Regex("""\bsnap\s*\(\s*\)""").findAll(pipFnSrc).count()
        assertTrue(
            "DualSecondaryPipWindow 须为全部 7 个 State<Float> 动画提供 snap()，当前为 $pipSnapCount 处",
            pipSnapCount >= 7,
        )

        // 4. 全文件红线：Canvas( 精确维持 4 处，零 fadeIn / fadeOut / Crossfade
        val canvasToken = "Can" + "vas("
        val canvasCount = Regex(Regex.escape(canvasToken)).findAll(src).count()
        assertEquals(
            "DualCameraViewfinderOverlay.kt 全文件 Canvas( 数量须精确维持 4 处，当前为 $canvasCount 处",
            4,
            canvasCount,
        )
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用 fadeIn(", src.contains(forbiddenFadeIn))
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用 fadeOut(", src.contains(forbiddenFadeOut))
        assertFalse("DualCameraViewfinderOverlay.kt 严禁使用 Crossfade(", src.contains(forbiddenCrossfade))
    }

    @Test
    fun sixtyFpsGyroOpticsDragLiftAndShapeMorphHaveZeroExtraRecomposition() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        var shape by mutableStateOf(DualLayoutShape.CIRCLE)
        var anchor by mutableStateOf(PipAnchor.TOP_END)
        var gyroTiltX by mutableFloatStateOf(0f)
        var gyroTiltY by mutableFloatStateOf(0f)
        var pipComposeCount = 0
        var hostView: View? = null

        val sampledShadowElevations = mutableListOf<Float>()
        val sampledLifts = mutableListOf<Float>()
        val sampledSheenAlphas = mutableListOf<Float>()
        val sampledSheenOffsetX = mutableListOf<Float>()
        val sampledSheenOffsetY = mutableListOf<Float>()

        dualOverlayComposeProbe = { tag ->
            if (tag == "dualSecondaryPipWindow") pipComposeCount += 1
        }
        dualOverlayPipShadowProbe = { elevationPx, lift ->
            sampledShadowElevations += elevationPx
            sampledLifts += lift
        }
        dualOverlayPipOpticsProbe = { sheenAlpha, offsetX, offsetY, _ ->
            sampledSheenAlphas += sheenAlpha
            sampledSheenOffsetX += offsetX
            sampledSheenOffsetY += offsetY
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostView = LocalView.current
                val density = LocalDensity.current
                val containerW = with(density) { 360.dp.toPx() }
                val containerH = with(density) { 640.dp.toPx() }
                val safeTop = with(density) { 52.dp.toPx() }
                val safeBottom = with(density) { 86.dp.toPx() }
                val safeSide = with(density) { 12.dp.toPx() }
                LifeCameraTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        DualSecondaryPipWindow(
                            shape = shape,
                            anchor = anchor,
                            captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                            fallbackBitmap = null,
                            isCapturingStageTwo = false,
                            swapGeneration = 0,
                            showSyncLabel = false,
                            containerWidthPx = containerW,
                            containerHeightPx = containerH,
                            safeTopPx = safeTop,
                            safeBottomPx = safeBottom,
                            safeSidePx = safeSide,
                            tactile = tactile,
                            onSecondaryPreviewReady = {},
                            onSwapPrimarySecondary = {},
                            onCycleLayoutShape = {},
                            onAnchorCommitted = { anchor = it },
                            onPipBoundsInRootChanged = {},
                            modifier = Modifier.testTag("pip_window"),
                            gyroTiltXProvider = { gyroTiltX },
                            gyroTiltYProvider = { gyroTiltY },
                            isReducedMotion = false,
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            // 1. 触发拖拽抬起（保持按住状态以观察 20 帧拖拽抬升阴影与陀螺仪光学演进）
            composeRule.onNodeWithTag("pip_window").performTouchInput {
                down(center)
                moveBy(Offset(-36f, 36f))
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineAfterDragStart = pipComposeCount
            sampledShadowElevations.clear()
            sampledLifts.clear()
            sampledSheenAlphas.clear()
            sampledSheenOffsetX.clear()
            sampledSheenOffsetY.clear()

            // 按 16ms 步进推进 20 帧（320ms），期间每帧更新陀螺仪倾角，验证 0 次额外重组
            for (frame in 1..20) {
                val t = frame / 20f
                composeRule.runOnIdle {
                    Snapshot.withMutableSnapshot {
                        gyroTiltX = -0.8f + 1.6f * t
                        gyroTiltY = 0.6f - 1.2f * t
                    }
                }
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }

            assertEquals(
                "60fps 陀螺仪高频刷新与拖拽浮起 20 帧（320ms）期间，DualSecondaryPipWindow 额外重组计数须为 0",
                baselineAfterDragStart,
                pipComposeCount,
            )
            assertTrue(
                "20 帧期间应持续采样到合成层阴影高度，实际采样数=${sampledShadowElevations.size}",
                sampledShadowElevations.size >= 10,
            )
            val shadowSpan = (sampledShadowElevations.maxOrNull() ?: 0f) - (sampledShadowElevations.minOrNull() ?: 0f)
            assertTrue(
                "拖拽抬升期间合成层阴影高度应平滑演进，实际 samples=$sampledShadowElevations",
                shadowSpan > 1f && (sampledLifts.lastOrNull() ?: 0f) > 0.7f,
            )
            assertTrue(
                "20 帧期间应持续采样到绘制层光学反射探针，实际采样数=${sampledSheenOffsetX.size}",
                sampledSheenOffsetX.size >= 10,
            )
            val sheenOffsetSpanX = (sampledSheenOffsetX.maxOrNull() ?: 0f) - (sampledSheenOffsetX.minOrNull() ?: 0f)
            val sheenOffsetSpanY = (sampledSheenOffsetY.maxOrNull() ?: 0f) - (sampledSheenOffsetY.minOrNull() ?: 0f)
            assertTrue(
                "陀螺仪高频刷新期间光学反射重心偏移应平滑演进，actual spanX=$sheenOffsetSpanX, spanY=$sheenOffsetSpanY",
                sheenOffsetSpanX > 0.5f && sheenOffsetSpanY > 0.4f,
            )
            assertTrue(
                "光学镜面掠射微光不透明度须严格守卫 <= 0.07f",
                sampledSheenAlphas.all { it <= DualCameraOpticalBezelContract.MAX_OPTICAL_GRAZING_SHEEN_ALPHA + 0.0001f },
            )

            // 2. 释放手指后切换形态（CIRCLE -> CAPSULE），推进 20 帧验证五形态变形期间同样 0 次额外重组
            composeRule.onNodeWithTag("pip_window").performTouchInput {
                up()
            }
            composeRule.mainClock.advanceTimeBy(400L)
            composeRule.waitForIdle()
            pumpDraw(hostView)

            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot { shape = DualLayoutShape.CAPSULE }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            val baselineAfterShapeSwitch = pipComposeCount
            repeat(20) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }
            assertEquals(
                "五形态宽高与圆角变形弹簧 20 帧（320ms）期间，DualSecondaryPipWindow 额外重组计数须为 0",
                baselineAfterShapeSwitch,
                pipComposeCount,
            )
        } finally {
            dualOverlayComposeProbe = null
            dualOverlayPipShadowProbe = null
            dualOverlayPipOpticsProbe = null
            dualOverlayPipSwapScaleProbe = null
        }
    }

    @Test
    fun reducedMotionSnapsMorphSwapAnchorImmediatelyAndClampsGyroToZero() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        var shape by mutableStateOf(DualLayoutShape.CIRCLE)
        var anchor by mutableStateOf(PipAnchor.TOP_END)
        var swapGeneration by mutableIntStateOf(0)
        var gyroTiltX by mutableFloatStateOf(0.85f)
        var gyroTiltY by mutableFloatStateOf(-0.75f)
        var latestBounds: Rect = Rect.Zero
        var hostView: View? = null

        var containerW = 0f
        var containerH = 0f
        var safeTop = 0f
        var safeBottom = 0f
        var safeSide = 0f

        val sampledSwapScales = mutableListOf<Float>()
        val sampledSheenOffsetX = mutableListOf<Float>()
        val sampledSheenOffsetY = mutableListOf<Float>()

        dualOverlayPipSwapScaleProbe = { scaleDip ->
            sampledSwapScales += scaleDip
        }
        dualOverlayPipOpticsProbe = { _, offsetX, offsetY, _ ->
            sampledSheenOffsetX += offsetX
            sampledSheenOffsetY += offsetY
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.setContent {
                hostView = LocalView.current
                val density = LocalDensity.current
                containerW = with(density) { 360.dp.toPx() }
                containerH = with(density) { 640.dp.toPx() }
                safeTop = with(density) { 52.dp.toPx() }
                safeBottom = with(density) { 86.dp.toPx() }
                safeSide = with(density) { 12.dp.toPx() }
                LifeCameraTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        DualSecondaryPipWindow(
                            shape = shape,
                            anchor = anchor,
                            captureMode = DualCaptureMode.DUAL_STAGE_SMART_CAPTURE,
                            fallbackBitmap = null,
                            isCapturingStageTwo = false,
                            swapGeneration = swapGeneration,
                            showSyncLabel = false,
                            containerWidthPx = containerW,
                            containerHeightPx = containerH,
                            safeTopPx = safeTop,
                            safeBottomPx = safeBottom,
                            safeSidePx = safeSide,
                            tactile = tactile,
                            onSecondaryPreviewReady = {},
                            onSwapPrimarySecondary = {},
                            onCycleLayoutShape = {},
                            onAnchorCommitted = { anchor = it },
                            onPipBoundsInRootChanged = { latestBounds = it },
                            modifier = Modifier.testTag("pip_window_reduced"),
                            gyroTiltXProvider = { gyroTiltX },
                            gyroTiltYProvider = { gyroTiltY },
                            isReducedMotion = true,
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            // 1. 减弱动效下非零陀螺仪输入须安全收敛为 0f（无镜面光斑晃动）
            assertTrue("应采样到绘制层光学探针数据", sampledSheenOffsetX.isNotEmpty())
            assertTrue(
                "减弱动效下陀螺仪 X 倾角应收敛为 0f，实际=$sampledSheenOffsetX",
                sampledSheenOffsetX.all { abs(it) < 0.0001f },
            )
            assertTrue(
                "减弱动效下陀螺仪 Y 倾角应收敛为 0f，实际=$sampledSheenOffsetY",
                sampledSheenOffsetY.all { abs(it) < 0.0001f },
            )

            // 2. 形态切换（CIRCLE -> CAPSULE）首帧即刻落位目标宽高，无中间过渡帧
            val expectedCapsuleRect = CameraOpticalFramingCraftContract.computePipBoundsForAspectRatio(
                viewfinderWidthPx = containerW,
                viewfinderHeightPx = containerH,
                pipCorner = PipCorner.fromPipAnchor(PipAnchor.TOP_END),
                pipShape = DualLayoutShape.CAPSULE,
                safeStartPx = safeSide,
                safeEndPx = safeSide,
                safeTopPx = safeTop,
                safeBottomPx = safeBottom,
            ).safeRect

            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot { shape = DualLayoutShape.CAPSULE }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            assertEquals(
                "减弱动效下形态切换首帧宽度须即刻落位目标宽度",
                expectedCapsuleRect.width,
                latestBounds.width,
                2.5f,
            )
            assertEquals(
                "减弱动效下形态切换首帧高度须即刻落位目标高度",
                expectedCapsuleRect.height,
                latestBounds.height,
                2.5f,
            )

            // 3. 主副互换（swapGeneration 递增）直接 snapTo(1f)，无缩放下沉/过冲回弹
            assertTrue("初始渲染应采样到合成层缩放探针", sampledSwapScales.isNotEmpty())
            assertTrue(
                "减弱动效初始态须恒定 scaleDip == 1f，实际=$sampledSwapScales",
                sampledSwapScales.all { abs(it - 1f) < 0.0001f },
            )
            sampledSwapScales.clear()
            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot { swapGeneration += 1 }
            }
            repeat(5) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
            }
            assertTrue(
                "减弱动效下主副互换须恒定 scaleDip == 1f 无下沉或过冲回弹（且允许零冗余合成层重绘），实际=$sampledSwapScales",
                sampledSwapScales.all { abs(it - 1f) < 0.0001f },
            )

            // 4. 锚点切换（TOP_RIGHT -> BOTTOM_LEFT）首帧即刻落位目标坐标，且后续帧无过冲漂移
            val expectedBottomLeftBounds = DualPipPhysicsContract.computePipBounds(
                containerWidthPx = containerW,
                containerHeightPx = containerH,
                pipWidthPx = expectedCapsuleRect.width,
                pipHeightPx = expectedCapsuleRect.height,
                safeStartPx = safeSide.coerceAtMost(containerW * 0.35f),
                safeEndPx = safeSide.coerceAtMost(containerW * 0.35f),
                safeTopPx = safeTop.coerceAtMost(containerH * 0.35f),
                safeBottomPx = safeBottom.coerceAtMost(containerH * 0.35f),
            )
            val (expectedLeftX, expectedBottomY) = DualPipPhysicsContract.computeCornerPosition(
                corner = PipCorner.BOTTOM_START,
                bounds = expectedBottomLeftBounds,
            )

            composeRule.runOnIdle {
                Snapshot.withMutableSnapshot {
                    anchor = PipAnchor.BOTTOM_START
                    gyroTiltX = -0.95f
                    gyroTiltY = 0.90f
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pumpDraw(hostView)

            assertEquals(
                "减弱动效下锚点切换首帧 X 坐标须即刻落位左下安全角",
                expectedLeftX,
                latestBounds.left,
                2.5f,
            )
            assertEquals(
                "减弱动效下锚点切换首帧 Y 坐标须即刻落位左下安全角",
                expectedBottomY,
                latestBounds.top,
                2.5f,
            )

            // 推进 5 帧确认恒定停留在目标角且陀螺仪输入依然安全收敛为 0f
            sampledSheenOffsetX.clear()
            sampledSheenOffsetY.clear()
            repeat(5) {
                composeRule.mainClock.advanceTimeBy(16L)
                composeRule.waitForIdle()
                pumpDraw(hostView)
                assertEquals("减弱动效落位后 X 坐标须恒定无回弹", expectedLeftX, latestBounds.left, 2.5f)
                assertEquals("减弱动效落位后 Y 坐标须恒定无回弹", expectedBottomY, latestBounds.top, 2.5f)
            }
            assertTrue(
                "持续变化陀螺仪输入时，减弱动效下光学偏移须始终收敛为 0f",
                sampledSheenOffsetX.all { abs(it) < 0.0001f } &&
                    sampledSheenOffsetY.all { abs(it) < 0.0001f },
            )
        } finally {
            dualOverlayComposeProbe = null
            dualOverlayPipShadowProbe = null
            dualOverlayPipOpticsProbe = null
            dualOverlayPipSwapScaleProbe = null
        }
    }
}

package com.lifecamera.app.ui.journal

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.IntSize
import com.lifecamera.app.ui.accessibility.ReducedMotionAdaptationSpec
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.After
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
 * Round 76 手账双指 Rewind 弧形微指示器（[PaperJournalCanvasOverlay] / `RewindArcMicroIndicator`）
 * 60fps 零重组下沉与减弱动效 `snap()` 闭环回归测试：
 * 1. 源码静态契约断言：`PaperJournalCanvasOverlay.kt` 全文件清零组合期 `by animate(Float|Dp|Color|Int|Offset)AsState`，
 *    验证 `springProgressState`、`derivedStateOf` 收起态卸载与 `ReducedMotionAdaptationSpec` + `snap()`，
 *    守护零新增 Compose 绘制画布、零禁用转场及全仓 PBR 资产 `< 1.5 MB`；
 * 2. Robolectric + `createComposeRule()` 60fps 帧推进测试：切换 `visible = false -> true -> false`
 *    并连续推进 16 帧（`16ms/帧`），实测宿主严格 0 次额外重组；
 * 3. 减弱动效测试：`isReducedMotion = true` 下 `visible = true -> false` 经 `snap()` 瞬时挂载与卸载。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h480dp-480dpi",
    application = Application::class,
)
class Round76PaperRewindIndicatorZeroRecompTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        paperRewindIndicatorRecompProbe = null
    }

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    private fun sampleActiveGeometry(label: String = "4"): PaperRewindArcGeometry =
        PaperRewindArcGeometry(
            isVisible = true,
            startAngleDeg = -90f,
            sweepAngleDeg = -140f,
            progressFraction = 0.65f,
            direction = PaperRewindDirection.UNDO,
            remainingSteps = 4,
            tickCount = 5,
            labelText = label,
            hitBoundary = false,
        )

    @Test
    fun paperJournalCanvasOverlaySatisfiesZeroRecompReducedMotionAndAssetBudgets() {
        val repoRoot = resolveRepoRoot()
        val overlayFile = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
        )
        assertTrue("PaperJournalCanvasOverlay.kt 须存在", overlayFile.isFile)
        val source = overlayFile.readText()

        // 1. 清零全文件组合期 by animate(Float|Dp|Color|Int|Offset)AsState
        val compositionAnimateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\b""")
        assertFalse(
            "PaperJournalCanvasOverlay.kt 须清零全部组合期 by animate*AsState",
            compositionAnimateRegex.containsMatchIn(source),
        )

        // 确认整个 ui/journal/ 包已 100% 清零组合期 by animate*AsState
        val journalDir = File(repoRoot, "app/src/main/java/com/lifecamera/app/ui/journal")
        val remainingJournalMatches = journalDir.listFiles { f -> f.isFile && f.extension == "kt" }
            .orEmpty()
            .filter { compositionAnimateRegex.containsMatchIn(it.readText()) }
            .map { it.name }
        assertTrue(
            "ui/journal/ 全包须清零组合期 by animate*AsState，残留文件: $remainingJournalMatches",
            remainingJournalMatches.isEmpty(),
        )

        // 2. 延迟 State<Float> + derivedStateOf 收起卸载 + graphicsLayer 读取契约
        assertTrue(
            "RewindArcMicroIndicator 须定义 springProgressState: State<Float>",
            source.contains("val springProgressState: State<Float> = animateFloatAsState("),
        )
        assertTrue(
            "RewindArcMicroIndicator 须使用 rememberUpdatedState(visible)",
            source.contains("val latestVisible = rememberUpdatedState(visible)"),
        )
        assertTrue(
            "RewindArcMicroIndicator 须使用 derivedStateOf 控制收起态卸载",
            source.contains("derivedStateOf") &&
                source.contains("latestVisible.value || springProgressState.value > 0.02f"),
        )
        assertTrue(
            "RewindArcMicroIndicator 须在 graphicsLayer 内延迟读取 springProgressState.value 并驱动 scale 与 alpha",
            source.contains("val p = springProgressState.value") &&
                source.contains("alpha = p.coerceIn(0f, 1f)"),
        )

        // 3. 减弱动效 ReducedMotionAdaptationSpec + snap() 闭环
        assertTrue(
            "PaperJournalCanvasOverlay 须提供向后兼容可选参数 motionPolicy",
            source.contains("motionPolicy: ReducedMotionPolicy? = null"),
        )
        assertTrue(
            "PaperJournalCanvasOverlay 须读取 Settings.Global.ANIMATOR_DURATION_SCALE 并接入 ReducedMotionAdaptationSpec.resolveMotionPolicy",
            source.contains("Settings.Global.ANIMATOR_DURATION_SCALE") &&
                source.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy("),
        )
        assertTrue(
            "RewindArcMicroIndicator 减弱动效分支须切换为 snap()",
            Regex("""\bsnap\s*\(\s*\)""").containsMatchIn(source),
        )

        // 4. 工程红线：零新增 Compose 绘制画布（基线 2 处）、零禁用渐隐转场、全仓 PBR < 1.5 MB
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Can""" + """vas\s*\(""")
        val canvasCount = composeCanvasRegex.findAll(source).count()
        assertTrue(
            "PaperJournalCanvasOverlay.kt 不得新增 Compose 绘制画布（基线 2 处，实测 $canvasCount 处）",
            canvasCount <= 2,
        )
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("严禁使用淡入转场", source.contains(forbiddenFadeIn))
        assertFalse("严禁使用淡出转场", source.contains(forbiddenFadeOut))
        assertFalse("严禁使用交叉淡变转场", source.contains(forbiddenCrossfade))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 资产总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }

    @Test
    fun sixtyFpsRewindVisibleToggleAdvancingSixteenFramesTriggersZeroHostRecomposition() {
        var visible by mutableStateOf(false)
        val geometry = sampleActiveGeometry(label = "7")

        var hostRecompCount = 0
        var indicatorRecompCount = 0
        paperRewindIndicatorRecompProbe = { indicatorRecompCount++ }

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                SideEffect { hostRecompCount++ }
                RewindArcMicroIndicatorForTest(
                    visible = visible,
                    geometry = geometry,
                    centroidPx = Offset(540f, 960f),
                    canvasSizePx = IntSize(1080, 1920),
                    isReducedMotion = false,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("7").assertDoesNotExist()

        // 1. 切换 visible = false -> true，启动物理弹簧出现动画
        composeRule.runOnUiThread {
            visible = true
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("7").assertExists()

        val hostBaselineExpand = hostRecompCount
        val indicatorBaselineExpand = indicatorRecompCount
        assertTrue("展开首帧后指示器应已完成组合", indicatorBaselineExpand >= 1)

        // 连续推进 16 帧（16ms/帧，共 256ms），验证宿主与指示器在弹簧展开期间严格 0 次额外重组
        repeat(16) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        assertEquals("60fps 弹簧展开推进 16 帧期间宿主不得额外重组", hostBaselineExpand, hostRecompCount)
        assertEquals("60fps 弹簧展开推进 16 帧期间 RewindArcMicroIndicator 不得额外重组", indicatorBaselineExpand, indicatorRecompCount)
        composeRule.onNodeWithText("7").assertExists()

        // 2. 切换 visible = true -> false，启动物理弹簧收起动画并连续推进 16 帧（16ms/帧）
        composeRule.runOnUiThread {
            visible = false
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()

        val hostBaselineCollapse = hostRecompCount
        repeat(16) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        assertEquals("60fps 弹簧收起推进 16 帧期间宿主不得额外重组", hostBaselineCollapse, hostRecompCount)

        // 继续推进少量帧确保弹簧完全收敛并通过 derivedStateOf 卸载节点
        repeat(16) {
            composeRule.mainClock.advanceTimeBy(16L)
        }
        assertEquals("弹簧收敛卸载全过程宿主不得额外重组", hostBaselineCollapse, hostRecompCount)
        composeRule.onNodeWithText("7").assertDoesNotExist()
    }

    @Test
    fun reducedMotionSnapsRewindIndicatorMountAndUnmountInstantly() {
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        assertTrue("animatorDurationScale = 0f 须解析为减弱动效", reducedPolicy.isReducedMotion)
        assertFalse("减弱动效策略严禁允许渐隐转场", reducedPolicy.allowFadeTransitions)

        var visible by mutableStateOf(false)
        val geometry = sampleActiveGeometry(label = "3")

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                RewindArcMicroIndicatorForTest(
                    visible = visible,
                    geometry = geometry,
                    centroidPx = Offset(540f, 960f),
                    canvasSizePx = IntSize(1080, 1920),
                    isReducedMotion = reducedPolicy.isReducedMotion,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("3").assertDoesNotExist()

        // 减弱动效下 visible = false -> true 经 snap() 单帧瞬时挂载
        composeRule.runOnUiThread {
            visible = true
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("3").assertExists()

        // 减弱动效下 visible = true -> false 经 snap() 瞬时收敛归零并立即卸载（无需多帧弹簧衰减）
        composeRule.runOnUiThread {
            visible = false
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithText("3").assertDoesNotExist()
    }

    @Test
    fun paperJournalCanvasOverlayAcceptsOptionalMotionPolicyBackwardCompatibly() {
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        composeRule.setContent {
            LifeCameraTheme {
                PaperJournalCanvasOverlay(
                    strokes = emptyList(),
                    activeTool = PaperBrushTool.FOUNTAIN_PEN,
                    activeInkColorArgb = 0xFF1F1D1AL,
                    isDrawingEnabled = true,
                    onStrokeCommitted = {},
                    motionPolicy = reducedPolicy,
                )
            }
        }
        composeRule.waitForIdle()
    }
}

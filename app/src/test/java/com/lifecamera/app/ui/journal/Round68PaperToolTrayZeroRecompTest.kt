package com.lifecamera.app.ui.journal

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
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
 * Round 68 手账画具托盘（[PaperToolTray]）全链路 5 处组合期弹簧零重组下沉与减弱动效 `snap()` 闭环回归测试：
 * 1. 源码静态契约断言：清零全部组合期 `by animateFloatAsState`、零新增 Compose 绘制画布、零渐变切换、
 *    确认 5 处延迟 `State<Float>` 读取、`derivedStateOf` 收起卸载与 `ReducedMotionAdaptationSpec.resolveMotionPolicy` + `snap()`；
 * 2. Robolectric / `createComposeRule()` 60fps 帧推进测试：切换画具、色板、笔触粗细与贴纸条并在弹簧期间连续推进 20 帧（`16ms/帧`），
 *    验证宿主、托盘及三类高频交互子控件均零额外重组；
 * 3. 减弱动效回归测试：`resolveMotionPolicy(0f)` 与 `tactile.reducedMotionEnabled = true` 下托盘展开/收起、画具/色板/粗细切换
 *    均通过 `snap()` 瞬时收敛且无障碍选中语义 100% 完整。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h480dp-480dpi",
    application = Application::class,
)
class Round68PaperToolTrayZeroRecompTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        paperToolTrayRecompProbe = null
    }

    private fun resolveRepoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            if (File(dir, "app/src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt").isFile) {
                return dir
            }
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    @Test
    fun paperToolTraySourceSatisfiesZeroRecompAndReducedMotionContracts() {
        val trayFile = File(
            resolveRepoRoot(),
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt",
        )
        assertTrue("PaperToolTray.kt 须存在", trayFile.isFile)
        val source = trayFile.readText()

        // 1. 清零全部组合期 by animateFloatAsState
        assertFalse(
            "PaperToolTray.kt 须清零全部组合期委托读取 by animateFloatAsState",
            source.contains("by animateFloatAsState"),
        )

        // 2. 硬性红线：零新增 Compose Canvas(（基线 8 处）与零淡入淡出转场
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        val canvasCount = composeCanvasRegex.findAll(source).count()
        assertTrue(
            "PaperToolTray.kt 不得新增 Compose Canvas(（基线 8 处，实测 $canvasCount 处）",
            canvasCount <= 8,
        )
        assertFalse("禁止使用 fadeIn(", source.contains("fadeIn("))
        assertFalse("禁止使用 fadeOut(", source.contains("fadeOut("))
        assertFalse("禁止使用 Crossfade(", source.contains("Crossfade("))

        // 3. 5 处延迟 State<Float> 与 derivedStateOf 契约
        assertTrue("须定义 trayExpandProgressState", source.contains("val trayExpandProgressState: State<Float>"))
        assertTrue("须定义 stickerStripProgressState", source.contains("val stickerStripProgressState: State<Float>"))
        assertTrue("须在 graphicsLayer 读取 trayExpandProgressState.value", source.contains("trayExpandProgressState.value"))
        assertTrue("须在 graphicsLayer 读取 stickerStripProgressState.value", source.contains("stickerStripProgressState.value"))
        assertTrue("须使用 derivedStateOf 控制收起态卸载", source.contains("derivedStateOf"))
        assertTrue("子控件须使用 scaleState: State<Float>", source.contains("val scaleState: State<Float>"))
        assertTrue("子控件须在 graphicsLayer 读取 scaleState.value", source.contains("scaleState.value"))
        assertTrue("画具须定义 animatedLiftDpState: State<Float>", source.contains("val animatedLiftDpState: State<Float>"))
        assertTrue("画具须在 graphicsLayer 读取 animatedLiftDpState.value", source.contains("animatedLiftDpState.value"))

        // 4. 减弱动效 ReducedMotionAdaptationSpec + snap() 闭环
        assertTrue(
            "PaperToolTray 须接入 ReducedMotionAdaptationSpec.resolveMotionPolicy",
            source.contains("ReducedMotionAdaptationSpec.resolveMotionPolicy"),
        )
        assertTrue("PaperToolTray 须兼容可选参数 motionPolicy", source.contains("motionPolicy: ReducedMotionPolicy? = null"))
        assertTrue("PaperToolTray 须合并 tactile.reducedMotionEnabled", source.contains("tactile.reducedMotionEnabled"))
        val snapCount = Regex("""\bsnap\s*\(\s*\)""").findAll(source).count()
        assertTrue("5 处弹簧在减弱动效下均须切换为 snap()（实测 $snapCount 处）", snapCount >= 5)
    }

    @Test
    fun sixtyFpsSpringAdvancementTriggersZeroExtraRecompositionAcrossHostAndChildren() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val normalPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(1.0f)
        assertFalse(normalPolicy.isReducedMotion)

        var uiState by mutableStateOf(
            PaperJournalUiState(
                activeTool = PaperBrushTool.FOUNTAIN_PEN,
                selectedInkIndex = 0,
                isTrayExpanded = true,
                isStickerPickerOpen = false,
                strokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
            ),
        )

        var hostRecompCount = 0
        var trayRecompCount = 0
        var swatchRecompCount = 0
        var weightRecompCount = 0
        var brushRecompCount = 0

        paperToolTrayRecompProbe = { tag ->
            when {
                tag == "tray" -> trayRecompCount++
                tag.startsWith("swatch:") -> swatchRecompCount++
                tag.startsWith("weight:") -> weightRecompCount++
                tag.startsWith("brush:") -> brushRecompCount++
            }
        }

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            LifeCameraTheme {
                SideEffect { hostRecompCount++ }
                PaperToolTray(
                    uiState = uiState,
                    canUndo = true,
                    canRedo = false,
                    hasStrokes = true,
                    tactile = tactile,
                    onSelectTool = { uiState = uiState.selectTool(it) },
                    onSelectInk = { uiState = uiState.selectInk(it) },
                    onUndo = {},
                    onRedo = {},
                    onClearAll = {},
                    onCollapseTray = { uiState = uiState.copy(isTrayExpanded = false) },
                    onToggleStickerPicker = { uiState = uiState.toggleStickerPicker() },
                    onSelectStrokeWeight = { uiState = uiState.selectStrokeWeight(it) },
                    motionPolicy = normalPolicy,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()

        // 触发画具切换（钢笔 -> 马克笔）、色板切换（0 -> 2）、笔触粗细切换（中 -> 粗）及贴纸条展开，全部启动弹簧动画
        composeRule.runOnUiThread {
            uiState = uiState
                .selectTool(PaperBrushTool.MARKER)
                .selectInk(2)
                .selectStrokeWeight(PaperStrokeWeightPreset.BOLD)
                .toggleStickerPicker()
        }
        // 推进一帧让状态变更完成首帧提交并启动 5 处弹簧动画
        composeRule.mainClock.advanceTimeByFrame()

        val hostBaseline = hostRecompCount
        val trayBaseline = trayRecompCount
        val swatchBaseline = swatchRecompCount
        val weightBaseline = weightRecompCount
        val brushBaseline = brushRecompCount

        assertTrue("状态切换后应至少完成 1 次组合", trayBaseline >= 1)

        // 连续推进 20 帧（16ms/帧，共 320ms 覆盖弹簧主要震荡期），验证宿主、托盘与全部子控件严格零额外重组
        repeat(20) {
            composeRule.mainClock.advanceTimeBy(16L)
        }

        assertEquals("60fps 弹簧推进 20 帧期间宿主不得额外重组", hostBaseline, hostRecompCount)
        assertEquals("60fps 弹簧推进 20 帧期间 PaperToolTray 不得额外重组", trayBaseline, trayRecompCount)
        assertEquals("60fps 弹簧推进 20 帧期间 InkSwatchDot 不得额外重组", swatchBaseline, swatchRecompCount)
        assertEquals("60fps 弹簧推进 20 帧期间 StrokeWeightPresetDot 不得额外重组", weightBaseline, weightRecompCount)
        assertEquals("60fps 弹簧推进 20 帧期间 PhysicalBrushInstrumentItem 不得额外重组", brushBaseline, brushRecompCount)
    }

    @Test
    fun reducedMotionPolicySnapsTrayExpandCollapseAndPreservesSelectionSemantics() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val reducedPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(0f)
        assertTrue(reducedPolicy.isReducedMotion)
        assertFalse(reducedPolicy.allowFadeTransitions)

        var uiState by mutableStateOf(
            PaperJournalUiState(
                activeTool = PaperBrushTool.FOUNTAIN_PEN,
                selectedInkIndex = 0,
                isTrayExpanded = true,
                isStickerPickerOpen = false,
                strokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
            ),
        )

        composeRule.setContent {
            LifeCameraTheme {
                PaperToolTray(
                    uiState = uiState,
                    canUndo = true,
                    canRedo = false,
                    hasStrokes = true,
                    tactile = tactile,
                    onSelectTool = { uiState = uiState.selectTool(it) },
                    onSelectInk = { uiState = uiState.selectInk(it) },
                    onUndo = {},
                    onRedo = {},
                    onClearAll = {},
                    onCollapseTray = { uiState = uiState.copy(isTrayExpanded = false) },
                    onToggleStickerPicker = { uiState = uiState.toggleStickerPicker() },
                    onSelectStrokeWeight = { uiState = uiState.selectStrokeWeight(it) },
                    motionPolicy = reducedPolicy,
                )
            }
        }
        composeRule.waitForIdle()

        // 1. 初始钢笔选中语义完整
        val fountainSelectedDesc = PaperJournalAccessibilitySpec
            .brushToolSemantics(PaperBrushTool.FOUNTAIN_PEN, isSelected = true).contentDescription
        val pencilUnselectedDesc = PaperJournalAccessibilitySpec
            .brushToolSemantics(PaperBrushTool.PENCIL, isSelected = false).contentDescription
        composeRule.onNodeWithContentDescription(fountainSelectedDesc).assertIsSelected()
        composeRule.onNodeWithContentDescription(pencilUnselectedDesc).assertIsNotSelected()

        // 2. 切换画具至铅笔：snap() 瞬时收敛，选中语义与标尺 NO.03 完整更新
        composeRule.onNodeWithText(PaperBrushTool.PENCIL.displayName).performClick()
        composeRule.waitForIdle()
        assertEquals(PaperBrushTool.PENCIL, uiState.activeTool)
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.brushToolSemantics(PaperBrushTool.PENCIL, isSelected = true).contentDescription,
        ).assertIsSelected()
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.brushToolSemantics(PaperBrushTool.FOUNTAIN_PEN, isSelected = false).contentDescription,
        ).assertIsNotSelected()
        composeRule.onNodeWithText("NO.03 · 1.0×").assertExists()

        // 3. 切换墨水色板（索引 2）并校验无障碍 RadioButton 选中态
        val targetSwatch = uiState.allInkSwatches.ifEmpty { PAPER_INK_PALETTE }[2]
        val isPhotoAdaptive = PaperPhotoAdaptivePaletteSpec.isPhotoAdaptiveSwatch(targetSwatch)
        val targetSwatchDesc = PaperJournalAccessibilitySpec.inkSwatchSemantics(
            swatch = targetSwatch,
            isPhotoAdaptive = isPhotoAdaptive,
            isSelected = false,
        ).contentDescription
        composeRule.onNodeWithContentDescription(targetSwatchDesc).performClick()
        composeRule.waitForIdle()
        assertEquals(2, uiState.selectedInkIndex)
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.inkSwatchSemantics(
                swatch = targetSwatch,
                isPhotoAdaptive = isPhotoAdaptive,
                isSelected = true,
            ).contentDescription,
        ).assertIsSelected()

        // 4. 切换笔触粗细（细 -> 0.7×）并校验选中态
        composeRule.onNodeWithText(PaperStrokeWeightPreset.FINE.displayName).performClick()
        composeRule.waitForIdle()
        assertEquals(PaperStrokeWeightPreset.FINE, uiState.strokeWeightPreset)
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.strokeWeightSemantics(PaperStrokeWeightPreset.FINE, isSelected = true).contentDescription,
        ).assertIsSelected()
        composeRule.onNodeWithText("NO.03 · 0.7×").assertExists()

        // 5. 减弱动效下收起托盘：snap() 瞬时归零并通过 derivedStateOf 卸载
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.trayCollapseSemantics().contentDescription,
        ).performClick()
        composeRule.waitForIdle()
        assertFalse(uiState.isTrayExpanded)
        composeRule.onNodeWithText("NO.03 · 0.7×").assertDoesNotExist()

        // 6. 再次展开托盘：snap() 瞬时恢复挂载且语义完整
        composeRule.runOnIdle {
            uiState = uiState.copy(isTrayExpanded = true)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("NO.03 · 0.7×").assertExists()
    }

    @Test
    fun tactileReducedMotionFlagAlsoTriggersInstantSnapCollapse() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext).apply {
            reducedMotionEnabled = true
        }
        var uiState by mutableStateOf(
            PaperJournalUiState(
                activeTool = PaperBrushTool.FOUNTAIN_PEN,
                selectedInkIndex = 1,
                isTrayExpanded = true,
                isStickerPickerOpen = true,
                strokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
            ),
        )

        composeRule.setContent {
            LifeCameraTheme {
                PaperToolTray(
                    uiState = uiState,
                    canUndo = false,
                    canRedo = false,
                    hasStrokes = false,
                    tactile = tactile,
                    onSelectTool = { uiState = uiState.selectTool(it) },
                    onSelectInk = { uiState = uiState.selectInk(it) },
                    onUndo = {},
                    onRedo = {},
                    onClearAll = {},
                    onCollapseTray = { uiState = uiState.copy(isTrayExpanded = false) },
                    onToggleStickerPicker = { uiState = uiState.toggleStickerPicker() },
                    motionPolicy = ReducedMotionAdaptationSpec.resolveMotionPolicy(1.0f),
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("和纸胶带").assertExists()

        // 关闭贴纸条：tactile.reducedMotionEnabled = true 强制 snap() 瞬时卸载贴纸条
        composeRule.runOnIdle { uiState = uiState.toggleStickerPicker() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("和纸胶带").assertDoesNotExist()
    }
}

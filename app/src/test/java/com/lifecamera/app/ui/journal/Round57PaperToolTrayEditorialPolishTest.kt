package com.lifecamera.app.ui.journal

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.ui.layout.SafeAreaInsetsDp
import com.lifecamera.app.ui.theme.LifeCameraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Round 57 手账涂鸦工具盘（[PaperToolTray]）日系纸品店排版与暖棉纸质感统一自动化单测套件：
 * 1. 验证工具盘在 360dp 屏下笔刷切换、粗细切换、贴纸抽屉展开与选贴纸、撤销/重做/清空/收起等全链路交互 100% 保留；
 * 2. 验证 320dp 紧凑窄屏（含详情页左右 `16.dp` 外边距，净宽 `288.dp`）与 360dp 屏下，
 *    全部 5 支画具标签、3 档笔触粗细标签、编号标尺（`tnum`）及 6 枚贴纸芯片标签严格 `lineCount == 1`、
 *    `hasVisualOverflow == false`、`isLineEllipsized(0) == false`；
 * 3. 验证暖棉纸色系（`#F6EFE4` / `#FBF7F0`）、`0.6.dp` 顶亮底暗微倒角（`#FFFFFF@0.65f -> #8C7863@0.22f`）、
 *    `0.5.dp` 暖褐分隔线（`#D9CCBC@0.60f`）、陶土红选中微倒角（`#C25B3A` / `#E87852 -> #A83E20`）与日系纸品店排版源码契约；
 * 4. 验证全局工程红线（零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、PBR 资产总体积 `< 1.5 MB`）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w360dp-h420dp-480dpi",
    application = Application::class,
)
class Round57PaperToolTrayEditorialPolishTest {

    @get:Rule
    val composeRule = createComposeRule()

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
    fun paperToolTrayRendersAndSwitchesToolsInksWeightsAndStickers() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        var uiState by mutableStateOf(
            PaperJournalUiState(
                activeTool = PaperBrushTool.FOUNTAIN_PEN,
                selectedInkIndex = 2,
                isTrayExpanded = true,
                isStickerPickerOpen = false,
                strokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
            ),
        )
        var undoCount = 0
        var redoCount = 0
        var clearCount = 0
        var collapseCount = 0
        val pickedStickers = mutableListOf<JournalStickerKind>()

        composeRule.setContent {
            LifeCameraTheme {
                PaperToolTray(
                    uiState = uiState,
                    canUndo = true,
                    canRedo = true,
                    hasStrokes = true,
                    tactile = tactile,
                    onSelectTool = { uiState = uiState.selectTool(it) },
                    onSelectInk = { uiState = uiState.selectInk(it) },
                    onUndo = { undoCount += 1 },
                    onRedo = { redoCount += 1 },
                    onClearAll = { clearCount += 1 },
                    onCollapseTray = { collapseCount += 1 },
                    onToggleStickerPicker = { uiState = uiState.toggleStickerPicker() },
                    onPickSticker = { pickedStickers += it },
                    onSelectStrokeWeight = { uiState = uiState.selectStrokeWeight(it) },
                    undoDepth = 2,
                    redoDepth = 1,
                )
            }
        }
        composeRule.waitForIdle()

        // 1. 切换笔刷工具（水彩笔刷）并校验索引标尺更新为 NO.04
        composeRule.onNodeWithText("水彩笔刷").performClick()
        composeRule.waitForIdle()
        assertEquals(PaperBrushTool.WATERCOLOR, uiState.activeTool)
        composeRule.onNodeWithText("NO.04 · 1.0×").assertExists()

        // 2. 切换笔触粗细（粗 -> 1.4×）
        composeRule.onNodeWithText("粗").performClick()
        composeRule.waitForIdle()
        assertEquals(PaperStrokeWeightPreset.BOLD, uiState.strokeWeightPreset)
        composeRule.onNodeWithText("NO.04 · 1.4×").assertExists()

        // 3. 展开贴纸条并选择「和纸胶带」
        val toggleLabel = PaperJournalAccessibilitySpec.stickerPickerToggleSemantics(isOpen = false)
        composeRule.onNodeWithContentDescription(toggleLabel.contentDescription).performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        assertTrue("点击贴纸入口后应展开贴纸微选择条", uiState.isStickerPickerOpen)
        composeRule.onNodeWithText("和纸胶带").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(JournalStickerKind.WASHI_TAPE_WARM), pickedStickers)

        // 4. 校验撤销 / 重做 / 清空 / 收起操作回调均正常触发
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.undoSemantics(canUndo = true, undoDepth = 2).contentDescription,
        ).performClick()
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.redoSemantics(canRedo = true, redoDepth = 1).contentDescription,
        ).performClick()
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.clearAllSemantics(hasContent = true).contentDescription,
        ).performClick()
        composeRule.onNodeWithContentDescription(
            PaperJournalAccessibilitySpec.trayCollapseSemantics().contentDescription,
        ).performClick()
        composeRule.waitForIdle()

        assertEquals(1, undoCount)
        assertEquals(1, redoCount)
        assertEquals(1, clearCount)
        assertEquals(1, collapseCount)
    }

    @Test
    fun compact320dpLabelsHaveZeroOverflowAndZeroEllipsis() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val compactLayout = PaperJournalLayoutSafeAreaSpec.computeJournalSafeAreaLayout(
            viewportWidthDp = 320f,
            viewportHeightDp = 780f,
            safeArea = SafeAreaInsetsDp(topDp = 24f, bottomDp = 16f, startDp = 0f, endDp = 0f),
        )
        val layouts = LinkedHashMap<String, TextLayoutResult>()

        composeRule.setContent {
            LifeCameraTheme {
                // 模拟 320dp 紧凑屏 + 详情页左右 16dp 外边距（托盘净宽 288dp）
                Box(
                    modifier = Modifier
                        .width(320.dp)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    PaperToolTray(
                        uiState = PaperJournalUiState(
                            activeTool = PaperBrushTool.WATERCOLOR,
                            selectedInkIndex = 2,
                            isTrayExpanded = true,
                            isStickerPickerOpen = true,
                            strokeWeightPreset = PaperStrokeWeightPreset.BOLD,
                        ),
                        canUndo = true,
                        canRedo = false,
                        hasStrokes = true,
                        tactile = tactile,
                        onSelectTool = {},
                        onSelectInk = {},
                        onUndo = {},
                        onRedo = {},
                        onClearAll = {},
                        onCollapseTray = {},
                        layoutSpec = compactLayout,
                        onLabelTextLayout = { key, result -> layouts[key] = result },
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()

        val requiredKeys = buildList {
            add("index:tool_weight")
            PaperStrokeWeightPreset.entries.forEach { add("weight:${it.name}") }
            PaperBrushTool.entries.forEach { add("tool:${it.name}") }
            JournalStickerKind.entries.forEach { add("sticker:${it.name}") }
        }
        for (key in requiredKeys) {
            val layout = layouts[key]
            assertNotNull("320dp 紧凑屏下标签 $key 须完成布局测量", layout)
            assertEquals("320dp 紧凑屏下标签 $key 须严格单行", 1, layout!!.lineCount)
            assertFalse("320dp 紧凑屏下标签 $key 不得发生视觉溢出", layout.hasVisualOverflow)
            assertFalse("320dp 紧凑屏下标签 $key 不得出现省略号截断", layout.isLineEllipsized(0))
        }
    }

    @Test
    fun paperToolTrayWarmCottonBevelEditorialAndRedlineContracts() {
        val repoRoot = resolveRepoRoot()
        val traySrc = File(
            repoRoot,
            "app/src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt",
        ).readText()

        // 1. 暖棉纸同源色系（#F6EFE4 / #FBF7F0）+ 0.6.dp 顶亮底暗微倒角 + 0.5.dp 暖褐分隔线
        assertTrue(
            "PaperToolTray 须采用全站同源暖棉纸色系 #F6EFE4 与 #FBF7F0",
            traySrc.contains("Color(0xFFF6EFE4)") && traySrc.contains("Color(0xFFFBF7F0)"),
        )
        assertTrue(
            "PaperToolTray 须补齐 0.6.dp 暖棉纸顶亮底暗微倒角（#FFFFFF@0.65f -> #8C7863@0.22f）",
            traySrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.65f)") &&
                traySrc.contains("Color(0xFF8C7863).copy(alpha = 0.22f)") &&
                traySrc.contains("width = 0.6.dp, brush = TrayPaperBevelBrush"),
        )
        assertTrue(
            "PaperToolTray 分隔线须统一 0.5.dp #D9CCBC @ 0.60f",
            traySrc.contains("Color(0xFFD9CCBC).copy(alpha = 0.60f)") &&
                traySrc.contains(".height(0.5.dp)") &&
                traySrc.contains("TrayHairlineDivider()"),
        )

        // 2. 陶土红高对比选中态（#C25B3A + 暖陶土方向微倒角 #E87852 -> #A83E20）
        assertTrue(
            "PaperToolTray 选中态须使用陶土红 #C25B3A 与暖陶土微倒角 #E87852 -> #A83E20",
            traySrc.contains("Color(0xFFC25B3A)") &&
                traySrc.contains("Color(0xFFE87852)") &&
                traySrc.contains("Color(0xFFA83E20)") &&
                traySrc.contains("brush = TrayTerracottaBevelBrush"),
        )

        // 3. 日系纸品店排版规范（PlatformTextStyle(includeFontPadding = false) + 0.4.sp + tnum）
        assertTrue(
            "PaperToolTray 须全面启用 PlatformTextStyle(includeFontPadding = false)、letterSpacing = 0.4.sp 与 tnum",
            traySrc.contains("PlatformTextStyle(includeFontPadding = false)") &&
                traySrc.contains("letterSpacing = 0.4.sp") &&
                traySrc.contains("fontFeatureSettings = \"tnum\""),
        )

        // 4. 全局工程红线：零新增 Compose Canvas(（既有 8 处矢量画具/图标 Canvas 不得新增）、零 fadeIn/fadeOut/Crossfade、PBR < 1.5 MB
        val composeCanvasRegex = Regex("""(?<![A-Za-z0-9_])Canvas\s*\(""")
        val canvasCount = composeCanvasRegex.findAll(traySrc).count()
        assertTrue(
            "PaperToolTray 不得新增 Compose Canvas(（基线 8 处，实测 $canvasCount 处）",
            canvasCount <= 8,
        )
        assertFalse("不得包含 fadeIn(", traySrc.contains("fadeIn("))
        assertFalse("不得包含 fadeOut(", traySrc.contains("fadeOut("))
        assertFalse("不得包含 Crossfade(", traySrc.contains("Crossfade("))

        val drawableDir = File(repoRoot, "app/src/main/res/drawable-nodpi")
        val pbrBytes = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() } ?: 0L
        assertTrue("PBR 资产总体积须维持 < 1.5 MB（实测 ${pbrBytes / 1024} KB）", pbrBytes in 1L until 1_500_000L)
    }

    @Test
    fun capturePaperToolTrayStatesWhenRequested() {
        val captureDirRaw = System.getProperty(CAPTURE_SCREENSHOTS_DIR_PROPERTY)?.trim().orEmpty()
        assumeTrue(
            "未指定 -D$CAPTURE_SCREENSHOTS_DIR_PROPERTY，跳过 Round 57 对比图抓拍",
            captureDirRaw.isNotEmpty(),
        )
        val outDir = File(captureDirRaw).apply { mkdirs() }
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val tactile = TactileEngine(appContext)
        val compactLayout = PaperJournalLayoutSafeAreaSpec.computeJournalSafeAreaLayout(
            viewportWidthDp = 360f,
            viewportHeightDp = 780f,
            safeArea = SafeAreaInsetsDp(topDp = 24f, bottomDp = 16f, startDp = 0f, endDp = 0f),
        )

        var isStickerOpen by mutableStateOf(false)
        composeRule.setContent {
            LifeCameraTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF2B241E))
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    PaperToolTray(
                        uiState = PaperJournalUiState(
                            activeTool = PaperBrushTool.FOUNTAIN_PEN,
                            selectedInkIndex = 2, // 朱红
                            isTrayExpanded = true,
                            isStickerPickerOpen = isStickerOpen,
                            strokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
                        ),
                        canUndo = true,
                        canRedo = false,
                        hasStrokes = true,
                        tactile = tactile,
                        onSelectTool = {},
                        onSelectInk = {},
                        onUndo = {},
                        onRedo = {},
                        onClearAll = {},
                        onCollapseTray = {},
                        layoutSpec = compactLayout,
                        undoDepth = 3,
                        redoDepth = 0,
                    )
                }
            }
        }
        val androidRule = composeRule as? AndroidComposeTestRule<*, *>
        assertNotNull("应可获取 Activity 根视图用于抓拍", androidRule)

        fun saveWindow(fileName: String) {
            composeRule.waitForIdle()
            val decorView = androidRule!!.activity.window.decorView
            val w = decorView.width.coerceAtLeast(1)
            val h = decorView.height.coerceAtLeast(1)
            val shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                decorView.draw(AndroidCanvas(bmp))
            }
            FileOutputStream(File(outDir, fileName)).use { stream ->
                shot.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            shot.recycle()
        }

        // 1. 笔刷态
        saveWindow("after_brush.png")

        // 2. 贴纸展开态
        composeRule.runOnIdle { isStickerOpen = true }
        composeRule.mainClock.advanceTimeBy(600L)
        saveWindow("after_sticker.png")
    }

    companion object {
        const val CAPTURE_SCREENSHOTS_DIR_PROPERTY: String = "captureScreenshotsDir"
    }
}

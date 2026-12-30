package com.lifecamera.app.ui.journal

import com.lifecamera.app.data.PaperJournalStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * iOS Paper 手账核心契约与原子持久化单元测试：
 * - 覆盖 5 种画具物理参数与语义完整性；
 * - 覆盖 9 枚精选高级手账墨水色盘；
 * - 覆盖速度-粗细物理映射（钢笔快写细锋/慢写饱满、橡皮擦恒定宽度、`NaN`/`Infinity`/负值防御）；
 * - 覆盖归一化坐标钳制（`0f..1f`）与异常值清洗；
 * - 覆盖有界撤销/重做/清空栈边界条件；
 * - 覆盖 UI 托盘状态机（选中上浮 `10dp`、收放切换、选墨水自动切出橡皮擦）；
 * - 覆盖 [PaperJournalStorage] 原子写入、JSON 往返、无数据空文档、路径穿越防御与损坏 JSON 安全自愈。
 */
class PaperJournalContractTest {

    @get:Rule
    val tempFolder: TemporaryFolder = TemporaryFolder()

    @Test
    fun fiveBrushToolsAndNineCuratedInkSwatchesMeetPhysicalSpecs() {
        val tools = PaperBrushTool.entries
        assertEquals("必须定义 5 种拟物画具", 5, tools.size)
        assertEquals(
            listOf(
                PaperBrushTool.FOUNTAIN_PEN,
                PaperBrushTool.MARKER,
                PaperBrushTool.PENCIL,
                PaperBrushTool.WATERCOLOR,
                PaperBrushTool.ERASER,
            ),
            tools,
        )

        for (tool in tools) {
            assertTrue("画具中文名不能为空: $tool", tool.displayName.isNotBlank())
            assertTrue("画具无障碍描述不能为空: $tool", tool.accessibilityDescription.isNotBlank())
            assertTrue("基础宽度必须为正有限值: $tool", tool.baseWidthNormalized.isFinite() && tool.baseWidthNormalized > 0f)
            assertTrue("透明度必须在 (0, 1] 内: $tool", tool.defaultOpacity in 0.05f..1f)
            assertTrue("最小倍率不得大于最大倍率: $tool", tool.minWidthMultiplier <= tool.maxWidthMultiplier)
        }

        // 差异化物理特征校验
        assertTrue("钢笔速度敏感度必须最高", PaperBrushTool.FOUNTAIN_PEN.velocitySensitivity >= 0.9f)
        assertTrue("马克笔应为半透明宽幅笔触", PaperBrushTool.MARKER.defaultOpacity in 0.30f..0.60f && PaperBrushTool.MARKER.baseWidthNormalized > PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized)
        assertTrue("水彩笔刷应为宽幅低不透明度柔边晕染", PaperBrushTool.WATERCOLOR.defaultOpacity <= 0.35f && PaperBrushTool.WATERCOLOR.baseWidthNormalized > PaperBrushTool.MARKER.baseWidthNormalized)
        assertTrue("橡皮擦必须标记 isEraser = true", PaperBrushTool.ERASER.isEraser)
        assertFalse("非橡皮擦画具 isEraser 必须为 false", PaperBrushTool.FOUNTAIN_PEN.isEraser)

        // 9 枚精选墨水色盘校验
        assertEquals("必须定义 9 枚精选高级手账墨水色盘", 9, PAPER_INK_PALETTE.size)
        val expectedNames = listOf("炭黑墨", "暖象牙", "朱红", "焦糖琥珀", "森林青", "普鲁士靛", "赤陶粉", "暖沙灰", "松石绿")
        assertEquals(expectedNames, PAPER_INK_PALETTE.map { it.name })
        assertEquals("9 枚墨水 ID 必须唯一", 9, PAPER_INK_PALETTE.map { it.id }.distinct().size)
    }

    @Test
    fun velocityToStrokeWidthMappingIsPhysicalAndDefendsNonFiniteInputs() {
        val minDim = 1080f

        // 钢笔：速度越快笔锋越细，慢速书写笔锋更丰润
        val slowFountain = PaperJournalContract.computeStrokeWidthPx(
            tool = PaperBrushTool.FOUNTAIN_PEN,
            velocityPxPerSec = 50f,
            canvasMinDimensionPx = minDim,
        )
        val midFountain = PaperJournalContract.computeStrokeWidthPx(
            tool = PaperBrushTool.FOUNTAIN_PEN,
            velocityPxPerSec = 900f,
            canvasMinDimensionPx = minDim,
        )
        val fastFountain = PaperJournalContract.computeStrokeWidthPx(
            tool = PaperBrushTool.FOUNTAIN_PEN,
            velocityPxPerSec = 2600f,
            canvasMinDimensionPx = minDim,
        )
        assertTrue("钢笔慢速应粗于中速 ($slowFountain > $midFountain)", slowFountain > midFountain)
        assertTrue("钢笔中速应粗于高速 ($midFountain > $fastFountain)", midFountain > fastFountain)

        // 橡皮擦：恒定笔宽不随速度抖动
        val slowEraser = PaperJournalContract.computeStrokeWidthPx(PaperBrushTool.ERASER, 10f, minDim)
        val fastEraser = PaperJournalContract.computeStrokeWidthPx(PaperBrushTool.ERASER, 3000f, minDim)
        assertEquals("橡皮擦笔宽应恒定", slowEraser, fastEraser, 0.001f)

        // NaN / Infinity / 负值防御
        val nanWidth = PaperJournalContract.computeStrokeWidthPx(
            tool = PaperBrushTool.FOUNTAIN_PEN,
            velocityPxPerSec = Float.NaN,
            canvasMinDimensionPx = Float.POSITIVE_INFINITY,
            baseScale = Float.NEGATIVE_INFINITY,
        )
        assertTrue("非有限输入必须安全产出有限合法笔宽", nanWidth.isFinite())
        assertTrue(
            "笔宽必须落在合法像素区间",
            nanWidth in PaperJournalContract.MIN_STROKE_WIDTH_PX..PaperJournalContract.MAX_STROKE_WIDTH_PX,
        )
    }

    @Test
    fun normalizedCoordinatesClampOutOfBoundsAndDefendNaNAndInfinity() {
        val rawPoint = JournalStrokePoint(
            x = Float.NaN,
            y = Float.POSITIVE_INFINITY,
            widthRatio = Float.NEGATIVE_INFINITY,
            timestampMs = -100L,
        ).sanitized()
        assertEquals(0.5f, rawPoint.x, 0.0001f)
        assertEquals(0.5f, rawPoint.y, 0.0001f)
        assertEquals(1.0f, rawPoint.widthRatio, 0.0001f)
        assertEquals(0L, rawPoint.timestampMs)

        val clampedLow = PaperJournalContract.toNormalizedPoint(
            pixelX = -120f,
            pixelY = -50f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 1500f,
        )
        assertEquals(0f, clampedLow.x, 0.0001f)
        assertEquals(0f, clampedLow.y, 0.0001f)

        val clampedHigh = PaperJournalContract.toNormalizedPoint(
            pixelX = 1400f,
            pixelY = 2500f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 1500f,
        )
        assertEquals(1f, clampedHigh.x, 0.0001f)
        assertEquals(1f, clampedHigh.y, 0.0001f)

        val zeroCanvas = PaperJournalContract.toNormalizedPoint(
            pixelX = 500f,
            pixelY = 500f,
            canvasWidthPx = 0f,
            canvasHeightPx = -10f,
        )
        assertEquals(0.5f, zeroCanvas.x, 0.0001f)
        assertEquals(0.5f, zeroCanvas.y, 0.0001f)
    }

    @Test
    fun undoStackSupportsUndoRedoClearAndBoundedHistoryLimit() {
        val stack = PaperJournalUndoStack(maxHistoryEntries = 3)
        assertFalse(stack.canUndo)
        assertFalse(stack.canRedo)
        assertTrue(stack.currentStrokes.isEmpty())

        // 连续提交 5 条笔迹，超过上限 3 步时应丢弃最老快照防内存膨胀
        for (i in 1..5) {
            stack.pushStroke(sampleStroke("s$i"))
        }
        assertEquals(5, stack.currentStrokes.size)
        assertTrue(stack.canUndo)
        assertFalse(stack.canRedo)
        assertEquals("撤销深度应受限于 maxHistoryEntries=3", 3, stack.undoDepth)

        // 连续撤销 3 次到达上限
        stack.undo()
        assertEquals(4, stack.currentStrokes.size)
        stack.undo()
        assertEquals(3, stack.currentStrokes.size)
        stack.undo()
        assertEquals(2, stack.currentStrokes.size)
        assertFalse("到达有界撤销栈底后不可再撤销", stack.canUndo)
        assertEquals(3, stack.redoDepth)

        // 重做 1 步后再提交新笔迹应清空剩余重做分支
        stack.redo()
        assertEquals(3, stack.currentStrokes.size)
        stack.pushStroke(sampleStroke("s_new"))
        assertEquals(4, stack.currentStrokes.size)
        assertFalse("提交新笔迹后必须清空重做栈", stack.canRedo)

        // 清空全部笔迹且支持撤销恢复
        stack.clear()
        assertTrue(stack.currentStrokes.isEmpty())
        assertTrue(stack.canUndo)
        stack.undo()
        assertEquals(4, stack.currentStrokes.size)
    }

    @Test
    fun uiStateMachineControlsToolLiftTrayCollapseAndInkSwitching() {
        val initial = PaperJournalUiState()
        assertTrue(initial.isTrayExpanded)
        assertEquals(PaperBrushTool.FOUNTAIN_PEN, initial.activeTool)
        assertEquals(
            PaperJournalContract.SELECTED_TOOL_ELEVATION_DP,
            initial.toolElevationDp(PaperBrushTool.FOUNTAIN_PEN),
            0.001f,
        )
        assertEquals(0f, initial.toolElevationDp(PaperBrushTool.MARKER), 0.001f)

        // 切换橡皮擦后，点击墨水色票应自动切回钢笔
        val erased = initial.selectTool(PaperBrushTool.ERASER)
        assertEquals(PaperBrushTool.ERASER, erased.activeTool)
        assertEquals(PaperJournalContract.SELECTED_TOOL_ELEVATION_DP, erased.toolElevationDp(PaperBrushTool.ERASER), 0.001f)

        val afterInk = erased.selectInk(2)
        assertEquals(PaperBrushTool.FOUNTAIN_PEN, afterInk.activeTool)
        assertEquals(2, afterInk.selectedInkIndex)
        assertEquals("朱红", afterInk.activeInk.name)

        // 托盘一键收放
        val collapsed = afterInk.toggleTray()
        assertFalse(collapsed.isTrayExpanded)
        val reopened = collapsed.toggleTray()
        assertTrue(reopened.isTrayExpanded)
    }

    @Test
    fun storageHandlesAtomicJsonRoundTripMissingFileAndCorruptedJsonSelfHealing() {
        val baseDir = tempFolder.newFolder("paper_journals")

        // 1. 无数据时返回空文档
        val emptyDoc = PaperJournalStorage.loadDocumentSync(baseDir, "photo_missing")
        assertEquals("photo_missing", emptyDoc.photoId)
        assertTrue(emptyDoc.strokes.isEmpty())

        // 2. 原子写入并完整往返解析
        val original = PaperJournalDocument(
            photoId = "photo_001",
            strokes = listOf(
                sampleStroke("stroke_a", PaperBrushTool.FOUNTAIN_PEN),
                sampleStroke("stroke_b", PaperBrushTool.WATERCOLOR),
            ),
            updatedAtMillis = 1_798_600_000_000L,
        )
        assertTrue("原子写入应返回 true", PaperJournalStorage.saveDocumentSync(baseDir, original))

        val loaded = PaperJournalStorage.loadDocumentSync(baseDir, "photo_001")
        assertEquals("photo_001", loaded.photoId)
        assertEquals(2, loaded.strokes.size)
        assertEquals(PaperBrushTool.FOUNTAIN_PEN, loaded.strokes[0].tool)
        assertEquals(PaperBrushTool.WATERCOLOR, loaded.strokes[1].tool)
        assertEquals(original.strokes[0].points.size, loaded.strokes[0].points.size)
        assertFalse(
            "原子提交后不应残留 .tmp 文件",
            File(baseDir, "photo_001.json.tmp").exists(),
        )

        // 3. 损坏 JSON 安全自愈不崩溃
        val corruptedFile = PaperJournalStorage.resolveDocumentFile(baseDir, "photo_corrupt")
        corruptedFile.writeText("{ broken json ::: not valid [", Charsets.UTF_8)
        val healed = PaperJournalStorage.loadDocumentSync(baseDir, "photo_corrupt")
        assertEquals("photo_corrupt", healed.photoId)
        assertTrue("损坏 JSON 必须安全自愈为空文档", healed.strokes.isEmpty())

        // 4. 路径穿越防御
        val traversalSafeName = PaperJournalStorage.sanitizePhotoIdForFilename("../../etc/passwd")
        assertFalse("文件名严禁包含路径穿越段", traversalSafeName.contains(".."))
        assertFalse("文件名严禁包含路径分隔符", traversalSafeName.contains('/'))
    }

    private fun sampleStroke(
        id: String,
        tool: PaperBrushTool = PaperBrushTool.FOUNTAIN_PEN,
    ): JournalStroke = JournalStroke(
        id = id,
        tool = tool,
        colorArgb = PAPER_INK_PALETTE[2].argb,
        baseWidthNormalized = tool.baseWidthNormalized,
        opacity = tool.defaultOpacity,
        points = listOf(
            JournalStrokePoint(x = 0.2f, y = 0.3f, widthRatio = 1.1f, timestampMs = 100L),
            JournalStrokePoint(x = 0.5f, y = 0.6f, widthRatio = 0.85f, timestampMs = 140L),
        ),
    )
}

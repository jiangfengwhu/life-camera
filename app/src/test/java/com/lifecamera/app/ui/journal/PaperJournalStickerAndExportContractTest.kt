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
 * 第 83 轮：iOS Paper 全屏手账贴纸/和纸胶带、自由文字便签与高清合成导出契约单元测试。
 */
class PaperJournalStickerAndExportContractTest {

    @get:Rule
    val tempFolder: TemporaryFolder = TemporaryFolder()

    @Test
    fun sixStickerKindsAndThreeTextFontStylesHaveValidSpecs() {
        val kinds = JournalStickerKind.entries
        assertEquals("必须定义 6 种无印风格极简实体贴纸", 6, kinds.size)
        assertEquals(
            listOf(
                JournalStickerKind.WASHI_TAPE_WARM,
                JournalStickerKind.DATE_STAMP,
                JournalStickerKind.WAX_SEAL,
                JournalStickerKind.POLAROID_CORNER,
                JournalStickerKind.STAR_MARK,
                JournalStickerKind.ARROW_DOODLE,
            ),
            kinds,
        )
        for (kind in kinds) {
            assertTrue("贴纸名称不能为空: $kind", kind.displayName.isNotBlank())
            assertTrue("贴纸无障碍描述不能为空: $kind", kind.accessibilityDescription.isNotBlank())
            assertTrue("贴纸宽度比例必须为正有限值: $kind", kind.widthRatioToMinDim.isFinite() && kind.widthRatioToMinDim > 0f)
            assertTrue("贴纸宽高比必须为正有限值: $kind", kind.aspectRatio.isFinite() && kind.aspectRatio > 0f)
        }

        val fonts = JournalTextFontStyle.entries
        assertEquals("必须定义 3 种手账文字便签字体样式", 3, fonts.size)
        assertEquals(
            listOf(
                JournalTextFontStyle.HANDWRITING_SERIF,
                JournalTextFontStyle.MODERN_SANS,
                JournalTextFontStyle.TYPEWRITER_MONO,
            ),
            fonts,
        )
    }

    @Test
    fun stickerAndTextNoteSanitizationClampsBoundsAndDefendsNaNAndInfinity() {
        val dirtySticker = JournalStickerItem(
            id = "  ",
            kind = JournalStickerKind.WASHI_TAPE_WARM,
            x = Float.NaN,
            y = Float.POSITIVE_INFINITY,
            scale = Float.NEGATIVE_INFINITY,
            rotationDeg = Float.NaN,
            colorArgb = 0xFFE9DFCE,
            label = "2026.12.30\u0000\u0007",
        ).sanitized()

        assertTrue("空 ID 必须自动生成有效 ID", dirtySticker.id.isNotBlank())
        assertEquals(0.5f, dirtySticker.x, 0.0001f)
        assertEquals(0.5f, dirtySticker.y, 0.0001f)
        assertEquals(1.0f, dirtySticker.scale, 0.0001f)
        assertEquals(0f, dirtySticker.rotationDeg, 0.0001f)
        assertEquals("2026.12.30", dirtySticker.label)

        // 越界坐标、缩放与角度折返钳制
        val outOfBoundsSticker = JournalStickerItem(
            id = "st_1",
            kind = JournalStickerKind.WAX_SEAL,
            x = -0.8f,
            y = 2.4f,
            scale = 9.9f,
            rotationDeg = 270f,
        ).sanitized()
        assertEquals(0f, outOfBoundsSticker.x, 0.0001f)
        assertEquals(1f, outOfBoundsSticker.y, 0.0001f)
        assertEquals(PaperJournalStickerAndExportContract.MAX_LAYER_SCALE, outOfBoundsSticker.scale, 0.0001f)
        assertEquals(-90f, outOfBoundsSticker.rotationDeg, 0.001f)

        val tinyScaleNote = JournalTextNoteItem(
            id = "note_1",
            x = 1.6f,
            y = -0.2f,
            text = "  微风轻拂\r\n午后光影\u0000  ",
            fontStyle = JournalTextFontStyle.TYPEWRITER_MONO,
            scale = 0.05f,
            rotationDeg = -210f,
        ).sanitized()
        assertEquals(1f, tinyScaleNote.x, 0.0001f)
        assertEquals(0f, tinyScaleNote.y, 0.0001f)
        assertEquals(PaperJournalStickerAndExportContract.MIN_LAYER_SCALE, tinyScaleNote.scale, 0.0001f)
        assertEquals(150f, tinyScaleNote.rotationDeg, 0.001f)
        assertEquals("微风轻拂\n午后光影", tinyScaleNote.text)

        // 增量变换防御 NaN/Infinity 与零宽高画布
        val transformed = PaperJournalStickerAndExportContract.applyStickerTransform(
            item = outOfBoundsSticker,
            deltaPxX = Float.NaN,
            deltaPxY = Float.POSITIVE_INFINITY,
            canvasWidthPx = 0f,
            canvasHeightPx = -10f,
            zoomFactor = Float.NaN,
            rotationDeltaDeg = Float.NEGATIVE_INFINITY,
        )
        assertTrue(transformed.x.isFinite() && transformed.x in 0f..1f)
        assertTrue(transformed.y.isFinite() && transformed.y in 0f..1f)
        assertTrue(transformed.scale in 0.5f..2.5f)
        assertTrue(transformed.rotationDeg in -180f..180f)
    }

    @Test
    fun unifiedUndoStackTracksStrokesStickersAndTextNotesInSingleTimeline() {
        val stack = PaperJournalUndoStack(maxHistoryEntries = 10)
        assertFalse(stack.canUndo)
        assertFalse(stack.canRedo)

        // 1. 新增笔迹
        stack.pushStroke(sampleStroke("s1"))
        assertEquals(1, stack.currentStrokes.size)

        // 2. 新增贴纸
        val sticker = JournalStickerItem(
            id = "st1",
            kind = JournalStickerKind.DATE_STAMP,
            x = 0.3f,
            y = 0.4f,
            label = "2026.12.30",
        )
        stack.addSticker(sticker)
        assertEquals(1, stack.currentStickers.size)

        // 3. 移动与旋转贴纸
        val movedSticker = sticker.copy(x = 0.7f, y = 0.6f, scale = 1.4f, rotationDeg = 18f)
        stack.updateSticker(movedSticker)
        assertEquals(0.7f, stack.currentStickers[0].x, 0.0001f)
        assertEquals(18f, stack.currentStickers[0].rotationDeg, 0.0001f)

        // 4. 新增并编辑文字便签
        val note = JournalTextNoteItem(
            id = "n1",
            x = 0.5f,
            y = 0.8f,
            text = "京都午后",
            fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
        )
        stack.addTextNote(note)
        stack.updateTextNote(note.copy(text = "鸭川微风", fontStyle = JournalTextFontStyle.TYPEWRITER_MONO))
        assertEquals("鸭川微风", stack.currentTextNotes[0].text)
        assertEquals(JournalTextFontStyle.TYPEWRITER_MONO, stack.currentTextNotes[0].fontStyle)

        // 5. 逐步撤销：编辑便签 -> 新增便签 -> 移动贴纸 -> 新增贴纸 -> 新增笔迹
        stack.undoSnapshot()
        assertEquals("京都午后", stack.currentTextNotes[0].text)

        stack.undoSnapshot()
        assertTrue(stack.currentTextNotes.isEmpty())
        assertEquals(0.7f, stack.currentStickers[0].x, 0.0001f)

        stack.undoSnapshot()
        assertEquals(0.3f, stack.currentStickers[0].x, 0.0001f)

        stack.undoSnapshot()
        assertTrue(stack.currentStickers.isEmpty())
        assertEquals(1, stack.currentStrokes.size)

        // 6. 重做恢复贴纸与移动
        stack.redoSnapshot()
        assertEquals(1, stack.currentStickers.size)
        stack.redoSnapshot()
        assertEquals(0.7f, stack.currentStickers[0].x, 0.0001f)

        // 7. 删除贴纸后可撤销恢复
        stack.removeSticker("st1")
        assertTrue(stack.currentStickers.isEmpty())
        stack.undoSnapshot()
        assertEquals(1, stack.currentStickers.size)

        // 8. 一键清空全部图层且支持撤销恢复
        stack.clearAll()
        assertTrue(stack.currentSnapshot.isEmpty)
        stack.undoSnapshot()
        assertEquals(1, stack.currentStrokes.size)
        assertEquals(1, stack.currentStickers.size)
    }

    @Test
    fun legacyRound80JsonDeserializesBackwardCompatiblyAndStickerOnlyDocPersists() {
        val baseDir = tempFolder.newFolder("paper_journals_compat")

        // 1. 模拟第 80 轮落盘的旧版 JSON（不含 stickers 与 textNotes 字段）
        val legacyJson = """
            {
              "version": 1,
              "photoId": "legacy_photo_80",
              "strokes": [
                {
                  "id": "stroke_legacy_1",
                  "tool": "FOUNTAIN_PEN",
                  "colorArgb": 4294307556,
                  "baseWidthNormalized": 0.0085,
                  "opacity": 0.96,
                  "points": [
                    {"x": 0.2, "y": 0.3, "widthRatio": 1.0, "timestampMs": 10},
                    {"x": 0.6, "y": 0.7, "widthRatio": 0.9, "timestampMs": 40}
                  ]
                }
              ],
              "updatedAtMillis": 1798600000000
            }
        """.trimIndent()

        val legacyFile = PaperJournalStorage.resolveDocumentFile(baseDir, "legacy_photo_80")
        legacyFile.writeText(legacyJson, Charsets.UTF_8)

        val loadedLegacy = PaperJournalStorage.loadDocumentSync(baseDir, "legacy_photo_80")
        assertEquals("legacy_photo_80", loadedLegacy.photoId)
        assertEquals(1, loadedLegacy.strokes.size)
        assertTrue("旧版 JSON 的 stickers 必须默认空列表", loadedLegacy.stickers.isEmpty())
        assertTrue("旧版 JSON 的 textNotes 必须默认空列表", loadedLegacy.textNotes.isEmpty())
        assertTrue(loadedLegacy.hasJournalContent)

        // 2. 仅包含贴纸与文字便签（0 笔迹）的新版文档也必须完整原子落盘与读回
        val stickerAndNoteDoc = PaperJournalDocument(
            photoId = "photo_83_layers",
            strokes = emptyList(),
            stickers = listOf(
                JournalStickerItem(
                    id = "st_washi",
                    kind = JournalStickerKind.WASHI_TAPE_WARM,
                    x = 0.25f,
                    y = 0.18f,
                    scale = 1.25f,
                    rotationDeg = -12f,
                ),
            ),
            textNotes = listOf(
                JournalTextNoteItem(
                    id = "note_main",
                    x = 0.52f,
                    y = 0.78f,
                    text = "无印时刻",
                    fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
                    scale = 1.15f,
                    rotationDeg = 3.5f,
                ),
            ),
            updatedAtMillis = 1_798_700_000_000L,
        )
        assertTrue(PaperJournalStorage.saveDocumentSync(baseDir, stickerAndNoteDoc))

        val loadedNew = PaperJournalStorage.loadDocumentSync(baseDir, "photo_83_layers")
        assertEquals(1, loadedNew.stickers.size)
        assertEquals(JournalStickerKind.WASHI_TAPE_WARM, loadedNew.stickers[0].kind)
        assertEquals(-12f, loadedNew.stickers[0].rotationDeg, 0.001f)
        assertEquals(1, loadedNew.textNotes.size)
        assertEquals("无印时刻", loadedNew.textNotes[0].text)
        assertEquals(JournalTextFontStyle.HANDWRITING_SERIF, loadedNew.textNotes[0].fontStyle)
    }

    @Test
    fun exportSpecEnforcesOomPixelBudgetBypassAndProportionalMapping() {
        val spec = PaperJournalExportSpec()

        // 1. 常规 4:3 高清照片（3000x4000 = 12MP）：长边超过 3840 应等比缩放且严格满足像素预算
        val dims4k = PaperJournalStickerAndExportContract.computeExportDimensions(
            sourceWidthPx = 3000,
            sourceHeightPx = 4000,
            spec = spec,
        )
        assertTrue("长边不得超过 3840", maxOf(dims4k.widthPx, dims4k.heightPx) <= spec.maxLongEdgePx)
        assertTrue("总像素不得超过 12MP 预算", dims4k.totalPixels <= spec.maxTotalPixels)
        val ratioDiff = kotlin.math.abs(dims4k.widthPx.toFloat() / dims4k.heightPx - 3000f / 4000f)
        assertTrue("导出尺寸必须保持原图长宽比 ($ratioDiff)", ratioDiff < 0.01f)

        // 2. 超高像素 48MP 照片（6000x8000）：严防 OOM 并计算 2 次幂降采样
        val dims48mp = PaperJournalStickerAndExportContract.computeExportDimensions(
            sourceWidthPx = 6000,
            sourceHeightPx = 8000,
            spec = spec,
        )
        assertTrue("48MP 导出总像素必须受限于安全预算", dims48mp.totalPixels <= spec.maxTotalPixels)
        assertTrue("48MP 导出内存必须控制在 48MB 以内", PaperJournalStickerAndExportContract.estimateExportBitmapBytes(dims48mp) <= spec.maxTotalPixels * 4L)
        assertTrue("inSampleSize 必须为 2 的幂次且 >= 2", dims48mp.inSampleSize >= 2 && (dims48mp.inSampleSize and (dims48mp.inSampleSize - 1)) == 0)

        // 3. 普通 1080x1440 照片：零放大直出原分辨率
        val dimsNormal = PaperJournalStickerAndExportContract.computeExportDimensions(
            sourceWidthPx = 1080,
            sourceHeightPx = 1440,
            spec = spec,
        )
        assertEquals(1080, dimsNormal.widthPx)
        assertEquals(1440, dimsNormal.heightPx)
        assertEquals(1, dimsNormal.inSampleSize)

        // 4. 无手账创作时必须快速直通原图导出（零重编码）
        assertTrue(PaperJournalStickerAndExportContract.shouldBypassComposition(PaperJournalDocument.empty("p1")))
        assertFalse(
            PaperJournalStickerAndExportContract.shouldBypassComposition(
                PaperJournalDocument(
                    photoId = "p1",
                    stickers = listOf(JournalStickerItem(id = "s", kind = JournalStickerKind.STAR_MARK)),
                ),
            ),
        )

        // 5. 归一化坐标与贴纸/字号跨分辨率等比映射校验
        val (px1, py1) = PaperJournalStickerAndExportContract.mapNormalizedToExportPx(0.25f, 0.75f, 2000, 3000)
        assertEquals(500f, px1, 0.01f)
        assertEquals(2250f, py1, 0.01f)

        val (sw1, _) = PaperJournalStickerAndExportContract.computeStickerSizePx(JournalStickerKind.WASHI_TAPE_WARM, 1000f, 1.0f)
        val (sw2, _) = PaperJournalStickerAndExportContract.computeStickerSizePx(JournalStickerKind.WASHI_TAPE_WARM, 2000f, 1.0f)
        assertEquals("贴纸导出尺寸必须与画布短边严格等比放缩", sw1 * 2f, sw2, 0.01f)

        val f1 = PaperJournalStickerAndExportContract.computeTextNoteFontSizePx(1000f, 1.0f)
        val f2 = PaperJournalStickerAndExportContract.computeTextNoteFontSizePx(2000f, 1.0f)
        assertEquals("便签字号必须与画布短边严格等比放缩", f1 * 2f, f2, 0.01f)
    }

    @Test
    fun sourceFilesRespectZeroFadeAndExporterIntegrationRedLines() {
        val journalFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalStickerAndExportContract.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalExporter.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        for (path in journalFiles) {
            val file = File(path)
            assertTrue("源码文件必须存在: $path", file.exists())
            val src = file.readText(Charsets.UTF_8)
            assertFalse("$path 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$path 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$path 严禁使用 Crossfade(", src.contains("Crossfade("))
            assertFalse("$path 严禁出现 PICO · 35MM", src.contains("PICO · 35MM"))
        }

        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 PaperJournalExporter.exportToSystemGallery",
            detailSrc.contains("PaperJournalExporter.exportToSystemGallery("),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 PaperJournalExporter.createShareableJournalUri",
            detailSrc.contains("PaperJournalExporter.createShareableJournalUri("),
        )

        val proguardSrc = File("proguard-rules.pro").readText()
        assertTrue("proguard-rules.pro 必须保活 JournalStickerItem", proguardSrc.contains("JournalStickerItem"))
        assertTrue("proguard-rules.pro 必须保活 JournalTextNoteItem", proguardSrc.contains("JournalTextNoteItem"))
    }

    private fun sampleStroke(id: String): JournalStroke = JournalStroke(
        id = id,
        tool = PaperBrushTool.FOUNTAIN_PEN,
        colorArgb = PAPER_INK_PALETTE[1].argb,
        baseWidthNormalized = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
        opacity = PaperBrushTool.FOUNTAIN_PEN.defaultOpacity,
        points = listOf(
            JournalStrokePoint(x = 0.2f, y = 0.2f, widthRatio = 1.0f, timestampMs = 10L),
            JournalStrokePoint(x = 0.5f, y = 0.5f, widthRatio = 0.9f, timestampMs = 40L),
        ),
    )
}

package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.ui.journal.JournalStickerItem
import com.lifecamera.app.ui.journal.JournalStickerKind
import com.lifecamera.app.ui.journal.JournalStroke
import com.lifecamera.app.ui.journal.JournalStrokePoint
import com.lifecamera.app.ui.journal.JournalTextFontStyle
import com.lifecamera.app.ui.journal.JournalTextNoteItem
import com.lifecamera.app.ui.journal.PaperBrushTool
import com.lifecamera.app.ui.journal.PaperJournalDocument
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 第 85 轮 · 首页 3D 博物馆画框与 iOS Paper 手账联动渲染及零卡顿缓存契约单元测试：
 * 1. 槽位可见性门控（`|slotOffset| <= 1`、显影中隐藏、空文档跳过、非法浮点偏移防御）；
 * 2. 非法尺寸/`NaN`/`Infinity` 缩放比例防御与等比预算校验；
 * 3. 有界 LRU 缓存淘汰策略（容量 32）、`journalRevision` 单调递增与低内存清空；
 * 4. 源码红线审计（首页零 UI 文字、零主线程同步读盘、物理装裱层级顺序、零 `fadeIn`/`fadeOut`/`Crossfade`）。
 */
class MuseumFrameJournalPreviewContractTest {

    @Before
    fun setUp() {
        PaperJournalStorage.clearMemoryCache()
    }

    @After
    fun tearDown() {
        PaperJournalStorage.clearMemoryCache()
    }

    private fun sampleStrokeDocument(photoId: String = "photo_stroke"): PaperJournalDocument =
        PaperJournalDocument(
            photoId = photoId,
            strokes = listOf(
                JournalStroke(
                    id = "s1",
                    tool = PaperBrushTool.FOUNTAIN_PEN,
                    colorArgb = 0xFFF5EFE4,
                    baseWidthNormalized = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
                    opacity = PaperBrushTool.FOUNTAIN_PEN.defaultOpacity,
                    points = listOf(
                        JournalStrokePoint(0.2f, 0.3f, 1.0f, 10L),
                        JournalStrokePoint(0.6f, 0.7f, 0.8f, 30L),
                    ),
                ),
            ),
            updatedAtMillis = 1_735_550_000_000L,
        )

    private fun sampleStickerOnlyDocument(photoId: String = "photo_sticker"): PaperJournalDocument =
        PaperJournalDocument(
            photoId = photoId,
            stickers = listOf(
                JournalStickerItem(
                    id = "st1",
                    kind = JournalStickerKind.WASHI_TAPE_WARM,
                    x = 0.5f,
                    y = 0.2f,
                ),
            ),
        )

    private fun sampleTextNoteOnlyDocument(photoId: String = "photo_note"): PaperJournalDocument =
        PaperJournalDocument(
            photoId = photoId,
            textNotes = listOf(
                JournalTextNoteItem(
                    id = "n1",
                    x = 0.5f,
                    y = 0.8f,
                    text = "冬日微光",
                    fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
                ),
            ),
        )

    @Test
    fun visibilityGuard_allowsOnlyAdjacentVisibleSlotsAndHidesWhenDevelopingOrEmpty() {
        val strokeDoc = sampleStrokeDocument()
        val stickerDoc = sampleStickerOnlyDocument()
        val noteDoc = sampleTextNoteOnlyDocument()
        val emptyDoc = PaperJournalDocument.empty("empty_photo")

        // 中心与紧邻 ±1 槽位放行
        assertTrue(MuseumFrameJournalPreviewContract.shouldLoadJournalDocumentForSlot(0))
        assertTrue(MuseumFrameJournalPreviewContract.shouldLoadJournalDocumentForSlot(-1))
        assertTrue(MuseumFrameJournalPreviewContract.shouldLoadJournalDocumentForSlot(1))
        assertFalse(MuseumFrameJournalPreviewContract.shouldLoadJournalDocumentForSlot(-2))
        assertFalse(MuseumFrameJournalPreviewContract.shouldLoadJournalDocumentForSlot(2))

        for (doc in listOf(strokeDoc, stickerDoc, noteDoc)) {
            assertTrue(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(doc, slotOffset = 0))
            assertTrue(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(doc, slotOffset = -1))
            assertTrue(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(doc, slotOffset = 1))
            assertFalse(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(doc, slotOffset = -2))
            assertFalse(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(doc, slotOffset = 2))
            // 显影中自动隐藏
            assertFalse(
                MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(
                    document = doc,
                    slotOffset = 0,
                    isDeveloping = true,
                ),
            )
        }

        // 空文档或 null 跳过
        assertFalse(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(null, slotOffset = 0))
        assertFalse(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(emptyDoc, slotOffset = 0))

        // 浮点偏移与 NaN / Infinity 防御
        assertTrue(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(strokeDoc, slotOffset = 0.0f))
        assertTrue(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(strokeDoc, slotOffset = -1.0f))
        assertTrue(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(strokeDoc, slotOffset = 1.0f))
        assertFalse(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(strokeDoc, slotOffset = 1.05f))
        assertFalse(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(strokeDoc, slotOffset = Float.NaN))
        assertFalse(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(strokeDoc, slotOffset = Float.POSITIVE_INFINITY))
        assertFalse(MuseumFrameJournalPreviewContract.shouldRenderJournalOverlayInFrame(strokeDoc, slotOffset = Float.NEGATIVE_INFINITY))
    }

    @Test
    fun previewBudget_defendsInvalidDimensionsAndComputesBoundedProportionalScales() {
        val invalidInputs = listOf(
            0f to 300f,
            300f to 0f,
            -120f to 400f,
            400f to -10f,
            1.5f to 400f,
            Float.NaN to 400f,
            400f to Float.NaN,
            Float.POSITIVE_INFINITY to 400f,
            400f to Float.NEGATIVE_INFINITY,
        )
        for ((w, h) in invalidInputs) {
            val budget = MuseumFrameJournalPreviewContract.computeFrameJournalPreviewBudget(
                innerWidthPx = w,
                innerHeightPx = h,
                density = 3f,
            )
            assertFalse("非法尺寸 ($w x $h) 不得进入绘制阶段", budget.isRenderable)
            assertEquals(0f, budget.scaleRatioToReference, 0.0001f)
        }

        // 正常手机画框内窗尺寸（约 240dp x 320dp @ 3x）与全屏对比
        val compactFrame = MuseumFrameJournalPreviewContract.computeFrameJournalPreviewBudget(
            innerWidthPx = 720f,
            innerHeightPx = 960f,
            density = 3f,
        )
        assertTrue(compactFrame.isRenderable)
        assertEquals(720f, compactFrame.minDimensionPx, 0.001f)
        assertTrue(
            "内窗缩放比例应在安全区间内",
            compactFrame.scaleRatioToReference in MuseumFrameJournalPreviewContract.MIN_PREVIEW_SCALE_RATIO..MuseumFrameJournalPreviewContract.MAX_PREVIEW_SCALE_RATIO,
        )
        assertTrue(compactFrame.minStrokeWidthPx >= MuseumFrameJournalPreviewContract.MIN_FRAME_STROKE_WIDTH_PX)
        assertTrue(compactFrame.maxStrokeWidthPx >= compactFrame.minStrokeWidthPx)
        assertEquals(compactFrame.scaleRatioToReference, compactFrame.stickerScaleMultiplier, 0.0001f)
        assertEquals(compactFrame.scaleRatioToReference, compactFrame.textNoteScaleMultiplier, 0.0001f)

        // 非法 density（NaN / 0 / 负值）安全回退为 1f，不产生 NaN
        val badDensityBudget = MuseumFrameJournalPreviewContract.computeFrameJournalPreviewBudget(
            innerWidthPx = 400f,
            innerHeightPx = 500f,
            density = Float.NaN,
        )
        assertTrue(badDensityBudget.isRenderable)
        assertTrue(badDensityBudget.scaleRatioToReference.isFinite())
        assertTrue(badDensityBudget.minStrokeWidthPx.isFinite())
    }

    @Test
    fun storageLruCache_enforcesCapacityEvictionMonotonicRevisionAndLowMemoryClear() {
        val tempDir = Files.createTempDirectory("paper_journal_cache_test").toFile()
        try {
            val capacity = PaperJournalStorage.MAX_MEMORY_CACHE_ENTRIES
            assertEquals(32, capacity)
            assertEquals(32, PaperJournalMemoryCacheContract.DEFAULT_MAX_CACHE_ENTRIES)

            val initialRev = PaperJournalStorage.journalRevision.value
            // 依次保存 32 份文档填满有界 LRU
            for (i in 0 until capacity) {
                val id = "photo_$i"
                assertTrue(PaperJournalStorage.saveDocumentSync(tempDir, sampleStrokeDocument(id)))
            }
            assertEquals(capacity, PaperJournalStorage.cachedEntryCount())
            assertEquals(initialRev + capacity, PaperJournalStorage.journalRevision.value)

            // 访问 photo_0 使其刷新为最近使用，随后写入第 33 份文档应淘汰 photo_1 而保留 photo_0
            assertNotNull("photo_0 应命中缓存", PaperJournalStorage.peekCachedDocument("photo_0"))
            assertTrue(PaperJournalStorage.saveDocumentSync(tempDir, sampleStrokeDocument("photo_overflow")))
            assertEquals(capacity, PaperJournalStorage.cachedEntryCount())
            assertNotNull("最近访问的 photo_0 应被 LRU 保活", PaperJournalStorage.peekCachedDocument("photo_0"))
            assertNull("最久未访问的 photo_1 应被 LRU 淘汰", PaperJournalStorage.peekCachedDocument("photo_1"))
            assertNotNull("新写入的 photo_overflow 应命中缓存", PaperJournalStorage.peekCachedDocument("photo_overflow"))

            // 删除操作应将缓存更新为空文档并单调递增 revision
            val revBeforeDelete = PaperJournalStorage.journalRevision.value
            assertTrue(PaperJournalStorage.deleteDocumentSync(tempDir, "photo_overflow"))
            assertTrue(
                "删除成功后 revision 必须单调递增",
                PaperJournalStorage.journalRevision.value > revBeforeDelete,
            )
            val afterDeleteCached = PaperJournalStorage.peekCachedDocument("photo_overflow")
            assertNotNull("删除后应写入空文档负缓存避免重复读盘", afterDeleteCached)
            assertFalse("删除后的缓存文档应无内容", afterDeleteCached!!.hasJournalContent)

            // loadDocumentCachedSync 命中缓存时返回内存对象；清空缓存后回退读盘并回填
            PaperJournalStorage.clearMemoryCache()
            assertEquals(0, PaperJournalStorage.cachedEntryCount())
            assertNull(PaperJournalStorage.peekCachedDocument("photo_0"))

            val reloaded = PaperJournalStorage.loadDocumentCachedSync(tempDir, "photo_0")
            assertTrue("清空内存缓存后应能从磁盘重新加载并回填", reloaded.hasJournalContent)
            assertEquals(1, PaperJournalStorage.cachedEntryCount())
            assertNotNull(PaperJournalStorage.peekCachedDocument("photo_0"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun sourceRedlines_enforceZeroUiTextZeroMainThreadSyncIoPhysicalLayerOrderAndZeroFade() {
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        val overlaySrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt").readText()
        val appSrc = File("src/main/java/com/lifecamera/app/LifeCameraApplication.kt").readText()

        // 1. 首页画廊严禁主线程同步读盘，必须使用 peekCachedDocument + loadDocumentCached + journalRevision
        assertFalse(
            "MuseumGalleryScreen 严禁调用同步读盘 loadDocumentSync",
            gallerySrc.contains("loadDocumentSync("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须订阅 PaperJournalStorage.journalRevision",
            gallerySrc.contains("PaperJournalStorage.journalRevision"),
        )
        assertTrue(
            "MuseumGalleryScreen 必须使用非阻塞内存快查 peekCachedDocument",
            gallerySrc.contains("PaperJournalStorage.peekCachedDocument("),
        )
        assertTrue(
            "MuseumGalleryScreen 必须使用异步缓存加载 loadDocumentCached",
            gallerySrc.contains("PaperJournalStorage.loadDocumentCached("),
        )

        // 2. 首页主渲染路径 100% 零 UI 文字、零 PICO · 35MM
        val galleryMainBody = extractTopLevelFunctionBody(gallerySrc, "fun MuseumGalleryScreen(")
        assertTrue(galleryMainBody.isNotEmpty())
        assertFalse(
            "MuseumGalleryScreen 主路径严禁调用 Text(",
            Regex("""\bText\s*\(""").containsMatchIn(stripComments(galleryMainBody)),
        )
        assertFalse("严禁残留 PICO · 35MM", gallerySrc.contains("PICO · 35MM"))
        assertFalse("严禁残留 PICO · 35MM", frameSrc.contains("PICO · 35MM"))

        // 3. 物理装裱层级顺序：AsyncImage（照片原图） < PaperJournalReadOnlyOverlay（手账） < computeMatRabbetShadowSpec（卡纸内槽阴影 & 光学玻璃反光）
        val photoIdx = frameSrc.indexOf("AsyncImage(")
        val journalIdx = frameSrc.indexOf("PaperJournalReadOnlyOverlay(")
        val rabbetIdx = frameSrc.indexOf("computeMatRabbetShadowSpec(", startIndex = photoIdx.coerceAtLeast(0))
        assertTrue("MuseumArtworkFrame 必须渲染 AsyncImage", photoIdx > 0)
        assertTrue("MuseumArtworkFrame 必须挂载 PaperJournalReadOnlyOverlay", journalIdx > photoIdx)
        assertTrue(
            "PaperJournalReadOnlyOverlay 必须位于 45° 卡纸内槽阴影与防眩光光学玻璃掠射反光之下",
            rabbetIdx > journalIdx,
        )

        // 4. 只读渲染层零手势监听且使用 drawWithCache 缓存静态笔迹路径
        val readOnlyBody = extractTopLevelFunctionBody(overlaySrc, "fun PaperJournalReadOnlyOverlay(")
        assertTrue("必须抽取公开的 PaperJournalReadOnlyOverlay", readOnlyBody.isNotEmpty())
        assertFalse("PaperJournalReadOnlyOverlay 必须零手势监听（禁止 pointerInput）", readOnlyBody.contains("pointerInput"))
        assertFalse("PaperJournalReadOnlyOverlay 必须零点击交互（禁止 clickable）", readOnlyBody.contains("clickable"))
        assertTrue("PaperJournalReadOnlyOverlay 必须使用 drawWithCache 缓存静态笔迹路径", readOnlyBody.contains(".drawWithCache"))
        assertTrue("PaperJournalReadOnlyOverlay 必须启用离屏合成隔离橡皮擦", readOnlyBody.contains("CompositingStrategy.Offscreen"))

        // 5. LifeCameraApplication 接入低内存清理回调
        assertTrue(
            "LifeCameraApplication 必须在低内存回调中清理 PaperJournalStorage 内存缓存",
            appSrc.contains("PaperJournalStorage.clearMemoryCache()"),
        )

        // 6. 零 fadeIn / fadeOut / Crossfade
        val forbiddenFadeRegex = Regex("""\b(fadeIn|fadeOut|Crossfade)\s*\(""")
        val targetFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumFrameJournalPreviewContract.kt",
            "src/main/java/com/lifecamera/app/data/PaperJournalStorage.kt",
            "src/main/java/com/lifecamera/app/ui/journal/PaperJournalCanvasOverlay.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/LifeCameraApplication.kt",
        )
        for (path in targetFiles) {
            val content = stripComments(File(path).readText())
            assertFalse("文件 $path 严禁使用 fadeIn/fadeOut/Crossfade", forbiddenFadeRegex.containsMatchIn(content))
        }
    }

    private fun extractTopLevelFunctionBody(source: String, signature: String): String {
        val startIdx = source.indexOf(signature)
        if (startIdx < 0) return ""
        val openBraceIdx = source.indexOf('{', startIdx)
        if (openBraceIdx < 0) return ""
        var depth = 0
        for (i in openBraceIdx until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return source.substring(startIdx, i + 1)
                    }
                }
            }
        }
        return ""
    }

    private fun stripComments(source: String): String {
        val withoutBlockComments = source.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        return withoutBlockComments.replace(Regex("//[^\\n]*"), "")
    }
}

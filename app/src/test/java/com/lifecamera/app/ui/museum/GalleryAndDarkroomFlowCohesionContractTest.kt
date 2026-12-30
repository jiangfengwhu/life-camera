package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.journal.JournalStickerItem
import com.lifecamera.app.ui.journal.JournalStickerKind
import com.lifecamera.app.ui.journal.JournalStroke
import com.lifecamera.app.ui.journal.JournalStrokePoint
import com.lifecamera.app.ui.journal.JournalTextFontStyle
import com.lifecamera.app.ui.journal.JournalTextNoteItem
import com.lifecamera.app.ui.journal.PaperBrushTool
import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第 87 轮 · 画廊×手账×暗房全链路物理连贯性契约单元测试与源码红线审计：
 * 1. 3D 画框内窗微景深视差（[FrameInnerDepthParallaxSpec]）：最大钳位 `±3.5dp`、`1.035×` 防露黑预放大、
 *    非中心槽位 / 显影中 / `THERMAL_GUARD` 热降级静默与 `NaN`/`Infinity` 输入全量防御；
 * 2. 详情页翻页归位同步（[DetailReturnDeckSyncSpec]）：精确索引对齐、越界自动安全钳位与微震触发条件；
 * 3. 暗房手账墨点（[DarkroomJournalInkDotSpec]）：`4.dp` 暖象牙微光墨点、非空手账显现与多选态/序号标互斥规则；
 * 4. 全链路源码红线审计：零主线程同步磁盘 I/O、零 `fadeIn`/`fadeOut`/`Crossfade`、首页零 UI 文字、零 `PICO · 35MM`。
 */
class GalleryAndDarkroomFlowCohesionContractTest {

    private fun sampleStrokeDocument(photoId: String = "photo_1"): PaperJournalDocument =
        PaperJournalDocument(
            photoId = photoId,
            strokes = listOf(
                JournalStroke(
                    id = "stroke_1",
                    tool = PaperBrushTool.FOUNTAIN_PEN,
                    colorArgb = 0xFFF5EFE4,
                    baseWidthNormalized = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
                    opacity = PaperBrushTool.FOUNTAIN_PEN.defaultOpacity,
                    points = listOf(
                        JournalStrokePoint(0.2f, 0.25f, 1.0f, 10L),
                        JournalStrokePoint(0.7f, 0.65f, 0.85f, 32L),
                    ),
                ),
            ),
        )

    private fun sampleStickerDocument(photoId: String = "photo_2"): PaperJournalDocument =
        PaperJournalDocument(
            photoId = photoId,
            stickers = listOf(
                JournalStickerItem(
                    id = "sticker_1",
                    kind = JournalStickerKind.WASHI_TAPE_WARM,
                    x = 0.5f,
                    y = 0.2f,
                ),
            ),
        )

    private fun sampleTextNoteDocument(photoId: String = "photo_3"): PaperJournalDocument =
        PaperJournalDocument(
            photoId = photoId,
            textNotes = listOf(
                JournalTextNoteItem(
                    id = "note_1",
                    x = 0.5f,
                    y = 0.8f,
                    text = "晚风微光",
                    fontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
                ),
            ),
        )

    @Test
    fun frameInnerDepthParallax_clampsOffsetAndEnforcesSafeOverscanAndGuards() {
        // 1. 中心主卡正常拖拽与陀螺仪输入：启用 1.035× 防露黑预放大，位移在 ±3.5dp 内
        val active = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
            deckSlotOffset = 0.5f,
            gyroTiltX = 0.4f,
            gyroTiltY = -0.5f,
            isCenterSlot = true,
            isDeveloping = false,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertTrue(active.isActive)
        assertEquals(
            GalleryAndDarkroomFlowCohesionContract.SAFE_INNER_OVERSCAN_SCALE,
            active.overscanScale,
            0.0001f,
        )
        assertEquals(1.035f, active.overscanScale, 0.0001f)
        assertTrue(active.offsetXDp in -3.5f..3.5f)
        assertTrue(active.offsetYDp in -3.5f..3.5f)
        assertTrue("水平反向拖拽与陀螺仪叠加应产生非零微景深位移", active.offsetXDp != 0f)
        assertTrue("垂直陀螺仪微倾应产生非零微景深位移", active.offsetYDp < 0f)

        // 2. 极端大输入：双向严格钳位在 ±3.5dp
        val extremePos = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
            deckSlotOffset = -99f,
            gyroTiltX = 99f,
            gyroTiltY = 99f,
            isCenterSlot = true,
            isDeveloping = false,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertEquals(3.5f, extremePos.offsetXDp, 0.0001f)
        assertEquals(3.5f, extremePos.offsetYDp, 0.0001f)
        assertEquals(1.035f, extremePos.overscanScale, 0.0001f)

        val extremeNeg = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
            deckSlotOffset = 99f,
            gyroTiltX = -99f,
            gyroTiltY = -99f,
            isCenterSlot = true,
            isDeveloping = false,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertEquals(-3.5f, extremeNeg.offsetXDp, 0.0001f)
        assertEquals(-3.5f, extremeNeg.offsetYDp, 0.0001f)
        assertEquals(1.035f, extremeNeg.overscanScale, 0.0001f)

        // 3. 非中心槽位 / 显影中 / THERMAL_GUARD 严格静默归零
        val sideCard = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
            deckSlotOffset = 0.6f,
            gyroTiltX = 0.8f,
            gyroTiltY = 0.8f,
            isCenterSlot = false,
            isDeveloping = false,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertEquals(FrameInnerDepthParallaxSpec.IDENTITY, sideCard)
        assertFalse(sideCard.isActive)
        assertEquals(1.0f, sideCard.overscanScale, 0.0001f)

        val developing = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
            deckSlotOffset = 0.6f,
            gyroTiltX = 0.8f,
            gyroTiltY = 0.8f,
            isCenterSlot = true,
            isDeveloping = true,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertEquals(FrameInnerDepthParallaxSpec.IDENTITY, developing)

        val thermalGuard = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
            deckSlotOffset = 0.6f,
            gyroTiltX = 0.8f,
            gyroTiltY = 0.8f,
            isCenterSlot = true,
            isDeveloping = false,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertEquals(FrameInnerDepthParallaxSpec.IDENTITY, thermalGuard)

        // 4. NaN / Infinity 全量防御，绝不产生非有限值
        val nonFiniteInputs = listOf(
            Triple(Float.NaN, 0.5f, 0.5f),
            Triple(0.5f, Float.POSITIVE_INFINITY, 0.5f),
            Triple(0.5f, 0.5f, Float.NEGATIVE_INFINITY),
            Triple(Float.NaN, Float.NaN, Float.NaN),
        )
        for ((deckOffset, tiltX, tiltY) in nonFiniteInputs) {
            val spec = GalleryAndDarkroomFlowCohesionContract.computeFrameInnerDepthParallax(
                deckSlotOffset = deckOffset,
                gyroTiltX = tiltX,
                gyroTiltY = tiltY,
                isCenterSlot = true,
                isDeveloping = false,
                renderTier = CraftRenderTier.ULTRA,
            )
            assertTrue("offsetXDp 必须为有限值", spec.offsetXDp.isFinite())
            assertTrue("offsetYDp 必须为有限值", spec.offsetYDp.isFinite())
            assertTrue("overscanScale 必须为有限值", spec.overscanScale.isFinite())
            assertTrue(spec.offsetXDp in -3.5f..3.5f)
            assertTrue(spec.offsetYDp in -3.5f..3.5f)
        }
    }

    @Test
    fun detailReturnDeckSync_alignsIndexClampsBoundsAndGatesReturnDetent() {
        // 1. 详情页未翻页（入口 == 返回索引）：不同步、不触发归位微震
        val unchanged = GalleryAndDarkroomFlowCohesionContract.computeDetailReturnDeckSync(
            entryIndex = 2,
            currentDetailIndex = 2,
            totalCount = 6,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertEquals(2, unchanged.entryIndex)
        assertEquals(2, unchanged.returnIndex)
        assertFalse(unchanged.shouldSyncDeckIndex)
        assertFalse(unchanged.shouldPlayReturnDetent)
        assertEquals(0, unchanged.indexDelta)

        // 2. 详情页翻页至不同展品：触发精确归位同步与轻柔回弹微震
        val paged = GalleryAndDarkroomFlowCohesionContract.computeDetailReturnDeckSync(
            entryIndex = 1,
            currentDetailIndex = 4,
            totalCount = 6,
            renderTier = CraftRenderTier.ULTRA,
        )
        assertEquals(1, paged.entryIndex)
        assertEquals(4, paged.returnIndex)
        assertTrue(paged.shouldSyncDeckIndex)
        assertTrue(paged.shouldPlayReturnDetent)
        assertEquals(3, paged.indexDelta)

        // 3. THERMAL_GUARD 热降级态：仍同步卡组索引，但静默归位微震
        val pagedThermal = GalleryAndDarkroomFlowCohesionContract.computeDetailReturnDeckSync(
            entryIndex = 4,
            currentDetailIndex = 0,
            totalCount = 6,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertEquals(0, pagedThermal.returnIndex)
        assertTrue(pagedThermal.shouldSyncDeckIndex)
        assertFalse(pagedThermal.shouldPlayReturnDetent)
        assertEquals(-4, pagedThermal.indexDelta)

        // 4. 越界索引自动安全钳位
        val clamped = GalleryAndDarkroomFlowCohesionContract.computeDetailReturnDeckSync(
            entryIndex = -5,
            currentDetailIndex = 99,
            totalCount = 5,
            renderTier = CraftRenderTier.BALANCED,
        )
        assertEquals(0, clamped.entryIndex)
        assertEquals(4, clamped.returnIndex)
        assertTrue(clamped.shouldSyncDeckIndex)
        assertTrue(clamped.shouldPlayReturnDetent)

        // 5. 空图库安全归零
        val empty = GalleryAndDarkroomFlowCohesionContract.computeDetailReturnDeckSync(
            entryIndex = 2,
            currentDetailIndex = 3,
            totalCount = 0,
        )
        assertEquals(0, empty.entryIndex)
        assertEquals(0, empty.returnIndex)
        assertFalse(empty.shouldSyncDeckIndex)
        assertFalse(empty.shouldPlayReturnDetent)
    }

    @Test
    fun darkroomJournalInkDot_respectsNonEmptyContentAndMultiSelectExclusion() {
        val emptyDoc = PaperJournalDocument.empty("empty_photo")
        val nonEmptyDocs = listOf(
            sampleStrokeDocument(),
            sampleStickerDocument(),
            sampleTextNoteDocument(),
        )

        // 1. 非空手账 + 非多选态 + 无选中序号：显现 4.dp 暖象牙墨点
        for (doc in nonEmptyDocs) {
            val spec = GalleryAndDarkroomFlowCohesionContract.computeDarkroomJournalInkDotSpec(
                cachedDocument = doc,
                isMultiSelectMode = false,
                selectionOrdinal = null,
            )
            assertTrue("非空手账在普通暗房网格态应显示墨点", spec.visible)
            assertEquals(4.0f, spec.dotDiameterDp, 0.001f)
            assertEquals(
                GalleryAndDarkroomFlowCohesionContract.DARKROOM_INK_DOT_WARM_IVORY_ARGB,
                spec.dotColorArgb,
            )
        }

        // 2. 空手账或缓存未命中（null）：绝不显示
        assertFalse(
            GalleryAndDarkroomFlowCohesionContract.computeDarkroomJournalInkDotSpec(
                cachedDocument = null,
                isMultiSelectMode = false,
                selectionOrdinal = null,
            ).visible,
        )
        assertFalse(
            GalleryAndDarkroomFlowCohesionContract.computeDarkroomJournalInkDotSpec(
                cachedDocument = emptyDoc,
                isMultiSelectMode = false,
                selectionOrdinal = null,
            ).visible,
        )

        // 3. 多选态或选中序号标出现时：自动互斥让位隐藏
        val doc = sampleStrokeDocument()
        assertFalse(
            "多选态下墨点必须自动互斥让位",
            GalleryAndDarkroomFlowCohesionContract.computeDarkroomJournalInkDotSpec(
                cachedDocument = doc,
                isMultiSelectMode = true,
                selectionOrdinal = null,
            ).visible,
        )
        assertFalse(
            "选中序号显示时墨点必须自动互斥让位",
            GalleryAndDarkroomFlowCohesionContract.computeDarkroomJournalInkDotSpec(
                cachedDocument = doc,
                isMultiSelectMode = true,
                selectionOrdinal = 1,
            ).visible,
        )
        assertFalse(
            "即使仅传入非空序号标也必须互斥让位",
            GalleryAndDarkroomFlowCohesionContract.computeDarkroomJournalInkDotSpec(
                cachedDocument = doc,
                isMultiSelectMode = false,
                selectionOrdinal = 2,
            ).visible,
        )
    }

    @Test
    fun sourceRedlines_enforceZeroMainThreadIoZeroFadeZeroHomeUiTextAndParallaxLock() {
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/museum/GalleryAndDarkroomFlowCohesionContract.kt").readText()
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val mainSrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val darkroomSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()

        // 1. 暗房底片库严禁主线程同步磁盘 I/O，必须订阅 journalRevision 并仅使用 peekCachedDocument 内存快查
        assertFalse(
            "DarkroomContactSheetDrawer 严禁调用同步读盘 loadDocumentSync",
            darkroomSrc.contains("loadDocumentSync("),
        )
        assertFalse(
            "DarkroomContactSheetDrawer 严禁在网格滚动期间调用异步/磁盘读盘 loadDocument(",
            darkroomSrc.contains("PaperJournalStorage.loadDocument("),
        )
        assertFalse(
            "DarkroomContactSheetDrawer 严禁在网格滚动期间调用 loadDocumentCached(",
            darkroomSrc.contains("PaperJournalStorage.loadDocumentCached("),
        )
        assertTrue(
            "DarkroomContactSheetDrawer 必须订阅 PaperJournalStorage.journalRevision",
            darkroomSrc.contains("PaperJournalStorage.journalRevision"),
        )
        assertTrue(
            "DarkroomContactSheetDrawer 必须仅通过 peekCachedDocument 零 I/O 判定手账墨点",
            darkroomSrc.contains("PaperJournalStorage.peekCachedDocument("),
        )
        assertTrue(
            "DarkroomContactSheetDrawer 必须调用 computeDarkroomJournalInkDotSpec",
            darkroomSrc.contains("computeDarkroomJournalInkDotSpec("),
        )

        // 2. 画框内窗微景深视差：必须通过单一 graphicsLayer 同步作用于照片与 PaperJournalReadOnlyOverlay，且位于卡纸内槽阴影之下
        val parallaxIdx = frameSrc.indexOf("computeFrameInnerDepthParallax(")
        val photoIdx = frameSrc.indexOf("AsyncImage(")
        val journalIdx = frameSrc.indexOf("PaperJournalReadOnlyOverlay(")
        val rabbetIdx = frameSrc.indexOf("computeMatRabbetShadowSpec(", startIndex = photoIdx.coerceAtLeast(0))
        assertTrue("MuseumArtworkFrame 必须接入 computeFrameInnerDepthParallax", parallaxIdx > 0)
        assertTrue("微景深视差 graphicsLayer 必须包裹在 AsyncImage 之外", parallaxIdx < photoIdx)
        assertTrue("PaperJournalReadOnlyOverlay 必须与 AsyncImage 同处于内窗微景深视差容器内", journalIdx > photoIdx)
        assertTrue("45° 卡纸内槽阴影与光学玻璃反光必须覆于照片与手账之上", rabbetIdx > journalIdx)

        // 3. MainActivity 接入详情页翻页归位同步契约与暗房 photoId 映射
        assertTrue(
            "MainActivity 必须接入 computeDetailReturnDeckSync",
            mainSrc.contains("computeDetailReturnDeckSync("),
        )
        assertTrue(
            "MainActivity 必须向 DarkroomContactSheetDrawer 透传 importedPhotoIdsBySourceUri",
            mainSrc.contains("importedPhotoIdsBySourceUri ="),
        )

        // 4. 首页画廊严格零 UI 文字与零 PICO · 35MM
        val galleryMainBody = extractTopLevelFunctionBody(gallerySrc, "fun MuseumGalleryScreen(")
        assertTrue(galleryMainBody.isNotEmpty())
        assertFalse(
            "MuseumGalleryScreen 主路径严禁调用 Text(",
            Regex("""\bText\s*\(""").containsMatchIn(stripComments(galleryMainBody)),
        )
        for (src in listOf(contractSrc, frameSrc, gallerySrc, mainSrc, darkroomSrc)) {
            assertFalse("严禁残留 PICO · 35MM", src.contains("PICO · 35MM"))
        }

        // 5. 全链路零 fadeIn / fadeOut / Crossfade
        val forbiddenFadeRegex = Regex("""\b(fadeIn|fadeOut|Crossfade)\s*\(""")
        val targetFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/GalleryAndDarkroomFlowCohesionContract.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/MainActivity.kt",
            "src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt",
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

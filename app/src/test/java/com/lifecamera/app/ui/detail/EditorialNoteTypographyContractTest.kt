package com.lifecamera.app.ui.detail

import com.lifecamera.app.ui.theme.ContrastTypographyContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 第 55 轮高级杂志风详情页标题与随记排印、防丢落盘与无障碍语义单元测试。
 */
class EditorialNoteTypographyContractTest {

    @Test
    fun normalizeCommittedTitleTrimsFoldsWhitespaceAndClampsLengthSafely() {
        assertEquals("", EditorialNoteTypographyContract.normalizeCommittedTitle(""))
        assertEquals("", EditorialNoteTypographyContract.normalizeCommittedTitle("   \n\t\u3000\u00A0  "))
        assertEquals(
            "午后窗边的风",
            EditorialNoteTypographyContract.normalizeCommittedTitle("  \u3000午后窗边的风 \n "),
        )
        assertEquals(
            "海风 与 晚霞",
            EditorialNoteTypographyContract.normalizeCommittedTitle("海风\r\n\t  与\u3000\u3000晚霞"),
        )

        val longTitle = "一二三四五六七八九十".repeat(6)
        val clamped = EditorialNoteTypographyContract.normalizeCommittedTitle(longTitle)
        assertEquals(EditorialNoteTypographyContract.MAX_TITLE_LENGTH, clamped.length)
        assertEquals(longTitle.take(40), clamped)

        // 代理对安全截断：第 40 位（索引 39）落入高位代理时自动退回 1 位，绝不产出孤立半代理字符
        val withSurrogateBoundary = "a".repeat(39) + "\uD83D\uDCF7" + "tail"
        val safeSurrogate = EditorialNoteTypographyContract.normalizeCommittedTitle(withSurrogateBoundary)
        assertEquals(39, safeSurrogate.length)
        assertFalse(Character.isHighSurrogate(safeSurrogate.last()))

        // 幂等性校验
        assertEquals(clamped, EditorialNoteTypographyContract.normalizeCommittedTitle(clamped))
    }

    @Test
    fun normalizeCommittedNoteFoldsExcessBlankLinesAndClampsLengthSafely() {
        assertEquals("", EditorialNoteTypographyContract.normalizeCommittedNote(""))
        assertEquals("", EditorialNoteTypographyContract.normalizeCommittedNote(" \n \u3000 \r\n\t "))

        val rawMultiline = "\r\n  第一段光线刚落下。   \r\n   \r\n\r\n\r\n\r\n第二段海风吹过窗台。\n\n\n第三段安静收尾。  \n\n"
        val normalized = EditorialNoteTypographyContract.normalizeCommittedNote(rawMultiline)
        assertEquals(
            "第一段光线刚落下。\n\n第二段海风吹过窗台。\n\n第三段安静收尾。",
            normalized,
        )

        // 单行换行与单个呼吸空行应完整保留
        val singleBreak = "第一行\n第二行\n\n第二段"
        assertEquals(singleBreak, EditorialNoteTypographyContract.normalizeCommittedNote(singleBreak))

        // 多段拆分供阅读态施加段落间距
        val paragraphs = EditorialNoteTypographyContract.splitReadingParagraphs(rawMultiline)
        assertEquals(listOf("第一段光线刚落下。", "第二段海风吹过窗台。", "第三段安静收尾。"), paragraphs)
        assertTrue(EditorialNoteTypographyContract.splitReadingParagraphs("   \n\n ").isEmpty())

        // 最大长度 400 字符安全钳位
        val overlongNote = "光影记录".repeat(120)
        val clampedNote = EditorialNoteTypographyContract.normalizeCommittedNote(overlongNote)
        assertTrue(clampedNote.length <= EditorialNoteTypographyContract.MAX_NOTE_LENGTH)
        assertEquals(EditorialNoteTypographyContract.MAX_NOTE_LENGTH, clampedNote.length)

        // 400 字符边界处代理对保护
        val surrogateNote = "字".repeat(399) + "\uD83C\uDF05" + "余"
        val safeNote = EditorialNoteTypographyContract.normalizeCommittedNote(surrogateNote)
        assertEquals(399, safeNote.length)
        assertFalse(Character.isHighSurrogate(safeNote.last()))
    }

    @Test
    fun buildEditorialQuickStampsProducesRestrainedMonochromeStampsWithExifGuards() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val capturedMillis = LocalDateTime.of(2026, 12, 30, 16, 15, 0)
            .atZone(shanghai)
            .toInstant()
            .toEpochMilli()

        val fullStamps = EditorialNoteTypographyContract.buildEditorialQuickStamps(
            capturedAtMillis = capturedMillis,
            focalLengthMm = "35mm",
            aspectRatioLabel = "1:1",
            zoneId = shanghai,
        )
        assertEquals(2, fullStamps.size)
        assertEquals(EditorialQuickStampKind.CAPTURE_TIME, fullStamps[0].kind)
        assertEquals("插入时刻", fullStamps[0].actionLabel)
        assertEquals("16:15", fullStamps[0].stampText)
        assertEquals("插入拍摄时刻 16:15", fullStamps[0].contentDescription)

        assertEquals(EditorialQuickStampKind.OPTICS_FORMAT, fullStamps[1].kind)
        assertEquals("插入画幅", fullStamps[1].actionLabel)
        assertEquals("35mm · 1:1", fullStamps[1].stampText)
        assertEquals("插入光学画幅 35mm · 1:1", fullStamps[1].contentDescription)

        // 过滤 < 8mm 模拟器或未校准物理焦段
        val filteredFocalStamps = EditorialNoteTypographyContract.buildEditorialQuickStamps(
            capturedAtMillis = capturedMillis,
            focalLengthMm = "1mm",
            aspectRatioLabel = "4:3",
            zoneId = shanghai,
        )
        assertEquals("4:3", filteredFocalStamps[1].stampText)

        // 缺失画幅时仅保留有效焦段；双缺时优雅回退 3:4
        val focalOnlyStamps = EditorialNoteTypographyContract.buildEditorialQuickStamps(
            capturedAtMillis = capturedMillis,
            focalLengthMm = "28mm",
            aspectRatioLabel = "  ",
            zoneId = shanghai,
        )
        assertEquals("28mm", focalOnlyStamps[1].stampText)

        val fallbackStamps = EditorialNoteTypographyContract.buildEditorialQuickStamps(
            capturedAtMillis = -100L,
            focalLengthMm = null,
            aspectRatioLabel = null,
            zoneId = ZoneId.of("UTC"),
        )
        assertEquals("00:00", fallbackStamps[0].stampText)
        assertEquals("3:4", fallbackStamps[1].stampText)
    }

    @Test
    fun appendEditorialStampHandlesEmptySpacesNewlinesAndLengthCap() {
        assertEquals(
            "16:15",
            EditorialNoteTypographyContract.appendEditorialStamp("", "16:15"),
        )
        assertEquals(
            "16:15",
            EditorialNoteTypographyContract.appendEditorialStamp("   \n ", " 16:15 "),
        )
        assertEquals(
            "雨后的街角 16:15",
            EditorialNoteTypographyContract.appendEditorialStamp("雨后的街角", "16:15"),
        )
        assertEquals(
            "雨后的街角 16:15",
            EditorialNoteTypographyContract.appendEditorialStamp("雨后的街角 ", "16:15"),
        )
        assertEquals(
            "第一段\n35mm · 1:1",
            EditorialNoteTypographyContract.appendEditorialStamp("第一段\n", "35mm · 1:1"),
        )
        assertEquals(
            "16:15 35mm · 1:1",
            EditorialNoteTypographyContract.appendEditorialStamp("16:15", "35mm · 1:1"),
        )
        // 空印章不改动原稿
        assertEquals(
            "保持原样",
            EditorialNoteTypographyContract.appendEditorialStamp("保持原样", "   "),
        )
        // 超过 400 字符上限时保护原稿不被截断破坏
        val nearLimit = "光".repeat(EditorialNoteTypographyContract.MAX_NOTE_LENGTH - 2)
        assertEquals(
            nearLimit,
            EditorialNoteTypographyContract.appendEditorialStamp(nearLimit, "35mm · 1:1"),
        )
    }

    @Test
    fun dirtyStateDetectionAndDebounceContractHold() {
        assertEquals(350L, EditorialNoteTypographyContract.AUTO_SAVE_DEBOUNCE_MS)

        // 仅空白与多余空行差异视为未变更，避免多余落盘
        assertFalse(
            EditorialNoteTypographyContract.hasUnsavedEditorialChanges(
                savedTitle = "黄昏海岸",
                savedNote = "第一段\n\n第二段",
                draftTitle = "  黄昏海岸  ",
                draftNote = "第一段\n\n\n\n第二段   ",
            ),
        )

        // 标题或随记任一实质改动均判定为脏状态
        assertTrue(
            EditorialNoteTypographyContract.hasUnsavedEditorialChanges(
                savedTitle = "黄昏海岸",
                savedNote = "第一段",
                draftTitle = "黄昏海岸线",
                draftNote = "第一段",
            ),
        )
        assertTrue(
            EditorialNoteTypographyContract.hasUnsavedEditorialChanges(
                savedTitle = "黄昏海岸",
                savedNote = "第一段",
                draftTitle = "黄昏海岸",
                draftNote = "第一段 16:15",
            ),
        )
    }

    @Test
    fun typographyMetricsAccessibilityAndWcagAaaContrastComply() {
        // 15.sp / 26.sp 黄金行高校验
        assertEquals(15f, EditorialNoteTypographyContract.NOTE_BODY_FONT_SIZE_SP, 0.001f)
        assertEquals(26f, EditorialNoteTypographyContract.NOTE_BODY_LINE_HEIGHT_SP, 0.001f)
        val lineHeightRatio = EditorialNoteTypographyContract.NOTE_BODY_LINE_HEIGHT_SP /
            EditorialNoteTypographyContract.NOTE_BODY_FONT_SIZE_SP
        assertTrue("随记行高比必须 >= 1.55: $lineHeightRatio", lineHeightRatio >= 1.55f)

        // 左侧聚焦导引线规范校验
        assertEquals(0.5f, EditorialNoteTypographyContract.FOCUS_GUIDE_LINE_WIDTH_DP, 0.001f)
        assertEquals(0xFFCFCAC0.toInt(), EditorialNoteTypographyContract.FOCUS_GUIDE_LINE_COLOR_ARGB)
        assertEquals(0.40f, EditorialNoteTypographyContract.FOCUS_GUIDE_LINE_ALPHA, 0.001f)

        // 微印章按钮色阶在 #010102 杂志纯黑底纸上严格满足 WCAG AAA（>= 7.0:1）
        assertTrue(
            "微印章正文色必须达到 WCAG AAA",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                ContrastTypographyContract.GALLERY_TEXT_BODY_ARGB,
                ContrastTypographyContract.GALLERY_PURE_BLACK_ARGB,
            ),
        )
        assertTrue(
            "完成微钮黄铜色必须达到 WCAG AAA",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                ContrastTypographyContract.BRASS_PLAQUE_TEXT_ARGB,
                ContrastTypographyContract.GALLERY_PURE_BLACK_ARGB,
            ),
        )
        assertTrue(
            "空态占位符色阶必须达到 WCAG AAA",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                ContrastTypographyContract.GALLERY_TEXT_MUTED_ARGB,
                ContrastTypographyContract.GALLERY_PURE_BLACK_ARGB,
            ),
        )

        // 中文 TalkBack 无障碍语义完整且零禁用词
        val titleUnfocusedEmpty = EditorialNoteTypographyContract.buildTitleFieldAccessibilityDescription("", false)
        val titleUnfocusedFilled = EditorialNoteTypographyContract.buildTitleFieldAccessibilityDescription("窗台晨光", false)
        val titleFocusedFilled = EditorialNoteTypographyContract.buildTitleFieldAccessibilityDescription("窗台晨光", true)
        val noteUnfocusedEmpty = EditorialNoteTypographyContract.buildNoteFieldAccessibilityDescription("", false)
        val noteFocusedFilled = EditorialNoteTypographyContract.buildNoteFieldAccessibilityDescription("风从南边吹来", true)
        val stamps = EditorialNoteTypographyContract.buildEditorialQuickStamps(
            capturedAtMillis = 0L,
            focalLengthMm = "35mm",
            aspectRatioLabel = "1:1",
            zoneId = ZoneId.of("UTC"),
        )
        val stampDescs = stamps.map { EditorialNoteTypographyContract.buildQuickStampAccessibilityDescription(it) }

        assertTrue(titleUnfocusedEmpty.contains("标题"))
        assertTrue(titleUnfocusedFilled.contains("窗台晨光") && titleUnfocusedFilled.contains("轻点编辑"))
        assertTrue(titleFocusedFilled.contains("正在编辑标题"))
        assertTrue(noteUnfocusedEmpty.contains("随记"))
        assertTrue(noteFocusedFilled.contains("正在编辑随记") && noteFocusedFilled.contains("风从南边吹来"))
        assertTrue(stampDescs[0].contains("插入拍摄时刻"))
        assertTrue(stampDescs[1].contains("插入光学画幅"))

        val allCopy = listOf(
            titleUnfocusedEmpty,
            titleUnfocusedFilled,
            titleFocusedFilled,
            noteUnfocusedEmpty,
            noteFocusedFilled,
            EditorialNoteTypographyContract.ACTION_INSERT_TIME,
            EditorialNoteTypographyContract.ACTION_INSERT_FORMAT,
            EditorialNoteTypographyContract.ACTION_DONE_EDITING,
            EditorialNoteTypographyContract.CONTENT_DESC_DONE_EDITING,
        ) + stampDescs
        for (copy in allCopy) {
            assertTrue("无障碍与按钮文案不得包含禁用词: $copy", EditorialMagazineLayoutContract.validateEditorialCopy(copy).isEmpty())
        }
    }

    @Test
    fun staticSourceAuditVerifiesTypographyContractWiringAndRedLines() {
        val contractSrc = File("src/main/java/com/lifecamera/app/ui/detail/EditorialNoteTypographyContract.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()

        assertTrue(
            "EditorialNoteTypographyContract 不得包含任何红线违规",
            EditorialMagazineLayoutContract.auditNoCardAndNoFadeSource(contractSrc).isEmpty(),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 不得包含任何红线违规",
            EditorialMagazineLayoutContract.auditNoCardAndNoFadeSource(detailSrc).isEmpty(),
        )

        // 核心接入验证
        assertTrue("详情页必须接入 EditorialNoteTypographyContract", detailSrc.contains("EditorialNoteTypographyContract"))
        assertTrue("详情页必须接入 350ms 防抖静默落盘", detailSrc.contains("AUTO_SAVE_DEBOUNCE_MS"))
        assertTrue("详情页必须接入离场即时冲刷 DisposableEffect", detailSrc.contains("DisposableEffect(record.id)"))
        assertTrue("详情页必须接入 onFocusChanged 精准聚焦追踪", detailSrc.contains("onFocusChanged"))
        assertTrue("详情页必须渲染左侧 0.5dp 暖象牙垂直导引线", detailSrc.contains("FOCUS_GUIDE_LINE_WIDTH_DP") && detailSrc.contains("FOCUS_GUIDE_LINE_ALPHA"))
        assertTrue("详情页必须渲染随记聚焦单行微印章条", detailSrc.contains("EditorialNoteQuickStampBar("))
        assertTrue("详情页随记必须使用 15sp/26sp 黄金行高", detailSrc.contains("NOTE_BODY_FONT_SIZE_SP") && detailSrc.contains("NOTE_BODY_LINE_HEIGHT_SP"))
    }
}

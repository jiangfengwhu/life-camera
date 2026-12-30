package com.lifecamera.app.ui.journal

import com.lifecamera.app.data.PaperJournalStorage
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.layout.SafeAreaInsetsDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 第 89 轮：全屏 iOS Paper 手账鲁棒性、无障碍语义与多分辨率安全区自适应单元测试。
 *
 * 覆盖范围：
 * 1. 350ms 静默防抖、`ON_PAUSE`/`ON_STOP`/退出详情页即时后台刷盘与脏版本幂等判定；
 * 2. 原子 `.tmp` 落盘、损坏/截断/空字节/非法 JSON 自愈回退（不崩溃、不触碰原图）、32 项 LRU 上限与 `journalRevision` 单调递增；
 * 3. 紧凑小屏（`<= 360dp`）、标准直板屏（`1080×2400`）与折叠屏/宽屏（`>= 600dp`，居中限宽 `<= 520dp`）安全区计算与 `NaN`/`Infinity`/非正数防御；
 * 4. 全部交互控件 `>= 48dp` 触控热区不变量与系统栏/挖孔零重叠验证；
 * 5. 全部 5 支画具、3 档粗细、照片自适应与经典色票（含选中态）、6 款贴纸/胶带、文字便签、双指 Rewind 撤销/重做、托盘收放与高清导出/分享中文 TalkBack 语义验证；
 * 6. 全链路源码接入审计（`PaperJournalStorage` / `PaperToolTray` / `MuseumExhibitDetailScreen`）。
 */
class PaperJournalResilienceAndAccessibilityContractTest {

    @get:Rule
    val tempFolder: TemporaryFolder = TemporaryFolder()

    @Test
    fun autosavePolicySchedules350msDebounceAndFlushesImmediatelyOnLifecycleOrExit() {
        assertEquals(350L, PaperJournalAutosavePolicySpec.AUTOSAVE_DEBOUNCE_MS)
        assertEquals(350L, PaperJournalContract.AUTO_SAVE_DEBOUNCE_MS)

        // 1. 常规编辑后触发 350ms 静默防抖后台保存
        val editDecision = evaluateJournalAutosave(
            trigger = PaperJournalAutosaveTrigger.EDIT_DEBOUNCE,
            isLoaded = true,
            currentRevision = 4,
            lastPersistedRevision = 3,
        )
        assertEquals(PaperJournalAutosaveAction.SCHEDULE_DEBOUNCED, editDecision.action)
        assertEquals(350L, editDecision.delayMs)
        assertTrue(editDecision.shouldRunAsyncIo)
        assertTrue(editDecision.shouldPersist)
        assertEquals(4, editDecision.revisionToPersist)

        // 2. ON_PAUSE / ON_STOP / 退出详情页存在脏版本时立即后台刷盘（delayMs = 0，严禁阻塞主线程）
        for (trigger in listOf(
            PaperJournalAutosaveTrigger.LIFECYCLE_PAUSE,
            PaperJournalAutosaveTrigger.LIFECYCLE_STOP,
            PaperJournalAutosaveTrigger.EXIT_DETAIL,
        )) {
            val flushDecision = evaluateJournalAutosave(
                trigger = trigger,
                isLoaded = true,
                currentRevision = 7,
                lastPersistedRevision = 4,
            )
            assertEquals("触发源 $trigger 必须立即刷盘", PaperJournalAutosaveAction.FLUSH_IMMEDIATELY, flushDecision.action)
            assertEquals("立即刷盘延迟必须为 0ms", 0L, flushDecision.delayMs)
            assertTrue("立即刷盘必须在异步 IO 线程执行", flushDecision.shouldRunAsyncIo)
            assertEquals(7, flushDecision.revisionToPersist)
        }

        // 3. 脏版本幂等判定：currentRevision == lastPersistedRevision 时一律跳过
        for (trigger in PaperJournalAutosaveTrigger.entries) {
            val cleanDecision = evaluateJournalAutosave(
                trigger = trigger,
                isLoaded = true,
                currentRevision = 5,
                lastPersistedRevision = 5,
            )
            assertEquals("无脏版本时 $trigger 必须跳过", PaperJournalAutosaveAction.SKIP, cleanDecision.action)
            assertFalse(cleanDecision.shouldPersist)
            assertFalse(cleanDecision.shouldRunAsyncIo)
        }

        // 4. 初始文档未加载完成前严禁覆盖写盘
        val notLoadedDecision = evaluateJournalAutosave(
            trigger = PaperJournalAutosaveTrigger.LIFECYCLE_PAUSE,
            isLoaded = false,
            currentRevision = 2,
            lastPersistedRevision = 0,
        )
        assertEquals(PaperJournalAutosaveAction.SKIP, notLoadedDecision.action)

        // 5. 异常防抖参数安全清洗
        assertEquals(350L, PaperJournalAutosavePolicySpec.sanitizeDebounceMs(0L))
        assertEquals(350L, PaperJournalAutosavePolicySpec.sanitizeDebounceMs(-200L))
        assertEquals(
            PaperJournalAutosavePolicySpec.MAX_DEBOUNCE_MS,
            PaperJournalAutosavePolicySpec.sanitizeDebounceMs(99_999L),
        )
        assertEquals("photo_1.json.tmp", PaperJournalAutosavePolicySpec.buildAtomicTmpFileName("photo_1.json"))
    }

    @Test
    fun storageSelfHealsCorruptedAndTruncatedJsonWithoutTouchingOriginalPhotoAndPreservesLru() {
        val rootDir = tempFolder.newFolder("journal_resilience")
        val journalDir = File(rootDir, "paper_journals").apply { mkdirs() }
        val originalPhotoFile = File(rootDir, "original_photo_001.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0x03))
        }
        val originalPhotoBytes = originalPhotoFile.readBytes()

        PaperJournalStorage.clearMemoryCache()
        val initialRevision = PaperJournalStorage.journalRevision.value

        // 1. 截断 JSON、损坏 JSON、空字节文件、含 NUL 字节载荷均安全降级为空文档
        val corruptedPayloads = listOf(
            "photo_truncated" to """{"version":1,"photoId":"photo_truncated","strokes":[{"id":"s1","tool":"FOUNTAIN_PEN"""",
            "photo_garbage" to "{ not valid json ::: [",
            "photo_empty" to "",
            "photo_whitespace" to "   \n\t  ",
            "photo_nul" to "{\"version\":1\u0000}",
            "photo_wrong_type" to """{"version":"bad_int","photoId":123,"strokes":"not_a_list"}""",
        )

        for ((photoId, payload) in corruptedPayloads) {
            val target = PaperJournalStorage.resolveDocumentFile(journalDir, photoId)
            target.writeText(payload, Charsets.UTF_8)
            val recovered = PaperJournalStorage.loadDocumentSync(journalDir, photoId)
            assertEquals("损坏文档应保留目标 photoId", photoId, recovered.photoId)
            assertFalse("损坏文档必须安全降级为空手账文档: $photoId", recovered.hasJournalContent)
            assertTrue("损坏笔迹列表必须为空", recovered.strokes.isEmpty())
            assertTrue("损坏贴纸列表必须为空", recovered.stickers.isEmpty())
            assertTrue("损坏便签列表必须为空", recovered.textNotes.isEmpty())
        }

        // 确认原图文件字节 100% 未受影响
        assertTrue("异常自愈绝不能触碰或破坏原图文件", originalPhotoFile.exists())
        assertEquals(originalPhotoBytes.toList(), originalPhotoFile.readBytes().toList())

        // 2. 原子落盘无 .tmp 残留，且递增 journalRevision 并保持 32 项 LRU 上限
        for (i in 1..40) {
            val id = "photo_lru_$i"
            val doc = PaperJournalDocument(
                photoId = id,
                strokes = listOf(sampleStroke("stroke_$i")),
                updatedAtMillis = 1_798_600_000_000L + i,
            )
            assertTrue("第 $i 份原子落盘必须成功", PaperJournalStorage.saveDocumentSync(journalDir, doc))
            assertFalse(
                "原子提交后不得残留 .tmp 文件",
                File(journalDir, "${PaperJournalStorage.resolveDocumentFile(journalDir, id).name}.tmp").exists(),
            )
        }

        assertTrue(
            "journalRevision 必须在成功落盘后单调递增",
            PaperJournalStorage.journalRevision.value >= initialRevision + 40L,
        )
        assertTrue(
            "有界 LRU 内存缓存条目数必须 <= 32",
            PaperJournalStorage.cachedEntryCount() <= PaperJournalStorage.MAX_MEMORY_CACHE_ENTRIES,
        )
        assertEquals(32, PaperJournalStorage.MAX_MEMORY_CACHE_ENTRIES)
        PaperJournalStorage.clearMemoryCache()
    }

    @Test
    fun safeAreaLayoutAdaptsCompactStandardAndFoldableWideScreensWithZeroOverlapAnd48dpTargets() {
        val standardSafeArea = SafeAreaInsetsDp(
            topDp = 36f,
            bottomDp = 48f, // 经典三键导航栏
            startDp = 0f,
            endDp = 0f,
        )

        // 1. 紧凑小屏（320dp 与 360dp）
        for (compactWidth in listOf(320f, 360f)) {
            val layout = computeJournalSafeAreaLayout(
                viewportWidthDp = compactWidth,
                viewportHeightDp = 780f,
                safeArea = standardSafeArea,
            )
            assertEquals(PaperJournalScreenClass.COMPACT, layout.screenClass)
            assertFalse("紧凑屏托盘无需居中限宽", layout.centerTrayHorizontally)
            assertTrue("顶部安全区不得与状态栏/挖孔重叠", layout.topChromeTopPaddingDp >= standardSafeArea.topDp)
            assertTrue("底部托盘不得与导航栏重叠", layout.trayBottomPaddingDp >= standardSafeArea.bottomDp)
            assertTouchTargetInvariants(layout)
            // 5 支画具总宽必须适配紧凑小屏，零挤压裁切
            val fiveToolsTotalWidth = layout.toolButtonWidthDp * PaperBrushTool.entries.size +
                layout.trayHorizontalInnerPaddingDp * 2f
            assertTrue(
                "紧凑屏 5 支画具总宽 ($fiveToolsTotalWidth) 必须 <= 屏幕宽 ($compactWidth)",
                fiveToolsTotalWidth <= compactWidth,
            )
        }

        // 2. 标准直板屏（1080×2400 @ 2.75x ≈ 392.7×872.7dp）
        val standardLayout = computeJournalSafeAreaLayout(
            viewportWidthDp = 392.7f,
            viewportHeightDp = 872.7f,
            safeArea = SafeAreaInsetsDp(topDp = 34f, bottomDp = 24f, startDp = 0f, endDp = 0f),
        )
        assertEquals(PaperJournalScreenClass.STANDARD, standardLayout.screenClass)
        assertFalse(standardLayout.centerTrayHorizontally)
        assertTrue(standardLayout.topChromeTopPaddingDp >= 34f)
        assertTrue(standardLayout.trayBottomPaddingDp >= 24f)
        assertTouchTargetInvariants(standardLayout)

        // 3. 折叠屏展开态 / 平板宽屏（600dp / 720dp / 840dp）
        for (wideWidth in listOf(600f, 720f, 840f)) {
            val wideSafeArea = SafeAreaInsetsDp(topDp = 28f, bottomDp = 20f, startDp = 16f, endDp = 16f)
            val wideLayout = computeJournalSafeAreaLayout(
                viewportWidthDp = wideWidth,
                viewportHeightDp = 840f,
                safeArea = wideSafeArea,
            )
            assertEquals(PaperJournalScreenClass.FOLDABLE_WIDE, wideLayout.screenClass)
            assertTrue("宽屏/折叠屏托盘必须居中", wideLayout.centerTrayHorizontally)
            assertTrue(
                "宽屏/折叠屏托盘最大宽度必须 <= 520dp，实际=${wideLayout.trayMaxWidthDp}",
                wideLayout.trayMaxWidthDp <= PaperJournalLayoutSafeAreaSpec.WIDE_TRAY_MAX_WIDTH_DP,
            )
            assertTrue(
                "宽屏/折叠屏文字便签编辑条最大宽度必须 <= 520dp",
                wideLayout.inlineEditorMaxWidthDp <= PaperJournalLayoutSafeAreaSpec.WIDE_TRAY_MAX_WIDTH_DP,
            )
            assertTrue(wideLayout.topChromeStartPaddingDp >= wideSafeArea.startDp)
            assertTrue(wideLayout.topChromeEndPaddingDp >= wideSafeArea.endDp)
            assertTrue(wideLayout.trayBottomPaddingDp >= wideSafeArea.bottomDp)
            assertTouchTargetInvariants(wideLayout)
        }
    }

    @Test
    fun safeAreaLayoutDefendsNaNInfinityAndNonPositiveDimensions() {
        val corruptedInputs = listOf(
            Triple(Float.NaN, Float.NaN, SafeAreaInsetsDp(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, -10f)),
            Triple(0f, -100f, SafeAreaInsetsDp(-20f, -30f, -5f, -5f)),
            Triple(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, SafeAreaInsetsDp(10_000f, 10_000f, 0f, 0f)),
        )

        for ((w, h, insets) in corruptedInputs) {
            val layout = computeJournalSafeAreaLayout(
                viewportWidthDp = w,
                viewportHeightDp = h,
                safeArea = insets,
            )
            assertTrue(layout.viewportWidthDp.isFinite() && layout.viewportWidthDp > 0f)
            assertTrue(layout.viewportHeightDp.isFinite() && layout.viewportHeightDp > 0f)
            assertTrue(layout.trayMaxWidthDp.isFinite() && layout.trayMaxWidthDp > 0f)
            assertTrue(layout.inlineEditorMaxWidthDp.isFinite() && layout.inlineEditorMaxWidthDp > 0f)
            assertTrue(layout.topChromeTopPaddingDp.isFinite() && layout.topChromeTopPaddingDp >= 0f)
            assertTrue(layout.trayBottomPaddingDp.isFinite() && layout.trayBottomPaddingDp >= 0f)
            assertTouchTargetInvariants(layout)
        }
    }

    @Test
    fun talkBackAccessibilitySpecCoversAllToolsWeightsSwatchesStickersRewindTrayAndExportInChinese() {
        // 1. 全部 5 支画具（选中/未选中）
        assertEquals(5, PaperBrushTool.entries.size)
        for (tool in PaperBrushTool.entries) {
            val selected = PaperJournalAccessibilitySpec.brushToolSemantics(tool, isSelected = true)
            val unselected = PaperJournalAccessibilitySpec.brushToolSemantics(tool, isSelected = false)
            assertValidChineseSemantic(selected, "画具选中态:$tool")
            assertValidChineseSemantic(unselected, "画具未选中态:$tool")
            assertTrue("选中态与未选中态状态描述必须区分: $tool", selected.stateDescription != unselected.stateDescription)
        }

        // 2. 全部 3 档笔触粗细（细/中/粗）
        assertEquals(3, PaperStrokeWeightPreset.entries.size)
        for (preset in PaperStrokeWeightPreset.entries) {
            val selected = PaperJournalAccessibilitySpec.strokeWeightSemantics(preset, isSelected = true)
            val unselected = PaperJournalAccessibilitySpec.strokeWeightSemantics(preset, isSelected = false)
            assertValidChineseSemantic(selected, "粗细选中态:$preset")
            assertValidChineseSemantic(unselected, "粗细未选中态:$preset")
            assertTrue(selected.stateDescription != unselected.stateDescription)
        }

        // 3. 照片自适应与 9 色经典无印墨水色票（含选中态）
        val adaptiveSwatch = PaperInkSwatch(id = "photo_adaptive_0", name = "晴空蓝", argb = 0xFF4A7CA8)
        val adaptiveSelected = PaperJournalAccessibilitySpec.inkSwatchSemantics(
            swatch = adaptiveSwatch,
            isPhotoAdaptive = true,
            isSelected = true,
        )
        assertValidChineseSemantic(adaptiveSelected, "照片自适应色票选中态")
        assertTrue(adaptiveSelected.contentDescription.contains("照片自适应"))
        assertTrue(adaptiveSelected.stateDescription!!.contains("已选中"))

        for (swatch in PAPER_INK_PALETTE) {
            val classicSelected = PaperJournalAccessibilitySpec.inkSwatchSemantics(
                swatch = swatch,
                isPhotoAdaptive = false,
                isSelected = true,
            )
            val classicUnselected = PaperJournalAccessibilitySpec.inkSwatchSemantics(
                swatch = swatch,
                isPhotoAdaptive = false,
                isSelected = false,
            )
            assertValidChineseSemantic(classicSelected, "经典色票选中态:${swatch.id}")
            assertValidChineseSemantic(classicUnselected, "经典色票未选中态:${swatch.id}")
            assertTrue(classicSelected.contentDescription.contains(swatch.name))
            assertTrue(classicSelected.stateDescription != classicUnselected.stateDescription)
        }

        // 4. 全部 6 款无印贴纸/和纸胶带 + 选择条开关
        assertEquals(6, JournalStickerKind.entries.size)
        for (kind in JournalStickerKind.entries) {
            val label = PaperJournalAccessibilitySpec.stickerKindSemantics(kind)
            assertValidChineseSemantic(label, "贴纸:$kind")
        }
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.stickerPickerToggleSemantics(true), "贴纸条展开")
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.stickerPickerToggleSemantics(false), "贴纸条收起")

        // 5. 文字便签（新增 + 3 字体 + 颜色 + 完成/取消）
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.textNoteAddSemantics(false), "新增文字便签")
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.textNoteAddSemantics(true), "正在编辑文字便签")
        assertEquals(3, JournalTextFontStyle.entries.size)
        for (font in JournalTextFontStyle.entries) {
            assertValidChineseSemantic(PaperJournalAccessibilitySpec.textNoteFontSemantics(font, true), "字体选中:$font")
            assertValidChineseSemantic(PaperJournalAccessibilitySpec.textNoteFontSemantics(font, false), "字体未选:$font")
        }
        assertValidChineseSemantic(
            PaperJournalAccessibilitySpec.textNoteColorSemantics(PAPER_INK_PALETTE.first(), true),
            "便签颜色",
        )
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.textNoteActionSemantics(true), "便签完成")
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.textNoteActionSemantics(false), "便签取消")

        // 6. 双指 Rewind 撤销/重做与托盘撤销/重做/清空
        val undoActive = PaperJournalAccessibilitySpec.undoSemantics(canUndo = true, undoDepth = 3)
        val undoDisabled = PaperJournalAccessibilitySpec.undoSemantics(canUndo = false, undoDepth = 0)
        assertValidChineseSemantic(undoActive, "撤销可用")
        assertValidChineseSemantic(undoDisabled, "撤销不可用")
        assertTrue(undoActive.stateDescription!!.contains("双指"))

        val redoActive = PaperJournalAccessibilitySpec.redoSemantics(canRedo = true, redoDepth = 2)
        val redoDisabled = PaperJournalAccessibilitySpec.redoSemantics(canRedo = false, redoDepth = 0)
        assertValidChineseSemantic(redoActive, "重做可用")
        assertValidChineseSemantic(redoDisabled, "重做不可用")
        assertTrue(redoActive.stateDescription!!.contains("双指"))

        for (direction in PaperRewindDirection.entries) {
            assertValidChineseSemantic(
                PaperJournalAccessibilitySpec.rewindGestureSemantics(direction, remainingSteps = 2, hitBoundary = false),
                "Rewind:$direction",
            )
            assertValidChineseSemantic(
                PaperJournalAccessibilitySpec.rewindGestureSemantics(direction, remainingSteps = 0, hitBoundary = true),
                "Rewind边界:$direction",
            )
        }
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.clearAllSemantics(true), "清空可用")
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.clearAllSemantics(false), "清空空画布")

        // 7. 托盘收起/展开与高清导出/分享
        val trayExpanded = PaperJournalAccessibilitySpec.trayToggleSemantics(isExpanded = true)
        val trayCollapsed = PaperJournalAccessibilitySpec.trayToggleSemantics(isExpanded = false)
        assertValidChineseSemantic(trayExpanded, "托盘展开态")
        assertValidChineseSemantic(trayCollapsed, "托盘收起态")
        assertTrue(trayExpanded.contentDescription != trayCollapsed.contentDescription)
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.trayCollapseSemantics(), "托盘一键收起")

        assertValidChineseSemantic(
            PaperJournalAccessibilitySpec.exportToGallerySemantics(hasJournalContent = true, isExporting = false),
            "导出手账",
        )
        assertValidChineseSemantic(
            PaperJournalAccessibilitySpec.exportToGallerySemantics(hasJournalContent = true, isExporting = true),
            "正在导出手账",
        )
        assertValidChineseSemantic(
            PaperJournalAccessibilitySpec.exportToGallerySemantics(hasJournalContent = false, isExporting = false),
            "导出原图",
        )
        assertValidChineseSemantic(
            PaperJournalAccessibilitySpec.shareJournalSemantics(hasJournalContent = true, isPreparing = false),
            "分享手账",
        )
        assertValidChineseSemantic(
            PaperJournalAccessibilitySpec.shareJournalSemantics(hasJournalContent = false, isPreparing = true),
            "正在准备分享",
        )
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.backToGallerySemantics(), "返回画廊")
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.infoDrawerToggleSemantics(true), "菜单展开")
        assertValidChineseSemantic(PaperJournalAccessibilitySpec.infoDrawerToggleSemantics(false), "菜单收起")
    }

    @Test
    fun sourceWiringAuditConfirmsEndToEndIntegrationAndRedlines() {
        val storageSrc = File("src/main/java/com/lifecamera/app/data/PaperJournalStorage.kt").readText()
        val traySrc = File("src/main/java/com/lifecamera/app/ui/journal/PaperToolTray.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()

        assertTrue("PaperJournalStorage 必须接入 PaperJournalAutosavePolicySpec", storageSrc.contains("PaperJournalAutosavePolicySpec"))
        assertTrue("PaperJournalStorage 必须保留 32 项 LRU 与 journalRevision", storageSrc.contains("journalRevision: StateFlow<Long>"))
        assertTrue("PaperJournalStorage 必须提供非阻塞 saveDocumentAsync", storageSrc.contains("fun saveDocumentAsync("))

        assertTrue("PaperToolTray 必须接入 PaperJournalLayoutSafeAreaSpec", traySrc.contains("PaperJournalLayoutSafeAreaSpec"))
        assertTrue("PaperToolTray 必须接入 PaperJournalAccessibilitySpec", traySrc.contains("PaperJournalAccessibilitySpec"))
        assertTrue("PaperToolTray 必须限制最大宽度以适配折叠屏", traySrc.contains("widthIn(max = layoutSpec.trayMaxWidthDp.dp)"))

        assertTrue("MuseumExhibitDetailScreen 必须接入 LifecycleEventObserver", detailSrc.contains("LifecycleEventObserver"))
        assertTrue("MuseumExhibitDetailScreen 必须监听 ON_PAUSE 即时刷盘", detailSrc.contains("Lifecycle.Event.ON_PAUSE"))
        assertTrue("MuseumExhibitDetailScreen 必须监听 ON_STOP 即时刷盘", detailSrc.contains("Lifecycle.Event.ON_STOP"))
        assertTrue("MuseumExhibitDetailScreen 必须接入 PaperJournalAutosavePolicySpec", detailSrc.contains("PaperJournalAutosavePolicySpec.evaluateJournalAutosave"))
        assertTrue("MuseumExhibitDetailScreen 必须接入 computeJournalSafeAreaLayout", detailSrc.contains("computeJournalSafeAreaLayout("))
        assertTrue("MuseumExhibitDetailScreen 必须接入 PaperJournalAccessibilitySpec", detailSrc.contains("PaperJournalAccessibilitySpec"))

        // 红线守卫：零渐隐/Crossfade，严禁「人生相机」
        for ((name, src) in listOf(
            "PaperJournalStorage" to storageSrc,
            "PaperToolTray" to traySrc,
            "MuseumExhibitDetailScreen" to detailSrc,
        )) {
            assertFalse("$name 严禁引入 fadeIn", src.contains("fadeIn("))
            assertFalse("$name 严禁引入 fadeOut", src.contains("fadeOut("))
            assertFalse("$name 严禁引入 Crossfade", src.contains("Crossfade("))
            assertFalse("$name 严禁出现旧品牌名", src.contains("人生相机"))
        }
    }

    private fun assertTouchTargetInvariants(layout: PaperJournalSafeAreaLayout) {
        val minTarget = AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP
        assertTrue("minTouchTargetDp 必须 >= 48dp", layout.minTouchTargetDp >= minTarget)
        assertTrue("画具按钮宽必须 >= 48dp", layout.toolButtonWidthDp >= minTarget)
        assertTrue("画具按钮高必须 >= 48dp", layout.toolButtonHeightDp >= minTarget)
        assertTrue("托盘操作按钮尺寸必须 >= 48dp", layout.actionButtonSizeDp >= minTarget)
        assertTrue("粗细档位热区必须 >= 48dp", layout.weightDotTouchTargetDp >= minTarget)
        assertTrue("墨水色票热区必须 >= 48dp", layout.swatchTouchTargetDp >= minTarget)
        assertTrue("贴纸芯片高度必须 >= 48dp", layout.stickerChipMinHeightDp >= minTarget)
        assertTrue(
            "全部控件尺寸必须通过无障碍合规检查",
            AccessibilitySemanticsContract.isCompliantTouchTarget(layout.toolButtonWidthDp, layout.toolButtonHeightDp),
        )
    }

    private fun assertValidChineseSemantic(label: PaperJournalSemanticLabel, context: String) {
        assertTrue("$context contentDescription 不能为空", label.contentDescription.isNotBlank())
        assertTrue(
            "$context contentDescription 必须包含中文字符: ${label.contentDescription}",
            label.contentDescription.any { it in '\u4E00'..'\u9FFF' },
        )
        assertNotNull("$context stateDescription 不应为空", label.stateDescription)
        assertTrue("$context stateDescription 不能为空白", label.stateDescription!!.isNotBlank())
        assertTrue(
            "$context stateDescription 必须包含中文字符: ${label.stateDescription}",
            label.stateDescription!!.any { it in '\u4E00'..'\u9FFF' },
        )
    }

    private fun sampleStroke(id: String): JournalStroke = JournalStroke(
        id = id,
        tool = PaperBrushTool.FOUNTAIN_PEN,
        colorArgb = PAPER_INK_PALETTE[1].argb,
        baseWidthNormalized = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
        opacity = PaperBrushTool.FOUNTAIN_PEN.defaultOpacity,
        points = listOf(
            JournalStrokePoint(x = 0.25f, y = 0.35f, widthRatio = 1.0f, timestampMs = 10L),
            JournalStrokePoint(x = 0.55f, y = 0.65f, widthRatio = 0.9f, timestampMs = 40L),
        ),
    )
}

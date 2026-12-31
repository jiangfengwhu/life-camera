package com.lifecamera.app.ui.darkroom

import com.lifecamera.app.ui.theme.ContrastTypographyContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DarkroomBatchImportContractTest {

    @Test
    fun enterAndExitMultiSelectMaintainsCleanImmutableState() {
        val contract = DarkroomBatchImportContract

        val enteredEmpty = contract.enterMultiSelect()
        assertTrue(enteredEmpty.isMultiSelectMode)
        assertTrue(enteredEmpty.isEmpty)
        assertEquals(0, enteredEmpty.selectedCount)

        val enteredWithPhoto = contract.enterMultiSelectWith("media_101")
        assertTrue(enteredWithPhoto.isMultiSelectMode)
        assertEquals(listOf("media_101"), enteredWithPhoto.selectedOrderIds)
        assertEquals(1, contract.selectionOrdinal(enteredWithPhoto, "media_101"))
        assertNull(contract.selectionOrdinal(enteredWithPhoto, "media_999"))

        val cleared = contract.clearSelection()
        assertFalse(cleared.isMultiSelectMode)
        assertTrue(cleared.isEmpty)
        assertEquals(0, cleared.selectedCount)
        assertNull(contract.selectionOrdinal(cleared, "media_101"))
    }

    @Test
    fun toggleSelectionEnforcesMaxLimitNineAndProtectsOrder() {
        val contract = DarkroomBatchImportContract
        assertEquals(9, DarkroomBatchImportContract.MAX_BATCH_SELECTION)

        var state = contract.enterMultiSelect()
        for (i in 1..9) {
            state = contract.toggleSelection(state, "photo_$i")
        }
        assertEquals(9, state.selectedCount)
        assertTrue(contract.isSelectionLimitReached(state))
        assertTrue(state.isAtLimit())
        for (i in 1..9) {
            assertEquals(i, contract.selectionOrdinal(state, "photo_$i"))
        }

        // 第 10 张静默拒绝，不改变原有序列表与上限状态
        val rejected = contract.toggleSelection(state, "photo_10")
        assertEquals(state, rejected)
        assertEquals(9, rejected.selectedCount)
        assertNull(contract.selectionOrdinal(rejected, "photo_10"))

        // 取消其中一项后，上限解除并可补选新项到末尾
        val afterRemove = contract.toggleSelection(rejected, "photo_4")
        assertEquals(8, afterRemove.selectedCount)
        assertFalse(contract.isSelectionLimitReached(afterRemove))
        assertNull(contract.selectionOrdinal(afterRemove, "photo_4"))
        assertEquals(4, contract.selectionOrdinal(afterRemove, "photo_5"))
        assertEquals(8, contract.selectionOrdinal(afterRemove, "photo_9"))

        val afterAdd = contract.toggleSelection(afterRemove, "photo_10")
        assertEquals(9, afterAdd.selectedCount)
        assertEquals(9, contract.selectionOrdinal(afterAdd, "photo_10"))
    }

    @Test
    fun toggleSelectionDeduplicatesAndCompactsOrdinalsOnDeselect() {
        val contract = DarkroomBatchImportContract

        // 模拟脏初始状态包含重复 ID 与前后空白
        val dirtyState = BatchSelectionState(
            isMultiSelectMode = true,
            selectedOrderIds = listOf("a", "b", "a", "c"),
        )
        val addedD = contract.toggleSelection(dirtyState, " d ")
        assertEquals(listOf("a", "b", "c", "d"), addedD.selectedOrderIds)
        assertEquals(1, contract.selectionOrdinal(addedD, "a"))
        assertEquals(2, contract.selectionOrdinal(addedD, "b"))
        assertEquals(3, contract.selectionOrdinal(addedD, "c"))
        assertEquals(4, contract.selectionOrdinal(addedD, "d"))

        // 取消选中中间项 "b"，剩余项紧凑重排为 1, 2, 3
        val removedB = contract.toggleSelection(addedD, "b")
        assertEquals(listOf("a", "c", "d"), removedB.selectedOrderIds)
        assertEquals(1, contract.selectionOrdinal(removedB, "a"))
        assertNull(contract.selectionOrdinal(removedB, "b"))
        assertEquals(2, contract.selectionOrdinal(removedB, "c"))
        assertEquals(3, contract.selectionOrdinal(removedB, "d"))

        // 再次选中 "b"，追加至末尾序号 4
        val reAddedB = contract.toggleSelection(removedB, "b")
        assertEquals(listOf("a", "c", "d", "b"), reAddedB.selectedOrderIds)
        assertEquals(4, contract.selectionOrdinal(reAddedB, "b"))
    }

    @Test
    fun blankAndWhitespaceMediaIdsAreSafelyIgnored() {
        val contract = DarkroomBatchImportContract

        val blankEnter = contract.enterMultiSelectWith("   ")
        assertTrue(blankEnter.isMultiSelectMode)
        assertTrue(blankEnter.isEmpty)

        val base = contract.enterMultiSelectWith("photo_1")
        assertEquals(base, contract.toggleSelection(base, ""))
        assertEquals(base, contract.toggleSelection(base, "   \t\n "))
        assertNull(contract.selectionOrdinal(base, ""))
        assertNull(contract.selectionOrdinal(base, "   "))
        assertEquals(1, contract.selectionOrdinal(base, " photo_1 "))
    }

    @Test
    fun actionProgressAndAccessibilityLabelsFollowRedlinesAndClamping() {
        val contract = DarkroomBatchImportContract

        assertEquals("选择要导入的底片", contract.formatImportActionLabel(0))
        assertEquals("选择要导入的底片", contract.formatImportActionLabel(-3))
        assertEquals("导入 3 张底片", contract.formatImportActionLabel(3))
        assertEquals("导入 9 张底片", contract.formatImportActionLabel(9))

        assertEquals(
            "正在显影导入 2 / 5",
            contract.formatProgressLabel(
                BatchImportProgress(
                    completedCount = 2,
                    totalCount = 5,
                    succeededCount = 2,
                    failedCount = 0,
                    isRunning = true,
                ),
            ),
        )
        assertEquals(
            "正在显影导入 5 / 5",
            contract.formatProgressLabel(
                BatchImportProgress(
                    completedCount = 99,
                    totalCount = 5,
                    succeededCount = 5,
                    failedCount = 0,
                    isRunning = true,
                ),
            ),
        )
        assertEquals(
            "正在显影导入",
            contract.formatProgressLabel(BatchImportProgress(completedCount = 0, totalCount = 0, isRunning = true)),
        )
        assertEquals(
            "已导入 4 张底片",
            contract.formatProgressLabel(
                BatchImportProgress(completedCount = 4, totalCount = 4, succeededCount = 4, failedCount = 0, isRunning = false),
            ),
        )
        assertEquals(
            "已导入 3 张，1 张跳过",
            contract.formatProgressLabel(
                BatchImportProgress(completedCount = 4, totalCount = 4, succeededCount = 3, failedCount = 1, isRunning = false),
            ),
        )

        // TalkBack 无障碍朗读：普通态 / 多选未选态 / 多选已选有序态 / 空标题兜底
        assertEquals(
            "相册底片，2026-12-29，点击导入画廊",
            contract.buildSelectionAccessibilityLabel(
                baseLabel = "相册底片，2026-12-29，点击导入画廊",
                ordinal = null,
                isMultiSelectMode = false,
            ),
        )
        assertEquals(
            "相册底片，2026-12-29，未选中，双击加入批量导入",
            contract.buildSelectionAccessibilityLabel(
                baseLabel = "相册底片，2026-12-29",
                ordinal = null,
                isMultiSelectMode = true,
            ),
        )
        assertEquals(
            "相册底片，2026-12-29，已选第 3 张，双击取消选中",
            contract.buildSelectionAccessibilityLabel(
                baseLabel = "相册底片，2026-12-29",
                ordinal = 3,
                isMultiSelectMode = true,
            ),
        )
        assertEquals(
            "相册底片，已选第 1 张，双击取消选中",
            contract.buildSelectionAccessibilityLabel(
                baseLabel = "   ",
                ordinal = 1,
                isMultiSelectMode = true,
            ),
        )

        // 所有文案严禁出现 /100、古风老气词或「第一次/初次/首次」
        val allLabels = listOf(
            DarkroomBatchImportContract.MULTI_SELECT_ENTER_LABEL,
            DarkroomBatchImportContract.MULTI_SELECT_EXIT_LABEL,
            DarkroomBatchImportContract.CANCEL_IMPORT_LABEL,
            DarkroomBatchImportContract.LIMIT_REACHED_HINT,
            contract.formatImportActionLabel(0),
            contract.formatImportActionLabel(3),
            contract.formatProgressLabel(BatchImportProgress(2, 5, 2, 0, isRunning = true)),
            contract.formatProgressLabel(BatchImportProgress(5, 5, 5, 0, isRunning = false)),
            contract.buildSelectionAccessibilityLabel("相册底片", 2, isMultiSelectMode = true),
            contract.buildSelectionAccessibilityLabel("相册底片", null, isMultiSelectMode = true),
        )
        val forbidden = listOf("/100", "第一次", "初次", "首次", "乌丝栏", "宣纸", "朱砂", "跋文", "展签", "入馆", "合匣")
        for (text in allLabels) {
            for (word in forbidden) {
                assertFalse("文案严禁包含 '$word': $text", text.contains(word))
            }
        }

        // 序号圆标 WCAG AAA 对比度合规校验（#0B0B0F 文字叠加暖金 #DFC798 圆底）
        assertTrue(
            "暖金序号圆标必须满足 WCAG AAA 对比度",
            ContrastTypographyContract.meetsWcagAaaNormalText(
                fgArgb = ContrastTypographyContract.DARKROOM_SURFACE_ARGB,
                bgArgb = ContrastTypographyContract.BRASS_PLAQUE_TEXT_ARGB,
            ),
        )
    }

    @Test
    fun darkroomBatchImportStaticWiringAndRedlinesAuditPasses() {
        val drawerSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        assertTrue("DarkroomContactSheetDrawer 必须接入 DarkroomBatchImportContract", drawerSrc.contains("DarkroomBatchImportContract"))
        assertTrue("DarkroomContactSheetDrawer 必须支持长按进入多选模式", drawerSrc.contains("onLongPress ="))
        assertTrue("DarkroomContactSheetDrawer 必须接入 selectionOrdinal", drawerSrc.contains("DarkroomBatchImportContract.selectionOrdinal("))
        assertTrue("DarkroomContactSheetDrawer 必须接入 buildSelectionAccessibilityLabel", drawerSrc.contains("DarkroomBatchImportContract.buildSelectionAccessibilityLabel("))
        assertTrue("DarkroomContactSheetDrawer 必须接入 formatImportActionLabel", drawerSrc.contains("DarkroomBatchImportContract.formatImportActionLabel("))
        assertTrue("DarkroomContactSheetDrawer 必须接入 formatProgressLabel", drawerSrc.contains("DarkroomBatchImportContract.formatProgressLabel("))
        assertTrue("DarkroomContactSheetDrawer 必须保留单点即刻导入回调 onSelectPhoto", drawerSrc.contains("onSelectPhoto(Uri.parse(photo.contentUri), photo.dateTakenMillis)"))
        assertTrue("DarkroomContactSheetDrawer 必须接入 BackHandler 处理多选/批导入返回", drawerSrc.contains("BackHandler("))
        assertFalse("DarkroomContactSheetDrawer 严禁使用 fadeIn(", drawerSrc.contains("fadeIn("))
        assertFalse("DarkroomContactSheetDrawer 严禁使用 fadeOut(", drawerSrc.contains("fadeOut("))
        assertFalse("DarkroomContactSheetDrawer 严禁使用 Crossfade(", drawerSrc.contains("Crossfade("))

        val storageSrc = File("src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText()
        assertTrue("PhotoStorage 必须提供取消安全的 importPhotoFromUri 管线", storageSrc.contains("suspend fun importPhotoFromUri("))
        assertTrue("PhotoStorage 导入管线必须使用 runSuspendCatching 放行 CancellationException", storageSrc.contains("runSuspendCatching"))

        val mainSrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        assertTrue("MainActivity 必须实现串行批量导入 handleBatchAlbumPhotosSelected", mainSrc.contains("fun handleBatchAlbumPhotosSelected("))
        assertTrue("MainActivity 批导入必须使用 runSuspendCatching 保持取消安全", mainSrc.contains("runSuspendCatching"))
        assertTrue("MainActivity 必须透传 batchImportProgress 与 onBatchImportPhotos", mainSrc.contains("batchImportProgress =") && mainSrc.contains("onBatchImportPhotos ="))
        assertTrue("MainActivity 必须支持取消批量导入 onCancelBatchImport", mainSrc.contains("onCancelBatchImport ="))
        assertTrue("MainActivity 批导入完成后必须聚焦首页 3D 卡组索引 0", mainSrc.contains("RootUiEvent.SelectDeckIndex(0)"))
        assertTrue("MainActivity 批导入必须一次性原子提交列表避免中间态跳动", mainSrc.contains("repository.addMemoriesAsync("))
        assertTrue("PhotoStorage.importPhotoFromUri 必须在 IO 预探测照片尺寸缓存消除首帧宽高跳变", storageSrc.contains("probePhotoDimensions(file.absolutePath)"))

        val snapIdx = mainSrc.indexOf("inFrameDevelopAnim.snapTo(0f)")
        val startDevelopIdx = mainSrc.indexOf("dispatchUiEvent(RootUiEvent.StartDeveloping(recordId))")
        assertTrue("triggerInFrameDevelop 必须先 snapTo(0f) 再派发 StartDeveloping 消除首帧闪烁", snapIdx in 0 until startDevelopIdx)

        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("MuseumGalleryScreen 必须在新图置顶显影时瞬时对齐 scrollPosition 消除横向跳滑", gallerySrc.contains("isNewTopDevelop"))

        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertFalse("MuseumArtworkFrame 必须彻底删除用于过渡遮掩的 innerParallaxDevelopBlend", frameSrc.contains("innerParallaxDevelopBlend"))
        assertTrue("MuseumArtworkFrame 必须统一显影态与静止态内窗视差（isDeveloping = false）实现零跳变", frameSrc.contains("isDeveloping = false"))
    }
}

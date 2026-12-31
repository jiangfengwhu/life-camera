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

}

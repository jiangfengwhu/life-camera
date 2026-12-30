package com.lifecamera.app.ui.darkroom

/**
 * 暗房底片库多选不可变状态快照。
 *
 * @property isMultiSelectMode 当前是否处于多选模式。
 * @property selectedOrderIds 按用户点击先后严格保序的已选底片 ID 列表（无重复、无空串）。
 */
data class BatchSelectionState(
    val isMultiSelectMode: Boolean = false,
    val selectedOrderIds: List<String> = emptyList(),
) {
    val selectedCount: Int
        get() = selectedOrderIds.size

    val isEmpty: Boolean
        get() = selectedOrderIds.isEmpty()

    fun isAtLimit(maxSelection: Int = DarkroomBatchImportContract.MAX_BATCH_SELECTION): Boolean =
        selectedOrderIds.size >= maxSelection.coerceAtLeast(1)
}

/**
 * 暗房底片库批量导入实时进度快照。
 *
 * @property completedCount 已处理完成的底片数（成功 + 失败）。
 * @property totalCount 本次批量导入总张数。
 * @property succeededCount 成功导入并落盘的张数。
 * @property failedCount 读取或落盘失败被跳过的张数。
 * @property isRunning 当前批量导入任务是否正在运行。
 */
data class BatchImportProgress(
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val succeededCount: Int = 0,
    val failedCount: Int = 0,
    val isRunning: Boolean = false,
) {
    val progressFraction: Float
        get() = if (totalCount <= 0) {
            0f
        } else {
            (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * 暗房底片库多选与串行批量导入纯 Kotlin 契约（零 Android 依赖，支持 JVM 单元测试）：
 * - 单次批量导入上限为 [MAX_BATCH_SELECTION]（9 张），兼顾挑选节奏与内存/磁盘写入流畅度；
 * - 选中时按点击先后追加（自动去重，达到上限时静默拒绝并允许 UI 感知上限反馈）；
 * - 再次点击已选底片立即移除，剩余已选项序号紧凑重排（`1, 2, 3...`）；
 * - 所有操作文案与 TalkBack 无障碍朗读均为自然简练现代中文，严守无障碍与红线规范。
 */
object DarkroomBatchImportContract {

    /** 单次多选批量导入最大底片张数。 */
    const val MAX_BATCH_SELECTION: Int = 9

    /** 顶栏进入多选模式胶囊文案。 */
    const val MULTI_SELECT_ENTER_LABEL: String = "多选"

    /** 顶栏退出多选模式胶囊文案。 */
    const val MULTI_SELECT_EXIT_LABEL: String = "取消"

    /** 批导入进行中取消按钮文案。 */
    const val CANCEL_IMPORT_LABEL: String = "取消"

    /** 达到单次多选上限时的轻提示文案。 */
    const val LIMIT_REACHED_HINT: String = "已达 $MAX_BATCH_SELECTION 张上限"

    /**
     * 切换单张底片的选中状态：
     * - 空串或纯空白 [mediaId] 直接忽略并返回原状态；
     * - 已选中时移除该项，并保持其余选中项顺序紧凑重排（`1, 2, 3...`）；
     * - 未选中且已达到 [maxSelection] 上限时静默拒绝并返回原状态（调用方可通过对比状态或 [isSelectionLimitReached] 触发触觉/视觉上限反馈）；
     * - 未选中且未达上限时追加至末尾并确保处于多选模式。
     */
    fun toggleSelection(
        state: BatchSelectionState,
        mediaId: String,
        maxSelection: Int = MAX_BATCH_SELECTION,
    ): BatchSelectionState {
        val cleanId = mediaId.trim()
        if (cleanId.isEmpty()) return state

        val safeMax = maxSelection.coerceAtLeast(1)
        val normalizedIds = normalizeUniqueIds(state.selectedOrderIds)

        if (cleanId in normalizedIds) {
            val remaining = normalizedIds.filterNot { it == cleanId }
            return state.copy(
                isMultiSelectMode = state.isMultiSelectMode,
                selectedOrderIds = remaining,
            )
        }

        if (normalizedIds.size >= safeMax) {
            return if (normalizedIds == state.selectedOrderIds) {
                state
            } else {
                state.copy(selectedOrderIds = normalizedIds)
            }
        }

        return BatchSelectionState(
            isMultiSelectMode = true,
            selectedOrderIds = normalizedIds + cleanId,
        )
    }

    /**
     * 返回指定 [mediaId] 在当前选中序列中的 1-based 次序（用于底片右上角 `tnum` 序号圆标），未选中或空串返回 `null`。
     */
    fun selectionOrdinal(
        state: BatchSelectionState,
        mediaId: String,
    ): Int? {
        val cleanId = mediaId.trim()
        if (cleanId.isEmpty()) return null
        val index = state.selectedOrderIds.indexOf(cleanId)
        return if (index >= 0) index + 1 else null
    }

    /**
     * 长按底片进入多选模式并立即选中该底片；若 [mediaId] 为空串或纯空白则仅进入空多选模式。
     */
    fun enterMultiSelectWith(mediaId: String): BatchSelectionState {
        val cleanId = mediaId.trim()
        return if (cleanId.isEmpty()) {
            BatchSelectionState(
                isMultiSelectMode = true,
                selectedOrderIds = emptyList(),
            )
        } else {
            BatchSelectionState(
                isMultiSelectMode = true,
                selectedOrderIds = listOf(cleanId),
            )
        }
    }

    /**
     * 点击顶栏「多选」胶囊进入空多选模式。
     */
    fun enterMultiSelect(): BatchSelectionState = BatchSelectionState(
        isMultiSelectMode = true,
        selectedOrderIds = emptyList(),
    )

    /**
     * 退出多选模式并清空所有选中项。
     */
    fun clearSelection(): BatchSelectionState = BatchSelectionState(
        isMultiSelectMode = false,
        selectedOrderIds = emptyList(),
    )

    /**
     * 判断当前是否已达单次批量选择上限。
     */
    fun isSelectionLimitReached(
        state: BatchSelectionState,
        maxSelection: Int = MAX_BATCH_SELECTION,
    ): Boolean = state.selectedOrderIds.size >= maxSelection.coerceAtLeast(1)

    /**
     * 格式化底部行动胶囊主按钮文案（例如 `"导入 3 张底片"`）。
     */
    fun formatImportActionLabel(selectedCount: Int): String {
        val safeCount = selectedCount.coerceAtLeast(0)
        return if (safeCount == 0) {
            "选择要导入的底片"
        } else {
            "导入 $safeCount 张底片"
        }
    }

    /**
     * 格式化批量导入实时进度胶囊文案（例如 `"正在显影导入 2 / 5"`）。
     */
    fun formatProgressLabel(progress: BatchImportProgress): String {
        val safeTotal = progress.totalCount.coerceAtLeast(0)
        val safeCompleted = if (safeTotal > 0) {
            progress.completedCount.coerceIn(0, safeTotal)
        } else {
            0
        }
        val safeSucceeded = progress.succeededCount.coerceAtLeast(0)
        val safeFailed = progress.failedCount.coerceAtLeast(0)

        return if (progress.isRunning) {
            if (safeTotal > 0) {
                "正在显影导入 $safeCompleted / $safeTotal"
            } else {
                "正在显影导入"
            }
        } else {
            when {
                safeSucceeded > 0 && safeFailed > 0 -> "已导入 $safeSucceeded 张，$safeFailed 张跳过"
                safeSucceeded > 0 -> "已导入 $safeSucceeded 张底片"
                safeFailed > 0 -> "导入未能完成"
                else -> "准备导入底片"
            }
        }
    }

    /**
     * 构建底片缩略图在多选/普通模式下的 TalkBack 无障碍朗读文案，清晰播报选中次序。
     */
    fun buildSelectionAccessibilityLabel(
        baseLabel: String,
        ordinal: Int?,
        isMultiSelectMode: Boolean,
    ): String {
        val cleanBase = baseLabel.trim().ifEmpty { "相册底片" }
        if (!isMultiSelectMode) {
            return cleanBase
        }
        return if (ordinal != null && ordinal > 0) {
            "$cleanBase，已选第 $ordinal 张，双击取消选中"
        } else {
            "$cleanBase，未选中，双击加入批量导入"
        }
    }

    private fun normalizeUniqueIds(rawIds: List<String>): List<String> {
        if (rawIds.isEmpty()) return emptyList()
        val seen = LinkedHashSet<String>(rawIds.size)
        for (raw in rawIds) {
            val clean = raw.trim()
            if (clean.isNotEmpty()) {
                seen.add(clean)
            }
        }
        return seen.toList()
    }
}

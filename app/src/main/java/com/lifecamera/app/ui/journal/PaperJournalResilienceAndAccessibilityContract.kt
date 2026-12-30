package com.lifecamera.app.ui.journal

import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.layout.SafeAreaInsetsDp

/**
 * 手账草稿自动保存触发源。
 */
enum class PaperJournalAutosaveTrigger {
    /** 用户完成落笔、贴纸、便签或撤销/重做后的常规静默防抖保存。 */
    EDIT_DEBOUNCE,

    /** 宿主进入后台（`Lifecycle.Event.ON_PAUSE`）。 */
    LIFECYCLE_PAUSE,

    /** 宿主完全不可见（`Lifecycle.Event.ON_STOP`）。 */
    LIFECYCLE_STOP,

    /** 离开全屏手账详情页或切换相邻展品（`onDispose`）。 */
    EXIT_DETAIL,
}

/**
 * 手账草稿自动保存策略动作。
 */
enum class PaperJournalAutosaveAction {
    /** 无需落盘（尚未完成初始加载，或当前版本与已落盘版本一致）。 */
    SKIP,

    /** 延迟防抖后在 `Dispatchers.IO` 后台异步原子落盘。 */
    SCHEDULE_DEBOUNCED,

    /** 立刻在 `Dispatchers.IO` 后台异步原子刷盘（严禁阻塞主线程 I/O）。 */
    FLUSH_IMMEDIATELY,
}

/**
 * 单次自动保存评估决策快照（纯 Kotlin 不可变模型）。
 */
data class PaperJournalAutosaveDecision(
    val action: PaperJournalAutosaveAction,
    val delayMs: Long,
    val shouldRunAsyncIo: Boolean,
    val revisionToPersist: Int,
) {
    val shouldPersist: Boolean
        get() = action != PaperJournalAutosaveAction.SKIP
}

/**
 * 全屏 iOS Paper 手账草稿自动保存与异常自愈契约（纯 Kotlin，支持 JVM 单元测试）。
 *
 * 保障规范：
 * 1. **350ms 静默防抖**：最后一次编辑后等待 [AUTOSAVE_DEBOUNCE_MS]（`350ms`）在后台 `Dispatchers.IO` 静默原子落盘；
 * 2. **生命周期与退场零丢稿**：在 `ON_PAUSE` / `ON_STOP` / 退出详情页时，只要存在未落盘脏版本
 *    （`currentRevision != lastPersistedRevision`），立即触发异步后台刷盘，绝不阻塞主线程 I/O；
 * 3. **脏版本幂等**：未加载完成或 `currentRevision == lastPersistedRevision` 时安全跳过，避免冗余磁盘写入；
 * 4. **原子提交与损坏 JSON 自愈**：先写同目录 `.tmp` 再原子替换，读取损坏/截断 JSON 时安全降级为空手账文档，绝不崩溃或破坏原图。
 */
object PaperJournalAutosavePolicySpec {

    /** 最后一次编辑后的静默防抖后台保存时长（毫秒）。 */
    const val AUTOSAVE_DEBOUNCE_MS: Long = 350L

    /** 最小允许防抖时长（毫秒），防御异常配置值。 */
    const val MIN_DEBOUNCE_MS: Long = 50L

    /** 最大允许防抖时长（毫秒），避免过长延迟导致切后台前长时间未落盘。 */
    const val MAX_DEBOUNCE_MS: Long = 2000L

    /** 原子落盘临时文件后缀。 */
    const val TMP_FILE_SUFFIX: String = ".tmp"

    /**
     * 评估当前编辑/生命周期事件是否需要触发后台异步保存及防抖时长。
     */
    fun evaluateJournalAutosave(
        trigger: PaperJournalAutosaveTrigger,
        isLoaded: Boolean,
        currentRevision: Int,
        lastPersistedRevision: Int,
        debounceMs: Long = AUTOSAVE_DEBOUNCE_MS,
    ): PaperJournalAutosaveDecision {
        val safeCurrent = currentRevision.coerceAtLeast(0)
        val safePersisted = lastPersistedRevision.coerceAtLeast(0)
        if (!isLoaded || safeCurrent == safePersisted) {
            return PaperJournalAutosaveDecision(
                action = PaperJournalAutosaveAction.SKIP,
                delayMs = 0L,
                shouldRunAsyncIo = false,
                revisionToPersist = safePersisted,
            )
        }
        return when (trigger) {
            PaperJournalAutosaveTrigger.EDIT_DEBOUNCE -> PaperJournalAutosaveDecision(
                action = PaperJournalAutosaveAction.SCHEDULE_DEBOUNCED,
                delayMs = sanitizeDebounceMs(debounceMs),
                shouldRunAsyncIo = true,
                revisionToPersist = safeCurrent,
            )
            PaperJournalAutosaveTrigger.LIFECYCLE_PAUSE,
            PaperJournalAutosaveTrigger.LIFECYCLE_STOP,
            PaperJournalAutosaveTrigger.EXIT_DETAIL,
            -> PaperJournalAutosaveDecision(
                action = PaperJournalAutosaveAction.FLUSH_IMMEDIATELY,
                delayMs = 0L,
                shouldRunAsyncIo = true,
                revisionToPersist = safeCurrent,
            )
        }
    }

    /** 清洗防抖延迟配置，防止非正数或超大值导致异常。 */
    fun sanitizeDebounceMs(rawDebounceMs: Long): Long {
        if (rawDebounceMs <= 0L) return AUTOSAVE_DEBOUNCE_MS
        return rawDebounceMs.coerceIn(MIN_DEBOUNCE_MS, MAX_DEBOUNCE_MS)
    }

    /** 构造同目录原子写入临时文件名（`<target>.tmp`）。 */
    fun buildAtomicTmpFileName(targetFileName: String): String {
        val trimmed = targetFileName.trim().ifEmpty { "journal.json" }
        return if (trimmed.endsWith(TMP_FILE_SUFFIX)) trimmed else "$trimmed$TMP_FILE_SUFFIX"
    }

    /**
     * 快速预检原始 JSON 载荷是否明显为空、截断或损坏（含非法控制字符/未闭合括号）。
     */
    fun shouldTreatPayloadAsCorrupted(rawJson: String?): Boolean {
        if (rawJson == null) return true
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return true
        if (!trimmed.startsWith('{') || !trimmed.endsWith('}')) return true
        if (trimmed.indexOf('\u0000') >= 0) return true
        return false
    }

    /** 损坏或截断 JSON 容错回退：安全降级为空手账文档，绝不崩溃或触碰原图。 */
    fun createCorruptedFallbackDocument(photoId: String): PaperJournalDocument =
        PaperJournalDocument.empty(photoId)
}

/**
 * 顶层快捷契约函数，等价于 [PaperJournalAutosavePolicySpec.evaluateJournalAutosave]。
 */
fun evaluateJournalAutosave(
    trigger: PaperJournalAutosaveTrigger,
    isLoaded: Boolean,
    currentRevision: Int,
    lastPersistedRevision: Int,
    debounceMs: Long = PaperJournalAutosavePolicySpec.AUTOSAVE_DEBOUNCE_MS,
): PaperJournalAutosaveDecision = PaperJournalAutosavePolicySpec.evaluateJournalAutosave(
    trigger = trigger,
    isLoaded = isLoaded,
    currentRevision = currentRevision,
    lastPersistedRevision = lastPersistedRevision,
    debounceMs = debounceMs,
)

/**
 * 手账多分辨率屏幕分级。
 */
enum class PaperJournalScreenClass {
    /** 紧凑小屏（宽度 `<= 360dp`）。 */
    COMPACT,

    /** 标准直板屏（`360dp < 宽度 < 600dp`，覆盖主流 1080×2400 等直板机）。 */
    STANDARD,

    /** 折叠屏展开态或平板宽屏（宽度 `>= 600dp`）。 */
    FOLDABLE_WIDE,
}

/**
 * 多分辨率与折叠屏安全区自适应布局快照（所有数值单位为 `dp`，保证有限且非负）。
 */
data class PaperJournalSafeAreaLayout(
    val screenClass: PaperJournalScreenClass,
    val viewportWidthDp: Float,
    val viewportHeightDp: Float,
    val trayMaxWidthDp: Float,
    val inlineEditorMaxWidthDp: Float,
    val centerTrayHorizontally: Boolean,
    val topChromeTopPaddingDp: Float,
    val topChromeStartPaddingDp: Float,
    val topChromeEndPaddingDp: Float,
    val trayBottomPaddingDp: Float,
    val trayStartPaddingDp: Float,
    val trayEndPaddingDp: Float,
    val trayHorizontalInnerPaddingDp: Float,
    val minTouchTargetDp: Float,
    val toolButtonWidthDp: Float,
    val toolButtonHeightDp: Float,
    val actionButtonSizeDp: Float,
    val weightDotTouchTargetDp: Float,
    val swatchTouchTargetDp: Float,
    val stickerChipMinHeightDp: Float,
)

/**
 * 多分辨率与折叠屏安全区自适应契约（纯 Kotlin，支持 JVM 单元测试）。
 *
 * 布局不变量：
 * 1. 紧凑小屏（`<= 360dp`）：收紧内边距并采用 `48dp` 精巧画具热区，确保 5 支画具与顶部 6 枚微操作钮零裁切、零挤压；
 * 2. 标准直板屏（如 `1080×2400`）：保持既有全宽自然悬浮比例；
 * 3. 折叠屏/宽屏（`>= 600dp`）：悬浮画具托盘与文字便签编辑条自动水平居中并限宽 `<= 520dp`，杜绝工具栏异常拉伸；
 * 4. 所有交互控件（画具、粗细、色票、贴纸、文字、导出、折叠）触控热区恒定 `>= 48dp`，并与系统状态栏/导航栏/挖孔安全区零重叠；
 * 5. 对 `NaN` / `Infinity` / 非正数视口尺寸与安全区入参执行全量安全兜底。
 */
object PaperJournalLayoutSafeAreaSpec {

    /** 紧凑小屏宽度上限（dp）。 */
    const val COMPACT_MAX_WIDTH_DP: Float = 360f

    /** 折叠屏/宽屏宽度下限（dp）。 */
    const val WIDE_MIN_WIDTH_DP: Float = 600f

    /** 折叠屏/宽屏下悬浮画具托盘与文字便签编辑条最大宽度（dp）。 */
    const val WIDE_TRAY_MAX_WIDTH_DP: Float = 520f

    /** Android 无障碍最小触控热区边长（dp）。 */
    const val MIN_TOUCH_TARGET_DP: Float = AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP

    /** 异常/非正数视口尺寸兜底值（标准直板屏参考）。 */
    const val FALLBACK_VIEWPORT_WIDTH_DP: Float = 390f
    const val FALLBACK_VIEWPORT_HEIGHT_DP: Float = 844f

    private const val MAX_REASONABLE_VIEWPORT_DP: Float = 4096f
    private const val MAX_SAFE_INSET_DP: Float = 640f

    /** 根据视口宽度（dp）划分屏幕形态分级。 */
    fun classifyScreen(viewportWidthDp: Float): PaperJournalScreenClass {
        val safeWidth = sanitizePositiveDimension(viewportWidthDp, FALLBACK_VIEWPORT_WIDTH_DP)
        return when {
            safeWidth <= COMPACT_MAX_WIDTH_DP -> PaperJournalScreenClass.COMPACT
            safeWidth >= WIDE_MIN_WIDTH_DP -> PaperJournalScreenClass.FOLDABLE_WIDE
            else -> PaperJournalScreenClass.STANDARD
        }
    }

    /**
     * 计算多分辨率与折叠屏自适应手账安全区布局。
     */
    fun computeJournalSafeAreaLayout(
        viewportWidthDp: Float,
        viewportHeightDp: Float,
        safeArea: SafeAreaInsetsDp,
    ): PaperJournalSafeAreaLayout {
        val safeWidth = sanitizePositiveDimension(viewportWidthDp, FALLBACK_VIEWPORT_WIDTH_DP)
        val safeHeight = sanitizePositiveDimension(viewportHeightDp, FALLBACK_VIEWPORT_HEIGHT_DP)
        val topInset = sanitizeNonNegativeInset(safeArea.topDp)
        val bottomInset = sanitizeNonNegativeInset(safeArea.bottomDp)
        val startInset = sanitizeNonNegativeInset(safeArea.startDp)
        val endInset = sanitizeNonNegativeInset(safeArea.endDp)

        val screenClass = classifyScreen(safeWidth)
        val availableSafeWidth = (safeWidth - startInset - endInset).coerceAtLeast(MIN_TOUCH_TARGET_DP * 5f)

        val centerTrayHorizontally = screenClass == PaperJournalScreenClass.FOLDABLE_WIDE
        val trayMaxWidthDp = when (screenClass) {
            PaperJournalScreenClass.FOLDABLE_WIDE -> minOf(availableSafeWidth, WIDE_TRAY_MAX_WIDTH_DP)
            PaperJournalScreenClass.COMPACT,
            PaperJournalScreenClass.STANDARD,
            -> availableSafeWidth
        }

        val topChromeHorizontalGap = when (screenClass) {
            PaperJournalScreenClass.COMPACT -> 8f
            PaperJournalScreenClass.STANDARD -> 12f
            PaperJournalScreenClass.FOLDABLE_WIDE -> 20f
        }
        val topChromeTopGap = when (screenClass) {
            PaperJournalScreenClass.COMPACT -> 6f
            PaperJournalScreenClass.STANDARD -> 8f
            PaperJournalScreenClass.FOLDABLE_WIDE -> 12f
        }
        val trayBottomGap = if (screenClass == PaperJournalScreenClass.FOLDABLE_WIDE) 12f else 0f
        val trayHorizontalMargin = if (screenClass == PaperJournalScreenClass.FOLDABLE_WIDE) 16f else 0f

        val toolButtonWidthDp = when (screenClass) {
            PaperJournalScreenClass.COMPACT -> MIN_TOUCH_TARGET_DP
            PaperJournalScreenClass.STANDARD -> 56f
            PaperJournalScreenClass.FOLDABLE_WIDE -> 60f
        }.coerceAtLeast(MIN_TOUCH_TARGET_DP)

        val trayInnerPaddingDp = when (screenClass) {
            PaperJournalScreenClass.COMPACT -> 6f
            PaperJournalScreenClass.STANDARD -> 8f
            PaperJournalScreenClass.FOLDABLE_WIDE -> 14f
        }

        val inlineEditorMaxWidthDp = when (screenClass) {
            PaperJournalScreenClass.FOLDABLE_WIDE -> minOf(availableSafeWidth, WIDE_TRAY_MAX_WIDTH_DP)
            PaperJournalScreenClass.COMPACT,
            PaperJournalScreenClass.STANDARD,
            -> (availableSafeWidth - 20f).coerceAtLeast(MIN_TOUCH_TARGET_DP * 5f)
        }

        return PaperJournalSafeAreaLayout(
            screenClass = screenClass,
            viewportWidthDp = safeWidth,
            viewportHeightDp = safeHeight,
            trayMaxWidthDp = trayMaxWidthDp,
            inlineEditorMaxWidthDp = inlineEditorMaxWidthDp,
            centerTrayHorizontally = centerTrayHorizontally,
            topChromeTopPaddingDp = topInset + topChromeTopGap,
            topChromeStartPaddingDp = startInset + topChromeHorizontalGap,
            topChromeEndPaddingDp = endInset + topChromeHorizontalGap,
            trayBottomPaddingDp = bottomInset + trayBottomGap,
            trayStartPaddingDp = startInset + trayHorizontalMargin,
            trayEndPaddingDp = endInset + trayHorizontalMargin,
            trayHorizontalInnerPaddingDp = trayInnerPaddingDp,
            minTouchTargetDp = MIN_TOUCH_TARGET_DP,
            toolButtonWidthDp = toolButtonWidthDp,
            toolButtonHeightDp = 74f.coerceAtLeast(MIN_TOUCH_TARGET_DP),
            actionButtonSizeDp = MIN_TOUCH_TARGET_DP,
            weightDotTouchTargetDp = MIN_TOUCH_TARGET_DP,
            swatchTouchTargetDp = MIN_TOUCH_TARGET_DP,
            stickerChipMinHeightDp = MIN_TOUCH_TARGET_DP,
        )
    }

    /** 默认标准直板屏安全区布局（用于组件缺省参数兜底）。 */
    fun defaultStandardLayout(): PaperJournalSafeAreaLayout = computeJournalSafeAreaLayout(
        viewportWidthDp = FALLBACK_VIEWPORT_WIDTH_DP,
        viewportHeightDp = FALLBACK_VIEWPORT_HEIGHT_DP,
        safeArea = SafeAreaInsetsDp(topDp = 0f, bottomDp = 0f, startDp = 0f, endDp = 0f),
    )

    private fun sanitizePositiveDimension(raw: Float, fallback: Float): Float {
        if (!raw.isFinite() || raw <= 0f) return fallback
        return raw.coerceIn(240f, MAX_REASONABLE_VIEWPORT_DP)
    }

    private fun sanitizeNonNegativeInset(raw: Float): Float {
        if (!raw.isFinite() || raw <= 0f) return 0f
        return raw.coerceIn(0f, MAX_SAFE_INSET_DP)
    }
}

/**
 * 顶层快捷契约函数，等价于 [PaperJournalLayoutSafeAreaSpec.computeJournalSafeAreaLayout]。
 */
fun computeJournalSafeAreaLayout(
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    safeArea: SafeAreaInsetsDp,
): PaperJournalSafeAreaLayout = PaperJournalLayoutSafeAreaSpec.computeJournalSafeAreaLayout(
    viewportWidthDp = viewportWidthDp,
    viewportHeightDp = viewportHeightDp,
    safeArea = safeArea,
)

/**
 * TalkBack 无障碍朗读语义对（`contentDescription` + 可选 `stateDescription`）。
 */
data class PaperJournalSemanticLabel(
    val contentDescription: String,
    val stateDescription: String? = null,
)

/**
 * 全屏 iOS Paper 手账完整中文 TalkBack 无障碍语义契约（纯 Kotlin，支持 JVM 单元测试）。
 *
 * 覆盖范围：
 * - 5 支实体画具（钢笔、铅笔、水彩、马克笔、橡皮擦）；
 * - 3 档笔触粗细（细、中、粗）；
 * - 照片 OKLab 自适应色票与 9 色经典无印墨水色票（含当前选中态）；
 * - 6 款无印贴纸/和纸胶带与选择条开关；
 * - 自由文字便签（新增、3 字体、颜色、完成/取消）；
 * - 双指 Rewind 撤销/重做及托盘撤销/重做/清空；
 * - 托盘收起/展开与高清导出/分享。
 */
object PaperJournalAccessibilitySpec {

    /** 5 支画具中文 TalkBack 语义（含当前选中态）。 */
    fun brushToolSemantics(
        tool: PaperBrushTool,
        isSelected: Boolean,
    ): PaperJournalSemanticLabel = PaperJournalSemanticLabel(
        contentDescription = tool.accessibilityDescription.trim().ifEmpty { tool.displayName },
        stateDescription = if (isSelected) "当前使用中" else "未选中，双击切换",
    )

    /** 3 档笔触粗细中文 TalkBack 语义（细、中、粗）。 */
    fun strokeWeightSemantics(
        preset: PaperStrokeWeightPreset,
        isSelected: Boolean,
    ): PaperJournalSemanticLabel = PaperJournalSemanticLabel(
        contentDescription = preset.accessibilityDescription.trim().ifEmpty { "${preset.displayName}笔触" },
        stateDescription = if (isSelected) "已选中" else "未选中",
    )

    /** 照片自适应与经典无印墨水色票中文 TalkBack 语义（含当前选中态）。 */
    fun inkSwatchSemantics(
        swatch: PaperInkSwatch,
        isPhotoAdaptive: Boolean,
        isSelected: Boolean,
    ): PaperJournalSemanticLabel {
        val cleanName = swatch.name.trim().ifEmpty { "默认" }
        val desc = if (isPhotoAdaptive) {
            "照片自适应${cleanName}墨水"
        } else {
            "${cleanName}墨水"
        }
        return PaperJournalSemanticLabel(
            contentDescription = desc,
            stateDescription = if (isSelected) "当前已选中" else "未选中",
        )
    }

    /** 6 款无印贴纸/和纸胶带中文 TalkBack 语义。 */
    fun stickerKindSemantics(kind: JournalStickerKind): PaperJournalSemanticLabel =
        PaperJournalSemanticLabel(
            contentDescription = "贴上${kind.accessibilityDescription.trim().ifEmpty { kind.displayName }}",
            stateDescription = "可拖拽缩放与旋转",
        )

    /** 贴纸/胶带选择条展开/收起按钮语义。 */
    fun stickerPickerToggleSemantics(isOpen: Boolean): PaperJournalSemanticLabel =
        PaperJournalSemanticLabel(
            contentDescription = "贴纸与和纸胶带",
            stateDescription = if (isOpen) "已展开，双击收起" else "已收起，双击展开",
        )

    /** 新增自由文字便签按钮语义。 */
    fun textNoteAddSemantics(isEditing: Boolean = false): PaperJournalSemanticLabel =
        PaperJournalSemanticLabel(
            contentDescription = "新增手账文字便签",
            stateDescription = if (isEditing) "正在编辑文字便签" else "可自由拖拽与切换字体",
        )

    /** 文字便签 3 字体切换芯片语义。 */
    fun textNoteFontSemantics(
        style: JournalTextFontStyle,
        isSelected: Boolean,
    ): PaperJournalSemanticLabel = PaperJournalSemanticLabel(
        contentDescription = style.accessibilityDescription.trim().ifEmpty { style.displayName },
        stateDescription = if (isSelected) "当前字体" else "未选中",
    )

    /** 文字便签颜色色票语义。 */
    fun textNoteColorSemantics(
        swatch: PaperInkSwatch,
        isSelected: Boolean,
    ): PaperJournalSemanticLabel = PaperJournalSemanticLabel(
        contentDescription = "便签文字颜色：${swatch.name.trim().ifEmpty { "默认" }}",
        stateDescription = if (isSelected) "已选中" else "未选中",
    )

    /** 文字便签编辑条完成/取消动作语义。 */
    fun textNoteActionSemantics(isConfirm: Boolean): PaperJournalSemanticLabel =
        if (isConfirm) {
            PaperJournalSemanticLabel(
                contentDescription = "完成编辑文字便签",
                stateDescription = "保存便签内容",
            )
        } else {
            PaperJournalSemanticLabel(
                contentDescription = "取消编辑文字便签",
                stateDescription = "放弃本次修改",
            )
        }

    /** 撤销按钮中文 TalkBack 语义（同步提示支持双指逆时针 Rewind 撤销）。 */
    fun undoSemantics(
        canUndo: Boolean,
        undoDepth: Int = 0,
    ): PaperJournalSemanticLabel {
        val safeDepth = undoDepth.coerceAtLeast(0)
        val state = when {
            !canUndo -> "暂无可撤销步骤"
            safeDepth > 0 -> "可撤销 $safeDepth 步，也支持双指逆时针旋转撤销"
            else -> "可撤销，也支持双指逆时针旋转撤销"
        }
        return PaperJournalSemanticLabel(
            contentDescription = "撤销上一步",
            stateDescription = state,
        )
    }

    /** 重做按钮中文 TalkBack 语义（同步提示支持双指顺时针 Rewind 重做）。 */
    fun redoSemantics(
        canRedo: Boolean,
        redoDepth: Int = 0,
    ): PaperJournalSemanticLabel {
        val safeDepth = redoDepth.coerceAtLeast(0)
        val state = when {
            !canRedo -> "暂无可重做步骤"
            safeDepth > 0 -> "可重做 $safeDepth 步，也支持双指顺时针旋转重做"
            else -> "可重做，也支持双指顺时针旋转重做"
        }
        return PaperJournalSemanticLabel(
            contentDescription = "重做下一步",
            stateDescription = state,
        )
    }

    /** 双指旋转 Rewind 撤销/重做交互状态中文 TalkBack 语义。 */
    fun rewindGestureSemantics(
        direction: PaperRewindDirection,
        remainingSteps: Int,
        hitBoundary: Boolean,
    ): PaperJournalSemanticLabel {
        val safeRemaining = remainingSteps.coerceAtLeast(0)
        return when (direction) {
            PaperRewindDirection.UNDO -> PaperJournalSemanticLabel(
                contentDescription = "双指逆时针撤销",
                stateDescription = if (hitBoundary || safeRemaining == 0) {
                    "已回到最初状态"
                } else {
                    "剩余可撤销 $safeRemaining 步"
                },
            )
            PaperRewindDirection.REDO -> PaperJournalSemanticLabel(
                contentDescription = "双指顺时针重做",
                stateDescription = if (hitBoundary || safeRemaining == 0) {
                    "已回到最新状态"
                } else {
                    "剩余可重做 $safeRemaining 步"
                },
            )
            PaperRewindDirection.NONE -> PaperJournalSemanticLabel(
                contentDescription = "双指旋转撤销与重做",
                stateDescription = "逆时针撤销，顺时针重做",
            )
        }
    }

    /** 清空全部手账创作按钮语义。 */
    fun clearAllSemantics(hasContent: Boolean): PaperJournalSemanticLabel =
        PaperJournalSemanticLabel(
            contentDescription = "清空全部手账创作",
            stateDescription = if (hasContent) "可清空，支持撤销恢复" else "当前画布为空",
        )

    /** 顶部角落托盘收起/展开开关按钮语义。 */
    fun trayToggleSemantics(isExpanded: Boolean): PaperJournalSemanticLabel =
        PaperJournalSemanticLabel(
            contentDescription = if (isExpanded) "收起手账工具托盘" else "展开手账工具托盘",
            stateDescription = if (isExpanded) "工具托盘已展开" else "工具托盘已收起，满屏欣赏照片",
        )

    /** 托盘内一键收起按钮语义。 */
    fun trayCollapseSemantics(): PaperJournalSemanticLabel = PaperJournalSemanticLabel(
        contentDescription = "收起手账工具托盘",
        stateDescription = "满屏欣赏照片",
    )

    /** 高清导出至系统相册按钮语义。 */
    fun exportToGallerySemantics(
        hasJournalContent: Boolean,
        isExporting: Boolean = false,
    ): PaperJournalSemanticLabel {
        val label = if (hasJournalContent) "高清导出手账至相册" else "保存原图至相册"
        val state = when {
            isExporting -> "正在高清合成导出"
            hasJournalContent -> "无损合成照片与全部手账图层"
            else -> "直接保存当前原图"
        }
        return PaperJournalSemanticLabel(
            contentDescription = label,
            stateDescription = state,
        )
    }

    /** 高清分享手账作品/原图按钮语义。 */
    fun shareJournalSemantics(
        hasJournalContent: Boolean,
        isPreparing: Boolean = false,
    ): PaperJournalSemanticLabel {
        val label = if (hasJournalContent) "分享高清手账作品" else "分享原图"
        val state = when {
            isPreparing -> "正在准备分享文件"
            hasJournalContent -> "导出合成高清手账图并打开系统分享"
            else -> "打开系统分享面板"
        }
        return PaperJournalSemanticLabel(
            contentDescription = label,
            stateDescription = state,
        )
    }

    /** 顶部返回展厅画廊按钮语义。 */
    fun backToGallerySemantics(): PaperJournalSemanticLabel = PaperJournalSemanticLabel(
        contentDescription = "返回展厅画廊",
        stateDescription = "自动保存手账草稿",
    )

    /** 顶部右上角画框与导出分享微抽屉开关语义。 */
    fun infoDrawerToggleSemantics(isOpen: Boolean): PaperJournalSemanticLabel =
        PaperJournalSemanticLabel(
            contentDescription = "画框材质与高清导出菜单",
            stateDescription = if (isOpen) "已展开" else "已收起",
        )
}

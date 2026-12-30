package com.lifecamera.app.ui.journal

import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * iOS Paper（Paper by FiftyThree / WeTransfer）风格拟物物理画具枚举。
 *
 * 每种画具均带有独立物理笔锋参数：
 * - [FOUNTAIN_PEN]：钢笔，基于书写速度实时映射笔锋粗细变化（快写纤细收锋、慢写饱满厚重）；
 * - [MARKER]：斜头马克笔，半透明宽幅高亮叠加，适合荧光勾勒与色块标注；
 * - [PENCIL]：木质铅笔，细颗粒石墨质地与克制不透明度；
 * - [WATERCOLOR]：水彩毛笔，宽幅低不透明度多层柔边晕染；
 * - [ERASER]：橡皮擦，基于离屏图层 `BlendMode.Clear` 精准擦除笔迹且绝不损伤底图照片。
 */
@Serializable
enum class PaperBrushTool(
    val displayName: String,
    val accessibilityDescription: String,
    val baseWidthNormalized: Float,
    val minWidthMultiplier: Float,
    val maxWidthMultiplier: Float,
    val defaultOpacity: Float,
    val velocitySensitivity: Float,
    val isEraser: Boolean = false,
) {
    FOUNTAIN_PEN(
        displayName = "钢笔",
        accessibilityDescription = "钢笔，随书写速度呈现细腻笔锋粗细变化",
        baseWidthNormalized = 0.0085f,
        minWidthMultiplier = 0.42f,
        maxWidthMultiplier = 1.48f,
        defaultOpacity = 0.96f,
        velocitySensitivity = 1.0f,
    ),
    MARKER(
        displayName = "马克笔",
        accessibilityDescription = "马克笔，半透明高亮宽笔触",
        baseWidthNormalized = 0.028f,
        minWidthMultiplier = 0.90f,
        maxWidthMultiplier = 1.10f,
        defaultOpacity = 0.44f,
        velocitySensitivity = 0.12f,
    ),
    PENCIL(
        displayName = "铅笔",
        accessibilityDescription = "铅笔，细颗粒石墨笔触",
        baseWidthNormalized = 0.0062f,
        minWidthMultiplier = 0.82f,
        maxWidthMultiplier = 1.18f,
        defaultOpacity = 0.72f,
        velocitySensitivity = 0.25f,
    ),
    WATERCOLOR(
        displayName = "水彩笔刷",
        accessibilityDescription = "水彩笔刷，宽幅低不透明度柔边晕染",
        baseWidthNormalized = 0.044f,
        minWidthMultiplier = 0.86f,
        maxWidthMultiplier = 1.24f,
        defaultOpacity = 0.22f,
        velocitySensitivity = 0.30f,
    ),
    ERASER(
        displayName = "橡皮擦",
        accessibilityDescription = "橡皮擦，擦除照片上的手绘笔迹",
        baseWidthNormalized = 0.036f,
        minWidthMultiplier = 1.0f,
        maxWidthMultiplier = 1.0f,
        defaultOpacity = 1.0f,
        velocitySensitivity = 0.0f,
        isEraser = true,
    ),
}

/**
 * 手账高级墨水色票定义。
 */
data class PaperInkSwatch(
    val id: String,
    val name: String,
    val argb: Long,
)

/**
 * 9 枚精选高级手账墨水色盘：
 * 炭黑墨、暖象牙、朱红、焦糖琥珀、森林青、普鲁士靛、赤陶粉、暖沙灰、松石绿。
 */
val PAPER_INK_PALETTE: List<PaperInkSwatch> = listOf(
    PaperInkSwatch(id = "charcoal_ink", name = "炭黑墨", argb = 0xFF1A1A1E),
    PaperInkSwatch(id = "warm_ivory", name = "暖象牙", argb = 0xFFF5EFE4),
    PaperInkSwatch(id = "vermilion_red", name = "朱红", argb = 0xFFD94A38),
    PaperInkSwatch(id = "caramel_amber", name = "焦糖琥珀", argb = 0xFFD88B3A),
    PaperInkSwatch(id = "forest_teal", name = "森林青", argb = 0xFF2F6E5D),
    PaperInkSwatch(id = "prussian_indigo", name = "普鲁士靛", argb = 0xFF294673),
    PaperInkSwatch(id = "terracotta_blush", name = "赤陶粉", argb = 0xFFD48378),
    PaperInkSwatch(id = "warm_sand_gray", name = "暖沙灰", argb = 0xFF9C9388),
    PaperInkSwatch(id = "turquoise_green", name = "松石绿", argb = 0xFF3E9C94),
)

/**
 * 归一化矢量笔迹采样点（坐标严格钳制在 `0f..1f`，确保任意屏幕比例与后续高清导出 100% 像素级对齐）。
 */
@Serializable
data class JournalStrokePoint(
    val x: Float,
    val y: Float,
    val widthRatio: Float = 1f,
    val timestampMs: Long = 0L,
) {
    /** 返回清洗后的安全点，防御 NaN / Infinity 与越界坐标。 */
    fun sanitized(): JournalStrokePoint = JournalStrokePoint(
        x = PaperJournalContract.sanitizeNormalizedCoord(x),
        y = PaperJournalContract.sanitizeNormalizedCoord(y),
        widthRatio = PaperJournalContract.sanitizeWidthRatio(widthRatio),
        timestampMs = timestampMs.coerceAtLeast(0L),
    )
}

/**
 * 单条非破坏性矢量手账笔迹。
 *
 * 向后兼容说明：
 * - `weightMultiplier` 默认 `1.0f`（中档），旧版已落盘 JSON 无此字段时自动安全反序列化为 `1.0f`。
 */
@Serializable
data class JournalStroke(
    val id: String,
    val tool: PaperBrushTool,
    val colorArgb: Long,
    val baseWidthNormalized: Float,
    val opacity: Float,
    val points: List<JournalStrokePoint>,
    val weightMultiplier: Float = PaperStrokeWeightPreset.MEDIUM.multiplier,
) {
    /** 返回清洗后的安全笔迹，过滤非法数值并钳制所有坐标与物理参数。 */
    fun sanitized(): JournalStroke = JournalStroke(
        id = id.trim().ifEmpty { "stroke_${System.nanoTime()}" },
        tool = tool,
        colorArgb = colorArgb,
        baseWidthNormalized = PaperJournalContract.sanitizeNormalizedWidth(
            rawWidth = baseWidthNormalized,
            fallback = tool.baseWidthNormalized,
        ),
        opacity = PaperJournalContract.sanitizeOpacity(opacity, tool.defaultOpacity),
        points = points
            .take(PaperJournalContract.MAX_POINTS_PER_STROKE)
            .map { it.sanitized() },
        weightMultiplier = PaperStrokeWeightPreset.sanitizeWeightMultiplier(weightMultiplier),
    )
}

/** 契约语义别名，等价于 [JournalStroke]。 */
typealias PaperStroke = JournalStroke

/**
 * 单张照片对应的非破坏性手账矢量图层文档。
 *
 * 向后兼容说明：
 * - `stickers` 与 `textNotes` 均提供 `emptyList()` 默认值，确保第 80 轮已落盘的旧版 JSON 100% 无损反序列化。
 */
@Serializable
data class PaperJournalDocument(
    val version: Int = PaperJournalContract.CURRENT_SCHEMA_VERSION,
    val photoId: String,
    val strokes: List<JournalStroke> = emptyList(),
    val stickers: List<JournalStickerItem> = emptyList(),
    val textNotes: List<JournalTextNoteItem> = emptyList(),
    val updatedAtMillis: Long = 0L,
) {
    /** 当前文档是否包含任意有效手账创作内容（笔迹、贴纸或文字便签）。 */
    val hasJournalContent: Boolean
        get() = strokes.isNotEmpty() || stickers.isNotEmpty() || textNotes.isNotEmpty()

    /** 返回清洗后的安全文档，保留合法笔迹/贴纸/便签并限制上限防内存膨胀。 */
    fun sanitized(): PaperJournalDocument = PaperJournalDocument(
        version = version.coerceAtLeast(1),
        photoId = photoId.trim(),
        strokes = strokes
            .takeLast(PaperJournalContract.MAX_STROKES_PER_DOCUMENT)
            .map { it.sanitized() }
            .filter { it.points.isNotEmpty() },
        stickers = stickers
            .takeLast(PaperJournalStickerAndExportContract.MAX_STICKERS_PER_DOCUMENT)
            .map { it.sanitized() },
        textNotes = textNotes
            .takeLast(PaperJournalStickerAndExportContract.MAX_TEXT_NOTES_PER_DOCUMENT)
            .map { it.sanitized() }
            .filter { it.text.isNotBlank() },
        updatedAtMillis = updatedAtMillis.coerceAtLeast(0L),
    )

    companion object {
        fun empty(photoId: String): PaperJournalDocument = PaperJournalDocument(
            version = PaperJournalContract.CURRENT_SCHEMA_VERSION,
            photoId = photoId.trim(),
            strokes = emptyList(),
            stickers = emptyList(),
            textNotes = emptyList(),
            updatedAtMillis = 0L,
        )
    }
}

/**
 * 统一手账画布不可变快照（纳入有界撤销/重做历史栈：手绘笔迹 + 贴纸/和纸胶带 + 自由文字便签）。
 */
data class PaperJournalCanvasSnapshot(
    val strokes: List<JournalStroke> = emptyList(),
    val stickers: List<JournalStickerItem> = emptyList(),
    val textNotes: List<JournalTextNoteItem> = emptyList(),
) {
    val isEmpty: Boolean
        get() = strokes.isEmpty() && stickers.isEmpty() && textNotes.isEmpty()
}

/**
 * 统一有界撤销/重做栈，将手绘笔迹、贴纸/和纸胶带与自由文字便签的新增/移动/缩放/旋转/编辑/删除与清空全面纳入同一历史时间线，
 * 防止长时间创作造成内存膨胀。
 */
class PaperJournalUndoStack(
    initialStrokes: List<JournalStroke> = emptyList(),
    val maxHistoryEntries: Int = PaperJournalContract.DEFAULT_MAX_UNDO_HISTORY,
    initialStickers: List<JournalStickerItem> = emptyList(),
    initialTextNotes: List<JournalTextNoteItem> = emptyList(),
) {
    private val safeLimit: Int = maxHistoryEntries.coerceAtLeast(1)
    private val undoSnapshots: ArrayDeque<PaperJournalCanvasSnapshot> = ArrayDeque()
    private val redoSnapshots: ArrayDeque<PaperJournalCanvasSnapshot> = ArrayDeque()
    private var current: PaperJournalCanvasSnapshot = sanitizeSnapshot(
        strokes = initialStrokes,
        stickers = initialStickers,
        textNotes = initialTextNotes,
    )

    /** 当前完整画布图层快照（笔迹 + 贴纸 + 文字便签）。 */
    val currentSnapshot: PaperJournalCanvasSnapshot
        get() = current

    /** 当前画布笔迹快照（不可变视图，保持既有 API 兼容）。 */
    val currentStrokes: List<JournalStroke>
        get() = current.strokes

    /** 当前画布贴纸快照。 */
    val currentStickers: List<JournalStickerItem>
        get() = current.stickers

    /** 当前画布文字便签快照。 */
    val currentTextNotes: List<JournalTextNoteItem>
        get() = current.textNotes

    val canUndo: Boolean
        get() = undoSnapshots.isNotEmpty()

    val canRedo: Boolean
        get() = redoSnapshots.isNotEmpty()

    val undoDepth: Int
        get() = undoSnapshots.size

    val redoDepth: Int
        get() = redoSnapshots.size

    /** 重置画布至指定文档笔迹并清空历史记录（保持既有调用向后兼容）。 */
    fun reset(strokes: List<JournalStroke>) {
        reset(strokes = strokes, stickers = emptyList(), textNotes = emptyList())
    }

    /** 重置画布至完整文档快照并清空历史记录（用于切换照片或初次加载）。 */
    fun resetDocument(document: PaperJournalDocument) {
        val clean = document.sanitized()
        reset(
            strokes = clean.strokes,
            stickers = clean.stickers,
            textNotes = clean.textNotes,
        )
    }

    /** 重置画布至指定笔迹/贴纸/便签并清空历史记录。 */
    fun reset(
        strokes: List<JournalStroke>,
        stickers: List<JournalStickerItem>,
        textNotes: List<JournalTextNoteItem>,
    ) {
        undoSnapshots.clear()
        redoSnapshots.clear()
        current = sanitizeSnapshot(strokes = strokes, stickers = stickers, textNotes = textNotes)
    }

    /** 提交一条新笔迹，记录撤销快照并清空重做分支。 */
    fun pushStroke(stroke: JournalStroke): List<JournalStroke> {
        val clean = stroke.sanitized()
        if (clean.points.isEmpty()) return current.strokes
        commitNext(
            current.copy(
                strokes = (current.strokes + clean).takeLast(PaperJournalContract.MAX_STROKES_PER_DOCUMENT),
            ),
        )
        return current.strokes
    }

    /** 新增一枚手账贴纸/和纸胶带并纳入撤销历史。 */
    fun addSticker(sticker: JournalStickerItem): PaperJournalCanvasSnapshot {
        val clean = sticker.sanitized()
        val nextStickers = (current.stickers.filterNot { it.id == clean.id } + clean)
            .takeLast(PaperJournalStickerAndExportContract.MAX_STICKERS_PER_DOCUMENT)
        commitNext(current.copy(stickers = nextStickers))
        return current
    }

    /** 更新指定贴纸的位置/缩放/旋转/色票并纳入撤销历史。 */
    fun updateSticker(sticker: JournalStickerItem): PaperJournalCanvasSnapshot {
        val clean = sticker.sanitized()
        val idx = current.stickers.indexOfFirst { it.id == clean.id }
        if (idx < 0 || current.stickers[idx] == clean) return current
        val updated = current.stickers.toMutableList().apply { this[idx] = clean }
        commitNext(current.copy(stickers = updated))
        return current
    }

    /** 删除指定贴纸并纳入撤销历史。 */
    fun removeSticker(stickerId: String): PaperJournalCanvasSnapshot {
        if (current.stickers.none { it.id == stickerId }) return current
        commitNext(current.copy(stickers = current.stickers.filterNot { it.id == stickerId }))
        return current
    }

    /** 新增一条自由文字便签并纳入撤销历史。 */
    fun addTextNote(note: JournalTextNoteItem): PaperJournalCanvasSnapshot {
        val clean = note.sanitized()
        if (clean.text.isBlank()) return current
        val nextNotes = (current.textNotes.filterNot { it.id == clean.id } + clean)
            .takeLast(PaperJournalStickerAndExportContract.MAX_TEXT_NOTES_PER_DOCUMENT)
        commitNext(current.copy(textNotes = nextNotes))
        return current
    }

    /** 更新指定文字便签的文案/字体/位置/缩放/旋转/色票并纳入撤销历史（若文本清空则自动删除）。 */
    fun updateTextNote(note: JournalTextNoteItem): PaperJournalCanvasSnapshot {
        val clean = note.sanitized()
        val idx = current.textNotes.indexOfFirst { it.id == clean.id }
        if (idx < 0) return current
        if (clean.text.isBlank()) {
            return removeTextNote(clean.id)
        }
        if (current.textNotes[idx] == clean) return current
        val updated = current.textNotes.toMutableList().apply { this[idx] = clean }
        commitNext(current.copy(textNotes = updated))
        return current
    }

    /** 删除指定文字便签并纳入撤销历史。 */
    fun removeTextNote(noteId: String): PaperJournalCanvasSnapshot {
        if (current.textNotes.none { it.id == noteId }) return current
        commitNext(current.copy(textNotes = current.textNotes.filterNot { it.id == noteId }))
        return current
    }

    /** 撤销一步并返回更新后的完整图层快照。 */
    fun undoSnapshot(): PaperJournalCanvasSnapshot {
        if (undoSnapshots.isEmpty()) return current
        redoSnapshots.addLast(current)
        while (redoSnapshots.size > safeLimit) {
            redoSnapshots.removeFirst()
        }
        current = undoSnapshots.removeLast()
        return current
    }

    /** 重做一步并返回更新后的完整图层快照。 */
    fun redoSnapshot(): PaperJournalCanvasSnapshot {
        if (redoSnapshots.isEmpty()) return current
        recordUndoSnapshot(current)
        current = redoSnapshots.removeLast()
        return current
    }

    /** 清空全部手账图层（笔迹 + 贴纸 + 文字便签，可撤销）。 */
    fun clearAll(): PaperJournalCanvasSnapshot {
        if (current.isEmpty) return current
        commitNext(PaperJournalCanvasSnapshot())
        return current
    }

    /** 撤销一步并返回更新后的笔迹列表（保持既有单测兼容）。 */
    fun undo(): List<JournalStroke> = undoSnapshot().strokes

    /** 重做一步并返回更新后的笔迹列表（保持既有单测兼容）。 */
    fun redo(): List<JournalStroke> = redoSnapshot().strokes

    /** 清空全部手账图层并返回空笔迹列表（保持既有单测兼容）。 */
    fun clear(): List<JournalStroke> = clearAll().strokes

    private fun commitNext(next: PaperJournalCanvasSnapshot) {
        recordUndoSnapshot(current)
        redoSnapshots.clear()
        current = next
    }

    private fun recordUndoSnapshot(snapshot: PaperJournalCanvasSnapshot) {
        undoSnapshots.addLast(snapshot)
        while (undoSnapshots.size > safeLimit) {
            undoSnapshots.removeFirst()
        }
    }

    private fun sanitizeSnapshot(
        strokes: List<JournalStroke>,
        stickers: List<JournalStickerItem>,
        textNotes: List<JournalTextNoteItem>,
    ): PaperJournalCanvasSnapshot = PaperJournalCanvasSnapshot(
        strokes = strokes
            .takeLast(PaperJournalContract.MAX_STROKES_PER_DOCUMENT)
            .map { it.sanitized() }
            .filter { it.points.isNotEmpty() },
        stickers = stickers
            .takeLast(PaperJournalStickerAndExportContract.MAX_STICKERS_PER_DOCUMENT)
            .map { it.sanitized() },
        textNotes = textNotes
            .takeLast(PaperJournalStickerAndExportContract.MAX_TEXT_NOTES_PER_DOCUMENT)
            .map { it.sanitized() }
            .filter { it.text.isNotBlank() },
    )
}

/**
 * iOS Paper 手账工具托盘与编辑状态机（纯 Kotlin 不可变数据模型）。
 */
data class PaperJournalUiState(
    val activeTool: PaperBrushTool = PaperBrushTool.FOUNTAIN_PEN,
    val selectedInkIndex: Int = 1, // 默认暖象牙，在暗调与实拍照片上均清晰优雅
    val isTrayExpanded: Boolean = true,
    val isInfoDrawerOpen: Boolean = false,
    val isStickerPickerOpen: Boolean = false,
    val selectedLayerId: String? = null,
    val editingTextNoteId: String? = null,
    val strokeWeightPreset: PaperStrokeWeightPreset = PaperStrokeWeightPreset.MEDIUM,
    val photoAdaptiveColors: List<Long> = emptyList(),
) {
    /** 当前可用墨水色票全集：若已提取照片自适应 OKLab 3 色则前置融合进 9 色经典盘（共 12 色）。 */
    val allInkSwatches: List<PaperInkSwatch>
        get() = PaperPhotoAdaptivePaletteSpec.mergeWithClassicPalette(
            adaptiveColors = photoAdaptiveColors,
            classicPalette = PAPER_INK_PALETTE,
        )

    val activeInk: PaperInkSwatch
        get() {
            val palette = allInkSwatches
            return palette[selectedInkIndex.coerceIn(0, palette.lastIndex)]
        }

    /** 计算指定笔具的物理上浮高度（dp）：选中态上浮 10dp，未选中态 0dp。 */
    fun toolElevationDp(tool: PaperBrushTool): Float =
        if (tool == activeTool) PaperJournalContract.SELECTED_TOOL_ELEVATION_DP else 0f

    /** 切换当前画具（若托盘已收起则自动展开，收起贴纸微条/角落信息抽屉并取消选中图层）。 */
    fun selectTool(tool: PaperBrushTool): PaperJournalUiState = copy(
        activeTool = tool,
        isTrayExpanded = true,
        isInfoDrawerOpen = false,
        isStickerPickerOpen = false,
        selectedLayerId = null,
        editingTextNoteId = null,
    )

    /** 切换三档笔触粗细预设（细 / 中 / 粗）。 */
    fun selectStrokeWeight(preset: PaperStrokeWeightPreset): PaperJournalUiState = copy(
        strokeWeightPreset = preset,
        isInfoDrawerOpen = false,
    )

    /**
     * 注入异步提取的当前照片 OKLab 自适应 3 色墨水：
     * - 平滑保持当前已选经典色票不跳变（按前置自适应色票数量增量平移索引）。
     */
    fun withPhotoAdaptiveColors(colors: List<Long>): PaperJournalUiState {
        val normalized = colors
            .take(PaperPhotoAdaptivePaletteSpec.ADAPTIVE_SWATCH_COUNT)
            .map { (it and 0x00FFFFFFL) or 0xFF000000L }
        if (normalized == photoAdaptiveColors) return this
        val oldPrefix = photoAdaptiveColors.size.coerceAtMost(PaperPhotoAdaptivePaletteSpec.ADAPTIVE_SWATCH_COUNT)
        val newPrefix = normalized.size
        val nextIndex = if (selectedInkIndex >= oldPrefix) {
            selectedInkIndex - oldPrefix + newPrefix
        } else {
            selectedInkIndex.coerceIn(0, (newPrefix + PAPER_INK_PALETTE.size - 1).coerceAtLeast(0))
        }
        val maxIndex = (newPrefix + PAPER_INK_PALETTE.size - 1).coerceAtLeast(0)
        return copy(
            photoAdaptiveColors = normalized,
            selectedInkIndex = nextIndex.coerceIn(0, maxIndex),
        )
    }

    /** 选择墨水色票；若当前处于橡皮擦模式则自动切回钢笔以便立即可书写。 */
    fun selectInk(index: Int): PaperJournalUiState {
        val palette = allInkSwatches
        val clamped = index.coerceIn(0, palette.lastIndex)
        val nextTool = if (activeTool.isEraser) PaperBrushTool.FOUNTAIN_PEN else activeTool
        return copy(
            activeTool = nextTool,
            selectedInkIndex = clamped,
            isInfoDrawerOpen = false,
        )
    }

    /** 切换工具托盘展开/收起沉浸态。 */
    fun toggleTray(): PaperJournalUiState = setTrayExpanded(!isTrayExpanded)

    /** 显式设置工具托盘展开/收起状态（展开托盘时自动收起顶部微抽屉；收起托盘时收起贴纸条并取消选中）。 */
    fun setTrayExpanded(expanded: Boolean): PaperJournalUiState = copy(
        isTrayExpanded = expanded,
        isInfoDrawerOpen = if (expanded) false else isInfoDrawerOpen,
        isStickerPickerOpen = if (expanded) isStickerPickerOpen else false,
        selectedLayerId = if (expanded) selectedLayerId else null,
        editingTextNoteId = if (expanded) editingTextNoteId else null,
    )

    /** 切换底部贴纸/和纸胶带微选择条。 */
    fun toggleStickerPicker(): PaperJournalUiState = copy(
        isTrayExpanded = true,
        isStickerPickerOpen = !isStickerPickerOpen,
        isInfoDrawerOpen = false,
        editingTextNoteId = null,
    )

    /** 关闭贴纸微选择条。 */
    fun closeStickerPicker(): PaperJournalUiState =
        if (isStickerPickerOpen) copy(isStickerPickerOpen = false) else this

    /** 选中或取消选中画布上的贴纸/文字便签图层。 */
    fun selectLayer(layerId: String?): PaperJournalUiState = copy(
        selectedLayerId = layerId,
        isInfoDrawerOpen = false,
        editingTextNoteId = if (layerId == null || layerId != editingTextNoteId) null else editingTextNoteId,
    )

    /** 进入或退出指定文字便签的原地编辑模式。 */
    fun setEditingTextNote(noteId: String?): PaperJournalUiState = copy(
        editingTextNoteId = noteId,
        selectedLayerId = noteId ?: selectedLayerId,
        isStickerPickerOpen = false,
        isInfoDrawerOpen = false,
    )

    /** 切换顶部角落极简信息/画框微抽屉。 */
    fun toggleInfoDrawer(): PaperJournalUiState = copy(
        isInfoDrawerOpen = !isInfoDrawerOpen,
        isStickerPickerOpen = false,
        editingTextNoteId = null,
    )

    /** 关闭顶部角落微抽屉。 */
    fun closeInfoDrawer(): PaperJournalUiState =
        if (isInfoDrawerOpen) copy(isInfoDrawerOpen = false) else this
}

/**
 * iOS Paper 手账核心纯 Kotlin 物理与归一化契约（支持 JVM 单元测试）。
 */
object PaperJournalContract {

    const val CURRENT_SCHEMA_VERSION: Int = 1

    /** 选中笔具物理弹簧上浮高度（dp）。 */
    const val SELECTED_TOOL_ELEVATION_DP: Float = 10f

    /** 撤销/重做历史最大步数，有界防内存膨胀。 */
    const val DEFAULT_MAX_UNDO_HISTORY: Int = 64

    /** 单张文档最大保留笔迹数。 */
    const val MAX_STROKES_PER_DOCUMENT: Int = 500

    /** 单条笔迹最大采样点数。 */
    const val MAX_POINTS_PER_STROKE: Int = 2000

    /** 自动异步持久化防抖时长（毫秒，统一对齐至 [PaperJournalAutosavePolicySpec.AUTOSAVE_DEBOUNCE_MS] = 350ms）。 */
    const val AUTO_SAVE_DEBOUNCE_MS: Long = PaperJournalAutosavePolicySpec.AUTOSAVE_DEBOUNCE_MS

    /** 速度压感映射参考饱和速度（px/s）：超过该速度后钢笔收至最细笔锋。 */
    const val VELOCITY_REFERENCE_PX_PER_SEC: Float = 2400f

    /** 单次落笔像素最小绝对宽度下限（px）。 */
    const val MIN_STROKE_WIDTH_PX: Float = 1.5f

    /** 单次落笔像素最大绝对宽度上限（px）。 */
    const val MAX_STROKE_WIDTH_PX: Float = 140f

    /** 归一化宽度安全区间。 */
    const val MIN_NORMALIZED_WIDTH: Float = 0.001f
    const val MAX_NORMALIZED_WIDTH: Float = 0.12f

    /** 清洗归一化坐标至 `[0f, 1f]`，防御 `NaN` / `Infinity`。 */
    fun sanitizeNormalizedCoord(raw: Float): Float {
        if (!raw.isFinite()) return 0.5f
        return raw.coerceIn(0f, 1f)
    }

    /** 清洗笔锋宽度倍率至安全正区间，防御 `NaN` / `Infinity` / 零与负值。 */
    fun sanitizeWidthRatio(raw: Float): Float {
        if (!raw.isFinite()) return 1f
        return raw.coerceIn(0.25f, 2.5f)
    }

    /** 清洗归一化基础笔宽至合法区间。 */
    fun sanitizeNormalizedWidth(rawWidth: Float, fallback: Float): Float {
        val safeFallback = if (fallback.isFinite()) {
            fallback.coerceIn(MIN_NORMALIZED_WIDTH, MAX_NORMALIZED_WIDTH)
        } else {
            PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized
        }
        if (!rawWidth.isFinite() || rawWidth <= 0f) return safeFallback
        return rawWidth.coerceIn(MIN_NORMALIZED_WIDTH, MAX_NORMALIZED_WIDTH)
    }

    /** 清洗透明度至 `[0.05f, 1f]`。 */
    fun sanitizeOpacity(rawOpacity: Float, fallback: Float): Float {
        val safeFallback = if (fallback.isFinite()) fallback.coerceIn(0.05f, 1f) else 1f
        if (!rawOpacity.isFinite()) return safeFallback
        return rawOpacity.coerceIn(0.05f, 1f)
    }

    /**
     * 将屏幕像素坐标安全转换为归一化坐标（`0f..1f`）。
     * 宽高非法（`<= 0` 或非有限值）时安全返回中心 `(0.5f, 0.5f)`。
     */
    fun toNormalizedPoint(
        pixelX: Float,
        pixelY: Float,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        widthRatio: Float = 1f,
        timestampMs: Long = 0L,
    ): JournalStrokePoint {
        val normX = if (canvasWidthPx.isFinite() && canvasWidthPx > 0f && pixelX.isFinite()) {
            (pixelX / canvasWidthPx).coerceIn(0f, 1f)
        } else {
            0.5f
        }
        val normY = if (canvasHeightPx.isFinite() && canvasHeightPx > 0f && pixelY.isFinite()) {
            (pixelY / canvasHeightPx).coerceIn(0f, 1f)
        } else {
            0.5f
        }
        return JournalStrokePoint(
            x = normX,
            y = normY,
            widthRatio = sanitizeWidthRatio(widthRatio),
            timestampMs = timestampMs.coerceAtLeast(0L),
        )
    }

    /**
     * 速度-笔锋宽度物理映射函数：
     * - 钢笔（[PaperBrushTool.FOUNTAIN_PEN]）：速度越快笔锋越纤细锐利，慢速停顿出墨更丰润；
     * - 水彩笔刷（[PaperBrushTool.WATERCOLOR]）：慢速微晕加宽、快速略收窄；
     * - 铅笔与马克笔：轻微随速度微调保持手写自然呼吸感；
     * - 橡皮擦：恒定宽度确保精准擦除；
     * - 全参数防御 `NaN`、`Infinity` 与负值。
     */
    fun computeStrokeWidthPx(
        tool: PaperBrushTool,
        velocityPxPerSec: Float,
        canvasMinDimensionPx: Float,
        baseScale: Float = 1f,
    ): Float {
        val safeMinDim = if (canvasMinDimensionPx.isFinite() && canvasMinDimensionPx > 0f) {
            canvasMinDimensionPx
        } else {
            360f
        }
        val safeScale = if (baseScale.isFinite() && baseScale > 0f) {
            baseScale.coerceIn(0.4f, 3.0f)
        } else {
            1f
        }
        val basePx = safeMinDim * tool.baseWidthNormalized * safeScale
        val widthRatio = computeVelocityWidthRatio(tool = tool, velocityPxPerSec = velocityPxPerSec)
        return (basePx * widthRatio).coerceIn(MIN_STROKE_WIDTH_PX, MAX_STROKE_WIDTH_PX)
    }

    /**
     * 根据书写速度计算相对基础笔宽的倍率（用于写入 [JournalStrokePoint.widthRatio]）。
     */
    fun computeVelocityWidthRatio(
        tool: PaperBrushTool,
        velocityPxPerSec: Float,
    ): Float {
        if (tool.velocitySensitivity <= 0f || tool.minWidthMultiplier >= tool.maxWidthMultiplier) {
            return 1f
        }
        val safeVelocity = if (velocityPxPerSec.isFinite()) abs(velocityPxPerSec) else 0f
        val normalizedSpeed = (safeVelocity / VELOCITY_REFERENCE_PX_PER_SEC).coerceIn(0f, 1f)
        // 使用非线性缓出曲线模拟真实钢笔尖出墨张力：低速平缓丰润，中高速迅速收锋
        val curvedSpeed = 1f - (1f - normalizedSpeed) * (1f - normalizedSpeed)
        val rawMultiplier = tool.maxWidthMultiplier -
            (tool.maxWidthMultiplier - tool.minWidthMultiplier) * curvedSpeed
        val blended = 1f + (rawMultiplier - 1f) * tool.velocitySensitivity.coerceIn(0f, 1f)
        return sanitizeWidthRatio(blended)
    }
}

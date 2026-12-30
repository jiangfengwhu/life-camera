package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.journal.PaperJournalContract
import com.lifecamera.app.ui.journal.PaperJournalDocument
import kotlin.math.abs
import kotlin.math.min

/**
 * 首页 3D 博物馆画框手账文档有界 LRU 内存缓存契约（纯 Kotlin，支持 JVM 单测）：
 * - 统一规定有界 LRU 缓存容量上限（默认 32 份文档），杜绝长期浏览藏品引发内存泄漏；
 * - 定义单调递增版本号（`revision`）步进规则，保证详情页保存或清空手账后首页画框毫秒级即时同步。
 */
object PaperJournalMemoryCacheContract {

    /** 默认最大缓存文档数（覆盖当前焦点、邻近滑卡窗口与近期高频回看藏品）。 */
    const val DEFAULT_MAX_CACHE_ENTRIES: Int = 32

    /** 允许配置的最小/最大缓存容量安全边界。 */
    const val MIN_CACHE_ENTRIES: Int = 4
    const val MAX_CACHE_ENTRIES: Int = 128

    /** 清洗缓存容量至安全有界区间 `[MIN_CACHE_ENTRIES, MAX_CACHE_ENTRIES]`。 */
    fun sanitizeCapacity(requestedCapacity: Int): Int =
        requestedCapacity.coerceIn(MIN_CACHE_ENTRIES, MAX_CACHE_ENTRIES)

    /** 计算下一个单调递增版本号（防止负值或溢出回绕）。 */
    fun nextRevision(currentRevision: Long): Long =
        if (currentRevision < 0L || currentRevision == Long.MAX_VALUE) 1L else currentRevision + 1L

    /** 判断当前缓存条目数是否超过上限，需要触发最久未访问条目淘汰。 */
    fun shouldEvictEldest(currentSize: Int, maxCapacity: Int = DEFAULT_MAX_CACHE_ENTRIES): Boolean =
        currentSize > sanitizeCapacity(maxCapacity)
}

/**
 * 首页 3D 画框内窗手账只读预览的安全缩放与密度预算（纯 Kotlin 不可变数据）：
 * - 将画框内窗物理尺寸映射为稳定的等比缩放比例，确保笔迹粗细、和纸胶带/日期邮戳与文字便签
 *   在全屏手账编辑页与首页 3D 装裱画框之间视觉比例自然一致；
 * - 当画框尺寸非法（`<= 0`、`NaN`、`Infinity`）时，`isRenderable` 为 `false`，安全跳过绘制。
 */
data class FrameJournalPreviewBudget(
    val isRenderable: Boolean,
    val innerWidthPx: Float,
    val innerHeightPx: Float,
    val minDimensionPx: Float,
    val scaleRatioToReference: Float,
    val strokeWidthScale: Float,
    val minStrokeWidthPx: Float,
    val maxStrokeWidthPx: Float,
    val stickerScaleMultiplier: Float,
    val textNoteScaleMultiplier: Float,
    val pencilGrainStride: Int,
) {
    companion object {
        val EMPTY: FrameJournalPreviewBudget = FrameJournalPreviewBudget(
            isRenderable = false,
            innerWidthPx = 0f,
            innerHeightPx = 0f,
            minDimensionPx = 0f,
            scaleRatioToReference = 0f,
            strokeWidthScale = 0f,
            minStrokeWidthPx = 0f,
            maxStrokeWidthPx = 0f,
            stickerScaleMultiplier = 0f,
            textNoteScaleMultiplier = 0f,
            pencilGrainStride = 1,
        )
    }
}

/**
 * 首页 3D 博物馆画框与 iOS Paper 手账联动预览契约（纯 Kotlin，支持 JVM 单测）：
 * 1. 可见窗口按需渲染守卫（[shouldRenderJournalOverlayInFrame]）：仅中心主卡与紧邻侧卡（`|slotOffset| <= 1`）、
 *    非显影中且文档含有效内容时渲染，远端槽位零绘制开销；
 * 2. 安全缩放与密度预算（[computeFrameJournalPreviewBudget]）：防御 `NaN`/`Infinity`/`<= 0` 尺寸，
 *    自动按画框内窗物理尺寸缩放笔迹粗细边界、贴纸日期邮戳字号与便签比例。
 */
object MuseumFrameJournalPreviewContract {

    /** 首页 3D 画框允许加载与渲染手账预览的最大槽位偏移半径（中心主卡 0 + 左右紧邻侧卡 ±1）。 */
    const val MAX_VISIBLE_SLOT_OFFSET: Int = 1

    /** 触发安全绘制的最小内窗边长（px）。 */
    const val MIN_RENDERABLE_EDGE_PX: Float = 2f

    /** 参考全屏手账画布短边逻辑宽度（dp），用于计算画框内窗相对全屏的等比视觉缩放系数。 */
    const val REFERENCE_FULLSCREEN_MIN_DIM_DP: Float = 360f

    /** 内窗等比缩放系数安全区间，防止极窄分屏下笔迹过细消失或平板大屏下过度膨胀。 */
    const val MIN_PREVIEW_SCALE_RATIO: Float = 0.35f
    const val MAX_PREVIEW_SCALE_RATIO: Float = 1.25f

    /** 画框内窗最小安全笔迹像素粗细下限。 */
    const val MIN_FRAME_STROKE_WIDTH_PX: Float = 0.75f

    /**
     * 判断指定整数槽位偏移是否处于 `±1` 可见预热窗口，决定首页是否触发异步加载手账文档。
     */
    fun shouldLoadJournalDocumentForSlot(slotOffset: Int): Boolean =
        abs(slotOffset) <= MAX_VISIBLE_SLOT_OFFSET

    /**
     * 可见窗口按需渲染守卫（整数槽位偏移重载）：
     * 仅当文档非空且含有效手账内容、未处于像素针瀑布显影状态、且 `|slotOffset| <= 1` 时返回 `true`。
     */
    fun shouldRenderJournalOverlayInFrame(
        document: PaperJournalDocument?,
        slotOffset: Int,
        isDeveloping: Boolean = false,
    ): Boolean {
        if (isDeveloping) return false
        if (document == null || !document.hasJournalContent) return false
        return abs(slotOffset) <= MAX_VISIBLE_SLOT_OFFSET
    }

    /**
     * 可见窗口按需渲染守卫（浮点连续槽位偏移重载）：
     * 防御 `NaN`/`Infinity`，仅当 `|slotOffset| <= 1f`、未处于显影状态且文档含有效内容时返回 `true`。
     */
    fun shouldRenderJournalOverlayInFrame(
        document: PaperJournalDocument?,
        slotOffset: Float,
        isDeveloping: Boolean = false,
    ): Boolean {
        if (isDeveloping) return false
        if (document == null || !document.hasJournalContent) return false
        if (!slotOffset.isFinite()) return false
        return abs(slotOffset) <= MAX_VISIBLE_SLOT_OFFSET.toFloat()
    }

    /**
     * 根据 3D 画框内窗物理尺寸与屏幕密度计算安全缩放与渲染预算：
     * - 防御 `NaN`、`Infinity` 或 `<= MIN_RENDERABLE_EDGE_PX` 尺寸，返回 [FrameJournalPreviewBudget.EMPTY]；
     * - 自动根据内窗短边与全屏参考短边比值缩放笔迹最小/最大像素宽度、日期邮戳字号与便签边距比例；
     * - 当内窗尺寸较小时适当增大铅笔颗粒采样步长，减少小屏无意义微点过度绘制。
     */
    fun computeFrameJournalPreviewBudget(
        innerWidthPx: Float,
        innerHeightPx: Float,
        density: Float = 1f,
    ): FrameJournalPreviewBudget {
        if (!innerWidthPx.isFinite() || !innerHeightPx.isFinite()) {
            return FrameJournalPreviewBudget.EMPTY
        }
        if (innerWidthPx <= MIN_RENDERABLE_EDGE_PX || innerHeightPx <= MIN_RENDERABLE_EDGE_PX) {
            return FrameJournalPreviewBudget.EMPTY
        }
        val safeDensity = if (density.isFinite() && density > 0f) {
            density.coerceIn(0.75f, 5.0f)
        } else {
            1.0f
        }
        val minDimPx = min(innerWidthPx, innerHeightPx)
        val referenceMinDimPx = (REFERENCE_FULLSCREEN_MIN_DIM_DP * safeDensity).coerceAtLeast(1f)
        val scaleRatio = (minDimPx / referenceMinDimPx).coerceIn(
            MIN_PREVIEW_SCALE_RATIO,
            MAX_PREVIEW_SCALE_RATIO,
        )
        val minStrokePx = (PaperJournalContract.MIN_STROKE_WIDTH_PX * scaleRatio).coerceIn(
            MIN_FRAME_STROKE_WIDTH_PX,
            PaperJournalContract.MIN_STROKE_WIDTH_PX,
        )
        val maxStrokePx = (PaperJournalContract.MAX_STROKE_WIDTH_PX * scaleRatio).coerceIn(
            minStrokePx,
            PaperJournalContract.MAX_STROKE_WIDTH_PX,
        )
        val grainStride = when {
            minDimPx < 320f -> 3
            minDimPx < 640f -> 2
            else -> 1
        }
        return FrameJournalPreviewBudget(
            isRenderable = true,
            innerWidthPx = innerWidthPx,
            innerHeightPx = innerHeightPx,
            minDimensionPx = minDimPx,
            scaleRatioToReference = scaleRatio,
            strokeWidthScale = 1.0f,
            minStrokeWidthPx = minStrokePx,
            maxStrokeWidthPx = maxStrokePx,
            stickerScaleMultiplier = scaleRatio,
            textNoteScaleMultiplier = scaleRatio,
            pencilGrainStride = grainStride,
        )
    }
}

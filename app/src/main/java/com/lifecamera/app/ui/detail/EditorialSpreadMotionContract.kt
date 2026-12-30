package com.lifecamera.app.ui.detail

import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.museum.AmbientAuraInterpolationContract
import kotlin.math.abs
import kotlin.math.tanh

/**
 * 画册跨页多平面视差翻页实时物理变换结果（不可变值模型，纯 `graphicsLayer` 驱动）：
 * - [artworkTranslationFraction]：3D 装裱画作层（主视觉平面）归一化水平位移比例（含首尾 `tanh` 边缘柔和阻尼）；
 * - [editorialTranslationFraction]：下方非对称杂志排印与 Colophon 层（副视觉平面）归一化水平位移比例
 *   （相对画作层 `1.18×` 轻微先行，营造真实纸质画册双平面空间纵深感）；
 * - [rotationYDeg]：画作层极克制 3D 透视倾角（严格钳位在 `[-4.5f, 4.5f]`）；
 * - [scale]：画作层微缩放比例（严格钳位在 `[0.975f, 1.0f]`）；
 * - [editorialAlpha]：副视觉杂志排印层柔和透明度过渡（严格钳位在 `[0.42f, 1.0f]`，纯 `graphicsLayer` 渲染）；
 * - [isEdgeDamped]：是否处于首张右滑或末张左滑的边缘阻尼态。
 */
data class EditorialSpreadParallaxTransform(
    val artworkTranslationFraction: Float,
    val editorialTranslationFraction: Float,
    val rotationYDeg: Float,
    val scale: Float,
    val editorialAlpha: Float,
    val isEdgeDamped: Boolean,
)

/**
 * 第 56 轮画册跨页多平面视差翻页、OKLab 氛围光实时插值、相邻展品零白闪预取与出版级期号进度线契约
 * （纯 Kotlin，零 Android UI 依赖，100% 支持 JVM 独立单元测试）。
 *
 * 对标 MUBI / Cereal / Kinfolk / Apple News+ Monograph 翻页纵深与氛围连续性：
 * 1. **双平面杂志视差几何**：主视觉 3D 装裱画作层与下方非对称排印/Colophon 层按 `1.0× : 1.18×` 形成纸质画册双平面纵深，
 *    配合 `±4.5°` 极克制 3D 倾角、`[0.975f, 1.0f]` 微缩放与 `[0.42f, 1.0f]` 纯 `graphicsLayer` 透明度过渡；
 * 2. **OKLab 氛围光实时插值**：复用 [AmbientAuraInterpolationContract.lerpColorOklab] 最短色相弧插值算法，
 *    左右拖拽切页时深空微氛围光丝滑过渡、绝不跳色发灰；
 * 3. **相邻展品零闪预取规划**：精准返回 `currentIndex ± 1` 有效去重路径（排除自身与空白路径），供 Coil 静默预热；
 * 4. **出版级期号微进度线**：仅当画廊展品数 `> 1` 时激活，输出 `(currentIndex + 1) / totalCount` 安全钳位进度。
 */
object EditorialSpreadMotionContract {

    /** 副视觉杂志排印层相对主视觉画作层的视差先行倍率（1.18× 双平面纵深）。 */
    const val EDITORIAL_PARALLAX_MULTIPLIER: Float = 1.18f

    /** 画作层极克制 3D Y 轴倾角绝对值上限（度）。 */
    const val MAX_ROTATION_Y_DEG: Float = 4.5f

    /** 画作层拖拽期最小微缩放比例（[0.975f, 1.0f]）。 */
    const val MIN_ARTWORK_SCALE: Float = 0.975f

    /** 下方杂志排印层拖拽期最小透明度（[0.42f, 1.0f]，纯 graphicsLayer）。 */
    const val MIN_EDITORIAL_ALPHA: Float = 0.42f

    /** 首张右滑 / 末张左滑边缘 `tanh` 阻尼的渐近归一化位移上限。 */
    const val EDGE_DAMPING_MAX_FRACTION: Float = 0.28f

    /** 出版级顶部期号微进度线高度（0.5.dp）。 */
    const val ISSUE_PROGRESS_LINE_HEIGHT_DP: Float = 0.5f

    /** 出版级顶部期号微进度线暖象牙色值（`#CFCAC0`）。 */
    const val ISSUE_PROGRESS_LINE_COLOR_ARGB: Int = 0xFFCFCAC0.toInt()

    /** 出版级顶部期号微进度线透明度（32%）。 */
    const val ISSUE_PROGRESS_LINE_ALPHA: Float = 0.32f

    /** 静止态默认变换常量（零位移、零倾角、满比例、满不透明）。 */
    val IdentityTransform: EditorialSpreadParallaxTransform = EditorialSpreadParallaxTransform(
        artworkTranslationFraction = 0f,
        editorialTranslationFraction = 0f,
        rotationYDeg = 0f,
        scale = 1f,
        editorialAlpha = 1f,
        isEdgeDamped = false,
    )

    /**
     * 根据水平切页归一化拖拽偏移 [dragFraction]（`∈ [-1f, 1f]`，正值向右看上一张，负值向左看下一张）
     * 与首尾边界态（[isAtStart] / [isAtEnd]），计算双平面杂志视差几何变换参数：
     * - 非有限值或零偏移安全返回 [IdentityTransform]；
     * - 首张右滑（`isAtStart && dragFraction > 0`）或末张左滑（`isAtEnd && dragFraction < 0`）施加
     *   严格单调有界的 `tanh` 柔和阻尼；
     * - 副视觉杂志排印层位移严格保持主画作层的 `1.18×` 视差先行比例。
     */
    fun computeSpreadParallaxTransform(
        dragFraction: Float,
        isAtStart: Boolean,
        isAtEnd: Boolean,
    ): EditorialSpreadParallaxTransform {
        if (!dragFraction.isFinite() || abs(dragFraction) <= 1e-6f) {
            return IdentityTransform
        }

        val clampedDrag = dragFraction.coerceIn(-1f, 1f)
        val isEdgeOverscroll = (isAtStart && clampedDrag > 0f) || (isAtEnd && clampedDrag < 0f)

        val artworkTranslation = if (isEdgeOverscroll) {
            val sign = if (clampedDrag > 0f) 1f else -1f
            val absDrag = abs(clampedDrag).toDouble()
            val damped = EDGE_DAMPING_MAX_FRACTION * tanh(absDrag / EDGE_DAMPING_MAX_FRACTION).toFloat()
            if (damped.isFinite()) sign * damped else 0f
        } else {
            clampedDrag
        }

        val progress = abs(artworkTranslation).coerceIn(0f, 1f)
        val editorialTranslation = artworkTranslation * EDITORIAL_PARALLAX_MULTIPLIER
        val rotationYDeg = (artworkTranslation * MAX_ROTATION_Y_DEG)
            .coerceIn(-MAX_ROTATION_Y_DEG, MAX_ROTATION_Y_DEG)
        val scale = (1f - (1f - MIN_ARTWORK_SCALE) * progress)
            .coerceIn(MIN_ARTWORK_SCALE, 1f)
        val editorialAlpha = (1f - (1f - MIN_EDITORIAL_ALPHA) * progress)
            .coerceIn(MIN_EDITORIAL_ALPHA, 1f)

        return EditorialSpreadParallaxTransform(
            artworkTranslationFraction = artworkTranslation,
            editorialTranslationFraction = editorialTranslation,
            rotationYDeg = rotationYDeg,
            scale = scale,
            editorialAlpha = editorialAlpha,
            isEdgeDamped = isEdgeOverscroll,
        )
    }

    /**
     * 基于 OKLab 感知均匀色空间的最短色相弧实时拖拽氛围光插值：
     * - [dragFraction] `> 0f`（向右滑动预览上一张）：向 [prevAccentArgb] 丝滑过渡；
     * - [dragFraction] `< 0f`（向左滑动预览下一张）：向 [nextAccentArgb] 丝滑过渡；
     * - [dragFraction] `== 0f`、非有限值或对应方向邻色为 `null` 时，精确回落至 [currentAccentArgb]；
     * - 底层复用 [AmbientAuraInterpolationContract.lerpColorOklab]，确保互补色过渡始终保持高纯度、绝不跳色发灰。
     */
    fun resolveEditorialSwipeAuraColor(
        currentAccentArgb: Int,
        prevAccentArgb: Int?,
        nextAccentArgb: Int?,
        dragFraction: Float,
    ): Int {
        if (!dragFraction.isFinite() || abs(dragFraction) <= 1e-6f) {
            return currentAccentArgb
        }
        val targetArgb = when {
            dragFraction > 0f -> prevAccentArgb
            dragFraction < 0f -> nextAccentArgb
            else -> null
        } ?: return currentAccentArgb

        val progress = abs(dragFraction).coerceIn(0f, 1f)
        return AmbientAuraInterpolationContract.lerpColorOklab(
            fromArgb = currentAccentArgb,
            toArgb = targetArgb,
            fraction = progress,
        )
    }

    /**
     * 计算相邻展品零白闪预取路径列表（精准返回 `currentIndex ± 1` 的有效去重路径）：
     * - 优先预取下一张（`currentIndex + 1`），次优预取上一张（`currentIndex - 1`）；
     * - 自动排除无效空白路径、排除与当前展品相同的路径，并对重复路径去重；
     * - 空列表或单张展品安全返回空列表。
     */
    fun computeAdjacentPrefetchPaths(
        records: List<MemoryRecord>,
        currentIndex: Int,
    ): List<String> {
        if (records.size <= 1) return emptyList()
        val safeIndex = currentIndex.coerceIn(0, records.lastIndex)
        val currentPath = records[safeIndex].photoPath.trim()
        val result = LinkedHashSet<String>(2)

        val candidateIndices = intArrayOf(safeIndex + 1, safeIndex - 1)
        for (idx in candidateIndices) {
            if (idx !in records.indices || idx == safeIndex) continue
            val candidatePath = records[idx].photoPath.trim()
            if (candidatePath.isEmpty()) continue
            if (candidatePath == currentPath) continue
            result.add(candidatePath)
        }
        return result.toList()
    }

    /**
     * 计算出版级期号微进度线比例：
     * - 仅当 `totalCount > 1` 时激活，返回安全钳位后的 `(currentIndex + 1) / totalCount`；
     * - 单张展品（`totalCount <= 1`）返回 `0f` 表示无需展示进度线。
     */
    fun computeIssueProgressFraction(
        currentIndex: Int,
        totalCount: Int,
    ): Float {
        if (totalCount <= 1) return 0f
        val safeIndex = currentIndex.coerceIn(0, totalCount - 1)
        return ((safeIndex + 1).toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
    }
}

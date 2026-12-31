package com.lifecamera.app.ui.museum

import androidx.compose.ui.graphics.Color
import com.lifecamera.app.data.MemoryRecord
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * 3D 精装画册装帧主题（由底部左侧调色板纯白悬浮圆钮循环切换）：
 * - [GALLERY_WHITE]：1:1 对标 Popsa 经典的纯净奶白精装画册 + 极淡薰衣草紫摄影棚背景；
 * - [ROSE_MIST]：柔雾樱粉布面装帧 + 温润象牙艺术纸；
 * - [NORDIC_SLATE]：静谧暮蓝棉麻装帧 + 冷白画廊棉纸。
 */
enum class PhotobookCoverTheme(
    val displayName: String,
    val pagePaperColor: Color,
    val coverRimTint: Color,
    val backdropTintOverlay: Color,
) {
    GALLERY_WHITE(
        displayName = "纯净奶白精装",
        pagePaperColor = Color(0xFFFFFFFF),
        coverRimTint = Color.Transparent,
        backdropTintOverlay = Color.Transparent,
    ),
    ROSE_MIST(
        displayName = "柔雾樱粉精装",
        pagePaperColor = Color(0xFFFFFCFB),
        coverRimTint = Color(0xFFF3DCE5).copy(alpha = 0.22f),
        backdropTintOverlay = Color(0xFFF8E6EE).copy(alpha = 0.26f),
    ),
    NORDIC_SLATE(
        displayName = "静谧暮蓝精装",
        pagePaperColor = Color(0xFFFAFBFD),
        coverRimTint = Color(0xFFD9E3F4).copy(alpha = 0.24f),
        backdropTintOverlay = Color(0xFFE2EBF8).copy(alpha = 0.26f),
    );

    fun next(): PhotobookCoverTheme {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }
}

/**
 * 3D 精装画册中轴书脊翻页透视参数快照（纯不可变数据，供绘制期读取与 JVM 单元测试校验）。
 */
data class PhotobookPageTurnTransform(
    /** 翻动书页绕中轴书脊的 3D 旋转角度（度，范围 -165°..165°）。 */
    val leafRotationYDeg: Float,
    /** 整本画册随翻页产生的微幅呼吸缩放。 */
    val spreadScale: Float,
    /** 投射在下方静止页上的动态软阴影不透明度（0f..MAX_CAST_SHADOW_ALPHA）。 */
    val castShadowAlpha: Float,
    /** 翻动纸页折脊处的高光扫带强度（0f..MAX_CREASE_HIGHLIGHT_ALPHA）。 */
    val creaseHighlightAlpha: Float,
    /** 书页是否已翻越 90° 中线（决定是否展示纸页背面镜像内容）。 */
    val isShowingBackFace: Boolean,
)

/**
 * 首页 3D 精装画册跨页网格契约（严格 1:1 对标 `popsa_07_3d_page_turn.jpg`，纯 Kotlin，支持 JVM 单测）：
 * - 默认启动即直接进入 3D 精装画册跨页网格（彻底废除旧版“独立单图 vs 4×4 活页夹”的双模式割裂）；
 * - 每页采用干净利落的 **2×2 = 4 张** 杂志留白网格，每个跨页（左页 + 右页）共展示 **8 张**照片；
 * - 照片不足时自然按已有照片排版，空槽保持纯净优雅的纯白画册纸面，彻底告别 `+` 号空洞矩阵。
 */
object HomeAlbumGridContract {
    /** 单页网格列数（2×2 杂志留白网格）。 */
    const val COLUMNS_PER_PAGE: Int = 2

    /** 单页网格行数（2×2 杂志留白网格）。 */
    const val ROWS_PER_PAGE: Int = 2

    /** 单页照片容量（4 张）。 */
    const val PHOTOS_PER_PAGE: Int = COLUMNS_PER_PAGE * ROWS_PER_PAGE

    /** 每个跨页包含左右 2 页。 */
    const val PAGES_PER_SPREAD: Int = 2

    /** 每个跨页总容量（左页 4 张 + 右页 4 张 = 8 张）。 */
    const val PHOTOS_PER_SPREAD: Int = PHOTOS_PER_PAGE * PAGES_PER_SPREAD

    /** 3D 精装画册静止态微微立体倾斜仰角（度）。 */
    const val BOOK_REST_ROTATION_X_DEG: Float = 7.5f

    /** 3D 精装画册翻页最大旋转角度（度）。 */
    const val MAX_LEAF_ROTATION_Y_DEG: Float = 165f

    /** 翻页投射在下一页上的最大动态软阴影不透明度。 */
    const val MAX_CAST_SHADOW_ALPHA: Float = 0.34f

    /** 翻页纸面弯曲高光最大不透明度。 */
    const val MAX_CREASE_HIGHLIGHT_ALPHA: Float = 0.32f

    /** 计算给定照片总数对应的精装画册跨页总数（0 张时仍呈现 1 个纯净空白精装跨页）。 */
    fun computeSpreadCount(totalPhotos: Int): Int {
        if (totalPhotos <= 0) return 1
        return (totalPhotos + PHOTOS_PER_SPREAD - 1) / PHOTOS_PER_SPREAD
    }

    /** 将照片全局索引映射至对应的画册跨页页码（0-based）。 */
    fun computeSpreadIndexForPhoto(photoIndex: Int, totalPhotos: Int): Int {
        if (totalPhotos <= 0) return 0
        val spreadCount = computeSpreadCount(totalPhotos)
        val clamped = photoIndex.coerceIn(0, totalPhotos - 1)
        return (clamped / PHOTOS_PER_SPREAD).coerceIn(0, spreadCount - 1)
    }

    /** 查找指定 `recordId` 所在的跨页索引（用于拍照/导入显影自动定位对应跨页）。 */
    fun findSpreadIndexForRecordId(
        memories: List<MemoryRecord>,
        recordId: String?,
    ): Int {
        if (recordId.isNullOrBlank() || memories.isEmpty()) return 0
        val idx = memories.indexOfFirst { it.id == recordId }
        if (idx < 0) return 0
        return computeSpreadIndexForPhoto(idx, memories.size)
    }

    /** 将跨页索引映射回该跨页第一张照片的全局索引。 */
    fun computeFirstPhotoIndexOfSpread(spreadIndex: Int, totalPhotos: Int): Int {
        if (totalPhotos <= 0) return 0
        val spreadCount = computeSpreadCount(totalPhotos)
        val clamped = spreadIndex.coerceIn(0, spreadCount - 1)
        return (clamped * PHOTOS_PER_SPREAD).coerceIn(0, totalPhotos - 1)
    }

    /**
     * 为指定跨页的左页（`isRightPage = false`）或右页（`isRightPage = true`）构建 2×2 = 4 个槽位列表。
     * 不足 4 张的槽位返回 `null`，在 UI 层渲染为纯粹优雅的空白画册纸面（零 `+` 号空洞）。
     */
    fun buildHalfPageSlots(
        memories: List<MemoryRecord>,
        spreadIndex: Int,
        isRightPage: Boolean,
    ): List<MemoryRecord?> {
        if (memories.isEmpty() || spreadIndex < 0) {
            return List(PHOTOS_PER_PAGE) { null }
        }
        val base = spreadIndex * PHOTOS_PER_SPREAD + if (isRightPage) PHOTOS_PER_PAGE else 0
        return List(PHOTOS_PER_PAGE) { slot ->
            memories.getOrNull(base + slot)
        }
    }

    /**
     * 根据 `HorizontalPager` 连续偏移 `pageOffset`（范围 `-1f..1f`）计算中轴书脊 3D 翻页变换参数：
     * - `pageOffset = 0f` 时静止摊平；
     * - 翻动过程中按平滑曲线驱动书页绕中轴旋转、生成动态投影与纸页折脊高光，并在过 90° 后切换至背面内容。
     */
    fun computeSpreadPageTurnTransform(pageOffset: Float): PhotobookPageTurnTransform {
        val safeOffset = if (pageOffset.isFinite()) pageOffset.coerceIn(-1f, 1f) else 0f
        val absOffset = abs(safeOffset)
        val eased = absOffset * absOffset * (3f - 2f * absOffset)
        val rotationY = (-safeOffset * MAX_LEAF_ROTATION_Y_DEG)
            .coerceIn(-MAX_LEAF_ROTATION_Y_DEG, MAX_LEAF_ROTATION_Y_DEG)
        val spreadScale = 1f - 0.035f * sin(absOffset * PI.toFloat()).coerceIn(0f, 1f)
        val shadowWave = sin(absOffset * PI.toFloat()).coerceIn(0f, 1f)
        val castShadowAlpha = (shadowWave * MAX_CAST_SHADOW_ALPHA).coerceIn(0f, MAX_CAST_SHADOW_ALPHA)
        val highlightAlpha = (eased * shadowWave * MAX_CREASE_HIGHLIGHT_ALPHA)
            .coerceIn(0f, MAX_CREASE_HIGHLIGHT_ALPHA)
        return PhotobookPageTurnTransform(
            leafRotationYDeg = rotationY,
            spreadScale = spreadScale,
            castShadowAlpha = castShadowAlpha,
            creaseHighlightAlpha = highlightAlpha,
            isShowingBackFace = abs(rotationY) > 90f,
        )
    }
}

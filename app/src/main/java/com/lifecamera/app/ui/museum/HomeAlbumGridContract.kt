package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.MemoryRecord
import kotlin.math.abs

/**
 * 首页双视图模式：单张 3D 实体相卡 vs 4×4（每页 16 张）实体插袋相册页。
 */
enum class HomeGalleryViewMode {
    SINGLE_CARD,
    ALBUM_GRID_4X4,
}

/**
 * 4×4 实体相册翻页时的 3D 透视弯曲与光影联动参数快照（纯不可变数据，供绘制期读取与 JVM 单测校验）。
 */
data class AlbumPageTurnTransform(
    val rotationYDeg: Float,
    val scale: Float,
    val translationXFraction: Float,
    val spineShadowAlpha: Float,
    val sheenSweepOffset: Float,
)

/**
 * 首页 4×4（每页固定 16 张）实体插袋相册分页、翻页物理与无障碍语义契约（纯 Kotlin，可直接在 JVM 单元测试校验）。
 */
object HomeAlbumGridContract {
    const val COLUMNS: Int = 4
    const val ROWS: Int = 4
    const val PHOTOS_PER_PAGE: Int = COLUMNS * ROWS

    const val MAX_PAGE_ROTATION_Y_DEG: Float = 22f
    const val MIN_PAGE_SCALE: Float = 0.93f
    const val MAX_SPINE_SHADOW_ALPHA: Float = 0.28f

    const val A11Y_SWITCH_TO_ALBUM_GRID: String = "切换至 4×4 实体相册网格"
    const val A11Y_SWITCH_TO_SINGLE_CARD: String = "切换至单卡画框视图"

    /** 计算给定照片总数对应的 4×4 相册总页数（0 张返回 0 页，1..16 张返回 1 页，17..32 张返回 2 页）。 */
    fun computePageCount(totalPhotos: Int): Int {
        if (totalPhotos <= 0) return 0
        return (totalPhotos + PHOTOS_PER_PAGE - 1) / PHOTOS_PER_PAGE
    }

    /** 将单卡照片索引映射至对应的 4×4 相册页码。 */
    fun computePageIndexForPhoto(photoIndex: Int, totalPhotos: Int): Int {
        val pageCount = computePageCount(totalPhotos)
        if (pageCount <= 0) return 0
        val clampedPhoto = photoIndex.coerceIn(0, totalPhotos - 1)
        return (clampedPhoto / PHOTOS_PER_PAGE).coerceIn(0, pageCount - 1)
    }

    /** 将 4×4 相册页码映射回该页第一张照片的索引（用于切回单卡视图时保持浏览位置连续）。 */
    fun computeFirstPhotoIndexOfPage(pageIndex: Int, totalPhotos: Int): Int {
        if (totalPhotos <= 0) return 0
        val pageCount = computePageCount(totalPhotos)
        val clampedPage = pageIndex.coerceIn(0, pageCount - 1)
        return (clampedPage * PHOTOS_PER_PAGE).coerceIn(0, totalPhotos - 1)
    }

    /**
     * 为指定页码构建严格固定 16 槽位（4×4）的相册插袋列表：
     * 末页不足 16 张的尾部槽位返回 `null`，在 UI 层渲染为真实半透明磨砂空 PP 塑料插袋。
     */
    fun buildPageSlots(
        memories: List<MemoryRecord>,
        pageIndex: Int,
    ): List<MemoryRecord?> {
        if (memories.isEmpty() || pageIndex < 0) {
            return List(PHOTOS_PER_PAGE) { null }
        }
        val start = pageIndex * PHOTOS_PER_PAGE
        return List(PHOTOS_PER_PAGE) { slot ->
            memories.getOrNull(start + slot)
        }
    }

    /** 切换首页视图模式（单卡 <-> 4×4 相册网格）。 */
    fun toggleViewMode(current: HomeGalleryViewMode): HomeGalleryViewMode = when (current) {
        HomeGalleryViewMode.SINGLE_CARD -> HomeGalleryViewMode.ALBUM_GRID_4X4
        HomeGalleryViewMode.ALBUM_GRID_4X4 -> HomeGalleryViewMode.SINGLE_CARD
    }

    /** 返回右上角纯图标物理拨杆按钮对应的中文 TalkBack 无障碍描述。 */
    fun toggleButtonContentDescription(mode: HomeGalleryViewMode): String = when (mode) {
        HomeGalleryViewMode.SINGLE_CARD -> A11Y_SWITCH_TO_ALBUM_GRID
        HomeGalleryViewMode.ALBUM_GRID_4X4 -> A11Y_SWITCH_TO_SINGLE_CARD
    }

    /**
     * 根据 `HorizontalPager` 的连续页偏移 `pageOffset` 计算真实实体相册页的 3D 翻页弯曲、阻尼缩放、
     * 书脊折痕阴影与 PP 透明插袋反光扫移偏移。
     */
    fun computePageTurnTransform(pageOffset: Float): AlbumPageTurnTransform {
        val safeOffset = if (pageOffset.isFinite()) pageOffset.coerceIn(-1.5f, 1.5f) else 0f
        val absOffset = abs(safeOffset).coerceIn(0f, 1f)
        val eased = absOffset * absOffset * (3f - 2f * absOffset)
        val rotationY = (-safeOffset * MAX_PAGE_ROTATION_Y_DEG).coerceIn(-MAX_PAGE_ROTATION_Y_DEG, MAX_PAGE_ROTATION_Y_DEG)
        val scale = 1f - (1f - MIN_PAGE_SCALE) * eased
        val txFraction = -safeOffset * 0.06f
        val spineShadow = (absOffset * MAX_SPINE_SHADOW_ALPHA).coerceIn(0f, MAX_SPINE_SHADOW_ALPHA)
        val sheenOffset = safeOffset * 0.42f
        return AlbumPageTurnTransform(
            rotationYDeg = rotationY,
            scale = scale,
            translationXFraction = txFraction,
            spineShadowAlpha = spineShadow,
            sheenSweepOffset = sheenOffset,
        )
    }
}

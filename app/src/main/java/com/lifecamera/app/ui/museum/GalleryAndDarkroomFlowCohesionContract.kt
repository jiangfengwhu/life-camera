package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.perf.CraftRenderTier

/**
 * 3D 画框内窗微景深视差渲染规格（纯 Kotlin 不可变数据）：
 * - 通过单一 `graphicsLayer` 同时驱动照片原图与 [com.lifecamera.app.ui.journal.PaperJournalReadOnlyOverlay]，
 *   确保照片与手账笔迹/贴纸/便签保持 100% 像素级锁死同步，零相对漂移、零组合期重组；
 * - [overscanScale] 锁定为防露黑安全预放大比例（生效时 `1.035f`，静默时 `1.0f`），确保 `±3.5dp` 视差平移后内窗四边绝不露黑缝。
 */
data class FrameInnerDepthParallaxSpec(
    val isActive: Boolean,
    val offsetXDp: Float,
    val offsetYDp: Float,
    val overscanScale: Float,
) {
    companion object {
        /** 静默恒等态（非中心槽位、显影中或 `THERMAL_GUARD` 热降级时严格零偏移、零放大）。 */
        val IDENTITY: FrameInnerDepthParallaxSpec = FrameInnerDepthParallaxSpec(
            isActive = false,
            offsetXDp = 0f,
            offsetYDp = 0f,
            overscanScale = 1.0f,
        )
    }
}

/**
 * 全屏 iOS Paper 手账详情页翻页后返回首页 3D 画廊的卡组归位同步规格（纯 Kotlin 不可变数据）：
 * - [entryIndex] 与 [returnIndex] 均经过安全边界钳位，绝不越界；
 * - 仅当用户在详情页实际翻页至不同于入口的展品时 [shouldSyncDeckIndex] 为 `true`；
 * - 仅当发生跨展品翻页且非 `THERMAL_GUARD` 热降级态时 [shouldPlayReturnDetent] 为 `true`，触发轻柔回弹落位触觉确认。
 */
data class DetailReturnDeckSyncSpec(
    val entryIndex: Int,
    val returnIndex: Int,
    val shouldSyncDeckIndex: Boolean,
    val shouldPlayReturnDetent: Boolean,
    val indexDelta: Int,
)

/**
 * 暗房底片库胶片格手账印记微标规格（纯 Kotlin 不可变数据，严格零文字、零容器边框）：
 * - 仅依据 `PaperJournalStorage.peekCachedDocument` 内存快查结果判定，绝不触发主线程或磁盘 I/O；
 * - 当照片留有非空手账创作且未处于多选态/无选中序号标时，在底片右下角渲染极克制 `4.dp` 暖象牙微光墨点。
 */
data class DarkroomJournalInkDotSpec(
    val visible: Boolean,
    val dotDiameterDp: Float = GalleryAndDarkroomFlowCohesionContract.DARKROOM_INK_DOT_DIAMETER_DP,
    val dotColorArgb: Long = GalleryAndDarkroomFlowCohesionContract.DARKROOM_INK_DOT_WARM_IVORY_ARGB,
    val haloColorArgb: Long = GalleryAndDarkroomFlowCohesionContract.DARKROOM_INK_DOT_HALO_ARGB,
    val shadowColorArgb: Long = GalleryAndDarkroomFlowCohesionContract.DARKROOM_INK_DOT_SHADOW_ARGB,
    val cornerPaddingDp: Float = GalleryAndDarkroomFlowCohesionContract.DARKROOM_INK_DOT_CORNER_PADDING_DP,
)

/**
 * 第 87 轮 · 画廊×手账×暗房全链路物理连贯性纯 Kotlin 契约（零 Android 框架依赖，支持 JVM 单测）：
 * 1. [computeFrameInnerDepthParallax]：3D 画框内窗微景深视差（最大钳位 `±3.5dp`、`1.035×` 防露黑预放大、
 *    中心主卡/非显影/非 `THERMAL_GUARD` 严格门控与 `NaN`/`Infinity` 防御）；
 * 2. [computeDetailReturnDeckSync]：详情页翻页返回首页 3D 卡组精确索引对齐、越界安全钳位与归位微震触发判定；
 * 3. [computeDarkroomJournalInkDotSpec]：暗房底片库 `4.dp` 暖象牙手工墨点零 I/O 判定与多选态自动互斥避让。
 */
object GalleryAndDarkroomFlowCohesionContract {

    /** 3D 画框内窗微景深最大安全平移幅度（dp，双向对称钳位至 `[-3.5, +3.5]`）。 */
    const val MAX_INNER_PARALLAX_OFFSET_DP: Float = 3.5f

    /** 3D 画框内窗防露黑安全预放大比例（`1.035×`，确保平移 `±3.5dp` 后内窗四边绝不出现黑缝）。 */
    const val SAFE_INNER_OVERSCAN_SCALE: Float = 1.035f

    /** 静默恒等缩放比例。 */
    const val IDENTITY_OVERSCAN_SCALE: Float = 1.0f

    /** 左右拖拽 1 个槽位跨度时的水平反向景深位移权重（dp）。 */
    const val DECK_DRAG_PARALLAX_DP_PER_SLOT: Float = 3.2f

    /** 陀螺仪水平微倾内窗景深位移权重（dp）。 */
    const val GYRO_INNER_PARALLAX_DP_X: Float = 2.4f

    /** 陀螺仪垂直微倾内窗景深位移权重（dp）。 */
    const val GYRO_INNER_PARALLAX_DP_Y: Float = 2.4f

    /** `BALANCED` 节能档位下的微景深幅度温和衰减系数。 */
    const val BALANCED_TIER_PARALLAX_ATTENUATION: Float = 0.72f

    /** 暗房底片格右下角暖象牙手工墨点直径（dp）。 */
    const val DARKROOM_INK_DOT_DIAMETER_DP: Float = 4.0f

    /** 暗房手账墨点暖象牙色（与 iOS Paper 手账默认暖象牙墨水同源）。 */
    const val DARKROOM_INK_DOT_WARM_IVORY_ARGB: Long = 0xFFF5EFE4L

    /** 暗房手账墨点外围极克制暖象牙微光晕。 */
    const val DARKROOM_INK_DOT_HALO_ARGB: Long = 0x66FFF6E5L

    /** 暗房手账墨点底衬极轻暗影（保证亮色底片右下角同样清晰克制）。 */
    const val DARKROOM_INK_DOT_SHADOW_ARGB: Long = 0x80040508L

    /** 暗房手账墨点距离底片右下角内边距（dp）。 */
    const val DARKROOM_INK_DOT_CORNER_PADDING_DP: Float = 5.0f

    /**
     * 计算 3D 画框内窗（照片 + 手账叠层）的联动微景深视差与安全预放大比例：
     * - 仅在中心主卡（[isCenterSlot] == `true`）、非显影中（[isDeveloping] == `false`）且
     *   非 [CraftRenderTier.THERMAL_GUARD] 热降级态生效；否则严格返回 [FrameInnerDepthParallaxSpec.IDENTITY]；
     * - 全量防御 `NaN` / `Infinity` 异常输入（自动安全归零）；
     * - 生效时水平与垂直位移严格钳位至 `[-3.5dp, +3.5dp]`，预放大锁定为 `1.035×`。
     */
    fun computeFrameInnerDepthParallax(
        deckSlotOffset: Float,
        gyroTiltX: Float,
        gyroTiltY: Float,
        isCenterSlot: Boolean,
        isDeveloping: Boolean = false,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): FrameInnerDepthParallaxSpec {
        if (!isCenterSlot || isDeveloping || renderTier == CraftRenderTier.THERMAL_GUARD) {
            return FrameInnerDepthParallaxSpec.IDENTITY
        }
        val safeDeckOffset = sanitizeFinite(deckSlotOffset).coerceIn(-1.5f, 1.5f)
        val safeTiltX = sanitizeFinite(gyroTiltX).coerceIn(-1.5f, 1.5f)
        val safeTiltY = sanitizeFinite(gyroTiltY).coerceIn(-1.5f, 1.5f)
        val tierScale = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> BALANCED_TIER_PARALLAX_ATTENUATION
            CraftRenderTier.THERMAL_GUARD -> 0f
        }
        val rawOffsetX = (-safeDeckOffset * DECK_DRAG_PARALLAX_DP_PER_SLOT + safeTiltX * GYRO_INNER_PARALLAX_DP_X) * tierScale
        val rawOffsetY = (safeTiltY * GYRO_INNER_PARALLAX_DP_Y) * tierScale
        val clampedX = rawOffsetX.coerceIn(-MAX_INNER_PARALLAX_OFFSET_DP, MAX_INNER_PARALLAX_OFFSET_DP)
        val clampedY = rawOffsetY.coerceIn(-MAX_INNER_PARALLAX_OFFSET_DP, MAX_INNER_PARALLAX_OFFSET_DP)
        return FrameInnerDepthParallaxSpec(
            isActive = true,
            offsetXDp = clampedX,
            offsetYDp = clampedY,
            overscanScale = SAFE_INNER_OVERSCAN_SCALE,
        )
    }

    /**
     * 计算从全屏 iOS Paper 手账详情页返回首页 3D 画廊时的精确索引对齐与归位微震触发条件：
     * - 空图库（`totalCount <= 0`）时安全归零且不触发归位同步或微震；
     * - [entryIndex] 与 [currentDetailIndex] 越界时自动安全钳位至 `0..(totalCount - 1)`；
     * - 仅当用户在详情页翻页至不同于入口的展品（`clampedReturn != clampedEntry`）时，
     *   [DetailReturnDeckSyncSpec.shouldSyncDeckIndex] 为 `true`；
     * - 在上述前提下，且非 [CraftRenderTier.THERMAL_GUARD] 热降级态时，
     *   [DetailReturnDeckSyncSpec.shouldPlayReturnDetent] 为 `true`，播放轻柔回弹确认触觉。
     */
    fun computeDetailReturnDeckSync(
        entryIndex: Int,
        currentDetailIndex: Int,
        totalCount: Int,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): DetailReturnDeckSyncSpec {
        if (totalCount <= 0) {
            return DetailReturnDeckSyncSpec(
                entryIndex = 0,
                returnIndex = 0,
                shouldSyncDeckIndex = false,
                shouldPlayReturnDetent = false,
                indexDelta = 0,
            )
        }
        val lastIndex = totalCount - 1
        val clampedEntry = entryIndex.coerceIn(0, lastIndex)
        val clampedReturn = currentDetailIndex.coerceIn(0, lastIndex)
        val didPageInDetail = clampedReturn != clampedEntry
        return DetailReturnDeckSyncSpec(
            entryIndex = clampedEntry,
            returnIndex = clampedReturn,
            shouldSyncDeckIndex = didPageInDetail,
            shouldPlayReturnDetent = didPageInDetail && renderTier != CraftRenderTier.THERMAL_GUARD,
            indexDelta = clampedReturn - clampedEntry,
        )
    }

    /**
     * 计算暗房底片格右下角暖象牙手工墨点显示规格（纯内存快查结果，严格零 I/O）：
     * - 仅当 [cachedDocument] 非空且含有效手账创作（笔迹/贴纸/便签任一非空），
     *   且未处于多选态（`!isMultiSelectMode`）且未显示选中序号标（`selectionOrdinal == null`）时显现；
     * - 严格零文字、零容器边框，与多选序号标自动互斥避让。
     */
    fun computeDarkroomJournalInkDotSpec(
        cachedDocument: PaperJournalDocument?,
        isMultiSelectMode: Boolean,
        selectionOrdinal: Int?,
    ): DarkroomJournalInkDotSpec {
        val hasJournalContent = cachedDocument?.hasJournalContent == true
        val visible = hasJournalContent && !isMultiSelectMode && selectionOrdinal == null
        return DarkroomJournalInkDotSpec(visible = visible)
    }

    private fun sanitizeFinite(value: Float): Float = if (value.isFinite()) value else 0f
}

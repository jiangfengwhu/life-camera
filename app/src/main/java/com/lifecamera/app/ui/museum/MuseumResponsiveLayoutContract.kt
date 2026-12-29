package com.lifecamera.app.ui.museum

import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.data.PhotoRarity

/**
 * 屏幕比例自适应档位枚举：
 * - `COMPACT`：紧凑屏（如 `360×680dp` 或纵横比 `< 1.95`），优先收紧上下留白保护中央 3D 画框与铜牌零挤压；
 * - `STANDARD`：标准主流屏（如 `412×915dp`），均衡呈现星空顶、3D 扇形卡组与底部呼吸间距；
 * - `TALL`：超长屏（如 `412×980dp` 或 `20:9+` 纵横比 `>= 2.28`），适度舒展顶部星空与底部留白避免画面空洞。
 */
internal enum class ViewportSizeTier {
    COMPACT,
    STANDARD,
    TALL,
}

/**
 * 多屏幕比例与安全区自适应几何计算结果（单位均为 dp 或无量纲比例，纯数据不可变）。
 */
internal data class MuseumResponsiveLayoutMetrics(
    val sizeTier: ViewportSizeTier,
    val topStarlightBreathDp: Float,
    val headerVerticalPaddingDp: Float,
    val stageBottomLiftDp: Float,
    val frameWidthDp: Float,
    val frameHeightDp: Float,
    val frameWidthFraction: Float,
    val sidePeekOffsetRatio: Float,
    val plaqueGapDp: Float,
    val paginationToRailGapDp: Float,
    val picoHeightRatio: Float,
    val availableStageHeightDp: Float,
)

/**
 * 星空画廊多屏幕比例与安全区自适应布局契约（纯 Kotlin，支持 JVM 单元测试校验）：
 * - 统一协调紧凑屏（`360×680dp`）、标准屏（`412×915dp`）与超长屏（`412×980dp`）下：
 *   1. 顶部劳斯莱斯星空留白与标题呼吸区；
 *   2. 中央 3D 装裱画框在 `1:1`（方图）/ `3:4`（竖图）/ 横图下的最大安全尺寸，严格保证画框 + 稀有度微点 + 底部铜牌零裁切、零重叠；
 *   3. 左右窥视邻卡偏移比例；
 *   4. 底部页码胶囊与暗房光轨把手呼吸间距，以及半屏 Pico 1:1 机身高度占比（严格落于 `0.39..0.42` 区间）。
 */
internal object MuseumResponsiveLayoutContract {
    private const val MIN_VIEWPORT_WIDTH_DP = 280f
    private const val MIN_VIEWPORT_HEIGHT_DP = 480f
    private const val MIN_FRAME_WIDTH_DP = 156f
    private const val MIN_FRAME_HEIGHT_DP = 132f

    // 固定辅助区参考高度（顶部下拉拉手、标题栏、底部页码胶囊与暗房光轨、画框下方铜牌区）
    private const val TOP_HANDLE_HEIGHT_DP = 28f
    private const val HEADER_CONTENT_HEIGHT_DP = 44f
    private const val BOTTOM_PAGINATION_HEIGHT_DP = 26f
    private const val BOTTOM_RAIL_HANDLE_HEIGHT_DP = 28f
    private const val PLAQUE_BLOCK_HEIGHT_DP = 54f

    fun classifyViewport(viewportWidthDp: Float, viewportHeightDp: Float): ViewportSizeTier {
        val w = sanitizeDimension(viewportWidthDp, MIN_VIEWPORT_WIDTH_DP)
        val h = sanitizeDimension(viewportHeightDp, MIN_VIEWPORT_HEIGHT_DP)
        val aspect = h / w
        return when {
            h <= 740f || aspect < 1.95f -> ViewportSizeTier.COMPACT
            h >= 940f || aspect >= 2.28f -> ViewportSizeTier.TALL
            else -> ViewportSizeTier.STANDARD
        }
    }

    /**
     * 计算不同屏幕比例下对应的半屏朱红 Pico Cam 机身高度占比（严格保持在 `0.39f..0.42f` 安全区间）：
     * - 紧凑屏给足 `0.42f` 保证 1:1 取景窗与三联按键宽裕；
     * - 标准屏采用 `0.415f`；
     * - 超长屏收敛至 `0.405f` 保持精巧卡片机比例。
     */
    fun computePicoHeightRatio(viewportWidthDp: Float, viewportHeightDp: Float): Float =
        when (classifyViewport(viewportWidthDp, viewportHeightDp)) {
            ViewportSizeTier.COMPACT -> 0.42f
            ViewportSizeTier.STANDARD -> 0.415f
            ViewportSizeTier.TALL -> 0.405f
        }

    /**
     * 根据视口尺寸、顶部/底部系统安全区及当前照片纵横比计算完整画廊自适应几何参数。
     */
    fun computeLayoutMetrics(
        viewportWidthDp: Float,
        viewportHeightDp: Float,
        topSafeInsetDp: Float,
        bottomSafeInsetDp: Float,
        photoAspectRatio: Float = ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO,
    ): MuseumResponsiveLayoutMetrics {
        val safeW = sanitizeDimension(viewportWidthDp, MIN_VIEWPORT_WIDTH_DP)
        val safeH = sanitizeDimension(viewportHeightDp, MIN_VIEWPORT_HEIGHT_DP)
        val safeTop = if (topSafeInsetDp.isFinite()) topSafeInsetDp.coerceIn(0f, safeH * 0.20f) else 0f
        val safeBottom = if (bottomSafeInsetDp.isFinite()) bottomSafeInsetDp.coerceIn(0f, safeH * 0.20f) else 0f
        val clampedAspect = if (photoAspectRatio.isFinite() && photoAspectRatio > 0f) {
            photoAspectRatio.coerceIn(
                ViewfinderAspectContract.MIN_FRAME_ASPECT_RATIO,
                ViewfinderAspectContract.MAX_FRAME_ASPECT_RATIO,
            )
        } else {
            ViewfinderAspectContract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO
        }

        val tier = classifyViewport(safeW, safeH)
        val topStarlightBreathDp = when (tier) {
            ViewportSizeTier.COMPACT -> 4f
            ViewportSizeTier.STANDARD -> 10f
            ViewportSizeTier.TALL -> 18f
        }
        val headerVerticalPaddingDp = when (tier) {
            ViewportSizeTier.COMPACT -> 2f
            ViewportSizeTier.STANDARD -> 4f
            ViewportSizeTier.TALL -> 6f
        }
        val stageBottomLiftDp = when (tier) {
            ViewportSizeTier.COMPACT -> 12f
            ViewportSizeTier.STANDARD -> GalleryHeaderContract.STAGE_BOTTOM_LIFT_DP
            ViewportSizeTier.TALL -> 26f
        }
        val plaqueGapDp = when (tier) {
            ViewportSizeTier.COMPACT -> 6f
            ViewportSizeTier.STANDARD -> 8f
            ViewportSizeTier.TALL -> 11f
        }
        val paginationToRailGapDp = when (tier) {
            ViewportSizeTier.COMPACT -> 14f
            ViewportSizeTier.STANDARD -> GalleryHeaderContract.PAGINATION_TO_RAIL_GAP_DP
            ViewportSizeTier.TALL -> 26f
        }
        val sidePeekOffsetRatio = when (tier) {
            ViewportSizeTier.COMPACT -> 0.215f
            ViewportSizeTier.STANDARD -> PhotoDeckPhysics.SIDE_PEEK_OFFSET_RATIO
            ViewportSizeTier.TALL -> 0.245f
        }
        val picoHeightRatio = computePicoHeightRatio(safeW, safeH)

        // 精确扣除顶/底安全区与顶栏/底栏高度，得到中央 3D 舞台真实可用垂直高度
        val topReservedDp = safeTop + 4f + TOP_HANDLE_HEIGHT_DP + topStarlightBreathDp +
            HEADER_CONTENT_HEIGHT_DP + headerVerticalPaddingDp * 2f
        val bottomReservedDp = safeBottom + BOTTOM_PAGINATION_HEIGHT_DP + paginationToRailGapDp +
            BOTTOM_RAIL_HANDLE_HEIGHT_DP + stageBottomLiftDp
        val availableStageHeightDp = (safeH - topReservedDp - bottomReservedDp).coerceAtLeast(210f)

        // 画框下方保留稀有度微点 + 呼吸间距 + 铜牌 + 上下安全余量，确保零裁切与零重叠
        val belowFrameReserveDp = PhotoRarity.FRAME_BOTTOM_DOT_OFFSET_DP + 4f + plaqueGapDp + PLAQUE_BLOCK_HEIGHT_DP + 10f
        val maxFrameHeightDp = (availableStageHeightDp - belowFrameReserveDp).coerceAtLeast(MIN_FRAME_HEIGHT_DP)

        // 根据照片方向微调宽度上限：横图可适度更舒展，竖图保持典雅留白与邻卡窥视空间
        val targetWidthFraction = when {
            clampedAspect >= 1.12f -> when (tier) {
                ViewportSizeTier.COMPACT -> 0.80f
                ViewportSizeTier.STANDARD -> 0.82f
                ViewportSizeTier.TALL -> 0.83f
            }
            clampedAspect >= 0.92f -> when (tier) {
                ViewportSizeTier.COMPACT -> 0.76f
                ViewportSizeTier.STANDARD -> 0.78f
                ViewportSizeTier.TALL -> 0.79f
            }
            else -> when (tier) {
                ViewportSizeTier.COMPACT -> 0.73f
                ViewportSizeTier.STANDARD -> PhotoDeckPhysics.FRAME_WIDTH_FRACTION
                ViewportSizeTier.TALL -> 0.79f
            }
        }
        val maxFrameWidthDp = (safeW * targetWidthFraction).coerceAtLeast(MIN_FRAME_WIDTH_DP)

        // 严格按 clampedAspect 双向约束画框宽高，既不越宽也不越高，彻底消除畸变与裁切
        val heightConstrainedWidthDp = maxFrameHeightDp * clampedAspect
        val resolvedWidthDp = minOf(maxFrameWidthDp, heightConstrainedWidthDp)
            .coerceIn(MIN_FRAME_WIDTH_DP.coerceAtMost(maxFrameWidthDp), maxFrameWidthDp)
        val resolvedHeightDp = (resolvedWidthDp / clampedAspect).coerceAtLeast(1f)
        val resolvedFraction = (resolvedWidthDp / safeW).coerceIn(0.42f, 0.86f)

        return MuseumResponsiveLayoutMetrics(
            sizeTier = tier,
            topStarlightBreathDp = topStarlightBreathDp,
            headerVerticalPaddingDp = headerVerticalPaddingDp,
            stageBottomLiftDp = stageBottomLiftDp,
            frameWidthDp = resolvedWidthDp,
            frameHeightDp = resolvedHeightDp,
            frameWidthFraction = resolvedFraction,
            sidePeekOffsetRatio = sidePeekOffsetRatio,
            plaqueGapDp = plaqueGapDp,
            paginationToRailGapDp = paginationToRailGapDp,
            picoHeightRatio = picoHeightRatio,
            availableStageHeightDp = availableStageHeightDp,
        )
    }

    private fun sanitizeDimension(value: Float, minValue: Float): Float =
        if (value.isFinite() && value > 0f) value.coerceAtLeast(minValue) else minValue
}

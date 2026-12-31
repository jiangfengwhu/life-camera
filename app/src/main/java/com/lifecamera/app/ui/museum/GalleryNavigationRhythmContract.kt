package com.lifecamera.app.ui.museum

import kotlin.math.abs

/**
 * 底部动态滑动窗指示点单颗几何与透明度规格（供 Compose Canvas 零分配绘制）：
 * - 活跃展品渲染为极克制暖象牙细胶囊（`14dp × 3dp`）；
 * - 相邻点渲染为 `3.5dp` 微圆点，随距活跃点的索引距离单调柔和微降；
 * - 窗口两端的哨兵边缘点随剩余未展示数量平滑缩小至 `2.2dp` 并柔和降透至 `alpha 0.28f`。
 */
data class DeckIndicatorDotSpec(
    val itemIndex: Int,
    val isActive: Boolean,
    val widthDp: Float,
    val heightDp: Float,
    val alpha: Float,
    val isSentinelEdge: Boolean,
)

/**
 * 3D 扑克卡组景深与暗角衰减规格（供 `graphicsLayer` 与 `drawWithContent` 直接驱动，严禁 `fadeIn`/`fadeOut`/`Crossfade`）：
 * - [scale]：主展品 `1.0f`，`±1` 侧卡 `0.885f`，`±2` 远侧卡 `0.80f`；
 * - [dimAlpha]：曜石黑展厅景深压暗透明度（主展品 `0f`，`±1` 侧卡 `0.42f`，`±2` 远侧卡 `0.56f`）；
 * - [tiltWeight]：无符号 3D 倾角权重 `[0f, 1f]`（严格偶对称）；
 * - [signedTiltWeight]：有符号 3D 倾角权重 `[-1f, 1f]`（严格奇对称）；
 * - [edgeAlpha]：远端侧卡边缘透明度 `[0f, 1f]`（主展品与 `±1` 恒为 `1f`，超出 `1.25` 柔和淡出）。
 */
data class DeckCardDepthSpec(
    val scale: Float,
    val dimAlpha: Float,
    val tiltWeight: Float,
    val signedTiltWeight: Float,
    val edgeAlpha: Float,
)

/**
 * 第 64 轮极简博物馆画廊浏览节律纯 Kotlin 契约（零 Android / Compose 依赖，支持 JVM 独立单元测试）：
 * 对标 Apple Photos / Leica FOTOS / Cosmos / MUBI 展厅级浏览克制美学：
 * 1. **动态滑动窗指示点微节奏**（[computeDeckIndicatorWindow]）：
 *    - `totalCount <= 1` 返回空列表保持画廊极致留白；
 *    - 最多展示 `7` 颗呼吸微点，杜绝 20–500 张藏品时底部指示点拥挤溢出；
 *    - 活跃展品呈暖象牙细胶囊（`14dp × 3dp`），相邻点 `3.5dp`，窗口两端存在隐藏展品时哨兵边缘点平滑缩小至 `2.2dp` 并柔和降透至 `alpha 0.28f`。
 * 2. **无额外按钮的一键回溯最新展品**（[canQuickReturnToLatest]、[formatReturnToLatestAnnouncement]）：
 *    - 浏览历史展品达到 `currentIndex >= 2` 且未处于显影、暗房抽屉或相机展开态时，允许轻点左上角画廊眉标平滑回溯至 `NO. 01` 最新展品，
 *      并提供中文 TalkBack 播报文案。
 * 3. **3D 扑克卡组景深与暗角衰减模型**（[computeDeckCardDepthSpec]）：
 *    - 依据卡组相对位移 `offsetFromCenter`（严格防御 `NaN` / `Infinity`）连续单调地计算缩放、曜石黑景深压暗遮罩与 3D 倾角权重。
 */
object GalleryNavigationRhythmContract {

    /** 底部动态滑动窗最多同时展示的微点数量。 */
    const val MAX_VISIBLE_DOTS: Int = 7

    /** 活跃展品暖象牙细胶囊宽度（dp）。 */
    const val ACTIVE_PILL_WIDTH_DP: Float = 14f

    /** 活跃展品暖象牙细胶囊高度（dp）。 */
    const val ACTIVE_PILL_HEIGHT_DP: Float = 3f

    /** 紧邻活跃展品的微圆点直径（dp）。 */
    const val NEIGHBOR_DOT_SIZE_DP: Float = 3.5f

    /** 窗口两端哨兵边缘点收敛直径（dp）。 */
    const val SENTINEL_EDGE_DOT_SIZE_DP: Float = 2.2f

    /** 活跃暖象牙细胶囊不透明度。 */
    const val ACTIVE_DOT_ALPHA: Float = 0.94f

    /** 紧邻活跃展品微圆点不透明度。 */
    const val NEIGHBOR_DOT_ALPHA: Float = 0.48f

    /** 窗口两端哨兵边缘点收敛不透明度。 */
    const val SENTINEL_EDGE_DOT_ALPHA: Float = 0.28f

    /** 活跃展品暖石墨细胶囊色（`#2B2825`，在暖奶油展墙上高对比度且极克制）。 */
    const val WARM_IVORY_PILL_ARGB: Int = 0xFF2B2825.toInt()

    /** 非活跃微圆点柔暖砂灰（`#C8BFB2`）。 */
    const val INACTIVE_DOT_ARGB: Int = 0xFFC8BFB2.toInt()

    /** 触发一键回溯最新展品的最小浏览索引（`>= 2`，即第 3 张及以后）。 */
    const val QUICK_RETURN_MIN_INDEX: Int = 2

    /** 暗房抽屉或相机展开进度超过此阈值时拦截一键回溯，避免浮层误触。 */
    const val QUICK_RETURN_BLOCKING_OVERLAY_THRESHOLD: Float = 0.05f

    /** 左上角画廊眉标可一键回溯时的无障碍操作标签。 */
    const val QUICK_RETURN_ACTION_LABEL: String = "回到最新展品"

    /** 主展品中心缩放系数。 */
    const val CENTER_CARD_SCALE: Float = 1.0f

    /** 左右邻卡（`±1`）缩放系数（与 `PhotoDeckPhysics.SIDE_SCALE` 精确对齐）。 */
    const val SIDE_CARD_SCALE: Float = 0.885f

    /** 远侧陪衬卡（`±2`）缩放系数下界。 */
    const val FAR_SIDE_CARD_SCALE: Float = 0.80f

    /** 左右邻卡（`±1`）曜石黑景深压暗遮罩透明度。 */
    const val SIDE_CARD_DIM_ALPHA: Float = 0.42f

    /** 远侧陪衬卡（`±2`）曜石黑景深压暗遮罩透明度上限。 */
    const val FAR_SIDE_CARD_DIM_ALPHA: Float = 0.56f

    /** 3D 倾角权重达到饱和的相对位移阈值。 */
    const val TILT_SATURATION_OFFSET: Float = 1.2f

    private const val SENTINEL_FULL_PRESSURE_HIDDEN_COUNT: Float = 3f
    private const val SENTINEL_MIN_PRESSURE: Float = 0.65f
    private const val DISTANCE_SIZE_STEP_DP: Float = 0.12f
    private const val DISTANCE_ALPHA_STEP: Float = 0.025f

    /**
     * 计算底部动态滑动窗指示点微节奏规格列表：
     * - `totalCount <= 1` 或 `maxVisibleDots <= 0` 返回空列表；
     * - 最多返回 `min(totalCount, maxVisibleDots.coerceIn(1, MAX_VISIBLE_DOTS))` 颗微点；
     * - 窗口外侧仍有未展示照片时，该侧边缘点标记为 `isSentinelEdge = true`，并随隐藏数量平滑缩小至 `2.2dp` 与 `alpha 0.28f`。
     */
    fun computeDeckIndicatorWindow(
        totalCount: Int,
        currentIndex: Int,
        maxVisibleDots: Int = MAX_VISIBLE_DOTS,
    ): List<DeckIndicatorDotSpec> {
        if (totalCount <= 1 || maxVisibleDots <= 0) return emptyList()

        val windowCap = maxVisibleDots.coerceIn(1, MAX_VISIBLE_DOTS)
        val safeIndex = currentIndex.coerceIn(0, totalCount - 1)
        val windowSize = minOf(totalCount, windowCap)

        val windowStart = if (totalCount <= windowSize) {
            0
        } else {
            val half = windowSize / 2
            (safeIndex - half).coerceIn(0, totalCount - windowSize)
        }
        val windowEnd = windowStart + windowSize - 1
        val hiddenLeft = windowStart
        val hiddenRight = (totalCount - 1) - windowEnd

        return List(windowSize) { offset ->
            val itemIndex = windowStart + offset
            val isActive = itemIndex == safeIndex
            if (isActive) {
                DeckIndicatorDotSpec(
                    itemIndex = itemIndex,
                    isActive = true,
                    widthDp = ACTIVE_PILL_WIDTH_DP,
                    heightDp = ACTIVE_PILL_HEIGHT_DP,
                    alpha = ACTIVE_DOT_ALPHA,
                    isSentinelEdge = false,
                )
            } else {
                val isLeftSentinel = itemIndex == windowStart && hiddenLeft > 0
                val isRightSentinel = itemIndex == windowEnd && hiddenRight > 0
                if (isLeftSentinel || isRightSentinel) {
                    val hiddenCount = if (isLeftSentinel) hiddenLeft else hiddenRight
                    val pressure = (hiddenCount.toFloat() / SENTINEL_FULL_PRESSURE_HIDDEN_COUNT)
                        .coerceIn(SENTINEL_MIN_PRESSURE, 1f)
                    val sizeDp = (
                        NEIGHBOR_DOT_SIZE_DP - (NEIGHBOR_DOT_SIZE_DP - SENTINEL_EDGE_DOT_SIZE_DP) * pressure
                        ).coerceIn(SENTINEL_EDGE_DOT_SIZE_DP, NEIGHBOR_DOT_SIZE_DP)
                    val alpha = (
                        NEIGHBOR_DOT_ALPHA - (NEIGHBOR_DOT_ALPHA - SENTINEL_EDGE_DOT_ALPHA) * pressure
                        ).coerceIn(SENTINEL_EDGE_DOT_ALPHA, NEIGHBOR_DOT_ALPHA)
                    DeckIndicatorDotSpec(
                        itemIndex = itemIndex,
                        isActive = false,
                        widthDp = sizeDp,
                        heightDp = sizeDp,
                        alpha = alpha,
                        isSentinelEdge = true,
                    )
                } else {
                    val distance = abs(itemIndex - safeIndex)
                    val extraSteps = (distance - 1).coerceAtLeast(0)
                    val sizeDp = (NEIGHBOR_DOT_SIZE_DP - extraSteps * DISTANCE_SIZE_STEP_DP)
                        .coerceIn(SENTINEL_EDGE_DOT_SIZE_DP + 0.65f, NEIGHBOR_DOT_SIZE_DP)
                    val alpha = (NEIGHBOR_DOT_ALPHA - extraSteps * DISTANCE_ALPHA_STEP)
                        .coerceIn(SENTINEL_EDGE_DOT_ALPHA + 0.075f, NEIGHBOR_DOT_ALPHA)
                    DeckIndicatorDotSpec(
                        itemIndex = itemIndex,
                        isActive = false,
                        widthDp = sizeDp,
                        heightDp = sizeDp,
                        alpha = alpha,
                        isSentinelEdge = false,
                    )
                }
            }
        }
    }

    /**
     * 判定当前画廊状态是否允许通过轻点左上角画廊眉标一键回溯至 `NO. 01` 最新展品：
     * - 必须至少有 3 张展品且当前浏览至 `currentIndex >= 2`；
     * - 不得处于显影动画中、暗房抽屉展开态或相机上滑展开态；
     * - 非有限浮层进度一律防御性拒绝，避免异常状态误触发。
     */
    fun canQuickReturnToLatest(
        currentIndex: Int,
        totalCount: Int,
        isDeveloping: Boolean = false,
        albumDrawerFraction: Float = 0f,
        cameraRevealProgress: Float = 0f,
    ): Boolean {
        if (totalCount <= QUICK_RETURN_MIN_INDEX) return false
        if (currentIndex < QUICK_RETURN_MIN_INDEX || currentIndex >= totalCount) return false
        if (isDeveloping) return false
        if (!albumDrawerFraction.isFinite() || albumDrawerFraction > QUICK_RETURN_BLOCKING_OVERLAY_THRESHOLD) {
            return false
        }
        if (!cameraRevealProgress.isFinite() || cameraRevealProgress > QUICK_RETURN_BLOCKING_OVERLAY_THRESHOLD) {
            return false
        }
        return true
    }

    /**
     * 格式化一键回溯最新展品的中文 TalkBack 播报文案（严守全仓零禁用词红线）。
     */
    fun formatReturnToLatestAnnouncement(totalCount: Int = 1): String {
        val safeTotal = totalCount.coerceAtLeast(1)
        return if (safeTotal >= 1) {
            "已回到最新展品，第 1 张"
        } else {
            "已回到最新展品，第 1 张"
        }
    }

    /**
     * 计算 3D 扑克卡组相对位移 [offsetFromCenter] 对应的景深与暗角衰减规格：
     * - 精确防御 `NaN` / `±Infinity`（安全回退至中央主展品静息态）；
     * - `offsetFromCenter == 0`：满尺寸 `1.0f`、零压暗 `0f`、零倾角权重 `0f`、完全清晰 `edgeAlpha = 1f`；
     * - `|offsetFromCenter| == 1`：缩放 `0.885f`、曜石黑景深压暗 `0.42f`；
     * - `|offsetFromCenter| == 2`：缩放 `0.80f`、曜石黑景深压暗 `0.56f`，自然退入展厅深处。
     */
    fun computeDeckCardDepthSpec(offsetFromCenter: Float): DeckCardDepthSpec {
        if (!offsetFromCenter.isFinite()) {
            return DeckCardDepthSpec(
                scale = CENTER_CARD_SCALE,
                dimAlpha = 0f,
                tiltWeight = 0f,
                signedTiltWeight = 0f,
                edgeAlpha = 1f,
            )
        }

        val absD = abs(offsetFromCenter).coerceIn(0f, 2f)
        val scale = if (absD <= 1f) {
            CENTER_CARD_SCALE - (CENTER_CARD_SCALE - SIDE_CARD_SCALE) * absD
        } else {
            SIDE_CARD_SCALE - (SIDE_CARD_SCALE - FAR_SIDE_CARD_SCALE) * (absD - 1f)
        }.coerceIn(FAR_SIDE_CARD_SCALE, CENTER_CARD_SCALE)

        val dimAlpha = if (absD <= 1f) {
            absD * absD * SIDE_CARD_DIM_ALPHA
        } else {
            SIDE_CARD_DIM_ALPHA + (FAR_SIDE_CARD_DIM_ALPHA - SIDE_CARD_DIM_ALPHA) * (absD - 1f)
        }.coerceIn(0f, FAR_SIDE_CARD_DIM_ALPHA)

        val tiltWeight = (absD / TILT_SATURATION_OFFSET).coerceIn(0f, 1f)
        val signedTiltWeight = when {
            absD < 1e-6f -> 0f
            offsetFromCenter > 0f -> tiltWeight
            else -> -tiltWeight
        }
        val edgeAlpha = (1f - ((absD - 1.25f) / 0.75f).coerceIn(0f, 1f)).coerceIn(0f, 1f)

        return DeckCardDepthSpec(
            scale = scale,
            dimAlpha = dimAlpha,
            tiltWeight = tiltWeight,
            signedTiltWeight = signedTiltWeight,
            edgeAlpha = edgeAlpha,
        )
    }
}

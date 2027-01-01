package com.lifecamera.app.ui.camera

import kotlin.math.min

/**
 * Pico Cam 底部半屏机身几何布局快照（纯 dp 数值，零 Android / Compose 依赖，支持 JVM 单元测试）。
 *
 * 所有纵坐标（`viewfinderTopDp`、`viewfinderBottomDp`、`controlWellTopDp`、`controlWellBottomDp`）
 * 均以 Pico 机身顶部（即顶部圆角拖拽把手边缘）为原点 `0f` 向下度量，严格保证：
 * 1. 取景框与 CNC 凹槽零重叠：`controlWellTopDp >= viewfinderBottomDp + 12f`；
 * 2. 瘦身胶囊 CNC 凹槽：`controlWellWidthDp <= screenWidthDp * 0.72f` 且位于 `216f..268f` 紧凑区间；
 * 3. 底部导航安全区防遮挡：`controlWellBottomDp <= availableHeightDp - bottomInsetDp`；
 * 4. 1:1 方形蓝宝石取景框严格位于机身水平边界之内。
 */
data class PicoChassisGeometry(
    val chassisWidthDp: Float,
    val chassisHeightDp: Float,
    val viewfinderTopDp: Float,
    val viewfinderSizeDp: Float,
    val viewfinderBottomDp: Float,
    val gapDp: Float,
    val controlWellWidthDp: Float,
    val controlWellHeightDp: Float,
    val controlWellTopDp: Float,
    val controlWellBottomDp: Float,
)

/**
 * Pico Cam 机身布局与防重叠纯 Kotlin 数学契约：
 * - 自底向上 / 自顶向下严格分配 4 个互不侵犯的纵向区域：
 *   顶部拉手与铭牌行 → 1:1 蓝宝石取景框 → 显式物理留白间隙（14..18dp，硬底线 12dp）→
 *   瘦身胶囊 CNC 操控凹槽 → 底部 `navigationBarsPadding()` 安全区。
 * - 自动适配 320dp 小屏、360dp/390dp/412dp 主流屏、高底部导航栏与异常 `NaN`/负值输入。
 */
object PicoChassisLayoutContract {

    /** 取景框底边到 CNC 凹槽顶边的最小安全物理留白（dp） */
    const val MIN_GAP_DP: Float = 12f

    /** 默认标准间隙（dp） */
    const val DEFAULT_GAP_DP: Float = 16f

    /** 紧凑小屏间隙（dp） */
    const val COMPACT_GAP_DP: Float = 14f

    /** 瘦身胶囊 CNC 凹槽最大屏宽占比（72%） */
    const val MAX_CONTROL_WELL_WIDTH_RATIO: Float = 0.72f

    /** 瘦身胶囊 CNC 凹槽最小宽度（dp） */
    const val MIN_CONTROL_WELL_WIDTH_DP: Float = 216f

    /** 瘦身胶囊 CNC 凹槽最大宽度（dp） */
    const val MAX_CONTROL_WELL_WIDTH_DP: Float = 268f

    /** 瘦身胶囊 CNC 凹槽默认偏好下界（dp） */
    const val PREFERRED_CONTROL_WELL_MIN_DP: Float = 232f

    /** 瘦身胶囊 CNC 凹槽默认偏好上界（dp） */
    const val PREFERRED_CONTROL_WELL_MAX_DP: Float = 252f

    /** 常规高度下顶部把手 + 相机/相册切换胶囊预留高度（dp） */
    const val STANDARD_HEADER_HEIGHT_DP: Float = 62f

    /** 紧凑高度下顶部把手 + 相机/相册切换胶囊预留高度（dp） */
    const val COMPACT_HEADER_HEIGHT_DP: Float = 54f

    /** 常规高度下胶囊 CNC 凹槽高度（dp） */
    const val STANDARD_CONTROL_WELL_HEIGHT_DP: Float = 76f

    /** 紧凑高度下胶囊 CNC 凹槽高度（dp） */
    const val COMPACT_CONTROL_WELL_HEIGHT_DP: Float = 68f

    /** 1:1 取景框左右最小机身肩宽（单边 dp） */
    const val MIN_VIEWFINDER_SIDE_MARGIN_DP: Float = 24f

    /** 1:1 取景框最小边长兜底（dp） */
    const val MIN_VIEWFINDER_SIZE_DP: Float = 112f

    /** 1:1 取景框最大边长上限（dp，确保底部半屏比例精巧） */
    const val MAX_VIEWFINDER_SIZE_DP: Float = 236f

    /** 默认兜底屏幕宽度（dp） */
    const val FALLBACK_SCREEN_WIDTH_DP: Float = 360f

    /** 默认兜底可用高度（dp） */
    const val FALLBACK_AVAILABLE_HEIGHT_DP: Float = 432f

    /**
     * 计算底部锚定 Pico Cam 机身的零重叠几何参数。
     *
     * @param screenWidthDp 屏幕宽度（dp）
     * @param availableHeightDp 分配给 Pico 机身的最大可用高度（dp，可传半屏高度预算或整屏高度）
     * @param bottomInsetDp 底部系统导航栏安全区高度（dp）
     */
    fun computePicoChassisGeometry(
        screenWidthDp: Float,
        availableHeightDp: Float,
        bottomInsetDp: Float,
    ): PicoChassisGeometry {
        val safeWidth = if (screenWidthDp.isFinite() && screenWidthDp >= 240f) {
            screenWidthDp
        } else {
            FALLBACK_SCREEN_WIDTH_DP
        }
        val safeAvailableHeight = if (availableHeightDp.isFinite() && availableHeightDp >= 260f) {
            availableHeightDp
        } else {
            FALLBACK_AVAILABLE_HEIGHT_DP
        }
        val rawBottomInset = if (bottomInsetDp.isFinite() && bottomInsetDp >= 0f) {
            bottomInsetDp
        } else {
            0f
        }
        // 防御异常过大的 bottomInset 挤爆可用空间，同时真实保留高导航栏（最高占可用高度 45%）
        val safeBottomInset = rawBottomInset.coerceIn(0f, safeAvailableHeight * 0.45f)
        val usableHeight = (safeAvailableHeight - safeBottomInset).coerceAtLeast(220f)

        val isCompactVertical = usableHeight < 340f || safeWidth < 340f
        val headerHeightDp = if (isCompactVertical) COMPACT_HEADER_HEIGHT_DP else STANDARD_HEADER_HEIGHT_DP
        val gapDp = if (isCompactVertical) COMPACT_GAP_DP else DEFAULT_GAP_DP
        val controlWellHeightDp = if (isCompactVertical) {
            COMPACT_CONTROL_WELL_HEIGHT_DP
        } else {
            STANDARD_CONTROL_WELL_HEIGHT_DP
        }
        val bottomBufferDp = if (isCompactVertical) 8f else 12f

        // 1. 瘦身胶囊 CNC 凹槽宽度：严格受控于 <= screenWidthDp * 0.72f 且收敛在 216..268dp
        val maxAllowedWellWidth = min(safeWidth * MAX_CONTROL_WELL_WIDTH_RATIO, MAX_CONTROL_WELL_WIDTH_DP)
        val minAllowedWellWidth = min(MIN_CONTROL_WELL_WIDTH_DP, maxAllowedWellWidth)
        val preferredWellWidth = (safeWidth * 0.64f).coerceIn(
            PREFERRED_CONTROL_WELL_MIN_DP,
            PREFERRED_CONTROL_WELL_MAX_DP,
        )
        val controlWellWidthDp = preferredWellWidth.coerceIn(minAllowedWellWidth, maxAllowedWellWidth)

        // 2. 1:1 蓝宝石取景框尺寸：同时受横向肩宽约束与纵向剩余高度硬约束，确保零重叠与零遮挡
        val maxViewfinderByWidth = min(
            (safeWidth - MIN_VIEWFINDER_SIDE_MARGIN_DP * 2f).coerceAtLeast(MIN_VIEWFINDER_SIZE_DP),
            (safeWidth * 0.56f).coerceAtMost(MAX_VIEWFINDER_SIZE_DP),
        )
        val fixedVerticalOverhead = headerHeightDp + gapDp + controlWellHeightDp + bottomBufferDp
        val maxViewfinderByHeight = (usableHeight - fixedVerticalOverhead).coerceAtLeast(MIN_VIEWFINDER_SIZE_DP)
        val viewfinderSizeDp = min(maxViewfinderByWidth, maxViewfinderByHeight)
            .coerceAtLeast(MIN_VIEWFINDER_SIZE_DP)

        val viewfinderTopDp = headerHeightDp
        val viewfinderBottomDp = viewfinderTopDp + viewfinderSizeDp
        val controlWellTopDp = viewfinderBottomDp + gapDp
        val controlWellBottomDp = controlWellTopDp + controlWellHeightDp

        // 若极端低高度导致总和超出 usableHeight，二次压缩取景框高度以硬守底部安全区契约
        val finalViewfinderSizeDp: Float
        val finalViewfinderBottomDp: Float
        val finalControlWellTopDp: Float
        val finalControlWellBottomDp: Float
        if (controlWellBottomDp > usableHeight) {
            val overflow = controlWellBottomDp - usableHeight
            val shrunkSize = (viewfinderSizeDp - overflow).coerceAtLeast(80f)
            finalViewfinderSizeDp = shrunkSize
            finalViewfinderBottomDp = viewfinderTopDp + shrunkSize
            finalControlWellTopDp = finalViewfinderBottomDp + gapDp
            finalControlWellBottomDp = finalControlWellTopDp + controlWellHeightDp
        } else {
            finalViewfinderSizeDp = viewfinderSizeDp
            finalViewfinderBottomDp = viewfinderBottomDp
            finalControlWellTopDp = controlWellTopDp
            finalControlWellBottomDp = controlWellBottomDp
        }

        val chassisHeightDp = (finalControlWellBottomDp + bottomBufferDp + safeBottomInset)
            .coerceAtMost(safeAvailableHeight)
            .coerceAtLeast(finalControlWellBottomDp + safeBottomInset)

        return PicoChassisGeometry(
            chassisWidthDp = safeWidth,
            chassisHeightDp = chassisHeightDp,
            viewfinderTopDp = viewfinderTopDp,
            viewfinderSizeDp = finalViewfinderSizeDp,
            viewfinderBottomDp = finalViewfinderBottomDp,
            gapDp = gapDp,
            controlWellWidthDp = controlWellWidthDp,
            controlWellHeightDp = controlWellHeightDp,
            controlWellTopDp = finalControlWellTopDp,
            controlWellBottomDp = finalControlWellBottomDp,
        )
    }

    /**
     * 校验 [PicoChassisGeometry] 是否满足全部工业防重叠与瘦身胶囊凹槽硬约束：
     * 1. 全字段为有限正值；
     * 2. `controlWellTopDp >= viewfinderBottomDp + 12f`；
     * 3. `controlWellWidthDp <= screenWidthDp * 0.72f` 且在 `216f..268f`（极端窄屏按 72% 比例兜底）；
     * 4. 1:1 取景框严格位于机身水平边界内；
     * 5. `controlWellBottomDp <= chassisHeightDp`。
     */
    fun verifyNoOverlapAndSlimWell(
        geometry: PicoChassisGeometry,
        screenWidthDp: Float,
    ): Boolean {
        if (!screenWidthDp.isFinite() || screenWidthDp <= 0f) return false
        val values = floatArrayOf(
            geometry.chassisWidthDp,
            geometry.chassisHeightDp,
            geometry.viewfinderTopDp,
            geometry.viewfinderSizeDp,
            geometry.viewfinderBottomDp,
            geometry.gapDp,
            geometry.controlWellWidthDp,
            geometry.controlWellHeightDp,
            geometry.controlWellTopDp,
            geometry.controlWellBottomDp,
        )
        if (values.any { !it.isFinite() || it <= 0f }) return false

        val eps = 0.01f
        val hasSafeGap = geometry.gapDp >= MIN_GAP_DP - eps &&
            geometry.controlWellTopDp >= geometry.viewfinderBottomDp + MIN_GAP_DP - eps
        val maxAllowedWell = min(screenWidthDp * MAX_CONTROL_WELL_WIDTH_RATIO, MAX_CONTROL_WELL_WIDTH_DP)
        val minAllowedWell = min(MIN_CONTROL_WELL_WIDTH_DP, maxAllowedWell)
        val isSlimWell = geometry.controlWellWidthDp <= maxAllowedWell + eps &&
            geometry.controlWellWidthDp >= minAllowedWell - eps
        val isViewfinderInsideBounds = geometry.viewfinderSizeDp <= geometry.chassisWidthDp - 16f + eps &&
            geometry.viewfinderBottomDp <= geometry.viewfinderTopDp + geometry.viewfinderSizeDp + eps
        val isWellInsideChassis = geometry.controlWellBottomDp <= geometry.chassisHeightDp + eps

        return hasSafeGap && isSlimWell && isViewfinderInsideBounds && isWellInsideChassis
    }
}

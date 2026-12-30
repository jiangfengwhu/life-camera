package com.lifecamera.app.ui.darkroom

import com.lifecamera.app.ui.perf.CraftRenderTier

/**
 * 暗房接触印相底片格物理微凹槽位与聚焦规格（纯 Kotlin 不可变数据，零 Android 依赖）：
 * - [recessAoDepthAlpha]：底片格内槽接触 AO 压影不透明度（微凹落槽立体感）；
 * - [recessAoInsetDp]：内槽四边接触 AO 压影边缘宽度（dp）；
 * - [borderWidthDp]：极细哑光金属边框宽度（常态严格 `0.5f` dp，杜绝廉价粗亮边框）；
 * - [borderHighlightAlpha]：哑光金属边框掠射高光不透明度（克制温润，绝不刺眼）；
 * - [goldCornerBracketAlpha]：选中态或放大镜聚焦态四角精密暖金短角标不透明度（未选态归 `0f`）；
 * - [goldCornerBracketLengthDp]：四角暖金精密短角标臂长（dp）；
 * - [goldCornerBracketStrokeDp]：四角暖金精密短角标线宽（dp）；
 * - [tileScale]：底片格实体按压/选中沉降缩放比（严格钳位在 `[0.965f, 1.0f]`）；
 * - [ordinalBadgeScale]：右上角 `tnum` 暖金序号圆标微缩放比（严格钳位在 `[0.965f, 1.0f]`）；
 * - [normalizedOrdinal]：经 `1..9` 清洗的有效多选序号（未选或越界时安全归 `null`）；
 * - [selectedScrimAlpha]：选中态极轻暗房压暗覆层不透明度（凸显暖金角标与序号可读性）。
 */
data class ContactSheetCellSpec(
    val recessAoDepthAlpha: Float,
    val recessAoInsetDp: Float,
    val borderWidthDp: Float,
    val borderHighlightAlpha: Float,
    val goldCornerBracketAlpha: Float,
    val goldCornerBracketLengthDp: Float,
    val goldCornerBracketStrokeDp: Float,
    val tileScale: Float,
    val ordinalBadgeScale: Float,
    val normalizedOrdinal: Int?,
    val selectedScrimAlpha: Float,
)

/**
 * 暗房抽屉顶部哑光黑曜石金属导轨与 2400K 暗房安全灯边缘微辉规格（纯 Kotlin 不可变数据）：
 * - [topRailLineWidthDp]：顶部哑光黑曜石金属导轨细线宽度（固定 `0.5f` dp）；
 * - [topRailLineAlpha]：顶部黑曜石金属导轨掠射高光透明度；
 * - [rimGlowAlpha]：2400K 暗房琥珀安全灯边缘微辉最大不透明度（严格守卫 `<= 0.085f`，不污染底片真实色彩）；
 * - [rimGlowHeightDp]：2400K 安全灯边缘微辉垂直衰减高度（dp）；
 * - [scrollDepthShadowAlpha]：网格向下滚动后顶栏下方浮现的微凹接触压影不透明度；
 * - [safelightColorArgb]：2400K 暗房琥珀安全灯基准色（`#FFFF9A3D`）；
 * - [railHighlightColorArgb]：哑光黑曜石金属导轨冷银微高光色（`#FFDCE2F0`）；
 * - [isThermalStatic]：是否处于 `THERMAL_GUARD` 热降级自动静态化态。
 */
data class DarkroomSafelightRimSpec(
    val topRailLineWidthDp: Float,
    val topRailLineAlpha: Float,
    val rimGlowAlpha: Float,
    val rimGlowHeightDp: Float,
    val scrollDepthShadowAlpha: Float,
    val safelightColorArgb: Int,
    val railHighlightColorArgb: Int,
    val isThermalStatic: Boolean,
)

/**
 * 暗房底片库实体接触印相检片台物理拟物升维纯 Kotlin 契约
 * （对标 **Leica / Kaiser 实体观片灯箱台与银盐接触印相表**，零 Android 运行时依赖，支持完整 JVM 单测）：
 *
 * 1. **接触印相底片格物理微凹槽位契约（[computeContactSheetCellSpec]）**：
 *    - 计算底片格内槽接触 AO 压影深度、极细 `0.5dp` 哑光金属边框高光、选中态暖金精准四角短角标与
 *      `tnum` 序号圆标微缩放（严格钳位 `[0.965f, 1.0f]`），保障 120fps 流畅滚动且杜绝廉价亮边框。
 * 2. **暗房顶部导轨与 2400K 暗房安全灯边缘微辉（[computeDarkroomSafelightRimSpec]）**：
 *    - 依据抽屉展开进度、列表首行滚动偏移量与热降级档位，计算哑光黑曜石金属导轨细线与极克制的
 *      2400K 暗房琥珀安全灯边缘微辉（严格守卫 `rimGlowAlpha <= 0.085f`）；
 *    - 在 `THERMAL_GUARD` 热降级档位自动静态化；全面防御 `NaN` / `Infinity` 与负值。
 * 3. **长按放大镜聚焦背板柔暗与批量多选互斥协调（[computeDarkroomLoupeBackdropDim] / [canEnterLoupePeek]）**：
 *    - 长按单张底片触发光学放大镜检片时，底层接触印相表通过确定性平滑曲线柔暗聚焦；
 *    - 严格守卫多选模式、批量导入进行态与日期快速滑条拖拽态绝不误触放大镜。
 */
object DarkroomLightboxCraftContract {

    // ---- 底片格物理微凹槽位与缩放红线常量 ----

    /** 哑光金属边框极细基础线宽（dp）。 */
    const val CELL_HAIRLINE_BORDER_DP: Float = 0.5f

    /** 底片格与 `tnum` 序号圆标允许的最小微缩放比（选中沉降下限）。 */
    const val CELL_MIN_SCALE: Float = 0.965f

    /** 底片格与 `tnum` 序号圆标允许的最大缩放比（常规无放大）。 */
    const val CELL_MAX_SCALE: Float = 1.0f

    /** 常态底片格内槽接触 AO 压影深度。 */
    const val BASE_RECESS_AO_ALPHA: Float = 0.24f

    /** 选中态底片格内槽接触 AO 压影深度（微凹落槽感加深）。 */
    const val SELECTED_RECESS_AO_ALPHA: Float = 0.34f

    /** 放大镜聚焦目标底片格内槽 AO 压影深度（轻浮聚焦）。 */
    const val LOUPE_TARGET_RECESS_AO_ALPHA: Float = 0.16f

    /** 放大镜背景压暗态下非目标底片格内槽 AO 压影深度。 */
    const val DIMMED_RECESS_AO_ALPHA: Float = 0.30f

    /** 底片格哑光金属边框高光绝对上限（杜绝廉价刺眼亮边框）。 */
    const val MAX_CELL_BORDER_HIGHLIGHT_ALPHA: Float = 0.58f

    /** 选中态暖金四角短角标臂长（dp）。 */
    const val CORNER_BRACKET_LENGTH_DP: Float = 6.5f

    /** 选中态暖金四角短角标线宽（dp）。 */
    const val CORNER_BRACKET_STROKE_DP: Float = 1.0f

    // ---- 暗房顶部导轨与 2400K 安全灯边缘微辉红线常量 ----

    /** 2400K 暗房琥珀安全灯边缘微辉绝对不透明度上限（红线 `<= 0.085f`）。 */
    const val MAX_SAFELIGHT_RIM_GLOW_ALPHA: Float = 0.085f

    /** 2400K 暗房安全灯边缘微辉基础展开亮度。 */
    const val BASE_SAFELIGHT_RIM_GLOW_ALPHA: Float = 0.048f

    /** 列表滚动叠加的 2400K 安全灯微辉增益上限（与基础值相加严格 `<= 0.085f`）。 */
    const val SCROLL_SAFELIGHT_RIM_BOOST_ALPHA: Float = 0.032f

    /** `THERMAL_GUARD` 热降级自动静态化的 2400K 安全灯微辉固定值（`<= 0.085f`）。 */
    const val THERMAL_STATIC_SAFELIGHT_ALPHA: Float = 0.034f

    /** 2400K 暗房琥珀安全灯色值（`#FFFF9A3D`）。 */
    const val SAFELIGHT_2400K_ARGB: Int = 0xFFFF9A3D.toInt()

    /** 哑光黑曜石顶部金属导轨冷银微高光色值（`#FFDCE2F0`）。 */
    const val OBSIDIAN_RAIL_HIGHLIGHT_ARGB: Int = 0xFFDCE2F0.toInt()

    /** 顶部哑光黑曜石导轨细线宽度（dp）。 */
    const val TOP_RAIL_LINE_WIDTH_DP: Float = 0.5f

    /** 列表滚动压影完全展开所需的参考滚动距离（px）。 */
    const val SCROLL_DEPTH_SATURATION_PX: Float = 180f

    /** 列表滚动后顶栏下缘最大接触压影不透明度。 */
    const val MAX_SCROLL_DEPTH_SHADOW_ALPHA: Float = 0.24f

    // ---- 放大镜聚焦背板柔暗常量 ----

    /** 长按放大镜聚焦时底层接触印相表最大柔暗不透明度（克制聚焦，不死黑吞噬空间层次）。 */
    const val MAX_LOUPE_BACKDROP_DIM_ALPHA: Float = 0.58f

    /**
     * 计算单张接触印相底片格的物理微凹槽位与聚焦规格：
     * - [isSelected] 为真或存在有效 `1..9` 序号 [selectionOrdinal] 时进入选中沉降态，
     *   输出 `tileScale = 0.965f`、微凹 AO 压影加深与暖金精密四角短角标；
     * - [isLoupeTarget] 为真时优先呈现聚焦轻浮感与克制暖金角标，引导视线锁定当前检片对象；
     * - [isLoupeBackdropDimmed] 为真且非目标格时柔和收敛高光，突出放大镜主体；
     * - 全程严格保证 `borderWidthDp == 0.5f`、`borderHighlightAlpha <= 0.58f` 且
     *   `tileScale` / `ordinalBadgeScale` 均钳位在 `[0.965f, 1.0f]`。
     */
    fun computeContactSheetCellSpec(
        isSelected: Boolean,
        selectionOrdinal: Int? = null,
        isLoupeTarget: Boolean = false,
        isLoupeBackdropDimmed: Boolean = false,
    ): ContactSheetCellSpec {
        val validOrdinal = selectionOrdinal?.takeIf {
            it in 1..DarkroomBatchImportContract.MAX_BATCH_SELECTION
        }
        val effectiveSelected = isSelected || validOrdinal != null

        val recessAoDepthAlpha = when {
            isLoupeTarget -> LOUPE_TARGET_RECESS_AO_ALPHA
            effectiveSelected -> SELECTED_RECESS_AO_ALPHA
            isLoupeBackdropDimmed -> DIMMED_RECESS_AO_ALPHA
            else -> BASE_RECESS_AO_ALPHA
        }
        val recessAoInsetDp = when {
            effectiveSelected -> 3.5f
            isLoupeTarget -> 2.2f
            else -> 2.8f
        }
        val borderHighlightAlpha = when {
            effectiveSelected -> 0.54f
            isLoupeTarget -> 0.50f
            isLoupeBackdropDimmed -> 0.08f
            else -> 0.13f
        }.coerceIn(0f, MAX_CELL_BORDER_HIGHLIGHT_ALPHA)

        val goldCornerBracketAlpha = when {
            effectiveSelected -> 0.88f
            isLoupeTarget -> 0.74f
            else -> 0f
        }
        val tileScale = when {
            effectiveSelected -> CELL_MIN_SCALE
            isLoupeTarget -> 0.986f
            isLoupeBackdropDimmed -> 0.992f
            else -> CELL_MAX_SCALE
        }.coerceIn(CELL_MIN_SCALE, CELL_MAX_SCALE)

        // 序号圆标微缩放：有效多选序号按位次微调在 [0.965f, 1.0f] 内保持沉稳精致，未选态归位至下限
        val ordinalBadgeScale = if (validOrdinal != null) {
            val ordinalFactor = ((validOrdinal - 1).toFloat() / (DarkroomBatchImportContract.MAX_BATCH_SELECTION - 1).toFloat())
                .coerceIn(0f, 1f)
            (CELL_MAX_SCALE - 0.015f * ordinalFactor).coerceIn(CELL_MIN_SCALE, CELL_MAX_SCALE)
        } else {
            CELL_MIN_SCALE
        }

        val selectedScrimAlpha = if (effectiveSelected) 0.14f else 0f

        return ContactSheetCellSpec(
            recessAoDepthAlpha = recessAoDepthAlpha,
            recessAoInsetDp = recessAoInsetDp,
            borderWidthDp = CELL_HAIRLINE_BORDER_DP,
            borderHighlightAlpha = borderHighlightAlpha,
            goldCornerBracketAlpha = goldCornerBracketAlpha,
            goldCornerBracketLengthDp = CORNER_BRACKET_LENGTH_DP,
            goldCornerBracketStrokeDp = CORNER_BRACKET_STROKE_DP,
            tileScale = tileScale,
            ordinalBadgeScale = ordinalBadgeScale,
            normalizedOrdinal = validOrdinal,
            selectedScrimAlpha = selectedScrimAlpha,
        )
    }

    /**
     * 计算暗房抽屉顶部哑光黑曜石金属导轨细线与 2400K 暗房琥珀安全灯边缘微辉规格：
     * - 全面防御 `NaN` / `Infinity` 与负值；
     * - 严格守卫 `rimGlowAlpha <= 0.085f`，既呼应真实暗房安全灯氛围又绝不污染底片色彩；
     * - 在 [isThermalGuard] 为真时自动进入静态化低开销态（不随滚动动态变动，零高频重绘压力）。
     */
    fun computeDarkroomSafelightRimSpec(
        expandProgress: Float,
        scrollOffsetPx: Float,
        isThermalGuard: Boolean,
    ): DarkroomSafelightRimSpec {
        val safeExpand = sanitizeUnitFloat(expandProgress)
        val safeScrollPx = sanitizeNonNegativeFloat(scrollOffsetPx)

        if (safeExpand <= 0f) {
            return DarkroomSafelightRimSpec(
                topRailLineWidthDp = TOP_RAIL_LINE_WIDTH_DP,
                topRailLineAlpha = 0f,
                rimGlowAlpha = 0f,
                rimGlowHeightDp = 0f,
                scrollDepthShadowAlpha = 0f,
                safelightColorArgb = SAFELIGHT_2400K_ARGB,
                railHighlightColorArgb = OBSIDIAN_RAIL_HIGHLIGHT_ARGB,
                isThermalStatic = isThermalGuard,
            )
        }

        if (isThermalGuard) {
            val staticRimAlpha = (THERMAL_STATIC_SAFELIGHT_ALPHA * smoothStep(safeExpand))
                .coerceIn(0f, MAX_SAFELIGHT_RIM_GLOW_ALPHA)
            return DarkroomSafelightRimSpec(
                topRailLineWidthDp = TOP_RAIL_LINE_WIDTH_DP,
                topRailLineAlpha = (0.20f * safeExpand).coerceIn(0f, 1f),
                rimGlowAlpha = staticRimAlpha,
                rimGlowHeightDp = 44f,
                scrollDepthShadowAlpha = if (safeScrollPx > 1f) 0.14f else 0f,
                safelightColorArgb = SAFELIGHT_2400K_ARGB,
                railHighlightColorArgb = OBSIDIAN_RAIL_HIGHLIGHT_ARGB,
                isThermalStatic = true,
            )
        }

        val expandCurve = smoothStep(safeExpand)
        val scrollFactor = smoothStep((safeScrollPx / SCROLL_DEPTH_SATURATION_PX).coerceIn(0f, 1f))

        val topRailLineAlpha = ((0.18f + 0.14f * expandCurve) + 0.08f * scrollFactor)
            .coerceIn(0f, 0.42f)
        val rawRimGlow = (BASE_SAFELIGHT_RIM_GLOW_ALPHA + SCROLL_SAFELIGHT_RIM_BOOST_ALPHA * scrollFactor) * expandCurve
        val rimGlowAlpha = rawRimGlow.coerceIn(0f, MAX_SAFELIGHT_RIM_GLOW_ALPHA)
        val rimGlowHeightDp = 42f + 16f * expandCurve + 6f * scrollFactor
        val scrollDepthShadowAlpha = (MAX_SCROLL_DEPTH_SHADOW_ALPHA * scrollFactor * expandCurve)
            .coerceIn(0f, MAX_SCROLL_DEPTH_SHADOW_ALPHA)

        return DarkroomSafelightRimSpec(
            topRailLineWidthDp = TOP_RAIL_LINE_WIDTH_DP,
            topRailLineAlpha = topRailLineAlpha,
            rimGlowAlpha = rimGlowAlpha,
            rimGlowHeightDp = rimGlowHeightDp,
            scrollDepthShadowAlpha = scrollDepthShadowAlpha,
            safelightColorArgb = SAFELIGHT_2400K_ARGB,
            railHighlightColorArgb = OBSIDIAN_RAIL_HIGHLIGHT_ARGB,
            isThermalStatic = false,
        )
    }

    /**
     * 便捷重载：直接依据 [CraftRenderTier] 解析是否处于 `THERMAL_GUARD` 热降级静态化档位。
     */
    fun computeDarkroomSafelightRimSpec(
        expandProgress: Float,
        scrollOffsetPx: Float,
        renderTier: CraftRenderTier,
    ): DarkroomSafelightRimSpec = computeDarkroomSafelightRimSpec(
        expandProgress = expandProgress,
        scrollOffsetPx = scrollOffsetPx,
        isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD,
    )

    /**
     * 计算长按放大镜检片聚焦时底层接触印相表的平滑压暗不透明度（确定性曲线，零突兀跳变）：
     * - 防御 `NaN` / `Infinity` 与负值；
     * - `loupeProgress <= 0f` 严格归 `0f`，`loupeProgress >= 1f` 严格收敛至 [MAX_LOUPE_BACKDROP_DIM_ALPHA]；
     * - 常规档位采用三次 smoothstep 柔和起止，`THERMAL_GUARD` 档位采用线性计算保持单调一致。
     */
    fun computeDarkroomLoupeBackdropDim(
        loupeProgress: Float,
        isThermalGuard: Boolean = false,
    ): Float {
        val safeProgress = sanitizeUnitFloat(loupeProgress)
        if (safeProgress <= 0f) return 0f
        val eased = if (isThermalGuard) safeProgress else smoothStep(safeProgress)
        return (eased * MAX_LOUPE_BACKDROP_DIM_ALPHA).coerceIn(0f, MAX_LOUPE_BACKDROP_DIM_ALPHA)
    }

    /**
     * 判定当前暗房检片台交互态是否允许进入长按光学放大镜检片：
     * - 多选模式、批量导入进行中或右侧日期快速滑条拖拽态下严格返回 `false`，杜绝手势误触。
     */
    fun canEnterLoupePeek(
        isMultiSelectMode: Boolean,
        isBatchImporting: Boolean,
        isScrubbingDate: Boolean,
    ): Boolean = !isMultiSelectMode && !isBatchImporting && !isScrubbingDate

    private fun sanitizeUnitFloat(value: Float): Float {
        if (!value.isFinite()) return 0f
        return value.coerceIn(0f, 1f)
    }

    private fun sanitizeNonNegativeFloat(value: Float): Float {
        if (!value.isFinite() || value <= 0f) return 0f
        return value
    }

    private fun smoothStep(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return clamped * clamped * (3f - 2f * clamped)
    }
}

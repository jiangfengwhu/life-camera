package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.tactile.AudioEnvironmentSnapshot
import com.lifecamera.app.ui.tactile.AudioModeRespectContract
import com.lifecamera.app.ui.tactile.TactileDispatchPolicy
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pro 相机光学取景窗精密机加工内框与蓝宝石防眩镀膜单帧规格（纯 Kotlin 不可变数据，零每帧堆分配）：
 * - [aspectRatio]：当前生效的 Pro 取景画幅（`1:1` / `3:4` / `4:3` / `16:9`）；
 * - [innerShadowWidthDp]：黑曜石 CNC 机加工内倒角压影宽度（dp）；
 * - [innerShadowAlpha]：黑曜石内槽压影不透明度（克制沉稳，绝不侵占主体构图）；
 * - [chamferHighlightAlpha]：内倒角顶沿精密车削微反光强度；
 * - [cornerMarkStrokeDp]：四角蚀刻光学基准短角标线宽（固定 `0.5f` dp）；
 * - [cornerMarkArmLengthDp]：四角蚀刻光学基准短角标臂长（dp，严格受限于外缘安全带）；
 * - [cornerMarkInsetDp]：四角短角标相对内槽边缘的内缩距（dp）；
 * - [cornerMarkAlpha]：四角蚀刻光学基准短角标透明度（极克制，不干扰构图线、AE/AF 锁定标与隐形水平仪）；
 * - [sheenMaxAlpha]：蓝宝石防眩镀膜掠射高光带最大不透明度（严格 `<= 0.065f`）；
 * - [sheenBandWidthFraction]：掠射高光带相对取景短边的外缘带宽占比（严格 `<= 0.125f`，保障中心 `75%` 构图区全通透）；
 * - [sheenCenterOffsetX] / [sheenCenterOffsetY]：受陀螺仪微倾角驱动的掠射高光边缘重心归一化偏移（`[-1f, 1f]`，`THERMAL_GUARD` 时静态归零）；
 * - [sheenAngleDeg]：掠射镀膜角度（度，`THERMAL_GUARD` 时锁定静态基准角）；
 * - [centerClearFraction]：中心严格全通透零遮挡构图区占比（恒 `>= 0.75f`）；
 * - [isThermalStatic]：是否因 `THERMAL_GUARD` 热降级自动静态化。
 */
data class ProBezelOpticalSpec(
    val aspectRatio: CameraAspectRatio,
    val innerShadowWidthDp: Float,
    val innerShadowAlpha: Float,
    val chamferHighlightAlpha: Float,
    val cornerMarkStrokeDp: Float,
    val cornerMarkArmLengthDp: Float,
    val cornerMarkInsetDp: Float,
    val cornerMarkAlpha: Float,
    val sheenMaxAlpha: Float,
    val sheenBandWidthFraction: Float,
    val sheenCenterOffsetX: Float,
    val sheenCenterOffsetY: Float,
    val sheenAngleDeg: Float,
    val centerClearFraction: Float,
    val isThermalStatic: Boolean,
)

/**
 * Pro 胶片色系切换瞬态光学微印章状态（纯 Kotlin 不可变快照）：
 * - [stockCode]：胶片内部代码（如 `CLASSIC` / `WES` / `FUJI` / `B&W` / `CINESTILL_800T`）；
 * - [stockLabel]：单行大写 `tnum` 光学微印章铭文（如 `OPTICAL RAW` / `PORTRA 400` / `CLASSIC CHROME` / `TRI-X 400` / `CINESTILL 800T`）；
 * - [triggeredAtMs]：最近一次拨动触发或续期的单调时间戳（ms）；
 * - [generation]：单调递增触发世代号；
 * - [isVisible]：当前是否处于瞬态显示生命周期内（超过 `1100ms` 自动隐匿，绝不常驻遮挡画面）；
 * - [isRenewed]：是否为连续快拨期间的平滑续期（用于消除从 `0f` 重启造成的闪烁）；
 * - [renewalStartAlpha]：续期发生瞬间的前一帧透明度（用于连续快拨平滑衔接）。
 */
data class FilmStockToastState(
    val stockCode: String = "",
    val stockLabel: String = "",
    val triggeredAtMs: Long = Long.MIN_VALUE,
    val generation: Int = 0,
    val isVisible: Boolean = false,
    val isRenewed: Boolean = false,
    val renewalStartAlpha: Float = 0f,
) {
    companion object {
        /** 静默隐藏态零分配单例。 */
        val HIDDEN: FilmStockToastState = FilmStockToastState()
    }
}

/**
 * 胶片拨盘切换机械声景与触觉节流协调决策结果（纯 Kotlin 不可变快照）：
 * - [shouldTriggerHaptic]：是否触发棘轮微触觉（满足 `>= 45ms` 防抖且符合系统触觉/通话礼貌策略）；
 * - [shouldTriggerAudio]：是否播放机械棘轮微声效（满足 `>= 45ms` 防抖且静音/震动/免打扰/通话/零音量恒为 `false`）；
 * - [audioGain]：机械微声效增益（静音模式恒为 `0f`）；
 * - [hapticScale]：微触觉强度（未触发时恒为 `0f`）；
 * - [nextLastTriggerMs]：更新后的最近一次触发单调时间戳（ms）。
 */
data class FilmStockDetentDecision(
    val shouldTriggerHaptic: Boolean,
    val shouldTriggerAudio: Boolean,
    val audioGain: Float,
    val hapticScale: Float,
    val nextLastTriggerMs: Long,
) {
    val shouldTriggerAny: Boolean
        get() = shouldTriggerHaptic || shouldTriggerAudio
}

/**
 * 对标 **Leica M11 / Halide Mark II / (Not Boring) Camera** 实体光学取景窗质感的
 * Pro 相机精密黑曜石机加工内框、陀螺仪防眩蓝宝石镀膜微光与胶片色系瞬态光学印章纯 Kotlin 契约
 * （零 Android / Compose 运行时依赖，支持完整 JVM 单元测试）：
 *
 * 1. **取景框黑曜石内槽压影与四角光学基准微刻线（[computeProBezelOpticalSpec]）**：
 *    - 依据多画幅（`1:1` / `3:4` / `4:3` / `16:9`）与陀螺仪微倾角 `(gyroTiltX, gyroTiltY)`，计算精密机加工内倒角阴影深度、
 *      四角 `0.5dp` 蚀刻光学基准短角标以及极克制的蓝宝石防眩镀膜掠射高光带；
 *    - 严格守卫：蓝宝石掠射高光最大不透明度 `<= 0.065f`，中心 `75%` 构图区全通透零遮挡；
 *    - 在 `THERMAL_GUARD` 热降级档位自动静态化，全面防御 `NaN` / `Infinity` 与极端尺寸。
 * 2. **胶片色系切换瞬态光学微印章（[FilmStockToastState] / [triggerFilmStockToast] / [computeFilmStockIndicatorAlpha]）**：
 *    - 拨动 Pro 胶片拨盘切换色系时，输出 `1100ms` 自动收起的单行 `tnum` 极简光学微印章；
 *    - 纯确定性平滑缓动曲线驱动 `graphicsLayer { alpha }`，连续快拨自动平滑续期防闪烁，绝不常驻遮挡画面。
 * 3. **拨盘切换机械声景与触觉节流协调（[shouldTriggerFilmStockDetent] / [resolveFilmStockDetentDecision]）**：
 *    - 严格守卫 `>= 45ms` 连续快拨微震防抖，并经由 [AudioModeRespectContract] 礼貌尊重静音/震动/免打扰/通话模式。
 */
object ProViewfinderOpticalCraftContract {

    // ---- 精密黑曜石机加工内框与蓝宝石防眩镀膜硬红线常量 ----

    /** 蓝宝石防眩镀膜掠射高光带允许的绝对不透明度上限（红线 `<= 0.065f`）。 */
    const val MAX_SAPPHIRE_SHEEN_ALPHA: Float = 0.065f

    /** 蓝宝石防眩镀膜掠射高光带基础静态不透明度。 */
    const val BASE_SAPPHIRE_SHEEN_ALPHA: Float = 0.036f

    /** `THERMAL_GUARD` 热降级档位静态化蓝宝石镀膜微光不透明度。 */
    const val THERMAL_STATIC_SHEEN_ALPHA: Float = 0.028f

    /** 中心严格全通透零遮挡构图区占比下限（`75%`）。 */
    const val CENTER_CLEAR_FRACTION: Float = 0.75f

    /** 外缘单侧允许的最大光学镀膜/内槽安全带占比（`(1 - 0.75) / 2 = 0.125f`）。 */
    const val MAX_PERIMETER_BAND_FRACTION: Float = 0.125f

    /** 四角蚀刻光学基准短角标线宽（dp）。 */
    const val CORNER_MARK_STROKE_DP: Float = 0.5f

    /** 四角蚀刻光学基准短角标最小臂长（dp）。 */
    const val CORNER_MARK_ARM_MIN_DP: Float = 7.0f

    /** 四角蚀刻光学基准短角标最大臂长（dp）。 */
    const val CORNER_MARK_ARM_MAX_DP: Float = 13.0f

    /** 黑曜石内槽压影宽度最小钳位（dp）。 */
    const val INNER_SHADOW_MIN_DP: Float = 2.0f

    /** 黑曜石内槽压影宽度最大钳位（dp）。 */
    const val INNER_SHADOW_MAX_DP: Float = 4.5f

    /** 静态基准掠射角（度）。 */
    const val STATIC_SHEEN_ANGLE_DEG: Float = 32.0f

    /** 异常尺寸输入时的默认安全宽度回退值（dp）。 */
    const val FALLBACK_VIEWFINDER_WIDTH_DP: Float = 320f

    /** 异常尺寸输入时的默认安全高度回退值（dp）。 */
    const val FALLBACK_VIEWFINDER_HEIGHT_DP: Float = 426.67f

    // ---- 胶片色系瞬态光学微印章常量（总长 1100ms） ----

    /** 胶片色系光学微印章总显示时长（毫秒，满 `1100ms` 严格自动收起至 `0f`）。 */
    const val FILM_STOCK_TOAST_DURATION_MS: Long = 1100L

    /** 微印章进场缓动时长（毫秒，`0..140ms` 单调递增至 `1f`）。 */
    const val FILM_STOCK_TOAST_ENTER_MS: Long = 140L

    /** 微印章高位驻留结束时刻（毫秒，`140..860ms` 恒定 `1f`）。 */
    const val FILM_STOCK_TOAST_HOLD_END_MS: Long = 860L

    /** 微印章收起缓动时长（毫秒，`860..1100ms` 单调递减至 `0f`）。 */
    const val FILM_STOCK_TOAST_EXIT_MS: Long = 240L

    /** 连续快拨平滑续期时的最低衔接亮度，彻底避免重触发闪烁。 */
    const val FILM_STOCK_RENEWAL_FLOOR_ALPHA: Float = 0.85f

    // ---- 拨盘切换机械声景与触觉防抖常量 ----

    /** 胶片拨盘连续快拨微震与声景最小防抖间隔（毫秒，严格 `>= 45ms`）。 */
    const val FILM_STOCK_DETENT_MIN_INTERVAL_MS: Long = 45L

    // ---- Pro 取景框顶栏、滤镜说明与底栏防重叠几何分区常量（dp） ----

    /** 顶部控制行（焦段、构图线、画幅切换钮、双摄钮）上边距（dp）。 */
    const val TOP_CONTROL_ROW_TOP_DP: Float = 4f

    /** 顶部控制行独占安全高度（dp，完整包络 44dp 触控热区与按钮本体）。 */
    const val TOP_CONTROL_ROW_HEIGHT_DP: Float = 44f

    /** 顶部控制行下方与滤镜风格刻度尺/浮标之间的最小垂直呼吸间距（红线 `>= 12dp`）。 */
    const val TOP_BAR_TO_FILTER_HUD_MIN_GAP_DP: Float = 12f

    /** 滤镜风格刻度尺/说明条标准高度与宽度（dp）。 */
    const val STYLE_RULER_HUD_HEIGHT_DP: Float = 38f
    const val STYLE_RULER_HUD_WIDTH_DP: Float = 188f

    /** 胶片色系瞬态光学微印章标准高度与宽度（dp）。 */
    const val FILM_STAMP_HEIGHT_DP: Float = 24f
    const val FILM_STAMP_WIDTH_DP: Float = 136f

    /** 底部 R12 曝光参数栏独占安全高度（dp）。 */
    const val BOTTOM_EXPOSURE_HUD_HEIGHT_DP: Float = 34f

    /** 胶片微印章与底部曝光参数栏之间的最小垂直间距（dp）。 */
    const val BOTTOM_HUD_TO_STAMP_GAP_DP: Float = 10f

    private const val SQRT_2: Float = 1.4142135f

    /**
     * Pro 取景框内矩形几何区域（单位 dp，左上角为原点），用于纯 Kotlin 几何防重叠校验。
     */
    data class ProViewfinderRectDp(
        val leftDp: Float,
        val topDp: Float,
        val rightDp: Float,
        val bottomDp: Float,
    ) {
        val widthDp: Float get() = (rightDp - leftDp).coerceAtLeast(0f)
        val heightDp: Float get() = (bottomDp - topDp).coerceAtLeast(0f)

        /** 判断两个矩形是否存在严格正面积几何重叠（边界紧贴不视为重叠）。 */
        fun overlaps(other: ProViewfinderRectDp, epsilonDp: Float = 0.01f): Boolean {
            return leftDp < other.rightDp - epsilonDp &&
                rightDp > other.leftDp + epsilonDp &&
                topDp < other.bottomDp - epsilonDp &&
                bottomDp > other.topDp + epsilonDp
        }
    }

    /**
     * Pro 取景框信息分区几何布局规格（单源驱动 UI 排布与 JVM 四画幅零重叠单测）：
     * - 顶部控制行（左侧 `24mm` + 构图线钮 + 画幅切换钮，右侧双摄钮）独立占用顶栏安全槽位；
     * - 滤镜风格刻度尺/说明（`ProStyleRulerHud`）严格置于顶部控制行正下方且留足 `>= 12dp` 垂直呼吸间距；
     * - 胶片色系瞬态光学微印章（`ProFilmStockOpticalStamp`）严格置于底部曝光参数栏上方居中安全区，
     *   在 `1:1` / `3:4` / `4:3` / `16:9` 四种画幅下均与顶栏画幅按钮、滤镜说明、底部曝光栏严格零重叠。
     */
    data class ProViewfinderOverlayLayoutSpec(
        val aspectRatio: CameraAspectRatio,
        val viewfinderWidthDp: Float,
        val viewfinderHeightDp: Float,
        val styleRulerTopPaddingDp: Float,
        val transientCapsuleTopPaddingDp: Float,
        val filmStampBottomPaddingDp: Float,
        val topLeftControlRect: ProViewfinderRectDp,
        val topRightDualToggleRect: ProViewfinderRectDp,
        val styleRulerRect: ProViewfinderRectDp,
        val filmStockStampRect: ProViewfinderRectDp,
        val bottomExposureHudRect: ProViewfinderRectDp,
    )

    /**
     * 计算 Pro 取景框在指定画幅与尺寸下的无重叠信息分区布局规格：
     * - 顶部左侧控制行：`top = 4dp..48dp`（含 `24mm` 焦段徽标 + 构图线钮 + 画幅切换钮）；
     * - 顶部滤镜风格刻度尺：`top = 60dp`（距顶栏底缘严格 `>= 12dp`）；
     * - 底部胶片色系微印章：锚定于底部曝光参数栏上方居中安全区，并根据画幅高度与双摄/变焦浮层状态自动安全夹紧，
     *   确保即便在最扁的 `16:9` 画幅下也绝不与顶部滤镜刻度尺或顶栏画幅按钮发生任何重叠。
     */
    fun computeProViewfinderOverlayLayout(
        aspectRatio: CameraAspectRatio,
        viewfinderWidthDp: Float,
        viewfinderHeightDp: Float,
        isDualCameraEnabled: Boolean = false,
        isZoomCapsuleVisible: Boolean = false,
        isStyleRulerVisible: Boolean = false,
    ): ProViewfinderOverlayLayoutSpec {
        val safeW = sanitizeDimensionDp(viewfinderWidthDp, FALLBACK_VIEWFINDER_WIDTH_DP)
        val safeH = sanitizeDimensionDp(viewfinderHeightDp, safeW / aspectRatio.ratioFloat)

        val topBarBottom = TOP_CONTROL_ROW_TOP_DP + TOP_CONTROL_ROW_HEIGHT_DP
        val topLeftControlRect = ProViewfinderRectDp(
            leftDp = 10f,
            topDp = TOP_CONTROL_ROW_TOP_DP,
            rightDp = minOf(10f + 158f, safeW * 0.68f),
            bottomDp = topBarBottom,
        )
        val topRightDualToggleRect = ProViewfinderRectDp(
            leftDp = (safeW - 10f - 44f).coerceAtLeast(topLeftControlRect.rightDp + 4f),
            topDp = TOP_CONTROL_ROW_TOP_DP,
            rightDp = (safeW - 10f).coerceAtLeast(44f),
            bottomDp = topBarBottom,
        )

        // 滤镜风格刻度尺与瞬态浮标严格落于顶栏正下方 >= 12dp 专属微槽位，永不与画幅按钮重叠
        val styleRulerTop = topBarBottom + TOP_BAR_TO_FILTER_HUD_MIN_GAP_DP
        val styleRulerBottom = styleRulerTop + STYLE_RULER_HUD_HEIGHT_DP
        val styleLeft = ((safeW - STYLE_RULER_HUD_WIDTH_DP) * 0.5f).coerceAtLeast(8f)
        val styleRulerRect = ProViewfinderRectDp(
            leftDp = styleLeft,
            topDp = styleRulerTop,
            rightDp = (styleLeft + STYLE_RULER_HUD_WIDTH_DP).coerceAtMost(safeW - 8f),
            bottomDp = styleRulerBottom,
        )

        val transientCapsuleTop = if (isStyleRulerVisible) {
            styleRulerBottom + 8f
        } else {
            styleRulerTop
        }

        val bottomExposureHudRect = ProViewfinderRectDp(
            leftDp = 0f,
            topDp = (safeH - BOTTOM_EXPOSURE_HUD_HEIGHT_DP).coerceAtLeast(styleRulerBottom + 4f),
            rightDp = safeW,
            bottomDp = safeH,
        )

        // 胶片色系瞬态光学微印章置于底部曝光参数栏上方居中安全区，同时保证严格位于滤镜刻度尺之下
        val desiredStampBottomPadding = when {
            isDualCameraEnabled && isZoomCapsuleVisible -> 118f
            isDualCameraEnabled -> 84f
            isZoomCapsuleVisible -> 76f
            else -> BOTTOM_EXPOSURE_HUD_HEIGHT_DP + BOTTOM_HUD_TO_STAMP_GAP_DP
        }
        val minStampBottomPadding = BOTTOM_EXPOSURE_HUD_HEIGHT_DP + BOTTOM_HUD_TO_STAMP_GAP_DP
        val maxStampBottomPadding = (safeH - (styleRulerBottom + 6f) - FILM_STAMP_HEIGHT_DP)
            .coerceAtLeast(minStampBottomPadding)
        val safeStampBottomPadding = desiredStampBottomPadding.coerceIn(minStampBottomPadding, maxStampBottomPadding)
        val stampBottomY = safeH - safeStampBottomPadding
        val stampTopY = stampBottomY - FILM_STAMP_HEIGHT_DP
        val stampLeft = ((safeW - FILM_STAMP_WIDTH_DP) * 0.5f).coerceAtLeast(8f)
        val filmStockStampRect = ProViewfinderRectDp(
            leftDp = stampLeft,
            topDp = stampTopY,
            rightDp = (stampLeft + FILM_STAMP_WIDTH_DP).coerceAtMost(safeW - 8f),
            bottomDp = stampBottomY,
        )

        return ProViewfinderOverlayLayoutSpec(
            aspectRatio = aspectRatio,
            viewfinderWidthDp = safeW,
            viewfinderHeightDp = safeH,
            styleRulerTopPaddingDp = styleRulerTop,
            transientCapsuleTopPaddingDp = transientCapsuleTop,
            filmStampBottomPaddingDp = safeStampBottomPadding,
            topLeftControlRect = topLeftControlRect,
            topRightDualToggleRect = topRightDualToggleRect,
            styleRulerRect = styleRulerRect,
            filmStockStampRect = filmStockStampRect,
            bottomExposureHudRect = bottomExposureHudRect,
        )
    }

    /**
     * 计算 Pro 光学取景框黑曜石机加工内槽压影、四角 `0.5dp` 蚀刻光学基准短角标与
     * 陀螺仪防眩蓝宝石镀膜掠射高光带规格：
     * - 严格防御 `NaN` / `Infinity` 与非正/极端取景框尺寸；
     * - 严格保证 `sheenMaxAlpha <= 0.065f`、`sheenBandWidthFraction <= 0.125f` 且 `centerClearFraction >= 0.75f`；
     * - 在 [CraftRenderTier.THERMAL_GUARD] 热降级档位自动静态化，消除陀螺仪动态刷新开销。
     */
    fun computeProBezelOpticalSpec(
        aspectRatio: CameraAspectRatio,
        viewfinderWidthDp: Float = FALLBACK_VIEWFINDER_WIDTH_DP,
        viewfinderHeightDp: Float = FALLBACK_VIEWFINDER_HEIGHT_DP,
        gyroTiltX: Float = 0f,
        gyroTiltY: Float = 0f,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): ProBezelOpticalSpec {
        val isThermalStatic = renderTier == CraftRenderTier.THERMAL_GUARD
        val safeW = sanitizeDimensionDp(viewfinderWidthDp, FALLBACK_VIEWFINDER_WIDTH_DP)
        val safeH = sanitizeDimensionDp(viewfinderHeightDp, safeW / aspectRatio.ratioFloat)
        val shortEdge = minOf(safeW, safeH)

        // THERMAL_GUARD 下自动静态化，忽略实时陀螺仪倾斜扰动
        val safeTiltX = if (isThermalStatic) 0f else sanitizeUnitSigned(gyroTiltX)
        val safeTiltY = if (isThermalStatic) 0f else sanitizeUnitSigned(gyroTiltY)
        val tiltMagnitude = (hypot(safeTiltX.toDouble(), safeTiltY.toDouble()).toFloat() / SQRT_2)
            .coerceIn(0f, 1f)

        // 随画幅紧凑度微调内槽压影与四角基准短角标比例，确保 16:9 与 1:1 质感均衡
        val aspectShadowScale = when (aspectRatio) {
            CameraAspectRatio.RATIO_1_1 -> 1.04f
            CameraAspectRatio.RATIO_3_4 -> 1.00f
            CameraAspectRatio.RATIO_4_3 -> 0.98f
            CameraAspectRatio.RATIO_16_9 -> 0.90f
        }
        val aspectArmScale = when (aspectRatio) {
            CameraAspectRatio.RATIO_1_1 -> 1.02f
            CameraAspectRatio.RATIO_3_4 -> 1.00f
            CameraAspectRatio.RATIO_4_3 -> 0.98f
            CameraAspectRatio.RATIO_16_9 -> 0.88f
        }

        // 1. 黑曜石 CNC 机加工内倒角压影：严格控制在短边 1.4% 以内并钳位至 [2.0dp, 4.5dp]
        val innerShadowWidthDp = (shortEdge * 0.0115f * aspectShadowScale)
            .coerceIn(INNER_SHADOW_MIN_DP, INNER_SHADOW_MAX_DP)
        val innerShadowAlpha = (0.34f * aspectShadowScale - safeTiltY * 0.03f)
            .coerceIn(0.24f, 0.42f)
        val chamferHighlightAlpha = (
            if (isThermalStatic) 0.14f else 0.16f + tiltMagnitude * 0.06f
            ).coerceIn(0.10f, 0.24f)

        // 2. 四角 0.5dp 蚀刻光学基准短角标：贴合外缘安全带，绝不侵入中心 75% 构图区
        val maxSafeArmByRim = (shortEdge * MAX_PERIMETER_BAND_FRACTION * 0.55f)
            .coerceAtLeast(CORNER_MARK_ARM_MIN_DP * 0.5f)
        val rawArmDp = (shortEdge * 0.032f * aspectArmScale)
            .coerceIn(CORNER_MARK_ARM_MIN_DP, CORNER_MARK_ARM_MAX_DP)
        val cornerMarkArmLengthDp = minOf(rawArmDp, maxSafeArmByRim)
        val cornerMarkInsetDp = (innerShadowWidthDp + 3.0f).coerceIn(4.5f, 8.5f)
        val cornerMarkAlpha = when (renderTier) {
            CraftRenderTier.ULTRA -> 0.34f
            CraftRenderTier.BALANCED -> 0.30f
            CraftRenderTier.THERMAL_GUARD -> 0.26f
        }

        // 3. 极克制蓝宝石防眩镀膜掠射高光带：最大不透明度严格 <= 0.065f，且仅作用于外缘 <= 12.5% 带宽
        val tierSheenScale = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.88f
            CraftRenderTier.THERMAL_GUARD -> 0.78f
        }
        val sheenMaxAlpha = if (isThermalStatic) {
            THERMAL_STATIC_SHEEN_ALPHA
        } else {
            ((BASE_SAPPHIRE_SHEEN_ALPHA + tiltMagnitude * 0.026f) * tierSheenScale)
        }.coerceIn(0f, MAX_SAPPHIRE_SHEEN_ALPHA)

        val sheenBandWidthFraction = when (aspectRatio) {
            CameraAspectRatio.RATIO_1_1 -> 0.095f
            CameraAspectRatio.RATIO_3_4 -> 0.090f
            CameraAspectRatio.RATIO_4_3 -> 0.088f
            CameraAspectRatio.RATIO_16_9 -> 0.082f
        }.coerceIn(0.05f, MAX_PERIMETER_BAND_FRACTION)

        val sheenAngleDeg = if (isThermalStatic) {
            STATIC_SHEEN_ANGLE_DEG
        } else {
            (STATIC_SHEEN_ANGLE_DEG + safeTiltX * 14f - safeTiltY * 8f).coerceIn(12f, 54f)
        }

        return ProBezelOpticalSpec(
            aspectRatio = aspectRatio,
            innerShadowWidthDp = innerShadowWidthDp,
            innerShadowAlpha = innerShadowAlpha,
            chamferHighlightAlpha = chamferHighlightAlpha,
            cornerMarkStrokeDp = CORNER_MARK_STROKE_DP,
            cornerMarkArmLengthDp = cornerMarkArmLengthDp,
            cornerMarkInsetDp = cornerMarkInsetDp,
            cornerMarkAlpha = cornerMarkAlpha,
            sheenMaxAlpha = sheenMaxAlpha,
            sheenBandWidthFraction = sheenBandWidthFraction,
            sheenCenterOffsetX = safeTiltX,
            sheenCenterOffsetY = safeTiltY,
            sheenAngleDeg = sheenAngleDeg,
            centerClearFraction = CENTER_CLEAR_FRACTION,
            isThermalStatic = isThermalStatic,
        )
    }

    /**
     * 采样取景框内归一化坐标 `(normalizedX, normalizedY) ∈ [0, 1]²` 处的蓝宝石防眩镀膜不透明度：
     * - 中心 `75%` 构图区（`[0.125f, 0.875f] × [0.125f, 0.875f]`）严格返回 `0f`，数学保证零遮挡零偏色；
     * - 仅在距四边 `< spec.sheenBandWidthFraction`（`<= 0.125f`）的极外缘产生平滑掠射微光，且永不超过 `0.065f`。
     */
    fun sampleSapphireSheenAlphaAt(
        normalizedX: Float,
        normalizedY: Float,
        spec: ProBezelOpticalSpec,
    ): Float {
        if (!normalizedX.isFinite() || !normalizedY.isFinite()) return 0f
        val nx = normalizedX.coerceIn(0f, 1f)
        val ny = normalizedY.coerceIn(0f, 1f)
        val clearHalfSpan = (spec.centerClearFraction.coerceIn(CENTER_CLEAR_FRACTION, 0.96f)) * 0.5f
        val distFromCenterX = abs(nx - 0.5f)
        val distFromCenterY = abs(ny - 0.5f)
        if (distFromCenterX <= clearHalfSpan && distFromCenterY <= clearHalfSpan) {
            return 0f
        }
        val distToEdge = minOf(nx, 1f - nx, ny, 1f - ny).coerceAtLeast(0f)
        val band = spec.sheenBandWidthFraction.coerceIn(0.01f, MAX_PERIMETER_BAND_FRACTION)
        if (distToEdge >= band) return 0f
        val edgeProximity = (1f - distToEdge / band).coerceIn(0f, 1f)
        val smoothEdge = smoothstep(edgeProximity)
        return (spec.sheenMaxAlpha.coerceIn(0f, MAX_SAPPHIRE_SHEEN_ALPHA) * smoothEdge)
            .coerceIn(0f, MAX_SAPPHIRE_SHEEN_ALPHA)
    }

    /**
     * 将 Pro 胶片风格映射为极简单行大写 `tnum` 光学微印章铭文：
     * - `CLASSIC` -> `"OPTICAL RAW"`
     * - `WES` -> `"PORTRA 400"`
     * - `FUJI` -> `"CLASSIC CHROME"`
     * - `BW` -> `"TRI-X 400"`
     */
    fun formatFilmStockStampLabel(style: FilmStyle): String = when (style) {
        FilmStyle.CLASSIC -> "OPTICAL RAW"
        FilmStyle.WES -> "PORTRA 400"
        FilmStyle.FUJI -> "CLASSIC CHROME"
        FilmStyle.BW -> "TRI-X 400"
    }

    /**
     * 按胶片代码映射单行大写 `tnum` 光学微印章铭文（兼容全部 [FilmStyle] 代码与 `CINESTILL_800T` 等参考卷）。
     */
    fun formatFilmStockStampLabel(code: String?): String {
        if (code.isNullOrBlank()) return "OPTICAL RAW"
        val normalized = code.trim().uppercase(Locale.US)
        return when (normalized) {
            "CLASSIC", "RAW", "OPTICAL_RAW", "OPTICAL RAW" -> "OPTICAL RAW"
            "WES", "PORTRA", "PORTRA_400", "PORTRA 400" -> "PORTRA 400"
            "FUJI", "CLASSIC_CHROME", "CLASSIC CHROME" -> "CLASSIC CHROME"
            "B&W", "BW", "TRI-X", "TRI_X_400", "TRI-X 400", "HP5" -> "TRI-X 400"
            "CINESTILL_800T", "CINESTILL 800T", "800T" -> "CINESTILL 800T"
            else -> normalized.replace('_', ' ')
        }
    }

    /**
     * 拨动 Pro 胶片拨盘切换色系时，生成或平滑续期瞬态光学微印章状态：
     * - 若前一枚微印章仍处于 `1100ms` 可见窗口内，自动续期时间戳并保留续期起始透明度，
     *   防止连续快拨时透明度归零重启闪烁；
     * - 否则全新启动 `1100ms` 瞬态生命周期。
     */
    fun triggerFilmStockToast(
        previousState: FilmStockToastState,
        style: FilmStyle,
        nowMs: Long,
    ): FilmStockToastState = triggerFilmStockToast(
        previousState = previousState,
        stockCode = style.code,
        stockLabel = formatFilmStockStampLabel(style),
        nowMs = nowMs,
    )

    /**
     * 按自定义胶片代码与铭文触发或续期瞬态光学微印章状态。
     */
    fun triggerFilmStockToast(
        previousState: FilmStockToastState,
        stockCode: String,
        stockLabel: String = formatFilmStockStampLabel(stockCode),
        nowMs: Long,
    ): FilmStockToastState {
        val prevAlpha = computeFilmStockIndicatorAlpha(previousState, nowMs)
        val currentlyVisible = previousState.isVisible && prevAlpha > 0.01f
        return FilmStockToastState(
            stockCode = stockCode,
            stockLabel = stockLabel.ifBlank { "OPTICAL RAW" },
            triggeredAtMs = nowMs,
            generation = previousState.generation + 1,
            isVisible = true,
            isRenewed = currentlyVisible,
            renewalStartAlpha = if (currentlyVisible) {
                maxOf(prevAlpha, FILM_STOCK_RENEWAL_FLOOR_ALPHA).coerceIn(0f, 1f)
            } else {
                0f
            },
        )
    }

    /**
     * 基于 [FilmStockToastState] 与当前单调时间戳计算纯确定性光学微印章透明度（供 `graphicsLayer { alpha }` 直用）：
     * - 进场段 `0..140ms`：平滑单调上升至 `1f`（连续快拨续期态从高位平滑衔接，杜绝闪烁）；
     * - 驻留段 `140..860ms`：稳定恒为 `1f`；
     * - 收起段 `860..1100ms`：平滑单调收敛至 `0f`；
     * - 超过 `1100ms`、未触发或时钟倒流：严格返回 `0f`，绝不常驻遮挡画面。
     */
    fun computeFilmStockIndicatorAlpha(
        state: FilmStockToastState,
        nowMs: Long,
    ): Float {
        if (!state.isVisible || state.triggeredAtMs == Long.MIN_VALUE) return 0f
        val elapsedMs = nowMs - state.triggeredAtMs
        return computeFilmStockIndicatorAlpha(
            elapsedMs = elapsedMs,
            isRenewed = state.isRenewed,
            renewalStartAlpha = state.renewalStartAlpha,
        )
    }

    /**
     * 基于已流逝毫秒数 [elapsedMs] 计算确定性 `1100ms` 光学微印章缓动透明度（纯函数，支持直接曲线单调性单测）。
     */
    fun computeFilmStockIndicatorAlpha(
        elapsedMs: Long,
        isRenewed: Boolean = false,
        renewalStartAlpha: Float = 0f,
    ): Float {
        if (elapsedMs < 0L || elapsedMs >= FILM_STOCK_TOAST_DURATION_MS) return 0f

        return when {
            elapsedMs < FILM_STOCK_TOAST_ENTER_MS -> {
                val u = (elapsedMs.toFloat() / FILM_STOCK_TOAST_ENTER_MS.toFloat()).coerceIn(0f, 1f)
                val eased = smoothstep(u)
                if (isRenewed) {
                    val startAlpha = if (renewalStartAlpha.isFinite()) {
                        renewalStartAlpha.coerceIn(FILM_STOCK_RENEWAL_FLOOR_ALPHA, 1f)
                    } else {
                        FILM_STOCK_RENEWAL_FLOOR_ALPHA
                    }
                    (startAlpha + (1f - startAlpha) * eased).coerceIn(0f, 1f)
                } else {
                    eased
                }
            }
            elapsedMs <= FILM_STOCK_TOAST_HOLD_END_MS -> 1f
            else -> {
                val exitElapsed = (elapsedMs - FILM_STOCK_TOAST_HOLD_END_MS).toFloat()
                val u = (exitElapsed / FILM_STOCK_TOAST_EXIT_MS.toFloat()).coerceIn(0f, 1f)
                (1f - smoothstep(u)).coerceIn(0f, 1f)
            }
        }
    }

    /**
     * 判断当前瞬态微印章是否已完成 `1100ms` 生命周期并应收起归零。
     */
    fun isFilmStockToastExpired(
        state: FilmStockToastState,
        nowMs: Long,
    ): Boolean {
        if (!state.isVisible || state.triggeredAtMs == Long.MIN_VALUE) return true
        val elapsedMs = nowMs - state.triggeredAtMs
        return elapsedMs < 0L || elapsedMs >= FILM_STOCK_TOAST_DURATION_MS
    }

    /**
     * 胶片拨盘切换机械声景与触觉防抖判定（纯布尔便捷入口）：
     * - 严格守卫连续快拨最小防抖间隔 `>= 45ms`（[FILM_STOCK_DETENT_MIN_INTERVAL_MS]）；
     * - 礼貌尊重静音模式与系统触觉开关：
     *   - 通话中或系统关闭触觉且处于静音时返回 `false`；
     *   - 当 [requireAudibleSound] 为 `true` 且处于静音模式时严格返回 `false`。
     */
    fun shouldTriggerFilmStockDetent(
        nowMs: Long,
        lastTriggerMs: Long,
        isSilentMode: Boolean = false,
        hapticsEnabled: Boolean = true,
        isInCommunicationCall: Boolean = false,
        requireAudibleSound: Boolean = false,
        minIntervalMs: Long = FILM_STOCK_DETENT_MIN_INTERVAL_MS,
    ): Boolean {
        if (isInCommunicationCall) return false
        if (requireAudibleSound && isSilentMode) return false
        if (!hapticsEnabled && isSilentMode) return false
        val effectiveMinInterval = minIntervalMs.coerceAtLeast(FILM_STOCK_DETENT_MIN_INTERVAL_MS)
        if (lastTriggerMs != Long.MIN_VALUE && nowMs >= lastTriggerMs) {
            if ((nowMs - lastTriggerMs) < effectiveMinInterval) {
                return false
            }
        }
        return hapticsEnabled || !isSilentMode
    }

    /**
     * 结合 [AudioEnvironmentSnapshot] 解析胶片拨盘切换的完整触觉与机械声景协调决策：
     * - `< 45ms` 节流窗内同时阻断微震与声效，防止连续快拨糊震爆音；
     * - 静音 / 震动 / 免打扰 / 媒体音量为 0 时：`shouldTriggerAudio = false`、`audioGain = 0f`，
     *   同时按系统触觉设置温柔保留单次棘轮微触觉；
     * - 通话中同时静默触觉与声效。
     */
    fun resolveFilmStockDetentDecision(
        nowMs: Long,
        lastTriggerMs: Long,
        audioEnv: AudioEnvironmentSnapshot = AudioEnvironmentSnapshot(),
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        minIntervalMs: Long = FILM_STOCK_DETENT_MIN_INTERVAL_MS,
    ): FilmStockDetentDecision {
        val policy = AudioModeRespectContract.resolveTactilePolicy(audioEnv)
        return resolveFilmStockDetentDecision(
            nowMs = nowMs,
            lastTriggerMs = lastTriggerMs,
            dispatchPolicy = policy,
            renderTier = renderTier,
            minIntervalMs = minIntervalMs,
        )
    }

    /**
     * 基于已解析的 [TactileDispatchPolicy] 评估胶片拨盘切换节流与声学礼貌决策。
     */
    fun resolveFilmStockDetentDecision(
        nowMs: Long,
        lastTriggerMs: Long,
        dispatchPolicy: TactileDispatchPolicy,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        minIntervalMs: Long = FILM_STOCK_DETENT_MIN_INTERVAL_MS,
    ): FilmStockDetentDecision {
        val effectiveMinInterval = minIntervalMs.coerceAtLeast(FILM_STOCK_DETENT_MIN_INTERVAL_MS)
        val withinCooldown = lastTriggerMs != Long.MIN_VALUE &&
            nowMs >= lastTriggerMs &&
            (nowMs - lastTriggerMs) < effectiveMinInterval
        if (withinCooldown) {
            return FilmStockDetentDecision(
                shouldTriggerHaptic = false,
                shouldTriggerAudio = false,
                audioGain = 0f,
                hapticScale = 0f,
                nextLastTriggerMs = lastTriggerMs,
            )
        }

        val thermalFactor = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.90f
            CraftRenderTier.THERMAL_GUARD -> 0.78f
        }
        val triggerHaptic = dispatchPolicy.playHaptics
        val effectiveAudioGain = if (dispatchPolicy.playMechanicalSound) {
            AudioModeRespectContract.computeVelocityGainScale(
                baseGain = 0.68f * thermalFactor,
                policyGain = dispatchPolicy.soundGainMultiplier,
            )
        } else {
            0f
        }
        val triggerAudio = dispatchPolicy.playMechanicalSound && effectiveAudioGain > 0f
        val triggered = triggerHaptic || triggerAudio

        return FilmStockDetentDecision(
            shouldTriggerHaptic = triggerHaptic,
            shouldTriggerAudio = triggerAudio,
            audioGain = if (triggerAudio) effectiveAudioGain else 0f,
            hapticScale = if (triggerHaptic) (0.48f * thermalFactor).coerceIn(0.20f, 0.72f) else 0f,
            nextLastTriggerMs = if (triggered) nowMs else lastTriggerMs,
        )
    }

    private fun smoothstep(t: Float): Float {
        val u = t.coerceIn(0f, 1f)
        return (u * u * (3f - 2f * u)).coerceIn(0f, 1f)
    }

    private fun sanitizeUnitSigned(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f

    private fun sanitizeDimensionDp(value: Float, fallback: Float): Float =
        if (value.isFinite() && value > 1f) value.coerceIn(48f, 4096f) else fallback
}

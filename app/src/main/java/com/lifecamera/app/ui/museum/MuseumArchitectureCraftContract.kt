package com.lifecamera.app.ui.museum

import kotlin.math.abs

/**
 * 画廊顶部极简建筑射灯轨道与 3600K 出光口微光斑几何规格（纯 Kotlin 不可变值模型）：
 * - 定位在画廊顶部极边缘（不遮挡系统状态栏时钟与左上/右上眉标），以哑光阳极黑铝轨道细线与极克制 3600K 出光微光斑，
 *   为深炭灰微水泥展墙锚定真实当代摄影美术馆的物理光源出处；
 * - [railTopYDp]：哑光阳极黑铝轨道细线纵坐标（dp），贴近屏幕最顶边缘，远离状态栏图标与顶栏文字；
 * - [railThicknessDp]：轨道细线厚度（dp，极克制 1.1dp）；
 * - [railStartXDp] / [railEndXDp]：轨道水平起止坐标（dp），居中留白避让左上时钟与右上系统状态图标；
 * - [railAlpha]：阳极黑铝轨道细线不透明度；
 * - [apertureCenterXDp] / [apertureCenterYDp]：3600K 射灯出光口微光斑中心坐标（dp）；
 * - [apertureRadiusDp]：出光口外围柔和微芒半径（dp）；
 * - [coreRadiusDp]：出光口灯杯高光微核半径（dp）；
 * - [apertureAlpha]：3600K 出光口微光斑主透明度（极克制，严格不抢夺中央画作焦点）；
 * - [horizontalShiftDp]：耦合焦点画框横移与陀螺仪微倾角的横向微位移（dp，严格水平镜像对称）；
 * - [overlayHeightDp]：顶部建筑轨道覆盖层总高度（dp），严格受限于安全顶区之上/边缘，不侵入中央展品区；
 * - [isStaticThermalGuard]：`true` 表示处于 `THERMAL_GUARD` 静态热降级态（零每帧重算，水平微位移锁定为 `0f`）。
 */
data class TrackLampApertureSpec(
    val railTopYDp: Float,
    val railThicknessDp: Float,
    val railStartXDp: Float,
    val railEndXDp: Float,
    val railAlpha: Float,
    val apertureCenterXDp: Float,
    val apertureCenterYDp: Float,
    val apertureRadiusDp: Float,
    val coreRadiusDp: Float,
    val apertureAlpha: Float,
    val horizontalShiftDp: Float,
    val overlayHeightDp: Float,
    val isStaticThermalGuard: Boolean,
)

/**
 * 多画幅挂画光学焦心与 3D 侧卡深度投影衰减规格（纯 Kotlin 不可变值模型）：
 * - [aspectClass]：依据照片真实宽高比归类后的博物馆策展画幅档位；
 * - [focusCenterYNormalized]：轨道射灯在微水泥展墙上的黄金照度焦心归一化纵坐标（`[0.42f, 0.52f]`），
 *   使竖幅、方幅与宽幅作品均精准落在 3600K 射灯光锥中心；
 * - [focusConeSpreadScale]：轨道射灯光锥横向展宽倍率（`[0.90f, 1.18f]`），竖幅聚束、宽幅舒展；
 * - [sideCardAoAttenuation]：非焦点侧卡的贴墙 AO 接触影衰减系数（`[0.42f, 1.0f]`，焦点卡恒为 `1.0f`）；
 * - [sideCardCastAlphaAttenuation]：非焦点侧卡的柔焦投射影透明度衰减系数（`[0.48f, 1.0f]`，焦点卡恒为 `1.0f`）；
 * - [sideCardCastSpreadMultiplier]：非焦点侧卡的柔焦投射影羽化扩散倍率（`[1.0f, 1.32f]`，退远侧卡更柔和散开）。
 */
data class GalleryWallSpotlightFocusSpec(
    val aspectClass: CuratedAspectClass,
    val focusCenterYNormalized: Float,
    val focusConeSpreadScale: Float,
    val sideCardAoAttenuation: Float,
    val sideCardCastAlphaAttenuation: Float,
    val sideCardCastSpreadMultiplier: Float,
)

/**
 * 美术馆展墙物理建筑工艺精雕契约（第 70 轮 · 里程碑 7）：
 * - 纯 Kotlin 零 Android / Compose 运行时依赖，100% 支持 JVM 独立单元测试；
 * - 统一驱动三项当代摄影美术馆建筑级物理工艺：
 *   1. `computeTrackLampApertureSpec`：画廊顶部极边缘哑光阳极黑铝轨道细线与 3600K 射灯出光口微光斑；
 *   2. `computeGalleryWallSpotlightFocus`：多画幅（`1:1` / `3:4` / `4:3` / `16:9` 等）挂画黄金照度焦心与 3D 侧卡深度投影衰减；
 *   3. `computeDetailWallContinuityAlpha`：首页微水泥展墙 ↔ 杂志风展品详情页的光影连贯承接系数（零突兀亮度跳变）；
 * - 全面防御 `NaN` / `Infinity` 与极端屏宽输入，在 `THERMAL_GUARD` 热降级档位自动静态化，零每帧额外开销。
 */
object MuseumArchitectureCraftContract {

    /** 哑光阳极黑铝轨道细线与 3600K 出光口微光斑物理边界常量。 */
    const val RAIL_TOP_EDGE_Y_DP: Float = 1.5f
    const val RAIL_THICKNESS_DP: Float = 1.15f
    const val RAIL_ALPHA: Float = 0.52f
    const val MIN_CANVAS_WIDTH_DP: Float = 240f
    const val MAX_CANVAS_WIDTH_DP: Float = 1440f
    const val MIN_RAIL_WIDTH_DP: Float = 112f
    const val MAX_RAIL_WIDTH_DP: Float = 340f
    const val MAX_APERTURE_SHIFT_DP: Float = 10.5f
    const val MIN_APERTURE_RADIUS_DP: Float = 18f
    const val MAX_APERTURE_RADIUS_DP: Float = 28f
    const val MIN_CORE_RADIUS_DP: Float = 4.2f
    const val MAX_CORE_RADIUS_DP: Float = 6.4f
    const val MIN_APERTURE_ALPHA: Float = 0.08f
    const val MAX_APERTURE_ALPHA: Float = 0.16f
    const val DEFAULT_STATIC_APERTURE_ALPHA: Float = 0.115f

    /** 多画幅挂画光学焦心与光锥展宽安全钳位范围。 */
    const val MIN_FOCUS_CENTER_Y: Float = 0.42f
    const val MAX_FOCUS_CENTER_Y: Float = 0.52f
    const val DEFAULT_FOCUS_CENTER_Y: Float = 0.46f
    const val MIN_FOCUS_SPREAD_SCALE: Float = 0.90f
    const val MAX_FOCUS_SPREAD_SCALE: Float = 1.18f

    /** 3D 卡组非焦点侧卡深度投影物理衰减边界。 */
    const val MIN_SIDE_CARD_AO_ATTENUATION: Float = 0.42f
    const val MIN_SIDE_CARD_CAST_ALPHA_ATTENUATION: Float = 0.48f
    const val MAX_SIDE_CARD_CAST_SPREAD_MULTIPLIER: Float = 1.32f
    const val MAX_EFFECTIVE_SLOT_DISTANCE: Float = 2.0f

    /** 首页 ↔ 杂志详情页展墙光影连贯性安全区间。 */
    const val MIN_DETAIL_WALL_CONTINUITY_ALPHA: Float = 0.38f
    const val MAX_DETAIL_WALL_CONTINUITY_ALPHA: Float = 0.98f
    const val BASE_DETAIL_WALL_CONTINUITY_ALPHA: Float = 0.88f

    /** 3600K 暖白博物馆射灯出光口高显色 ARGB 色值。 */
    const val TRACK_RAIL_ANODIZED_ARGB: Int = 0xFF0A0B0D.toInt()
    const val TRACK_RAIL_EDGE_SHEEN_ARGB: Int = 0xFF282A30.toInt()
    const val TRACK_LAMP_3600K_CORE_ARGB: Int = 0xFFFFF0D8.toInt()
    const val TRACK_LAMP_3600K_HALO_ARGB: Int = 0xFFEAD4B4.toInt()

    /**
     * 计算画廊顶部极边缘极简建筑射灯轨道与 3600K 出光口微光斑参数：
     * - 轨道严格居中缩进于画布中央建筑带，避让状态栏左上时钟、右上电量/信号图标与顶栏标题眉标；
     * - [enableDynamicLight] 为 `false`（`THERMAL_GUARD` 热降级）时自动静态化，`horizontalShiftDp` 锁定为 `0f`，
     *   [TrackLampApertureSpec.isStaticThermalGuard] 返回 `true`；
     * - 防御 `NaN` / `Infinity`、负值与极端窄/宽屏输入；动态态水平微位移严格镜像对称。
     */
    fun computeTrackLampApertureSpec(
        topSafeInsetDp: Float,
        canvasWidthDp: Float,
        swipeOffset: Float = 0f,
        gyroTiltX: Float = 0f,
        enableDynamicLight: Boolean = true,
    ): TrackLampApertureSpec {
        val safeTopInset = if (topSafeInsetDp.isFinite()) {
            topSafeInsetDp.coerceIn(0f, 88f)
        } else {
            24f
        }
        val safeCanvasWidth = if (canvasWidthDp.isFinite() && canvasWidthDp > 0f) {
            canvasWidthDp.coerceIn(MIN_CANVAS_WIDTH_DP, MAX_CANVAS_WIDTH_DP)
        } else {
            390f
        }

        // 哑光阳极黑铝轨道细线居中落于顶部极边缘，左右预留足够净空避让状态栏时钟与右上图标
        val railWidth = (safeCanvasWidth * 0.54f).coerceIn(MIN_RAIL_WIDTH_DP, MAX_RAIL_WIDTH_DP)
        val halfCanvas = safeCanvasWidth * 0.5f
        val railStartX = (halfCanvas - railWidth * 0.5f).coerceAtLeast(24f)
        val railEndX = (halfCanvas + railWidth * 0.5f).coerceAtMost(safeCanvasWidth - 24f)

        val widthScale = ((safeCanvasWidth - MIN_CANVAS_WIDTH_DP) / (520f - MIN_CANVAS_WIDTH_DP))
            .coerceIn(0f, 1f)
        val baseApertureRadius = (MIN_APERTURE_RADIUS_DP + widthScale * (MAX_APERTURE_RADIUS_DP - MIN_APERTURE_RADIUS_DP))
            .coerceIn(MIN_APERTURE_RADIUS_DP, MAX_APERTURE_RADIUS_DP)
        val coreRadius = (MIN_CORE_RADIUS_DP + widthScale * (MAX_CORE_RADIUS_DP - MIN_CORE_RADIUS_DP))
            .coerceIn(MIN_CORE_RADIUS_DP, MAX_CORE_RADIUS_DP)
        val apertureCenterY = RAIL_TOP_EDGE_Y_DP + 1.5f
        val overlayHeight = (safeTopInset + baseApertureRadius * 0.65f).coerceIn(28f, 96f)

        if (!enableDynamicLight) {
            return TrackLampApertureSpec(
                railTopYDp = RAIL_TOP_EDGE_Y_DP,
                railThicknessDp = RAIL_THICKNESS_DP,
                railStartXDp = railStartX,
                railEndXDp = railEndX,
                railAlpha = RAIL_ALPHA,
                apertureCenterXDp = halfCanvas,
                apertureCenterYDp = apertureCenterY,
                apertureRadiusDp = baseApertureRadius,
                coreRadiusDp = coreRadius,
                apertureAlpha = DEFAULT_STATIC_APERTURE_ALPHA,
                horizontalShiftDp = 0f,
                overlayHeightDp = overlayHeight,
                isStaticThermalGuard = true,
            )
        }

        val safeSwipe = sanitizeUnit(swipeOffset)
        val safeTiltX = sanitizeUnit(gyroTiltX)

        // 水平微位移严格镜像对称：与展墙射灯光锥摆动同向耦合，保持极克制物理偏移
        val rawShift = (safeTiltX * 6.2f - safeSwipe * 5.8f)
            .coerceIn(-MAX_APERTURE_SHIFT_DP, MAX_APERTURE_SHIFT_DP)
        val maxBoundShift = ((railEndX - railStartX) * 0.22f).coerceAtMost(MAX_APERTURE_SHIFT_DP)
        val clampedShift = rawShift.coerceIn(-maxBoundShift, maxBoundShift)
        val motionIntensity = (abs(safeTiltX) * 0.5f + abs(safeSwipe) * 0.5f).coerceIn(0f, 1f)
        val apertureAlpha = (DEFAULT_STATIC_APERTURE_ALPHA + motionIntensity * 0.025f)
            .coerceIn(MIN_APERTURE_ALPHA, MAX_APERTURE_ALPHA)

        return TrackLampApertureSpec(
            railTopYDp = RAIL_TOP_EDGE_Y_DP,
            railThicknessDp = RAIL_THICKNESS_DP,
            railStartXDp = railStartX,
            railEndXDp = railEndX,
            railAlpha = RAIL_ALPHA,
            apertureCenterXDp = halfCanvas + clampedShift,
            apertureCenterYDp = apertureCenterY,
            apertureRadiusDp = baseApertureRadius,
            coreRadiusDp = coreRadius,
            apertureAlpha = apertureAlpha,
            horizontalShiftDp = clampedShift,
            overlayHeightDp = overlayHeight,
            isStaticThermalGuard = false,
        )
    }

    /**
     * 根据焦点照片实际画幅比例（`1:1` / `3:4` / `4:3` / `16:9` / `9:16`）与 3D 卡组景深槽位距离（`|slotOffset|`），
     * 计算微水泥展墙轨道射灯的黄金照度焦心纵向偏移与非焦点侧卡的物理阴影柔和扩散/AO 衰减系数：
     * - 竖幅作品画面纵向修长，焦心略上抬以承托高画幅重心，光锥更聚束；
     * - 方幅作品居中平衡；
     * - 横幅与 16:9 宽幅作品重心略下沉、光锥横向舒展，确保整幅宽画均完整浸润在 3600K 射灯光锥黄金中心；
     * - 非焦点侧卡（`|slotOffset| > 0`）随退远距离单调平滑衰减贴墙 AO 与投射影不透明度，同时柔和扩大投射影羽化范围。
     */
    fun computeGalleryWallSpotlightFocus(
        photoAspectRatio: Float,
        slotOffset: Float = 0f,
    ): GalleryWallSpotlightFocusSpec {
        val safeAspect = if (photoAspectRatio.isFinite() && photoAspectRatio > 0f) {
            photoAspectRatio
        } else {
            MuseumFrameAspectContract.DEFAULT_FALLBACK_ASPECT
        }
        val aspectClass = MuseumFrameAspectContract.classifyAspectRatio(safeAspect)

        val focusCenterY = when (aspectClass) {
            CuratedAspectClass.PORTRAIT_TALL -> 0.448f
            CuratedAspectClass.PORTRAIT_3_4 -> 0.458f
            CuratedAspectClass.SQUARE_1_1 -> 0.470f
            CuratedAspectClass.LANDSCAPE_4_3 -> 0.482f
            CuratedAspectClass.LANDSCAPE_WIDE -> 0.492f
        }.coerceIn(MIN_FOCUS_CENTER_Y, MAX_FOCUS_CENTER_Y)

        val focusSpreadScale = when (aspectClass) {
            CuratedAspectClass.PORTRAIT_TALL -> 0.92f
            CuratedAspectClass.PORTRAIT_3_4 -> 0.96f
            CuratedAspectClass.SQUARE_1_1 -> 1.00f
            CuratedAspectClass.LANDSCAPE_4_3 -> 1.08f
            CuratedAspectClass.LANDSCAPE_WIDE -> 1.15f
        }.coerceIn(MIN_FOCUS_SPREAD_SCALE, MAX_FOCUS_SPREAD_SCALE)

        val safeSlotDist = if (slotOffset.isFinite()) {
            abs(slotOffset).coerceIn(0f, MAX_EFFECTIVE_SLOT_DISTANCE)
        } else {
            0f
        }
        val normalizedDepth = (safeSlotDist / MAX_EFFECTIVE_SLOT_DISTANCE).coerceIn(0f, 1f)
        // 平滑二次缓出深度曲线：|slotOffset|=0 恒为焦点原值，退至 ±1/±2 槽位时阴影自然柔和消散
        val depthEase = normalizedDepth * (1.35f - 0.35f * normalizedDepth)

        val aoAttenuation = (1f - depthEase * (1f - MIN_SIDE_CARD_AO_ATTENUATION))
            .coerceIn(MIN_SIDE_CARD_AO_ATTENUATION, 1f)
        val castAlphaAttenuation = (1f - depthEase * (1f - MIN_SIDE_CARD_CAST_ALPHA_ATTENUATION))
            .coerceIn(MIN_SIDE_CARD_CAST_ALPHA_ATTENUATION, 1f)
        val castSpreadMultiplier = (1f + depthEase * (MAX_SIDE_CARD_CAST_SPREAD_MULTIPLIER - 1f))
            .coerceIn(1f, MAX_SIDE_CARD_CAST_SPREAD_MULTIPLIER)

        return GalleryWallSpotlightFocusSpec(
            aspectClass = aspectClass,
            focusCenterYNormalized = focusCenterY,
            focusConeSpreadScale = focusSpreadScale,
            sideCardAoAttenuation = aoAttenuation,
            sideCardCastAlphaAttenuation = castAlphaAttenuation,
            sideCardCastSpreadMultiplier = castSpreadMultiplier,
        )
    }

    /**
     * 计算首页微水泥展墙 ↔ 杂志风展品详情页的光影连贯承接系数（`[0.38f, 0.98f]`）：
     * - 刚进入详情页（`curatorialRetreat = 0f, pullDismissProgress = 0f, isEditing = false`）时保持温润高连贯度
     *   （`0.88f`），确保微水泥肌理与 3600K 顶灯柔和承接、零突兀亮度跳变；
     * - 随双指放大检视（`curatorialRetreat -> 1f`）或原地编辑状态平滑压暗展墙，凸显画作与排印；
     * - 随顶部下拉退回画廊（`pullDismissProgress -> 1f`）平滑回升趋近首页原貌，形成双向无断层物理过渡。
     */
    fun computeDetailWallContinuityAlpha(
        curatorialRetreat: Float = 0f,
        pullDismissProgress: Float = 0f,
        isEditing: Boolean = false,
    ): Float {
        val safeRetreat = sanitizeZeroToOne(curatorialRetreat)
        val safePullDismiss = sanitizeZeroToOne(pullDismissProgress)
        val editAttenuation = if (isEditing) 0.10f else 0f

        val baseContinuity = BASE_DETAIL_WALL_CONTINUITY_ALPHA - editAttenuation
        val retreated = baseContinuity - safeRetreat * 0.44f
        val restoredTowardGallery = retreated + safePullDismiss * (MAX_DETAIL_WALL_CONTINUITY_ALPHA - retreated) * 0.68f
        return restoredTowardGallery.coerceIn(
            MIN_DETAIL_WALL_CONTINUITY_ALPHA,
            MAX_DETAIL_WALL_CONTINUITY_ALPHA,
        )
    }

    /**
     * 由详情页展墙光影连贯系数派生微水泥着色器 `dimAmount`（`[0.06f, 0.54f]`），杜绝首页→详情页突兀暗场跳变。
     */
    fun computeDetailWallDimAmount(continuityAlpha: Float): Float {
        val safeContinuity = if (continuityAlpha.isFinite()) {
            continuityAlpha.coerceIn(MIN_DETAIL_WALL_CONTINUITY_ALPHA, MAX_DETAIL_WALL_CONTINUITY_ALPHA)
        } else {
            BASE_DETAIL_WALL_CONTINUITY_ALPHA
        }
        return ((1f - safeContinuity) * 0.72f + 0.08f).coerceIn(0.06f, 0.54f)
    }

    /**
     * 由详情页展墙光影连贯系数派生微水泥着色器 3600K 顶灯强度（`[0.52f, 1.0f]`）。
     */
    fun computeDetailSpotlightIntensity(continuityAlpha: Float): Float {
        val safeContinuity = if (continuityAlpha.isFinite()) {
            continuityAlpha.coerceIn(MIN_DETAIL_WALL_CONTINUITY_ALPHA, MAX_DETAIL_WALL_CONTINUITY_ALPHA)
        } else {
            BASE_DETAIL_WALL_CONTINUITY_ALPHA
        }
        return (0.48f + safeContinuity * 0.50f).coerceIn(0.52f, 1.0f)
    }

    private fun sanitizeUnit(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f

    private fun sanitizeZeroToOne(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
}

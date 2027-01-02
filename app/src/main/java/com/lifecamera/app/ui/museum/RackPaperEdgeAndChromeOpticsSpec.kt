package com.lifecamera.app.ui.museum

import kotlin.math.abs
import kotlin.math.sin

/**
 * 镀铬金属丝双频柱面各向异性掠射高光参数（不可变纯数据模型）：
 * - 核心锐白掠射丝光（`#FFFDF9`）：沿柱面迎光脊线呈现纤细锐利镜面反光；
 * - 背侧暖金环境反光（`#F2D8AC`）：承接暖阳墙与奶油白明信片的次级环境漫反射；
 * - 受 R117 [RackThermalRenderBudget] 门控，高热态自动温和收敛，保证常态精致、发热态稳帧。
 */
data class ChromeDualFrequencyHighlightSpec(
    val enableWarmAmbientBounce: Boolean,
    val sharpCoreAlpha: Float,
    val sharpCoreWidthScale: Float,
    val warmAmbientAlpha: Float,
    val warmAmbientWidthScale: Float,
    val warmAmbientShiftScale: Float,
)

/**
 * 3D 明信片书架投射到暖阳背景墙的柔和漫反射方向落影参数（不可变纯数据模型）：
 * - 顺左上 `38°` 午后斜阳主光方向朝右下方投射极克制暖褐漫反射软影（`#4A3826`）；
 * - 随书架偏航角 `sin(yaw)` 产生极其克制的呼吸微移（`±3.0.dp`），增强真实立体落墙锚定感；
 * - 受 R117 [RackThermalRenderBudget] 门控：`FULL` 全开三段软影，`MODERATE_TRIMMED` 温和收敛单层，`SEVERE_GUARD` 关闭。
 */
data class RackWallCastShadowSpec(
    val enabled: Boolean,
    val enableLayeredSoftWash: Boolean,
    val offsetXDp: Float,
    val offsetYDp: Float,
    val poleShadowAlpha: Float,
    val rackBodyWashAlpha: Float,
    val baseGroundShadowAlpha: Float,
)

/**
 * R125/130 3D 明信片书架「白底小角度 350gsm 厚边对比度校准 + 镀铬双频柱面高光 + 暖阳墙柔和落影」纯 Kotlin 光学契约
 * （零 Android 框架依赖，全量支持 JVM 单元测试与 Compose 绘制相位零重组延迟读取）：
 *
 * 1. **白底/高明度照片 `0°..18°` 小角度 350gsm 厚边光学**：
 *    - 通过 C1 连续 Hermite smoothstep 在 `|yaw| ∈ [0°, 32°]` 区间计算小角度增强权重：
 *      `0°` 满额 `1.0f`、`18°` 仍保留约 `0.41f` 强化、`>= 32°` 平滑归零（大角度自然露出完整 3.2~4.2dp 三层牛皮切面）；
 *    - 同步柔和提升顶缘双棱后棱与纤维中带、背面/中层牛皮纸芯暖褐加深、以及右/底外棱微接触影对比度，
 *      确保高明度/纯白底明信片在 0° 正视与 18° 斜视下均可清晰感知 350gsm 实体厚卡纸质感而不脏黑。
 * 2. **镀铬金属丝双频柱面高光与拐角珠光**：
 *    - 强化迎光核心锐白丝光（`#FFFDF9`）与背侧暖金环境反光（`#F2D8AC`），并在托篮拐角焊点叠加暖金柔环。
 * 3. **暖阳墙柔和方向落影**：
 *    - 在书架后方背景层绘制极克制暖褐午后斜阳软影（`#4A3826`），100% 受 R117 `RackThermalRenderBudget` 门控。
 */
object RackPaperEdgeAndChromeOpticsSpec {

    // ── 1. 白底/小角度 350gsm 厚边光学常量 ──
    /** 真机实测重点校准的小角度参考阈值（18°）。 */
    const val SMALL_ANGLE_REFERENCE_DEG: Float = 18f

    /** 小角度厚边对比度增强平滑归零截止角（32°，在 0°..32° 间 C1 连续无阶跃过渡）。 */
    const val SMALL_ANGLE_FALLOFF_END_DEG: Float = 32f

    /** 顶缘 2.6dp 双棱切面后棱暖褐卡纸色（#8B7357）与透明度区间（大角 0.70f -> 0° 0.92f）。 */
    const val TOP_BACK_RIDGE_COLOR_ARGB: Long = 0xFF8B7357L
    const val TOP_BACK_RIDGE_BASE_ALPHA: Float = 0.70f
    const val TOP_BACK_RIDGE_SMALL_ANGLE_BOOST: Float = 0.22f

    /** 顶缘纤维中带暖牛皮色（#B8A186）与透明度区间（大角 0.45f -> 0° 0.74f）。 */
    const val TOP_MID_TONE_COLOR_ARGB: Long = 0xFFB8A186L
    const val TOP_MID_TONE_BASE_ALPHA: Float = 0.45f
    const val TOP_MID_TONE_SMALL_ANGLE_BOOST: Float = 0.29f

    /** 三层侧缘牛皮纸芯小角度暖褐加深色（#6E563B，暖牛皮不脏黑）与峰值透明度（0° 为 0.28f）。 */
    const val KRAFT_CORE_DEEPEN_COLOR_ARGB: Long = 0xFF6E563BL
    const val KRAFT_CORE_DEEPEN_MAX_ALPHA: Float = 0.28f

    /** 正面卡片右缘/底缘微接触影色（#3D2B1A）、厚度（1.6.dp）与透明度区间（0.08f -> 0.24f）。 */
    const val PAPER_EDGE_MICRO_SHADOW_COLOR_ARGB: Long = 0xFF3D2B1AL
    const val PAPER_EDGE_MICRO_SHADOW_WIDTH_DP: Float = 1.6f
    const val PAPER_EDGE_MICRO_SHADOW_BASE_ALPHA: Float = 0.08f
    const val PAPER_EDGE_MICRO_SHADOW_SMALL_ANGLE_BOOST: Float = 0.16f

    /** 正面卡片右/底外沿极细暖褐分割线色（#7A634A）、线宽（0.7.dp）与透明度区间（0.10f -> 0.28f）。 */
    const val PAPER_EDGE_OUTER_RIM_COLOR_ARGB: Long = 0xFF7A634AL
    const val PAPER_EDGE_OUTER_RIM_STROKE_DP: Float = 0.7f
    const val PAPER_EDGE_OUTER_RIM_BASE_ALPHA: Float = 0.10f
    const val PAPER_EDGE_OUTER_RIM_SMALL_ANGLE_BOOST: Float = 0.18f

    // ── 2. 镀铬金属丝双频柱面高光与拐角暖金反光常量 ──
    /** 镀铬柱面核心锐白掠射丝光色（#FFFDF9）。 */
    const val CHROME_SHARP_CORE_COLOR_ARGB: Long = 0xFFFFFDF9L

    /** 镀铬柱面背侧暖金环境反光色（#F2D8AC，呼应暖阳墙与奶油白纸面漫反射）。 */
    const val CHROME_WARM_AMBIENT_COLOR_ARGB: Long = 0xFFF2D8ACL

    /** 镀铬托篮拐角焊点暖金外环反光峰值透明度倍率（受 `enableBasketWeldGlints` 门控）。 */
    const val CORNER_WELD_WARM_RIM_ALPHA_SCALE: Float = 0.42f

    // ── 3. 暖阳背景墙午后斜阳柔和漫反射方向落影常量 ──
    /** 暖阳墙柔和落影暖褐主色（#4A3826，拒绝冷灰/脏黑）。 */
    const val WALL_CAST_SHADOW_COLOR_ARGB: Long = 0xFF4A3826L
    const val WALL_SHADOW_BASE_OFFSET_X_DP: Float = 18f
    const val WALL_SHADOW_BASE_OFFSET_Y_DP: Float = 14f
    const val WALL_SHADOW_YAW_SWAY_X_DP: Float = 3.0f
    const val WALL_SHADOW_FULL_POLE_ALPHA: Float = 0.075f
    const val WALL_SHADOW_FULL_BODY_ALPHA: Float = 0.068f
    const val WALL_SHADOW_FULL_BASE_ALPHA: Float = 0.095f
    const val WALL_SHADOW_MODERATE_ATTENUATION: Float = 0.55f

    /**
     * 计算小角度 350gsm 厚边对比度增强权重（`[0f, 1f]`）：
     * - `|yaw| == 0°` 返回 `1.0f`；
     * - `|yaw| == 18°` 返回约 `0.409f`（保证小角度斜视下白底明信片厚边依旧清晰立体）；
     * - `|yaw| >= 32°` 平滑归零至 `0.0f`（大角度由完整 3.2~4.2dp 三层切面自然主导）；
     * - 采用 Hermite smoothstep，全角域 C1 连续、零阶跃跳变；非有限值安全返回 `0f`。
     */
    fun computeSmallAngleBoostWeight(yawDeg: Float): Float {
        if (!yawDeg.isFinite()) return 0f
        val absYaw = abs(yawDeg)
        if (absYaw >= SMALL_ANGLE_FALLOFF_END_DEG) return 0f
        val t = (absYaw / SMALL_ANGLE_FALLOFF_END_DEG).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        return (1f - smooth).coerceIn(0f, 1f)
    }

    /**
     * 计算 350gsm 顶缘 2.6dp 双棱切面后棱暖褐线透明度（`0.70f..0.92f`）。
     */
    fun computePaperEdgeTopBackRidgeAlpha(yawDeg: Float): Float {
        val boost = computeSmallAngleBoostWeight(yawDeg)
        return (TOP_BACK_RIDGE_BASE_ALPHA + TOP_BACK_RIDGE_SMALL_ANGLE_BOOST * boost)
            .coerceIn(TOP_BACK_RIDGE_BASE_ALPHA, 0.96f)
    }

    /**
     * 计算 350gsm 顶缘纤维中带暖牛皮透明度（`0.45f..0.74f`）。
     */
    fun computePaperEdgeTopMidToneAlpha(yawDeg: Float): Float {
        val boost = computeSmallAngleBoostWeight(yawDeg)
        return (TOP_MID_TONE_BASE_ALPHA + TOP_MID_TONE_SMALL_ANGLE_BOOST * boost)
            .coerceIn(TOP_MID_TONE_BASE_ALPHA, 0.85f)
    }

    /**
     * 计算三层 350gsm 侧/底牛皮纸芯小角度暖褐加深叠加透明度（`0.0f..0.28f`）：
     * - `layerFactor` 对应 `1.00f`（背面牛皮层）、`0.75f`（中层纸芯）、`0.20f`（外层暖棉纸，保持象牙白通透不压暗）；
     * - 非有限值安全回退为 `0f`。
     */
    fun computePaperEdgeKraftCoreDeepenAlpha(
        yawDeg: Float,
        layerFactor: Float = 1.0f,
    ): Float {
        if (!yawDeg.isFinite() || !layerFactor.isFinite()) return 0f
        if (layerFactor <= 0.30f) return 0f
        val boost = computeSmallAngleBoostWeight(yawDeg)
        val plyScale = ((layerFactor - 0.30f) / 0.70f).coerceIn(0f, 1f)
        return (KRAFT_CORE_DEEPEN_MAX_ALPHA * boost * plyScale).coerceIn(0f, KRAFT_CORE_DEEPEN_MAX_ALPHA)
    }

    /**
     * 计算正面卡片右/底缘微接触影透明度（受 R117 `enableSecondaryCardMicroShadows` 门控）：
     * - 高热降载关闭次级微影时安全返回 `0f`；
     * - 常态下随 `yaw` 在 `0.08f..0.24f` 平滑过渡，白底照片在 0°/18° 下与厚纸芯层次清晰分离。
     */
    fun computePaperEdgeMicroContactShadowAlpha(
        yawDeg: Float,
        thermalBudget: RackThermalRenderBudget = RackThermalPerformanceContract.FULL_BUDGET,
    ): Float {
        if (!thermalBudget.enableSecondaryCardMicroShadows) return 0f
        val boost = computeSmallAngleBoostWeight(yawDeg)
        return (PAPER_EDGE_MICRO_SHADOW_BASE_ALPHA + PAPER_EDGE_MICRO_SHADOW_SMALL_ANGLE_BOOST * boost)
            .coerceIn(0f, 0.30f)
    }

    /**
     * 计算正面卡片右/底外沿极细暖褐分割线透明度（`0.10f..0.28f`），防止纯白底明信片与暖阳墙融边。
     */
    fun computePaperEdgeOuterRimAlpha(yawDeg: Float): Float {
        val boost = computeSmallAngleBoostWeight(yawDeg)
        return (PAPER_EDGE_OUTER_RIM_BASE_ALPHA + PAPER_EDGE_OUTER_RIM_SMALL_ANGLE_BOOST * boost)
            .coerceIn(PAPER_EDGE_OUTER_RIM_BASE_ALPHA, 0.34f)
    }

    /**
     * 计算镀铬金属丝双频柱面高光参数（核心锐白丝光 + 背侧暖金环境反光），严格受 R117 热预算门控。
     */
    fun computeChromeDualFrequencyHighlight(
        lightDot: Float,
        depthAlpha: Float,
        thermalBudget: RackThermalRenderBudget = RackThermalPerformanceContract.FULL_BUDGET,
    ): ChromeDualFrequencyHighlightSpec {
        val safeLightDot = if (lightDot.isFinite()) lightDot.coerceIn(0f, 1f) else 0.5f
        val safeDepth = if (depthAlpha.isFinite()) depthAlpha.coerceIn(0f, 1f) else 1f
        if (!thermalBudget.enableDynamicChromeSpecularSweep) {
            return ChromeDualFrequencyHighlightSpec(
                enableWarmAmbientBounce = false,
                sharpCoreAlpha = ((0.52f + 0.24f * safeLightDot) * safeDepth).coerceIn(0f, 1f),
                sharpCoreWidthScale = 0.28f,
                warmAmbientAlpha = 0f,
                warmAmbientWidthScale = 0f,
                warmAmbientShiftScale = 0f,
            )
        }
        val warmScale = when (thermalBudget.tier) {
            RackThermalRenderTier.FULL -> 1.0f
            RackThermalRenderTier.MODERATE_TRIMMED -> 0.55f
            RackThermalRenderTier.SEVERE_GUARD -> 0f
        }
        val sharpCoreAlpha = ((0.76f + 0.24f * safeLightDot) * safeDepth).coerceIn(0f, 1f)
        val warmAmbientAlpha = ((0.22f + 0.16f * (1f - safeLightDot)) * safeDepth * warmScale).coerceIn(0f, 0.45f)
        return ChromeDualFrequencyHighlightSpec(
            enableWarmAmbientBounce = warmAmbientAlpha > 0.01f,
            sharpCoreAlpha = sharpCoreAlpha,
            sharpCoreWidthScale = 0.26f,
            warmAmbientAlpha = warmAmbientAlpha,
            warmAmbientWidthScale = 0.40f,
            warmAmbientShiftScale = 0.34f,
        )
    }

    /**
     * 计算镀铬托篮拐角焊点暖金外环反光透明度（受 R117 `enableBasketWeldGlints` 门控）。
     */
    fun computeCornerWeldWarmGoldRimAlpha(
        glintAlpha: Float,
        thermalBudget: RackThermalRenderBudget = RackThermalPerformanceContract.FULL_BUDGET,
    ): Float {
        if (!thermalBudget.enableBasketWeldGlints || !glintAlpha.isFinite() || glintAlpha <= 0f) return 0f
        return (glintAlpha * CORNER_WELD_WARM_RIM_ALPHA_SCALE).coerceIn(0f, 0.42f)
    }

    /**
     * 计算书架投射到暖阳背景墙的午后斜阳柔和漫反射方向落影参数，严格受 R117 热预算门控：
     * - `FULL`：开启中轴软影 + 托篮层漫反射洗影 + 底座柔影；
     * - `MODERATE_TRIMMED`：温和衰减至 `0.55x` 并收敛多层叠加；
     * - `SEVERE_GUARD`：完全关闭落墙软影（`enabled = false`，零填充率开销）。
     */
    fun computeWallCastShadowSpec(
        yawDegrees: Float,
        thermalBudget: RackThermalRenderBudget = RackThermalPerformanceContract.FULL_BUDGET,
    ): RackWallCastShadowSpec {
        if (thermalBudget.tier == RackThermalRenderTier.SEVERE_GUARD || !thermalBudget.enableSecondaryAmbientShading) {
            return RackWallCastShadowSpec(
                enabled = false,
                enableLayeredSoftWash = false,
                offsetXDp = WALL_SHADOW_BASE_OFFSET_X_DP,
                offsetYDp = WALL_SHADOW_BASE_OFFSET_Y_DP,
                poleShadowAlpha = 0f,
                rackBodyWashAlpha = 0f,
                baseGroundShadowAlpha = 0f,
            )
        }
        val safeYaw = if (yawDegrees.isFinite()) yawDegrees else 0f
        val swayX = sin(Math.toRadians(safeYaw.toDouble())).toFloat() * WALL_SHADOW_YAW_SWAY_X_DP
        val offsetX = WALL_SHADOW_BASE_OFFSET_X_DP + swayX
        val scale = when (thermalBudget.tier) {
            RackThermalRenderTier.FULL -> 1.0f
            RackThermalRenderTier.MODERATE_TRIMMED -> WALL_SHADOW_MODERATE_ATTENUATION
            RackThermalRenderTier.SEVERE_GUARD -> 0f
        }
        return RackWallCastShadowSpec(
            enabled = scale > 0f,
            enableLayeredSoftWash = thermalBudget.tier == RackThermalRenderTier.FULL,
            offsetXDp = offsetX,
            offsetYDp = WALL_SHADOW_BASE_OFFSET_Y_DP,
            poleShadowAlpha = (WALL_SHADOW_FULL_POLE_ALPHA * scale).coerceIn(0f, 0.12f),
            rackBodyWashAlpha = (WALL_SHADOW_FULL_BODY_ALPHA * scale).coerceIn(0f, 0.12f),
            baseGroundShadowAlpha = (WALL_SHADOW_FULL_BASE_ALPHA * scale).coerceIn(0f, 0.15f),
        )
    }
}

package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.PhotoRarity
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tanh

/**
 * 单个稀有度档位对应的画廊艺术相纸掠射光泽静态配置（不可变纯 Kotlin 数据模型）：
 * - 常规档位呈现柔和象牙相纸微光，高稀有度/典藏档位渐进过渡至银盐珠光与暖香槟金斜向掠射带；
 * - 严格遵守 `maxPrimaryAlpha + maxSecondaryAlpha <= MAX_PEAK_ALPHA (0.16f)`，绝不刺眼、绝不偏色、绝不遮挡原图主体。
 */
data class RarityPaperSheenProfile(
    val rarity: PhotoRarity,
    /** 主掠射光泽带峰值透明度（全特效 `FULL` 满倾角下）。 */
    val maxPrimaryAlpha: Float,
    /** 伴生微光斜带峰值透明度（低阶为 `0f`，高阶提供柔和双色银盐/暖金过渡）。 */
    val maxSecondaryAlpha: Float,
    /** 主掠射核心色温（ARGB）。 */
    val primaryColorArgb: Long,
    /** 掠射带前缘柔和色温（ARGB）。 */
    val leadingEdgeColorArgb: Long,
    /** 掠射带尾缘柔和色温（ARGB）。 */
    val trailingEdgeColorArgb: Long,
    /** 伴生细微光带色温（ARGB）。 */
    val secondaryColorArgb: Long,
    /** 光泽带相对卡片对角线的宽度比例。 */
    val bandWidthFraction: Float,
    /** 伴生微光带相对主带的法向偏移比例。 */
    val secondaryOffsetFraction: Float,
) {
    /** 该档位在全特效满倾角下的理论叠加最大峰值透明度（严格 `<= 0.16f`）。 */
    val maxCombinedPeakAlpha: Float
        get() = (maxPrimaryAlpha + maxSecondaryAlpha).coerceIn(0f, RarityGyroSheenContract.MAX_PEAK_ALPHA)
}

/**
 * 单帧 3D 书架正面明信片相纸陀螺仪掠射光泽绘制快照（零 Android 框架依赖，供绘制相位零重组消费）。
 */
data class RarityGyroSheenFrame(
    val enabled: Boolean,
    val rarity: PhotoRarity,
    val peakAlpha: Float,
    val secondaryAlpha: Float,
    val bandCenterX: Float,
    val bandCenterY: Float,
    val bandWidthFraction: Float,
    val secondaryOffsetFraction: Float,
    val incidenceAngleDeg: Float,
    val primaryColorArgb: Long,
    val leadingEdgeColorArgb: Long,
    val trailingEdgeColorArgb: Long,
    val secondaryColorArgb: Long,
) {
    /** 主带与伴生带叠加后的最大理论峰值透明度（严格封顶 `<= 0.16f`）。 */
    val combinedPeakAlpha: Float
        get() = peakAlpha + secondaryAlpha
}

/**
 * R124/130（Suggestion #22 光学纸面光泽）3D 书架正面明信片 7 阶稀有度 × 陀螺仪倾斜纯 Kotlin 光学契约：
 *
 * 1. **7 阶 [PhotoRarity] 相纸光泽映射**：
 *    - `COMMON`：极克制暖象牙哑光相纸微光（`#FFFDF7`）；
 *    - `UNCOMMON`：丝绒暖象牙微青釉柔光（`#FAF8F1` / `#E6EFEA`）；
 *    - `RARE`：银盐冷珠光斜向掠射带（`#F8FAFD` / `#DAE6F4`）；
 *    - `ARTIFACT`：巴莱塔银盐微紫珠光掠射带（`#FAF8FD` / `#E4DCF0`）；
 *    - `EPIC`：柔和暖香槟古铜掠射带（`#FFF6E8` / `#ECCD9E`）；
 *    - `LEGENDARY`：典藏暖香槟金斜向掠射带（`#FFF5E2` / `#F0C88E`）；
 *    - `MYTHIC`：珍珠母贝银盐/香槟微光双色斜向掠射带（`#FFFBF5` / `#DCEBF2` / `#F5E1D6`）；
 *    - 全部 7 阶峰值透明度严格封顶 `<= 0.16f`（[MAX_PEAK_ALPHA]），不遮挡照片主体、不破坏奶油白纸品感。
 * 2. **陀螺仪倾角与偏航角连续融合**：
 *    - 兼容归一化倾角（`[-1, 1]`）与手持弧度倾角输入，经平滑双曲正切压缩后与 `sin(yawDeg)` 连续融合；
 *    - 全域 C∞ 平滑无跳变，`NaN` / `±Infinity` 自动安全归零。
 * 3. **减弱动效与 R117 热降级闭环**：
 *    - `reduceMotion = true` 时强制锁定静态 `0°`（倾角与偏航均归零），无任何漂移；
 *    - `RackThermalRenderTier.SEVERE_GUARD` 下自动关闭（`enabled = false`，`peakAlpha = 0f`）；
 *    - `RackThermalRenderTier.MODERATE_TRIMMED` 下严格衰减至 `0.5f`。
 */
object RarityGyroSheenContract {

    /** 严格光学透明度封顶（`<= 0.16f`），保证纸面光泽克制高级、绝不泛白遮挡主体。 */
    const val MAX_PEAK_ALPHA: Float = 0.16f

    /** R117 中度发热档位（`MODERATE_TRIMMED`）光泽衰减系数（严格 `0.5f`）。 */
    const val MODERATE_THERMAL_ATTENUATION: Float = 0.5f

    /** 静止平持 `0°` 时的基础微光占比（使典藏卡片静止时即具微弱画廊相纸质感，倾斜时平滑增强至 `1.0f`）。 */
    const val RESTING_GRAZING_FLOOR: Float = 0.52f

    /** 基准斜向掠射入射角（36°，与书架左上 38° 午后斜阳主光方向协调一致）。 */
    const val BASE_INCIDENCE_ANGLE_DEG: Float = 36f
    const val MIN_INCIDENCE_ANGLE_DEG: Float = 14f
    const val MAX_INCIDENCE_ANGLE_DEG: Float = 62f

    /** 光泽带中心归一化坐标钳位区间，确保始终柔和掠过相纸主体而不溢出消失。 */
    const val MIN_BAND_CENTER_X: Float = 0.10f
    const val MAX_BAND_CENTER_X: Float = 0.90f
    const val MIN_BAND_CENTER_Y: Float = 0.12f
    const val MAX_BAND_CENTER_Y: Float = 0.88f

    /** 预分配 7 阶相纸光泽静态配置表（绘制阶段零分配查找）。 */
    private val PROFILES: Map<PhotoRarity, RarityPaperSheenProfile> = mapOf(
        PhotoRarity.COMMON to RarityPaperSheenProfile(
            rarity = PhotoRarity.COMMON,
            maxPrimaryAlpha = 0.028f,
            maxSecondaryAlpha = 0.0f,
            primaryColorArgb = 0xFFFFFDF7L,
            leadingEdgeColorArgb = 0xFFFAF6ECL,
            trailingEdgeColorArgb = 0xFFF7F1E4L,
            secondaryColorArgb = 0xFFFFFDF7L,
            bandWidthFraction = 0.50f,
            secondaryOffsetFraction = 0.0f,
        ),
        PhotoRarity.UNCOMMON to RarityPaperSheenProfile(
            rarity = PhotoRarity.UNCOMMON,
            maxPrimaryAlpha = 0.044f,
            maxSecondaryAlpha = 0.0f,
            primaryColorArgb = 0xFFFAF8F1L,
            leadingEdgeColorArgb = 0xFFEBF2EEL,
            trailingEdgeColorArgb = 0xFFF6F2E8L,
            secondaryColorArgb = 0xFFE6EFEAL,
            bandWidthFraction = 0.46f,
            secondaryOffsetFraction = 0.0f,
        ),
        PhotoRarity.RARE to RarityPaperSheenProfile(
            rarity = PhotoRarity.RARE,
            maxPrimaryAlpha = 0.062f,
            maxSecondaryAlpha = 0.012f,
            primaryColorArgb = 0xFFF8FAFDL,
            leadingEdgeColorArgb = 0xFFDCE7F4L,
            trailingEdgeColorArgb = 0xFFF4F6FAL,
            secondaryColorArgb = 0xFFD6E4F2L,
            bandWidthFraction = 0.42f,
            secondaryOffsetFraction = 0.14f,
        ),
        PhotoRarity.ARTIFACT to RarityPaperSheenProfile(
            rarity = PhotoRarity.ARTIFACT,
            maxPrimaryAlpha = 0.078f,
            maxSecondaryAlpha = 0.016f,
            primaryColorArgb = 0xFFFAF8FDL,
            leadingEdgeColorArgb = 0xFFE6DEF2L,
            trailingEdgeColorArgb = 0xFFF4EFF9L,
            secondaryColorArgb = 0xFFE0D6EFL,
            bandWidthFraction = 0.39f,
            secondaryOffsetFraction = 0.14f,
        ),
        PhotoRarity.EPIC to RarityPaperSheenProfile(
            rarity = PhotoRarity.EPIC,
            maxPrimaryAlpha = 0.096f,
            maxSecondaryAlpha = 0.020f,
            primaryColorArgb = 0xFFFFF6E8L,
            leadingEdgeColorArgb = 0xFFF2D8B0L,
            trailingEdgeColorArgb = 0xFFFAF0DEL,
            secondaryColorArgb = 0xFFEBC997L,
            bandWidthFraction = 0.36f,
            secondaryOffsetFraction = 0.15f,
        ),
        PhotoRarity.LEGENDARY to RarityPaperSheenProfile(
            rarity = PhotoRarity.LEGENDARY,
            maxPrimaryAlpha = 0.114f,
            maxSecondaryAlpha = 0.024f,
            primaryColorArgb = 0xFFFFF5E2L,
            leadingEdgeColorArgb = 0xFFF3CE96L,
            trailingEdgeColorArgb = 0xFFF6DFCEL,
            secondaryColorArgb = 0xFFF0C689L,
            bandWidthFraction = 0.33f,
            secondaryOffsetFraction = 0.16f,
        ),
        PhotoRarity.MYTHIC to RarityPaperSheenProfile(
            rarity = PhotoRarity.MYTHIC,
            maxPrimaryAlpha = 0.128f,
            maxSecondaryAlpha = 0.030f,
            primaryColorArgb = 0xFFFFFBF5L,
            leadingEdgeColorArgb = 0xFFDCEBF2L,
            trailingEdgeColorArgb = 0xFFF5E1D6L,
            secondaryColorArgb = 0xFFF3DFC2L,
            bandWidthFraction = 0.31f,
            secondaryOffsetFraction = 0.16f,
        ),
    )

    /**
     * 获取指定稀有度的静态相纸光泽配置（7 阶全覆盖，零分配返回预置单例）。
     */
    fun profileFor(rarity: PhotoRarity): RarityPaperSheenProfile =
        PROFILES[rarity] ?: PROFILES.getValue(PhotoRarity.COMMON)

    /**
     * 将任意手持倾角分量（兼容归一化 `[-1, 1]` 与弧度值）平滑压缩至 `(-1f, 1f)`：
     * - `NaN` / `±Infinity` 安全归零；
     * - 使用 `tanh(v * 1.15)` 保证全实数域 C∞ 连续、小角度线性灵敏、大角度自然饱和无硬拐点。
     */
    fun normalizeTiltComponent(rawTilt: Float): Float {
        if (!rawTilt.isFinite()) return 0f
        return tanh((rawTilt * 1.15f).toDouble()).toFloat().coerceIn(-1f, 1f)
    }

    /**
     * 计算 R117 热降级档位对应的相纸光泽衰减倍率：
     * - `FULL` -> `1.0f`
     * - `MODERATE_TRIMMED` -> `0.5f`
     * - `SEVERE_GUARD` -> `0.0f`
     */
    fun thermalAttenuationFor(tier: RackThermalRenderTier): Float = when (tier) {
        RackThermalRenderTier.FULL -> 1.0f
        RackThermalRenderTier.MODERATE_TRIMMED -> MODERATE_THERMAL_ATTENUATION
        RackThermalRenderTier.SEVERE_GUARD -> 0.0f
    }

    /**
     * 计算单帧正面明信片相纸掠射光泽参数：
     * - 在 `SEVERE_GUARD` 下自动关闭（`enabled = false`, `peakAlpha = 0f`, `secondaryAlpha = 0f`）；
     * - 在 `MODERATE_TRIMMED` 下严格衰减至 `0.5f`；
     * - 在 `reduceMotion = true` 下强制锁定静态 `0°`（忽略 `tiltX` / `tiltY` / `yawDeg` 变化，零漂移）；
     * - 融合 `tiltX` / `tiltY` 与 `yawDeg` 平滑计算光泽带中心偏移、入射角与掠射强度，峰值严格 `<= 0.16f`。
     */
    fun computeSheenFrame(
        rarity: PhotoRarity,
        yawDeg: Float = 0f,
        tiltX: Float = 0f,
        tiltY: Float = 0f,
        reduceMotion: Boolean = false,
        thermalTier: RackThermalRenderTier = RackThermalRenderTier.FULL,
    ): RarityGyroSheenFrame {
        val profile = profileFor(rarity)
        val thermalScale = thermalAttenuationFor(thermalTier)
        if (thermalScale <= 0f) {
            return RarityGyroSheenFrame(
                enabled = false,
                rarity = rarity,
                peakAlpha = 0f,
                secondaryAlpha = 0f,
                bandCenterX = 0.5f,
                bandCenterY = 0.46f,
                bandWidthFraction = profile.bandWidthFraction,
                secondaryOffsetFraction = profile.secondaryOffsetFraction,
                incidenceAngleDeg = BASE_INCIDENCE_ANGLE_DEG,
                primaryColorArgb = profile.primaryColorArgb,
                leadingEdgeColorArgb = profile.leadingEdgeColorArgb,
                trailingEdgeColorArgb = profile.trailingEdgeColorArgb,
                secondaryColorArgb = profile.secondaryColorArgb,
            )
        }

        val effectiveTiltX = if (reduceMotion) 0f else normalizeTiltComponent(tiltX)
        val effectiveTiltY = if (reduceMotion) 0f else normalizeTiltComponent(tiltY)
        val effectiveYawDeg = if (reduceMotion || !yawDeg.isFinite()) 0f else yawDeg
        val sinYaw = sin(Math.toRadians(effectiveYawDeg.toDouble())).toFloat()

        // 倾角与偏航角平滑融合决定光泽带中心位置（全角域连续无跳变）
        val bandCenterX = (0.50f + effectiveTiltX * 0.34f + sinYaw * 0.22f)
            .coerceIn(MIN_BAND_CENTER_X, MAX_BAND_CENTER_X)
        val bandCenterY = (0.46f + effectiveTiltY * 0.24f)
            .coerceIn(MIN_BAND_CENTER_Y, MAX_BAND_CENTER_Y)

        // 入射角随手持倾角与架体偏航微调，保持画廊午后斜阳自然掠射感
        val incidenceAngleDeg = (
            BASE_INCIDENCE_ANGLE_DEG +
                effectiveTiltX * 14f -
                effectiveTiltY * 10f +
                sinYaw * 8f
            ).coerceIn(MIN_INCIDENCE_ANGLE_DEG, MAX_INCIDENCE_ANGLE_DEG)

        // 掠射激励度：平持 0° 为 RESTING_GRAZING_FLOOR (0.52f)，倾斜或微转时平滑升至 1.0f
        val tiltMagnitude = hypot(effectiveTiltX, effectiveTiltY).coerceIn(0f, 1f)
        val yawMagnitude = abs(sinYaw).coerceIn(0f, 1f)
        val grazingExcitation = (tiltMagnitude * 0.88f + yawMagnitude * 0.32f).coerceIn(0f, 1f)
        val smoothGrazing = grazingExcitation * grazingExcitation * (3f - 2f * grazingExcitation)
        val grazingGain = RESTING_GRAZING_FLOOR + (1f - RESTING_GRAZING_FLOOR) * smoothGrazing

        val rawPrimary = profile.maxPrimaryAlpha * grazingGain * thermalScale
        val rawSecondary = profile.maxSecondaryAlpha * grazingGain * thermalScale
        val combinedRaw = rawPrimary + rawSecondary
        val capScale = if (combinedRaw > MAX_PEAK_ALPHA && combinedRaw > 0f) {
            MAX_PEAK_ALPHA / combinedRaw
        } else {
            1f
        }
        val peakAlpha = (rawPrimary * capScale).coerceIn(0f, MAX_PEAK_ALPHA)
        val secondaryAlpha = (rawSecondary * capScale).coerceIn(0f, MAX_PEAK_ALPHA - peakAlpha)

        return RarityGyroSheenFrame(
            enabled = peakAlpha > 0.001f,
            rarity = rarity,
            peakAlpha = peakAlpha,
            secondaryAlpha = secondaryAlpha,
            bandCenterX = bandCenterX,
            bandCenterY = bandCenterY,
            bandWidthFraction = profile.bandWidthFraction,
            secondaryOffsetFraction = profile.secondaryOffsetFraction,
            incidenceAngleDeg = incidenceAngleDeg,
            primaryColorArgb = profile.primaryColorArgb,
            leadingEdgeColorArgb = profile.leadingEdgeColorArgb,
            trailingEdgeColorArgb = profile.trailingEdgeColorArgb,
            secondaryColorArgb = profile.secondaryColorArgb,
        )
    }
}

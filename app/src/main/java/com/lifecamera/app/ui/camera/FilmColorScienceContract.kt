package com.lifecamera.app.ui.camera

import kotlin.math.sqrt

/**
 * 归一化线性/sRGB 色彩三元组（纯 Kotlin，支持 JVM 单元测试）。
 */
data class FilmColorRgb(
    val r: Float,
    val g: Float,
    val b: Float,
)

/**
 * 单卷胶片的物理光学色彩科学配置模型：
 * - [colorMatrix4x5]：严格 20 元素标准 Android `ColorMatrix` 4×5 系数（第 5 列偏移量为标准 `0..255` 域，
 *   确保实时取景 `RenderEffect` 与成片 `ColorMatrixColorFilter` 100% 同源）；
 * - [shadowTintRgb]：暗部药膜底色微偏（Toe Tint，黑白银盐卷为零）；
 * - [highlightRollOff]：高光柔和肩部滚落强度（Shoulder Roll-off，`0f..1f`，模拟真实银盐乳剂防高光硬切）；
 * - [grainStrength]：有机银盐颗粒强度（`0f..0.18f`）；
 * - [halationStrength]：胶片红橙高光微晕强度（Halation，`0f..1f`，钨丝灯/暖调胶卷特有）。
 */
data class FilmColorProfile(
    val id: String,
    val displayName: String,
    val colorMatrix4x5: FloatArray,
    val shadowTintRgb: FilmColorRgb,
    val highlightRollOff: Float,
    val grainStrength: Float,
    val halationStrength: Float,
    val isOriginalBypass: Boolean = false,
    val isMonochrome: Boolean = false,
) {
    /** 返回独立拷贝的 20 元素矩阵，防止调用方误改单例常量数组。 */
    fun copyColorMatrix4x5(): FloatArray = colorMatrix4x5.copyOf()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FilmColorProfile) return false
        return id == other.id &&
            displayName == other.displayName &&
            colorMatrix4x5.contentEquals(other.colorMatrix4x5) &&
            shadowTintRgb == other.shadowTintRgb &&
            highlightRollOff == other.highlightRollOff &&
            grainStrength == other.grainStrength &&
            halationStrength == other.halationStrength &&
            isOriginalBypass == other.isOriginalBypass &&
            isMonochrome == other.isMonochrome
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + displayName.hashCode()
        result = 31 * result + colorMatrix4x5.contentHashCode()
        result = 31 * result + shadowTintRgb.hashCode()
        result = 31 * result + highlightRollOff.hashCode()
        result = 31 * result + grainStrength.hashCode()
        result = 31 * result + halationStrength.hashCode()
        result = 31 * result + isOriginalBypass.hashCode()
        result = 31 * result + isMonochrome.hashCode()
        return result
    }
}

/**
 * Pro 相机胶片色彩科学契约（纯 Kotlin，零 Android 运行时依赖，支持全维度 JVM 单元测试）：
 * - 对标 Kodak Portra 400 / CineStill 800T / Fujifilm Classic Chrome / Ilford HP5 400 光学色彩科学；
 * - 100% 向后兼容仓内全部既有 [FilmStyle]（`CLASSIC` / `WES` / `FUJI` / `BW`）ID、名称与滚轮顺序；
 * - 统一驱动 Pro 模式实时取景（Preview `RenderEffect`）与成片落盘（`PhotoStorage` / `DualPhotoCompositor`），
 *   同时保持 Pico Cam 1:1 便携模式纯粹无滤镜污染。
 */
object FilmColorScienceContract {

    /** 标准 4×5 矩阵元素总数 */
    const val COLOR_MATRIX_SIZE: Int = 20

    /** 有机银盐颗粒允许的克制强度上限 */
    const val MAX_GRAIN_STRENGTH: Float = 0.18f

    /** 高光柔和肩部滚落（Shoulder Roll-off）起始拐点 */
    const val HIGHLIGHT_SHOULDER_KNEE: Float = 0.72f

    /** 精确 ITU-R BT.709 亮度权重（银盐黑白卷标准） */
    const val BT709_LUMA_R: Float = 0.2126f
    const val BT709_LUMA_G: Float = 0.7152f
    const val BT709_LUMA_B: Float = 0.0722f

    /**
     * CLASSIC（经典负片 / 原片直出）：无损恒等映射，保留真实机身原色与完整宽容度。
     */
    val CLASSIC_ORIGINAL_PROFILE = FilmColorProfile(
        id = FilmStyle.CLASSIC.code,
        displayName = FilmStyle.CLASSIC.label,
        colorMatrix4x5 = floatArrayOf(
            1.000f, 0.000f, 0.000f, 0.000f, 0.000f,
            0.000f, 1.000f, 0.000f, 0.000f, 0.000f,
            0.000f, 0.000f, 1.000f, 0.000f, 0.000f,
            0.000f, 0.000f, 0.000f, 1.000f, 0.000f,
        ),
        shadowTintRgb = FilmColorRgb(0f, 0f, 0f),
        highlightRollOff = 0f,
        grainStrength = 0f,
        halationStrength = 0f,
        isOriginalBypass = true,
        isMonochrome = false,
    )

    /**
     * WES（暖调胶彩 · Kodak Portra 400 + 轻度暖调红橙微晕风格）：
     * - 肤色通透温润（红通道微抬并轻微吸收绿通道串扰、蓝通道温和收敛）；
     * - 高光暖奶油肩部滚落 + 暗部微暖琥珀底色 + 细腻有机银盐颗粒与克制高光微晕。
     */
    val WES_PORTRA_PROFILE = FilmColorProfile(
        id = FilmStyle.WES.code,
        displayName = FilmStyle.WES.label,
        colorMatrix4x5 = floatArrayOf(
            1.065f, 0.045f, -0.020f, 0.000f, 6.000f,
            0.018f, 1.015f, -0.012f, 0.000f, 3.000f,
            -0.015f, 0.015f, 0.905f, 0.000f, -2.500f,
            0.000f, 0.000f, 0.000f, 1.000f, 0.000f,
        ),
        shadowTintRgb = FilmColorRgb(r = 0.024f, g = 0.012f, b = -0.008f),
        highlightRollOff = 0.28f,
        grainStrength = 0.065f,
        halationStrength = 0.14f,
        isOriginalBypass = false,
        isMonochrome = false,
    )

    /**
     * FUJI（青绿日系 · Fujifilm Classic Chrome 清透胶片风格）：
     * - 低饱和高级灰影调、克制红色溢出、青蓝天空与绿叶清爽通透；
     * - 暗部微青冷底色（Toe Tint）与柔和肩部高光滚落。
     */
    val FUJI_CLASSIC_CHROME_PROFILE = FilmColorProfile(
        id = FilmStyle.FUJI.code,
        displayName = FilmStyle.FUJI.label,
        colorMatrix4x5 = floatArrayOf(
            0.915f, 0.035f, 0.015f, 0.000f, -2.000f,
            -0.015f, 1.015f, 0.038f, 0.000f, 3.500f,
            -0.010f, 0.042f, 0.975f, 0.000f, 5.500f,
            0.000f, 0.000f, 0.000f, 1.000f, 0.000f,
        ),
        shadowTintRgb = FilmColorRgb(r = -0.010f, g = 0.016f, b = 0.022f),
        highlightRollOff = 0.24f,
        grainStrength = 0.055f,
        halationStrength = 0.04f,
        isOriginalBypass = false,
        isMonochrome = false,
    )

    /**
     * B&W（银盐黑白 · Ilford HP5 Plus 400 经典单色负片风格）：
     * - 三通道严格共享精确 BT.709 亮度权重 + 高微反差系数（1.06×）与微抬胶片片基暗部（+0.5/255，杜绝死黑）；
     * - 零色偏、零高光彩色微晕，保证任意输入严格满足 `R == G == B` 且亮度全区间单调递增；
     * - 搭配经典 400 度有机银盐颗粒（`0.11f`）。
     */
    val BW_ILFORD_HP5_PROFILE = FilmColorProfile(
        id = FilmStyle.BW.code,
        displayName = FilmStyle.BW.label,
        colorMatrix4x5 = floatArrayOf(
            BT709_LUMA_R * 1.06f, BT709_LUMA_G * 1.06f, BT709_LUMA_B * 1.06f, 0.000f, 0.500f,
            BT709_LUMA_R * 1.06f, BT709_LUMA_G * 1.06f, BT709_LUMA_B * 1.06f, 0.000f, 0.500f,
            BT709_LUMA_R * 1.06f, BT709_LUMA_G * 1.06f, BT709_LUMA_B * 1.06f, 0.000f, 0.500f,
            0.000f, 0.000f, 0.000f, 1.000f, 0.000f,
        ),
        shadowTintRgb = FilmColorRgb(0f, 0f, 0f),
        highlightRollOff = 0.38f,
        grainStrength = 0.110f,
        halationStrength = 0f,
        isOriginalBypass = false,
        isMonochrome = true,
    )

    /**
     * 电影钨丝灯夜景参考卷（CineStill 800T 光学参考模型，青冷暗部 + 标志性红橙高光微晕 Halation）：
     * 供色彩科学回归验证与未来扩展卷复用，不改变既有 4 卷滚轮顺序。
     */
    val CINESTILL_800T_REFERENCE = FilmColorProfile(
        id = "CINESTILL_800T",
        displayName = "电影夜景",
        colorMatrix4x5 = floatArrayOf(
            0.960f, 0.020f, -0.015f, 0.000f, 2.500f,
            -0.010f, 0.990f, 0.035f, 0.000f, 2.000f,
            -0.015f, 0.055f, 1.060f, 0.000f, 7.500f,
            0.000f, 0.000f, 0.000f, 1.000f, 0.000f,
        ),
        shadowTintRgb = FilmColorRgb(r = -0.016f, g = 0.014f, b = 0.030f),
        highlightRollOff = 0.30f,
        grainStrength = 0.125f,
        halationStrength = 0.28f,
        isOriginalBypass = false,
        isMonochrome = false,
    )

    /**
     * 按既有 [FilmStyle] 返回一一对应的物理色彩科学模型（穷举无遗漏）。
     */
    fun profileFor(style: FilmStyle): FilmColorProfile = when (style) {
        FilmStyle.CLASSIC -> CLASSIC_ORIGINAL_PROFILE
        FilmStyle.WES -> WES_PORTRA_PROFILE
        FilmStyle.FUJI -> FUJI_CLASSIC_CHROME_PROFILE
        FilmStyle.BW -> BW_ILFORD_HP5_PROFILE
    }

    /**
     * 按胶片代码查找色彩配置（兼容全部既有 `FilmStyle.code` 与 `CINESTILL_800T` 参考卷，未知代码回退至原片）。
     */
    fun profileForCode(code: String?): FilmColorProfile {
        if (code.isNullOrBlank()) return CLASSIC_ORIGINAL_PROFILE
        FilmStyle.entries.firstOrNull { it.code.equals(code, ignoreCase = true) }?.let {
            return profileFor(it)
        }
        if (code.equals(CINESTILL_800T_REFERENCE.id, ignoreCase = true)) {
            return CINESTILL_800T_REFERENCE
        }
        return CLASSIC_ORIGINAL_PROFILE
    }

    /**
     * 返回与当前滚轮 [FilmStyle.entries] 顺序完全一致的全部生产胶片配置列表。
     */
    fun allStyleProfiles(): List<FilmColorProfile> = FilmStyle.entries.map(::profileFor)

    /**
     * 校验单个 [FilmColorProfile] 的矩阵维度、数值有限性与物理参数合法区间。
     */
    fun isValidProfile(profile: FilmColorProfile): Boolean {
        if (profile.colorMatrix4x5.size != COLOR_MATRIX_SIZE) return false
        if (profile.colorMatrix4x5.any { !it.isFinite() }) return false
        if (!profile.shadowTintRgb.r.isFinite() ||
            !profile.shadowTintRgb.g.isFinite() ||
            !profile.shadowTintRgb.b.isFinite()
        ) {
            return false
        }
        if (!profile.highlightRollOff.isFinite() || profile.highlightRollOff !in 0f..1f) return false
        if (!profile.grainStrength.isFinite() || profile.grainStrength !in 0f..MAX_GRAIN_STRENGTH) return false
        if (!profile.halationStrength.isFinite() || profile.halationStrength !in 0f..1f) return false
        return true
    }

    /**
     * 确定性纯 Kotlin 胶片光学色彩变换管线（供 JVM 单元测试验证色差、亮度守恒与单调性）：
     * 1. 安全清洗输入（`NaN`/`Infinity` 归零，越界钳位至 `0f..1f`）；
     * 2. 原片直出（`isOriginalBypass == true`）直接返回无损恒等映射；
     * 3. 施加标准 4×5 `colorMatrix4x5`（含偏移列 `/ 255f` 归一化）；
     * 4. 施加连续可微、严格单调的 Reinhard 高光肩部滚落（`highlightRollOff`）；
     * 5. 非黑白卷在暗部施加柔和药膜底色偏置（`shadowTintRgb`），在高光区施加红橙微晕（`halationStrength`）；
     * 6. 严格钳位输出至 `0f..1f`，黑白卷保证三通道比特级一致 `R == G == B`。
     */
    fun applyFilmColorToRgb(
        r: Float,
        g: Float,
        b: Float,
        profile: FilmColorProfile,
    ): FilmColorRgb {
        val sr = sanitizeUnitChannel(r)
        val sg = sanitizeUnitChannel(g)
        val sb = sanitizeUnitChannel(b)

        if (profile.isOriginalBypass) {
            return FilmColorRgb(sr, sg, sb)
        }

        val m = profile.colorMatrix4x5
        require(m.size == COLOR_MATRIX_SIZE) { "colorMatrix4x5 必须为 20 元素" }

        var outR = m[0] * sr + m[1] * sg + m[2] * sb + m[3] + (m[4] / 255f)
        var outG = m[5] * sr + m[6] * sg + m[7] * sb + m[8] + (m[9] / 255f)
        var outB = m[10] * sr + m[11] * sg + m[12] * sb + m[13] + (m[14] / 255f)

        val rollOff = profile.highlightRollOff.coerceIn(0f, 1f)
        if (rollOff > 0f) {
            outR = applyShoulderRollOff(outR, rollOff)
            outG = applyShoulderRollOff(outG, rollOff)
            outB = applyShoulderRollOff(outB, rollOff)
        }

        if (profile.isMonochrome) {
            val mono = outR.coerceIn(0f, 1f)
            return FilmColorRgb(mono, mono, mono)
        }

        // 暗部药膜底色微偏（仅作用于暗部与中暗调，高光区平滑衰减至 0）
        val luma = (BT709_LUMA_R * sr + BT709_LUMA_G * sg + BT709_LUMA_B * sb).coerceIn(0f, 1f)
        val shadowWeight = (1f - luma) * (1f - luma)
        outR += profile.shadowTintRgb.r * shadowWeight
        outG += profile.shadowTintRgb.g * shadowWeight
        outB += profile.shadowTintRgb.b * shadowWeight

        // 胶片红橙高光微晕（仅在高亮区平滑起晕，避免中灰发脏）
        val halation = profile.halationStrength.coerceIn(0f, 1f)
        if (halation > 0f && luma > HIGHLIGHT_SHOULDER_KNEE) {
            val hiWeight = ((luma - HIGHLIGHT_SHOULDER_KNEE) / (1f - HIGHLIGHT_SHOULDER_KNEE)).coerceIn(0f, 1f)
            val bloom = hiWeight * hiWeight * halation
            outR += bloom * 0.14f
            outG += bloom * 0.055f
            outB -= bloom * 0.020f
        }

        return FilmColorRgb(
            r = outR.coerceIn(0f, 1f),
            g = outG.coerceIn(0f, 1f),
            b = outB.coerceIn(0f, 1f),
        )
    }

    /**
     * 计算两份 RGB 样本在归一化色彩空间中的欧氏色差（用于验证各胶片预设间的可辨色差）。
     */
    fun computeColorDelta(a: FilmColorRgb, b: FilmColorRgb): Float {
        val dr = a.r - b.r
        val dg = a.g - b.g
        val db = a.b - b.b
        return sqrt(dr * dr + dg * dg + db * db)
    }

    /**
     * 计算精确 BT.709 相对亮度。
     */
    fun computeLuminance(rgb: FilmColorRgb): Float =
        (BT709_LUMA_R * rgb.r + BT709_LUMA_G * rgb.g + BT709_LUMA_B * rgb.b).coerceIn(0f, 1f)

    /**
     * C1 连续且严格单调的 Reinhard 高光肩部滚落曲线：
     * - `x <= 0.72` 保持线性无损；
     * - `x > 0.72` 沿 `knee + headroom * t / (t + headroom)` 平滑滚落，绝不硬切过曝断层。
     */
    internal fun applyShoulderRollOff(value: Float, rollOffStrength: Float): Float {
        if (!value.isFinite()) return 0f
        if (value <= HIGHLIGHT_SHOULDER_KNEE) return value
        val t = value - HIGHLIGHT_SHOULDER_KNEE
        val headroom = 1f - HIGHLIGHT_SHOULDER_KNEE
        val compressed = HIGHLIGHT_SHOULDER_KNEE + headroom * (t / (t + headroom))
        return value * (1f - rollOffStrength) + compressed * rollOffStrength
    }

    private fun sanitizeUnitChannel(value: Float): Float =
        if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
}

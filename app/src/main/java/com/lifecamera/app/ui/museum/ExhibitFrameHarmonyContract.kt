package com.lifecamera.app.ui.museum

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 博物馆无酸卡纸（Passe-Partout）微色温自适应计算结果（纯 Kotlin 不可变值模型）：
 * - [matSurfaceArgb]：经 OKLab 极克制色度衰减（`< 4%`）后的无酸棉纸表面微调暖白/冷白色；
 * - [bevelCoreHighlightArgb]：45° 内斜切纸芯受光面高光色（微幅呼应卡纸冷暖且略亮通透）；
 * - [bevelCoreShadowArgb]：45° 内斜切纸芯背光微嵌阴影色（深邃不发脏）；
 * - [recommendedPaperWarmth]：供 AGSL `PaperFiberShader` 使用的柔和暖度偏置 `[0f, 0.35f]`；
 * - [retainedChroma]：输出卡纸在 OKLab 空间的实际色度幅值，严格守卫 `< 0.04f`；
 * - [oledContrastRatio]：输出卡纸相对 `#010102` 深黑展厅的 WCAG 2.1 对比度；
 * - [isFallbackIvory]：是否命中透明/纯黑/纯白/低饱和/非有限值边界防御并回退至标准典藏暖象牙色。
 */
data class ArchivalMatTint(
    val matSurfaceArgb: Int,
    val bevelCoreHighlightArgb: Int,
    val bevelCoreShadowArgb: Int,
    val recommendedPaperWarmth: Float,
    val retainedChroma: Float,
    val oledContrastRatio: Float,
    val isFallbackIvory: Boolean,
)

/**
 * 展品照片主色美学倾向分类（用于确定性画框材质推荐）。
 */
enum class PhotoColorTone {
    /** 暖调人文 / 日落 / 琥珀红棕 → 推荐黑胡桃木（WALNUT） */
    WARM_HUMANIST,

    /** 冷调建筑 / 夜景 / 钴蓝青灰 → 推荐阳极黑曜石（MATTE_EBONY） */
    COOL_ARCHITECTURAL,

    /** 复古暖金 / 胶片 / 暖橄榄香槟 → 推荐拉丝青铜（BRUSHED_BRONZE） */
    VINTAGE_BRONZE_FILM,

    /** 边界或中性低饱和回退 → 默认典藏黑胡桃木 */
    NEUTRAL_ARCHIVAL,
}

/**
 * 单张照片的默认画框材质美学推荐结果（纯提示性质，绝不强行覆盖用户已手动选择的画框材质）：
 * - [recommendedStyle]：推荐的 3D 实体画框材质；
 * - [recommendedTheme]：与 [recommendedStyle] 同源对应的 `ExhibitMatTheme` 枚举项；
 * - [harmonyTone]：照片主色美学倾向归类；
 * - [confidence]：推荐置信度 `[0f, 1f]`（边界中性回退时较低）。
 */
data class FrameMaterialRecommendation(
    val recommendedStyle: MuseumFrameStyle,
    val recommendedTheme: ExhibitMatTheme,
    val harmonyTone: PhotoColorTone,
    val confidence: Float,
)

/**
 * 杂志风展品详情页左侧 `2.dp` 稀有度竖色标与深空氛围光 OLED 协调结果：
 * - [rarityBarTopArgb]：竖色标顶部柔和矿物/贵金属主色（防荧光过饱和）；
 * - [rarityBarBottomArgb]：竖色标底部微融合环境光色温的过渡色；
 * - [ambientGlowArgb]：经 OLED 防泛白与色相协调收敛后的深空氛围光色；
 * - [ambientGlowAlpha]：严格收敛在 `[0.06f, 0.13f]` 的克制氛围光透明度；
 * - [rarityBarContrastOnOled]：竖色标主色相对 `#010102` 底纸的 WCAG 2.1 对比度。
 */
data class EditorialAccentHarmony(
    val rarityBarTopArgb: Int,
    val rarityBarBottomArgb: Int,
    val ambientGlowArgb: Int,
    val ambientGlowAlpha: Float,
    val rarityBarContrastOnOled: Float,
)

/**
 * 博物馆展厅级画框无酸卡纸微色温自适应与展品主色和谐推荐契约（纯 Kotlin，可 100% JVM 单元测试）：
 *
 * 对标 Google Arts & Culture / Apple Photos / Cosmos / MUBI 的展厅装裱与色彩美学：
 * 1. **无酸卡纸微色温自适应（[computeArchivalMatTint]）**：
 *    - 经 `AmbientAuraInterpolationContract` 的精确 OKLab 感知均匀色空间对照片氛围主色执行色度衰减，
 *      色度保留比例严格 `< 4%`（`MAX_CHROMA_RETENTION_RATIO = 0.036f`）且总色度硬上限 `<= 0.018f`，
 *      让无酸棉纸与照片冷暖氛围和谐呼吸，绝不发脏、发绿或抢戏；
 *    - 严格防御 `null`、透明色、纯黑、纯白、极低饱和中性灰及 `NaN`/`Infinity` 权重输入，安全回退标准典藏暖象牙卡纸色。
 * 2. **默认画框材质美学推荐（[recommendFrameMaterialForPhoto]）**：
 *    - 依据照片主色的色相、明度与饱和度给出完全确定性的材质美学推荐（暖调人文/日落→黑胡桃木、
 *      冷调建筑/夜景→阳极黑曜石、复古暖金/胶片→拉丝青铜），仅作无文字暖金微点提示，绝不覆盖用户已选材质。
 * 3. **稀有度竖色标与环境光协调（[computeEditorialAccentHarmony]）**：
 *    - 对详情页左侧 `2.dp` 稀有度竖色标与深空氛围光进行 OLED 饱和度与明度守卫，在 `#010102` 纯黑画册底纸上
 *      维持柔和精致层次，杜绝刺眼荧光感。
 */
object ExhibitFrameHarmonyContract {

    /** 博物馆深黑 OLED 展厅与暗黑画册底纸基准色（#010102）。 */
    const val OLED_GALLERY_BG_ARGB: Int = 0xFF010102.toInt()

    /** 标准典藏暖象牙无酸棉纸卡纸底色（边界安全回退色）。 */
    const val STANDARD_IVORY_MAT_ARGB: Int = 0xFFF6F3EC.toInt()

    /** 标准 45° 内斜切无酸纸芯受光高光色（与既有画框纸芯基线同源）。 */
    const val STANDARD_IVORY_BEVEL_HIGHLIGHT_ARGB: Int = 0xFFF9F4EA.toInt()

    /** 标准 45° 内斜切纸芯背光微嵌阴影色。 */
    const val STANDARD_BEVEL_SHADOW_ARGB: Int = 0xFF1A1714.toInt()

    /** 详情页 3 色票推荐材质极克制暖金微点色（3.dp，零文字干扰）。 */
    const val RECOMMENDED_SWATCH_DOT_ARGB: Int = 0xFFD8B87E.toInt()

    /** 照片主色向无酸卡纸传递的 OKLab 色度最大保留比例（严格 < 4%）。 */
    const val MAX_CHROMA_RETENTION_RATIO: Float = 0.036f

    /** 输出无酸卡纸 OKLab 色度硬上限（严格 < 0.04f，杜绝发脏抢戏）。 */
    const val MAX_MAT_OKLAB_CHROMA: Float = 0.018f

    /** 无酸卡纸在 OLED 深黑展厅上的最低 WCAG 2.1 对比度守卫。 */
    const val MIN_MAT_OLED_CONTRAST_RATIO: Float = 14.0f

    /** 杂志详情页稀有度竖色标在 OLED 上的最大允许 HSV 饱和度（防刺眼荧光）。 */
    const val MAX_EDITORIAL_ACCENT_SATURATION: Float = 0.62f

    /** 杂志详情页深空氛围光透明度安全区间。 */
    const val MIN_EDITORIAL_AMBIENT_ALPHA: Float = 0.06f
    const val MAX_EDITORIAL_AMBIENT_ALPHA: Float = 0.13f

    /** 稀有度竖色标底部融合环境光色温的最大 OKLab 混合权重。 */
    const val MAX_ACCENT_AURA_HARMONY_BLEND: Float = 0.12f

    private const val MIN_OPAQUE_ALPHA: Int = 16
    private const val PURE_BLACK_LUMA_THRESHOLD: Float = 0.02f
    private const val PURE_WHITE_LUMA_THRESHOLD: Float = 0.98f
    private const val MIN_EFFECTIVE_OKLAB_CHROMA: Float = 0.012f
    private const val FALLBACK_RARITY_ARGB: Int = 0xFF8E929B.toInt()

    // 标准典藏暖象牙卡纸的 OKLab 基准坐标（L ≈ 0.962, 极微暖偏）
    private const val BASE_MAT_OKLAB_L: Float = 0.962f
    private const val BASE_MAT_OKLAB_A: Float = 0.0004f
    private const val BASE_MAT_OKLAB_B: Float = 0.0042f

    /** 预计算标准典藏暖象牙卡纸安全回退结果。 */
    val STANDARD_IVORY_MAT_TINT: ArchivalMatTint = buildStandardIvoryFallback()

    /**
     * 计算无酸博物馆卡纸微色温自适应调色结果：
     * - 当输入为空、透明（`alpha < 16`）、纯黑、纯白、极低饱和中性灰或 `tintStrength` 非有限/非正时，
     *   严格回退至 [STANDARD_IVORY_MAT_TINT]；
     * - 有效彩色照片经 OKLab 色度衰减（保留比例 `<= 3.6% < 4%`）并抑制暗黄绿发浑倾向，输出通透高贵的
     *   微暖白/微冷白无酸卡纸与 45° 斜切纸芯受光/背光色。
     */
    fun computeArchivalMatTint(
        photoDominantArgb: Int?,
        tintStrength: Float = 1f,
    ): ArchivalMatTint {
        if (photoDominantArgb == null) return STANDARD_IVORY_MAT_TINT
        if (!tintStrength.isFinite() || tintStrength <= 0f) return STANDARD_IVORY_MAT_TINT

        val alpha = (photoDominantArgb ushr 24) and 0xFF
        if (alpha < MIN_OPAQUE_ALPHA) return STANDARD_IVORY_MAT_TINT

        val luma = computeRec601Luma(photoDominantArgb)
        if (luma <= PURE_BLACK_LUMA_THRESHOLD || luma >= PURE_WHITE_LUMA_THRESHOLD) {
            return STANDARD_IVORY_MAT_TINT
        }

        val sourceLab = AmbientAuraInterpolationContract.argbToOklab(photoDominantArgb)
        if (!sourceLab.l.isFinite() || !sourceLab.a.isFinite() || !sourceLab.b.isFinite()) {
            return STANDARD_IVORY_MAT_TINT
        }

        val sourceChroma = hypot(sourceLab.a.toDouble(), sourceLab.b.toDouble()).toFloat()
        if (!sourceChroma.isFinite() || sourceChroma < MIN_EFFECTIVE_OKLAB_CHROMA) {
            return STANDARD_IVORY_MAT_TINT
        }

        val clampedStrength = tintStrength.coerceIn(0f, 1f)
        val retention = (MAX_CHROMA_RETENTION_RATIO * clampedStrength).coerceIn(0f, MAX_CHROMA_RETENTION_RATIO)

        var deltaA = sourceLab.a * retention
        var deltaB = sourceLab.b * retention

        // 抑制暗黄绿区（OKLab a < 0 且 b > 0）向棉纸传递发浑的灰绿偏色
        if (deltaA < 0f && deltaB > 0f) {
            deltaA *= 0.50f
        }

        // 冷色照片温和抵消暖象牙基底的黄偏，呈现清透冷白无酸卡纸；暖色照片温和增强暖象牙呼吸感
        val baseBWeight = if (deltaB < 0f) 0.42f else 0.72f
        var outA = BASE_MAT_OKLAB_A + deltaA
        var outB = BASE_MAT_OKLAB_B * baseBWeight + deltaB

        // 硬上限封顶总色度 <= MAX_MAT_OKLAB_CHROMA（严格 < 0.04f）
        val rawChroma = hypot(outA.toDouble(), outB.toDouble()).toFloat()
        if (rawChroma > MAX_MAT_OKLAB_CHROMA && rawChroma > 1e-6f) {
            val scale = MAX_MAT_OKLAB_CHROMA / rawChroma
            outA *= scale
            outB *= scale
        }

        // 轻微呼应照片明度，同时确保卡纸在 OLED 深黑展厅保持高贵明亮与合规对比度
        val lumaNudge = ((sourceLab.l - 0.5f) * 0.012f * clampedStrength).coerceIn(-0.008f, 0.008f)
        val outL = (BASE_MAT_OKLAB_L + lumaNudge).coerceIn(0.950f, 0.972f)

        val matSurfaceArgb = AmbientAuraInterpolationContract.oklabToArgb(
            OklabColor(l = outL, a = outA, b = outB),
            alpha = 0xFF,
        )

        // 45° 内斜切纸芯高光：略亮于卡纸表面且色度更克制，捕捉展厅顶灯折角微光
        val bevelHighlightL = (outL + 0.014f).coerceAtMost(0.985f)
        val bevelCoreHighlightArgb = AmbientAuraInterpolationContract.oklabToArgb(
            OklabColor(l = bevelHighlightL, a = outA * 0.72f, b = outB * 0.72f),
            alpha = 0xFF,
        )

        // 45° 内斜切纸芯背光微嵌阴影：以深暖灰为基底微幅呼应照片冷暖
        val baseShadowLab = AmbientAuraInterpolationContract.argbToOklab(STANDARD_BEVEL_SHADOW_ARGB)
        val bevelCoreShadowArgb = AmbientAuraInterpolationContract.oklabToArgb(
            OklabColor(
                l = baseShadowLab.l.coerceIn(0.18f, 0.23f),
                a = baseShadowLab.a + outA * 0.28f,
                b = baseShadowLab.b + outB * 0.28f,
            ),
            alpha = 0xFF,
        )

        val finalLab = AmbientAuraInterpolationContract.argbToOklab(matSurfaceArgb)
        val finalChroma = hypot(finalLab.a.toDouble(), finalLab.b.toDouble()).toFloat()
        val contrast = computeWcagContrastRatio(matSurfaceArgb, OLED_GALLERY_BG_ARGB)

        // 将最终蓝黄轴 outB 映射至 PaperFiberShader 柔和暖度偏置 [0f, 0.35f]
        val warmth = ((outB + 0.008f) / 0.026f * 0.26f).coerceIn(0f, 0.35f)

        return ArchivalMatTint(
            matSurfaceArgb = matSurfaceArgb,
            bevelCoreHighlightArgb = bevelCoreHighlightArgb,
            bevelCoreShadowArgb = bevelCoreShadowArgb,
            recommendedPaperWarmth = warmth,
            retainedChroma = finalChroma,
            oledContrastRatio = contrast,
            isFallbackIvory = false,
        )
    }

    /**
     * 基于照片主色色相/明度/饱和度的确定性画框材质美学推荐（纯只读推荐，绝不覆盖用户已选材质）：
     * - 暖调人文 / 日落 / 玫瑰红棕 → [MuseumFrameStyle.WALNUT]（黑胡桃木）；
     * - 冷调建筑 / 夜景 / 钴蓝青灰 / 低明度暗夜 → [MuseumFrameStyle.MATTE_EBONY]（阳极黑曜石）；
     * - 复古暖金 / 胶片 / 暖橄榄香槟 → [MuseumFrameStyle.BRUSHED_BRONZE]（拉丝青铜）。
     */
    fun recommendFrameMaterialForPhoto(
        photoDominantArgb: Int?,
    ): FrameMaterialRecommendation {
        if (photoDominantArgb == null) {
            return neutralRecommendation(MuseumFrameStyle.WALNUT, confidence = 0.35f)
        }
        val alpha = (photoDominantArgb ushr 24) and 0xFF
        if (alpha < MIN_OPAQUE_ALPHA) {
            return neutralRecommendation(MuseumFrameStyle.WALNUT, confidence = 0.35f)
        }

        val r = ((photoDominantArgb ushr 16) and 0xFF) / 255f
        val g = ((photoDominantArgb ushr 8) and 0xFF) / 255f
        val b = (photoDominantArgb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val sat = if (maxC > 0.001f) delta / maxC else 0f
        val luma = 0.299f * r + 0.587f * g + 0.114f * b

        // 极亮近白纯色输入：低置信度中性回退
        if (luma >= PURE_WHITE_LUMA_THRESHOLD && sat < 0.06f) {
            return neutralRecommendation(MuseumFrameStyle.WALNUT, confidence = 0.35f)
        }

        // 极暗纯黑 / 深邃暗夜输入：优先推荐阳极黑曜石衬托深空质感
        if (luma <= PURE_BLACK_LUMA_THRESHOLD) {
            return buildRecommendation(
                style = MuseumFrameStyle.MATTE_EBONY,
                tone = PhotoColorTone.COOL_ARCHITECTURAL,
                confidence = 0.52f,
            )
        }

        val hueDeg = computeHueDegrees(r, g, b, maxC, delta)

        // 低饱和黑白 / 银盐中性片：冷灰建筑感推荐阳极黑曜石，暖灰人文感推荐黑胡桃木
        if (sat < 0.10f) {
            return if (b >= r - 0.01f || luma < 0.34f) {
                buildRecommendation(
                    style = MuseumFrameStyle.MATTE_EBONY,
                    tone = PhotoColorTone.COOL_ARCHITECTURAL,
                    confidence = 0.62f,
                )
            } else {
                buildRecommendation(
                    style = MuseumFrameStyle.WALNUT,
                    tone = PhotoColorTone.WARM_HUMANIST,
                    confidence = 0.60f,
                )
            }
        }

        // 1. 冷调建筑 / 夜景 / 钴蓝 / 靛青（165°..285°）或非暖色极低明度暗夜
        if (hueDeg in 165f..285f || (luma < 0.20f && hueDeg !in 12f..58f)) {
            val conf = (0.72f + sat * 0.22f).coerceIn(0.65f, 0.94f)
            return buildRecommendation(
                style = MuseumFrameStyle.MATTE_EBONY,
                tone = PhotoColorTone.COOL_ARCHITECTURAL,
                confidence = conf,
            )
        }

        // 2. 复古暖金 / 胶片 / 香槟琥珀 / 暖橄榄绿（38°..135°，或中高明度柔暖米金 28°..65°）
        val isVintageGoldenFilm = hueDeg in 38f..135f ||
            (hueDeg in 28f..65f && sat in 0.12f..0.48f && luma >= 0.42f)
        if (isVintageGoldenFilm) {
            val conf = (0.70f + sat * 0.20f).coerceIn(0.64f, 0.92f)
            return buildRecommendation(
                style = MuseumFrameStyle.BRUSHED_BRONZE,
                tone = PhotoColorTone.VINTAGE_BRONZE_FILM,
                confidence = conf,
            )
        }

        // 3. 偏冷松青绿（135°..165°）推荐阳极黑曜石，衬托清冷深邃感
        if (hueDeg in 135f..165f) {
            val conf = (0.68f + sat * 0.18f).coerceIn(0.62f, 0.88f)
            return buildRecommendation(
                style = MuseumFrameStyle.MATTE_EBONY,
                tone = PhotoColorTone.COOL_ARCHITECTURAL,
                confidence = conf,
            )
        }

        // 4. 暖调人文 / 日落橙红 / 砖红 / 玫瑰暖紫（< 38° 或 > 285°）→ 推荐黑胡桃木
        val conf = (0.74f + sat * 0.20f).coerceIn(0.68f, 0.95f)
        return buildRecommendation(
            style = MuseumFrameStyle.WALNUT,
            tone = PhotoColorTone.WARM_HUMANIST,
            confidence = conf,
        )
    }

    /**
     * 协调杂志风展品详情页左侧 `2.dp` 稀有度竖色标与深空氛围光在 OLED `#010102` 上的层次关系：
     * - 对稀有度竖色标执行防荧光饱和度封顶（`<= 0.62f`）与明度收敛（OKLab `L` 落于 `[0.46f, 0.84f]`），
     *   既保证暗黑底纸上清晰可辨（高对比度），又绝不产生廉价荧光感；
     * - 竖色标底部轻柔融合 `<= 12%` 深空氛围光色温，建立杂志跨页左副栏与主图的色彩呼吸感；
     * - 同步将深空氛围光通过 `AmbientAuraInterpolationContract.clampOledSafeAuraArgb` 封顶并收敛透明度至 `[0.06f, 0.13f]`。
     */
    fun computeEditorialAccentHarmony(
        rarityPrimaryArgb: Int,
        raritySecondaryArgb: Int,
        ambientAuraArgb: Int?,
        rarityTierIndex: Int = 1,
    ): EditorialAccentHarmony {
        val safePrimary = sanitizeAccentInput(rarityPrimaryArgb)
        val safeSecondary = sanitizeAccentInput(raritySecondaryArgb, fallback = safePrimary)
        val safeTier = rarityTierIndex.coerceIn(1, 7)

        val softenedTop = refineMineralPigmentForOled(safeSecondary)
        val softenedBase = refineMineralPigmentForOled(safePrimary)

        val validAuraArgb = ambientAuraArgb?.takeIf { ((it ushr 24) and 0xFF) >= MIN_OPAQUE_ALPHA }
        val safeAmbientGlowArgb = AmbientAuraInterpolationContract.clampOledSafeAuraArgb(
            argb = validAuraArgb ?: AmbientAuraInterpolationContract.FALLBACK_PALETTE.primaryArgb,
            maxLuma = AmbientAuraInterpolationContract.PRIMARY_MAX_LUMA,
            maxSaturation = AmbientAuraInterpolationContract.MAX_AURA_SATURATION,
        )

        // 竖色标底部向氛围光轻柔收敛 10%，在保留稀有度本色的同时与环境光自然融合
        val harmonizedBottom = if (validAuraArgb != null) {
            val blended = AmbientAuraInterpolationContract.lerpColorOklab(
                fromArgb = softenedBase,
                toArgb = safeAmbientGlowArgb,
                fraction = 0.10f.coerceAtMost(MAX_ACCENT_AURA_HARMONY_BLEND),
            )
            refineMineralPigmentForOled(blended, minL = 0.44f, maxL = 0.80f)
        } else {
            softenedBase
        }

        // 若稀有度色标与氛围光色相距离较大，略微收低氛围光透明度以避免 OLED 视觉冲突
        val topLab = AmbientAuraInterpolationContract.argbToOklab(softenedTop)
        val auraLab = AmbientAuraInterpolationContract.argbToOklab(safeAmbientGlowArgb)
        val chromaDistance = hypot(
            (topLab.a - auraLab.a).toDouble(),
            (topLab.b - auraLab.b).toDouble(),
        ).toFloat()
        val clashDamp = (chromaDistance * 0.12f).coerceIn(0f, 0.03f)
        val tierSubtleBoost = ((safeTier - 1) * 0.004f).coerceIn(0f, 0.024f)
        val ambientAlpha = (0.105f + tierSubtleBoost - clashDamp)
            .coerceIn(MIN_EDITORIAL_AMBIENT_ALPHA, MAX_EDITORIAL_AMBIENT_ALPHA)

        val contrastOnOled = computeWcagContrastRatio(softenedTop, OLED_GALLERY_BG_ARGB)

        return EditorialAccentHarmony(
            rarityBarTopArgb = softenedTop,
            rarityBarBottomArgb = harmonizedBottom,
            ambientGlowArgb = safeAmbientGlowArgb,
            ambientGlowAlpha = ambientAlpha,
            rarityBarContrastOnOled = contrastOnOled,
        )
    }

    /**
     * 计算两种 sRGB 颜色的 WCAG 2.1 对比度（范围 `[1f, 21f]`）。
     */
    fun computeWcagContrastRatio(foregroundArgb: Int, backgroundArgb: Int): Float {
        val l1 = computeWcagRelativeLuminance(foregroundArgb)
        val l2 = computeWcagRelativeLuminance(backgroundArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return ((lighter + 0.05f) / (darker + 0.05f)).coerceIn(1f, 21f)
    }

    /**
     * 计算 sRGB 颜色的 WCAG 2.1 相对亮度（范围 `[0f, 1f]`）。
     */
    fun computeWcagRelativeLuminance(argb: Int): Float {
        val r = AmbientAuraInterpolationContract.srgbChannelToLinear(((argb ushr 16) and 0xFF) / 255f)
        val g = AmbientAuraInterpolationContract.srgbChannelToLinear(((argb ushr 8) and 0xFF) / 255f)
        val b = AmbientAuraInterpolationContract.srgbChannelToLinear((argb and 0xFF) / 255f)
        return (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
    }

    private fun buildStandardIvoryFallback(): ArchivalMatTint {
        val lab = AmbientAuraInterpolationContract.argbToOklab(STANDARD_IVORY_MAT_ARGB)
        val chroma = hypot(lab.a.toDouble(), lab.b.toDouble()).toFloat()
        val contrast = computeWcagContrastRatio(STANDARD_IVORY_MAT_ARGB, OLED_GALLERY_BG_ARGB)
        return ArchivalMatTint(
            matSurfaceArgb = STANDARD_IVORY_MAT_ARGB,
            bevelCoreHighlightArgb = STANDARD_IVORY_BEVEL_HIGHLIGHT_ARGB,
            bevelCoreShadowArgb = STANDARD_BEVEL_SHADOW_ARGB,
            recommendedPaperWarmth = 0.14f,
            retainedChroma = chroma,
            oledContrastRatio = contrast,
            isFallbackIvory = true,
        )
    }

    private fun neutralRecommendation(
        style: MuseumFrameStyle,
        confidence: Float,
    ): FrameMaterialRecommendation = buildRecommendation(
        style = style,
        tone = PhotoColorTone.NEUTRAL_ARCHIVAL,
        confidence = confidence,
    )

    private fun buildRecommendation(
        style: MuseumFrameStyle,
        tone: PhotoColorTone,
        confidence: Float,
    ): FrameMaterialRecommendation {
        val theme = when (style) {
            MuseumFrameStyle.WALNUT -> ExhibitMatTheme.CREAM_OAK
            MuseumFrameStyle.MATTE_EBONY -> ExhibitMatTheme.PURE_MINIMAL
            MuseumFrameStyle.BRUSHED_BRONZE -> ExhibitMatTheme.MINT_SALT
        }
        return FrameMaterialRecommendation(
            recommendedStyle = style,
            recommendedTheme = theme,
            harmonyTone = tone,
            confidence = confidence.coerceIn(0f, 1f),
        )
    }

    private fun sanitizeAccentInput(argb: Int, fallback: Int = FALLBACK_RARITY_ARGB): Int {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < MIN_OPAQUE_ALPHA) return fallback
        val luma = computeRec601Luma(argb)
        if (luma <= 0.03f) return fallback
        return (0xFF shl 24) or (argb and 0x00FFFFFF)
    }

    /**
     * 将稀有度竖色标柔化为暗黑 OLED 屏幕下的高级矿物/贵金属色阶：
     * 封顶过饱和荧光色，并将 OKLab 感知明度约束在 `[minL, maxL]`。
     */
    private fun refineMineralPigmentForOled(
        argb: Int,
        minL: Float = 0.48f,
        maxL: Float = 0.84f,
    ): Int {
        var r = ((argb ushr 16) and 0xFF) / 255f
        var g = ((argb ushr 8) and 0xFF) / 255f
        var b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val sat = if (maxC > 0.001f) (maxC - minC) / maxC else 0f
        if (sat > MAX_EDITORIAL_ACCENT_SATURATION && sat > 0.001f) {
            val scale = MAX_EDITORIAL_ACCENT_SATURATION / sat
            val lumaKeep = 0.299f * r + 0.587f * g + 0.114f * b
            r = (lumaKeep + (r - lumaKeep) * scale).coerceIn(0f, 1f)
            g = (lumaKeep + (g - lumaKeep) * scale).coerceIn(0f, 1f)
            b = (lumaKeep + (b - lumaKeep) * scale).coerceIn(0f, 1f)
        }

        val desaturatedArgb = packOpaqueArgb(
            (r * 255f).roundToInt().coerceIn(0, 255),
            (g * 255f).roundToInt().coerceIn(0, 255),
            (b * 255f).roundToInt().coerceIn(0, 255),
        )
        val lab = AmbientAuraInterpolationContract.argbToOklab(desaturatedArgb)
        val clampedL = lab.l.coerceIn(minL, maxL)
        val maxChroma = 0.135f
        val c = sqrt(lab.a * lab.a + lab.b * lab.b)
        val chromaScale = if (c > maxChroma && c > 1e-6f) maxChroma / c else 1f
        return AmbientAuraInterpolationContract.oklabToArgb(
            OklabColor(l = clampedL, a = lab.a * chromaScale, b = lab.b * chromaScale),
            alpha = 0xFF,
        )
    }

    private fun computeRec601Luma(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    private fun computeHueDegrees(r: Float, g: Float, b: Float, maxC: Float, delta: Float): Float {
        if (delta <= 0.0001f) return 0f
        val raw = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        }
        val deg = raw * 60f
        return if (deg < 0f) deg + 360f else deg
    }

    private fun packOpaqueArgb(red: Int, green: Int, blue: Int): Int =
        (0xFF shl 24) or ((red and 0xFF) shl 16) or ((green and 0xFF) shl 8) or (blue and 0xFF)
}

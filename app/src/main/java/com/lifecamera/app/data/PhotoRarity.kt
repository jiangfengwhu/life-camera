package com.lifecamera.app.data

import androidx.compose.ui.graphics.Color

/**
 * 7 级暗调矿物 / 暗房色标 / 贵金属照片评级稀有度体系（在 `#010102` 纯黑劳斯莱斯星空顶下极度克制高级）：
 * 普通 → 高级 → 稀有 → 神器 → 史诗 → 传说 → 神话。
 *
 * 视觉原则：
 * - 照片画面绝对零遮挡（四角与画面内绝不贴任何文字角标或浮层标签）；
 * - 所有光晕与细边克制收束于画框外底边微色点、内衬极细边与画框背后极弱环境漫反射（`ambientGlowAlpha <= 0.17f`）。
 */
enum class PhotoRarity(
    val tierIndex: Int,
    val displayName: String,
    val englishCode: String,
    val pigmentLabel: String,
    val primaryColor: Color,
    val secondaryColor: Color,
    val prismColors: List<Color>,
    val dotDiameterDp: Float,
    val dotAlpha: Float,
    val isDiamondDot: Boolean,
    val innerLinerWidthDp: Float,
    val innerLinerAlpha: Float,
    val ambientGlowAlpha: Float,
    val sweepCycleSeconds: Float,
    val minRateScore: Float,
) {
    COMMON(
        tierIndex = 1,
        displayName = "普通",
        englishCode = "COMMON",
        pigmentLabel = "银盐雾灰",
        primaryColor = Color(0xFF8E929B),
        secondaryColor = Color(0xFF8E929B),
        prismColors = listOf(Color(0xFF8E929B)),
        dotDiameterDp = 3.0f,
        dotAlpha = 0.48f,
        isDiamondDot = false,
        innerLinerWidthDp = 0.0f,
        innerLinerAlpha = 0.0f,
        ambientGlowAlpha = 0.0f,
        sweepCycleSeconds = 0.0f,
        minRateScore = 0.00f,
    ),
    UNCOMMON(
        tierIndex = 2,
        displayName = "高级",
        englishCode = "UNCOMMON",
        pigmentLabel = "暗房青釉",
        primaryColor = Color(0xFF6E9E8D),
        secondaryColor = Color(0xFF6E9E8D),
        prismColors = listOf(Color(0xFF6E9E8D)),
        dotDiameterDp = 3.5f,
        dotAlpha = 0.72f,
        isDiamondDot = false,
        innerLinerWidthDp = 0.60f,
        innerLinerAlpha = 0.26f,
        ambientGlowAlpha = 0.0f,
        sweepCycleSeconds = 0.0f,
        minRateScore = 0.42f,
    ),
    RARE(
        tierIndex = 3,
        displayName = "稀有",
        englishCode = "RARE",
        pigmentLabel = "钴蓝星尘",
        primaryColor = Color(0xFF5E83B8),
        secondaryColor = Color(0xFF7FA3D4),
        prismColors = listOf(Color(0xFF5E83B8), Color(0xFF7FA3D4)),
        dotDiameterDp = 4.0f,
        dotAlpha = 0.82f,
        isDiamondDot = false,
        innerLinerWidthDp = 0.80f,
        innerLinerAlpha = 0.38f,
        ambientGlowAlpha = 0.0f,
        sweepCycleSeconds = 0.0f,
        minRateScore = 0.54f,
    ),
    ARTIFACT(
        tierIndex = 4,
        displayName = "神器",
        englishCode = "ARTIFACT",
        pigmentLabel = "烟熏紫晶",
        primaryColor = Color(0xFF8F73B5),
        secondaryColor = Color(0xFFA98ED0),
        prismColors = listOf(Color(0xFF8F73B5), Color(0xFFA98ED0)),
        dotDiameterDp = 4.0f,
        dotAlpha = 0.86f,
        isDiamondDot = true,
        innerLinerWidthDp = 0.85f,
        innerLinerAlpha = 0.45f,
        ambientGlowAlpha = 0.11f,
        sweepCycleSeconds = 0.0f,
        minRateScore = 0.66f,
    ),
    EPIC(
        tierIndex = 5,
        displayName = "史诗",
        englishCode = "EPIC",
        pigmentLabel = "琥珀古铜",
        primaryColor = Color(0xFFC8925A),
        secondaryColor = Color(0xFFE0B47A),
        prismColors = listOf(Color(0xFFC8925A), Color(0xFFE0B47A)),
        dotDiameterDp = 4.0f,
        dotAlpha = 0.90f,
        isDiamondDot = false,
        innerLinerWidthDp = 1.00f,
        innerLinerAlpha = 0.54f,
        ambientGlowAlpha = 0.14f,
        sweepCycleSeconds = 0.0f,
        minRateScore = 0.76f,
    ),
    LEGENDARY(
        tierIndex = 6,
        displayName = "传说",
        englishCode = "LEGENDARY",
        pigmentLabel = "绯红漆金",
        primaryColor = Color(0xFFC8645B),
        secondaryColor = Color(0xFFE0B472),
        prismColors = listOf(Color(0xFFC8645B), Color(0xFFE0B472)),
        dotDiameterDp = 4.0f,
        dotAlpha = 0.92f,
        isDiamondDot = false,
        innerLinerWidthDp = 1.00f,
        innerLinerAlpha = 0.62f,
        ambientGlowAlpha = 0.16f,
        sweepCycleSeconds = 6.0f,
        minRateScore = 0.85f,
    ),
    MYTHIC(
        tierIndex = 7,
        displayName = "神话",
        englishCode = "MYTHIC",
        pigmentLabel = "珍珠母贝虹彩",
        primaryColor = Color(0xFFEEF1FA),
        secondaryColor = Color(0xFFC6E6EC),
        prismColors = listOf(
            Color(0xFFEEF1FA), // 380nm 冷月白
            Color(0xFFC6E6EC), // 445nm 淡青珠光
            Color(0xFFDCD4F0), // 485nm 微薰衣草珠光
            Color(0xFFF2DDD2), // 520nm 微粉金母贝
        ),
        dotDiameterDp = 4.0f,
        dotAlpha = 0.95f,
        isDiamondDot = false,
        innerLinerWidthDp = 1.00f,
        innerLinerAlpha = 0.68f,
        ambientGlowAlpha = 0.17f,
        sweepCycleSeconds = 8.0f,
        minRateScore = 0.93f,
    );

    companion object {
        /** 后台评分尚未返回时的银灰微呼吸兜底色。 */
        val PENDING_DOT_COLOR: Color = Color(0xFF8E929B)

        /** 7 格评级标尺的常量几何规格（对标 Darkroom / Halide / Marathon 极克制刻度）。 */
        const val SCALE_SEGMENT_COUNT: Int = 7
        const val SCALE_SEGMENT_WIDTH_DP: Float = 16f
        const val SCALE_SEGMENT_HEIGHT_DP: Float = 2.5f
        const val SCALE_SEGMENT_SPACING_DP: Float = 3f
        const val FRAME_BOTTOM_DOT_OFFSET_DP: Float = 10f

        /** Lv.7 神话级薄膜干涉珍珠母贝光谱波段（Maxime Heckel Thin-Film + IQ Cosine Palette）。 */
        const val THIN_FILM_MIN_NM: Float = 380f
        const val THIN_FILM_MAX_NM: Float = 520f
        const val THIN_FILM_MAX_SATURATION: Float = 0.24f

        /**
         * 采样 380nm–520nm 极低饱和度珍珠母贝薄膜干涉虹彩（冷月白 → 淡青 → 微薰衣草 → 微粉金）：
         * 基于 Inigo Quilez Cosine Palette `a + b * cos(2π(c * t + d))`，克制不刺眼。
         */
        fun sampleThinFilmIridescence(phase: Float): Color {
            val t = ((phase % 1f) + 1f) % 1f
            val twoPi = (2.0 * kotlin.math.PI).toFloat()
            val r = (0.875f + 0.085f * kotlin.math.cos(twoPi * (t + 0.02f))).coerceIn(0f, 1f)
            val g = (0.878f + 0.068f * kotlin.math.cos(twoPi * (t + 0.34f))).coerceIn(0f, 1f)
            val b = (0.912f + 0.072f * kotlin.math.cos(twoPi * (t + 0.62f))).coerceIn(0f, 1f)
            return Color(red = r, green = g, blue = b, alpha = 1f)
        }

        fun fromKey(raw: String?): PhotoRarity = when (raw?.trim()?.lowercase()) {
            "common", "vellum" -> COMMON
            "uncommon" -> UNCOMMON
            "rare", "gilded" -> RARE
            "artifact" -> ARTIFACT
            "epic", "obsidian" -> EPIC
            "legendary", "prismatic", "celestial" -> LEGENDARY
            "mythic" -> MYTHIC
            else -> COMMON
        }

        fun fromRateScore(score: Float): PhotoRarity {
            val s = score.coerceIn(0f, 1f)
            return entries.lastOrNull { s >= it.minRateScore } ?: COMMON
        }
    }
}

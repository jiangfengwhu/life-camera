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
        pigmentLabel = "月光棱镜",
        primaryColor = Color(0xFFE8EBF5),
        secondaryColor = Color(0xFFC5D8F2),
        prismColors = listOf(
            Color(0xFFE8EBF5),
            Color(0xFFC5D8F2),
            Color(0xFFE3C7E8),
            Color(0xFFF2DFC2),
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

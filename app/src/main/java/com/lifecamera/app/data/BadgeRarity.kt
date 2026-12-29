package com.lifecamera.app.data

import androidx.compose.ui.graphics.Color

/**
 * 7 级场景徽章稀有度体系（按获取难度严格递增）：
 * 普通 → 高级 → 稀有 → 神器 → 史诗 → 传说 → 神话。
 * 统一驱动 3D PBR 铸币金属色温、侧壁厚棱、徽章陈列盘边框以及同构分色获取仪式光效。
 */
enum class BadgeRarity(
    val displayName: String,
    val englishCode: String,
    val materialLabel: String,
    val metalBase: Color,
    val highlightRim: Color,
    val shadowEdge: Color,
    val auraPrimary: Color,
    val auraSecondary: Color,
    val sparkleColor: Color,
    val plaqueBorder: Color,
    val prismFactor: Float,
    val minTriggerScore: Float,
) {
    COMMON(
        displayName = "普通",
        englishCode = "COMMON",
        materialLabel = "缎面精钢银",
        metalBase = Color(0xFFC8C4BC),
        highlightRim = Color(0xFFF4F1EA),
        shadowEdge = Color(0xFF7E7970),
        auraPrimary = Color(0xFFD8D3C8),
        auraSecondary = Color(0xFF9FA4AD),
        sparkleColor = Color(0xFFF5F2EB),
        plaqueBorder = Color(0xFFB8B2A6),
        prismFactor = 0.00f,
        minTriggerScore = 0.62f,
    ),
    UNCOMMON(
        displayName = "高级",
        englishCode = "UNCOMMON",
        materialLabel = "苍翠古铜绿",
        metalBase = Color(0xFF58A889),
        highlightRim = Color(0xFFB6F2D9),
        shadowEdge = Color(0xFF245B47),
        auraPrimary = Color(0xFF46C99B),
        auraSecondary = Color(0xFF2A8C72),
        sparkleColor = Color(0xFFC8FFE8),
        plaqueBorder = Color(0xFF4AA382),
        prismFactor = 0.06f,
        minTriggerScore = 0.66f,
    ),
    RARE(
        displayName = "稀有",
        englishCode = "RARE",
        materialLabel = "晴空钴蓝珐琅",
        metalBase = Color(0xFF4A8FE7),
        highlightRim = Color(0xFFB8DCFF),
        shadowEdge = Color(0xFF1C4887),
        auraPrimary = Color(0xFF3B8BFF),
        auraSecondary = Color(0xFF63C5FF),
        sparkleColor = Color(0xFFD6EEFF),
        plaqueBorder = Color(0xFF4889DE),
        prismFactor = 0.14f,
        minTriggerScore = 0.70f,
    ),
    ARTIFACT(
        displayName = "神器",
        englishCode = "ARTIFACT",
        materialLabel = "绛紫星辉鎏银",
        metalBase = Color(0xFF9B6BE8),
        highlightRim = Color(0xFFE3C9FF),
        shadowEdge = Color(0xFF4A2585),
        auraPrimary = Color(0xFFA46CFF),
        auraSecondary = Color(0xFFE06CE8),
        sparkleColor = Color(0xFFF0DBFF),
        plaqueBorder = Color(0xFF9664E0),
        prismFactor = 0.26f,
        minTriggerScore = 0.74f,
    ),
    EPIC(
        displayName = "史诗",
        englishCode = "EPIC",
        materialLabel = "暮金熔铜琥珀",
        metalBase = Color(0xFFE28B3C),
        highlightRim = Color(0xFFFFE0B2),
        shadowEdge = Color(0xFF874512),
        auraPrimary = Color(0xFFFF8C2B),
        auraSecondary = Color(0xFFFF5733),
        sparkleColor = Color(0xFFFFE7C2),
        plaqueBorder = Color(0xFFDB8334),
        prismFactor = 0.42f,
        minTriggerScore = 0.78f,
    ),
    LEGENDARY(
        displayName = "传说",
        englishCode = "LEGENDARY",
        materialLabel = "炽日皇冠鎏金",
        metalBase = Color(0xFFF0BC42),
        highlightRim = Color(0xFFFFF5C2),
        shadowEdge = Color(0xFF96680B),
        auraPrimary = Color(0xFFFFCC33),
        auraSecondary = Color(0xFFFF8F1F),
        sparkleColor = Color(0xFFFFF8D6),
        plaqueBorder = Color(0xFFE8B236),
        prismFactor = 0.64f,
        minTriggerScore = 0.83f,
    ),
    MYTHIC(
        displayName = "神话",
        englishCode = "MYTHIC",
        materialLabel = "极光棱镜白金",
        metalBase = Color(0xFFF5E6F0),
        highlightRim = Color(0xFFFFFFFF),
        shadowEdge = Color(0xFF7A5C8F),
        auraPrimary = Color(0xFFFF5EA8),
        auraSecondary = Color(0xFF4CE8FF),
        sparkleColor = Color(0xFFFFF7FF),
        plaqueBorder = Color(0xFFF2C6DE),
        prismFactor = 1.00f,
        minTriggerScore = 0.88f,
    );

    /**
     * 仪式舞台与鉴赏卡片的稀有度胶囊文案（如 `稀有 · RARE`）。
     */
    fun capsuleLabel(): String = "$displayName · $englishCode"

    companion object {
        /**
         * 解析稀有度键名，同时向后兼容历史存档中的旧键（`vellum`、`gilded`、`obsidian`、`prismatic`、`celestial`）。
         */
        fun fromKey(raw: String?): BadgeRarity = when (raw?.trim()?.lowercase()) {
            "common", "vellum" -> COMMON
            "uncommon" -> UNCOMMON
            "rare", "gilded" -> RARE
            "artifact" -> ARTIFACT
            "epic", "obsidian" -> EPIC
            "legendary", "prismatic", "celestial" -> LEGENDARY
            "mythic" -> MYTHIC
            else -> COMMON
        }
    }
}

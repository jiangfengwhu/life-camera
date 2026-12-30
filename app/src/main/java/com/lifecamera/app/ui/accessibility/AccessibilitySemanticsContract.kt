package com.lifecamera.app.ui.accessibility

/**
 * 全应用 TalkBack 无障碍语义与 48dp 隐形触控热区人机工学契约（纯 Kotlin，支持直接单元测试）。
 *
 * 严格遵循 Android Material 无障碍交互规范：
 * 1. 所有可点击交互控件的物理触控热区不小于 48dp × 48dp，同时不改变视觉比例与精致度；
 * 2. 所有朗读文案均使用自然简练的现代中文口语，不暴露内部技术术语与分制打分；
 * 3. 对异常边界输入（负数、NaN、非有限值、空字符串、越界索引）提供安全兜底。
 */
object AccessibilitySemanticsContract {

    /** Android 无障碍最低建议触控热区边长（dp）。 */
    const val MIN_TOUCH_TARGET_DP: Float = 48f

    /** 3D 扑克卡组自定义无障碍动作标签：切换至上一张照片。 */
    const val ACTION_PREVIOUS_CARD: String = "上一张"

    /** 3D 扑克卡组自定义无障碍动作标签：切换至下一张照片。 */
    const val ACTION_NEXT_CARD: String = "下一张"

    /** 3D 扑克卡组自定义无障碍动作标签：打开当前焦点展品详情页。 */
    const val ACTION_OPEN_EXHIBIT_DETAIL: String = "查看展品详情"

    /** 展品详情页自定义无障碍动作标签：切换至上一张展品。 */
    const val ACTION_PREVIOUS_EXHIBIT: String = "上一张展品"

    /** 展品详情页自定义无障碍动作标签：切换至下一张展品。 */
    const val ACTION_NEXT_EXHIBIT: String = "下一张展品"

    /** 过滤意外传入的百分制斜杠分数片段（避免播报机械打分）。 */
    private val SCORE_DENOMINATOR_REGEX = Regex("\\d*\\s*/\\s*10{2}")

    /**
     * 计算将视觉宽高扩展至 48dp 最低热区所需的单侧水平与垂直隐形扩展量（dp）。
     *
     * @param visualWidthDp 控件视觉宽度（dp）
     * @param visualHeightDp 控件视觉高度（dp）
     * @return Pair(水平单侧扩展量dp, 垂直单侧扩展量dp)，两个分量均保证非负且有限。
     */
    fun computeTouchTargetExpansionDp(
        visualWidthDp: Float,
        visualHeightDp: Float,
    ): Pair<Float, Float> {
        val safeWidth = if (visualWidthDp.isFinite() && visualWidthDp >= 0f) visualWidthDp else 0f
        val safeHeight = if (visualHeightDp.isFinite() && visualHeightDp >= 0f) visualHeightDp else 0f
        val horizontalPerSide = ((MIN_TOUCH_TARGET_DP - safeWidth).coerceAtLeast(0f)) * 0.5f
        val verticalPerSide = ((MIN_TOUCH_TARGET_DP - safeHeight).coerceAtLeast(0f)) * 0.5f
        return horizontalPerSide to verticalPerSide
    }

    /**
     * 判断给定物理触控尺寸是否符合 48dp × 48dp 最低人机工学热区规范。
     */
    fun isCompliantTouchTarget(widthDp: Float, heightDp: Float): Boolean {
        if (!widthDp.isFinite() || !heightDp.isFinite()) return false
        return widthDp >= MIN_TOUCH_TARGET_DP - 1e-4f && heightDp >= MIN_TOUCH_TARGET_DP - 1e-4f
    }

    /**
     * 构建 3D 扑克卡组前景焦点卡片的 TalkBack 中文朗读描述。
     *
     * 示例：`第 3 张，共 12 张，黄昏海风，稀有度：卓越，2026-12-29`
     */
    fun buildDeckCardDescription(
        index: Int,
        totalCount: Int,
        title: String,
        rarityLabel: String,
        dateLabel: String,
    ): String {
        val safeTotal = totalCount.coerceAtLeast(1)
        val safeIndex = index.coerceIn(0, safeTotal - 1)
        val cleanTitle = title.trim().ifEmpty { "未命名照片" }
        val cleanRarity = sanitizeSpokenText(rarityLabel)
        val cleanDate = dateLabel.trim()

        val parts = mutableListOf(
            "第 ${safeIndex + 1} 张，共 $safeTotal 张",
            cleanTitle,
        )
        if (cleanRarity.isNotEmpty()) {
            parts.add("稀有度：$cleanRarity")
        }
        if (cleanDate.isNotEmpty()) {
            parts.add(cleanDate)
        }
        return parts.joinToString(separator = "，")
    }

    /**
     * 构建相机硬件控件（快门、闪光灯、双摄、滚轮、滑块等）的无障碍语义描述。
     *
     * 示例：`闪光灯，当前已开启`、`焦距滑块，当前倍率，2.0x`
     */
    fun buildCameraControlDescription(
        controlName: String,
        stateLabel: String,
        valueLabel: String? = null,
    ): String {
        val cleanName = controlName.trim().ifEmpty { "相机控件" }
        val cleanState = stateLabel.trim()
        val cleanValue = valueLabel?.trim().orEmpty()

        val parts = mutableListOf(cleanName)
        if (cleanState.isNotEmpty()) {
            parts.add(cleanState)
        }
        if (cleanValue.isNotEmpty()) {
            parts.add(cleanValue)
        }
        return parts.joinToString(separator = "，")
    }

    /**
     * 构建展品详情页 PBR 画框材质色票的无障碍语义描述。
     *
     * 示例：`黑胡桃木画框，当前已选中`、`拉丝青铜画框，点击切换`
     */
    fun buildFrameSwatchDescription(
        materialName: String,
        isSelected: Boolean,
    ): String {
        val cleanMaterial = materialName.trim().ifEmpty { "默认" }
        val materialTitle = if (cleanMaterial.endsWith("画框")) cleanMaterial else "${cleanMaterial}画框"
        val status = if (isSelected) "当前已选中" else "点击切换"
        return "$materialTitle，$status"
    }

    /**
     * 构建展品详情页顶部展品位次的 TalkBack 自然中文朗读描述。
     *
     * 示例：`第 3 张，共 12 张展品`
     */
    fun buildExhibitPositionDescription(
        index: Int,
        totalCount: Int,
    ): String {
        val safeTotal = totalCount.coerceAtLeast(1)
        val safeIndex = index.coerceIn(0, safeTotal - 1)
        return "第 ${safeIndex + 1} 张，共 $safeTotal 张展品"
    }

    /**
     * 构建 7 阶照片评级与白话评语的合并朗读描述。
     *
     * 示例：`珍藏档，色彩层次极具胶片呼吸感`
     */
    fun buildRatingSummaryDescription(
        rarityLabel: String,
        comment: String,
    ): String {
        val cleanRarity = sanitizeSpokenText(rarityLabel)
        val cleanComment = sanitizeSpokenText(comment)

        val rarityPart = when {
            cleanRarity.isEmpty() -> ""
            cleanRarity.endsWith("档") -> cleanRarity
            else -> "${cleanRarity}档"
        }

        return when {
            rarityPart.isNotEmpty() && cleanComment.isNotEmpty() -> "$rarityPart，$cleanComment"
            rarityPart.isNotEmpty() -> rarityPart
            cleanComment.isNotEmpty() -> cleanComment
            else -> "照片评级"
        }
    }

    private fun sanitizeSpokenText(raw: String): String {
        return raw
            .replace(SCORE_DENOMINATOR_REGEX, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('，', ',', '。', '；', ';')
    }
}

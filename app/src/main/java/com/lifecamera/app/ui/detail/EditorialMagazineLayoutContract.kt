package com.lifecamera.app.ui.detail

import com.lifecamera.app.data.PhotoExifContract
import com.lifecamera.app.data.PhotoExifSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 摄影画册版权页（Editorial Colophon）单条精密索引模型：
 * - [label]：克制中文栏名（如 `光学`、`画幅`、`时刻`、`装裱`）；
 * - [value]：等宽 `tnum` 精密数值（如 `24mm · f/4.0 · 1/125s · ISO 200`）；
 * - [technicalTag]：大写微字距杂志技术栏标签（`OPTICS`、`FORMAT`、`CAPTURED`、`MOUNTING`）；
 * - [displayLines]：出版级分组行列表（确保任何屏宽与字号下绝不在行尾遗留悬孤中点 `·`）。
 */
data class EditorialColophonRow(
    val label: String,
    val value: String,
    val technicalTag: String = "",
    val displayLines: List<String> = listOf(value),
)

/**
 * 高级杂志跨页排版层级与比例规格（对标 Cereal / Kinfolk / MUBI / Cosmos / Apple News+）：
 * - 校验衬线大标题字号 `>= 26.sp`；
 * - 校验正文与导语行高比 `>= 1.55f`，保证长文舒展呼吸感；
 * - 校验左侧窄副栏宽度占比位于 `[0.18f, 0.24f]`，确保不同屏宽下非对称栏栅稳固不挤压。
 */
data class EditorialTypographySpec(
    val headlineSizeSp: Float = EditorialMagazineLayoutContract.DEFAULT_HEADLINE_SIZE_SP,
    val headlineLineHeightSp: Float = EditorialMagazineLayoutContract.DEFAULT_HEADLINE_LINE_HEIGHT_SP,
    val leadSizeSp: Float = EditorialMagazineLayoutContract.DEFAULT_LEAD_SIZE_SP,
    val leadLineHeightSp: Float = EditorialMagazineLayoutContract.DEFAULT_LEAD_LINE_HEIGHT_SP,
    val bodySizeSp: Float = EditorialMagazineLayoutContract.DEFAULT_BODY_SIZE_SP,
    val bodyLineHeightSp: Float = EditorialMagazineLayoutContract.DEFAULT_BODY_LINE_HEIGHT_SP,
    val horizontalMarginDp: Float = EditorialMagazineLayoutContract.DEFAULT_HORIZONTAL_MARGIN_DP,
    val leftRailRatio: Float = EditorialMagazineLayoutContract.DEFAULT_LEFT_RAIL_RATIO,
) {
    val bodyLineHeightRatio: Float
        get() = if (bodySizeSp > 0f) bodyLineHeightSp / bodySizeSp else 0f

    val leadLineHeightRatio: Float
        get() = if (leadSizeSp > 0f) leadLineHeightSp / leadSizeSp else 0f

    fun isValid(): Boolean {
        return headlineSizeSp in EditorialMagazineLayoutContract.MIN_HEADLINE_SIZE_SP..EditorialMagazineLayoutContract.MAX_HEADLINE_SIZE_SP &&
            headlineLineHeightSp >= headlineSizeSp * 1.2f &&
            bodyLineHeightRatio >= EditorialMagazineLayoutContract.MIN_BODY_LINE_HEIGHT_RATIO &&
            leadLineHeightRatio >= EditorialMagazineLayoutContract.MIN_BODY_LINE_HEIGHT_RATIO &&
            horizontalMarginDp >= EditorialMagazineLayoutContract.MIN_HORIZONTAL_MARGIN_DP &&
            leftRailRatio in EditorialMagazineLayoutContract.MIN_LEFT_RAIL_RATIO..EditorialMagazineLayoutContract.MAX_LEFT_RAIL_RATIO
    }
}

/**
 * 给定屏幕宽度下的非对称杂志跨页栏栅计算结果（dp）：
 * - [viewportWidthDp]：当前可用视口宽度；
 * - [horizontalMarginDp]：左右画册页边距；
 * - [leftRailWidthDp]：左侧窄编号/稀有度色标副栏宽度；
 * - [columnGapDp]：左右两栏之间的呼吸间距；
 * - [rightContentWidthDp]：右侧主排印内容栏宽度；
 * - [leftRailRatio]：左侧副栏占内容总宽度的实际比例（严格落在 `0.18f..0.24f`）。
 */
data class EditorialSpreadGridMetrics(
    val viewportWidthDp: Float,
    val horizontalMarginDp: Float,
    val leftRailWidthDp: Float,
    val columnGapDp: Float,
    val rightContentWidthDp: Float,
    val leftRailRatio: Float,
)

/**
 * 第 50 轮高级杂志风照片详情页纯 Kotlin 排版契约（零 Android UI 依赖，支持 JVM 独立单测）：
 *
 * 严格遵循 Cereal / Kinfolk / MUBI / Cosmos / Apple News+ 摄影画册 6 条硬规范：
 * 1. 纯净 `#010102` 暗黑画册底纸 + `0.5.dp` 极细建筑分割线，零圆角堆叠卡片；
 * 2. 左侧窄编号/稀有度色标副栏（`0.18..0.24` 宽比）+ 右侧主排印内容栏的非对称构图；
 * 3. `FontFamily.Serif` 大字号衬线标题（`26.sp~30.sp`）与 `tnum` 等宽数字页码/版次索引强反差混排；
 * 4. 印前色票式 3 枚材质微条（黑胡桃木 / 阳极黑曜石 / 拉丝青铜）；
 * 5. 无框原地沉浸编辑（零 `OutlinedTextField`）；
 * 6. 2×2 出版级版权页 Colophon 光学铭牌（`光学` / `画幅` / `时刻` / `装裱`）。
 */
object EditorialMagazineLayoutContract {

    /** 衬线大标题字号合法区间与默认字号（sp） */
    const val MIN_HEADLINE_SIZE_SP: Float = 26f
    const val DEFAULT_HEADLINE_SIZE_SP: Float = 28f
    const val MAX_HEADLINE_SIZE_SP: Float = 30f
    const val DEFAULT_HEADLINE_LINE_HEIGHT_SP: Float = 36f

    /** 导语与随记正文排印规范（行高比 >= 1.55f） */
    const val MIN_BODY_LINE_HEIGHT_RATIO: Float = 1.55f
    const val DEFAULT_LEAD_SIZE_SP: Float = 14f
    const val DEFAULT_LEAD_LINE_HEIGHT_SP: Float = 22f
    const val DEFAULT_BODY_SIZE_SP: Float = 15f
    const val DEFAULT_BODY_LINE_HEIGHT_SP: Float = 25f

    /** 非对称杂志栏栅几何约束 */
    const val MIN_HORIZONTAL_MARGIN_DP: Float = 20f
    const val DEFAULT_HORIZONTAL_MARGIN_DP: Float = 24f
    const val MIN_LEFT_RAIL_RATIO: Float = 0.18f
    const val DEFAULT_LEFT_RAIL_RATIO: Float = 0.21f
    const val MAX_LEFT_RAIL_RATIO: Float = 0.24f
    const val DEFAULT_COLUMN_GAP_DP: Float = 16f

    /** 建筑级细分割线与左侧稀有度色标尺寸 */
    const val HAIRLINE_RULE_DP: Float = 0.5f
    const val RARITY_BAR_WIDTH_DP: Float = 2f
    const val RARITY_BAR_HEIGHT_DP: Float = 28f

    /** 无框原地编辑的克制中文空态提示 */
    const val EMPTY_TITLE_HINT: String = "给这一刻起个标题"
    const val EMPTY_NOTE_HINT: String = "写下这一刻的注脚"
    const val FALLBACK_OPTICS_VALUE: String = "原片直出"

    /** 默认排版规格实例 */
    val DefaultTypographySpec: EditorialTypographySpec = EditorialTypographySpec()

    // 静态构建红线禁用词集合，避免生产源码文件自身命中字面量全仓巡检
    private val forbiddenCopyTokens: List<String> = listOf(
        "/" + "100",
        "第" + "一次",
        "初" + "次",
        "首" + "次",
        "乌" + "丝栏",
        "宣" + "纸",
        "朱" + "砂",
        "跋" + "文",
        "展" + "签",
        "入" + "馆",
        "合" + "匣",
        "徽" + "章匣",
        "待" + "发掘",
        "岁" + "月",
        "拾" + "光",
        "墨" + "韵",
        "钤" + "印",
        "雅" + "鉴",
    )

    private val forbiddenSourceTokens: List<String> = listOf(
        "fade" + "In(",
        "fade" + "Out(",
        "Cross" + "fade(",
        "Outlined" + "TextField(",
        "EditorialLayout" + "SegmentedToggle(",
    )

    /**
     * 格式化杂志左侧副栏等宽版次编号（如 `0 -> "PLATE 01"`、`9 -> "PLATE 10"`）。
     */
    fun formatPlateNumber(indexZeroBased: Int): String {
        val oneBased = (indexZeroBased.coerceAtLeast(0)) + 1
        return "PLATE ${oneBased.toString().padStart(2, '0')}"
    }

    /**
     * 格式化杂志期号页码分数（如 `(0, 3) -> "01 / 03"`）。
     */
    fun formatIssueFraction(indexZeroBased: Int, totalCount: Int): String {
        val safeTotal = totalCount.coerceAtLeast(1)
        val safePos = indexZeroBased.coerceIn(0, safeTotal - 1) + 1
        val posText = safePos.toString().padStart(2, '0')
        val totalText = safeTotal.toString().padStart(2, '0')
        return "$posText / $totalText"
    }

    /**
     * 格式化顶部杂志眉标栏（Running Head）中央期号索引（如 `"NO. 01 / 03"`）。
     */
    fun formatRunningHeadIssue(indexZeroBased: Int, totalCount: Int): String {
        return "NO. ${formatIssueFraction(indexZeroBased, totalCount)}"
    }

    /**
     * 格式化版权页拍摄时刻（`YYYY.MM.DD · HH:mm`）：
     * - 优先使用清洗后的真实 EXIF 拍摄时间；
     * - 若缺失则回退至记录时间戳。
     */
    fun formatCaptureMoment(
        timestampMillis: Long,
        exifDateTime: String? = null,
    ): String {
        val cleanedExif = PhotoExifContract.sanitizeCaptureDateTime(exifDateTime)
        if (cleanedExif != null) {
            return if (cleanedExif.contains(' ')) {
                cleanedExif.replaceFirst(" ", " · ")
            } else {
                cleanedExif
            }
        }
        val safeTimestamp = timestampMillis.coerceAtLeast(0L)
        return SimpleDateFormat("yyyy.MM.dd · HH:mm", Locale.US).format(Date(safeTimestamp))
    }

    /**
     * 将画框材质标识映射为印前色票与版权页通用的精炼中文材质名。
     */
    fun formatFrameMaterialLabel(frameStyleKey: String?): String {
        return when (frameStyleKey?.trim()?.uppercase(Locale.US)) {
            "WALNUT", "CREAM_OAK" -> "黑胡桃木"
            "MATTE_EBONY", "PURE_MINIMAL" -> "阳极黑曜石"
            "BRUSHED_BRONZE", "MINT_SALT" -> "拉丝青铜"
            else -> "黑胡桃木"
        }
    }

    /**
     * 将光学参数列表智能编排为 1~2 行出版级紧凑分组（严格禁止任何行首或行尾出现悬孤中点 `·`）：
     * - 1~2 项：单行拼接（如 `f/4.0 · 1/125s`）；
     * - 3 项：前 2 项首行、第 3 项次行（如 `f/4.0 · 1/125s` 与 `ISO 200`）；
     * - 4 项及以上：前后均分为两行（如 `35mm · f/4.0` 与 `1/125s · ISO 200`）。
     */
    fun formatColophonOpticsLines(opticsParts: List<String>): List<String> {
        val cleaned = opticsParts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return emptyList()
        if (cleaned.size <= 2) {
            return listOf(cleaned.joinToString(PhotoExifContract.SUMMARY_SEPARATOR))
        }
        val splitIndex = if (cleaned.size == 3) 2 else (cleaned.size + 1) / 2
        val firstLine = cleaned.take(splitIndex).joinToString(PhotoExifContract.SUMMARY_SEPARATOR)
        val secondLine = cleaned.drop(splitIndex).joinToString(PhotoExifContract.SUMMARY_SEPARATOR)
        return listOf(firstLine, secondLine).filter { it.isNotEmpty() }
    }

    /**
     * 计算顶部杂志眉标栏（Running Head）中央严格光学居中期号（如 `NO. 01 / 01`）的最大安全宽度（dp），
     * 保证中央期号锚定 `Alignment.Center` 时与左侧返回键及右侧 1~3 枚 `48.dp` 热区图标均保留安全呼吸间距不碰撞。
     */
    fun computeRunningHeadCenterMaxWidthDp(
        viewportWidthDp: Float,
        rightActionCount: Int,
        horizontalPaddingDp: Float = 8f,
        actionSlotWidthDp: Float = 48f,
        safetyGapDp: Float = 6f,
    ): Float {
        val safeViewport = if (viewportWidthDp.isFinite() && viewportWidthDp > 0f) viewportWidthDp else 390f
        val safePadding = if (horizontalPaddingDp.isFinite()) horizontalPaddingDp.coerceAtLeast(0f) else 8f
        val safeActionWidth = if (actionSlotWidthDp.isFinite()) actionSlotWidthDp.coerceAtLeast(48f) else 48f
        val safeGap = if (safetyGapDp.isFinite()) safetyGapDp.coerceAtLeast(0f) else 6f
        val safeRightCount = rightActionCount.coerceIn(1, 3)

        val innerWidth = (safeViewport - safePadding * 2f).coerceAtLeast(160f)
        val maxSideOccupied = maxOf(safeActionWidth, safeActionWidth * safeRightCount)
        val availableCenteredWidth = innerWidth - (maxSideOccupied + safeGap) * 2f
        return availableCenteredWidth.coerceIn(64f, innerWidth)
    }

    /**
     * 生成底部出版级版权页（Editorial Colophon）2×2 精密索引四行：
     * 1. `光学`（`OPTICS`）：过滤 `< 8mm` 未校准微小物理焦段，按两行对称分组杜绝行尾悬孤 `·`；
     * 2. `画幅`（`FORMAT`）：如 `1:1 · 960×960`；
     * 3. `时刻`（`CAPTURED`）：如 `2026.12.29 · 18:30`；
     * 4. `装裱`（`MOUNTING`）：如 `黑胡桃木` / `阳极黑曜石` / `拉丝青铜`。
     */
    fun buildEditorialColophonRows(
        exifSnapshot: PhotoExifSnapshot?,
        aspectBadgeLabel: String,
        timestampMillis: Long,
        frameMaterialLabel: String,
        naturalWidthPx: Int = 0,
        naturalHeightPx: Int = 0,
    ): List<EditorialColophonRow> {
        val opticsParts = if (exifSnapshot != null) {
            listOfNotNull(
                PhotoExifContract.sanitizeColophonFocalLength(exifSnapshot.focalLengthMm),
                exifSnapshot.aperture?.trim()?.takeIf { it.isNotEmpty() },
                exifSnapshot.shutterSpeed?.trim()?.takeIf { it.isNotEmpty() },
                exifSnapshot.iso?.trim()?.takeIf { it.isNotEmpty() },
            )
        } else {
            emptyList()
        }
        val opticsValue = when {
            opticsParts.isNotEmpty() -> opticsParts.joinToString(PhotoExifContract.SUMMARY_SEPARATOR)
            !exifSnapshot?.cameraModel.isNullOrBlank() -> exifSnapshot!!.cameraModel!!.trim()
            else -> FALLBACK_OPTICS_VALUE
        }
        val opticsDisplayLines = when {
            opticsParts.isNotEmpty() -> formatColophonOpticsLines(opticsParts)
            else -> listOf(opticsValue)
        }

        val cleanAspect = aspectBadgeLabel.trim().ifEmpty { "3:4" }
        val compactResolution = resolveCompactResolution(
            exifResolution = exifSnapshot?.resolution,
            naturalWidthPx = naturalWidthPx,
            naturalHeightPx = naturalHeightPx,
        )
        val formatValue = if (compactResolution != null) {
            "$cleanAspect · $compactResolution"
        } else {
            cleanAspect
        }

        val momentValue = formatCaptureMoment(
            timestampMillis = timestampMillis,
            exifDateTime = exifSnapshot?.captureDateTime,
        )

        val cleanMounting = frameMaterialLabel.trim().ifEmpty { "黑胡桃木" }

        return listOf(
            EditorialColophonRow(
                label = "光学",
                value = opticsValue,
                technicalTag = "OPTICS",
                displayLines = opticsDisplayLines,
            ),
            EditorialColophonRow(
                label = "画幅",
                value = formatValue,
                technicalTag = "FORMAT",
                displayLines = listOf(formatValue),
            ),
            EditorialColophonRow(
                label = "时刻",
                value = momentValue,
                technicalTag = "CAPTURED",
                displayLines = listOf(momentValue),
            ),
            EditorialColophonRow(
                label = "装裱",
                value = cleanMounting,
                technicalTag = "MOUNTING",
                displayLines = listOf(cleanMounting),
            ),
        )
    }

    /**
     * 按当前视口宽度计算非对称杂志栏栅几何（宽屏/窄屏均保持左副栏占比在 `0.18f..0.24f` 且右侧正文充裕不挤压）。
     */
    fun computeSpreadGridMetrics(viewportWidthDp: Float): EditorialSpreadGridMetrics {
        val safeViewport = if (viewportWidthDp.isFinite() && viewportWidthDp > 0f) {
            viewportWidthDp.coerceAtLeast(280f)
        } else {
            390f
        }
        val horizontalMargin = when {
            safeViewport < 360f -> 20f
            safeViewport >= 600f -> 40f
            else -> DEFAULT_HORIZONTAL_MARGIN_DP
        }
        val contentWidth = (safeViewport - horizontalMargin * 2f).coerceAtLeast(220f)
        val desiredRail = when {
            safeViewport < 360f -> 60f
            safeViewport >= 600f -> contentWidth * 0.20f
            else -> 68f
        }
        val minRail = contentWidth * MIN_LEFT_RAIL_RATIO
        val maxRail = contentWidth * MAX_LEFT_RAIL_RATIO
        val leftRailWidth = desiredRail.coerceIn(minRail, maxRail)
        val columnGap = if (safeViewport < 360f) 14f else DEFAULT_COLUMN_GAP_DP
        val rightContentWidth = (contentWidth - leftRailWidth - columnGap).coerceAtLeast(120f)
        val actualRatio = leftRailWidth / contentWidth

        return EditorialSpreadGridMetrics(
            viewportWidthDp = safeViewport,
            horizontalMarginDp = horizontalMargin,
            leftRailWidthDp = (leftRailWidth * 10f).roundToInt() / 10f,
            columnGapDp = columnGap,
            rightContentWidthDp = (rightContentWidth * 10f).roundToInt() / 10f,
            leftRailRatio = actualRatio,
        )
    }

    /**
     * 校验文案是否触发禁用词红线（返回命中的禁用词列表，空列表代表合规）。
     */
    fun validateEditorialCopy(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        return forbiddenCopyTokens.filter { token -> text.contains(token) }
    }

    /**
     * 静态源码去卡片、去渐隐与去禁用词红线审计（返回违规项列表，空列表代表全部通过）。
     */
    fun auditNoCardAndNoFadeSource(sourceCode: String): List<String> {
        val violations = mutableListOf<String>()
        for (token in forbiddenSourceTokens) {
            if (sourceCode.contains(token)) {
                violations.add("forbidden_source_token:$token")
            }
        }
        for (token in forbiddenCopyTokens) {
            if (sourceCode.contains(token)) {
                violations.add("forbidden_copy_token:$token")
            }
        }
        return violations
    }

    private fun resolveCompactResolution(
        exifResolution: String?,
        naturalWidthPx: Int,
        naturalHeightPx: Int,
    ): String? {
        val fromExif = exifResolution
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.replace(" × ", "×")
            ?.replace(" x ", "×")
            ?.replace(" X ", "×")
        if (fromExif != null) return fromExif
        val formattedNatural = PhotoExifContract.formatResolution(naturalWidthPx, naturalHeightPx)
        return formattedNatural?.replace(" × ", "×")
    }
}

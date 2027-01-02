package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoRarity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 首页「藏品索引与时间轴」快捷筛选维度枚举（纯 Kotlin，支持单选与组合筛选）。
 */
enum class GalleryArchiveQuickFilter(
    val label: String,
    val contentDescription: String,
) {
    ALL(label = "全部", contentDescription = "显示全部明信片"),
    VOICE(label = "有留声", contentDescription = "筛选含语音留声的明信片"),
    STORY(label = "有故事", contentDescription = "筛选含背面故事的明信片"),
    RARE(label = "稀有藏品", contentDescription = "筛选稀有及以上评级的明信片"),
}

/**
 * 首页 3D 明信片架藏品筛选不可变状态契约（纯 Kotlin，支持单选、多维组合与按年月筛选）：
 * - `requireVoice`：仅保留含有效语音留声（`voiceMemoPath` 非空）的明信片；
 * - `requireStory`：仅保留含背面故事文案（`note` 非空）的明信片；
 * - `requireRare`：仅保留稀有度达到 `PhotoRarity.RARE`（tierIndex >= 3）及以上的明信片；
 * - `selectedYearMonth`：按 `YYYY.MM`（如 `"2027.01"`）按月筛选，`null` 表示不限月份。
 */
data class GalleryArchiveFilter(
    val requireVoice: Boolean = false,
    val requireStory: Boolean = false,
    val requireRare: Boolean = false,
    val selectedYearMonth: String? = null,
) {
    val isActive: Boolean
        get() = requireVoice || requireStory || requireRare || !selectedYearMonth.isNullOrBlank()

    val activeFacetCount: Int
        get() = (if (requireVoice) 1 else 0) +
            (if (requireStory) 1 else 0) +
            (if (requireRare) 1 else 0) +
            (if (!selectedYearMonth.isNullOrBlank()) 1 else 0)

    fun toggleVoice(): GalleryArchiveFilter = copy(requireVoice = !requireVoice)

    fun toggleStory(): GalleryArchiveFilter = copy(requireStory = !requireStory)

    fun toggleRare(): GalleryArchiveFilter = copy(requireRare = !requireRare)

    fun toggleYearMonth(yearMonth: String): GalleryArchiveFilter {
        val normalized = yearMonth.trim()
        if (normalized.isEmpty()) return this
        return copy(
            selectedYearMonth = if (selectedYearMonth == normalized) null else normalized,
        )
    }

    fun clear(): GalleryArchiveFilter = ALL

    companion object {
        val ALL: GalleryArchiveFilter = GalleryArchiveFilter()
    }
}

/**
 * 按年月分组的时间轴月度档案块（如 `2027.01 · 12 张`）。
 */
data class GalleryTimelineMonthGroup(
    val yearMonth: String,
    val records: List<MemoryRecord>,
    val voiceCount: Int,
    val storyCount: Int,
    val rareCount: Int,
) {
    val count: Int
        get() = records.size

    fun formatHeader(): String = "$yearMonth · ${records.size} 张"
}

/**
 * 藏品索引实时统计摘要（供抽屉筛选胶囊与顶栏触发器零重组展示）。
 */
data class GalleryArchiveFilterSummary(
    val totalCount: Int,
    val matchedCount: Int,
    val voiceCount: Int,
    val storyCount: Int,
    val rareCount: Int,
)

/**
 * 首页「藏品索引与时间轴」底部暖棉纸抽屉材质、微倒角与轻量化解码规格常量（100% 统一 `PaperToolTray` / `Editorial` 日系纸品店美学）。
 */
internal object GalleryTimelineDrawerSpec {
    const val SHEET_BG_ARGB: Long = 0xFFF6EFE4L
    const val CARD_BG_ARGB: Long = 0xFFFBF7F0L
    const val CHIP_UNSELECTED_BG_ARGB: Long = 0xFFFBF7F0L
    const val CHIP_SELECTED_BG_ARGB: Long = 0xFF241C16L
    const val CHIP_SELECTED_TEXT_ARGB: Long = 0xFFFBF7F0L

    const val INK_PRIMARY_ARGB: Long = 0xFF1F1914L
    const val INK_SECONDARY_ARGB: Long = 0xFF5B4C3EL
    const val INK_MUTED_ARGB: Long = 0xFF7A6A58L
    const val ACCENT_TERRACOTTA_ARGB: Long = 0xFFC84336L

    const val BEVEL_WIDTH_DP: Float = 0.6f
    const val BEVEL_TOP_HIGHLIGHT_ARGB: Long = 0xFFFFFDF9L
    const val BEVEL_TOP_HIGHLIGHT_ALPHA: Float = 0.86f
    const val BEVEL_BOTTOM_SHADOW_ARGB: Long = 0xFF9C856BL
    const val BEVEL_BOTTOM_SHADOW_ALPHA: Float = 0.34f

    const val DIVIDER_THICKNESS_DP: Float = 0.5f
    const val DIVIDER_ARGB: Long = 0xFFB8A690L
    const val DIVIDER_ALPHA: Float = 0.45f

    const val SCRIM_ARGB: Long = 0xFF1A140FL
    const val SCRIM_MAX_ALPHA: Float = 0.34f

    const val SHEET_CORNER_RADIUS_DP: Float = 24f
    const val CARD_CORNER_RADIUS_DP: Float = 14f
    const val CHIP_CORNER_RADIUS_DP: Float = 999f

    /** 抽屉内缩略图轻量化解码边长（px），避免多月滚动大内存抖动。 */
    const val THUMB_DECODE_PX: Int = 160
    const val THUMB_WIDTH_DP: Float = 54f
    const val THUMB_HEIGHT_DP: Float = 72f

    const val TABULAR_NUMERALS_FEATURE: String = "tnum"
    const val INCLUDE_FONT_PADDING: Boolean = false
    const val INDEX_TRIGGER_DEFAULT_LABEL: String = "INDEX"
    const val RESET_ACTION_LABEL: String = "全部"
    const val CLEAR_FILTER_LABEL: String = "清除筛选"
    const val DRAWER_EYEBROW: String = "ARCHIVE INDEX · TIMELINE"
    const val DRAWER_TITLE: String = "藏品索引"
    const val EMPTY_FILTER_EYEBROW: String = "POST CARD · FILTER"
    const val EMPTY_FILTER_TITLE: String = "当前筛选暂无明信片"
    const val EMPTY_FILTER_SUBTITLE: String = "轻点重置，回到完整明信片架"
}

/**
 * 首页藏品筛选与按年月时间轴分组纯 Kotlin 契约（零 Android UI 依赖，支持 JVM 独立单测）。
 */
object GalleryArchiveFilterContract {
    const val UNKNOWN_YEAR_MONTH: String = "未知日期"
    const val RARE_MIN_TIER_INDEX: Int = 3 // PhotoRarity.RARE (tierIndex = 3) 及以上

    fun hasVoice(record: MemoryRecord): Boolean = !record.voiceMemoPath.isNullOrBlank()

    fun hasStory(record: MemoryRecord): Boolean = record.note.isNotBlank()

    fun isRare(record: MemoryRecord): Boolean {
        val rarity = record.rating?.resolvedRarity() ?: return false
        return rarity.tierIndex >= RARE_MIN_TIER_INDEX
    }

    /**
     * 将毫秒时间戳格式化为 `YYYY.MM`（如 `2027.01`）；非法或非正时间戳返回 [UNKNOWN_YEAR_MONTH]。
     */
    fun formatYearMonth(
        timestampMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (timestampMillis <= 0L) return UNKNOWN_YEAR_MONTH
        val formatter = SimpleDateFormat("yyyy.MM", Locale.US).apply {
            this.timeZone = timeZone
        }
        return formatter.format(Date(timestampMillis))
    }

    /**
     * 将毫秒时间戳格式化为简短日号 `MM.dd`（供抽屉内缩略条目使用）。
     */
    fun formatShortMonthDay(
        timestampMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (timestampMillis <= 0L) return "--.--"
        val formatter = SimpleDateFormat("MM.dd", Locale.US).apply {
            this.timeZone = timeZone
        }
        return formatter.format(Date(timestampMillis))
    }

    fun matches(
        record: MemoryRecord,
        filter: GalleryArchiveFilter,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Boolean {
        if (filter.requireVoice && !hasVoice(record)) return false
        if (filter.requireStory && !hasStory(record)) return false
        if (filter.requireRare && !isRare(record)) return false
        val targetMonth = filter.selectedYearMonth?.trim().orEmpty()
        if (targetMonth.isNotEmpty() && formatYearMonth(record.timestampMillis, timeZone) != targetMonth) {
            return false
        }
        return true
    }

    fun applyFilter(
        records: List<MemoryRecord>,
        filter: GalleryArchiveFilter,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): List<MemoryRecord> {
        if (!filter.isActive || records.isEmpty()) return records
        return records.filter { matches(it, filter, timeZone) }
    }

    /**
     * 按年月倒序分组（最新月份在前，未知日期置底；月内按时间倒序排列）。
     */
    fun groupByYearMonth(
        records: List<MemoryRecord>,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): List<GalleryTimelineMonthGroup> {
        if (records.isEmpty()) return emptyList()
        val buckets = LinkedHashMap<String, MutableList<MemoryRecord>>()
        val sortedRecords = records.sortedByDescending { it.timestampMillis }
        for (record in sortedRecords) {
            val ym = formatYearMonth(record.timestampMillis, timeZone)
            buckets.getOrPut(ym) { ArrayList() }.add(record)
        }
        return buckets.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, MutableList<MemoryRecord>>> { entry ->
                    entry.key != UNKNOWN_YEAR_MONTH
                }.thenByDescending { entry ->
                    entry.key
                },
            )
            .map { (yearMonth, list) ->
                GalleryTimelineMonthGroup(
                    yearMonth = yearMonth,
                    records = list,
                    voiceCount = list.count(::hasVoice),
                    storyCount = list.count(::hasStory),
                    rareCount = list.count(::isRare),
                )
            }
    }

    fun summarize(
        records: List<MemoryRecord>,
        filter: GalleryArchiveFilter,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): GalleryArchiveFilterSummary {
        val matched = applyFilter(records, filter, timeZone)
        return GalleryArchiveFilterSummary(
            totalCount = records.size,
            matchedCount = matched.size,
            voiceCount = records.count(::hasVoice),
            storyCount = records.count(::hasStory),
            rareCount = records.count(::isRare),
        )
    }

    /**
     * 顶栏右侧极克制 `TechMono` 索引触发器紧凑文案：
     * - 未筛选态：固定返回 `"INDEX"`；
     * - 单维度筛选：返回 `"有留声 · 4"` / `"有故事 · 5"` / `"稀有 · 2"` / `"2027.01 · 6"`；
     * - 多维组合筛选：返回 `"筛选 · 2"`，防止窄屏与左侧刊头撞车。
     */
    fun formatIndexTriggerLabel(
        filter: GalleryArchiveFilter,
        matchedCount: Int,
    ): String {
        val safeCount = matchedCount.coerceAtLeast(0)
        if (!filter.isActive) return GalleryTimelineDrawerSpec.INDEX_TRIGGER_DEFAULT_LABEL
        if (filter.activeFacetCount > 1) return "筛选 · $safeCount"
        val month = filter.selectedYearMonth?.trim().orEmpty()
        return when {
            month.isNotEmpty() -> "$month · $safeCount"
            filter.requireVoice -> "有留声 · $safeCount"
            filter.requireStory -> "有故事 · $safeCount"
            filter.requireRare -> "稀有 · $safeCount"
            else -> GalleryTimelineDrawerSpec.INDEX_TRIGGER_DEFAULT_LABEL
        }
    }

    fun computeDrawerScrimAlpha(progress: Float): Float {
        if (!progress.isFinite()) return 0f
        return progress.coerceIn(0f, 1f) * GalleryTimelineDrawerSpec.SCRIM_MAX_ALPHA
    }

    fun computeDrawerTranslationYFraction(progress: Float): Float {
        if (!progress.isFinite()) return 1f
        return 1f - progress.coerceIn(0f, 1f)
    }
}

package com.lifecamera.app.ui.album

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 暗房底片库按月分组的不可变日期锚点：
 * - [firstItemIndex] 对应网格中该年月分组的首项索引；
 * - [label] 为等宽 `tnum` 展示文案（如 `"2026.12"`）。
 */
data class DarkroomDateAnchor(
    val firstItemIndex: Int,
    val year: Int,
    val month: Int,
    val label: String,
)

/**
 * 暗房底片库大库日期快速滑条纯 Kotlin 契约（零 Android 硬件依赖，支持 JVM 单测）：
 * - 小库隐形：照片总数 `>= 36` 且至少为当前可见张数的 `1.8` 倍时才激活滑条；
 * - 年月锚点归并：按倒序扫描时间戳归并每个年月分组的首个网格索引，安全防御 `0L`/负数/溢出/未排序异常数据；
 * - 120fps 双向映射：滚动位置与滑块归一化进度 `0f..1f` 精确双向映射并严格钳位；
 * - 跨月棘轮防抖：仅在真正跨入新月份时返回 `true`，杜绝逐像素狂震。
 */
object DarkroomDateScrubberContract {
    const val MIN_ITEMS_TO_ACTIVATE: Int = 36
    const val MIN_VIEWPORT_MULTIPLIER: Float = 1.8f
    const val AUTO_HIDE_DELAY_MS: Long = 1200L
    const val TOUCH_TARGET_MIN_DP: Float = 48f
    const val THUMB_WIDTH_DP: Float = 3f
    const val THUMB_HEIGHT_DP: Float = 36f
    const val CAPSULE_SURFACE_ARGB: Int = 0xFF101218.toInt()

    /** 合法时间戳上限（UTC 9999-12-31T23:59:59Z），防止超大异常数值导致时间转换溢出。 */
    private const val MAX_SANE_EPOCH_SEC: Long = 253_402_300_799L

    /**
     * 判断当前底片库规模是否需要激活右侧日期快速滑条：
     * - 照片总数必须 `>= 36` 且至少达到当前可见张数的 `1.8` 倍；
     * - 小库保持画面极致纯净，不出现多余滑条。
     */
    fun shouldShowDateScrubber(totalItems: Int, visibleItemCount: Int): Boolean {
        if (totalItems < MIN_ITEMS_TO_ACTIVATE) return false
        if (visibleItemCount <= 0) return false
        return totalItems.toFloat() >= visibleItemCount.toFloat() * MIN_VIEWPORT_MULTIPLIER
    }

    /**
     * 按列表顺序扫描每张底片（或网格项）的秒级 Unix 时间戳，归并出每个年月分组的首个网格索引：
     * - 自动忽略 `0L`、负数或超出合理范围的异常时间戳，绝不抛异常；
     * - 对未排序的重复月份自动去重，仅保留其最早出现的网格索引，确保锚点索引严格递增。
     */
    fun buildDateAnchors(
        timestampsEpochSec: List<Long>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<DarkroomDateAnchor> {
        if (timestampsEpochSec.isEmpty()) return emptyList()
        val anchors = ArrayList<DarkroomDateAnchor>()
        val seenYearMonths = HashSet<Int>()

        for (index in timestampsEpochSec.indices) {
            val epochSec = timestampsEpochSec[index]
            if (epochSec <= 0L || epochSec > MAX_SANE_EPOCH_SEC) continue
            val zoned = runCatching {
                Instant.ofEpochSecond(epochSec).atZone(zoneId)
            }.getOrNull() ?: continue

            val year = zoned.year
            val month = zoned.monthValue
            if (year !in 1970..9999 || month !in 1..12) continue

            val yearMonthKey = year * 100 + month
            if (seenYearMonths.add(yearMonthKey)) {
                anchors.add(
                    DarkroomDateAnchor(
                        firstItemIndex = index,
                        year = year,
                        month = month,
                        label = String.format(Locale.US, "%04d.%02d", year, month),
                    ),
                )
            }
        }
        return anchors
    }

    /**
     * 根据网格当前可见首项索引、总项数与可见项数计算滑块归一化位置（严格钳位至 `0f..1f`）。
     */
    fun computeThumbFraction(
        firstVisibleIndex: Int,
        totalItems: Int,
        visibleItemCount: Int,
    ): Float {
        if (totalItems <= 1) return 0f
        val safeVisible = visibleItemCount.coerceAtLeast(0)
        val scrollableSpan = totalItems - safeVisible
        if (scrollableSpan <= 0) return 0f
        val clampedFirst = firstVisibleIndex.coerceIn(0, scrollableSpan)
        return (clampedFirst.toFloat() / scrollableSpan.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * 将拖拽滑块归一化进度（`0f..1f`）映射为目标网格索引（严格钳位至 `0..totalItems - 1`）。
     */
    fun resolveTargetIndexFromFraction(fraction: Float, totalItems: Int): Int {
        if (totalItems <= 1) return 0
        val safeFraction = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        val maxIndex = totalItems - 1
        return (safeFraction * maxIndex.toFloat()).roundToInt().coerceIn(0, maxIndex)
    }

    /**
     * 根据网格索引二分查找所属年月的等宽展示文案（如 `"2026.12"`）；无可用锚点时返回空串。
     */
    fun resolveDateLabelForIndex(index: Int, anchors: List<DarkroomDateAnchor>): String {
        if (anchors.isEmpty()) return ""
        val safeIndex = index.coerceAtLeast(0)
        var low = 0
        var high = anchors.lastIndex
        var matched = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (anchors[mid].firstItemIndex <= safeIndex) {
                matched = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return anchors[matched].label
    }

    /**
     * 判定拖拽过程中是否刚刚跨越月份边界，用于精准触发一次机械棘轮微震（同月拖动不震、起手空值不误震）。
     */
    fun hasMonthBoundaryCrossed(previousLabel: String?, currentLabel: String): Boolean {
        val prev = previousLabel?.trim().orEmpty()
        val curr = currentLabel.trim()
        if (prev.isEmpty() || curr.isEmpty()) return false
        return prev != curr
    }

    /**
     * 生成自然清晰的中文 TalkBack 无障碍朗读文案（如「快速按月份定位底片，当前 2026 年 12 月」）。
     */
    fun formatAccessibilityDescription(currentLabel: String): String {
        val parts = currentLabel.trim().split('.')
        if (parts.size == 2) {
            val year = parts[0].toIntOrNull()
            val month = parts[1].toIntOrNull()
            if (year != null && month != null && year in 1970..9999 && month in 1..12) {
                return "快速按月份定位底片，当前 ${year} 年 ${month} 月"
            }
        }
        return "快速按月份定位底片"
    }
}

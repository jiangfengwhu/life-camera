package com.lifecamera.app.ui.album

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 暗房长按光学放大镜检片（Darkroom Loupe Peek）不可变状态快照。
 *
 * @property isActive 当前是否处于暗房光学放大镜检片激活态。
 * @property photoId 当前检片底片的媒体 ID。
 * @property uriString 当前检片底片的本地内容 URI 字符串。
 * @property widthPx 底片原始像素宽度（未知或异常时归零）。
 * @property heightPx 底片原始像素高度（未知或异常时归零）。
 * @property dateTakenEpochSec 底片拍摄时刻的秒级 Unix 时间戳（未知或异常时归零）。
 */
data class DarkroomLoupePeekState(
    val isActive: Boolean = false,
    val photoId: Long = 0L,
    val uriString: String = "",
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val dateTakenEpochSec: Long = 0L,
)

/**
 * 暗房光学放大镜无畸变高清检片框的物理布局尺寸（dp）。
 *
 * @property widthDp 检片框目标宽度（dp）。
 * @property heightDp 检片框目标高度（dp）。
 * @property clampedAspectRatio 经安全钳位后的有效宽高比（`[0.56f, 1.78f]`）。
 */
data class LoupePreviewBounds(
    val widthDp: Float,
    val heightDp: Float,
    val clampedAspectRatio: Float,
)

/**
 * 暗房长按无侵入式光学放大镜检片纯 Kotlin 契约（零 Android 硬件依赖，支持 JVM 单测）：
 * - 手势互斥守卫：仅在非多选模式且非右侧日期滑条拖拽态下允许长按激活，与批量多选、网格滚动和日期定位零冲突；
 * - 物理几何计算：防御 `0`/负数异常像素尺寸，宽高比安全钳位在 `[0.56f, 1.78f]`，输出无畸变、等面积视觉均衡且保留上下呼吸留白的检片框尺寸；
 * - 出版级 `tnum` 单行元信息：克制展示拍摄日期时刻与画幅比例（如 `2026.12.30 · 16:15 · 3:4`），缺失尺寸时优雅降级为纯日期时刻，杜绝 `0×0`、`NaN` 与冗余文案；
 * - 中文 TalkBack 无障碍语义：提供自然清晰的检片朗读文案与「选入画廊」动作语义。
 */
object DarkroomLoupePeekContract {

    /** 检片框宽高比安全下限（约 9:16 竖屏长画幅）。 */
    const val MIN_ASPECT_RATIO: Float = 0.56f

    /** 检片框宽高比安全上限（约 16:9 横屏宽画幅）。 */
    const val MAX_ASPECT_RATIO: Float = 1.78f

    /** 底片像素尺寸缺失或异常时的默认回退画幅比（经典 3:4）。 */
    const val DEFAULT_ASPECT_RATIO: Float = 3f / 4f

    /** 检片框左右最小水平留白（dp）。 */
    const val HORIZONTAL_MARGIN_DP: Float = 24f

    /** 检片框上下预留呼吸留白总高度（含单行元信息、唯一微胶囊与安全区，dp）。 */
    const val VERTICAL_BREATHING_RESERVED_DP: Float = 216f

    /** 等面积视觉均衡面积占比上限，避免竖长图相对方图/横图视觉过载。 */
    const val MAX_PREVIEW_AREA_FRACTION: Float = 0.72f

    /** 检片框暖金微描边宽度（dp）。 */
    const val LOUPE_FRAME_BORDER_DP: Float = 0.5f

    /** 唯一动作微胶囊「选入画廊」最小触控热区（dp）。 */
    const val LOUPE_ACTION_TOUCH_MIN_DP: Float = 48f

    /** 暗房光学检片纯黑磨砂遮罩基底色（`#FF06070A`）。 */
    const val LOUPE_SCRIM_SURFACE_ARGB: Int = 0xFF06070A.toInt()

    /** 「选入画廊」微胶囊深黑磨砂背景色（`#FF101218`，与暖象牙白主文字满足 WCAG AAA 对比度）。 */
    const val LOUPE_ACTION_CAPSULE_BG_ARGB: Int = 0xFF101218.toInt()

    /** 检片浮层底部唯一极简动作微胶囊文案。 */
    const val LOUPE_SELECT_ACTION_LABEL: String = "选入画廊"

    /** 合法时间戳上限（UTC 9999-12-31T23:59:59Z），防止超大异常数值导致时间转换溢出。 */
    private const val MAX_SANE_EPOCH_SEC: Long = 253_402_300_799L

    private data class StandardAspectSpec(
        val ratio: Float,
        val label: String,
    )

    private val standardAspects = listOf(
        StandardAspectSpec(9f / 21f, "9:21"),
        StandardAspectSpec(9f / 16f, "9:16"),
        StandardAspectSpec(2f / 3f, "2:3"),
        StandardAspectSpec(3f / 4f, "3:4"),
        StandardAspectSpec(4f / 5f, "4:5"),
        StandardAspectSpec(1f, "1:1"),
        StandardAspectSpec(5f / 4f, "5:4"),
        StandardAspectSpec(4f / 3f, "4:3"),
        StandardAspectSpec(3f / 2f, "3:2"),
        StandardAspectSpec(16f / 9f, "16:9"),
        StandardAspectSpec(21f / 9f, "21:9"),
    )

    /**
     * 判定当前暗房交互态是否允许长按激活光学放大镜检片：
     * - 仅在非多选模式（`isMultiSelectMode == false`）且非日期滑条拖拽态（`isScrubbingDate == false`）下返回 `true`。
     */
    fun canActivatePeek(
        isMultiSelectMode: Boolean,
        isScrubbingDate: Boolean,
    ): Boolean = !isMultiSelectMode && !isScrubbingDate

    /**
     * 激活指定底片的暗房光学放大镜检片态：
     * - 若 [uriString] 为空串或纯空白，安全返回关闭态；
     * - 自动清洗负数像素尺寸与非法/溢出时间戳。
     */
    fun activatePeek(
        photoId: Long,
        uriString: String,
        widthPx: Int,
        heightPx: Int,
        dateTakenEpochSec: Long,
    ): DarkroomLoupePeekState {
        val cleanUri = uriString.trim()
        if (cleanUri.isEmpty()) return dismissPeek()
        val safeWidth = widthPx.coerceAtLeast(0)
        val safeHeight = heightPx.coerceAtLeast(0)
        val safeEpoch = if (dateTakenEpochSec in 1L..MAX_SANE_EPOCH_SEC) dateTakenEpochSec else 0L
        return DarkroomLoupePeekState(
            isActive = true,
            photoId = photoId,
            uriString = cleanUri,
            widthPx = safeWidth,
            heightPx = safeHeight,
            dateTakenEpochSec = safeEpoch,
        )
    }

    /** 关闭暗房光学放大镜检片并重置为纯净非激活态。 */
    fun dismissPeek(): DarkroomLoupePeekState = DarkroomLoupePeekState()

    /**
     * 计算经安全钳位后的底片宽高比（`[MIN_ASPECT_RATIO, MAX_ASPECT_RATIO]`）：
     * - 防御 `0`、负数或非有限值，异常时回退为经典 `3:4`。
     */
    fun computeClampedAspectRatio(widthPx: Int, heightPx: Int): Float {
        if (widthPx <= 0 || heightPx <= 0) return DEFAULT_ASPECT_RATIO
        val raw = widthPx.toDouble() / heightPx.toDouble()
        if (!raw.isFinite() || raw <= 0.0) return DEFAULT_ASPECT_RATIO
        return raw.toFloat().coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
    }

    /**
     * 暗房放大镜物理几何计算：
     * - 根据底片原始宽高比（防御 `0`/负数并安全钳位在 `[0.56f, 1.78f]`）与容器可用尺寸，
     *   输出严格无畸变（`widthDp / heightDp == clampedAspectRatio`）、等面积视觉均衡且保留充足上下呼吸留白的高清检片框尺寸。
     */
    fun computeLoupePreviewBounds(
        photoWidthPx: Int,
        photoHeightPx: Int,
        containerWidthDp: Float,
        containerHeightDp: Float,
        horizontalMarginDp: Float = HORIZONTAL_MARGIN_DP,
        verticalReservedDp: Float = VERTICAL_BREATHING_RESERVED_DP,
    ): LoupePreviewBounds {
        val aspect = computeClampedAspectRatio(photoWidthPx, photoHeightPx)
        if (!containerWidthDp.isFinite() || !containerHeightDp.isFinite() ||
            containerWidthDp <= 0f || containerHeightDp <= 0f
        ) {
            return LoupePreviewBounds(
                widthDp = 0f,
                heightDp = 0f,
                clampedAspectRatio = aspect,
            )
        }

        val safeHorizontalMargin = if (horizontalMarginDp.isFinite()) horizontalMarginDp.coerceAtLeast(0f) else HORIZONTAL_MARGIN_DP
        val safeVerticalReserved = if (verticalReservedDp.isFinite()) verticalReservedDp.coerceAtLeast(0f) else VERTICAL_BREATHING_RESERVED_DP

        val availWidth = (containerWidthDp - safeHorizontalMargin * 2f)
            .coerceAtLeast(containerWidthDp * 0.50f)
            .coerceAtLeast(1f)
        val availHeight = min(
            containerHeightDp - safeVerticalReserved,
            containerHeightDp * 0.72f,
        )
            .coerceAtLeast(containerHeightDp * 0.36f)
            .coerceAtLeast(1f)

        var fitWidth = min(availWidth, availHeight * aspect)
        var fitHeight = fitWidth / aspect

        val maxBalancedArea = availWidth * availHeight * MAX_PREVIEW_AREA_FRACTION
        val currentArea = fitWidth * fitHeight
        if (currentArea > maxBalancedArea && currentArea > 0f && maxBalancedArea > 0f) {
            val scale = sqrt(maxBalancedArea / currentArea)
            fitWidth *= scale
            fitHeight *= scale
        }

        return LoupePreviewBounds(
            widthDp = fitWidth,
            heightDp = fitHeight,
            clampedAspectRatio = aspect,
        )
    }

    /**
     * 将有效像素尺寸提炼为克制的经典画幅比例标签（如 `3:4`、`4:3`、`16:9`、`1:1`）；
     * 缺失或异常尺寸（`<= 0`）时返回空串，绝不输出 `0×0` 或 `NaN`。
     */
    fun formatAspectRatioLabel(widthPx: Int, heightPx: Int): String {
        if (widthPx <= 0 || heightPx <= 0) return ""
        val ratio = widthPx.toDouble() / heightPx.toDouble()
        if (!ratio.isFinite() || ratio <= 0.0) return ""

        var bestMatch: StandardAspectSpec? = null
        var bestRelativeError = Double.MAX_VALUE
        for (spec in standardAspects) {
            val relErr = abs(ratio - spec.ratio) / spec.ratio
            if (relErr < bestRelativeError) {
                bestRelativeError = relErr
                bestMatch = spec
            }
        }
        if (bestMatch != null && bestRelativeError <= 0.045) {
            return bestMatch.label
        }

        val gcdVal = gcd(widthPx.toLong(), heightPx.toLong()).coerceAtLeast(1L)
        val rw = widthPx.toLong() / gcdVal
        val rh = heightPx.toLong() / gcdVal
        if (rw in 1L..21L && rh in 1L..21L) {
            return "$rw:$rh"
        }
        return if (ratio >= 1.0) {
            String.format(Locale.US, "%.1f:1", ratio)
        } else {
            String.format(Locale.US, "1:%.1f", 1.0 / ratio)
        }
    }

    /**
     * 格式化极简出版级 `tnum` 单行底片元信息（如 `2026.12.30 · 16:15 · 3:4`）：
     * - 缺失尺寸时优雅降级为纯日期时刻（如 `2026.12.30 · 16:15`）；
     * - 缺失或异常时间戳时优雅降级为纯画幅比例（或空串）；
     * - 严格杜绝 `0×0`、`NaN` 或冗余装饰文案。
     */
    fun formatDarkroomPeekCaption(
        dateTakenEpochSec: Long,
        widthPx: Int,
        heightPx: Int,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dateTimePart = formatDateTimePart(dateTakenEpochSec, zoneId)
        val aspectPart = formatAspectRatioLabel(widthPx, heightPx)
        return when {
            dateTimePart.isNotEmpty() && aspectPart.isNotEmpty() -> "$dateTimePart · $aspectPart"
            dateTimePart.isNotEmpty() -> dateTimePart
            aspectPart.isNotEmpty() -> aspectPart
            else -> ""
        }
    }

    /**
     * 生成自然清晰的中文 TalkBack 检片朗读语义（如「暗房检片预览，2026年12月30日，松手关闭预览」）。
     */
    fun formatPeekAccessibilityDescription(
        dateTakenEpochSec: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val zoned = resolveValidZonedDateTime(dateTakenEpochSec, zoneId)
        return if (zoned != null) {
            "暗房检片预览，${zoned.year}年${zoned.monthValue}月${zoned.dayOfMonth}日，松手关闭预览"
        } else {
            "暗房检片预览，松手关闭预览"
        }
    }

    /** 生成「选入画廊」动作微胶囊的中文 TalkBack 语义。 */
    fun formatPeekActionAccessibilityDescription(): String = "选入画廊，将这张底片显影入画框"

    private fun formatDateTimePart(
        dateTakenEpochSec: Long,
        zoneId: ZoneId,
    ): String {
        val zoned = resolveValidZonedDateTime(dateTakenEpochSec, zoneId) ?: return ""
        return String.format(
            Locale.US,
            "%04d.%02d.%02d · %02d:%02d",
            zoned.year,
            zoned.monthValue,
            zoned.dayOfMonth,
            zoned.hour,
            zoned.minute,
        )
    }

    private fun resolveValidZonedDateTime(
        dateTakenEpochSec: Long,
        zoneId: ZoneId,
    ): java.time.ZonedDateTime? {
        if (dateTakenEpochSec !in 1L..MAX_SANE_EPOCH_SEC) return null
        val zoned = runCatching {
            Instant.ofEpochSecond(dateTakenEpochSec).atZone(zoneId)
        }.getOrNull() ?: return null
        if (zoned.year !in 1970..9999) return null
        return zoned
    }

    private fun gcd(a: Long, b: Long): Long {
        var x = abs(a)
        var y = abs(b)
        while (y != 0L) {
            val t = x % y
            x = y
            y = t
        }
        return x
    }
}

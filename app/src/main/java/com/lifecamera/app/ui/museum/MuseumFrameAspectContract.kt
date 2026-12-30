package com.lifecamera.app.ui.museum

import kotlin.math.cbrt
import kotlin.math.sqrt

/**
 * 博物馆策展画幅档位枚举：
 * - `SQUARE_1_1`：经典 1:1 方幅（Pico Cam 原生画幅、中画幅哈苏 6×6）；
 * - `PORTRAIT_3_4`：经典 3:4 / 4:5 竖幅（Pro Camera 原生画幅与经典人像装裱）；
 * - `PORTRAIT_TALL`：长竖幅（9:16 电影竖屏或长竖构图）；
 * - `LANDSCAPE_4_3`：经典 4:3 / 3:2 横幅（35mm 胶片与常规横构图）；
 * - `LANDSCAPE_WIDE`：宽幅横图（16:9 / 宽银幕全景构图）。
 */
enum class CuratedAspectClass {
    SQUARE_1_1,
    PORTRAIT_3_4,
    PORTRAIT_TALL,
    LANDSCAPE_4_3,
    LANDSCAPE_WIDE,
}

/**
 * 多比例博物馆画框自适应几何计算结果（不可变纯数据）：
 *
 * @property widthDp 画框外轮廓宽度（dp，严格 `<= maxWidthDp`）
 * @property heightDp 画框外轮廓高度（dp，严格 `<= maxHeightDp`）
 * @property contentAspectRatio 经安全美学区间钳制后的展示宽高比（`widthDp / heightDp`）
 * @property aspectClass 依据自然宽高比精准识别的策展画幅档位
 * @property isClamped 原始自然宽高比是否触发了安全美学区间钳制
 */
data class FittedFrameGeometry(
    val widthDp: Float,
    val heightDp: Float,
    val contentAspectRatio: Float,
    val aspectClass: CuratedAspectClass,
    val isClamped: Boolean,
)

/**
 * 第 43 轮多比例博物馆画框几何契约（纯 Kotlin，支持 JVM 单元测试）：
 *
 * 对标 Glass / Cosmos / Mubi / Darkroom / Halide Mark II 的真实美术馆装裱工艺：
 * 1. 定义安全视觉美学钳制区间 `[MIN_DISPLAY_ASPECT, MAX_DISPLAY_ASPECT]`（`0.66f..1.45f`），
 *    避免超细长截图破坏 3D 纵深，同时保留横构图张力并防止撑破 3D 扇形卡组；
 * 2. 采用几何平均等面积视觉均衡策略，使 `1:1`、`3:4`、`4:3` 展品在 3D 扑克卡组与详情页中
 *    拥有同等沉稳的视觉体量，避免横图显得过矮小或竖图显得过大；
 * 3. 提供简洁等宽比例铭牌标签（`1:1` / `3:4` / `4:3` / `16:9` / `9:16`）与 TalkBack 自然中文朗读标签。
 */
object MuseumFrameAspectContract {

    /** 最小安全展示宽高比（避免超细长竖图破坏 3D 画框纵深比例）。 */
    const val MIN_DISPLAY_ASPECT: Float = 0.66f

    /** 最大安全展示宽高比（保留横构图张力，同时防止撑破 3D 扇形卡组布局）。 */
    const val MAX_DISPLAY_ASPECT: Float = 1.45f

    /** 默认安全回退宽高比（Pro Camera 3:4 经典竖幅）。 */
    const val DEFAULT_FALLBACK_ASPECT: Float = 0.75f

    /** 等面积视觉体量参考乘数（基于 3:4 / 1:1 / 4:3 几何平均面积温和微调，兼顾画面饱满与体量均衡）。 */
    private const val EQUAL_AREA_PRESENCE_FACTOR: Float = 1.06f

    // 标准 EXIF Orientation 常量（纯 Kotlin 声明，避免在 JVM 单元测试中依赖 Android ExifInterface）
    const val EXIF_ORIENTATION_NORMAL: Int = 1
    const val EXIF_ORIENTATION_TRANSPOSE: Int = 5
    const val EXIF_ORIENTATION_ROTATE_90: Int = 6
    const val EXIF_ORIENTATION_TRANSVERSE: Int = 7
    const val EXIF_ORIENTATION_ROTATE_270: Int = 8

    /**
     * 依据标准 EXIF Orientation 标签校正自然像素宽高（90° / 270° / 转置时自动交换宽高）。
     */
    fun applyExifOrientationDimensions(
        widthPx: Int,
        heightPx: Int,
        exifOrientation: Int,
    ): Pair<Int, Int> {
        val swapsAxes = exifOrientation == EXIF_ORIENTATION_ROTATE_90 ||
            exifOrientation == EXIF_ORIENTATION_ROTATE_270 ||
            exifOrientation == EXIF_ORIENTATION_TRANSPOSE ||
            exifOrientation == EXIF_ORIENTATION_TRANSVERSE
        return if (swapsAxes) {
            heightPx to widthPx
        } else {
            widthPx to heightPx
        }
    }

    /**
     * 将自然像素宽高安全映射至美学展示宽高比区间 `[MIN_DISPLAY_ASPECT, MAX_DISPLAY_ASPECT]`：
     * - 防御 `<= 0`、`NaN`、`Infinity` 或未知尺寸，安全回退至 [fallbackAspect]（或 [DEFAULT_FALLBACK_ASPECT]）；
     * - 严格将最终比值钳制在 `[0.66f, 1.45f]`。
     */
    fun resolveSafeAspectRatio(
        widthPx: Int,
        heightPx: Int,
        fallbackAspect: Float = DEFAULT_FALLBACK_ASPECT,
    ): Float {
        val raw = resolveRawAspectRatio(
            widthPx = widthPx,
            heightPx = heightPx,
            fallbackAspect = fallbackAspect,
        )
        return raw.coerceIn(MIN_DISPLAY_ASPECT, MAX_DISPLAY_ASPECT)
    }

    /**
     * 结合 EXIF 旋转角解析安全展示宽高比（90°/270° 自动交换宽高后映射至 `[0.66f, 1.45f]`）。
     */
    fun resolveSafeAspectRatioWithExif(
        widthPx: Int,
        heightPx: Int,
        exifOrientation: Int,
        fallbackAspect: Float = DEFAULT_FALLBACK_ASPECT,
    ): Float {
        val (uprightW, uprightH) = applyExifOrientationDimensions(widthPx, heightPx, exifOrientation)
        return resolveSafeAspectRatio(
            widthPx = uprightW,
            heightPx = uprightH,
            fallbackAspect = fallbackAspect,
        )
    }

    /**
     * 将宽高比精准归类至 5 档博物馆策展画幅：
     * - `< 0.70f` -> [CuratedAspectClass.PORTRAIT_TALL]（如 9:16、长竖构图）
     * - `[0.70f, 0.92f)` -> [CuratedAspectClass.PORTRAIT_3_4]（如 Pro 3:4、4:5 经典竖幅）
     * - `[0.92f, 1.08f]` -> [CuratedAspectClass.SQUARE_1_1]（如 Pico 1:1 方幅）
     * - `(1.08f, 1.56f]` -> [CuratedAspectClass.LANDSCAPE_4_3]（如常规 4:3 / 3:2 横幅）
     * - `> 1.56f` -> [CuratedAspectClass.LANDSCAPE_WIDE]（如 16:9 / 宽幅横图）
     *
     * 对 `<= 0`、`NaN`、`Infinity` 安全回退至 [CuratedAspectClass.PORTRAIT_3_4]。
     */
    fun classifyAspectRatio(aspectRatio: Float): CuratedAspectClass {
        if (!aspectRatio.isFinite() || aspectRatio <= 0f) {
            return CuratedAspectClass.PORTRAIT_3_4
        }
        return when {
            aspectRatio < 0.70f -> CuratedAspectClass.PORTRAIT_TALL
            aspectRatio < 0.92f -> CuratedAspectClass.PORTRAIT_3_4
            aspectRatio <= 1.08f -> CuratedAspectClass.SQUARE_1_1
            aspectRatio <= 1.56f -> CuratedAspectClass.LANDSCAPE_4_3
            else -> CuratedAspectClass.LANDSCAPE_WIDE
        }
    }

    /**
     * 在严格不超出 `maxWidthDp × maxHeightDp` 容器的前提下，按等面积视觉均衡策略精确计算画框外轮廓尺寸：
     * - 先以真实自然比例（无效时回退至 [fallbackAspect]）完成画幅分档与 `[0.66f, 1.45f]` 钳制；
     * - 计算 `3:4`、`1:1`、`4:3` 三档标准画幅在当前容器内最大面积的几何平均作为等面积视觉锚点，
     *   温和收束超大面积竖幅的视觉体量，同时让方图与横图充分利用容器宽度，消除“横图矮小、竖图臃肿”的失衡感；
     * - 严格保证 `widthDp <= maxWidthDp`、`heightDp <= maxHeightDp` 且 `widthDp / heightDp == contentAspectRatio`。
     */
    fun computeFittedFrameGeometry(
        maxWidthDp: Float,
        maxHeightDp: Float,
        naturalWidthPx: Int,
        naturalHeightPx: Int,
        fallbackAspect: Float = DEFAULT_FALLBACK_ASPECT,
    ): FittedFrameGeometry {
        val rawAspect = resolveRawAspectRatio(
            widthPx = naturalWidthPx,
            heightPx = naturalHeightPx,
            fallbackAspect = fallbackAspect,
        )
        val clampedAspect = rawAspect.coerceIn(MIN_DISPLAY_ASPECT, MAX_DISPLAY_ASPECT)
        val isClamped = rawAspect < MIN_DISPLAY_ASPECT || rawAspect > MAX_DISPLAY_ASPECT
        val aspectClass = classifyAspectRatio(rawAspect)

        if (!maxWidthDp.isFinite() || !maxHeightDp.isFinite() || maxWidthDp <= 0f || maxHeightDp <= 0f) {
            return FittedFrameGeometry(
                widthDp = 0f,
                heightDp = 0f,
                contentAspectRatio = clampedAspect,
                aspectClass = aspectClass,
                isClamped = isClamped,
            )
        }

        // 1. 当前比例在容器内的最大无溢出包络尺寸
        val maxFitWidth = minOf(maxWidthDp, maxHeightDp * clampedAspect)
        val maxFitHeight = maxFitWidth / clampedAspect
        val maxFitArea = maxFitWidth * maxFitHeight

        // 2. 以 3:4 / 1:1 / 4:3 三档经典画幅的最大容器面积几何平均作为等面积均衡锚点
        val areaPortrait = maxFittingArea(maxWidthDp, maxHeightDp, 0.75f)
        val areaSquare = maxFittingArea(maxWidthDp, maxHeightDp, 1.0f)
        val areaLandscape = maxFittingArea(maxWidthDp, maxHeightDp, 4f / 3f)
        val balancedGeoMeanArea = cbrt(
            (areaPortrait.toDouble() * areaSquare.toDouble() * areaLandscape.toDouble())
                .coerceAtLeast(1.0),
        ).toFloat()
        val targetCapArea = balancedGeoMeanArea * EQUAL_AREA_PRESENCE_FACTOR

        // 3. 若当前画幅最大面积超出等面积锚点，则按原比例温和收敛至均衡体量，绝不改变宽高比
        val resolvedArea = minOf(maxFitArea, targetCapArea).coerceAtLeast(0f)
        var fittedWidth = sqrt(resolvedArea * clampedAspect)
        var fittedHeight = if (clampedAspect > 0f) fittedWidth / clampedAspect else 0f

        // 浮点舍入安全双重钳位，100% 保证绝不越出 maxWidthDp × maxHeightDp
        if (fittedWidth > maxWidthDp) {
            fittedWidth = maxWidthDp
            fittedHeight = fittedWidth / clampedAspect
        }
        if (fittedHeight > maxHeightDp) {
            fittedHeight = maxHeightDp
            fittedWidth = fittedHeight * clampedAspect
        }

        return FittedFrameGeometry(
            widthDp = fittedWidth.coerceIn(0f, maxWidthDp),
            heightDp = fittedHeight.coerceIn(0f, maxHeightDp),
            contentAspectRatio = clampedAspect,
            aspectClass = aspectClass,
            isClamped = isClamped,
        )
    }

    /**
     * 为已知拍摄记录在异步探测返回前提供合理即时默认比例（零阻塞、零闪烁）：
     * - 含 Pico / 1:1 标识的记录即时默认为 `1.0f`；
     * - 其余拍摄/导入记录即时默认为经典 `0.75f`（3:4），待后台零解码探测完成后平滑贴合真实比例。
     */
    fun inferDefaultAspectRatio(
        stampText: String = "",
        sourceMediaUri: String? = null,
    ): Float {
        val normalizedStamp = stampText.trim().uppercase()
        return when {
            normalizedStamp.contains("16:9") -> MAX_DISPLAY_ASPECT
            normalizedStamp.contains("4:3") -> 4f / 3f
            normalizedStamp.contains("3:4") -> 0.75f
            normalizedStamp.contains("PICO") || normalizedStamp.contains("1:1") -> 1.0f
            sourceMediaUri.isNullOrBlank() -> DEFAULT_FALLBACK_ASPECT
            else -> DEFAULT_FALLBACK_ASPECT
        }
    }

    /**
     * 返回简洁等宽比例铭牌文案（配合 `fontFeatureSettings = "tnum"`）。
     */
    fun formatAspectBadgeLabel(aspectClass: CuratedAspectClass): String = when (aspectClass) {
        CuratedAspectClass.SQUARE_1_1 -> "1:1"
        CuratedAspectClass.PORTRAIT_3_4 -> "3:4"
        CuratedAspectClass.PORTRAIT_TALL -> "9:16"
        CuratedAspectClass.LANDSCAPE_4_3 -> "4:3"
        CuratedAspectClass.LANDSCAPE_WIDE -> "16:9"
    }

    /**
     * 返回自然中文 TalkBack 无障碍画幅朗读描述。
     */
    fun formatAspectTalkBackLabel(aspectClass: CuratedAspectClass): String = when (aspectClass) {
        CuratedAspectClass.SQUARE_1_1 -> "一比一方幅"
        CuratedAspectClass.PORTRAIT_3_4 -> "三比四竖幅"
        CuratedAspectClass.PORTRAIT_TALL -> "长竖幅"
        CuratedAspectClass.LANDSCAPE_4_3 -> "四比三横幅"
        CuratedAspectClass.LANDSCAPE_WIDE -> "宽幅横图"
    }

    private fun resolveRawAspectRatio(
        widthPx: Int,
        heightPx: Int,
        fallbackAspect: Float,
    ): Float {
        if (widthPx > 0 && heightPx > 0) {
            val ratio = widthPx.toFloat() / heightPx.toFloat()
            if (ratio.isFinite() && ratio > 0f) {
                return ratio
            }
        }
        return if (fallbackAspect.isFinite() && fallbackAspect > 0f) {
            fallbackAspect
        } else {
            DEFAULT_FALLBACK_ASPECT
        }
    }

    private fun maxFittingArea(maxWidthDp: Float, maxHeightDp: Float, aspect: Float): Float {
        val w = minOf(maxWidthDp, maxHeightDp * aspect)
        val h = w / aspect
        return (w * h).coerceAtLeast(1f)
    }
}

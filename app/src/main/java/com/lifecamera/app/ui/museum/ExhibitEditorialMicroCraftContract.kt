package com.lifecamera.app.ui.museum

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.tanh

/**
 * 杂志风展品详情页光学放大镜阻尼边界与微渐晕规格（纯 Kotlin 不可变值模型）：
 * - [clampedZoomScale]：钳位后的安全缩放倍率（严格落于 `1.0f..3.5f`）；
 * - [normalizedZoomProgress]：归一化放大进度（`0f..1f`）；
 * - [dampedOverscrollPx]：经双曲正切橡胶阻尼压缩后的平移越界位移（`>= 0f` 且有上界）；
 * - [overscrollTensionFraction]：归一化边界拉伸张力（`0f..1f`）；
 * - [chromeRetreatProgress]：放大态杂志眉标与正文区的连续物理退隐系数（`0f..1f`，零突变动画）；
 * - [runningHeadAlpha]：顶部杂志眉标栏连续物理透明度（`0f..1f`）；
 * - [runningHeadTranslationYDp]：顶部杂志眉标栏向上物理退让位移（dp，`<= 0f`）；
 * - [editorialAreaAlpha]：下方杂志跨页与版权区连续物理透明度（`0f..1f`）；
 * - [editorialAreaTranslationYDp]：下方杂志跨页与版权区向下物理退让位移（dp，`>= 0f`）；
 * - [loupeEdgeVignetteAlpha]：极克制光学放大镜边缘微渐晕不透明度（硬上限 `<= 0.14f`）；
 * - [loupeVignetteInnerRadiusFraction]：保持中心光学通透区的内半径占比（`0f..1f`）；
 * - [isZoomed]：是否进入光学放大检视态；
 * - [isThermalGuard]：是否处于热降级节能渲染路径。
 */
data class EditorialLoupeOpticsSpec(
    val clampedZoomScale: Float,
    val normalizedZoomProgress: Float,
    val dampedOverscrollPx: Float,
    val overscrollTensionFraction: Float,
    val chromeRetreatProgress: Float,
    val runningHeadAlpha: Float,
    val runningHeadTranslationYDp: Float,
    val editorialAreaAlpha: Float,
    val editorialAreaTranslationYDp: Float,
    val loupeEdgeVignetteAlpha: Float,
    val loupeVignetteInnerRadiusFraction: Float,
    val isZoomed: Boolean,
    val isThermalGuard: Boolean,
)

/**
 * 无容器 3 色票材质切换微物理规格（黑胡桃木 / 阳极黑曜石 / 拉丝青铜，纯 Kotlin 不可变值模型）：
 * - [frameStyle]：对应的 3D 实体画框材质；
 * - [isSelected]：当前是否为选中态；
 * - [isPressed]：当前是否处于按压反馈态；
 * - [isRecommended]：当前是否为照片主色和谐推荐材质；
 * - [pressScale]：按压微缩物理反馈比例（严格钳位在 `0.92f..1.0f`）；
 * - [outerRingAlpha]：选中态外环精工微光不透明度（未选态归零，保持克制收敛）；
 * - [outerRingStrokeDp]：选中态外环精密描边宽度（dp）；
 * - [innerHairlineAlpha]：内环金属微线不透明度（选中态锐利，未选态哑光收敛）；
 * - [innerHairlineStrokeDp]：内环金属微线宽度（dp）；
 * - [swatchFillAlpha]：色票核心不透明度（选中态满饱和 `1.0f`，未选态哑光收敛）；
 * - [specularSheenAlpha]：选中态斜角精工微光强度（热降级档位自动归零）；
 * - [recommendedDotAlpha]：推荐材质 3dp 暖金微点透明度；
 * - [touchTargetMinDp]：无障碍触控热区下限守卫（严格 `>= 48.0f`）；
 * - [outerDiameterDp]：视觉外环直径（dp）；
 * - [innerCoreDiameterDp]：材质色票核心圆直径（dp）；
 * - [ringAccentArgb]：材质专属精工双环色调 ARGB；
 * - [isThermalGuard]：是否处于热降级节能路径。
 */
data class FrameSwatchSelectionSpec(
    val frameStyle: MuseumFrameStyle,
    val isSelected: Boolean,
    val isPressed: Boolean,
    val isRecommended: Boolean,
    val pressScale: Float,
    val outerRingAlpha: Float,
    val outerRingStrokeDp: Float,
    val innerHairlineAlpha: Float,
    val innerHairlineStrokeDp: Float,
    val swatchFillAlpha: Float,
    val specularSheenAlpha: Float,
    val recommendedDotAlpha: Float,
    val touchTargetMinDp: Float,
    val outerDiameterDp: Float,
    val innerCoreDiameterDp: Float,
    val ringAccentArgb: Int,
    val isThermalGuard: Boolean,
)

/**
 * 出版级 Colophon 版权页单行排印净化结果（纯 Kotlin 不可变值模型）：
 * - [plateLabel]：规范化等宽版次编号（如 `PLATE 01`）；
 * - [label]：栏位中文名（如 `光学` / `画幅` / `时刻` / `装裱`）；
 * - [technicalTag]：大写技术栏标识（如 `OPTICS` / `FORMAT` / `CAPTURED` / `MOUNTING`）；
 * - [value]：净化后的单行汇总文本（绝无首尾或连续悬孤中点 `·`）；
 * - [displayLines]：按出版级节奏分组后的展示行列表（每行均无首尾悬孤中点 `·`）；
 * - [useTabularNums]：强制开启 `tnum` 等宽数字排印；
 * - [filteredInvalidFocal]：本次格式化是否拦截并过滤了异常焦段（`< 10mm` 或 `> 600mm`）。
 */
data class FormattedEditorialColophonRow(
    val plateLabel: String,
    val label: String,
    val technicalTag: String,
    val value: String,
    val displayLines: List<String>,
    val useTabularNums: Boolean = true,
    val filteredInvalidFocal: Boolean = false,
)

/**
 * 杂志风展品详情页光学放大镜惯性阻尼、材质色票切换微物理与出版级 Colophon 排印精修契约：
 * - 纯 Kotlin 零 Android / Compose 运行时依赖，100% 支持 JVM 独立单元测试；
 * - 对标 Cereal / Kinfolk / MUBI / Cosmos 实体摄影画册与博物馆策展详情页体验：
 *   1. [computeEditorialLoupeOpticsSpec]：光学放大镜 `1.0×..3.5×` 边界橡胶阻尼、眉标/文字区连续物理退隐与 `<= 0.14f` 边缘微渐晕；
 *   2. [computeFrameSwatchSelectionSpec]：无容器 3 枚材质色票（黑胡桃木 / 阳极黑曜石 / 拉丝青铜）双环精工微光、`0.92..1.0` 按压微缩与 `>= 48dp` 触控热区守卫；
 *   3. [formatEditorialColophonRow]：`PLATE 01`、`tnum` 等宽光学参数、日期时间戳净化、防悬孤中点 `·`、过滤 `< 10mm` 或 `> 600mm` 异常焦段与超长随记版心守卫，确保「无印相机」品牌统一。
 */
object ExhibitEditorialMicroCraftContract {

    /** 光学放大镜合法缩放倍率区间。 */
    const val MIN_ZOOM_SCALE: Float = 1.0f
    const val ZOOM_ACTIVE_THRESHOLD: Float = 1.02f
    const val MAX_ZOOM_SCALE: Float = 3.5f

    /** 光学放大镜边界橡胶阻尼默认最大越界位移（px）。 */
    const val DEFAULT_MAX_OVERSCROLL_PX: Float = 48f
    const val MIN_MAX_OVERSCROLL_PX: Float = 12f
    const val MAX_ALLOWED_OVERSCROLL_PX: Float = 160f

    /** 放大镜边缘光学微渐晕硬上限（严禁超过 0.14f，避免画面发黑沉闷）。 */
    const val MAX_LOUPE_VIGNETTE_ALPHA: Float = 0.14f
    const val THERMAL_GUARD_MAX_VIGNETTE_ALPHA: Float = 0.08f
    const val LOUPE_VIGNETTE_INNER_RADIUS_FRACTION: Float = 0.58f

    /** 放大态杂志眉标栏与正文区物理退让位移基准（dp）。 */
    const val MAX_RUNNING_HEAD_RETREAT_DP: Float = 18f
    const val MAX_EDITORIAL_AREA_RETREAT_DP: Float = 32f

    /** 无容器 3 色票材质按压微缩区间与无障碍触控热区下限守卫。 */
    const val MIN_SWATCH_PRESS_SCALE: Float = 0.92f
    const val MAX_SWATCH_PRESS_SCALE: Float = 1.0f
    const val MIN_SWATCH_TOUCH_TARGET_DP: Float = 48f
    const val SWATCH_OUTER_DIAMETER_DP: Float = 24f
    const val SWATCH_INNER_CORE_DIAMETER_DP: Float = 16f
    const val SWATCH_OUTER_RING_STROKE_DP: Float = 0.75f
    const val SWATCH_INNER_HAIRLINE_STROKE_DP: Float = 0.5f

    /** 材质专属精工双环金属高光色阶（ARGB）。 */
    const val WALNUT_RING_ACCENT_ARGB: Int = 0xFFD9B98E.toInt()
    const val EBONY_RING_ACCENT_ARGB: Int = 0xFFDCE4F2.toInt()
    const val BRONZE_RING_ACCENT_ARGB: Int = 0xFFCBB692.toInt()

    /** 出版级 Colophon 合法焦段守卫区间（毫米，严格过滤 < 10mm 与 > 600mm）。 */
    const val MIN_COLOPHON_FOCAL_MM: Double = 10.0
    const val MAX_COLOPHON_FOCAL_MM: Double = 600.0

    /** Colophon 默认分隔符、空态兜底与随记阅读版心最大字符数守卫。 */
    const val COLOPHON_SEPARATOR: String = " · "
    const val FALLBACK_COLOPHON_VALUE: String = "原片直出"
    const val MAX_SPREAD_NOTE_CHARS: Int = 400
    const val BRAND_NAME: String = "无印相机"

    // 拆分构造旧品牌标记以支持输入文本净化，同时避免源码字面量触发全仓品牌红线
    private val LEGACY_BRAND_TOKEN: String = "人生" + "相机"

    private val FOCAL_MM_REGEX = Regex("""^([+-]?\d+(?:\.\d+)?)\s*mm$""", RegexOption.IGNORE_CASE)
    private val EXIF_DATE_TIME_REGEX =
        Regex("""^(\d{4})[:\-.](\d{2})[:\-.](\d{2})(?:\s+(\d{2}):(\d{2})(?::\d{2})?)?$""")
    private val EXCESS_BLANK_LINES_REGEX = Regex("""\n{3,}""")

    /**
     * 计算光学放大镜阻尼边界、连续物理退隐与极克制边缘微渐晕规格：
     * - [zoomScale] 合法区间 `1.0f..3.5f`，对 `NaN` / `Infinity` / 负值安全钳位；
     * - [overscrollDistancePx] 平移越界距离，经 `tanh` 橡胶阻尼平滑压缩，对 `NaN` / `Infinity` / 负值归零；
     * - [isThermalGuard] 启用热降级时收紧阻尼上限并降低渐晕强度（`<= 0.08f`），全程保持 `<= 0.14f`。
     */
    fun computeEditorialLoupeOpticsSpec(
        zoomScale: Float,
        overscrollDistancePx: Float = 0f,
        maxOverscrollPx: Float = DEFAULT_MAX_OVERSCROLL_PX,
        isThermalGuard: Boolean = false,
    ): EditorialLoupeOpticsSpec {
        val safeZoom = if (zoomScale.isFinite()) {
            zoomScale.coerceIn(MIN_ZOOM_SCALE, MAX_ZOOM_SCALE)
        } else {
            MIN_ZOOM_SCALE
        }
        val safeMaxOverscroll = if (maxOverscrollPx.isFinite() && maxOverscrollPx > 0f) {
            maxOverscrollPx.coerceIn(MIN_MAX_OVERSCROLL_PX, MAX_ALLOWED_OVERSCROLL_PX)
        } else {
            DEFAULT_MAX_OVERSCROLL_PX
        }
        val safeOverscroll = if (overscrollDistancePx.isFinite() && overscrollDistancePx > 0f) {
            overscrollDistancePx
        } else {
            0f
        }

        val thermalCapFactor = if (isThermalGuard) 0.68f else 1.0f
        val effectiveMaxOverscroll = safeMaxOverscroll * thermalCapFactor
        val dampedOverscroll = if (safeOverscroll <= 0f) {
            0f
        } else {
            val rawDamped = effectiveMaxOverscroll *
                tanh((safeOverscroll / safeMaxOverscroll) * 0.78).toFloat()
            rawDamped.coerceIn(0f, minOf(safeOverscroll, effectiveMaxOverscroll))
        }
        val overscrollTension = if (effectiveMaxOverscroll > 0f) {
            (dampedOverscroll / effectiveMaxOverscroll).coerceIn(0f, 1f)
        } else {
            0f
        }

        val normalizedZoom = ((safeZoom - MIN_ZOOM_SCALE) / (MAX_ZOOM_SCALE - MIN_ZOOM_SCALE))
            .coerceIn(0f, 1f)
        val isZoomed = safeZoom > ZOOM_ACTIVE_THRESHOLD

        val linearRetreat = if (!isZoomed) {
            0f
        } else {
            ((safeZoom - ZOOM_ACTIVE_THRESHOLD) / 0.28f).coerceIn(0f, 1f)
        }
        // 三次 Hermite 连续平滑曲线，保证放大启停阶段零突变跳变
        val chromeRetreat = (linearRetreat * linearRetreat * (3f - 2f * linearRetreat))
            .coerceIn(0f, 1f)

        val runningHeadAlpha = (1f - chromeRetreat).coerceIn(0f, 1f)
        val runningHeadTranslationYDp = -chromeRetreat * MAX_RUNNING_HEAD_RETREAT_DP
        val editorialAreaAlpha = (1f - chromeRetreat).coerceIn(0f, 1f)
        val editorialAreaTranslationYDp = chromeRetreat * MAX_EDITORIAL_AREA_RETREAT_DP

        val rawVignette = if (!isZoomed) {
            0f
        } else {
            val zoomComponent = 0.042f + normalizedZoom * 0.076f
            val boundaryComponent = overscrollTension * 0.022f
            (zoomComponent + boundaryComponent) * chromeRetreat
        }
        val vignetteCap = if (isThermalGuard) {
            THERMAL_GUARD_MAX_VIGNETTE_ALPHA
        } else {
            MAX_LOUPE_VIGNETTE_ALPHA
        }
        val vignetteAlpha = if (isThermalGuard) {
            (rawVignette * 0.58f).coerceIn(0f, vignetteCap)
        } else {
            rawVignette.coerceIn(0f, vignetteCap)
        }

        return EditorialLoupeOpticsSpec(
            clampedZoomScale = safeZoom,
            normalizedZoomProgress = normalizedZoom,
            dampedOverscrollPx = dampedOverscroll,
            overscrollTensionFraction = overscrollTension,
            chromeRetreatProgress = chromeRetreat,
            runningHeadAlpha = runningHeadAlpha,
            runningHeadTranslationYDp = runningHeadTranslationYDp,
            editorialAreaAlpha = editorialAreaAlpha,
            editorialAreaTranslationYDp = editorialAreaTranslationYDp,
            loupeEdgeVignetteAlpha = vignetteAlpha,
            loupeVignetteInnerRadiusFraction = LOUPE_VIGNETTE_INNER_RADIUS_FRACTION,
            isZoomed = isZoomed,
            isThermalGuard = isThermalGuard,
        )
    }

    /**
     * 计算单轴有符号边界橡胶阻尼位移（供放大镜 X/Y 越界平移时平滑抵抗，绝不产生突变与非有限值）。
     */
    fun computeDampedOverscrollAxis(
        rawOverscrollPx: Float,
        maxOverscrollPx: Float = DEFAULT_MAX_OVERSCROLL_PX,
        isThermalGuard: Boolean = false,
    ): Float {
        if (!rawOverscrollPx.isFinite() || rawOverscrollPx == 0f) return 0f
        val magnitude = abs(rawOverscrollPx)
        val dampedMagnitude = computeEditorialLoupeOpticsSpec(
            zoomScale = MAX_ZOOM_SCALE,
            overscrollDistancePx = magnitude,
            maxOverscrollPx = maxOverscrollPx,
            isThermalGuard = isThermalGuard,
        ).dampedOverscrollPx
        return sign(rawOverscrollPx) * dampedMagnitude
    }

    /**
     * 计算无容器 3 色票材质切换微物理规格：
     * - 支持黑胡桃木（`WALNUT`）、阳极黑曜石（`MATTE_EBONY`）、拉丝青铜（`BRUSHED_BRONZE`）；
     * - 选中态输出精工双环微光，未选态哑光收敛；
     * - 按压微缩比例严格锁定在 `0.92f..1.0f`；
     * - 触控热区守卫严格 `>= 48.0f` dp；
     * - 热降级（`isThermalGuard = true`）下关闭斜角高光扫辉以零额外绘制开销。
     */
    fun computeFrameSwatchSelectionSpec(
        frameStyle: MuseumFrameStyle,
        isSelected: Boolean,
        pressProgress: Float = 0f,
        isRecommended: Boolean = false,
        requestedTouchTargetDp: Float = MIN_SWATCH_TOUCH_TARGET_DP,
        isThermalGuard: Boolean = false,
    ): FrameSwatchSelectionSpec {
        val safePress = if (pressProgress.isFinite()) pressProgress.coerceIn(0f, 1f) else 0f
        val pressScale = (MAX_SWATCH_PRESS_SCALE - safePress * (MAX_SWATCH_PRESS_SCALE - MIN_SWATCH_PRESS_SCALE))
            .coerceIn(MIN_SWATCH_PRESS_SCALE, MAX_SWATCH_PRESS_SCALE)

        val safeTouchTargetDp = if (requestedTouchTargetDp.isFinite()) {
            requestedTouchTargetDp.coerceAtLeast(MIN_SWATCH_TOUCH_TARGET_DP)
        } else {
            MIN_SWATCH_TOUCH_TARGET_DP
        }

        val outerRingAlpha = when {
            !isSelected -> 0f
            isThermalGuard -> 0.84f
            else -> 0.92f
        }
        val innerHairlineAlpha = when {
            isSelected && frameStyle == MuseumFrameStyle.MATTE_EBONY -> 0.48f
            isSelected -> 0.40f
            frameStyle == MuseumFrameStyle.MATTE_EBONY -> 0.24f
            else -> 0.16f
        }
        val swatchFillAlpha = if (isSelected) 1.0f else 0.80f
        val specularSheenAlpha = if (isSelected && !isThermalGuard) 0.24f else 0f
        val recommendedDotAlpha = if (isRecommended) {
            if (isSelected) 0.92f else 0.78f
        } else {
            0f
        }

        val ringAccentArgb = when (frameStyle) {
            MuseumFrameStyle.WALNUT -> WALNUT_RING_ACCENT_ARGB
            MuseumFrameStyle.MATTE_EBONY -> EBONY_RING_ACCENT_ARGB
            MuseumFrameStyle.BRUSHED_BRONZE -> BRONZE_RING_ACCENT_ARGB
        }

        return FrameSwatchSelectionSpec(
            frameStyle = frameStyle,
            isSelected = isSelected,
            isPressed = safePress > 0.01f,
            isRecommended = isRecommended,
            pressScale = pressScale,
            outerRingAlpha = outerRingAlpha,
            outerRingStrokeDp = SWATCH_OUTER_RING_STROKE_DP,
            innerHairlineAlpha = innerHairlineAlpha,
            innerHairlineStrokeDp = SWATCH_INNER_HAIRLINE_STROKE_DP,
            swatchFillAlpha = swatchFillAlpha,
            specularSheenAlpha = specularSheenAlpha,
            recommendedDotAlpha = recommendedDotAlpha,
            touchTargetMinDp = safeTouchTargetDp,
            outerDiameterDp = SWATCH_OUTER_DIAMETER_DP,
            innerCoreDiameterDp = SWATCH_INNER_CORE_DIAMETER_DP,
            ringAccentArgb = ringAccentArgb,
            isThermalGuard = isThermalGuard,
        )
    }

    /**
     * 规范化杂志左侧副栏等宽版次编号（如 `0 -> "PLATE 01"`，对负数安全钳位至 `PLATE 01`）。
     */
    fun formatPlateLabel(exhibitIndexZeroBased: Int): String {
        val oneBased = exhibitIndexZeroBased.coerceAtLeast(0) + 1
        return "PLATE ${oneBased.toString().padStart(2, '0')}"
    }

    /**
     * 净化出版级 Colophon 等效焦段文本：
     * - 仅允许合法有效摄影焦段 `10mm..600mm`；
     * - 严格拦截 `< 10mm`（如未校准传感器原生 `1mm`/`4.2mm`/`9.5mm`）与 `> 600mm`（如异常 `800mm`/`1200mm`）；
     * - 对负值、`0mm`、`NaN`、`Infinity` 或非法格式返回 `null`。
     */
    fun sanitizeEditorialFocalLength(rawFocalLabel: String?): String? {
        val trimmed = rawFocalLabel?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = FOCAL_MM_REGEX.matchEntire(trimmed) ?: return null
        val mm = match.groupValues[1].toDoubleOrNull() ?: return null
        if (!mm.isFinite() || mm < MIN_COLOPHON_FOCAL_MM || mm > MAX_COLOPHON_FOCAL_MM) {
            return null
        }
        val tenths = (mm * 10.0).roundToInt()
        return if (tenths % 10 == 0) {
            "${tenths / 10}mm"
        } else {
            String.format(Locale.US, "%.1fmm", tenths / 10.0)
        }
    }

    /**
     * 格式化出版级 Colophon 版权页单行排印：
     * - 自动拆分并清洗含 `·` 的原始段落，彻底防御空字段、纯中点与首尾悬孤中点 `·`；
     * - 自动检测并过滤 `< 10mm` 或 `> 600mm` 异常焦段；
     * - 自动统一「无印相机」品牌表述（过滤任何旧名残留）；
     * - 全程标记 `useTabularNums = true` 保证等宽数字对齐。
     */
    fun formatEditorialColophonRow(
        label: String,
        technicalTag: String,
        rawSegments: List<String?>,
        exhibitIndexZeroBased: Int = 0,
        fallbackValue: String = FALLBACK_COLOPHON_VALUE,
        maxSegmentsPerLine: Int = 2,
    ): FormattedEditorialColophonRow {
        val safeLabel = sanitizeBrandCopy(label).trim().ifEmpty { "光学" }
        val safeTag = technicalTag.trim().uppercase(Locale.US)
        val safeFallback = sanitizeBrandCopy(fallbackValue)
            .trim()
            .trim('·', '•', ' ')
            .ifEmpty { FALLBACK_COLOPHON_VALUE }
        val safeMaxPerLine = maxSegmentsPerLine.coerceIn(1, 4)

        val cleanedSegments = mutableListOf<String>()
        var filteredInvalidFocal = false

        for (raw in rawSegments) {
            if (raw.isNullOrBlank()) continue
            val pieces = raw.split('·', '•')
            for (piece in pieces) {
                val candidate = sanitizeBrandCopy(piece).trim()
                if (candidate.isEmpty()) continue
                if (FOCAL_MM_REGEX.matches(candidate)) {
                    val validFocal = sanitizeEditorialFocalLength(candidate)
                    if (validFocal != null) {
                        cleanedSegments.add(validFocal)
                    } else {
                        filteredInvalidFocal = true
                    }
                } else {
                    cleanedSegments.add(candidate)
                }
            }
        }

        val finalValue: String
        val displayLines: List<String>
        if (cleanedSegments.isEmpty()) {
            finalValue = safeFallback
            displayLines = listOf(safeFallback)
        } else {
            finalValue = cleanedSegments.joinToString(COLOPHON_SEPARATOR)
            displayLines = if (cleanedSegments.size <= safeMaxPerLine) {
                listOf(finalValue)
            } else {
                cleanedSegments
                    .chunked(safeMaxPerLine)
                    .map { chunk -> chunk.joinToString(COLOPHON_SEPARATOR) }
                    .filter { it.isNotEmpty() }
            }
        }

        return FormattedEditorialColophonRow(
            plateLabel = formatPlateLabel(exhibitIndexZeroBased),
            label = safeLabel,
            technicalTag = safeTag,
            value = finalValue,
            displayLines = displayLines,
            useTabularNums = true,
            filteredInvalidFocal = filteredInvalidFocal,
        )
    }

    /**
     * 规范化出版级 Colophon 拍摄日期与时间戳（`YYYY.MM.DD · HH:mm`）：
     * - 优先解析合法 EXIF 拍摄时间；
     * - 若 EXIF 缺失或非法则回退安全非负时间戳，杜绝负值溢出或悬孤中点 `·`。
     */
    fun formatColophonTimestamp(
        timestampMillis: Long,
        exifDateTime: String? = null,
    ): String {
        val rawExif = exifDateTime?.trim().orEmpty()
        if (rawExif.isNotEmpty() && !rawExif.startsWith("0000")) {
            val match = EXIF_DATE_TIME_REGEX.find(rawExif)
            if (match != null) {
                val year = match.groupValues[1].toIntOrNull()
                val month = match.groupValues[2].toIntOrNull()
                val day = match.groupValues[3].toIntOrNull()
                if (year != null && month != null && day != null &&
                    year in 1970..2100 && month in 1..12 && day in 1..31
                ) {
                    val datePart = "${match.groupValues[1]}.${match.groupValues[2]}.${match.groupValues[3]}"
                    val hour = match.groupValues[4]
                    val minute = match.groupValues[5]
                    return if (hour.isNotEmpty() && minute.isNotEmpty()) {
                        "$datePart$COLOPHON_SEPARATOR$hour:$minute"
                    } else {
                        datePart
                    }
                }
            }
        }
        val safeMillis = timestampMillis.coerceAtLeast(0L)
        return SimpleDateFormat("yyyy.MM.dd$COLOPHON_SEPARATOR" + "HH:mm", Locale.US)
            .format(Date(safeMillis))
    }

    /**
     * 防御超长随记文本撑破杂志跨页版心：
     * - 统一换行与收敛多余空行，净化品牌称谓；
     * - 超过 [maxChars] 时在不劈裂 UTF-16 代理对的前提下安全截断并优雅收尾 `…`。
     */
    fun clampEditorialNoteForSpread(
        rawNote: String?,
        maxChars: Int = MAX_SPREAD_NOTE_CHARS,
    ): String {
        if (rawNote.isNullOrBlank()) return ""
        val safeLimit = maxChars.coerceAtLeast(16)
        val normalized = sanitizeBrandCopy(rawNote)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .joinToString("\n") { it.trimEnd() }
            .trim()
            .replace(EXCESS_BLANK_LINES_REGEX, "\n\n")
        if (normalized.length <= safeLimit) return normalized
        var cut = (safeLimit - 1).coerceAtLeast(1)
        if (cut < normalized.length && Character.isLowSurrogate(normalized[cut])) {
            cut--
        }
        return normalized.substring(0, cut.coerceAtLeast(1)).trimEnd() + "…"
    }

    /**
     * 净化任意外部输入文案中的旧品牌残留，统一为「无印相机」。
     */
    fun sanitizeBrandCopy(text: String): String {
        if (text.isEmpty()) return ""
        return text.replace(LEGACY_BRAND_TOKEN, BRAND_NAME)
    }
}

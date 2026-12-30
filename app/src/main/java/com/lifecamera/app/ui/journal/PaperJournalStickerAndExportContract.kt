package com.lifecamera.app.ui.journal

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 无印风格极简实体手账贴纸/和纸胶带类型。
 */
@Serializable
enum class JournalStickerKind(
    val displayName: String,
    val accessibilityDescription: String,
    val widthRatioToMinDim: Float,
    val aspectRatio: Float,
    val defaultColorArgb: Long,
) {
    /** 暖米白半透明撕边和纸胶带 */
    WASHI_TAPE_WARM(
        displayName = "和纸胶带",
        accessibilityDescription = "暖色和纸胶带贴纸",
        widthRatioToMinDim = 0.34f,
        aspectRatio = 3.2f,
        defaultColorArgb = 0xFFE9DFCE,
    ),

    /** 复古双框日期微邮戳 */
    DATE_STAMP(
        displayName = "日期微邮戳",
        accessibilityDescription = "日期微邮戳贴纸",
        widthRatioToMinDim = 0.28f,
        aspectRatio = 2.3f,
        defaultColorArgb = 0xFFD94A38,
    ),

    /** 浮雕感暖红火漆微印 */
    WAX_SEAL(
        displayName = "火漆微印",
        accessibilityDescription = "火漆微印贴纸",
        widthRatioToMinDim = 0.16f,
        aspectRatio = 1.0f,
        defaultColorArgb = 0xFFB83E32,
    ),

    /** 相片手工牛皮纸胶角贴 */
    POLAROID_CORNER(
        displayName = "胶角贴",
        accessibilityDescription = "相片胶角贴纸",
        widthRatioToMinDim = 0.15f,
        aspectRatio = 1.0f,
        defaultColorArgb = 0xFFD6BE9A,
    ),

    /** 手绘四芒星微标 */
    STAR_MARK(
        displayName = "手绘微星标",
        accessibilityDescription = "手绘微星标贴纸",
        widthRatioToMinDim = 0.14f,
        aspectRatio = 1.0f,
        defaultColorArgb = 0xFFF5EFE4,
    ),

    /** 手绘弧线指示箭头 */
    ARROW_DOODLE(
        displayName = "指示箭头",
        accessibilityDescription = "手绘指示箭头贴纸",
        widthRatioToMinDim = 0.22f,
        aspectRatio = 1.6f,
        defaultColorArgb = 0xFFF5EFE4,
    ),
}

/**
 * 自由手账文字便签字体样式。
 */
@Serializable
enum class JournalTextFontStyle(
    val displayName: String,
    val accessibilityDescription: String,
) {
    /** 温润手写衬线（霞鹜文楷） */
    HANDWRITING_SERIF(
        displayName = "手写衬线",
        accessibilityDescription = "手写衬线字体",
    ),

    /** 现代克制无衬线 */
    MODERN_SANS(
        displayName = "无衬线",
        accessibilityDescription = "现代无衬线字体",
    ),

    /** 机械打字机等宽（JetBrains Mono） */
    TYPEWRITER_MONO(
        displayName = "打字机",
        accessibilityDescription = "打字机等宽字体",
    ),
}

/**
 * 单枚非破坏性手账贴纸/和纸胶带图层（归一化中心坐标，跨屏与高清导出 100% 等比对齐）。
 */
@Serializable
data class JournalStickerItem(
    val id: String,
    val kind: JournalStickerKind,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scale: Float = 1.0f,
    val rotationDeg: Float = 0f,
    val colorArgb: Long = kind.defaultColorArgb,
    val label: String = "",
) {
    /** 返回清洗后的安全贴纸对象，防御 `NaN` / `Infinity` 与越界数值。 */
    fun sanitized(): JournalStickerItem = JournalStickerItem(
        id = id.trim().ifEmpty { "sticker_${System.nanoTime()}" },
        kind = kind,
        x = PaperJournalContract.sanitizeNormalizedCoord(x),
        y = PaperJournalContract.sanitizeNormalizedCoord(y),
        scale = PaperJournalStickerAndExportContract.sanitizeLayerScale(scale),
        rotationDeg = PaperJournalStickerAndExportContract.sanitizeRotationDeg(rotationDeg),
        colorArgb = colorArgb,
        label = PaperJournalStickerAndExportContract.sanitizeStickerLabel(label),
    )
}

/**
 * 单条非破坏性自由排版手账文字便签图层（归一化中心坐标，支持点击原地编辑与自由拖放缩放旋转）。
 */
@Serializable
data class JournalTextNoteItem(
    val id: String,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val text: String,
    val fontStyle: JournalTextFontStyle = JournalTextFontStyle.HANDWRITING_SERIF,
    val colorArgb: Long = PAPER_INK_PALETTE[1].argb,
    val scale: Float = 1.0f,
    val rotationDeg: Float = 0f,
) {
    /** 返回清洗后的安全文字便签对象，防御 `NaN` / `Infinity`、控制字符与越界数值。 */
    fun sanitized(): JournalTextNoteItem = JournalTextNoteItem(
        id = id.trim().ifEmpty { "note_${System.nanoTime()}" },
        x = PaperJournalContract.sanitizeNormalizedCoord(x),
        y = PaperJournalContract.sanitizeNormalizedCoord(y),
        text = PaperJournalStickerAndExportContract.sanitizeNoteText(text),
        fontStyle = fontStyle,
        colorArgb = colorArgb,
        scale = PaperJournalStickerAndExportContract.sanitizeLayerScale(scale),
        rotationDeg = PaperJournalStickerAndExportContract.sanitizeRotationDeg(rotationDeg),
    )
}

/**
 * 高清离线合成导出规格契约（防 OOM 安全像素预算与压缩参数）。
 */
data class PaperJournalExportSpec(
    val maxLongEdgePx: Int = PaperJournalStickerAndExportContract.DEFAULT_MAX_EXPORT_LONG_EDGE_PX,
    val maxTotalPixels: Long = PaperJournalStickerAndExportContract.DEFAULT_MAX_EXPORT_TOTAL_PIXELS,
    val jpegQuality: Int = PaperJournalStickerAndExportContract.DEFAULT_EXPORT_JPEG_QUALITY,
) {
    fun sanitized(): PaperJournalExportSpec = PaperJournalExportSpec(
        maxLongEdgePx = maxLongEdgePx.coerceIn(
            PaperJournalStickerAndExportContract.MIN_EXPORT_EDGE_PX,
            PaperJournalStickerAndExportContract.HARD_MAX_EXPORT_LONG_EDGE_PX,
        ),
        maxTotalPixels = maxTotalPixels.coerceIn(
            PaperJournalStickerAndExportContract.MIN_EXPORT_TOTAL_PIXELS,
            PaperJournalStickerAndExportContract.HARD_MAX_EXPORT_TOTAL_PIXELS,
        ),
        jpegQuality = jpegQuality.coerceIn(70, 100),
    )
}

/**
 * 经防 OOM 预算计算后的高清导出目标尺寸与降采样参数。
 */
data class PaperJournalExportDimensions(
    val widthPx: Int,
    val heightPx: Int,
    val inSampleSize: Int,
    val scaleFromSource: Float,
) {
    val totalPixels: Long
        get() = widthPx.toLong() * heightPx.toLong()

    val minDimensionPx: Float
        get() = min(widthPx, heightPx).toFloat()
}

/**
 * 贴纸/和纸胶带、自由文字便签与高清离线合成导出纯 Kotlin 契约（支持纯 JVM 单元测试）。
 */
object PaperJournalStickerAndExportContract {

    /** 贴纸与文字便签缩放安全区间（0.5× ~ 2.5×）。 */
    const val MIN_LAYER_SCALE: Float = 0.5f
    const val MAX_LAYER_SCALE: Float = 2.5f

    /** 贴纸与文字便签旋转角安全区间（-180° ~ 180°）。 */
    const val MIN_ROTATION_DEG: Float = -180f
    const val MAX_ROTATION_DEG: Float = 180f

    /** 单张文档最大贴纸与文字便签上限，防止内存膨胀。 */
    const val MAX_STICKERS_PER_DOCUMENT: Int = 48
    const val MAX_TEXT_NOTES_PER_DOCUMENT: Int = 32

    /** 文本与邮戳标签最大字符数限制。 */
    const val MAX_NOTE_TEXT_LENGTH: Int = 140
    const val MAX_STICKER_LABEL_LENGTH: Int = 24

    /** 高清导出防 OOM 预算常量。 */
    const val MIN_EXPORT_EDGE_PX: Int = 256
    const val DEFAULT_MAX_EXPORT_LONG_EDGE_PX: Int = 3840
    const val HARD_MAX_EXPORT_LONG_EDGE_PX: Int = 4096
    const val MIN_EXPORT_TOTAL_PIXELS: Long = 256L * 256L
    const val DEFAULT_MAX_EXPORT_TOTAL_PIXELS: Long = 12_000_000L // ~12MP，单张 ARGB_8888 约 48MB
    const val HARD_MAX_EXPORT_TOTAL_PIXELS: Long = 16_000_000L
    const val DEFAULT_EXPORT_JPEG_QUALITY: Int = 94

    /** 文字便签基准字号占画布短边比例（保证屏幕与高清导出等比一致）。 */
    const val BASE_TEXT_NOTE_SIZE_RATIO: Float = 0.044f

    /** 清洗贴纸或文字便签缩放倍率至 `[0.5f, 2.5f]`，防御 `NaN` / `Infinity`。 */
    fun sanitizeLayerScale(rawScale: Float): Float {
        if (!rawScale.isFinite()) return 1.0f
        return rawScale.coerceIn(MIN_LAYER_SCALE, MAX_LAYER_SCALE)
    }

    /**
     * 将旋转角规范化并钳制在 `[-180f, 180f]`，防御 `NaN` / `Infinity`。
     * 超出半周的角度将按 360° 周期折返至主值区间，保证双指连续旋转顺滑无跳变。
     */
    fun sanitizeRotationDeg(rawDeg: Float): Float {
        if (!rawDeg.isFinite()) return 0f
        var normalized = ((rawDeg + 180f) % 360f + 360f) % 360f - 180f
        if (normalized == -180f && rawDeg > 0f) {
            normalized = 180f
        }
        return normalized.coerceIn(MIN_ROTATION_DEG, MAX_ROTATION_DEG)
    }

    /** 清洗邮戳等贴纸单行短标签。 */
    fun sanitizeStickerLabel(raw: String): String {
        if (raw.isBlank()) return ""
        return buildString(min(raw.length, MAX_STICKER_LABEL_LENGTH)) {
            for (ch in raw.trim()) {
                if (length >= MAX_STICKER_LABEL_LENGTH) break
                if (!ch.isISOControl()) {
                    append(ch)
                }
            }
        }.trim()
    }

    /** 清洗手账文字便签内容：保留换行，过滤非法控制字符并限制最大长度。 */
    fun sanitizeNoteText(raw: String): String {
        val unified = raw.replace("\r\n", "\n").replace('\r', '\n')
        val cleaned = buildString(min(unified.length, MAX_NOTE_TEXT_LENGTH)) {
            for (ch in unified) {
                if (length >= MAX_NOTE_TEXT_LENGTH) break
                if (ch == '\n' || !ch.isISOControl()) {
                    append(ch)
                }
            }
        }
        return cleaned.trim()
    }

    /** 对贴纸应用增量平移（像素）、缩放倍率与旋转角增量，返回归一化清洗后的新贴纸。 */
    fun applyStickerTransform(
        item: JournalStickerItem,
        deltaPxX: Float,
        deltaPxY: Float,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        zoomFactor: Float = 1f,
        rotationDeltaDeg: Float = 0f,
    ): JournalStickerItem {
        val safeW = if (canvasWidthPx.isFinite() && canvasWidthPx > 0f) canvasWidthPx else 1f
        val safeH = if (canvasHeightPx.isFinite() && canvasHeightPx > 0f) canvasHeightPx else 1f
        val dx = if (deltaPxX.isFinite()) deltaPxX / safeW else 0f
        val dy = if (deltaPxY.isFinite()) deltaPxY / safeH else 0f
        val safeZoom = if (zoomFactor.isFinite() && zoomFactor > 0f) zoomFactor else 1f
        val safeRotDelta = if (rotationDeltaDeg.isFinite()) rotationDeltaDeg else 0f
        return item.copy(
            x = PaperJournalContract.sanitizeNormalizedCoord(item.x + dx),
            y = PaperJournalContract.sanitizeNormalizedCoord(item.y + dy),
            scale = sanitizeLayerScale(item.scale * safeZoom),
            rotationDeg = sanitizeRotationDeg(item.rotationDeg + safeRotDelta),
        ).sanitized()
    }

    /** 对文字便签应用增量平移（像素）、缩放倍率与旋转角增量，返回归一化清洗后的新便签。 */
    fun applyTextNoteTransform(
        item: JournalTextNoteItem,
        deltaPxX: Float,
        deltaPxY: Float,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        zoomFactor: Float = 1f,
        rotationDeltaDeg: Float = 0f,
    ): JournalTextNoteItem {
        val safeW = if (canvasWidthPx.isFinite() && canvasWidthPx > 0f) canvasWidthPx else 1f
        val safeH = if (canvasHeightPx.isFinite() && canvasHeightPx > 0f) canvasHeightPx else 1f
        val dx = if (deltaPxX.isFinite()) deltaPxX / safeW else 0f
        val dy = if (deltaPxY.isFinite()) deltaPxY / safeH else 0f
        val safeZoom = if (zoomFactor.isFinite() && zoomFactor > 0f) zoomFactor else 1f
        val safeRotDelta = if (rotationDeltaDeg.isFinite()) rotationDeltaDeg else 0f
        return item.copy(
            x = PaperJournalContract.sanitizeNormalizedCoord(item.x + dx),
            y = PaperJournalContract.sanitizeNormalizedCoord(item.y + dy),
            scale = sanitizeLayerScale(item.scale * safeZoom),
            rotationDeg = sanitizeRotationDeg(item.rotationDeg + safeRotDelta),
        ).sanitized()
    }

    /**
     * 判断该手账文档是否可以跳过离线重编码合成，直接快速走原图无损导出。
     * 仅当笔迹、贴纸、有效文字便签全部为空时返回 `true`。
     */
    fun shouldBypassComposition(document: PaperJournalDocument): Boolean {
        val clean = document.sanitized()
        return !clean.hasJournalContent
    }

    /**
     * 计算高清离线合成导出的安全像素尺寸与降采样倍率（保持底图严格等比、严防 OOM）。
     */
    fun computeExportDimensions(
        sourceWidthPx: Int,
        sourceHeightPx: Int,
        spec: PaperJournalExportSpec = PaperJournalExportSpec(),
    ): PaperJournalExportDimensions {
        val safeSpec = spec.sanitized()
        val srcW = sourceWidthPx.coerceAtLeast(1)
        val srcH = sourceHeightPx.coerceAtLeast(1)

        val longEdge = max(srcW, srcH).toDouble()
        val edgeScale = if (longEdge > safeSpec.maxLongEdgePx) {
            safeSpec.maxLongEdgePx.toDouble() / longEdge
        } else {
            1.0
        }

        val srcPixels = srcW.toDouble() * srcH.toDouble()
        val areaScale = if (srcPixels > safeSpec.maxTotalPixels.toDouble()) {
            sqrt(safeSpec.maxTotalPixels.toDouble() / srcPixels)
        } else {
            1.0
        }

        val finalScale = min(1.0, min(edgeScale, areaScale))
        var outW = max(1, floor(srcW * finalScale).toInt())
        var outH = max(1, floor(srcH * finalScale).toInt())

        // 再次校验总像素不超过预算（防舍入边界）
        while (outW.toLong() * outH.toLong() > safeSpec.maxTotalPixels && (outW > 1 || outH > 1)) {
            outW = max(1, outW - 1)
            outH = max(1, outH - 1)
        }

        val inSampleSize = computePowerOfTwoInSampleSize(
            srcWidthPx = srcW,
            srcHeightPx = srcH,
            targetWidthPx = outW,
            targetHeightPx = outH,
        )

        return PaperJournalExportDimensions(
            widthPx = outW,
            heightPx = outH,
            inSampleSize = inSampleSize,
            scaleFromSource = (outW.toFloat() / srcW.toFloat()).coerceIn(0.01f, 1f),
        )
    }

    /** 计算 2 的幂次降采样率，确保解码后仍高于或等于目标导出尺寸，避免过度模糊。 */
    fun computePowerOfTwoInSampleSize(
        srcWidthPx: Int,
        srcHeightPx: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Int {
        val safeTargetW = targetWidthPx.coerceAtLeast(1)
        val safeTargetH = targetHeightPx.coerceAtLeast(1)
        var sample = 1
        while ((srcWidthPx / (sample * 2)) >= safeTargetW &&
            (srcHeightPx / (sample * 2)) >= safeTargetH
        ) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    /** 将归一化坐标 `(0f..1f)` 精准映射到导出画布像素坐标。 */
    fun mapNormalizedToExportPx(
        normX: Float,
        normY: Float,
        exportWidthPx: Int,
        exportHeightPx: Int,
    ): Pair<Float, Float> {
        val safeX = PaperJournalContract.sanitizeNormalizedCoord(normX)
        val safeY = PaperJournalContract.sanitizeNormalizedCoord(normY)
        val w = exportWidthPx.coerceAtLeast(1).toFloat()
        val h = exportHeightPx.coerceAtLeast(1).toFloat()
        return (safeX * w) to (safeY * h)
    }

    /** 按画布短边计算贴纸在屏幕或高清导出画布上的等比像素宽高 `(widthPx, heightPx)`。 */
    fun computeStickerSizePx(
        kind: JournalStickerKind,
        canvasMinDimensionPx: Float,
        scale: Float,
    ): Pair<Float, Float> {
        val safeMinDim = if (canvasMinDimensionPx.isFinite() && canvasMinDimensionPx > 0f) {
            canvasMinDimensionPx
        } else {
            360f
        }
        val safeScale = sanitizeLayerScale(scale)
        val widthPx = (safeMinDim * kind.widthRatioToMinDim * safeScale).coerceAtLeast(12f)
        val heightPx = (widthPx / kind.aspectRatio.coerceAtLeast(0.2f)).coerceAtLeast(12f)
        return widthPx to heightPx
    }

    /** 按画布短边计算自由文字便签在屏幕或高清导出画布上的等比字号（px）。 */
    fun computeTextNoteFontSizePx(
        canvasMinDimensionPx: Float,
        scale: Float,
    ): Float {
        val safeMinDim = if (canvasMinDimensionPx.isFinite() && canvasMinDimensionPx > 0f) {
            canvasMinDimensionPx
        } else {
            360f
        }
        val safeScale = sanitizeLayerScale(scale)
        return (safeMinDim * BASE_TEXT_NOTE_SIZE_RATIO * safeScale).coerceIn(14f, 360f)
    }

    /** 为贴纸/便签估算最大导出像素内存占用（字节），便于单测校验防 OOM 安全线。 */
    fun estimateExportBitmapBytes(dimensions: PaperJournalExportDimensions): Long =
        dimensions.totalPixels * 4L

    /** 将导出尺寸四舍五入为偶数像素（可选辅助工具）。 */
    fun roundToPositiveInt(value: Float): Int =
        if (value.isFinite()) ceil(value.coerceAtLeast(1f)).roundToInt().coerceAtLeast(1) else 1
}

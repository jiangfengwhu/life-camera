package com.lifecamera.app.data

import java.util.Locale
import kotlin.math.roundToInt

/**
 * 展品详情页光学 EXIF 参数不可变快照：
 * - 全部字段仅收录经 [PhotoExifContract] 清洗校验后的真实参数；
 * - 缺失或非法的字段严格为 `null`，绝不生成 `0mm`、`f/0.0`、`null` 等占位垃圾。
 */
data class PhotoExifSnapshot(
    val focalLengthMm: String? = null,
    val aperture: String? = null,
    val shutterSpeed: String? = null,
    val iso: String? = null,
    val cameraModel: String? = null,
    val resolution: String? = null,
    val captureDateTime: String? = null,
) {
    /** 是否至少含有一项可展示的光学参数或画幅/机型信息 */
    val hasDisplayableData: Boolean
        get() = PhotoExifContract.hasDisplayableContent(this)
}

/**
 * 第 31 轮展品详情页光学 EXIF 参数格式化与清洗契约（纯 Kotlin，支持 JVM 单元测试）：
 * - 对标 Glass / Leica Fotos / Halide Mark II / Darkroom 策展级光学铭牌排印规范；
 * - 严格过滤 `<= 0`、`NaN`、无穷大及越界异常值，缺失字段优雅省略，零假造参数；
 * - 提供标准等宽微排印拼接行与自然中文 TalkBack 无障碍合并朗读文案。
 */
object PhotoExifContract {

    /** 有效焦段上限（毫米） */
    const val MAX_FOCAL_LENGTH_MM: Int = 2000

    /** Colophon 版权页认可的最小合理等效焦段（毫米，过滤 `< 8mm` 的未校准原生传感器物理焦段如模拟器 `1mm`）。 */
    const val MIN_REALISTIC_EQUIVALENT_FOCAL_MM: Double = 8.0

    /** 原始物理焦段最小有效下限（毫米，过滤模拟器等异常 `1mm` 占位值，保留真实手机镜头如 `4.2mm`）。 */
    const val MIN_REALISTIC_PHYSICAL_FOCAL_MM: Double = 2.0

    /** 有效光圈上限（f 值） */
    const val MAX_APERTURE_F_NUMBER: Double = 128.0

    /** 有效曝光时长上限（秒） */
    const val MAX_EXPOSURE_SECONDS: Double = 3600.0

    /** 有效 ISO 感光度上限 */
    const val MAX_ISO_VALUE: Int = 1_024_000

    /** 有效分辨率单边上限（像素） */
    const val MAX_RESOLUTION_DIMENSION_PX: Int = 100_000

    /** 光学参数主行分隔符 */
    const val SUMMARY_SEPARATOR: String = " · "

    private val PLACEHOLDER_MODEL_TOKENS: Set<String> = setOf(
        "null",
        "none",
        "unknown",
        "n/a",
        "na",
        "undefined",
    )

    private val FOCAL_MM_VALUE_REGEX = Regex("""^(\d+(?:\.\d+)?)\s*mm$""", RegexOption.IGNORE_CASE)

    /**
     * 格式化焦段标签（如 `"28mm"`、`"4.2mm"`）：
     * - 优先使用 35mm 等效焦段 [rawFocalLength35mm]（合法合理范围 `8..2000`）；
     * - 若 35mm 等效焦段缺失或非法，则回退物理焦段 [rawFocalLengthMm]（过滤 `< 2.0mm` 的模拟器异常值，保留真实物理焦段如 `4.2mm`）；
     * - 对 `<= 0`、`NaN`、无穷大或 `> 2000` 严格返回 `null`。
     */
    fun formatFocalLength(
        rawFocalLength35mm: Int?,
        rawFocalLengthMm: Double?,
    ): String? {
        if (rawFocalLength35mm != null && rawFocalLength35mm in MIN_REALISTIC_EQUIVALENT_FOCAL_MM.toInt()..MAX_FOCAL_LENGTH_MM) {
            return "${rawFocalLength35mm}mm"
        }
        if (rawFocalLengthMm == null ||
            !rawFocalLengthMm.isFinite() ||
            rawFocalLengthMm < MIN_REALISTIC_PHYSICAL_FOCAL_MM ||
            rawFocalLengthMm > MAX_FOCAL_LENGTH_MM.toDouble()
        ) {
            return null
        }
        val tenths = (rawFocalLengthMm * 10.0).roundToInt()
        if (tenths <= 0 || tenths > MAX_FOCAL_LENGTH_MM * 10) return null
        return if (tenths % 10 == 0 || tenths >= 1000) {
            "${(tenths / 10.0).roundToInt()}mm"
        } else {
            String.format(Locale.US, "%.1fmm", tenths / 10.0)
        }
    }

    /**
     * 面向高级杂志版权页（Colophon）的光学焦段净化：
     * - 过滤明显未校准的微小物理焦段（如 `< 8mm` 的 `"1mm"`、`"1.2mm"`、`"4.2mm"` 等缺失 35mm 等效换算的传感器原生焦段），
     *   优雅降级返回 `null` 不展示荒谬焦段；
     * - 合法等效焦段（`8mm..2000mm`）返回清洗后的规范文本。
     */
    fun sanitizeColophonFocalLength(rawFocalLabel: String?): String? {
        val trimmed = rawFocalLabel?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = FOCAL_MM_VALUE_REGEX.matchEntire(trimmed) ?: return null
        val mm = match.groupValues[1].toDoubleOrNull() ?: return null
        if (!mm.isFinite() || mm < MIN_REALISTIC_EQUIVALENT_FOCAL_MM || mm > MAX_FOCAL_LENGTH_MM.toDouble()) {
            return null
        }
        return trimmed
    }

    /**
     * 格式化光圈 f 值（如 `"f/1.8"`、`"f/2.0"`、`"f/11"`）：
     * - `< 10` 保留 1 位小数（如 `"f/1.8"`、`"f/2.0"`）；
     * - `>= 10` 若为整数则去除多余 `.0`（如 `"f/11"`、`"f/16"`）；
     * - 对 `<= 0`、`NaN`、无穷大或越界值严格返回 `null`。
     */
    fun formatAperture(rawFNumber: Double?): String? {
        if (rawFNumber == null ||
            !rawFNumber.isFinite() ||
            rawFNumber <= 0.0 ||
            rawFNumber > MAX_APERTURE_F_NUMBER
        ) {
            return null
        }
        val tenths = (rawFNumber * 10.0).roundToInt()
        if (tenths <= 0) return null
        return if (tenths >= 100 && tenths % 10 == 0) {
            "f/${tenths / 10}"
        } else {
            String.format(Locale.US, "f/%.1f", tenths / 10.0)
        }
    }

    /**
     * 格式化摄影快门速度（如 `"1/500s"`、`"1/250s"`、`"1/60s"`、`"1/2s"`、`"1.5s"`、`"2s"`）：
     * - `< 1s` 且 `<= 0.75s` 精确换算为标准分数快门 `"1/${denom}s"`；
     * - `(0.75s, 1s)` 保留 1 位小数避免出现 `"1/1s"`；
     * - `>= 1s` 按整数秒或 1 位小数秒输出（去除多余 `.0`）；
     * - 对 `<= 0`、`NaN`、无穷大或越界值严格返回 `null`。
     */
    fun formatShutterSpeed(exposureTimeSeconds: Double?): String? {
        if (exposureTimeSeconds == null ||
            !exposureTimeSeconds.isFinite() ||
            exposureTimeSeconds <= 0.0 ||
            exposureTimeSeconds > MAX_EXPOSURE_SECONDS
        ) {
            return null
        }
        if (exposureTimeSeconds <= 0.75) {
            val denominator = (1.0 / exposureTimeSeconds).roundToInt().coerceAtLeast(1)
            return "1/${denominator}s"
        }
        val tenths = (exposureTimeSeconds * 10.0).roundToInt()
        if (tenths <= 0) return null
        return if (tenths % 10 == 0) {
            "${tenths / 10}s"
        } else {
            String.format(Locale.US, "%.1fs", tenths / 10.0)
        }
    }

    /**
     * 格式化感光度（如 `"ISO 100"`），对 `<= 0` 或 `> 1024000` 严格返回 `null`。
     */
    fun formatIso(rawIso: Int?): String? {
        if (rawIso == null || rawIso <= 0 || rawIso > MAX_ISO_VALUE) return null
        return "ISO $rawIso"
    }

    /**
     * 格式化真实像素分辨率（如 `"3024 × 4032"`），非法尺寸返回 `null`。
     */
    fun formatResolution(width: Int, height: Int): String? {
        if (width <= 0 || height <= 0) return null
        if (width > MAX_RESOLUTION_DIMENSION_PX || height > MAX_RESOLUTION_DIMENSION_PX) return null
        return "$width × $height"
    }

    /**
     * 清洗相机机身/型号文本，过滤空白与 `null`/`unknown` 等无意义占位串。
     */
    fun sanitizeCameraModel(rawModel: String?): String? {
        val cleaned = rawModel
            ?.trim()
            ?.replace(Regex("\\s+"), " ")
            ?: return null
        if (cleaned.isEmpty()) return null
        if (cleaned.lowercase(Locale.US) in PLACEHOLDER_MODEL_TOKENS) return null
        return cleaned.take(48)
    }

    /**
     * 清洗 EXIF 拍摄时间（如 `"2026:12:29 18:30:00"` -> `"2026.12.29 18:30"`），过滤无效零日期。
     */
    fun sanitizeCaptureDateTime(rawDateTime: String?): String? {
        val trimmed = rawDateTime?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed.startsWith("0000")) return null
        val match = Regex("^(\\d{4})[:\\-.](\\d{2})[:\\-.](\\d{2})(?:\\s+(\\d{2}):(\\d{2})(?::\\d{2})?)?$")
            .find(trimmed)
            ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (year !in 1970..2100 || month !in 1..12 || day !in 1..31) return null
        val hour = match.groupValues[4]
        val minute = match.groupValues[5]
        return if (hour.isNotEmpty() && minute.isNotEmpty()) {
            "${match.groupValues[1]}.${match.groupValues[2]}.${match.groupValues[3]} $hour:$minute"
        } else {
            "${match.groupValues[1]}.${match.groupValues[2]}.${match.groupValues[3]}"
        }
    }

    /**
     * 按 `[焦段, 光圈, 快门, ISO]` 顺序以 `" · "` 拼接光学参数主行；
     * 若四项光学参数全空，则优雅回退至真实分辨率；仍为空则返回 `null`。
     */
    fun buildSummaryLine(snapshot: PhotoExifSnapshot): String? {
        val opticalParts = listOfNotNull(
            snapshot.focalLengthMm?.trim()?.takeIf { it.isNotEmpty() },
            snapshot.aperture?.trim()?.takeIf { it.isNotEmpty() },
            snapshot.shutterSpeed?.trim()?.takeIf { it.isNotEmpty() },
            snapshot.iso?.trim()?.takeIf { it.isNotEmpty() },
        )
        if (opticalParts.isNotEmpty()) {
            return opticalParts.joinToString(SUMMARY_SEPARATOR)
        }
        return snapshot.resolution?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * 构建可选次行元信息（机身型号与分辨率），自动避免在主行已回退分辨率时重复显示。
     */
    fun buildSecondaryMetaLine(snapshot: PhotoExifSnapshot): String? {
        val hasPrimaryOptical = listOf(
            snapshot.focalLengthMm,
            snapshot.aperture,
            snapshot.shutterSpeed,
            snapshot.iso,
        ).any { !it.isNullOrBlank() }

        val model = snapshot.cameraModel?.trim()?.takeIf { it.isNotEmpty() }
        val resolution = if (hasPrimaryOptical) {
            snapshot.resolution?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val secondaryParts = listOfNotNull(model, resolution)
        return secondaryParts.takeIf { it.isNotEmpty() }?.joinToString(SUMMARY_SEPARATOR)
    }

    /**
     * 判断快照是否包含至少一项值得呈现的真实 EXIF 信息。
     */
    fun hasDisplayableContent(snapshot: PhotoExifSnapshot): Boolean {
        return buildSummaryLine(snapshot) != null || !snapshot.cameraModel.isNullOrBlank()
    }

    /**
     * 生成自然中文 TalkBack 无障碍合并朗读描述：
     * 例如 `"拍摄参数：28毫米，光圈 f 1.8，快门 1/250 秒，感光度 100"`。
     */
    fun buildAccessibilityDescription(snapshot: PhotoExifSnapshot): String {
        val spokenParts = mutableListOf<String>()

        snapshot.focalLengthMm?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val numeric = raw.removeSuffix("mm").removeSuffix("MM").trim()
            if (numeric.isNotEmpty()) {
                spokenParts += "${numeric}毫米"
            }
        }
        snapshot.aperture?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val numeric = raw.removePrefix("f/").removePrefix("F/").trim()
            if (numeric.isNotEmpty()) {
                spokenParts += "光圈 f $numeric"
            }
        }
        snapshot.shutterSpeed?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val numeric = raw.removeSuffix("s").removeSuffix("S").trim()
            if (numeric.isNotEmpty()) {
                spokenParts += "快门 $numeric 秒"
            }
        }
        snapshot.iso?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val numeric = raw.removePrefix("ISO").removePrefix("iso").trim()
            if (numeric.isNotEmpty()) {
                spokenParts += "感光度 $numeric"
            }
        }
        snapshot.cameraModel?.trim()?.takeIf { it.isNotEmpty() }?.let { model ->
            spokenParts += "机型 $model"
        }
        snapshot.resolution?.trim()?.takeIf { it.isNotEmpty() }?.let { res ->
            val spokenRes = res.replace("×", "乘").replace("x", "乘").replace("X", "乘")
            spokenParts += "分辨率 $spokenRes"
        }

        if (spokenParts.isEmpty()) return ""
        return "拍摄参数：${spokenParts.joinToString("，")}"
    }
}

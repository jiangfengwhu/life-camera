package com.lifecamera.app.data

import com.lifecamera.app.ui.journal.JournalStickerItem
import com.lifecamera.app.ui.journal.JournalStroke
import com.lifecamera.app.ui.journal.JournalTextNoteItem
import com.lifecamera.app.ui.journal.PaperJournalContract
import com.lifecamera.app.ui.journal.PaperJournalDocument
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * EXIF 方向归一化后的像素变换指令（纯 Kotlin，零 Android 依赖）。
 *
 * 旋转与水平镜像组合完整覆盖全部 8 种标准 EXIF 方向：
 * - `1 (NORMAL)` -> `0°`
 * - `2 (FLIP_HORIZONTAL)` -> `0° + 水平镜像`
 * - `3 (ROTATE_180)` -> `180°`
 * - `4 (FLIP_VERTICAL)` -> `180° + 水平镜像`
 * - `5 (TRANSPOSE)` -> `90° + 水平镜像`
 * - `6 (ROTATE_90)` -> `90°`
 * - `7 (TRANSVERSE)` -> `270° + 水平镜像`
 * - `8 (ROTATE_270)` -> `270°`
 * 其余非法或未定义值均安全归一化为 `0° + 无镜像`。
 */
data class ExifOrientationTransform(
    val rawOrientation: Int,
    val normalizedOrientation: Int,
    val rotationDegrees: Int,
    val flipHorizontal: Boolean,
    val swapsDimensions: Boolean,
    val needsTransform: Boolean,
    val wasIllegalValue: Boolean = false,
)

/**
 * EXIF 光学元数据净护阈值规范。
 */
data class ExifMetadataGuardSpec(
    val minEquivalentFocalMm: Int = PhotoExifContract.MIN_REALISTIC_EQUIVALENT_FOCAL_MM.toInt(),
    val minPhysicalFocalMm: Double = PhotoExifContract.MIN_REALISTIC_PHYSICAL_FOCAL_MM,
    val maxFocalMm: Int = PhotoExifContract.MAX_FOCAL_LENGTH_MM,
    val minApertureFNumber: Double = 0.5,
    val maxApertureFNumber: Double = PhotoExifContract.MAX_APERTURE_F_NUMBER,
    val maxExposureSeconds: Double = PhotoExifContract.MAX_EXPOSURE_SECONDS,
    val minIso: Int = 1,
    val maxIso: Int = PhotoExifContract.MAX_ISO_VALUE,
    val defaultImportedFocalMm: Int = 35,
    val maxImportedFocalMm: Int = 600,
) {
    fun sanitized(): ExifMetadataGuardSpec = copy(
        minEquivalentFocalMm = minEquivalentFocalMm.coerceIn(4, 50),
        minPhysicalFocalMm = if (minPhysicalFocalMm.isFinite()) minPhysicalFocalMm.coerceIn(1.5, 50.0) else 2.0,
        maxFocalMm = maxFocalMm.coerceIn(100, 4000),
        minApertureFNumber = if (minApertureFNumber.isFinite()) minApertureFNumber.coerceIn(0.3, 4.0) else 0.5,
        maxApertureFNumber = if (maxApertureFNumber.isFinite()) maxApertureFNumber.coerceIn(8.0, 256.0) else 128.0,
        maxExposureSeconds = if (maxExposureSeconds.isFinite()) maxExposureSeconds.coerceIn(1.0, 7200.0) else 3600.0,
        minIso = minIso.coerceIn(1, 50),
        maxIso = maxIso.coerceIn(1000, 2_048_000),
        defaultImportedFocalMm = defaultImportedFocalMm.coerceIn(12, 200),
        maxImportedFocalMm = maxImportedFocalMm.coerceIn(200, 2000),
    )
}

/**
 * 经 [MediaStoreExifAndMigrationIntegrityContract.sanitizeOpticalExif] 净护后的光学元数据结果。
 */
data class SanitizedOpticalExif(
    val snapshot: PhotoExifSnapshot,
    val summaryLine: String?,
    val secondaryMetaLine: String?,
    val rejectedFieldCount: Int,
    val hasDisplayableData: Boolean,
)

/**
 * MediaStore 导出图片格式与标准 MIME / 扩展名映射。
 */
enum class MediaStoreExportFormat(
    val mimeType: String,
    val fileExtension: String,
) {
    JPEG(mimeType = "image/jpeg", fileExtension = ".jpg"),
    PNG(mimeType = "image/png", fileExtension = ".png"),
}

/**
 * `Pictures/像诉` MediaStore 原子导出规范。
 */
data class MediaStoreExportSpec(
    val relativePath: String = MediaStoreExifAndMigrationIntegrityContract.CANONICAL_RELATIVE_PATH,
    val filePrefix: String = MediaStoreExifAndMigrationIntegrityContract.DEFAULT_FILE_PREFIX,
    val format: MediaStoreExportFormat = MediaStoreExportFormat.JPEG,
    val requirePositiveByteCount: Boolean = true,
) {
    fun sanitized(): MediaStoreExportSpec {
        val safeRelativePath = if (MediaStoreExifAndMigrationIntegrityContract.isCanonicalRelativePath(relativePath)) {
            MediaStoreExifAndMigrationIntegrityContract.CANONICAL_RELATIVE_PATH
        } else {
            MediaStoreExifAndMigrationIntegrityContract.CANONICAL_RELATIVE_PATH
        }
        val safePrefix = MediaStoreExifAndMigrationIntegrityContract.sanitizeTokenSegment(
            raw = filePrefix,
            maxLength = 24,
            fallback = MediaStoreExifAndMigrationIntegrityContract.DEFAULT_FILE_PREFIX,
        )
        return copy(
            relativePath = safeRelativePath,
            filePrefix = safePrefix,
        )
    }
}

/**
 * 不可变 MediaStore 导出描述符：固定目录 `Pictures/像诉`、防碰撞安全文件名、MIME 与 `IS_PENDING` 标志。
 */
data class MediaStoreExportDescriptor(
    val relativePath: String,
    val displayName: String,
    val mimeType: String,
    val fileExtension: String,
    val dateTakenMillis: Long?,
    val initialPendingFlag: Int = MediaStoreExifAndMigrationIntegrityContract.MEDIASTORE_IS_PENDING_ACTIVE,
    val committedPendingFlag: Int = MediaStoreExifAndMigrationIntegrityContract.MEDIASTORE_IS_PENDING_COMMITTED,
)

/**
 * MediaStore `IS_PENDING` 原子发布状态机阶段。
 */
enum class MediaStorePublishPhase {
    INSERT_PENDING,
    WRITING_STREAM,
    VERIFY_NON_EMPTY,
    COMMIT_PUBLISHED,
    ROLLED_BACK_DELETED,
}

/**
 * MediaStore 原子提交或回滚清理决策。
 */
data class MediaStorePublishDecision(
    val shouldCommitClearPending: Boolean,
    val shouldDeletePartialUri: Boolean,
    val nextPendingFlag: Int,
    val finalPhase: MediaStorePublishPhase,
    val failureReason: String? = null,
)

/**
 * MediaStore 原子发布执行结果（泛型承载已提交的 URI 标识）。
 */
sealed interface MediaStoreAtomicPublishResult<out U> {
    data class Committed<U>(
        val uri: U,
        val writtenBytes: Long,
        val descriptor: MediaStoreExportDescriptor,
    ) : MediaStoreAtomicPublishResult<U>

    data class RolledBack(
        val reason: String,
        val deletedPartialUri: Boolean,
        val phase: MediaStorePublishPhase,
    ) : MediaStoreAtomicPublishResult<Nothing>
}

/**
 * 跨版本持久化 JSON Schema 迁移与坏账隔离规范。
 */
data class RecordMigrationSpec(
    val targetPhotoSchemaVersion: Int = MediaStoreExifAndMigrationIntegrityContract.CURRENT_PHOTO_SCHEMA_VERSION,
    val targetJournalSchemaVersion: Int = PaperJournalContract.CURRENT_SCHEMA_VERSION,
    val defaultEditorialLayout: String = MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL,
    val defaultMatTheme: String = "",
    val defaultFrameStyle: String = "",
    val defaultRarityKey: String = PhotoRarity.COMMON.englishCode,
    val maxQuarantinedSummaries: Int = 32,
) {
    fun sanitized(): RecordMigrationSpec = copy(
        targetPhotoSchemaVersion = targetPhotoSchemaVersion.coerceAtLeast(1),
        targetJournalSchemaVersion = targetJournalSchemaVersion.coerceAtLeast(1),
        defaultEditorialLayout = if (defaultEditorialLayout in MediaStoreExifAndMigrationIntegrityContract.VALID_EDITORIAL_LAYOUTS) {
            defaultEditorialLayout
        } else {
            MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL
        },
        maxQuarantinedSummaries = maxQuarantinedSummaries.coerceIn(1, 256),
    )
}

/**
 * 单条照片记录 JSON 迁移结果。
 */
data class RecordMigrationResult(
    val record: MemoryRecord?,
    val migrated: Boolean,
    val quarantined: Boolean,
    val sourceSchemaVersion: Int,
    val hadForwardVersion: Boolean = false,
    val diagnostic: String? = null,
)

/**
 * 跨版本迁移与坏账隔离可观测报告。
 */
data class MigrationReport(
    val totalInputCount: Int,
    val succeededCount: Int,
    val migratedCount: Int,
    val quarantinedCount: Int,
    val sourceSchemaVersion: Int,
    val targetSchemaVersion: Int,
    val hadForwardVersion: Boolean = false,
    val isWholePayloadCorrupt: Boolean = false,
    val quarantinedSummaries: List<String> = emptyList(),
) {
    val hasIssues: Boolean
        get() = quarantinedCount > 0 || isWholePayloadCorrupt
}

/**
 * 整库持久化 JSON 迁移与坏账隔离结果。
 */
data class StoreMigrationOutcome(
    val store: PersistedStore,
    val report: MigrationReport,
)

/**
 * 单份手账文档 JSON 迁移与局部坏账隔离结果。
 */
data class PaperJournalMigrationResult(
    val document: PaperJournalDocument,
    val report: MigrationReport,
)

/**
 * 第 99 轮：全链路照片 EXIF 光学元数据保真、`Pictures/像诉` MediaStore 原子导出与跨版本数据迁移自愈契约。
 *
 * 架构职责：
 * 1. **EXIF 方向与光学元数据净护**：将 `1..8` 及非法 EXIF 方向值安全映射为旋转角与水平镜像标志，
 *    并拦截模拟器 `1mm` 假焦段、`<= 0`、`NaN`/`Infinity` 及超大异常值，杜绝悬孤中点 `·` 污染；
 * 2. **MediaStore 原子发布状态机**：锁定 `Pictures/像诉` 导出目录、防穿越/防碰撞文件名、JPEG/PNG MIME
 *    以及 `IS_PENDING = 1 -> 写入校验字节 > 0 -> IS_PENDING = 0`（失败自动 `delete` 清理半成品）的原子闭环；
 * 3. **跨版本 Schema 迁移与坏账隔离**：无损向上兼容旧版与前向容错未知未来版本的照片记录/手账 JSON，
 *    单条损坏或截断记录仅被隔离并记录可观测 [MigrationReport]，绝不抛出未捕获异常拖垮整个相册库。
 */
object MediaStoreExifAndMigrationIntegrityContract {

    // 标准 EXIF Orientation 常量（纯 Kotlin 声明，避免在 JVM 单元测试中依赖 Android ExifInterface）
    const val EXIF_ORIENTATION_UNDEFINED: Int = 0
    const val EXIF_ORIENTATION_NORMAL: Int = 1
    const val EXIF_ORIENTATION_FLIP_HORIZONTAL: Int = 2
    const val EXIF_ORIENTATION_ROTATE_180: Int = 3
    const val EXIF_ORIENTATION_FLIP_VERTICAL: Int = 4
    const val EXIF_ORIENTATION_TRANSPOSE: Int = 5
    const val EXIF_ORIENTATION_ROTATE_90: Int = 6
    const val EXIF_ORIENTATION_TRANSVERSE: Int = 7
    const val EXIF_ORIENTATION_ROTATE_270: Int = 8

    /** 系统相册固定相对路径：`Pictures/像诉`。 */
    const val CANONICAL_RELATIVE_PATH: String = PhotoExportContract.ExportRelativePath

    /** 默认导出文件名前缀。 */
    const val DEFAULT_FILE_PREFIX: String = "LifeCamera"

    /** MediaStore 挂起写入态（对外不可见）。 */
    const val MEDIASTORE_IS_PENDING_ACTIVE: Int = 1

    /** MediaStore 提交发布态（对系统相册可见）。 */
    const val MEDIASTORE_IS_PENDING_COMMITTED: Int = 0

    /** 当前照片索引持久化 Schema 版本号。 */
    const val CURRENT_PHOTO_SCHEMA_VERSION: Int = 2

    val VALID_EDITORIAL_LAYOUTS: Set<String> = setOf(
        MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL,
        MemoryRecord.EDITORIAL_LAYOUT_VERTICAL,
    )

    val VALID_MAT_THEMES: Set<String> = setOf(
        "",
        MemoryRecord.MAT_THEME_CREAM_OAK,
        MemoryRecord.MAT_THEME_PURE_MINIMAL,
        MemoryRecord.MAT_THEME_MINT_SALT,
    )

    val VALID_FRAME_STYLES: Set<String> = setOf(
        "",
        MemoryRecord.FRAME_STYLE_WALNUT,
        MemoryRecord.FRAME_STYLE_MATTE_EBONY,
        MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE,
    )

    val VALID_RARITY_KEYS: Set<String> = PhotoRarity.entries.map { it.englishCode }.toSet()

    private val migrationJson: Json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        encodeDefaults = true
    }

    private val FORBIDDEN_FILENAME_CHARS: Set<Char> = setOf(
        '/', '\\', ':', '*', '?', '\u0022', '<', '>', '|', '\u0000',
    )

    // =========================================================================
    // 1. EXIF 方向归一化与光学元数据净护
    // =========================================================================

    /**
     * 将原始 EXIF 方向值（`1..8` 及任意非法值）安全映射至旋转角度（`0/90/180/270`）与水平镜像标志。
     * 所有未定义（`0`）或越界非法值（如 `-1`、`9`、`999`）均安全归一化为 `ORIENTATION_NORMAL (1)` 且 `needsTransform = false`。
     */
    fun resolveExifOrientationTransform(rawOrientation: Int): ExifOrientationTransform {
        return when (rawOrientation) {
            EXIF_ORIENTATION_NORMAL -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_NORMAL,
                rotationDegrees = 0,
                flipHorizontal = false,
                swapsDimensions = false,
                needsTransform = false,
                wasIllegalValue = false,
            )
            EXIF_ORIENTATION_FLIP_HORIZONTAL -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_FLIP_HORIZONTAL,
                rotationDegrees = 0,
                flipHorizontal = true,
                swapsDimensions = false,
                needsTransform = true,
                wasIllegalValue = false,
            )
            EXIF_ORIENTATION_ROTATE_180 -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_ROTATE_180,
                rotationDegrees = 180,
                flipHorizontal = false,
                swapsDimensions = false,
                needsTransform = true,
                wasIllegalValue = false,
            )
            EXIF_ORIENTATION_FLIP_VERTICAL -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_FLIP_VERTICAL,
                rotationDegrees = 180,
                flipHorizontal = true,
                swapsDimensions = false,
                needsTransform = true,
                wasIllegalValue = false,
            )
            EXIF_ORIENTATION_TRANSPOSE -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_TRANSPOSE,
                rotationDegrees = 90,
                flipHorizontal = true,
                swapsDimensions = true,
                needsTransform = true,
                wasIllegalValue = false,
            )
            EXIF_ORIENTATION_ROTATE_90 -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_ROTATE_90,
                rotationDegrees = 90,
                flipHorizontal = false,
                swapsDimensions = true,
                needsTransform = true,
                wasIllegalValue = false,
            )
            EXIF_ORIENTATION_TRANSVERSE -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_TRANSVERSE,
                rotationDegrees = 270,
                flipHorizontal = true,
                swapsDimensions = true,
                needsTransform = true,
                wasIllegalValue = false,
            )
            EXIF_ORIENTATION_ROTATE_270 -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_ROTATE_270,
                rotationDegrees = 270,
                flipHorizontal = false,
                swapsDimensions = true,
                needsTransform = true,
                wasIllegalValue = false,
            )
            EXIF_ORIENTATION_UNDEFINED -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_NORMAL,
                rotationDegrees = 0,
                flipHorizontal = false,
                swapsDimensions = false,
                needsTransform = false,
                wasIllegalValue = false,
            )
            else -> ExifOrientationTransform(
                rawOrientation = rawOrientation,
                normalizedOrientation = EXIF_ORIENTATION_NORMAL,
                rotationDegrees = 0,
                flipHorizontal = false,
                swapsDimensions = false,
                needsTransform = false,
                wasIllegalValue = true,
            )
        }
    }

    /**
     * 净化全部原始光学 EXIF 参数：
     * - 严格拦截模拟器异常 `1mm` 假焦段、`<= 0`、`NaN`/`Infinity`、超大越界值及占位机身型号；
     * - 输出真实克制的 [PhotoExifSnapshot] 与无悬孤中点 `·` 的主/次排印摘要行，并统计被拦截字段数。
     */
    fun sanitizeOpticalExif(
        rawFocalLength35mm: Int? = null,
        rawFocalLengthMm: Double? = null,
        rawApertureFNumber: Double? = null,
        rawExposureTimeSeconds: Double? = null,
        rawIso: Int? = null,
        rawCameraModel: String? = null,
        rawWidthPx: Int = 0,
        rawHeightPx: Int = 0,
        rawCaptureDateTime: String? = null,
        spec: ExifMetadataGuardSpec = ExifMetadataGuardSpec(),
    ): SanitizedOpticalExif {
        val safeSpec = spec.sanitized()
        var rejectedCount = 0

        // 1. 焦段净护：拦截 <= 0、1mm 假焦段、< minPhysicalFocalMm、NaN/Infinity、> maxFocalMm
        val sanitizedFocal35 = rawFocalLength35mm?.takeIf {
            it in safeSpec.minEquivalentFocalMm..safeSpec.maxFocalMm
        }
        val sanitizedFocalPhysical = rawFocalLengthMm?.takeIf {
            it.isFinite() && it >= safeSpec.minPhysicalFocalMm && it <= safeSpec.maxFocalMm.toDouble()
        }
        val hadRawFocalInput = rawFocalLength35mm != null || rawFocalLengthMm != null
        val formattedFocal = PhotoExifContract.formatFocalLength(
            rawFocalLength35mm = sanitizedFocal35,
            rawFocalLengthMm = sanitizedFocalPhysical,
        )
        if (hadRawFocalInput && formattedFocal == null) {
            rejectedCount++
        }

        // 2. 光圈净护：拦截 <= 0、过小异常值（< 0.5）、NaN/Infinity、> maxApertureFNumber
        val validAperture = rawApertureFNumber?.takeIf {
            it.isFinite() && it >= safeSpec.minApertureFNumber && it <= safeSpec.maxApertureFNumber
        }
        val formattedAperture = PhotoExifContract.formatAperture(validAperture)
        if (rawApertureFNumber != null && formattedAperture == null) {
            rejectedCount++
        }

        // 3. 快门速度净护：拦截 <= 0、NaN/Infinity、> maxExposureSeconds
        val validExposure = rawExposureTimeSeconds?.takeIf {
            it.isFinite() && it > 0.0 && it <= safeSpec.maxExposureSeconds
        }
        val formattedShutter = PhotoExifContract.formatShutterSpeed(validExposure)
        if (rawExposureTimeSeconds != null && formattedShutter == null) {
            rejectedCount++
        }

        // 4. ISO 净护：拦截 <= 0、> maxIso
        val validIso = rawIso?.takeIf { it in safeSpec.minIso..safeSpec.maxIso }
        val formattedIso = PhotoExifContract.formatIso(validIso)
        if (rawIso != null && formattedIso == null) {
            rejectedCount++
        }

        // 5. 机身、分辨率与拍摄时间净护
        val cleanModel = PhotoExifContract.sanitizeCameraModel(rawCameraModel)
        if (!rawCameraModel.isNullOrBlank() && cleanModel == null) {
            rejectedCount++
        }
        val cleanResolution = PhotoExifContract.formatResolution(rawWidthPx, rawHeightPx)
        val cleanDateTime = PhotoExifContract.sanitizeCaptureDateTime(rawCaptureDateTime)

        val snapshot = PhotoExifSnapshot(
            focalLengthMm = formattedFocal,
            aperture = formattedAperture,
            shutterSpeed = formattedShutter,
            iso = formattedIso,
            cameraModel = cleanModel,
            resolution = cleanResolution,
            captureDateTime = cleanDateTime,
        )

        val summaryLine = joinSummaryPartsSafely(
            listOf(
                snapshot.focalLengthMm,
                snapshot.aperture,
                snapshot.shutterSpeed,
                snapshot.iso,
            ),
            fallback = snapshot.resolution,
        )
        val secondaryMetaLine = PhotoExifContract.buildSecondaryMetaLine(snapshot)?.let { rawSecondary ->
            joinSummaryPartsSafely(rawSecondary.split(PhotoExifContract.SUMMARY_SEPARATOR))
        }

        return SanitizedOpticalExif(
            snapshot = snapshot,
            summaryLine = summaryLine,
            secondaryMetaLine = secondaryMetaLine,
            rejectedFieldCount = rejectedCount,
            hasDisplayableData = summaryLine != null || !snapshot.cameraModel.isNullOrBlank(),
        )
    }

    /**
     * 净化导入照片提取的等效焦段整数值（拦截 `<= 0`、`1mm` 模拟器假焦段、`< 8mm` 未校准焦段、`NaN`/`Infinity` 与超大异常值），
     * 缺失或非法时安全回退至 `null`（由调用方决定采用 35mm 缺省钢印）。
     */
    fun sanitizeImportedFocalLengthMm(
        rawFocalLength35mm: Int?,
        rawFocalLengthMm: Double?,
        spec: ExifMetadataGuardSpec = ExifMetadataGuardSpec(),
    ): Int? {
        val safeSpec = spec.sanitized()
        if (rawFocalLength35mm != null && rawFocalLength35mm in safeSpec.minEquivalentFocalMm..safeSpec.maxImportedFocalMm) {
            return rawFocalLength35mm
        }
        if (rawFocalLengthMm != null &&
            rawFocalLengthMm.isFinite() &&
            rawFocalLengthMm >= safeSpec.minEquivalentFocalMm.toDouble() &&
            rawFocalLengthMm <= safeSpec.maxImportedFocalMm.toDouble()
        ) {
            return rawFocalLengthMm.roundToInt().coerceIn(safeSpec.minEquivalentFocalMm, safeSpec.maxImportedFocalMm)
        }
        return null
    }

    /**
     * 安全拼接摘要片段：自动剔除空白与孤立中点 `·`，确保绝不出现首尾或连续悬孤中点。
     */
    fun joinSummaryPartsSafely(
        parts: List<String?>,
        fallback: String? = null,
    ): String? {
        val cleaned = parts.mapNotNull { raw ->
            raw?.trim()
                ?.trim('·', '•', ' ')
                ?.takeIf { it.isNotEmpty() }
        }
        if (cleaned.isNotEmpty()) {
            return cleaned.joinToString(PhotoExifContract.SUMMARY_SEPARATOR)
        }
        return fallback
            ?.trim()
            ?.trim('·', '•', ' ')
            ?.takeIf { it.isNotEmpty() }
    }

    // =========================================================================
    // 2. MediaStore `Pictures/像诉` 原子发布规范
    // =========================================================================

    /**
     * 构建安全防碰撞的 MediaStore 导出描述符：
     * - 导出相对目录严格固定为 `Pictures/像诉`；
     * - 文件名格式：`<prefix>_yyyyMMdd_HHmmss_<shortId>_<collisionHash>.<ext>`；
     * - 彻底剥离 `..`、`/`、`\`、控制字符及非法文件系统字符，杜绝路径穿越与同秒覆盖碰撞。
     */
    fun buildExportDescriptor(
        recordId: String,
        capturedAtMillis: Long,
        spec: MediaStoreExportSpec = MediaStoreExportSpec(),
        collisionSalt: String = "",
        timeZone: TimeZone = TimeZone.getDefault(),
    ): MediaStoreExportDescriptor {
        val safeSpec = spec.sanitized()
        val safeMillis = if (capturedAtMillis > 0L) capturedAtMillis else 0L
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply {
            this.timeZone = timeZone
        }
        val dateStamp = formatter.format(Date(safeMillis))
        val safeShortId = sanitizeTokenSegment(
            raw = recordId,
            maxLength = 12,
            fallback = "shot",
        )
        val collisionGuard = computeShortCollisionHash(
            recordId = recordId,
            capturedAtMillis = safeMillis,
            collisionSalt = collisionSalt,
        )
        val displayName = "${safeSpec.filePrefix}_${dateStamp}_${safeShortId}_${collisionGuard}${safeSpec.format.fileExtension}"
        return MediaStoreExportDescriptor(
            relativePath = CANONICAL_RELATIVE_PATH,
            displayName = displayName,
            mimeType = safeSpec.format.mimeType,
            fileExtension = safeSpec.format.fileExtension,
            dateTakenMillis = capturedAtMillis.takeIf { it > 0L },
            initialPendingFlag = MEDIASTORE_IS_PENDING_ACTIVE,
            committedPendingFlag = MEDIASTORE_IS_PENDING_COMMITTED,
        )
    }

    /** 校验导出相对目录是否为规范 `Pictures/像诉` 且零穿越字符。 */
    fun isCanonicalRelativePath(relativePath: String): Boolean {
        val trimmed = relativePath.trim()
        if (trimmed != CANONICAL_RELATIVE_PATH) return false
        if (trimmed.contains("..") || trimmed.contains('\\')) return false
        return trimmed.none { ch -> ch.code < 0x20 || ch.code == 0x7F }
    }

    /** 校验导出文件名本身无 `..`、路径分隔符、控制字符与非法文件系统符号。 */
    fun isSafeExportDisplayName(displayName: String): Boolean {
        val trimmed = displayName.trim()
        if (trimmed.isEmpty() || trimmed.length > 128) return false
        if (trimmed.contains("..")) return false
        if (trimmed.startsWith('.')) return false
        for (ch in trimmed) {
            if (ch.code < 0x20 || ch.code == 0x7F) return false
            if (ch in FORBIDDEN_FILENAME_CHARS) return false
        }
        val lower = trimmed.lowercase(Locale.US)
        return lower.endsWith(MediaStoreExportFormat.JPEG.fileExtension) ||
            lower.endsWith(MediaStoreExportFormat.PNG.fileExtension)
    }

    /**
     * 评估 `IS_PENDING = 1 -> 写入字节 > 0 -> IS_PENDING = 0` 原子提交决策：
     * - 仅当 URI 已插入、写入流无异常且 `writtenBytes > 0L` 时才允许置 `IS_PENDING = 0`；
     * - 任意写入失败或写入字节 `<= 0L` 时必须拒绝提交并触发 `delete` 清理半成品 URI。
     */
    fun evaluateAtomicPublishDecision(
        insertedUriPresent: Boolean,
        writtenBytes: Long,
        writeSucceeded: Boolean,
        throwableMessage: String? = null,
    ): MediaStorePublishDecision {
        if (!insertedUriPresent) {
            return MediaStorePublishDecision(
                shouldCommitClearPending = false,
                shouldDeletePartialUri = false,
                nextPendingFlag = MEDIASTORE_IS_PENDING_ACTIVE,
                finalPhase = MediaStorePublishPhase.ROLLED_BACK_DELETED,
                failureReason = throwableMessage ?: "mediastore_insert_failed",
            )
        }
        if (writeSucceeded && writtenBytes > 0L) {
            return MediaStorePublishDecision(
                shouldCommitClearPending = true,
                shouldDeletePartialUri = false,
                nextPendingFlag = MEDIASTORE_IS_PENDING_COMMITTED,
                finalPhase = MediaStorePublishPhase.COMMIT_PUBLISHED,
                failureReason = null,
            )
        }
        val reason = when {
            !throwableMessage.isNullOrBlank() -> throwableMessage
            !writeSucceeded -> "mediastore_stream_write_failed"
            else -> "mediastore_zero_bytes_written"
        }
        return MediaStorePublishDecision(
            shouldCommitClearPending = false,
            shouldDeletePartialUri = true,
            nextPendingFlag = MEDIASTORE_IS_PENDING_ACTIVE,
            finalPhase = MediaStorePublishPhase.ROLLED_BACK_DELETED,
            failureReason = reason,
        )
    }

    /**
     * 纯 Kotlin 可单测的 MediaStore 原子发布执行引擎：
     * 1. 调用 [insertPending] 插入 `IS_PENDING = 1` 条目；
     * 2. 调用 [writePayloadAndReturnByteCount] 写入负载并统计真实写入字节数；
     * 3. 经 [evaluateAtomicPublishDecision] 校验字节 `> 0L` 后调用 [commitClearPending] 置 `IS_PENDING = 0`；
     * 4. 任意异常或 0 字节写入均自动调用 [deletePartialUri] 清理半成品并按协程取消卫生放行 `CancellationException`。
     */
    inline fun <U : Any> executeAtomicPublish(
        descriptor: MediaStoreExportDescriptor,
        insertPending: (MediaStoreExportDescriptor) -> U?,
        writePayloadAndReturnByteCount: (U) -> Long,
        commitClearPending: (U, Int) -> Unit,
        deletePartialUri: (U) -> Unit,
    ): MediaStoreAtomicPublishResult<U> {
        if (!isCanonicalRelativePath(descriptor.relativePath) || !isSafeExportDisplayName(descriptor.displayName)) {
            return MediaStoreAtomicPublishResult.RolledBack(
                reason = "invalid_export_descriptor",
                deletedPartialUri = false,
                phase = MediaStorePublishPhase.INSERT_PENDING,
            )
        }
        val insertedUri = try {
            insertPending(descriptor)
        } catch (t: Throwable) {
            StructuredConcurrencyContract.rethrowIfCancellation(t)
            return MediaStoreAtomicPublishResult.RolledBack(
                reason = t.message ?: t.javaClass.simpleName,
                deletedPartialUri = false,
                phase = MediaStorePublishPhase.INSERT_PENDING,
            )
        } ?: return MediaStoreAtomicPublishResult.RolledBack(
            reason = "mediastore_insert_failed",
            deletedPartialUri = false,
            phase = MediaStorePublishPhase.INSERT_PENDING,
        )

        return try {
            val writtenBytes = writePayloadAndReturnByteCount(insertedUri)
            val decision = evaluateAtomicPublishDecision(
                insertedUriPresent = true,
                writtenBytes = writtenBytes,
                writeSucceeded = true,
            )
            if (decision.shouldCommitClearPending) {
                commitClearPending(insertedUri, decision.nextPendingFlag)
                MediaStoreAtomicPublishResult.Committed(
                    uri = insertedUri,
                    writtenBytes = writtenBytes,
                    descriptor = descriptor,
                )
            } else {
                val deleted = runCatching { deletePartialUri(insertedUri) }.isSuccess
                MediaStoreAtomicPublishResult.RolledBack(
                    reason = decision.failureReason ?: "mediastore_zero_bytes_written",
                    deletedPartialUri = deleted,
                    phase = MediaStorePublishPhase.VERIFY_NON_EMPTY,
                )
            }
        } catch (t: Throwable) {
            val deleted = runCatching { deletePartialUri(insertedUri) }.isSuccess
            StructuredConcurrencyContract.rethrowIfCancellation(t)
            MediaStoreAtomicPublishResult.RolledBack(
                reason = t.message ?: t.javaClass.simpleName,
                deletedPartialUri = deleted,
                phase = MediaStorePublishPhase.ROLLED_BACK_DELETED,
            )
        }
    }

    // =========================================================================
    // 3. 跨版本持久化 Schema 迁移与坏账隔离
    // =========================================================================

    /**
     * 迁移单条照片记录 JSON 字符串：
     * - 自动补齐历史版本缺失字段（`title`/`stampText`/`editorialLayout`/`matTheme`/`frameStyle`/`rating`/`sourceMediaUri`/`note`/`location`）；
     * - 自动回退非法枚举（稀有度 -> `COMMON`、版式 -> `HORIZONTAL`、卡纸/画框材质 -> `""`）并清洗 `NaN`/`Infinity` 评分；
     * - 前向容错未知未来 `schemaVersion` 与未知扩展字段；
     * - 遇到语法损坏、缺失必要 `id`/`photoPath` 或含 `..` 路径穿越时隔离为坏账，绝不抛出未捕获异常。
     */
    fun migratePhotoRecordJson(
        rawJson: String,
        spec: RecordMigrationSpec = RecordMigrationSpec(),
    ): RecordMigrationResult {
        val safeSpec = spec.sanitized()
        if (rawJson.isBlank()) {
            return RecordMigrationResult(
                record = null,
                migrated = false,
                quarantined = true,
                sourceSchemaVersion = 0,
                diagnostic = "空记录 JSON",
            )
        }
        val element = runCatching { migrationJson.parseToJsonElement(rawJson) }.getOrNull()
            ?: return RecordMigrationResult(
                record = null,
                migrated = false,
                quarantined = true,
                sourceSchemaVersion = 0,
                diagnostic = "单条照片记录 JSON 语法损坏或被截断",
            )
        return migratePhotoRecordElement(
            element = element,
            storeSchemaVersion = safeSpec.targetPhotoSchemaVersion,
            spec = safeSpec,
        )
    }

    /**
     * 解析并迁移整份 `PersistedStore` JSON（支持标准对象或裸数组兼容形态），
     * 对混合其中的有效旧版/新版/未来版本记录全部无损保留，对单条损坏或非法记录实施坏账隔离并返回可观测 [MigrationReport]。
     */
    fun quarantineCorruptEntries(
        rawStoreJson: String,
        spec: RecordMigrationSpec = RecordMigrationSpec(),
    ): StoreMigrationOutcome {
        val safeSpec = spec.sanitized()
        if (rawStoreJson.isBlank()) {
            return StoreMigrationOutcome(
                store = PersistedStore(),
                report = MigrationReport(
                    totalInputCount = 0,
                    succeededCount = 0,
                    migratedCount = 0,
                    quarantinedCount = 0,
                    sourceSchemaVersion = 0,
                    targetSchemaVersion = safeSpec.targetPhotoSchemaVersion,
                    isWholePayloadCorrupt = true,
                    quarantinedSummaries = listOf("索引文件内容为空白"),
                ),
            )
        }

        val rootElement = runCatching { migrationJson.parseToJsonElement(rawStoreJson) }.getOrNull()
            ?: return StoreMigrationOutcome(
                store = PersistedStore(),
                report = MigrationReport(
                    totalInputCount = 0,
                    succeededCount = 0,
                    migratedCount = 0,
                    quarantinedCount = 1,
                    sourceSchemaVersion = 0,
                    targetSchemaVersion = safeSpec.targetPhotoSchemaVersion,
                    isWholePayloadCorrupt = true,
                    quarantinedSummaries = listOf("索引根 JSON 截断或语法损坏"),
                ),
            )

        val sourceSchemaVersion: Int
        val memoriesArray: JsonArray
        val settings: AppSettings

        when (rootElement) {
            is JsonObject -> {
                sourceSchemaVersion = rootElement["schemaVersion"]?.asIntOrNull()
                    ?: rootElement["version"]?.asIntOrNull()
                    ?: 1
                val rawMemories = rootElement["memories"]
                if (rawMemories != null && rawMemories !is JsonArray) {
                    return StoreMigrationOutcome(
                        store = PersistedStore(),
                        report = MigrationReport(
                            totalInputCount = 0,
                            succeededCount = 0,
                            migratedCount = 0,
                            quarantinedCount = 1,
                            sourceSchemaVersion = sourceSchemaVersion,
                            targetSchemaVersion = safeSpec.targetPhotoSchemaVersion,
                            hadForwardVersion = sourceSchemaVersion > safeSpec.targetPhotoSchemaVersion,
                            isWholePayloadCorrupt = true,
                            quarantinedSummaries = listOf("memories 字段类型非法（非数组）"),
                        ),
                    )
                }
                memoriesArray = rawMemories as? JsonArray ?: JsonArray(emptyList())
                settings = parseSettingsSafely(rootElement["settings"])
            }
            is JsonArray -> {
                // 兼容极早期裸数组形态的记录集合
                sourceSchemaVersion = 1
                memoriesArray = rootElement
                settings = AppSettings()
            }
            else -> {
                return StoreMigrationOutcome(
                    store = PersistedStore(),
                    report = MigrationReport(
                        totalInputCount = 0,
                        succeededCount = 0,
                        migratedCount = 0,
                        quarantinedCount = 1,
                        sourceSchemaVersion = 0,
                        targetSchemaVersion = safeSpec.targetPhotoSchemaVersion,
                        isWholePayloadCorrupt = true,
                        quarantinedSummaries = listOf("索引根节点非 JSON 对象或数组"),
                    ),
                )
            }
        }

        val validRecords = ArrayList<MemoryRecord>(memoriesArray.size)
        val quarantinedSummaries = ArrayList<String>()
        var migratedCount = 0
        var quarantinedCount = 0
        var hadForwardVersion = sourceSchemaVersion > safeSpec.targetPhotoSchemaVersion

        for (index in memoriesArray.indices) {
            val result = migratePhotoRecordElement(
                element = memoriesArray[index],
                storeSchemaVersion = sourceSchemaVersion,
                spec = safeSpec,
            )
            if (result.hadForwardVersion) {
                hadForwardVersion = true
            }
            if (result.quarantined || result.record == null) {
                quarantinedCount++
                if (quarantinedSummaries.size < safeSpec.maxQuarantinedSummaries) {
                    quarantinedSummaries.add("index[$index]: ${result.diagnostic ?: "损坏记录已隔离"}")
                }
            } else {
                validRecords.add(result.record)
                if (result.migrated) {
                    migratedCount++
                }
            }
        }

        return StoreMigrationOutcome(
            store = PersistedStore(
                memories = validRecords,
                settings = settings,
            ),
            report = MigrationReport(
                totalInputCount = memoriesArray.size,
                succeededCount = validRecords.size,
                migratedCount = migratedCount,
                quarantinedCount = quarantinedCount,
                sourceSchemaVersion = sourceSchemaVersion,
                targetSchemaVersion = safeSpec.targetPhotoSchemaVersion,
                hadForwardVersion = hadForwardVersion,
                isWholePayloadCorrupt = false,
                quarantinedSummaries = quarantinedSummaries,
            ),
        )
    }

    /**
     * 对一组独立照片记录 JSON 文本逐条迁移与坏账隔离，返回有效记录列表与可观测 [MigrationReport]。
     */
    fun quarantineCorruptEntries(
        rawRecordJsonList: List<String>,
        spec: RecordMigrationSpec = RecordMigrationSpec(),
    ): Pair<List<MemoryRecord>, MigrationReport> {
        val safeSpec = spec.sanitized()
        val validRecords = ArrayList<MemoryRecord>(rawRecordJsonList.size)
        val quarantinedSummaries = ArrayList<String>()
        var migratedCount = 0
        var quarantinedCount = 0
        var hadForwardVersion = false
        var minObservedVersion = safeSpec.targetPhotoSchemaVersion

        for (index in rawRecordJsonList.indices) {
            val result = migratePhotoRecordJson(rawRecordJsonList[index], safeSpec)
            if (result.sourceSchemaVersion > 0 && result.sourceSchemaVersion < minObservedVersion) {
                minObservedVersion = result.sourceSchemaVersion
            }
            if (result.hadForwardVersion) {
                hadForwardVersion = true
            }
            if (result.quarantined || result.record == null) {
                quarantinedCount++
                if (quarantinedSummaries.size < safeSpec.maxQuarantinedSummaries) {
                    quarantinedSummaries.add("entry[$index]: ${result.diagnostic ?: "损坏记录已隔离"}")
                }
            } else {
                validRecords.add(result.record)
                if (result.migrated) {
                    migratedCount++
                }
            }
        }

        val report = MigrationReport(
            totalInputCount = rawRecordJsonList.size,
            succeededCount = validRecords.size,
            migratedCount = migratedCount,
            quarantinedCount = quarantinedCount,
            sourceSchemaVersion = minObservedVersion,
            targetSchemaVersion = safeSpec.targetPhotoSchemaVersion,
            hadForwardVersion = hadForwardVersion,
            isWholePayloadCorrupt = false,
            quarantinedSummaries = quarantinedSummaries,
        )
        return validRecords to report
    }

    /**
     * 跨版本迁移单份 iOS Paper 手账 JSON 文档并局部隔离损坏笔迹/贴纸/文字便签：
     * - 支持老版本缺省 `version`/`stickers`/`textNotes`/`updatedAtMillis` 自动补齐；
     * - 支持未知未来 `version` 前向容错与未知扩展字段忽略；
     * - 若单条笔迹、贴纸或文字便签元素损坏，仅隔离该元素而保留其余全部有效手账创作。
     */
    fun migratePaperJournalJson(
        rawJson: String,
        photoIdFallback: String,
        spec: RecordMigrationSpec = RecordMigrationSpec(),
    ): PaperJournalMigrationResult {
        val safeSpec = spec.sanitized()
        val cleanFallbackId = photoIdFallback.trim()
        if (rawJson.isBlank()) {
            return PaperJournalMigrationResult(
                document = PaperJournalDocument.empty(cleanFallbackId),
                report = MigrationReport(
                    totalInputCount = 0,
                    succeededCount = 0,
                    migratedCount = 0,
                    quarantinedCount = 1,
                    sourceSchemaVersion = 0,
                    targetSchemaVersion = safeSpec.targetJournalSchemaVersion,
                    isWholePayloadCorrupt = true,
                    quarantinedSummaries = listOf("手账 JSON 为空白"),
                ),
            )
        }

        val root = runCatching { migrationJson.parseToJsonElement(rawJson) }.getOrNull() as? JsonObject
            ?: return PaperJournalMigrationResult(
                document = PaperJournalDocument.empty(cleanFallbackId),
                report = MigrationReport(
                    totalInputCount = 0,
                    succeededCount = 0,
                    migratedCount = 0,
                    quarantinedCount = 1,
                    sourceSchemaVersion = 0,
                    targetSchemaVersion = safeSpec.targetJournalSchemaVersion,
                    isWholePayloadCorrupt = true,
                    quarantinedSummaries = listOf("手账根 JSON 截断或非对象结构"),
                ),
            )

        val rawVersion = root["version"]?.asIntOrNull()
        val sourceVersion = (rawVersion ?: 1).coerceAtLeast(1)
        val hadForwardVersion = sourceVersion > safeSpec.targetJournalSchemaVersion
        val resolvedPhotoId = cleanFallbackId.ifEmpty {
            root["photoId"]?.asStringOrNull()?.trim().orEmpty()
        }
        val updatedAtMillis = (root["updatedAtMillis"]?.asLongOrNull() ?: 0L).coerceAtLeast(0L)

        var totalItems = 0
        var quarantinedItems = 0
        val quarantinedSummaries = ArrayList<String>()

        val strokes = decodeElementArrayWithQuarantine<JournalStroke>(
            arrayElement = root["strokes"],
            label = "stroke",
            maxSummaries = safeSpec.maxQuarantinedSummaries,
            quarantinedSummaries = quarantinedSummaries,
            onTotal = { totalItems += it },
            onQuarantined = { quarantinedItems += it },
        )
        val stickers = decodeElementArrayWithQuarantine<JournalStickerItem>(
            arrayElement = root["stickers"],
            label = "sticker",
            maxSummaries = safeSpec.maxQuarantinedSummaries,
            quarantinedSummaries = quarantinedSummaries,
            onTotal = { totalItems += it },
            onQuarantined = { quarantinedItems += it },
        )
        val textNotes = decodeElementArrayWithQuarantine<JournalTextNoteItem>(
            arrayElement = root["textNotes"],
            label = "textNote",
            maxSummaries = safeSpec.maxQuarantinedSummaries,
            quarantinedSummaries = quarantinedSummaries,
            onTotal = { totalItems += it },
            onQuarantined = { quarantinedItems += it },
        )

        val document = PaperJournalDocument(
            version = sourceVersion.coerceAtLeast(safeSpec.targetJournalSchemaVersion),
            photoId = resolvedPhotoId,
            strokes = strokes,
            stickers = stickers,
            textNotes = textNotes,
            updatedAtMillis = updatedAtMillis,
        ).sanitized()

        val succeededCount = document.strokes.size + document.stickers.size + document.textNotes.size
        val wasMigrated = rawVersion == null ||
            sourceVersion < safeSpec.targetJournalSchemaVersion ||
            !root.containsKey("stickers") ||
            !root.containsKey("textNotes") ||
            quarantinedItems > 0

        return PaperJournalMigrationResult(
            document = document,
            report = MigrationReport(
                totalInputCount = totalItems,
                succeededCount = succeededCount,
                migratedCount = if (wasMigrated) 1 else 0,
                quarantinedCount = quarantinedItems,
                sourceSchemaVersion = sourceVersion,
                targetSchemaVersion = safeSpec.targetJournalSchemaVersion,
                hadForwardVersion = hadForwardVersion,
                isWholePayloadCorrupt = false,
                quarantinedSummaries = quarantinedSummaries,
            ),
        )
    }

    // =========================================================================
    // 内部纯函数辅助方法
    // =========================================================================

    private fun migratePhotoRecordElement(
        element: JsonElement,
        storeSchemaVersion: Int,
        spec: RecordMigrationSpec,
    ): RecordMigrationResult {
        val obj = element as? JsonObject
            ?: return RecordMigrationResult(
                record = null,
                migrated = false,
                quarantined = true,
                sourceSchemaVersion = storeSchemaVersion,
                diagnostic = "记录节点非 JSON 对象",
            )

        val recordVersion = obj["schemaVersion"]?.asIntOrNull()
            ?: obj["version"]?.asIntOrNull()
            ?: storeSchemaVersion
        val hadForwardVersion = recordVersion > spec.targetPhotoSchemaVersion
        var migrated = recordVersion < spec.targetPhotoSchemaVersion

        val id = obj["id"]?.asStringOrNull()?.trim().orEmpty()
        if (id.isEmpty()) {
            return RecordMigrationResult(
                record = null,
                migrated = false,
                quarantined = true,
                sourceSchemaVersion = recordVersion,
                hadForwardVersion = hadForwardVersion,
                diagnostic = "缺失必填字段 id",
            )
        }

        val photoPath = obj["photoPath"]?.asStringOrNull()?.trim().orEmpty()
        if (!PhotoPersistenceContract.isSafeImagePath(photoPath)) {
            return RecordMigrationResult(
                record = null,
                migrated = false,
                quarantined = true,
                sourceSchemaVersion = recordVersion,
                hadForwardVersion = hadForwardVersion,
                diagnostic = "photoPath 缺失或包含非法路径穿越序列",
            )
        }

        val rawTimestamp = obj["timestampMillis"]?.asLongOrNull()
        val timestampMillis = if (rawTimestamp != null && rawTimestamp >= 0L) {
            rawTimestamp
        } else {
            migrated = true
            0L
        }

        val note = obj["note"]?.asStringOrNull() ?: run {
            migrated = true
            ""
        }
        val location = obj["location"]?.asStringOrNull() ?: run {
            migrated = true
            ""
        }
        val stampText = obj["stampText"]?.asStringOrNull() ?: run {
            migrated = true
            ""
        }
        val title = obj["title"]?.asStringOrNull() ?: run {
            migrated = true
            ""
        }

        val rawEditorialLayout = obj["editorialLayout"]?.asStringOrNull()?.trim()?.uppercase(Locale.US)
        val editorialLayout = if (rawEditorialLayout != null && rawEditorialLayout in VALID_EDITORIAL_LAYOUTS) {
            rawEditorialLayout
        } else {
            if (rawEditorialLayout != null || !obj.containsKey("editorialLayout")) {
                migrated = true
            }
            spec.defaultEditorialLayout
        }

        val rawMatTheme = obj["matTheme"]?.asStringOrNull()?.trim()?.uppercase(Locale.US)
        val matTheme = if (rawMatTheme != null && rawMatTheme in VALID_MAT_THEMES) {
            rawMatTheme
        } else {
            if (rawMatTheme != null || !obj.containsKey("matTheme")) {
                migrated = true
            }
            spec.defaultMatTheme
        }

        val rawFrameStyle = obj["frameStyle"]?.asStringOrNull()?.trim()?.uppercase(Locale.US)
        val frameStyle = if (rawFrameStyle != null && rawFrameStyle in VALID_FRAME_STYLES) {
            rawFrameStyle
        } else {
            if (rawFrameStyle != null || !obj.containsKey("frameStyle")) {
                migrated = true
            }
            spec.defaultFrameStyle
        }

        val rawRatingElement = obj["rating"]
        val (sanitizedRating, ratingMigrated) = parseAndSanitizeRating(rawRatingElement, spec)
        if (ratingMigrated) {
            migrated = true
        }

        val sourceMediaUri = obj["sourceMediaUri"]?.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val voiceMemoPath = obj["voiceMemoPath"]?.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val voiceDurationMs = obj["voiceDurationMs"]?.asLongOrNull()?.coerceAtLeast(0L) ?: 0L

        val record = MemoryRecord(
            id = id,
            photoPath = photoPath,
            note = note,
            location = location,
            timestampMillis = timestampMillis,
            stampText = stampText,
            title = title,
            editorialLayout = editorialLayout,
            matTheme = matTheme,
            frameStyle = frameStyle,
            rating = sanitizedRating,
            sourceMediaUri = sourceMediaUri,
            voiceMemoPath = voiceMemoPath,
            voiceDurationMs = voiceDurationMs,
        )

        return RecordMigrationResult(
            record = record,
            migrated = migrated,
            quarantined = false,
            sourceSchemaVersion = recordVersion,
            hadForwardVersion = hadForwardVersion,
            diagnostic = null,
        )
    }

    private fun parseAndSanitizeRating(
        ratingElement: JsonElement?,
        spec: RecordMigrationSpec,
    ): Pair<PhotoRating?, Boolean> {
        if (ratingElement == null || ratingElement.toString() == "null") {
            return null to false
        }
        val ratingObj = ratingElement as? JsonObject ?: return null to true
        var migrated = false

        val rawRarityKey = ratingObj["rarityKey"]?.asStringOrNull()
        val resolvedRarity = PhotoRarity.fromKey(rawRarityKey)
        val canonicalRarityKey = resolvedRarity.englishCode
        if (rawRarityKey == null || rawRarityKey.trim().uppercase(Locale.US) != canonicalRarityKey) {
            migrated = true
        }

        val rawRateScore = ratingObj["rateScore"]?.asFloatOrNull()
        val rateScore = if (rawRateScore != null && rawRateScore.isFinite() && rawRateScore in 0f..1f) {
            rawRateScore
        } else {
            migrated = true
            (rawRateScore?.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 1f)
        }

        val dimObj = ratingObj["dimensions"] as? JsonObject
        val dimensions = if (dimObj != null) {
            val comp = sanitizeUnitFloat(dimObj["composition"]?.asFloatOrNull()) { migrated = true }
            val light = sanitizeUnitFloat(dimObj["lighting"]?.asFloatOrNull()) { migrated = true }
            val mood = sanitizeUnitFloat(dimObj["mood"]?.asFloatOrNull()) { migrated = true }
            val narr = sanitizeUnitFloat(dimObj["narrative"]?.asFloatOrNull()) { migrated = true }
            PhotoRatingDimensions(
                composition = comp,
                lighting = light,
                mood = mood,
                narrative = narr,
            )
        } else {
            if (ratingObj.containsKey("dimensions")) migrated = true
            PhotoRatingDimensions()
        }

        val comment = ratingObj["comment"]?.asStringOrNull().orEmpty()
        val ratedAtMillis = (ratingObj["ratedAtMillis"]?.asLongOrNull() ?: 0L).coerceAtLeast(0L)

        return PhotoRating(
            rarityKey = canonicalRarityKey.ifEmpty { spec.defaultRarityKey },
            rateScore = rateScore,
            dimensions = dimensions,
            comment = comment,
            ratedAtMillis = ratedAtMillis,
        ) to migrated
    }

    private fun parseSettingsSafely(settingsElement: JsonElement?): AppSettings {
        if (settingsElement == null || settingsElement !is JsonObject) {
            return AppSettings()
        }
        val decoded = runCatching {
            migrationJson.decodeFromJsonElement(AppSettings.serializer(), settingsElement)
        }.getOrElse {
            AppSettings(
                soundEnabled = settingsElement["soundEnabled"]?.asBooleanOrNull() ?: true,
                hapticsEnabled = settingsElement["hapticsEnabled"]?.asBooleanOrNull() ?: true,
                gyroEnabled = settingsElement["gyroEnabled"]?.asBooleanOrNull() ?: true,
            )
        }
        val sanitizedCameraPrefs = CameraPreferenceContract.sanitizeCameraPreferences(
            raw = decoded.toCameraPreferenceSnapshot(),
        )
        return decoded.withCameraPreferences(sanitizedCameraPrefs)
    }

    private inline fun <reified T> decodeElementArrayWithQuarantine(
        arrayElement: JsonElement?,
        label: String,
        maxSummaries: Int,
        quarantinedSummaries: MutableList<String>,
        onTotal: (Int) -> Unit,
        onQuarantined: (Int) -> Unit,
    ): List<T> {
        val arr = arrayElement as? JsonArray ?: return emptyList()
        onTotal(arr.size)
        val result = ArrayList<T>(arr.size)
        var quarantined = 0
        for (index in arr.indices) {
            val decoded = runCatching {
                migrationJson.decodeFromJsonElement(kotlinx.serialization.serializer<T>(), arr[index])
            }.getOrNull()
            if (decoded != null) {
                result.add(decoded)
            } else {
                quarantined++
                if (quarantinedSummaries.size < maxSummaries) {
                    quarantinedSummaries.add("$label[$index]: 损坏元素已隔离")
                }
            }
        }
        if (quarantined > 0) {
            onQuarantined(quarantined)
        }
        return result
    }

    internal fun sanitizeTokenSegment(
        raw: String,
        maxLength: Int,
        fallback: String,
    ): String {
        if (raw.isBlank()) return fallback
        val cleaned = buildString(maxLength) {
            for (ch in raw) {
                if (length >= maxLength) break
                val isSafe = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch == '_' || ch == '-'
                if (isSafe) {
                    append(ch)
                }
            }
        }.trim('_', '-')
        return cleaned.ifEmpty { fallback }
    }

    private fun computeShortCollisionHash(
        recordId: String,
        capturedAtMillis: Long,
        collisionSalt: String,
    ): String {
        // FNV-1a 32 位确定性防碰撞短哈希（6 位十六进制，支持同秒多张导出零覆写）
        val seedInput = "$recordId|$capturedAtMillis|$collisionSalt"
        var hash = 0x811c9dc5.toInt()
        for (ch in seedInput) {
            hash = hash xor ch.code
            hash *= 0x01000193
        }
        val unsignedHex = (hash.toLong() and 0xFFFFFFFFL).toString(16).padStart(8, '0')
        return unsignedHex.take(6)
    }

    private inline fun sanitizeUnitFloat(raw: Float?, onCorrected: () -> Unit): Float {
        if (raw == null || !raw.isFinite() || raw !in 0f..1f) {
            onCorrected()
            return (raw?.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 1f)
        }
        return raw
    }

    private fun JsonElement.asStringOrNull(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonElement.asIntOrNull(): Int? =
        (this as? JsonPrimitive)?.intOrNull

    private fun JsonElement.asLongOrNull(): Long? =
        (this as? JsonPrimitive)?.longOrNull

    private fun JsonElement.asFloatOrNull(): Float? =
        (this as? JsonPrimitive)?.floatOrNull

    private fun JsonElement.asBooleanOrNull(): Boolean? =
        (this as? JsonPrimitive)?.booleanOrNull
}

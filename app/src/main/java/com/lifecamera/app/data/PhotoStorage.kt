package com.lifecamera.app.data

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.location.Address
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.camera.ViewfinderAspectContract
import com.lifecamera.app.ui.camera.CameraAspectRatio
import com.lifecamera.app.ui.camera.FilmColorProfile
import com.lifecamera.app.ui.camera.FilmColorScienceContract
import com.lifecamera.app.ui.camera.FilmStyle
import com.lifecamera.app.ui.detail.EditorialShareCardContract
import com.lifecamera.app.ui.museum.MuseumFrameAspectContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 从导入照片中提取的 EXIF 拍摄时间、等效焦段钢印与 GPS 坐标元数据。
 */
data class ImportedPhotoMeta(
    val timestampMillis: Long,
    val stampText: String,
    val focalLengthMm: Int,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

/**
 * 单张本地相册底片经复制、EXIF 方向规范化与元数据提取后的落盘产物。
 */
data class ImportedPhotoArtifact(
    val file: File,
    val meta: ImportedPhotoMeta,
    val sourceUri: String,
)

/**
 * 单张照片经 EXIF 方向校正后的自然像素宽高（零位图解码轻量结果）。
 */
data class PhotoNaturalDimensions(
    val widthPx: Int,
    val heightPx: Int,
) {
    val isValid: Boolean
        get() = widthPx > 0 && heightPx > 0
}

/**
 * 系统相册图片导出发现与元数据纯 Kotlin 契约（零 Android 依赖，100% JVM 可单测）：
 * - **晒图卡必置顶 vs 原图保时间轴（双轨智能策略）**：
 *   - 晒图卡（`recordId.trim()` 以 `_share_card` 结尾，忽略大小写）默认 `pinToGalleryTop = true`，
 *     强制采用当前导出时刻 `exportNowMillis` 作为 `DATE_TAKEN`（防御 `<= 0L` 时回退当前系统时刻），
 *     并与 `DATE_ADDED` / `DATE_MODIFIED`（`dateTakenMillis / 1000L`）严格同源对齐，防止旧照片晒图卡沉底；
 *   - 普通原图备份（`pinToGalleryTop = false`）尊重原始拍摄时间 `capturedAtMillis`（`> 0L` 时保留，否则返回 `null`），
 *     不打乱用户相册历史时间轴；
 * - **可读标题**：晒图卡输出 `"像诉明信片 · yyyy.MM.dd"`（非法时间戳回退 `"像诉明信片"`），
 *   普通导出输出 `"像诉 · yyyy.MM.dd"`（非法时间戳回退 `"像诉"`），绝不出现 `1970.01.01` 或 `null`。
 */
internal object GalleryExportDiscoverySpec {

    const val SHARE_CARD_RECORD_ID_SUFFIX: String = "_share_card"
    const val DEFAULT_SHARE_CARD_TITLE: String = "像诉明信片"
    const val DEFAULT_PHOTO_TITLE: String = "像诉"

    /** 9999-12-31T23:59:59.999Z，防御超大时间戳产生 5 位年份。 */
    const val MAX_VALID_TIMESTAMP_MILLIS: Long = 253_402_300_799_999L

    /**
     * 识别 `trim()` 后以 `_share_card` 结尾（忽略大小写）的 3:4 明信片晒图卡导出记录。
     */
    fun isShareCardRecordId(recordId: String): Boolean {
        return recordId.trim().endsWith(SHARE_CARD_RECORD_ID_SUFFIX, ignoreCase = true)
    }

    /**
     * 解析写入 `MediaStore.Images.Media.DATE_TAKEN` 的毫秒时间戳：
     * - [pinToGalleryTop] 为 `true` 时强制返回当前导出时刻 [exportNowMillis]（`<= 0L` 时防御回退 `System.currentTimeMillis().coerceAtLeast(1L)`）；
     * - [pinToGalleryTop] 为 `false` 时尊重原图拍摄时间 [capturedAtMillis]（`> 0L` 返回原值，否则返回 `null`）。
     */
    fun resolveExportDateTakenMillis(
        capturedAtMillis: Long,
        exportNowMillis: Long,
        pinToGalleryTop: Boolean,
    ): Long? {
        if (pinToGalleryTop) {
            return if (exportNowMillis > 0L) {
                exportNowMillis
            } else {
                System.currentTimeMillis().coerceAtLeast(1L)
            }
        }
        return capturedAtMillis.takeIf { it > 0L }
    }

    /**
     * 生成写入 `MediaStore.Images.Media.TITLE` 的可读标题：
     * - 晒图卡：有效拍摄时间戳（`1L..253_402_300_799_999L`）输出 `"像诉明信片 · yyyy.MM.dd"`，非法/非正/超大时间戳回退 `"像诉明信片"`；
     * - 普通导出：有效拍摄时间戳输出 `"像诉 · yyyy.MM.dd"`，非法/非正/超大时间戳回退 `"像诉"`（绝不出现 `1970.01.01` 或 `null`）。
     */
    fun formatGalleryImageTitle(
        capturedAtMillis: Long,
        isShareCard: Boolean,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val baseTitle = if (isShareCard) DEFAULT_SHARE_CARD_TITLE else DEFAULT_PHOTO_TITLE
        if (capturedAtMillis !in 1L..MAX_VALID_TIMESTAMP_MILLIS) {
            return baseTitle
        }
        val formatter = SimpleDateFormat("yyyy.MM.dd", Locale.US).apply {
            this.timeZone = timeZone
        }
        val dateStr = formatter.format(Date(capturedAtMillis))
        return "$baseTitle · $dateStr"
    }
}

/**
 * 高像素图片安全降采样与 OOM 降级重试纯 Kotlin 契约（零 Android 依赖，100% JVM 可单测）：
 * - 基于 `inJustDecodeBounds = true` 读取的原始像素宽高，按安全长边上限（默认 `4096px`）
 *   计算 2 的幂次 `inSampleSize`，避免 48MP/50MP/108MP 照片直解 `ARGB_8888` 触发 OOM；
 * - 解码阶段若仍遭遇 `OutOfMemoryError`，自动以 `inSampleSize * 2` 升级降采样并安全重试；
 * - 对损坏或非图片伪扩展名文件（`widthPx <= 0 || heightPx <= 0` 或解码返回 `null`）立即拦截拒绝。
 */
internal object SafeBitmapDecodeSpec {

    /** 单次 `ARGB_8888` 安全解码长边上限（4096px：12MP 直通，48MP/50MP 自动 2x 降采样，108MP+ 自动 4x）。 */
    const val DEFAULT_MAX_DECODE_LONG_EDGE_PX: Int = 4096

    /** 2 的幂次降采样倍率上限，防止极端尺寸或重试时整数溢出。 */
    const val MAX_IN_SAMPLE_SIZE: Int = 1024

    /** 默认 OOM 安全升级重试最大尝试次数（含首次尝试）。 */
    const val DEFAULT_OOM_RETRY_ATTEMPTS: Int = 4

    /** 校验 `inJustDecodeBounds = true` 探测到的像素尺寸是否有效。 */
    fun isValidDecodedBounds(widthPx: Int, heightPx: Int): Boolean {
        return widthPx > 0 && heightPx > 0
    }

    /**
     * 校验文件头魔数是否属于 Android 支持的合法图片容器格式（JPEG / PNG / WebP / GIF / BMP / HEIF·AVIF / TIFF·DNG），
     * 在调用原生解码器前快速拦截纯文本、HTML 或随机字节伪装 `.jpg` 的非图片文件。
     */
    fun hasRecognizedImageSignature(header: ByteArray, length: Int = header.size): Boolean {
        val len = length.coerceAtMost(header.size)
        if (len < 3) return false
        fun b(index: Int): Int = header[index].toInt() and 0xFF

        // JPEG: FF D8 FF
        if (b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF) return true
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (len >= 8 &&
            b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47 &&
            b(4) == 0x0D && b(5) == 0x0A && b(6) == 0x1A && b(7) == 0x0A
        ) return true
        // WebP: RIFF....WEBP
        if (len >= 12 &&
            b(0) == 0x52 && b(1) == 0x49 && b(2) == 0x46 && b(3) == 0x46 &&
            b(8) == 0x57 && b(9) == 0x45 && b(10) == 0x42 && b(11) == 0x50
        ) return true
        // GIF: GIF87a / GIF89a
        if (len >= 6 &&
            b(0) == 0x47 && b(1) == 0x49 && b(2) == 0x46 && b(3) == 0x38 &&
            (b(4) == 0x37 || b(4) == 0x39) && b(5) == 0x61
        ) return true
        // BMP: BM
        if (b(0) == 0x42 && b(1) == 0x4D) return true
        // HEIF / HEIC / AVIF (ISO Base Media File Format): ....ftyp
        if (len >= 12 &&
            b(4) == 0x66 && b(5) == 0x74 && b(6) == 0x79 && b(7) == 0x70
        ) return true
        // TIFF / DNG: II*\0 or MM\0*
        if (len >= 4 &&
            ((b(0) == 0x49 && b(1) == 0x49 && b(2) == 0x2A && b(3) == 0x00) ||
                (b(0) == 0x4D && b(1) == 0x4D && b(2) == 0x00 && b(3) == 0x2A))
        ) return true
        return false
    }

    /**
     * 按安全长边上限计算 2 的幂次 `inSampleSize`：
     * - 原始宽高非法（`<= 0`）时安全返回 `1`；
     * - `maxLongEdgePx <= 0` 时回退至 [DEFAULT_MAX_DECODE_LONG_EDGE_PX]；
     * - 使用 `Long` 乘法规避极端像素值溢出，保证返回值恒为 `[1, MAX_IN_SAMPLE_SIZE]` 内的 2 的幂次。
     */
    fun calculateSafeInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxLongEdgePx: Int = DEFAULT_MAX_DECODE_LONG_EDGE_PX,
    ): Int {
        if (!isValidDecodedBounds(rawWidth, rawHeight)) return 1
        val safeMaxEdge = if (maxLongEdgePx > 0) maxLongEdgePx else DEFAULT_MAX_DECODE_LONG_EDGE_PX
        val longEdge = max(rawWidth, rawHeight).toLong()
        var sampleSize = 1
        while (sampleSize < MAX_IN_SAMPLE_SIZE && longEdge > safeMaxEdge.toLong() * sampleSize.toLong()) {
            sampleSize *= 2
        }
        return sampleSize
    }

    /**
     * 将任意初始采样率规范化为 `[1, MAX_IN_SAMPLE_SIZE]` 内的 2 的幂次（向下/向上取最近合法值）。
     */
    fun normalizePowerOfTwoSampleSize(sampleSize: Int): Int {
        if (sampleSize <= 1) return 1
        if (sampleSize >= MAX_IN_SAMPLE_SIZE) return MAX_IN_SAMPLE_SIZE
        var power = 1
        while (power < sampleSize && power < MAX_IN_SAMPLE_SIZE) {
            power *= 2
        }
        return power
    }

    /**
     * OOM 自动升级降采样重试执行器：
     * - 捕获 `OutOfMemoryError` 时将 `inSampleSize` 翻倍（上限 [MAX_IN_SAMPLE_SIZE]）并重试；
     * - 若 `decodeAttempt` 返回 `null`（如文件损坏/格式无效）或成功返回非空结果，立即返回不重试；
     * - 重试次数耗尽仍 OOM 时安全返回 `null`。
     */
    inline fun <T> decodeWithOomRetry(
        initialSampleSize: Int,
        maxAttempts: Int = DEFAULT_OOM_RETRY_ATTEMPTS,
        decodeAttempt: (sampleSize: Int) -> T?,
    ): T? {
        var sampleSize = normalizePowerOfTwoSampleSize(initialSampleSize)
        val attempts = maxAttempts.coerceAtLeast(1)
        for (attempt in 0 until attempts) {
            try {
                return decodeAttempt(sampleSize)
            } catch (_: OutOfMemoryError) {
                if (attempt == attempts - 1 || sampleSize >= MAX_IN_SAMPLE_SIZE) {
                    return null
                }
                sampleSize = (sampleSize * 2).coerceAtMost(MAX_IN_SAMPLE_SIZE)
            }
        }
        return null
    }
}

/**
 * 单摄前置自拍水平镜像校正纯 Kotlin 契约（零 Android 依赖，100% JVM 可单测）：
 * - 仅当处于单摄模式（`isDualCapture == false`）且使用前置镜头（`isFrontCamera == true`）时返回 `true`，
 *   确保最终落盘成片与取景器自拍预览左右 100% 一致；
 * - 后置镜头或双摄合成路径（已由 `DualPhotoCompositor` 负责各自镜头镜像）一律返回 `false`，避免重复翻转。
 */
object SelfieMirrorPolicy {
    fun shouldMirrorSingleCapture(
        isFrontCamera: Boolean,
        isDualCapture: Boolean,
    ): Boolean = isFrontCamera && !isDualCapture
}

/**
 * Copies captured or picked photos into app-private storage so records remain valid offline.
 */
object PhotoStorage {

    /** 照片自然尺寸有界 LRU 缓存容量上限（杜绝 500+ 藏品下无限内存增长）。 */
    const val MAX_DIMENSION_CACHE_ENTRIES: Int = 128

    private val dimensionCacheLock = Any()

    private val dimensionLruCache = object : LinkedHashMap<String, PhotoNaturalDimensions>(
        MAX_DIMENSION_CACHE_ENTRIES + 2,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, PhotoNaturalDimensions>?,
        ): Boolean = size > MAX_DIMENSION_CACHE_ENTRIES
    }

    /** O(1) 主线程安全读取已缓存的照片自然像素宽高（绝不做磁盘 IO）。 */
    fun getCachedPhotoDimensions(photoPath: String?): PhotoNaturalDimensions? {
        if (photoPath.isNullOrBlank()) return null
        return synchronized(dimensionCacheLock) {
            dimensionLruCache[photoPath]
        }
    }

    /** 线程安全写入照片自然像素宽高至有界 LRU 缓存。 */
    fun putCachedPhotoDimensions(photoPath: String, dimensions: PhotoNaturalDimensions) {
        if (photoPath.isBlank() || !dimensions.isValid) return
        synchronized(dimensionCacheLock) {
            dimensionLruCache[photoPath] = dimensions
        }
    }

    fun cachedPhotoDimensionCount(): Int = synchronized(dimensionCacheLock) {
        dimensionLruCache.size
    }

    fun clearPhotoDimensionCache() {
        synchronized(dimensionCacheLock) {
            dimensionLruCache.clear()
        }
    }

    /**
     * 轻量零解码异步探测照片自然像素宽高（严格运行在 [Dispatchers.IO]）：
     * - 仅使用 `BitmapFactory.Options().apply { inJustDecodeBounds = true }` 读取文件头边界，绝不分配像素位图；
     * - 结合 `ExifInterface` 旋转角（90°/270°/转置时自动交换宽高）输出正向自然尺寸；
     * - 探测结果写入上限 [MAX_DIMENSION_CACHE_ENTRIES]（128 条）的线程安全有界 LRU 缓存，绝不在主线程执行磁盘 IO。
     */
    suspend fun probePhotoDimensions(photoPath: String?): PhotoNaturalDimensions? {
        if (photoPath.isNullOrBlank()) return null
        getCachedPhotoDimensions(photoPath)?.let { return it }
        return withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            val probed = runSuspendCatching {
                val file = File(photoPath)
                if (!file.exists() || !file.isFile || file.length() <= 0L) return@runSuspendCatching null
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                val rawW = opts.outWidth
                val rawH = opts.outHeight
                if (rawW <= 0 || rawH <= 0) return@runSuspendCatching null
                val orientation = runCatching {
                    ExifInterface(file.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
                val (uprightW, uprightH) = MuseumFrameAspectContract.applyExifOrientationDimensions(
                    widthPx = rawW,
                    heightPx = rawH,
                    exifOrientation = orientation,
                )
                PhotoNaturalDimensions(widthPx = uprightW, heightPx = uprightH)
                    .takeIf { it.isValid }
            }.getOrNull()
            if (probed != null) {
                putCachedPhotoDimensions(photoPath, probed)
            }
            probed
        }
    }

    fun photosDir(context: Context): File {
        val dir = File(context.filesDir, "photos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun sharedPhotosCacheDir(context: Context): File {
        val dir = File(context.cacheDir, PhotoExportContract.SHARED_PHOTOS_CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** 出版级画册装裱明信片分享独立缓存目录（`cacheDir/shared_cards/`）。 */
    fun sharedCardsCacheDir(context: Context): File {
        val dir = File(context.cacheDir, EditorialShareCardContract.SHARED_CARDS_CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * 查询应用私有照片目录所在分区的真实可用磁盘空间字节数（基于 `StatFs`）。
     * 异常或受限环境下安全降级返回 `Long.MAX_VALUE`，绝不崩溃或误锁快门。
     */
    fun queryAvailableStorageBytes(context: Context): Long {
        return runCatching {
            val dir = photosDir(context)
            StatFs(dir.absolutePath).availableBytes.coerceAtLeast(0L)
        }.getOrDefault(Long.MAX_VALUE)
    }

    /**
     * 拍照或手账导出前的 20 MB 磁盘可用空间安全校验（委托 [com.lifecamera.app.ui.perf.AppColdStartAndMemoryPressureContract.evaluateStorageHeadroom]）。
     */
    fun checkStorageHeadroom(
        context: Context,
        operation: com.lifecamera.app.ui.perf.StorageOperationKind,
    ): com.lifecamera.app.ui.perf.StorageHeadroomSpec {
        val availableBytes = queryAvailableStorageBytes(context)
        return com.lifecamera.app.ui.perf.AppColdStartAndMemoryPressureContract.evaluateStorageHeadroom(
            availableBytes = availableBytes,
            operation = operation,
        )
    }

    /**
     * 单次拍摄前的磁盘可用空间预检（最低预留 [GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES] = 24 MB）。
     */
    fun checkStorageForCapture(context: Context): StoragePreflightResult {
        val availableBytes = queryAvailableStorageBytes(context)
        return GalleryScalabilityContract.evaluateStoragePreflight(
            availableBytes = availableBytes,
            requiredBytes = GalleryScalabilityContract.MIN_CAPTURE_FREE_BYTES,
        )
    }

    /**
     * 单张或多选批量导入前的磁盘可用空间预检（每张保守 8 MB + 16 MB 安全缓冲）。
     */
    fun checkStorageForBatchImport(
        context: Context,
        photoCount: Int,
    ): StoragePreflightResult {
        val availableBytes = queryAvailableStorageBytes(context)
        val requiredBytes = GalleryScalabilityContract.estimateBatchImportRequiredBytes(photoCount)
        val result = GalleryScalabilityContract.evaluateStoragePreflight(
            availableBytes = availableBytes,
            requiredBytes = requiredBytes,
        )
        return if (!result.canProceed && photoCount > 1) {
            result.copy(userMessage = GalleryScalabilityContract.CRITICAL_BATCH_IMPORT_USER_MESSAGE)
        } else {
            result
        }
    }

    /**
     * 后台静默清扫 `photos` 目录中的过期孤立图片文件：
     * - 严格委托 [ExhibitUndoDeleteContract.findOrphanPhotoPaths] 执行安全白名单与 10 分钟保护窗过滤；
     * - 运行在 `Dispatchers.IO` 并使用 `StructuredConcurrencyContract` 的 [runSuspendCatching] 保持取消安全；
     * - 绝不触碰活跃引用、待删撤销窗内文件、索引 JSON 或 `.bak` 备份文件。
     */
    suspend fun sweepOrphanPhotoFiles(
        context: Context,
        referencedPaths: Set<String>,
        pendingPaths: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        minAgeMs: Long = ExhibitUndoDeleteContract.DEFAULT_ORPHAN_MIN_AGE_MS,
    ): Int = withContext(Dispatchers.IO) {
        sweepOrphanPhotoFiles(
            photosDir = photosDir(context),
            referencedPaths = referencedPaths,
            pendingPaths = pendingPaths,
            nowMs = nowMs,
            minAgeMs = minAgeMs,
        )
    }

    /**
     * 直接针对指定照片目录执行孤立图片文件清扫（支持 JVM 单元测试与生产共用）。
     */
    suspend fun sweepOrphanPhotoFiles(
        photosDir: File,
        referencedPaths: Set<String>,
        pendingPaths: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        minAgeMs: Long = ExhibitUndoDeleteContract.DEFAULT_ORPHAN_MIN_AGE_MS,
    ): Int = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        runSuspendCatching {
            if (!photosDir.exists() || !photosDir.isDirectory) return@runSuspendCatching 0
            val files = photosDir.listFiles { f -> f.isFile } ?: return@runSuspendCatching 0
            if (files.isEmpty()) return@runSuspendCatching 0

            val allPaths = ArrayList<String>(files.size)
            val fileLastModifiedMs = HashMap<String, Long>(files.size)
            for (file in files) {
                val path = file.absolutePath
                allPaths.add(path)
                fileLastModifiedMs[path] = file.lastModified()
            }

            val orphanPaths = ExhibitUndoDeleteContract.findOrphanPhotoPaths(
                allFilesInPhotosDir = allPaths,
                referencedPaths = referencedPaths,
                pendingDeletePaths = pendingPaths,
                fileLastModifiedMs = fileLastModifiedMs,
                nowMs = nowMs,
                minAgeMs = minAgeMs,
            )

            var deletedCount = 0
            for (orphanPath in orphanPaths) {
                coroutineContext.ensureActive()
                val target = File(orphanPath)
                if (target.exists() && target.isFile && runCatching { target.delete() }.getOrDefault(false)) {
                    deletedCount++
                }
            }
            deletedCount
        }.getOrDefault(0)
    }

    /**
     * 高保真 EXIF 系统相册导出（Android 13+ `MediaStore.Images.Media` + `IS_PENDING = 1 -> 0` 原子写入）：
     * - 严格运行在 `Dispatchers.IO`；
     * - 直接流式拷贝原图字节至 `Pictures/像诉/`，零二次重压缩画质损失，100% 保留完整 EXIF；
     * - 写入过程任意异常自动 `contentResolver.delete` 清理半成品，绝不残留空条目。
     */
    suspend fun exportPhotoToSystemGallery(
        context: Context,
        sourcePath: String,
        recordId: String,
        capturedAtMillis: Long,
        pinToGalleryTop: Boolean = GalleryExportDiscoverySpec.isShareCardRecordId(recordId),
    ): PhotoExportOutcome = withContext(Dispatchers.IO) {
        if (!PhotoPersistenceContract.isValidLocalImageFile(sourcePath)) {
            return@withContext PhotoExportOutcome.Failed(
                reason = "source_missing_or_empty",
                userMessage = "原图暂时找不到了",
            )
        }
        val sourceFile = File(sourcePath)
        val descriptor = MediaStoreExifAndMigrationIntegrityContract.buildExportDescriptor(
            recordId = recordId,
            capturedAtMillis = capturedAtMillis,
            spec = MediaStoreExportSpec(
                relativePath = PhotoExportContract.ExportRelativePath,
                format = MediaStoreExportFormat.JPEG,
            ),
            collisionSalt = sourceFile.length().toString(),
        )
        val resolver = context.applicationContext.contentResolver
        val exportNowMillis = System.currentTimeMillis()
        val dateTakenMillis = GalleryExportDiscoverySpec.resolveExportDateTakenMillis(
            capturedAtMillis = capturedAtMillis,
            exportNowMillis = exportNowMillis,
            pinToGalleryTop = pinToGalleryTop,
        )
        val nowSeconds = if (pinToGalleryTop && dateTakenMillis != null) {
            dateTakenMillis / 1000L
        } else {
            exportNowMillis / 1000L
        }
        val isShareCard = GalleryExportDiscoverySpec.isShareCardRecordId(recordId)
        val displayTitle = GalleryExportDiscoverySpec.formatGalleryImageTitle(
            capturedAtMillis = capturedAtMillis,
            isShareCard = isShareCard,
        )
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(sourceFile.absolutePath, boundsOptions) }
        val imageWidth = boundsOptions.outWidth
        val imageHeight = boundsOptions.outHeight

        val publishResult = MediaStoreExifAndMigrationIntegrityContract.executeAtomicPublish(
            descriptor = descriptor,
            insertPending = { exportDesc ->
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, exportDesc.displayName)
                    put(MediaStore.Images.Media.TITLE, displayTitle)
                    put(MediaStore.Images.Media.MIME_TYPE, exportDesc.mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, exportDesc.relativePath)
                    if (imageWidth > 0 && imageHeight > 0) {
                        put(MediaStore.Images.Media.WIDTH, imageWidth)
                        put(MediaStore.Images.Media.HEIGHT, imageHeight)
                    }
                    put(MediaStore.Images.Media.DATE_ADDED, nowSeconds)
                    put(MediaStore.Images.Media.DATE_MODIFIED, nowSeconds)
                    dateTakenMillis?.let { takenMs ->
                        put(MediaStore.Images.Media.DATE_TAKEN, takenMs)
                    }
                    put(MediaStore.Images.Media.IS_PENDING, exportDesc.initialPendingFlag)
                }
                runSuspendCatching {
                    resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                }.getOrNull()
            },
            writePayloadAndReturnByteCount = { insertedUri ->
                val outStream = resolver.openOutputStream(insertedUri)
                    ?: error("无法打开 MediaStore 输出流")
                outStream.use { output ->
                    sourceFile.inputStream().use { input ->
                        val copiedBytes = input.copyTo(output)
                        output.flush()
                        copiedBytes
                    }
                }
            },
            commitClearPending = { insertedUri, committedPendingFlag ->
                val commitValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, committedPendingFlag)
                }
                resolver.update(insertedUri, commitValues, null, null)
            },
            deletePartialUri = { insertedUri ->
                runCatching { resolver.delete(insertedUri, null, null) }
            },
        )

        return@withContext when (publishResult) {
            is MediaStoreAtomicPublishResult.Committed -> PhotoExportOutcome.SavedToGallery(
                displayName = publishResult.descriptor.displayName,
                relativePath = publishResult.descriptor.relativePath,
                mediaUri = publishResult.uri.toString(),
            )
            is MediaStoreAtomicPublishResult.RolledBack -> {
                val userMessage = if (publishResult.reason == "mediastore_insert_failed") {
                    "暂时存不进相册"
                } else {
                    "存进相册失败了"
                }
                PhotoExportOutcome.Failed(
                    reason = publishResult.reason,
                    userMessage = userMessage,
                )
            }
        }
    }

    /**
     * 通过 `FileProvider` 生成带读权限的安全 `content://` 分享 `Uri`，彻底杜绝 `FileUriExposedException`：
     * - 严格运行在 `Dispatchers.IO`；
     * - 若源文件位于暴露目录（`filesDir/photos` 或 `cacheDir/shared_photos`）内，直接生成 `content://`；
     * - 若源文件在外部路径或非暴露目录，安全流式复制到受控 `cacheDir/shared_photos/` 并完整保留原始字节与 EXIF。
     */
    suspend fun createShareablePhotoUri(
        context: Context,
        sourcePath: String,
    ): Uri? = withContext(Dispatchers.IO) {
        if (!PhotoPersistenceContract.isValidLocalImageFile(sourcePath)) return@withContext null
        val appCtx = context.applicationContext
        val sourceFile = File(sourcePath)
        val authority = "${appCtx.packageName}.fileprovider"

        runSuspendCatching {
            val canonicalSource = sourceFile.canonicalFile
            val canonicalPhotosDir = photosDir(appCtx).canonicalFile
            val canonicalShareDir = sharedPhotosCacheDir(appCtx).canonicalFile
            val canonicalCardsDir = sharedCardsCacheDir(appCtx).canonicalFile

            val isInsideExposedDir =
                isFileInsideDirectory(canonicalSource, canonicalPhotosDir) ||
                    isFileInsideDirectory(canonicalSource, canonicalShareDir) ||
                    isFileInsideDirectory(canonicalSource, canonicalCardsDir)

            val shareTarget = if (isInsideExposedDir) {
                canonicalSource
            } else {
                pruneStaleSharedCache(canonicalShareDir, maxKeep = 12)
                val safeName = PhotoExportContract.buildExportDisplayName(
                    recordId = UUID.randomUUID().toString(),
                    capturedAtMillis = System.currentTimeMillis(),
                )
                val cachedCopy = File(canonicalShareDir, safeName)
                canonicalSource.inputStream().use { input ->
                    cachedCopy.outputStream().use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
                if (cachedCopy.length() <= 0L) {
                    runCatching { if (cachedCopy.exists()) cachedCopy.delete() }
                    return@runSuspendCatching null
                }
                cachedCopy
            }

            FileProvider.getUriForFile(appCtx, authority, shareTarget)
        }.getOrNull()
    }

    /**
     * 为落盘于 `cacheDir/shared_cards/` 的出版级画册装裱明信片生成带读权限的安全 `FileProvider` URI。
     */
    suspend fun createShareableCardUri(
        context: Context,
        cardFile: File,
    ): Uri? = withContext(Dispatchers.IO) {
        if (!PhotoPersistenceContract.isValidLocalImageFile(cardFile.absolutePath)) {
            return@withContext null
        }
        val appCtx = context.applicationContext
        val authority = "${appCtx.packageName}.fileprovider"
        runSuspendCatching {
            val canonicalCard = cardFile.canonicalFile
            val canonicalCardsDir = sharedCardsCacheDir(appCtx).canonicalFile
            if (!isFileInsideDirectory(canonicalCard, canonicalCardsDir)) {
                return@runSuspendCatching null
            }
            FileProvider.getUriForFile(appCtx, authority, canonicalCard)
        }.getOrNull()
    }

    /**
     * 构建零崩溃标准系统分享面板 Intent（附带 `ClipData` 与 `FLAG_GRANT_READ_URI_PERMISSION`）。
     */
    fun createPhotoShareChooserIntent(
        shareUri: Uri,
        chooserTitle: String = "分享原图",
    ): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = PhotoExportContract.ExportMimeType
            putExtra(Intent.EXTRA_STREAM, shareUri)
            clipData = ClipData.newRawUri("photo", shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun isFileInsideDirectory(file: File, dir: File): Boolean {
        val dirPath = dir.path.trimEnd(File.separatorChar) + File.separatorChar
        return file.path.startsWith(dirPath)
    }

    private fun pruneStaleSharedCache(cacheDir: File, maxKeep: Int) {
        val files = cacheDir.listFiles { f -> f.isFile } ?: return
        if (files.size <= maxKeep) return
        files.sortedByDescending { it.lastModified() }
            .drop(maxKeep)
            .forEach { old -> runCatching { old.delete() } }
    }

    fun createCaptureFile(context: Context): File {
        return File(photosDir(context), "shot_${UUID.randomUUID()}.jpg")
    }

    fun copyFromUri(context: Context, uri: Uri): File? {
        val target = File(photosDir(context), "pick_${UUID.randomUUID()}.jpg")
        return copyStreamToFile(target) {
            context.contentResolver.openInputStream(uri)
        }
    }

    /**
     * 将输入流安全拷贝至目标文件；若流打开返回 `null`、写入异常或落盘后 `target.length() <= 0L`，
     * 务必执行 `target.delete()` 清理残留空文件/半成品并返回 `null`。
     */
    internal fun copyStreamToFile(
        target: File,
        openInputStream: () -> InputStream?,
    ): File? {
        return try {
            val copied = openInputStream()?.use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                    output.flush()
                }
                true
            } ?: false
            if (copied && target.exists() && target.length() > 0L) {
                target
            } else {
                runCatching { if (target.exists()) target.delete() }
                null
            }
        } catch (_: Throwable) {
            runCatching { if (target.exists()) target.delete() }
            null
        }
    }

    /**
     * 零像素分配校验文件是否为有效可解码图片，并返回原始未旋转像素边界；
     * 文件不存在、0 字节、损坏或非图片伪扩展名文件一律返回 `null`。
     */
    internal fun probeImageBounds(file: File): PhotoNaturalDimensions? {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return runCatching {
            val header = ByteArray(16)
            val bytesRead = file.inputStream().use { input -> input.read(header) }
            if (bytesRead <= 0 || !SafeBitmapDecodeSpec.hasRecognizedImageSignature(header, bytesRead)) {
                return@runCatching null
            }
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            if (!SafeBitmapDecodeSpec.isValidDecodedBounds(opts.outWidth, opts.outHeight)) {
                return@runCatching null
            }
            PhotoNaturalDimensions(widthPx = opts.outWidth, heightPx = opts.outHeight)
        }.getOrNull()
    }

    /**
     * 高像素安全降采样位图解码：
     * - 先以 `inJustDecodeBounds = true` 验证文件确为有效图片并读取原始宽高；
     * - 按 [maxLongEdgePx] 计算 2 的幂次 `inSampleSize`；
     * - 若解码仍遇 `OutOfMemoryError`，自动按 `inSampleSize * 2` 安全升级重试。
     */
    internal fun decodeBitmapSafely(
        file: File,
        bounds: PhotoNaturalDimensions? = null,
        maxLongEdgePx: Int = SafeBitmapDecodeSpec.DEFAULT_MAX_DECODE_LONG_EDGE_PX,
    ): Bitmap? {
        val resolvedBounds = bounds?.takeIf { it.isValid } ?: probeImageBounds(file) ?: return null
        val initialSampleSize = SafeBitmapDecodeSpec.calculateSafeInSampleSize(
            rawWidth = resolvedBounds.widthPx,
            rawHeight = resolvedBounds.heightPx,
            maxLongEdgePx = maxLongEdgePx,
        )
        return SafeBitmapDecodeSpec.decodeWithOomRetry(
            initialSampleSize = initialSampleSize,
        ) { sampleSize ->
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            )
        }
    }

    /**
     * 取消安全的单张本地相册照片完整导入管线（供单点导入与多选串行批量导入共用）：
     * - 严格运行于 `Dispatchers.IO`，各阶段前执行 `coroutineContext.ensureActive()`；
     * - 使用 [runSuspendCatching] 捕获 IO/解码异常并放行 `CancellationException`；
     * - 依次完成私有目录流式拷贝、EXIF 旋转方向规范化与拍摄时间/焦段元数据提取，取消或失败时自动清理半成品文件。
     */
    suspend fun importPhotoFromUri(
        context: Context,
        uri: Uri,
        fallbackTimestampMillis: Long = System.currentTimeMillis(),
    ): ImportedPhotoArtifact? = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        var copiedFile: File? = null
        try {
            val artifact = runSuspendCatching {
                val file = copyFromUri(context, uri) ?: return@runSuspendCatching null
                copiedFile = file
                coroutineContext.ensureActive()
                val normalized = normalizeImportedPhotoOrientationAndExif(
                    file = file,
                    fallbackTimestampMillis = fallbackTimestampMillis,
                )
                if (!normalized) {
                    return@runSuspendCatching null
                }
                coroutineContext.ensureActive()
                if (!PhotoPersistenceContract.isValidLocalImageFile(file.absolutePath)) {
                    return@runSuspendCatching null
                }
                val meta = extractImportedMeta(
                    file = file,
                    fallbackTimestampMillis = fallbackTimestampMillis,
                )
                probePhotoDimensions(file.absolutePath)
                ImportedPhotoArtifact(
                    file = file,
                    meta = meta,
                    sourceUri = uri.toString(),
                )
            }.getOrNull()
            if (artifact == null) {
                copiedFile?.let { stale -> runCatching { if (stale.exists()) stale.delete() } }
            }
            artifact
        } catch (t: Throwable) {
            copiedFile?.let { stale -> runCatching { if (stale.exists()) stale.delete() } }
            StructuredConcurrencyContract.rethrowIfCancellation(t)
            null
        }
    }

    /**
     * 安全规范化从本地相册导入的照片方向与 EXIF 元数据：
     * - 先以 `inJustDecodeBounds = true` 严格校验文件确为有效图片，拒绝损坏/非图片伪扩展名文件；
     * - 若源图带有非正常 EXIF 旋转/翻转角，则经高像素安全降采样与 OOM 自动重试解码后旋正烘焙像素并原子覆盖，
     *   无损保留摄影/机身/GPS EXIF 并写回 `ORIENTATION_NORMAL`；
     * - 若源图本身已为正向有效图片，则零重编码直通，完整保留原始画质并极速入框显影。
     */
    fun normalizeImportedPhotoOrientationAndExif(
        file: File,
        fallbackTimestampMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val bounds = probeImageBounds(file) ?: return false
        return runCatching {
            val originalExif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
            val orientation = originalExif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            ) ?: ExifInterface.ORIENTATION_NORMAL
            val needsRotationFix = MediaStoreExifAndMigrationIntegrityContract
                .resolveExifOrientationTransform(orientation)
                .needsTransform
            if (!needsRotationFix) return true

            val preservedAttributes = readPreservedExifAttributes(file)
            val decoded = decodeBitmapSafely(
                file = file,
                bounds = bounds,
            ) ?: return false

            val upright = try {
                applyExifOrientation(decoded, orientation)
            } catch (t: Throwable) {
                if (!decoded.isRecycled) decoded.recycle()
                throw t
            }
            if (upright !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }

            val tempFile = File(file.parentFile ?: file.absoluteFile.parentFile, "${file.name}.orient.tmp")
            try {
                val compressed = try {
                    tempFile.outputStream().use { out ->
                        upright.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    }
                } finally {
                    if (!upright.isRecycled) upright.recycle()
                }

                if (!compressed || !tempFile.exists() || tempFile.length() <= 0L) {
                    return false
                }

                writeExifAttributes(
                    targetFile = tempFile,
                    attributes = normalizePreservedExifAttributes(
                        sourceAttributes = preservedAttributes,
                        fallbackTimestampMillis = fallbackTimestampMillis,
                    ),
                )
                if (!tempFile.renameTo(file)) {
                    tempFile.copyTo(file, overwrite = true)
                    runCatching { tempFile.delete() }
                }
                file.exists() && file.length() > 0L
            } finally {
                if (tempFile.exists()) {
                    runCatching { tempFile.delete() }
                }
            }
        }.getOrDefault(false)
    }

    /**
     * 异步非阻塞读取本地照片文件的真实光学 EXIF 参数快照：
     * - 严格在 `Dispatchers.IO` 内通过 [runSuspendCatching] 执行，保持协程取消卫生，绝不阻塞主线程与共享元素入场动画；
     * - 读取 35mm 等效焦段、物理焦段、光圈、快门、ISO、机型、真实分辨率与拍摄时间，统一交由 [PhotoExifContract] 清洗格式化；
     * - 若 EXIF 未记录宽高，则轻量使用 `inJustDecodeBounds = true` 读取真实像素尺寸（零像素内存分配）；
     * - 若照片不存在或无任何有效可展示参数，返回 `null`，绝不伪造任何占位值。
     */
    suspend fun readPhotoExifSnapshot(filePath: String): PhotoExifSnapshot? = withContext(Dispatchers.IO) {
        if (!PhotoPersistenceContract.isValidLocalImageFile(filePath)) return@withContext null
        runSuspendCatching {
            val file = File(filePath)
            val exif = ExifInterface(file.absolutePath)

            val rawFocal35 = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
                .takeIf { it > 0 }
            val rawFocalMm = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
                .takeIf { it.isFinite() && it > 0.0 }
            val rawAperture = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0)
                .takeIf { it.isFinite() && it > 0.0 }
            val rawExposureTime = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0)
                .takeIf { it.isFinite() && it > 0.0 }
            val rawIso = exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0)
                .takeIf { it > 0 }
            val rawModel = exif.getAttribute(ExifInterface.TAG_MODEL)
            val rawDateTime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)

            var width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            var height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            if (width <= 0 || height <= 0) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    width = bounds.outWidth
                    height = bounds.outHeight
                }
            }

            val sanitized = MediaStoreExifAndMigrationIntegrityContract.sanitizeOpticalExif(
                rawFocalLength35mm = rawFocal35,
                rawFocalLengthMm = rawFocalMm,
                rawApertureFNumber = rawAperture,
                rawExposureTimeSeconds = rawExposureTime,
                rawIso = rawIso,
                rawCameraModel = rawModel,
                rawWidthPx = width,
                rawHeightPx = height,
                rawCaptureDateTime = rawDateTime,
            )
            val snapshot = sanitized.snapshot.copy(
                focalLengthMm = sanitized.snapshot.focalLengthMm ?: PhotoExifContract.formatFocalLength(
                    rawFocalLength35mm = rawFocal35?.takeIf { it >= PhotoExifContract.MIN_REALISTIC_EQUIVALENT_FOCAL_MM.toInt() },
                    rawFocalLengthMm = rawFocalMm?.takeIf { it >= PhotoExifContract.MIN_REALISTIC_PHYSICAL_FOCAL_MM },
                ),
                shutterSpeed = sanitized.snapshot.shutterSpeed ?: PhotoExifContract.formatShutterSpeed(rawExposureTime),
            )
            snapshot.takeIf { sanitized.hasDisplayableData && PhotoExifContract.hasDisplayableContent(it) }
        }.getOrNull()
    }

    /**
     * 提取已导入本地照片的真实 EXIF 拍摄时间、35mm 等效焦段与 GPS 经纬度，缺失时优雅回退至 fallbackTimestampMillis 与 35MM。
     */
    fun extractImportedMeta(file: File, fallbackTimestampMillis: Long = System.currentTimeMillis()): ImportedPhotoMeta {
        val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
        val parsedMillis = exif?.let { parseExifDateMillis(it) } ?: fallbackTimestampMillis
        val focalMm = exif?.let { parseExifFocalLengthMm(it) } ?: 35
        val latLong = exif?.let { parseExifLatLong(it) }
        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(parsedMillis))
        val stamp = "$dateStr · ${focalMm}MM"
        return ImportedPhotoMeta(
            timestampMillis = parsedMillis,
            stampText = stamp,
            focalLengthMm = focalMm,
            latitude = latLong?.first,
            longitude = latLong?.second,
        )
    }

    /**
     * 从本地照片 EXIF 中读取有效 GPS 经纬度（过滤无效零点与越界坐标）。
     */
    fun extractExifLatLong(file: File): Pair<Double, Double>? {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull() ?: return null
        return parseExifLatLong(exif)
    }

    private fun parseExifLatLong(exif: ExifInterface): Pair<Double, Double>? {
        val coords = FloatArray(2)
        val hasGps = runCatching {
            @Suppress("DEPRECATION")
            exif.getLatLong(coords)
        }.getOrDefault(false)
        if (!hasGps) return null
        val lat = coords[0].toDouble()
        val lng = coords[1].toDouble()
        if (!lat.isFinite() || !lng.isFinite()) return null
        if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) return null
        if (abs(lat) < 0.0001 && abs(lng) < 0.0001) return null
        return lat to lng
    }

    /**
     * 纯 Kotlin 简洁中文地名格式化契约（供反向地理编码与 JVM 单测共用）：
     * - 优先输出「城市 · 区/县」，如 `"武汉 · 武昌"`、`"上海 · 静安"`；
     * - 若仅有城市名则输出简洁城市名，如 `"成都"`；无有效地理信息返回空字符串 `""`。
     */
    fun formatConciseLocationName(
        adminArea: String?,
        locality: String?,
        subLocality: String?,
        countryName: String? = null,
    ): String {
        fun cleanCity(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return ""
            return trimmed
                .removeSuffix("特别行政区")
                .removeSuffix("市")
                .trim()
        }

        fun cleanDistrict(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return ""
            return if (trimmed.length >= 3 && trimmed.endsWith("区")) {
                trimmed.removeSuffix("区").trim()
            } else {
                trimmed
            }
        }

        val city = cleanCity(locality).ifEmpty { cleanCity(adminArea) }
        val district = cleanDistrict(subLocality)
        return when {
            city.isNotEmpty() && district.isNotEmpty() && district != city -> "$city · $district"
            city.isNotEmpty() -> city
            district.isNotEmpty() -> district
            !countryName.isNullOrBlank() -> countryName.trim()
            else -> ""
        }
    }

    /**
     * 纯 Kotlin EXIF 经纬度离线回退格式化：
     * - 对非法/越界/零点 `(0, 0)` 坐标安全返回空字符串 `""`；
     * - 对有效经纬度输出极简编辑风坐标文案（如 `"30.58°N · 114.30°E"`，使用 `Locale.US` 保留 2 位小数）。
     */
    fun formatExifCoordinatesFallback(latitude: Double, longitude: Double): String {
        if (!latitude.isFinite() || !longitude.isFinite()) return ""
        if (latitude < -90.0 || latitude > 90.0 || longitude < -180.0 || longitude > 180.0) return ""
        if (abs(latitude) < 0.0001 && abs(longitude) < 0.0001) return ""
        val latDir = if (latitude >= 0.0) "N" else "S"
        val lngDir = if (longitude >= 0.0) "E" else "W"
        return String.format(Locale.US, "%.2f°%s · %.2f°%s", abs(latitude), latDir, abs(longitude), lngDir)
    }

    /**
     * 在 `Dispatchers.IO` 异步根据照片 EXIF GPS 坐标执行反向地理编码，优先返回简洁中文地名（如 `"武汉 · 武昌"`）。
     * - 若照片包含有效 EXIF GPS 但 `Geocoder` 不可用、离线、超时或返回空地名，自动回退为 [formatExifCoordinatesFallback]；
     * - 若照片不含 GPS EXIF，严格返回空字符串 `""`，绝不伪造地点。
     */
    suspend fun resolvePhotoLocationName(
        context: Context,
        filePath: String,
        timeoutMs: Long = 2_500L,
    ): String = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        if (filePath.isBlank()) return@withContext ""
        val coords = extractExifLatLong(File(filePath)) ?: return@withContext ""
        val (lat, lng) = coords
        val fallbackCoords = formatExifCoordinatesFallback(lat, lng)
        if (!Geocoder.isPresent()) return@withContext fallbackCoords
        val address: Address? = withTimeoutOrNull(timeoutMs) {
            runSuspendCatching {
                val geocoder = Geocoder(context.applicationContext, Locale.SIMPLIFIED_CHINESE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine<Address?> { cont ->
                        geocoder.getFromLocation(
                            lat,
                            lng,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (cont.isActive) cont.resume(addresses.firstOrNull())
                                }

                                override fun onError(errorMessage: String?) {
                                    if (cont.isActive) cont.resume(null)
                                }
                            },
                        )
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                }
            }.getOrNull()
        }
        if (address == null) return@withContext fallbackCoords
        formatConciseLocationName(
            adminArea = address.adminArea,
            locality = address.locality,
            subLocality = address.subLocality,
            countryName = address.countryName,
        ).ifBlank { fallbackCoords }
    }

    /**
     * 按选中的 [CameraAspectRatio]（`1:1` / `3:4` / `4:3` / `16:9`）执行 100% WYSIWYG 中心裁剪、可选前摄水平镜像与胶片色彩管线回写。
     */
    fun cropCapturedPhotoToAspectRatio(
        file: File,
        targetAspectRatio: CameraAspectRatio,
        filmStyle: FilmStyle? = null,
        mirrorHorizontally: Boolean = false,
    ): Boolean = cropCapturedPhotoToAspectRatio(
        file = file,
        targetAspectRatio = targetAspectRatio.ratioFloat,
        filmStyle = filmStyle,
        mirrorHorizontally = mirrorHorizontally,
    )

    /**
     * 将拍摄落盘的原图按 EXIF 旋转角旋正并精确中心裁剪至 [targetAspectRatio]（与 `PreviewView.ScaleType.FILL_CENTER` 几何 100% 一致），
     * 当 [mirrorHorizontally] 为 `true` 时在 EXIF 扶正后、最终输出 JPEG 前对位图执行无损水平翻转（`Matrix.postScale(-1f, 1f)`），
     * 若传入 Pro 模式非直出 [filmStyle]，则在同一次内存管线内应用对应的 4×5 胶片色彩矩阵与克制有机银盐颗粒（零二次压缩），
     * 以 JPEG 95 高质量回写至 [file]，写回 `ORIENTATION_NORMAL` 并无损保留原始拍摄时间、GPS、焦段与机身 EXIF 标签。
     */
    fun cropCapturedPhotoToAspectRatio(
        file: File,
        targetAspectRatio: Float,
        filmStyle: FilmStyle? = null,
        mirrorHorizontally: Boolean = false,
    ): Boolean {
        val bounds = probeImageBounds(file) ?: return false
        val safeRatio = targetAspectRatio.coerceAtLeast(0.01f)
        val filmProfile = filmStyle?.let { FilmColorScienceContract.profileFor(it) }
        val needsFilmGrade = filmProfile != null && !filmProfile.isOriginalBypass
        return runCatching {
            val originalExif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
            val orientation = originalExif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            ) ?: ExifInterface.ORIENTATION_NORMAL
            val needsRotationFix = MediaStoreExifAndMigrationIntegrityContract
                .resolveExifOrientationTransform(orientation)
                .needsTransform
            val (probedUprightW, probedUprightH) = MuseumFrameAspectContract.applyExifOrientationDimensions(
                widthPx = bounds.widthPx,
                heightPx = bounds.heightPx,
                exifOrientation = orientation,
            )
            val probedRatio = probedUprightW.toFloat() / probedUprightH.coerceAtLeast(1).toFloat()
            val needsCropByBounds = abs(probedRatio - safeRatio) > 0.002f
            if (!needsCropByBounds && !needsRotationFix && !needsFilmGrade && !mirrorHorizontally) {
                if (probedUprightW > 0 && probedUprightH > 0) {
                    putCachedPhotoDimensions(
                        photoPath = file.absolutePath,
                        dimensions = PhotoNaturalDimensions(widthPx = probedUprightW, heightPx = probedUprightH),
                    )
                }
                return true
            }

            val preservedAttributes = readPreservedExifAttributes(file)
            val decoded = decodeBitmapSafely(
                file = file,
                bounds = bounds,
            ) ?: return false

            val upright = try {
                applyExifOrientation(decoded, orientation)
            } catch (t: Throwable) {
                if (!decoded.isRecycled) decoded.recycle()
                throw t
            }
            if (upright !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }

            val currentRatio = upright.width.toFloat() / upright.height.coerceAtLeast(1).toFloat()
            val needsCrop = abs(currentRatio - safeRatio) > 0.002f

            if (!needsCrop && !needsRotationFix && !needsFilmGrade && !mirrorHorizontally) {
                if (!upright.isRecycled) upright.recycle()
                return true
            }

            val cropRect = ViewfinderAspectContract.computeCenterCropRect(
                srcWidth = upright.width,
                srcHeight = upright.height,
                targetAspectRatio = safeRatio,
            )
            val needsActualCrop = !(cropRect.left == 0 &&
                cropRect.top == 0 &&
                cropRect.width == upright.width &&
                cropRect.height == upright.height)
            val cropped = try {
                when {
                    mirrorHorizontally -> {
                        val mirrorMatrix = Matrix().apply { postScale(-1f, 1f) }
                        Bitmap.createBitmap(
                            upright,
                            cropRect.left,
                            cropRect.top,
                            cropRect.width,
                            cropRect.height,
                            mirrorMatrix,
                            true,
                        )
                    }
                    needsActualCrop -> {
                        Bitmap.createBitmap(
                            upright,
                            cropRect.left,
                            cropRect.top,
                            cropRect.width,
                            cropRect.height,
                        )
                    }
                    else -> upright
                }
            } catch (t: Throwable) {
                if (!upright.isRecycled) upright.recycle()
                throw t
            }
            if (cropped !== upright && !upright.isRecycled) {
                upright.recycle()
            }

            val finalBitmap = if (needsFilmGrade) {
                try {
                    applyFilmColorScienceToBitmap(cropped, filmProfile!!)
                } finally {
                    if (!cropped.isRecycled) cropped.recycle()
                }
            } else {
                cropped
            }

            val finalWidthPx = finalBitmap.width
            val finalHeightPx = finalBitmap.height
            val tempFile = File(file.parentFile ?: file.absoluteFile.parentFile, "${file.name}.crop.tmp")
            try {
                val compressed = try {
                    tempFile.outputStream().use { out ->
                        finalBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    }
                } finally {
                    if (!finalBitmap.isRecycled) finalBitmap.recycle()
                }

                if (!compressed || !tempFile.exists() || tempFile.length() <= 0L) {
                    return false
                }

                writeExifAttributes(
                    targetFile = tempFile,
                    attributes = normalizePreservedExifAttributes(preservedAttributes),
                )

                if (!tempFile.renameTo(file)) {
                    tempFile.copyTo(file, overwrite = true)
                    runCatching { tempFile.delete() }
                }
                val saved = file.exists() && file.length() > 0L
                if (saved && finalWidthPx > 0 && finalHeightPx > 0) {
                    putCachedPhotoDimensions(
                        photoPath = file.absolutePath,
                        dimensions = PhotoNaturalDimensions(widthPx = finalWidthPx, heightPx = finalHeightPx),
                    )
                }
                saved
            } finally {
                if (tempFile.exists()) {
                    runCatching { tempFile.delete() }
                }
            }
        }.getOrDefault(false)
    }

    /**
     * 对单帧成片安全施加胶片色彩科学 4×5 矩阵与克制有机银盐颗粒（ARGB_8888）：
     * - 原片直出卷（`isOriginalBypass == true`）直接返回源图零额外分配；
     * - 颗粒采用 256×256 确定性零均值平铺纹理 + `BlendMode.SOFT_LIGHT` 合成，峰值额外内存仅约 256KB，
     *   并在 `try/finally` 中及时回收临时颗粒纹理防 OOM。
     */
    fun applyFilmColorScienceToBitmap(
        source: Bitmap,
        profile: FilmColorProfile,
    ): Bitmap {
        if (profile.isOriginalBypass) return source
        val outW = source.width.coerceAtLeast(1)
        val outH = source.height.coerceAtLeast(1)
        val graded = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(graded)
            val colorPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix(profile.copyColorMatrix4x5()))
            }
            canvas.drawBitmap(source, 0f, 0f, colorPaint)
            if (profile.grainStrength > 0.001f) {
                drawOrganicFilmGrain(
                    canvas = canvas,
                    width = outW,
                    height = outH,
                    grainStrength = profile.grainStrength,
                    seed = profile.id.hashCode(),
                )
            }
            return graded
        } catch (t: Throwable) {
            if (!graded.isRecycled) graded.recycle()
            throw t
        }
    }

    /**
     * 在目标画布上叠加确定性、零均值有机银盐颗粒（Soft-Light 柔和混合，不压死暗部亦不削平高光）。
     */
    internal fun drawOrganicFilmGrain(
        canvas: Canvas,
        width: Int,
        height: Int,
        grainStrength: Float,
        seed: Int = 0x51A7F3,
    ) {
        val clampedStrength = grainStrength.coerceIn(0f, FilmColorScienceContract.MAX_GRAIN_STRENGTH)
        if (clampedStrength <= 0.001f || width <= 0 || height <= 0) return

        val tileSize = 256
        val pixels = IntArray(tileSize * tileSize)
        var state = if (seed == 0) 0x243F6A88 else seed
        val amplitude = (clampedStrength * 220f).coerceIn(4f, 44f)
        val tileAlpha = (clampedStrength * 255f * 0.90f).roundToInt().coerceIn(8, 48)

        for (i in pixels.indices) {
            // 双重 Xorshift32 生成三角形概率密度（TPDF）零均值有机银盐颗粒
            state = state xor (state shl 13)
            state = state xor (state ushr 17)
            state = state xor (state shl 5)
            val u1 = ((state ushr 8) and 0xFFFF) / 65535f

            state = state xor (state shl 13)
            state = state xor (state ushr 17)
            state = state xor (state shl 5)
            val u2 = ((state ushr 8) and 0xFFFF) / 65535f

            val triNoise = (u1 - u2) // [-1f, 1f]，零均值有机分布
            val luma = (128f + triNoise * amplitude).roundToInt().coerceIn(0, 255)
            pixels[i] = Color.argb(tileAlpha, luma, luma, luma)
        }

        val grainTile = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
        try {
            grainTile.setPixels(pixels, 0, tileSize, 0, 0, tileSize, tileSize)
            val grainPaint = Paint(Paint.DITHER_FLAG).apply {
                shader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                blendMode = BlendMode.SOFT_LIGHT
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), grainPaint)
        } finally {
            if (!grainTile.isRecycled) grainTile.recycle()
        }
    }

    /**
     * 解码并按 EXIF 方向旋正降采样缩略图（供分时双摄降级副窗预演复用，确保不旋转错位且释放中间 Bitmap）。
     */
    fun decodeUprightThumbnail(file: File, sampleSize: Int = 4): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null
        return runCatching {
            val decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize.coerceAtLeast(1)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return null
            val orientation = runCatching {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            val upright = try {
                applyExifOrientation(decoded, orientation)
            } catch (t: Throwable) {
                if (!decoded.isRecycled) decoded.recycle()
                throw t
            }
            if (upright !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            upright
        }.getOrNull()
    }

    /**
     * 读取源 JPEG 中所有需无损保留的关键摄影与地理 EXIF 标签（不含已过期的旋转方向标签）。
     */
    fun readPreservedExifAttributes(sourceFile: File): Map<String, String> {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return emptyMap()
        val exif = runCatching { ExifInterface(sourceFile.absolutePath) }.getOrNull() ?: return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (tag in PRESERVED_EXIF_TAGS) {
            val value = exif.getAttribute(tag)?.takeIf { it.isNotBlank() }
            if (value != null) {
                result[tag] = value
            }
        }
        return result
    }

    /**
     * 纯 Kotlin EXIF 规范化与兜底契约（支持 JVM 单元测试）：
     * - 仅保留 [PRESERVED_EXIF_TAGS] 白名单内非空摄影、机身与 GPS 元数据；
     * - 若源图缺失拍摄时间或 35mm 等效焦段，则使用 fallback 值优雅补齐；
     * - 强制将 `TAG_ORIENTATION` 规范化为 `ORIENTATION_NORMAL`（因成片已正向烘焙像素，彻底避免第三方相册旋转错位）。
     */
    fun normalizePreservedExifAttributes(
        sourceAttributes: Map<String, String>,
        fallbackFocalLengthMm: Int? = null,
        fallbackTimestampMillis: Long? = null,
    ): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (tag in PRESERVED_EXIF_TAGS) {
            val value = sourceAttributes[tag]?.trim()
            if (!value.isNullOrEmpty()) {
                result[tag] = value
            }
        }
        if (fallbackTimestampMillis != null && fallbackTimestampMillis > 0L) {
            val dateStr = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(fallbackTimestampMillis))
            if (!result.containsKey(ExifInterface.TAG_DATETIME)) {
                result[ExifInterface.TAG_DATETIME] = dateStr
            }
            if (!result.containsKey(ExifInterface.TAG_DATETIME_ORIGINAL)) {
                result[ExifInterface.TAG_DATETIME_ORIGINAL] = dateStr
            }
            if (!result.containsKey(ExifInterface.TAG_DATETIME_DIGITIZED)) {
                result[ExifInterface.TAG_DATETIME_DIGITIZED] = dateStr
            }
        }
        if (fallbackFocalLengthMm != null && !result.containsKey(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)) {
            result[ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM] = fallbackFocalLengthMm.coerceIn(12, 600).toString()
        }
        result[ExifInterface.TAG_ORIENTATION] = ExifInterface.ORIENTATION_NORMAL.toString()
        return result
    }

    /**
     * 将规范化后的 EXIF 属性集安全写入目标 JPEG。
     */
    fun writeExifAttributes(targetFile: File, attributes: Map<String, String>): Boolean {
        if (!targetFile.exists() || targetFile.length() <= 0L) return false
        return runCatching {
            val outExif = ExifInterface(targetFile.absolutePath)
            for ((tag, value) in attributes) {
                outExif.setAttribute(tag, value)
            }
            outExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            outExif.saveAttributes()
            true
        }.getOrDefault(false)
    }

    /**
     * 从主摄原图无损复制完整摄影/机身/GPS EXIF 至目标合成 JPEG，并将 `TAG_ORIENTATION` 规范化为 `ORIENTATION_NORMAL`。
     */
    fun copyExifMetadata(
        sourceFile: File,
        targetFile: File,
        fallbackFocalLengthMm: Int? = null,
        fallbackTimestampMillis: Long? = null,
    ): Boolean {
        val preserved = readPreservedExifAttributes(sourceFile)
        val normalized = normalizePreservedExifAttributes(
            sourceAttributes = preserved,
            fallbackFocalLengthMm = fallbackFocalLengthMm,
            fallbackTimestampMillis = fallbackTimestampMillis,
        )
        return writeExifAttributes(targetFile, normalized)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val transform = MediaStoreExifAndMigrationIntegrityContract.resolveExifOrientationTransform(orientation)
        if (!transform.needsTransform) return bitmap
        val matrix = Matrix()
        if (transform.rotationDegrees != 0) {
            matrix.postRotate(transform.rotationDegrees.toFloat())
        }
        if (transform.flipHorizontal) {
            matrix.postScale(-1f, 1f)
        }
        if (matrix.isIdentity) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /**
     * 单摄裁剪与双摄合成共享的完整 EXIF 保真标签白名单：
     * 覆盖拍摄时间、光学焦段/光圈/快门/ISO/白平衡、机身镜头型号及 GPS 坐标（若有）。
     */
    val PRESERVED_EXIF_TAGS: List<String> = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
    )

    private fun parseExifDateMillis(exif: ExifInterface): Long? {
        val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            ?: return null
        return runCatching {
            SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(raw.trim())?.time
        }.getOrNull()
    }

    private fun parseExifFocalLengthMm(exif: ExifInterface): Int? {
        val eq35 = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
            .takeIf { it > 0 }
        val rawFocal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
            .takeIf { it.isFinite() && it > 0.0 }
        return MediaStoreExifAndMigrationIntegrityContract.sanitizeImportedFocalLengthMm(
            rawFocalLength35mm = eq35,
            rawFocalLengthMm = rawFocal,
        )
    }
}

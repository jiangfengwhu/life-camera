package com.lifecamera.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import kotlin.math.roundToInt

/**
 * 本地相册单张底片元数据模型。
 */
data class LocalAlbumPhoto(
    val mediaId: Long,
    val contentUri: String,
    val dateTakenMillis: Long,
    val bucketId: String,
    val bucketName: String,
    val width: Int = 0,
    val height: Int = 0,
)

/**
 * 相册目录胶囊筛选桶。
 */
data class LocalAlbumBucket(
    val id: String,
    val displayName: String,
    val count: Int,
    val latestTimestampMillis: Long = 0L,
)

/**
 * 网格缩略图精确目标解码物理像素尺寸（防全分辨率解码卡顿与 OOM）。
 */
data class ThumbnailDecodeSize(
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * 暗房接触印相日期分组（等宽胶片边码日期头 `2026 · 12 · 29` + `N FRAMES`）。
 */
data class ContactSheetDateGroup(
    val dateKey: String,
    val filmEdgeHeader: String,
    val framesLabel: String,
    val photos: List<LocalAlbumPhoto>,
)

/**
 * 第 14 轮暗房相册分桶聚合、排序与高精度缩略图采样尺寸契约（纯 Kotlin，支持 JVM 单元测试）：
 * - 首位恒为「全部底片」，其余真实相册桶按最新拍摄时间/数量稳定降序排列；
 * - 自动按 `mediaId` 去重，过滤空名、纯空白或隐藏系统异常桶（如 `.thumbnails`）；
 * - 按列数、屏宽与 DPI 精确计算物理像素解码尺寸，严格限制长边 `<= 512px` 兼顾清晰度与零 OOM。
 */
object DarkroomBucketContract {
    const val ALL_BUCKET_ID: String = "__ALL__"
    const val ALL_BUCKET_LABEL: String = "全部底片"
    const val MIN_THUMBNAIL_WIDTH_PX: Int = 144
    const val MIN_THUMBNAIL_HEIGHT_PX: Int = 192
    const val MAX_THUMBNAIL_EDGE_PX: Int = 512
    const val DEFAULT_TILE_ASPECT_RATIO: Float = 3f / 4f

    /**
     * 判断是否为合法可展示的真实设备相册桶：
     * - 过滤空 ID、空名称、以 `.` 开头的隐藏缓存目录或包含控制字符的异常名称。
     */
    fun isValidBucket(bucketId: String, bucketName: String): Boolean {
        val trimmedId = bucketId.trim()
        val trimmedName = bucketName.trim()
        if (trimmedId.isEmpty() || trimmedName.isEmpty()) return false
        if (trimmedName.startsWith(".")) return false
        if (trimmedName.any { it.isISOControl() }) return false
        return true
    }

    /**
     * 聚合「全部底片」与设备真实相册分桶：
     * 1. 先按 `mediaId`（无有效 ID 时按 `contentUri`）去重，保证每张底片计数准确；
     * 2. 首位恒为「全部底片」（包含全部去重后的有效底片数及最新时间）；
     * 3. 其余相册桶自动过滤空名或异常桶，按数量降序 → 最新拍摄时间降序 → 桶名称字典序稳定排序。
     */
    fun aggregateBuckets(photos: List<LocalAlbumPhoto>): List<LocalAlbumBucket> {
        val deduped = deduplicatePhotos(photos)
        val latestAll = deduped.maxOfOrNull { it.dateTakenMillis } ?: 0L
        val allBucket = LocalAlbumBucket(
            id = ALL_BUCKET_ID,
            displayName = ALL_BUCKET_LABEL,
            count = deduped.size,
            latestTimestampMillis = latestAll,
        )
        if (deduped.isEmpty()) return listOf(allBucket)

        val grouped = LinkedHashMap<String, MutableList<LocalAlbumPhoto>>()
        for (photo in deduped) {
            val cleanId = photo.bucketId.trim()
            val cleanName = photo.bucketName.trim()
            if (!isValidBucket(cleanId, cleanName)) continue
            grouped.getOrPut(cleanId) { mutableListOf() }.add(photo)
        }

        val realBuckets = grouped.entries.mapNotNull { (bucketId, items) ->
            if (items.isEmpty()) return@mapNotNull null
            val displayName = items
                .firstOrNull { it.bucketName.trim().isNotEmpty() }
                ?.bucketName
                ?.trim()
                ?: return@mapNotNull null
            val latestTs = items.maxOfOrNull { it.dateTakenMillis } ?: 0L
            LocalAlbumBucket(
                id = bucketId,
                displayName = displayName,
                count = items.size,
                latestTimestampMillis = latestTs,
            )
        }.sortedWith(
            compareByDescending<LocalAlbumBucket> { it.count }
                .thenByDescending { it.latestTimestampMillis }
                .thenBy { it.displayName.lowercase(Locale.US) }
                .thenBy { it.id },
        )

        return listOf(allBucket) + realBuckets
    }

    /** 按 `mediaId`（> 0）或 `contentUri` 对相册照片列表稳定去重。 */
    fun deduplicatePhotos(photos: List<LocalAlbumPhoto>): List<LocalAlbumPhoto> {
        if (photos.size <= 1) return photos
        val seenIds = HashSet<Long>(photos.size)
        val seenUris = HashSet<String>(photos.size)
        val result = ArrayList<LocalAlbumPhoto>(photos.size)
        for (photo in photos) {
            val isNew = if (photo.mediaId > 0L) {
                seenIds.add(photo.mediaId)
            } else {
                photo.contentUri.isNotBlank() && seenUris.add(photo.contentUri)
            }
            if (isNew) {
                result.add(photo)
            }
        }
        return result
    }

    /** 按指定相册桶 ID 筛选照片；选「全部底片」或空 ID 时返回去重全量列表。 */
    fun filterPhotosByBucket(photos: List<LocalAlbumPhoto>, bucketId: String): List<LocalAlbumPhoto> {
        val deduped = deduplicatePhotos(photos)
        val trimmed = bucketId.trim()
        if (trimmed.isEmpty() || trimmed == ALL_BUCKET_ID) return deduped
        return deduped.filter { it.bucketId.trim() == trimmed }
    }

    /** 校验当前选中分桶是否仍存在于最新分桶列表；若已失效则安全回退至「全部底片」。 */
    fun resolveActiveBucketId(buckets: List<LocalAlbumBucket>, currentBucketId: String): String {
        if (currentBucketId == ALL_BUCKET_ID) return ALL_BUCKET_ID
        return if (buckets.any { it.id == currentBucketId }) currentBucketId else ALL_BUCKET_ID
    }

    /**
     * 按网格列数、屏幕宽度（dp）与屏幕密度（DPI 倍率）精确计算单张底片缩略图的目标解码物理像素：
     * - 避免全分辨率（如 4000×3000）直接解码造成主线程卡顿与 OOM；
     * - 严格钳位长边不超过 `MAX_THUMBNAIL_EDGE_PX`（512px），同时保证不低于清晰下限（144×192px）。
     */
    fun computeThumbnailDecodeSize(
        screenWidthDp: Float,
        density: Float,
        columnCount: Int,
        horizontalPaddingDp: Float = 12f,
        spacingDp: Float = 3f,
        aspectRatio: Float = DEFAULT_TILE_ASPECT_RATIO,
    ): ThumbnailDecodeSize {
        val safeWidthDp = if (screenWidthDp.isFinite() && screenWidthDp > 0f) screenWidthDp else 360f
        val safeDensity = if (density.isFinite() && density > 0f) density.coerceIn(1f, 5f) else 3f
        val safeCols = columnCount.coerceIn(2, 6)
        val safePaddingDp = horizontalPaddingDp.coerceAtLeast(0f)
        val safeSpacingDp = spacingDp.coerceAtLeast(0f)
        val safeRatio = if (aspectRatio.isFinite() && aspectRatio > 0.1f) aspectRatio else DEFAULT_TILE_ASPECT_RATIO

        val totalChromeDp = safePaddingDp * 2f + safeSpacingDp * (safeCols - 1)
        val tileWidthDp = ((safeWidthDp - totalChromeDp) / safeCols).coerceAtLeast(48f)
        var targetWidthPx = (tileWidthDp * safeDensity).roundToInt()
        var targetHeightPx = (targetWidthPx / safeRatio).roundToInt()

        // 限制最大边 <= 512px，保持纵横比防 OOM
        val maxEdge = maxOf(targetWidthPx, targetHeightPx)
        if (maxEdge > MAX_THUMBNAIL_EDGE_PX) {
            val scale = MAX_THUMBNAIL_EDGE_PX.toFloat() / maxEdge.toFloat()
            targetWidthPx = (targetWidthPx * scale).roundToInt()
            targetHeightPx = (targetHeightPx * scale).roundToInt()
        }

        targetWidthPx = targetWidthPx.coerceIn(MIN_THUMBNAIL_WIDTH_PX, MAX_THUMBNAIL_EDGE_PX)
        targetHeightPx = targetHeightPx.coerceIn(MIN_THUMBNAIL_HEIGHT_PX, MAX_THUMBNAIL_EDGE_PX)
        return ThumbnailDecodeSize(widthPx = targetWidthPx, heightPx = targetHeightPx)
    }
}

/**
 * 暗房接触印相纯逻辑契约（支持 JVM 单测校验）：
 * - 按拍摄/修改时间倒序分组为胶片边码日期头（`yyyy · MM · dd` + `N FRAMES`）；
 * - 按相册桶筛选并构建顶部胶囊列表（首项恒为「全部照片」）；
 * - 通过 `sourceMediaUri` 识别已导入画廊的底片，避免重复导入。
 */
object ContactSheetContract {
    const val BUCKET_ALL_ID: String = DarkroomBucketContract.ALL_BUCKET_ID
    const val BUCKET_ALL_LABEL: String = "全部照片"

    fun formatFilmDateHeader(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else System.currentTimeMillis()
        return SimpleDateFormat("yyyy · MM · dd", Locale.US).format(Date(safeMillis))
    }

    fun formatFramesLabel(count: Int): String {
        val safeCount = count.coerceAtLeast(0)
        return "$safeCount 张"
    }

    fun groupByDate(photos: List<LocalAlbumPhoto>): List<ContactSheetDateGroup> {
        if (photos.isEmpty()) return emptyList()
        val sorted = photos.sortedByDescending { it.dateTakenMillis }
        val grouped = LinkedHashMap<String, MutableList<LocalAlbumPhoto>>()
        for (photo in sorted) {
            val header = formatFilmDateHeader(photo.dateTakenMillis)
            grouped.getOrPut(header) { mutableListOf() }.add(photo)
        }
        return grouped.entries.map { (header, items) ->
            ContactSheetDateGroup(
                dateKey = header,
                filmEdgeHeader = header,
                framesLabel = formatFramesLabel(items.size),
                photos = items,
            )
        }
    }

    fun buildBuckets(photos: List<LocalAlbumPhoto>): List<LocalAlbumBucket> {
        val aggregated = DarkroomBucketContract.aggregateBuckets(photos)
        val first = aggregated.first().copy(displayName = BUCKET_ALL_LABEL)
        return listOf(first) + aggregated.drop(1)
    }

    fun filterByBucket(photos: List<LocalAlbumPhoto>, bucketId: String): List<LocalAlbumPhoto> {
        return DarkroomBucketContract.filterPhotosByBucket(photos, bucketId)
    }

    fun isAlreadyImported(contentUri: String, importedSourceUris: Set<String>): Boolean {
        if (contentUri.isBlank() || importedSourceUris.isEmpty()) return false
        return contentUri in importedSourceUris
    }
}

/**
 * 轻量相册分桶原始媒体行（用于 `BUCKET_ID / BUCKET_DISPLAY_NAME` 聚合与纯 JVM 单测）。
 */
data class BucketMediaRow(
    val mediaId: Long,
    val bucketId: String,
    val bucketName: String,
    val timestampMillis: Long,
)

/**
 * 基于 `ContentResolver` + `MediaStore.Images.Media` 的异步本地相册分页读取仓库。
 * 严格在 `Dispatchers.IO` 后台执行，且 `Cursor` 统一通过 `use {}` 立即释放防止资源泄漏。
 */
object LocalAlbumRepository {

    /**
     * 构造参数化 MediaStore 筛选条件（纯 Kotlin 可测）：
     * - 选「全部照片」或空分桶 ID 时仅过滤 `SIZE > 0`；
     * - 选定具体系统相册桶时追加 `BUCKET_ID = ?` 参数化条件，避免 SQL 拼接风险。
     */
    fun buildPhotosQuerySelection(bucketId: String?): Pair<String, Array<String>?> {
        val trimmed = bucketId?.trim().orEmpty()
        return if (trimmed.isEmpty() || trimmed == DarkroomBucketContract.ALL_BUCKET_ID) {
            "${MediaStore.Images.Media.SIZE} > 0" to null
        } else {
            "${MediaStore.Images.Media.SIZE} > 0 AND ${MediaStore.Images.Media.BUCKET_ID} = ?" to arrayOf(trimmed)
        }
    }

    /**
     * 将轻量媒体行聚合为「全部照片」+ 各真实系统相册分桶（纯 Kotlin 可测）：
     * - 按 `mediaId` 去重，过滤空名/隐藏目录（如 `.thumbnails`）与控制字符；
     * - 首项恒为「全部照片」（`DarkroomBucketContract.ALL_BUCKET_ID`）；
     * - 其余分桶按照片数降序 → 最新拍摄时间降序 → 名称字典序稳定排序。
     */
    fun aggregateBucketSummaries(rows: List<BucketMediaRow>): List<LocalAlbumBucket> {
        val seenIds = HashSet<Long>(rows.size)
        var totalCount = 0
        var latestAll = 0L
        val counts = LinkedHashMap<String, Int>()
        val displayNames = HashMap<String, String>()
        val latestByBucket = HashMap<String, Long>()

        for (row in rows) {
            if (row.mediaId > 0L && !seenIds.add(row.mediaId)) continue
            totalCount++
            if (row.timestampMillis > latestAll) {
                latestAll = row.timestampMillis
            }
            val cleanId = row.bucketId.trim()
            val cleanName = row.bucketName.trim()
            if (!DarkroomBucketContract.isValidBucket(cleanId, cleanName)) continue
            counts[cleanId] = (counts[cleanId] ?: 0) + 1
            if (cleanId !in displayNames) {
                displayNames[cleanId] = cleanName
            }
            val prevTs = latestByBucket[cleanId] ?: 0L
            if (row.timestampMillis > prevTs) {
                latestByBucket[cleanId] = row.timestampMillis
            }
        }

        val allBucket = LocalAlbumBucket(
            id = DarkroomBucketContract.ALL_BUCKET_ID,
            displayName = ContactSheetContract.BUCKET_ALL_LABEL,
            count = totalCount,
            latestTimestampMillis = latestAll,
        )
        if (counts.isEmpty()) return listOf(allBucket)

        val realBuckets = counts.entries.mapNotNull { (bucketId, count) ->
            val name = displayNames[bucketId] ?: return@mapNotNull null
            LocalAlbumBucket(
                id = bucketId,
                displayName = name,
                count = count,
                latestTimestampMillis = latestByBucket[bucketId] ?: 0L,
            )
        }.sortedWith(
            compareByDescending<LocalAlbumBucket> { it.count }
                .thenByDescending { it.latestTimestampMillis }
                .thenBy { it.displayName.lowercase(Locale.US) }
                .thenBy { it.id },
        )

        return listOf(allBucket) + realBuckets
    }

    /**
     * 轻量查询系统相册分桶（仅投影 `_ID / BUCKET_ID / BUCKET_DISPLAY_NAME / DATE_TAKEN / DATE_MODIFIED`），
     * 返回以「全部照片」为首的完整分桶列表，供 Pico 内嵌相册顶栏快速筛选。
     */
    suspend fun loadAlbumBuckets(context: Context): List<LocalAlbumBucket> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
        )
        val selection = "${MediaStore.Images.Media.SIZE} > 0"
        val sortOrder = "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_MODIFIED} DESC"
        val rows = ArrayList<BucketMediaRow>(256)

        runSuspendCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val takenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)

                if (!cursor.moveToFirst()) return@use
                do {
                    coroutineContext.ensureActive()
                    val mediaId = cursor.getLong(idCol)
                    val bucketId = cursor.getString(bucketIdCol).orEmpty().trim()
                    val bucketName = cursor.getString(bucketNameCol).orEmpty().trim()
                    val dateTaken = cursor.getLong(takenCol)
                    val dateModifiedSec = cursor.getLong(modifiedCol)
                    val timestampMillis = when {
                        dateTaken > 0L -> dateTaken
                        dateModifiedSec > 0L -> dateModifiedSec * 1000L
                        else -> 0L
                    }
                    rows.add(
                        BucketMediaRow(
                            mediaId = mediaId,
                            bucketId = bucketId,
                            bucketName = bucketName,
                            timestampMillis = timestampMillis,
                        ),
                    )
                } while (cursor.moveToNext())
            }
        }
        aggregateBucketSummaries(rows)
    }

    suspend fun loadPhotosPage(
        context: Context,
        offset: Int = 0,
        limit: Int = 180,
        bucketId: String? = null,
    ): List<LocalAlbumPhoto> = withContext(Dispatchers.IO) {
        val safeOffset = offset.coerceAtLeast(0)
        val safeLimit = limit.coerceIn(1, 500)
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
        )
        val (selection, selectionArgs) = buildPhotosQuerySelection(bucketId)
        val sortOrder = "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_MODIFIED} DESC"
        val results = ArrayList<LocalAlbumPhoto>(safeLimit.coerceAtMost(256))

        runSuspendCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val takenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)

                if (safeOffset > 0 && !cursor.moveToPosition(safeOffset)) {
                    return@use
                }
                if (safeOffset == 0 && !cursor.moveToFirst()) {
                    return@use
                }

                var loaded = 0
                do {
                    coroutineContext.ensureActive()
                    val mediaId = cursor.getLong(idCol)
                    val dateTaken = cursor.getLong(takenCol)
                    val dateModifiedSec = cursor.getLong(modifiedCol)
                    val timestampMillis = when {
                        dateTaken > 0L -> dateTaken
                        dateModifiedSec > 0L -> dateModifiedSec * 1000L
                        else -> System.currentTimeMillis()
                    }
                    val bucketId = cursor.getString(bucketIdCol).orEmpty().trim()
                    val bucketName = cursor.getString(bucketNameCol).orEmpty().trim()
                    val width = cursor.getInt(widthCol)
                    val height = cursor.getInt(heightCol)
                    val contentUri: Uri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        mediaId,
                    )
                    results.add(
                        LocalAlbumPhoto(
                            mediaId = mediaId,
                            contentUri = contentUri.toString(),
                            dateTakenMillis = timestampMillis,
                            bucketId = bucketId,
                            bucketName = bucketName,
                            width = width,
                            height = height,
                        ),
                    )
                    loaded++
                } while (loaded < safeLimit && cursor.moveToNext())
            }
        }
        results
    }
}

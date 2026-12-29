package com.lifecamera.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
 * 暗房接触印相纯逻辑契约（支持 JVM 单测校验）：
 * - 按拍摄/修改时间倒序分组为胶片边码日期头（`yyyy · MM · dd` + `N FRAMES`）；
 * - 按相册桶筛选并构建顶部胶囊列表（首项恒为「全部照片」）；
 * - 通过 `sourceMediaUri` 识别已导入画廊的底片，避免重复导入。
 */
object ContactSheetContract {
    const val BUCKET_ALL_ID: String = "__ALL__"
    const val BUCKET_ALL_LABEL: String = "全部照片"

    fun formatFilmDateHeader(timestampMillis: Long): String {
        val safeMillis = if (timestampMillis > 0L) timestampMillis else System.currentTimeMillis()
        return SimpleDateFormat("yyyy · MM · dd", Locale.US).format(Date(safeMillis))
    }

    fun formatFramesLabel(count: Int): String {
        val safeCount = count.coerceAtLeast(0)
        return if (safeCount == 1) "1 FRAME" else "$safeCount FRAMES"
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
        val allBucket = LocalAlbumBucket(
            id = BUCKET_ALL_ID,
            displayName = BUCKET_ALL_LABEL,
            count = photos.size,
        )
        if (photos.isEmpty()) return listOf(allBucket)
        val byBucket = photos
            .groupBy { it.bucketId.ifBlank { "other" } }
            .map { (bucketId, items) ->
                val label = items.firstOrNull()?.bucketName?.takeIf { it.isNotBlank() } ?: "相册"
                LocalAlbumBucket(id = bucketId, displayName = label, count = items.size)
            }
            .sortedByDescending { it.count }
        return listOf(allBucket) + byBucket
    }

    fun filterByBucket(photos: List<LocalAlbumPhoto>, bucketId: String): List<LocalAlbumPhoto> {
        if (bucketId == BUCKET_ALL_ID || bucketId.isBlank()) return photos
        return photos.filter { it.bucketId == bucketId }
    }

    fun isAlreadyImported(contentUri: String, importedSourceUris: Set<String>): Boolean {
        if (contentUri.isBlank() || importedSourceUris.isEmpty()) return false
        return contentUri in importedSourceUris
    }
}

/**
 * 基于 `ContentResolver` + `MediaStore.Images.Media` 的异步本地相册分页读取仓库。
 */
object LocalAlbumRepository {

    suspend fun loadPhotosPage(
        context: Context,
        offset: Int = 0,
        limit: Int = 180,
    ): List<LocalAlbumPhoto> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_MODIFIED} DESC"
        val results = mutableListOf<LocalAlbumPhoto>()

        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val takenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)

                if (offset > 0 && !cursor.moveToPosition(offset)) {
                    return@use
                }
                if (offset == 0 && !cursor.moveToFirst()) {
                    return@use
                }

                var loaded = 0
                do {
                    val mediaId = cursor.getLong(idCol)
                    val dateTaken = cursor.getLong(takenCol)
                    val dateModifiedSec = cursor.getLong(modifiedCol)
                    val timestampMillis = when {
                        dateTaken > 0L -> dateTaken
                        dateModifiedSec > 0L -> dateModifiedSec * 1000L
                        else -> System.currentTimeMillis()
                    }
                    val bucketId = cursor.getString(bucketIdCol).orEmpty()
                    val bucketName = cursor.getString(bucketNameCol).orEmpty().ifBlank { "相册" }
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
                } while (loaded < limit && cursor.moveToNext())
            }
        }
        results
    }
}

package com.lifecamera.app.data

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 从导入照片中提取的 EXIF 拍摄时间与等效焦段钢印元数据。
 */
data class ImportedPhotoMeta(
    val timestampMillis: Long,
    val stampText: String,
    val focalLengthMm: Int,
)

/**
 * Copies captured or picked photos into app-private storage so records remain valid offline.
 */
object PhotoStorage {

    fun photosDir(context: Context): File {
        val dir = File(context.filesDir, "photos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun createCaptureFile(context: Context): File {
        return File(photosDir(context), "shot_${UUID.randomUUID()}.jpg")
    }

    fun copyFromUri(context: Context, uri: Uri): File? {
        return runCatching {
            val target = File(photosDir(context), "pick_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (target.length() > 0L) target else null
        }.getOrNull()
    }

    /**
     * 提取已导入本地照片的真实 EXIF 拍摄时间与 35mm 等效焦段，缺失时优雅回退至 fallbackTimestampMillis 与 35MM。
     */
    fun extractImportedMeta(file: File, fallbackTimestampMillis: Long = System.currentTimeMillis()): ImportedPhotoMeta {
        val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
        val parsedMillis = exif?.let { parseExifDateMillis(it) } ?: fallbackTimestampMillis
        val focalMm = exif?.let { parseExifFocalLengthMm(it) } ?: 35
        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(parsedMillis))
        val stamp = "$dateStr · ${focalMm}MM"
        return ImportedPhotoMeta(
            timestampMillis = parsedMillis,
            stampText = stamp,
            focalLengthMm = focalMm,
        )
    }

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
        if (eq35 in 10..600) return eq35
        val rawFocal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
        if (rawFocal > 1.0 && rawFocal <= 600.0) {
            return rawFocal.roundToInt().coerceIn(12, 600)
        }
        return null
    }
}

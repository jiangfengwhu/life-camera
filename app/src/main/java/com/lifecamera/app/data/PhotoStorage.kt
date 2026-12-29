package com.lifecamera.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.lifecamera.app.camera.ViewfinderAspectContract
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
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

    /**
     * 将拍摄落盘的原图按 EXIF 旋转角旋正并精确中心裁剪至 [targetAspectRatio]（与 `PreviewView.ScaleType.FILL_CENTER` 几何 100% 一致），
     * 以 JPEG 95 高质量回写至 [file]，写回 `ORIENTATION_NORMAL` 并无损保留原始拍摄时间、焦段与机身 EXIF 标签。
     */
    fun cropCapturedPhotoToAspectRatio(
        file: File,
        targetAspectRatio: Float,
    ): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        val safeRatio = targetAspectRatio.coerceAtLeast(0.01f)
        return runCatching {
            val originalExif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
            val orientation = originalExif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            ) ?: ExifInterface.ORIENTATION_NORMAL
            val preservedTags = PRESERVED_EXIF_TAGS.mapNotNull { tag ->
                originalExif?.getAttribute(tag)?.let { value -> tag to value }
            }

            val decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 },
            ) ?: return false

            val upright = applyExifOrientation(decoded, orientation)
            if (upright !== decoded) {
                decoded.recycle()
            }

            val currentRatio = upright.width.toFloat() / upright.height.coerceAtLeast(1).toFloat()
            val needsCrop = abs(currentRatio - safeRatio) > 0.002f
            val needsRotationFix = orientation != ExifInterface.ORIENTATION_NORMAL &&
                orientation != ExifInterface.ORIENTATION_UNDEFINED

            if (!needsCrop && !needsRotationFix) {
                upright.recycle()
                return true
            }

            val cropRect = ViewfinderAspectContract.computeCenterCropRect(
                srcWidth = upright.width,
                srcHeight = upright.height,
                targetAspectRatio = safeRatio,
            )
            val cropped = if (cropRect.left == 0 &&
                cropRect.top == 0 &&
                cropRect.width == upright.width &&
                cropRect.height == upright.height
            ) {
                upright
            } else {
                Bitmap.createBitmap(
                    upright,
                    cropRect.left,
                    cropRect.top,
                    cropRect.width,
                    cropRect.height,
                ).also {
                    if (it !== upright) upright.recycle()
                }
            }

            val tempFile = File(file.parentFile ?: file.absoluteFile.parentFile, "${file.name}.crop.tmp")
            val compressed = try {
                tempFile.outputStream().use { out ->
                    cropped.compress(Bitmap.CompressFormat.JPEG, 95, out)
                }
            } finally {
                cropped.recycle()
            }

            if (!compressed || !tempFile.exists() || tempFile.length() <= 0L) {
                runCatching { tempFile.delete() }
                return false
            }

            runCatching {
                val outExif = ExifInterface(tempFile.absolutePath)
                for ((tag, value) in preservedTags) {
                    outExif.setAttribute(tag, value)
                }
                outExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                outExif.saveAttributes()
            }

            if (!tempFile.renameTo(file)) {
                tempFile.copyTo(file, overwrite = true)
                runCatching { tempFile.delete() }
            }
            file.exists() && file.length() > 0L
        }.getOrDefault(false)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        if (matrix.isIdentity) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private val PRESERVED_EXIF_TAGS: List<String> = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_WHITE_BALANCE,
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
        if (eq35 in 10..600) return eq35
        val rawFocal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
        if (rawFocal > 1.0 && rawFocal <= 600.0) {
            return rawFocal.roundToInt().coerceIn(12, 600)
        }
        return null
    }
}

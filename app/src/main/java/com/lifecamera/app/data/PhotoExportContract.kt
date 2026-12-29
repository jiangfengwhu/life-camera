package com.lifecamera.app.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 照片导出至系统相册与安全系统分享的状态模型。
 */
sealed interface PhotoExportOutcome {
    /** 已无损原子写入系统相册 */
    data class SavedToGallery(
        val displayName: String,
        val relativePath: String,
        val mediaUri: String,
    ) : PhotoExportOutcome

    /** 已生成 FileProvider 安全分享 content:// URI */
    data class ShareReady(
        val displayName: String,
        val contentUri: String,
        val mimeType: String = PhotoExportContract.ExportMimeType,
    ) : PhotoExportOutcome

    /** 导出或分享准备失败 */
    data class Failed(
        val reason: String,
        val userMessage: String,
    ) : PhotoExportOutcome
}

/**
 * 纯 Kotlin 可单测高保真 EXIF 系统相册导出与安全分享契约。
 */
object PhotoExportContract {

    /** 系统相册导出相对目录（Pictures/人生相机） */
    const val ExportRelativePath: String = "Pictures/人生相机"

    /** 导出与分享统一 JPEG MIME 类型 */
    const val ExportMimeType: String = "image/jpeg"

    /** 受控外部分享缓存子目录（位于 cacheDir/shared_photos） */
    const val SHARED_PHOTOS_CACHE_DIR: String = "shared_photos"

    private const val DISPLAY_NAME_PREFIX = "LifeCamera"
    private const val DISPLAY_NAME_EXT = ".jpg"
    private const val DEFAULT_SHORT_ID = "shot"
    private const val SHORT_ID_MAX_LEN = 8

    /**
     * 生成安全洁净的系统相册导出文件名：`LifeCamera_yyyyMMdd_HHmmss_<shortId>.jpg`。
     * 严格过滤 `..`、`/`、`\`、控制字符及非安全符号，彻底防御路径穿越注入。
     */
    fun buildExportDisplayName(
        recordId: String,
        capturedAtMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val safeMillis = if (capturedAtMillis > 0L) capturedAtMillis else 0L
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply {
            this.timeZone = timeZone
        }
        val dateStamp = formatter.format(Date(safeMillis))
        val safeShortId = sanitizeShortId(recordId)
        return "${DISPLAY_NAME_PREFIX}_${dateStamp}_${safeShortId}$DISPLAY_NAME_EXT"
    }

    /**
     * 清洗记录 ID：剔除路径穿越序列（`..`）、目录分隔符（`/`、`\`）、控制字符及非字母数字字符，
     * 截取前 8 位作为洁净短标识；若结果为空则回退至 `shot`。
     */
    fun sanitizeShortId(rawId: String): String {
        if (rawId.isBlank()) return DEFAULT_SHORT_ID
        val cleaned = buildString(SHORT_ID_MAX_LEN) {
            for (ch in rawId) {
                if (length >= SHORT_ID_MAX_LEN) break
                val isAsciiAlphaNum = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9')
                if (isAsciiAlphaNum) {
                    append(ch)
                }
            }
        }
        return cleaned.ifEmpty { DEFAULT_SHORT_ID }
    }
}

package com.lifecamera.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 「像诉」照片留声磁带私有存储仓库：
 * - 按照片 `photoId` 持久化至应用私有目录 `<filesDir>/voice_memos/memo_<safeId>.m4a`；
 * - 录制过程写入 `.tmp` 临时文件，正常结束录制后原子替换正式文件，防止中断/重录损坏已有留声；
 * - 严格清洗 `photoId` 防御路径穿越；随照片删除自动清理，绝不遗留孤儿音频文件。
 */
object VoiceMemoStorage {

    const val VOICE_MEMOS_DIR_NAME: String = "voice_memos"
    private const val FILE_PREFIX: String = "memo_"
    private const val FILE_EXTENSION: String = ".m4a"
    private const val TEMP_SUFFIX: String = ".tmp"

    private val SAFE_ID_REGEX = Regex("[^A-Za-z0-9._-]")

    /** 将任意 `photoId` 清洗为安全文件名片段，严防路径穿越。 */
    fun sanitizePhotoId(photoId: String): String {
        val cleaned = photoId.trim().replace(SAFE_ID_REGEX, "_")
        return cleaned.ifBlank { "unknown" }.take(96)
    }

    fun voiceMemosDirectory(context: Context): File =
        File(context.applicationContext.filesDir, VOICE_MEMOS_DIR_NAME)

    fun voiceMemoFile(baseDir: File, photoId: String): File =
        File(baseDir, "$FILE_PREFIX${sanitizePhotoId(photoId)}$FILE_EXTENSION")

    fun voiceMemoFile(context: Context, photoId: String): File =
        voiceMemoFile(voiceMemosDirectory(context), photoId)

    fun tempRecordingFile(baseDir: File, photoId: String): File =
        File(baseDir, "$FILE_PREFIX${sanitizePhotoId(photoId)}$FILE_EXTENSION$TEMP_SUFFIX")

    fun tempRecordingFile(context: Context, photoId: String): File =
        tempRecordingFile(voiceMemosDirectory(context), photoId)

    /** 同步检查指定照片是否已有有效（非空）留声磁带文件。 */
    fun hasVoiceMemoSync(baseDir: File, photoId: String): Boolean {
        val file = voiceMemoFile(baseDir, photoId)
        return file.isFile && file.length() > 0L
    }

    fun hasVoiceMemoSync(context: Context, photoId: String): Boolean =
        hasVoiceMemoSync(voiceMemosDirectory(context), photoId)

    /** 将录制完成的临时音频文件原子提交为该照片的正式留声文件。 */
    fun commitTempRecordingSync(baseDir: File, photoId: String): File? {
        val temp = tempRecordingFile(baseDir, photoId)
        if (!temp.isFile || temp.length() <= 0L) {
            runCatching { temp.delete() }
            return null
        }
        val target = voiceMemoFile(baseDir, photoId)
        if (target.exists()) {
            runCatching { target.delete() }
        }
        val renamed = runCatching { temp.renameTo(target) }.getOrDefault(false)
        if (renamed && target.isFile && target.length() > 0L) {
            return target
        }
        return runCatching {
            temp.copyTo(target, overwrite = true)
            temp.delete()
            target.takeIf { it.isFile && it.length() > 0L }
        }.getOrNull()
    }

    fun commitTempRecordingSync(context: Context, photoId: String): File? =
        commitTempRecordingSync(voiceMemosDirectory(context), photoId)

    /** 清理录制取消或异常中断留下的临时文件。 */
    fun discardTempRecordingSync(baseDir: File, photoId: String) {
        val temp = tempRecordingFile(baseDir, photoId)
        if (temp.exists()) {
            runCatching { temp.delete() }
        }
    }

    fun discardTempRecordingSync(context: Context, photoId: String) =
        discardTempRecordingSync(voiceMemosDirectory(context), photoId)

    /** 同步删除指定照片关联的正式留声与临时音频文件（用于重录清空或照片删除自动清理）。 */
    fun deleteVoiceMemoSync(baseDir: File, photoId: String): Boolean {
        discardTempRecordingSync(baseDir, photoId)
        val file = voiceMemoFile(baseDir, photoId)
        if (!file.exists()) return false
        return runCatching { file.delete() }.getOrDefault(false)
    }

    fun deleteVoiceMemoSync(context: Context, photoId: String): Boolean =
        deleteVoiceMemoSync(voiceMemosDirectory(context), photoId)

    /** 异步在 IO 线程读取留声磁带真实时长（毫秒）；不存在或损坏时安全返回 0L。 */
    suspend fun readVoiceMemoDurationMs(context: Context, photoId: String): Long =
        withContext(Dispatchers.IO) {
            val file = voiceMemoFile(context, photoId)
            if (!file.isFile || file.length() <= 0L) return@withContext 0L
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L)
                    ?: 0L
            } catch (_: Throwable) {
                0L
            } finally {
                runCatching { retriever.release() }
            }
        }

    suspend fun deleteVoiceMemo(context: Context, photoId: String): Boolean =
        withContext(Dispatchers.IO) {
            deleteVoiceMemoSync(context, photoId)
        }
}

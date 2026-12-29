package com.lifecamera.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class MemoryRecord(
    val id: String,
    val photoPath: String,
    val note: String,
    val location: String,
    val timestampMillis: Long,
    val stampText: String = "",
    /** 展品题名（向后兼容默认空字符串） */
    val title: String = "",
    /** 展品详情页图文版式："HORIZONTAL"（画册横排）或 "VERTICAL"（杂志竖排卡片） */
    val editorialLayout: String = EDITORIAL_LAYOUT_HORIZONTAL,
    /** 画框与卡纸氛围色偏好："CREAM_OAK" / "PURE_MINIMAL" / "MINT_SALT"（空串时按默认规则匹配） */
    val matTheme: String = "",
    /** 3D 实体画框 PBR 材质偏好："WALNUT" / "MATTE_EBONY" / "BRUSHED_BRONZE"（向后兼容默认空串） */
    val frameStyle: String = "",
    /** 后台 decision 模型 7 级稀有度摄影评分结果（老照片兼容默认为 null，按需后台静默补评） */
    val rating: PhotoRating? = null,
    /** 相册导入来源 MediaStore URI，用于在接触印相网格标记已导入底片防重复 */
    val sourceMediaUri: String? = null,
) {
    companion object {
        const val EDITORIAL_LAYOUT_HORIZONTAL = "HORIZONTAL"
        const val EDITORIAL_LAYOUT_VERTICAL = "VERTICAL"
        const val MAT_THEME_CREAM_OAK = "CREAM_OAK"
        const val MAT_THEME_PURE_MINIMAL = "PURE_MINIMAL"
        const val MAT_THEME_MINT_SALT = "MINT_SALT"
        const val FRAME_STYLE_WALNUT = "WALNUT"
        const val FRAME_STYLE_MATTE_EBONY = "MATTE_EBONY"
        const val FRAME_STYLE_BRUSHED_BRONZE = "BRUSHED_BRONZE"
    }
}

@Serializable
data class AppSettings(
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val gyroEnabled: Boolean = true,
)

@Serializable
data class PersistedStore(
    val memories: List<MemoryRecord> = emptyList(),
    val settings: AppSettings = AppSettings(),
)

/**
 * 本地持久化仓库：保存用户实拍与相册导入作品、后台 7 级稀有度评分结果与极简设置。
 * 严格遵循零内置样片原则，初始展厅完全为空。
 */
class MemoryRepository(
    private val prefs: SharedPreferences,
    private val photosDir: File? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): PersistedStore {
        val raw = prefs.getString(KEY_STORE, null) ?: return PersistedStore()
        return runCatching { json.decodeFromString<PersistedStore>(raw) }
            .getOrDefault(PersistedStore())
    }

    fun save(store: PersistedStore) {
        prefs.edit().putString(KEY_STORE, json.encodeToString(store)).apply()
    }

    fun addMemory(record: MemoryRecord): PersistedStore {
        val current = load()
        val updatedMemories = listOf(record) + current.memories.filterNot { it.id == record.id }
        val next = current.copy(memories = updatedMemories)
        save(next)
        return next
    }

    /**
     * 更新已有照片的名字、小心情、胶片日期或横/竖排版偏好，并即时持久化到磁盘。
     */
    fun updateMemory(updated: MemoryRecord): PersistedStore {
        val current = load()
        val exists = current.memories.any { it.id == updated.id }
        val updatedMemories = if (exists) {
            current.memories.map { existing ->
                if (existing.id == updated.id) updated else existing
            }
        } else {
            current.memories
        }
        val next = current.copy(memories = updatedMemories)
        save(next)
        return next
    }

    /**
     * 实时切换并持久化单张展品的 3D 实体画框 PBR 材质与对应卡纸氛围色。
     */
    fun updateFrameStyle(memoryId: String, frameStyle: String, matTheme: String): PersistedStore {
        val current = load()
        if (current.memories.none { it.id == memoryId }) return current
        val updatedMemories = current.memories.map { existing ->
            if (existing.id == memoryId) {
                existing.copy(frameStyle = frameStyle, matTheme = matTheme)
            } else {
                existing
            }
        }
        val next = current.copy(memories = updatedMemories)
        save(next)
        return next
    }

    /**
     * 后台静默评分完成后，将 7 级稀有度与四维评分结果写入对应照片记录。
     */
    fun updateRating(memoryId: String, rating: PhotoRating): PersistedStore {
        val current = load()
        if (current.memories.none { it.id == memoryId }) return current
        val updatedMemories = current.memories.map { existing ->
            if (existing.id == memoryId) existing.copy(rating = rating) else existing
        }
        val next = current.copy(memories = updatedMemories)
        save(next)
        return next
    }

    /**
     * 移除单张照片记录并清理其私有图片文件。
     */
    fun deleteMemory(memoryId: String): PersistedStore {
        val current = load()
        val target = current.memories.firstOrNull { it.id == memoryId } ?: return current
        if (target.photoPath.isNotBlank()) {
            runCatching { File(target.photoPath).takeIf { it.isFile }?.delete() }
        }
        val updatedMemories = current.memories.filterNot { it.id == memoryId }
        val next = current.copy(memories = updatedMemories)
        save(next)
        return next
    }

    fun updateSettings(settings: AppSettings): PersistedStore {
        val next = load().copy(settings = settings)
        save(next)
        return next
    }

    fun clearAllRecords(): PersistedStore {
        val current = load()
        current.memories.forEach { record ->
            val path = record.photoPath
            if (path.isNotBlank()) {
                runCatching { File(path).takeIf { it.isFile }?.delete() }
            }
        }
        photosDir?.listFiles()?.forEach { file ->
            if (file.isFile) {
                runCatching { file.delete() }
            }
        }
        val next = current.copy(memories = emptyList())
        save(next)
        return next
    }

    companion object {
        private const val PREFS_NAME = "life_camera_store_v1"
        private const val KEY_STORE = "persisted_store_json"

        fun create(context: Context): MemoryRepository {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return MemoryRepository(prefs, PhotoStorage.photosDir(appCtx))
        }
    }
}

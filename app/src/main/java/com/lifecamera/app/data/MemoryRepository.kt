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
    /** 关联的场景徽章 ID；未命中任何预设场景时为 null（纯摄影展品） */
    val badgeId: String? = null,
    val stampText: String = "",
    /** 展品题名（向后兼容默认空字符串） */
    val title: String = "",
    /** 展品详情页图文版式："HORIZONTAL"（日韩画册横排）或 "VERTICAL"（杂志竖排卡片） */
    val editorialLayout: String = EDITORIAL_LAYOUT_HORIZONTAL,
    /** 画框与卡纸氛围色偏好："CREAM_OAK" / "PURE_MINIMAL" / "MINT_SALT"（空串时按默认规则匹配） */
    val matTheme: String = "",
) {
    companion object {
        const val EDITORIAL_LAYOUT_HORIZONTAL = "HORIZONTAL"
        const val EDITORIAL_LAYOUT_VERTICAL = "VERTICAL"
        const val MAT_THEME_CREAM_OAK = "CREAM_OAK"
        const val MAT_THEME_PURE_MINIMAL = "PURE_MINIMAL"
        const val MAT_THEME_MINT_SALT = "MINT_SALT"
    }
}

@Serializable
data class UnlockedBadge(
    val badgeId: String,
    val unlockedAtMillis: Long,
    val memoryId: String,
)

@Serializable
data class AppSettings(
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val gyroEnabled: Boolean = true,
)

@Serializable
data class PersistedStore(
    val memories: List<MemoryRecord> = emptyList(),
    val unlockedBadges: List<UnlockedBadge> = emptyList(),
    val settings: AppSettings = AppSettings(),
)

/**
 * 本地持久化仓库：保存用户实拍展品、已收集徽章与极简设置。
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
        val badgeId = record.badgeId?.takeIf { it.isNotBlank() }
        val updatedBadges = if (badgeId == null || current.unlockedBadges.any { it.badgeId == badgeId }) {
            current.unlockedBadges
        } else {
            listOf(
                UnlockedBadge(
                    badgeId = badgeId,
                    unlockedAtMillis = record.timestampMillis,
                    memoryId = record.id,
                )
            ) + current.unlockedBadges
        }
        val next = current.copy(memories = updatedMemories, unlockedBadges = updatedBadges)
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
     * 为已立即挂墙显影的照片异步关联识别出的场景徽章，并在首次解锁时记录到已收集徽章列表。
     */
    fun attachBadge(memoryId: String, badgeId: String, unlockedAtMillis: Long): PersistedStore {
        val cleanBadgeId = badgeId.trim()
        if (cleanBadgeId.isEmpty()) return load()
        val current = load()
        val updatedMemories = current.memories.map { existing ->
            if (existing.id == memoryId) existing.copy(badgeId = cleanBadgeId) else existing
        }
        val updatedBadges = if (current.unlockedBadges.any { it.badgeId == cleanBadgeId }) {
            current.unlockedBadges
        } else {
            listOf(
                UnlockedBadge(
                    badgeId = cleanBadgeId,
                    unlockedAtMillis = unlockedAtMillis,
                    memoryId = memoryId,
                )
            ) + current.unlockedBadges
        }
        val next = current.copy(memories = updatedMemories, unlockedBadges = updatedBadges)
        save(next)
        return next
    }

    /**
     * 移除单张照片记录并清理其私有图片文件（保留已收集的场景徽章）。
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
        // 清理已保存记录关联的照片文件
        current.memories.forEach { record ->
            val path = record.photoPath
            if (path.isNotBlank()) {
                runCatching { File(path).takeIf { it.isFile }?.delete() }
            }
        }
        // 同步清理应用私有照片目录中的孤儿文件，防止磁盘膨胀
        photosDir?.listFiles()?.forEach { file ->
            if (file.isFile) {
                runCatching { file.delete() }
            }
        }
        val next = current.copy(memories = emptyList(), unlockedBadges = emptyList())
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

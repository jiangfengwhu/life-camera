package com.lifecamera.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
    /** 展品详情页图文版式："HORIZONTAL"（典藏画册横排）或 "VERTICAL"（东方卷轴竖排题跋） */
    val editorialLayout: String = EDITORIAL_LAYOUT_HORIZONTAL,
) {
    companion object {
        const val EDITORIAL_LAYOUT_HORIZONTAL = "HORIZONTAL"
        const val EDITORIAL_LAYOUT_VERTICAL = "VERTICAL"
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
     * 更新已有展品的题名、手记、落款或横/竖排版偏好，并即时持久化到磁盘。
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

    fun updateSettings(settings: AppSettings): PersistedStore {
        val next = load().copy(settings = settings)
        save(next)
        return next
    }

    fun clearAllRecords(): PersistedStore {
        val current = load()
        val next = current.copy(memories = emptyList(), unlockedBadges = emptyList())
        save(next)
        return next
    }

    companion object {
        private const val PREFS_NAME = "life_camera_store_v1"
        private const val KEY_STORE = "persisted_store_json"

        fun create(context: Context): MemoryRepository {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return MemoryRepository(prefs)
        }
    }
}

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
    val badgeId: String,
    val stampText: String = "",
)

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
 * Local persistence for captured memories, unlocked medallions, and minimal settings.
 * Starts strictly empty with zero built-in sample photos.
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
        val updatedBadges = if (current.unlockedBadges.any { it.badgeId == record.badgeId }) {
            current.unlockedBadges
        } else {
            listOf(
                UnlockedBadge(
                    badgeId = record.badgeId,
                    unlockedAtMillis = record.timestampMillis,
                    memoryId = record.id,
                )
            ) + current.unlockedBadges
        }
        val next = current.copy(memories = updatedMemories, unlockedBadges = updatedBadges)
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

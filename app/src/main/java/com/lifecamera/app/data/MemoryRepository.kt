package com.lifecamera.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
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
 * - 生产环境通过 [PhotoPersistenceContract] 采用「.tmp + fd.sync() + 滚动 .bak + 原子替换」两阶段提交，
 *   并在读取时自动断电损坏自愈与清理缺失/0 字节孤儿照片条目；
 * - 100% 向后兼容旧版 SharedPreferences 数据自动迁移与所有历史字段（frameStyle、评分、标题、随笔等）；
 * - 严格遵循零内置样片原则，初始展厅完全为空。
 */
class MemoryRepository(
    private val prefs: SharedPreferences,
    private val photosDir: File? = null,
    private val storeFile: File? = null,
    private val backupFile: File? = null,
    private val pruneInvalidRecordsOnLoad: Boolean = storeFile != null,
) {
    private val ioLock = Any()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 最近一次读取的自愈诊断信息（正常读取主文件时为 null） */
    @Volatile
    var lastRecoveryDiagnostic: String? = null
        private set

    private fun resolvedBackupFile(primary: File): File =
        backupFile ?: File(primary.absoluteFile.parentFile, "${primary.name}.bak")

    private fun isValidPersistedStoreJson(raw: String): Boolean =
        runCatching { json.decodeFromString<PersistedStore>(raw) }.isSuccess

    fun load(): PersistedStore = synchronized(ioLock) {
        val primary = storeFile
        if (primary != null) {
            val backup = resolvedBackupFile(primary)
            val hasFileStore = (primary.exists() && primary.length() > 0L) ||
                (backup.exists() && backup.length() > 0L)

            val loadedStore = if (!hasFileStore) {
                // 老版本升级无感迁移旧版 SharedPreferences 索引至原子双备份文件
                val legacyRaw = prefs.getString(KEY_STORE, null)
                if (!legacyRaw.isNullOrBlank()) {
                    val migrated = runCatching { json.decodeFromString<PersistedStore>(legacyRaw) }.getOrNull()
                    if (migrated != null) {
                        lastRecoveryDiagnostic = "已将旧版索引无缝迁移至原子双备份文件"
                        val cleanedMigrated = maybePruneStore(migrated)
                        saveInternal(cleanedMigrated)
                        return@synchronized cleanedMigrated
                    }
                }
                lastRecoveryDiagnostic = null
                PersistedStore()
            } else {
                val readResult = PhotoPersistenceContract.readWithBackupFallback(
                    primaryFile = primary,
                    backupFile = backup,
                    parse = { raw -> json.decodeFromString<PersistedStore>(raw) },
                    fallbackValue = { PersistedStore() },
                )
                lastRecoveryDiagnostic = readResult.diagnostic
                readResult.value
            }

            val cleaned = maybePruneStore(loadedStore)
            if (cleaned.memories.size != loadedStore.memories.size) {
                saveInternal(cleaned)
            }
            return@synchronized cleaned
        }

        // 兼容未配置 storeFile 的内存/单测 SharedPreferences 模式
        val raw = prefs.getString(KEY_STORE, null) ?: return@synchronized PersistedStore()
        val decoded = runCatching { json.decodeFromString<PersistedStore>(raw) }
            .getOrDefault(PersistedStore())
        return@synchronized maybePruneStore(decoded)
    }

    private fun maybePruneStore(store: PersistedStore): PersistedStore {
        if (!pruneInvalidRecordsOnLoad || store.memories.isEmpty()) return store
        val validMemories = PhotoPersistenceContract.pruneInvalidImageRecords(store.memories)
        return if (validMemories.size == store.memories.size) {
            store
        } else {
            store.copy(memories = validMemories)
        }
    }

    fun save(store: PersistedStore) = synchronized(ioLock) {
        saveInternal(store)
    }

    private fun saveInternal(store: PersistedStore) {
        val encoded = json.encodeToString(store)
        val primary = storeFile
        if (primary != null) {
            val backup = resolvedBackupFile(primary)
            val written = PhotoPersistenceContract.writeAtomicallyWithBackup(
                primaryFile = primary,
                backupFile = backup,
                content = encoded,
                isPrimaryValid = ::isValidPersistedStoreJson,
            )
            if (!written) {
                // 极端磁盘异常兜底保留至 SharedPreferences，绝不静默丢片
                prefs.edit().putString(KEY_STORE, encoded).apply()
            }
        } else {
            prefs.edit().putString(KEY_STORE, encoded).apply()
        }
    }

    fun addMemory(record: MemoryRecord): PersistedStore = synchronized(ioLock) {
        val current = load()
        val updatedMemories = listOf(record) + current.memories.filterNot { it.id == record.id }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 更新已有照片的名字、小心情、胶片日期或横/竖排版偏好，并即时持久化到磁盘。
     */
    fun updateMemory(updated: MemoryRecord): PersistedStore = synchronized(ioLock) {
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
        saveInternal(next)
        next
    }

    /**
     * 实时切换并持久化单张展品的 3D 实体画框 PBR 材质与对应卡纸氛围色。
     */
    fun updateFrameStyle(memoryId: String, frameStyle: String, matTheme: String): PersistedStore = synchronized(ioLock) {
        val current = load()
        if (current.memories.none { it.id == memoryId }) return@synchronized current
        val updatedMemories = current.memories.map { existing ->
            if (existing.id == memoryId) {
                existing.copy(frameStyle = frameStyle, matTheme = matTheme)
            } else {
                existing
            }
        }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 后台静默评分完成后，将 7 级稀有度与四维评分结果写入对应照片记录。
     */
    fun updateRating(memoryId: String, rating: PhotoRating): PersistedStore = synchronized(ioLock) {
        val current = load()
        if (current.memories.none { it.id == memoryId }) return@synchronized current
        val updatedMemories = current.memories.map { existing ->
            if (existing.id == memoryId) existing.copy(rating = rating) else existing
        }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 移除单张照片记录并清理其私有图片文件。
     */
    fun deleteMemory(memoryId: String): PersistedStore = synchronized(ioLock) {
        val current = load()
        val target = current.memories.firstOrNull { it.id == memoryId } ?: return@synchronized current
        if (target.photoPath.isNotBlank()) {
            runCatching { File(target.photoPath).takeIf { it.isFile }?.delete() }
        }
        val updatedMemories = current.memories.filterNot { it.id == memoryId }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 两阶段可撤销删除最终提交：在撤销窗到期、连续删除下一张或退后台/销毁时，
     * 原子移除持久化索引条目并物理删除对应本地照片文件，确保应用退出后零悬空。
     */
    fun commitPendingDeletion(memoryId: String, photoPath: String): PersistedStore = synchronized(ioLock) {
        val current = load()
        val target = current.memories.firstOrNull { it.id == memoryId }
        val updatedMemories = current.memories.filterNot { it.id == memoryId }
        val next = if (updatedMemories.size != current.memories.size) {
            current.copy(memories = updatedMemories).also { saveInternal(it) }
        } else {
            current
        }
        val pathsToDelete = linkedSetOf<String>()
        if (photoPath.isNotBlank()) pathsToDelete.add(photoPath)
        target?.photoPath?.takeIf { it.isNotBlank() }?.let { pathsToDelete.add(it) }
        for (path in pathsToDelete) {
            if (PhotoPersistenceContract.isSafeImagePath(path)) {
                runCatching { File(path).takeIf { it.isFile }?.delete() }
            }
        }
        next
    }

    /**
     * 撤销删除时将展品按原始索引精准插回列表并原子持久化（安全钳位索引，绝不越界或重复）。
     */
    fun restoreMemoryAtIndex(record: MemoryRecord, targetIndex: Int): PersistedStore = synchronized(ioLock) {
        val current = load()
        val withoutDuplicate = current.memories.filterNot { it.id == record.id }
        val safeIndex = ExhibitUndoDeleteContract.computeRestoreIndex(
            originalIndex = targetIndex,
            currentListSize = withoutDuplicate.size,
        )
        val restored = ArrayList<MemoryRecord>(withoutDuplicate.size + 1).apply {
            addAll(withoutDuplicate)
            add(safeIndex, record)
        }
        val next = current.copy(memories = restored)
        saveInternal(next)
        next
    }

    fun updateSettings(settings: AppSettings): PersistedStore = synchronized(ioLock) {
        val next = load().copy(settings = settings)
        saveInternal(next)
        next
    }

    fun clearAllRecords(): PersistedStore = synchronized(ioLock) {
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
        saveInternal(next)
        next
    }

    // --- 严格运行在 Dispatchers.IO 的协程持久化接口（入口校验协程取消状态，绝不空转磁盘 IO） ---

    suspend fun loadAsync(): PersistedStore = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        load()
    }

    suspend fun saveAsync(store: PersistedStore) = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        save(store)
    }

    suspend fun addMemoryAsync(record: MemoryRecord): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            addMemory(record)
        }

    suspend fun updateMemoryAsync(updated: MemoryRecord): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            updateMemory(updated)
        }

    suspend fun updateFrameStyleAsync(memoryId: String, frameStyle: String, matTheme: String): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            updateFrameStyle(memoryId, frameStyle, matTheme)
        }

    suspend fun updateRatingAsync(memoryId: String, rating: PhotoRating): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            updateRating(memoryId, rating)
        }

    suspend fun deleteMemoryAsync(memoryId: String): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            deleteMemory(memoryId)
        }

    suspend fun commitPendingDeletionAsync(memoryId: String, photoPath: String): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            commitPendingDeletion(memoryId = memoryId, photoPath = photoPath)
        }

    suspend fun restoreMemoryAtIndexAsync(record: MemoryRecord, targetIndex: Int): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            restoreMemoryAtIndex(record = record, targetIndex = targetIndex)
        }

    suspend fun updateSettingsAsync(settings: AppSettings): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            updateSettings(settings)
        }

    suspend fun clearAllRecordsAsync(): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            clearAllRecords()
        }

    companion object {
        private const val PREFS_NAME = "life_camera_store_v1"
        private const val KEY_STORE = "persisted_store_json"
        private const val STORE_DIR_NAME = "store"
        private const val PRIMARY_INDEX_FILE = "memories_index.json"
        private const val BACKUP_INDEX_FILE = "memories_index.json.bak"

        fun create(context: Context): MemoryRepository {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val storeDir = File(appCtx.filesDir, STORE_DIR_NAME)
            val primaryFile = File(storeDir, PRIMARY_INDEX_FILE)
            val backupFile = File(storeDir, BACKUP_INDEX_FILE)
            return MemoryRepository(
                prefs = prefs,
                photosDir = PhotoStorage.photosDir(appCtx),
                storeFile = primaryFile,
                backupFile = backupFile,
                pruneInvalidRecordsOnLoad = true,
            )
        }
    }
}

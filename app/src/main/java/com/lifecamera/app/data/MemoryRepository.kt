package com.lifecamera.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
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
    /** 关联的语音留声磁带文件路径（兼容老数据默认 null） */
    val voiceMemoPath: String? = null,
    /** 关联的语音留声真实时长（毫秒，兼容老数据默认 0L） */
    val voiceDurationMs: Long = 0L,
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
    @SerialName("preferred_camera_mode")
    val preferredCameraModeName: String = CameraPreferenceContract.DEFAULT_CAMERA_MODE_NAME,
    @SerialName("pro_film_stock_id")
    val proFilmStockId: String = CameraPreferenceContract.DEFAULT_PRO_FILM_STOCK_ID,
    @SerialName("pro_composition_grid_enabled")
    val proCompositionGridEnabled: Boolean = CameraPreferenceContract.DEFAULT_PRO_COMPOSITION_GRID_ENABLED,
    @SerialName("dual_camera_layout")
    val dualCameraLayoutName: String = CameraPreferenceContract.DEFAULT_DUAL_CAMERA_LAYOUT_NAME,
    @SerialName("dual_pip_corner")
    val dualPipCornerName: String = CameraPreferenceContract.DEFAULT_DUAL_PIP_CORNER_NAME,
    @SerialName("preferred_frame_material")
    val preferredFrameMaterialName: String = CameraPreferenceContract.DEFAULT_FRAME_MATERIAL_NAME,
    @SerialName("pico_aspect_ratio_id")
    val picoAspectRatioId: String = CameraPreferenceContract.DEFAULT_PICO_ASPECT_RATIO_ID,
    @SerialName("pro_aspect_ratio_id")
    val proAspectRatioId: String = CameraPreferenceContract.DEFAULT_PRO_ASPECT_RATIO_ID,
) {
    fun toCameraPreferenceSnapshot(): CameraPreferenceSnapshot = CameraPreferenceSnapshot(
        preferredCameraModeName = preferredCameraModeName,
        proFilmStockId = proFilmStockId,
        proCompositionGridEnabled = proCompositionGridEnabled,
        dualCameraLayoutName = dualCameraLayoutName,
        dualPipCornerName = dualPipCornerName,
        preferredFrameMaterialName = preferredFrameMaterialName,
        picoAspectRatioId = picoAspectRatioId,
        proAspectRatioId = proAspectRatioId,
    )

    fun withCameraPreferences(snapshot: CameraPreferenceSnapshot): AppSettings = copy(
        preferredCameraModeName = snapshot.preferredCameraModeName,
        proFilmStockId = snapshot.proFilmStockId,
        proCompositionGridEnabled = snapshot.proCompositionGridEnabled,
        dualCameraLayoutName = snapshot.dualCameraLayoutName,
        dualPipCornerName = snapshot.dualPipCornerName,
        preferredFrameMaterialName = snapshot.preferredFrameMaterialName,
        picoAspectRatioId = snapshot.picoAspectRatioId,
        proAspectRatioId = snapshot.proAspectRatioId,
    )
}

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
    private val voiceMemosDir: File? = null,
) {
    private val ioLock = Any()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _storeFlow = MutableStateFlow(PersistedStore())

    /** 当前图库持久化快照的不可变 StateFlow，供上层轻量观测。 */
    val storeFlow: StateFlow<PersistedStore> = _storeFlow.asStateFlow()

    private val _idIndexMapFlow = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** 衍生不可变 `id -> index` 查找映射，支持 500+ 大规模图库 `O(1)` 定位。 */
    val idIndexMapFlow: StateFlow<Map<String, Int>> = _idIndexMapFlow.asStateFlow()

    private var cachedStore: PersistedStore? = null
    private var lastPersistedEncodedJson: String? = null

    /** 最近一次读取的自愈诊断信息（正常读取主文件时为 null） */
    @Volatile
    var lastRecoveryDiagnostic: String? = null
        private set

    /** 最近一次跨版本 Schema 迁移与坏账隔离报告（便于观测与诊断） */
    @Volatile
    var lastMigrationReport: MigrationReport? = null
        private set

    /**
     * 基于衍生 `id -> index` 映射执行 `O(1)` 展品索引查找。
     */
    fun findIndexById(recordId: String?): Int? =
        GalleryScalabilityContract.resolveRecordIndexById(_idIndexMapFlow.value, recordId)

    private fun publishSnapshotLocked(store: PersistedStore) {
        val memoriesUnchanged = cachedStore != null && cachedStore?.memories === store.memories
        cachedStore = store
        _storeFlow.value = store
        if (!memoriesUnchanged) {
            _idIndexMapFlow.value = GalleryScalabilityContract.buildRecordIdIndexMap(store.memories)
        }
    }

    private fun currentSnapshotLocked(): PersistedStore = cachedStore ?: load()

    private fun resolvedBackupFile(primary: File): File =
        backupFile ?: File(primary.absoluteFile.parentFile, "${primary.name}.bak")

    private fun isValidPersistedStoreJson(raw: String): Boolean {
        val outcome = MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries(raw)
        return !outcome.report.isWholePayloadCorrupt
    }

    fun load(): PersistedStore = synchronized(ioLock) {
        val primary = storeFile
        if (primary != null) {
            val backup = resolvedBackupFile(primary)
            val hasFileStore = (primary.exists() && primary.length() > 0L) ||
                (backup.exists() && backup.length() > 0L)

            val loadedStore = if (!hasFileStore) {
                // 老版本升级无感迁移旧版 SharedPreferences 索引至原子双备份文件（含坏账隔离与缺省补齐）
                val legacyRaw = prefs.getString(KEY_STORE, null)
                if (!legacyRaw.isNullOrBlank()) {
                    val outcome = MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries(legacyRaw)
                    if (!outcome.report.isWholePayloadCorrupt) {
                        lastMigrationReport = outcome.report
                        lastRecoveryDiagnostic = "已将旧版索引无缝迁移至原子双备份文件"
                        val cleanedMigrated = maybePruneStore(outcome.store)
                        saveInternal(cleanedMigrated)
                        return@synchronized cleanedMigrated
                    }
                }
                lastMigrationReport = null
                lastRecoveryDiagnostic = null
                PersistedStore()
            } else {
                var observedReport: MigrationReport? = null
                val readResult = PhotoPersistenceContract.readWithBackupFallback(
                    primaryFile = primary,
                    backupFile = backup,
                    parse = { raw ->
                        val outcome = MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries(raw)
                        if (outcome.report.isWholePayloadCorrupt) {
                            error(outcome.report.quarantinedSummaries.firstOrNull() ?: "索引文件主体结构损坏")
                        }
                        observedReport = outcome.report
                        outcome.store
                    },
                    fallbackValue = { PersistedStore() },
                )
                lastMigrationReport = observedReport
                lastRecoveryDiagnostic = readResult.diagnostic
                readResult.value
            }

            val cleaned = maybePruneStore(loadedStore)
            val shouldRewriteHealed = cleaned.memories.size != loadedStore.memories.size ||
                (lastMigrationReport?.quarantinedCount ?: 0) > 0
            if (shouldRewriteHealed) {
                saveInternal(cleaned)
            } else {
                publishSnapshotLocked(cleaned)
                lastPersistedEncodedJson = runCatching { json.encodeToString(cleaned) }.getOrNull()
            }
            return@synchronized cleaned
        }

        // 兼容未配置 storeFile 的内存/单测 SharedPreferences 模式
        val raw = prefs.getString(KEY_STORE, null)
        if (raw == null) {
            val empty = PersistedStore()
            lastMigrationReport = null
            publishSnapshotLocked(empty)
            lastPersistedEncodedJson = null
            return@synchronized empty
        }
        val outcome = MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries(raw)
        lastMigrationReport = outcome.report
        val decoded = if (outcome.report.isWholePayloadCorrupt) PersistedStore() else outcome.store
        val cleaned = maybePruneStore(decoded)
        publishSnapshotLocked(cleaned)
        lastPersistedEncodedJson = raw
        return@synchronized cleaned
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
        publishSnapshotLocked(store)
        val encoded = json.encodeToString(store)
        val primary = storeFile
        // 去重防抖写入：若序列化内容与最近一次已落盘快照完全一致且目标存储存在，则跳过冗余磁盘写入
        val backingStoreReady = primary == null || (primary.exists() && primary.length() > 0L)
        if (encoded == lastPersistedEncodedJson && backingStoreReady) {
            return
        }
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
            lastPersistedEncodedJson = encoded
        } else {
            prefs.edit().putString(KEY_STORE, encoded).apply()
            lastPersistedEncodedJson = encoded
        }
    }

    fun addMemory(record: MemoryRecord): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        val existingIndex = GalleryScalabilityContract.resolveRecordIndexById(_idIndexMapFlow.value, record.id)
        val updatedMemories = ArrayList<MemoryRecord>(current.memories.size + 1).apply {
            add(record)
            for (i in current.memories.indices) {
                if (i != existingIndex && current.memories[i].id != record.id) {
                    add(current.memories[i])
                }
            }
        }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 批量原子置顶追加多张导入照片（按输入列表最后一张位于 index 0 的顺序落盘，与逐张 addMemory 终态顺序严格一致），
     * 避免批量导入过程中反复改写列表引发画廊后台重组与索引跳动。
     */
    fun addMemories(records: List<MemoryRecord>): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        if (records.isEmpty()) return@synchronized current
        val incomingOrdered = ArrayList<MemoryRecord>(records.size)
        val incomingIds = HashSet<String>(records.size * 2)
        for (i in records.lastIndex downTo 0) {
            val rec = records[i]
            if (incomingIds.add(rec.id)) {
                incomingOrdered.add(rec)
            }
        }
        val updatedMemories = ArrayList<MemoryRecord>(incomingOrdered.size + current.memories.size).apply {
            addAll(incomingOrdered)
            for (existing in current.memories) {
                if (existing.id !in incomingIds) {
                    add(existing)
                }
            }
        }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 更新已有照片的名字、小心情、胶片日期或横/竖排版偏好，并即时持久化到磁盘。
     */
    fun updateMemory(updated: MemoryRecord): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        val targetIndex = GalleryScalabilityContract.resolveRecordIndexById(_idIndexMapFlow.value, updated.id)
            ?: return@synchronized current
        if (targetIndex !in current.memories.indices) return@synchronized current
        if (current.memories[targetIndex] == updated) return@synchronized current
        val updatedMemories = ArrayList<MemoryRecord>(current.memories).apply {
            this[targetIndex] = updated
        }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 实时切换并持久化单张展品的 3D 实体画框 PBR 材质与对应卡纸氛围色。
     */
    fun updateFrameStyle(memoryId: String, frameStyle: String, matTheme: String): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        val targetIndex = GalleryScalabilityContract.resolveRecordIndexById(_idIndexMapFlow.value, memoryId)
            ?: return@synchronized current
        if (targetIndex !in current.memories.indices) return@synchronized current
        val existing = current.memories[targetIndex]
        if (existing.frameStyle == frameStyle && existing.matTheme == matTheme) {
            return@synchronized current
        }
        val updatedMemories = ArrayList<MemoryRecord>(current.memories).apply {
            this[targetIndex] = existing.copy(frameStyle = frameStyle, matTheme = matTheme)
        }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 后台静默评分完成后，将 7 级稀有度与四维评分结果写入对应照片记录。
     */
    fun updateRating(memoryId: String, rating: PhotoRating): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        val targetIndex = GalleryScalabilityContract.resolveRecordIndexById(_idIndexMapFlow.value, memoryId)
            ?: return@synchronized current
        if (targetIndex !in current.memories.indices) return@synchronized current
        val existing = current.memories[targetIndex]
        if (existing.rating == rating) return@synchronized current
        val updatedMemories = ArrayList<MemoryRecord>(current.memories).apply {
            this[targetIndex] = existing.copy(rating = rating)
        }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 移除单张照片记录并清理其私有图片文件。
     */
    fun deleteMemory(memoryId: String): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        val targetIndex = GalleryScalabilityContract.resolveRecordIndexById(_idIndexMapFlow.value, memoryId)
            ?: return@synchronized current
        val target = current.memories.getOrNull(targetIndex) ?: return@synchronized current
        if (target.photoPath.isNotBlank()) {
            runCatching { File(target.photoPath).takeIf { it.isFile }?.delete() }
        }
        voiceMemosDir?.let { dir ->
            VoiceMemoStorage.deleteVoiceMemoSync(dir, memoryId)
        }
        val updatedMemories = ArrayList<MemoryRecord>((current.memories.size - 1).coerceAtLeast(0)).apply {
            for (i in current.memories.indices) {
                if (i != targetIndex && current.memories[i].id != memoryId) {
                    add(current.memories[i])
                }
            }
        }
        val next = current.copy(memories = updatedMemories)
        saveInternal(next)
        next
    }

    /**
     * 两阶段可撤销删除最终提交：在撤销窗到期、连续删除下一张或退后台/销毁时，
     * 原子移除持久化索引条目并物理删除对应本地照片文件，确保应用退出后零悬空。
     */
    fun commitPendingDeletion(memoryId: String, photoPath: String): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        val targetIndex = GalleryScalabilityContract.resolveRecordIndexById(_idIndexMapFlow.value, memoryId)
        val target = targetIndex?.let { current.memories.getOrNull(it) }
        val updatedMemories = if (target != null) {
            ArrayList<MemoryRecord>((current.memories.size - 1).coerceAtLeast(0)).apply {
                for (i in current.memories.indices) {
                    if (i != targetIndex && current.memories[i].id != memoryId) {
                        add(current.memories[i])
                    }
                }
            }
        } else {
            current.memories
        }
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
        voiceMemosDir?.let { dir ->
            VoiceMemoStorage.deleteVoiceMemoSync(dir, memoryId)
        }
        next
    }

    /**
     * 撤销删除时将展品按原始索引精准插回列表并原子持久化（安全钳位索引，绝不越界或重复）。
     */
    fun restoreMemoryAtIndex(record: MemoryRecord, targetIndex: Int): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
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
        val current = currentSnapshotLocked()
        if (current.settings == settings) return@synchronized current
        val next = current.copy(settings = settings)
        saveInternal(next)
        next
    }

    /**
     * 读取经 [CameraPreferenceContract.sanitizeCameraPreferences] 清洗后的当前相机拨盘偏好快照。
     */
    fun getCameraPreferences(): CameraPreferenceSnapshot = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        CameraPreferenceContract.sanitizeCameraPreferences(
            raw = current.settings.toCameraPreferenceSnapshot(),
        )
    }

    /**
     * 静默更新相机拨盘持久化偏好：
     * - 先经 [CameraPreferenceContract.sanitizeCameraPreferences] 清洗异常值；
     * - 再经 [CameraPreferenceContract.hasMeaningfulPreferenceChange] 过滤无实质变更调用；
     * - 仅在真正变化时复用现有 `.tmp + fd.sync() + .bak` 原子去重落盘管线，且不影响 `O(1)` 展品索引。
     */
    fun updateCameraPreferences(
        transform: (CameraPreferenceSnapshot) -> CameraPreferenceSnapshot,
    ): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
        val previousSanitized = CameraPreferenceContract.sanitizeCameraPreferences(
            raw = current.settings.toCameraPreferenceSnapshot(),
        )
        val transformed = transform(previousSanitized)
        val nextSanitized = CameraPreferenceContract.sanitizeCameraPreferences(raw = transformed)
        if (!CameraPreferenceContract.hasMeaningfulPreferenceChange(previousSanitized, nextSanitized)) {
            return@synchronized current
        }
        val nextSettings = current.settings.withCameraPreferences(nextSanitized)
        val nextStore = current.copy(settings = nextSettings)
        saveInternal(nextStore)
        nextStore
    }

    fun clearAllRecords(): PersistedStore = synchronized(ioLock) {
        val current = currentSnapshotLocked()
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
        voiceMemosDir?.listFiles()?.forEach { file ->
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

    suspend fun addMemoriesAsync(records: List<MemoryRecord>): PersistedStore =
        withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            addMemories(records)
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

    suspend fun updateCameraPreferencesAsync(
        transform: (CameraPreferenceSnapshot) -> CameraPreferenceSnapshot,
    ): PersistedStore = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        updateCameraPreferences(transform)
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
                photosDir = File(appCtx.filesDir, "photos"),
                storeFile = primaryFile,
                backupFile = backupFile,
                pruneInvalidRecordsOnLoad = true,
                voiceMemosDir = VoiceMemoStorage.voiceMemosDirectory(appCtx),
            )
        }
    }
}

package com.lifecamera.app.data

import android.content.Context
import com.lifecamera.app.ui.journal.PaperJournalAutosavePolicySpec
import com.lifecamera.app.ui.journal.PaperJournalDocument
import com.lifecamera.app.ui.museum.PaperJournalMemoryCacheContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * iOS Paper 手账文档原子持久化存储与有界 LRU 内存缓存（按 `photoId` 独立落盘至应用私有目录）。
 *
 * 可靠性、一致性与零卡顿保障：
 * - 写入采用两阶段原子提交：同目录 `.tmp` 写入 -> `FileDescriptor.sync()` 刷盘 -> 原子 `Files.move` 重命名；
 * - 内置线程安全有界 LRU 内存缓存（容量 [MAX_MEMORY_CACHE_ENTRIES] = 32）与单调递增 [journalRevision] 变更通知；
 * - 详情页保存或删除成功后同步更新内存缓存并递增 [journalRevision]，首页 3D 画框毫秒级即时同步；
 * - 提供非阻塞内存快查 [peekCachedDocument] 与异步加载 [loadDocumentCached]（严格在 `Dispatchers.IO` 读盘）；
 * - 无对应文件时安全返回空文档 [PaperJournalDocument.empty]，读取损坏 JSON 自动自愈绝不崩溃；
 * - 文件名严格清洗，防御路径穿越（`..` / `/` / `\`）与控制字符注入。
 */
object PaperJournalStorage {

    private const val JOURNAL_DIR_NAME: String = "paper_journals"
    private const val FILE_EXTENSION: String = ".json"
    private const val TMP_SUFFIX: String = PaperJournalAutosavePolicySpec.TMP_FILE_SUFFIX

    /** 内存 LRU 缓存最大文档容量（默认 32 份）。 */
    const val MAX_MEMORY_CACHE_ENTRIES: Int = PaperJournalMemoryCacheContract.DEFAULT_MAX_CACHE_ENTRIES

    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
    }

    private val cacheLock = Any()
    private val ioLock = Any()
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dirtyDraftKeys = HashSet<String>()

    private val memoryLruCache = object : LinkedHashMap<String, PaperJournalDocument>(
        MAX_MEMORY_CACHE_ENTRIES + 2,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, PaperJournalDocument>?,
        ): Boolean {
            if (!PaperJournalMemoryCacheContract.shouldEvictEldest(size, MAX_MEMORY_CACHE_ENTRIES)) {
                return false
            }
            val eldestKey = eldest?.key ?: return true
            return !dirtyDraftKeys.contains(eldestKey)
        }
    }

    private val _journalRevision = MutableStateFlow(0L)

    /** 全局手账文档变更版本号（每次保存或删除落盘成功后单调递增）。 */
    val journalRevision: StateFlow<Long> = _journalRevision.asStateFlow()

    /** 获取应用私有目录下的手账存储根目录。 */
    fun journalDirectory(context: Context): File = File(context.filesDir, JOURNAL_DIR_NAME)

    private fun normalizeCacheKey(photoId: String): String = sanitizePhotoIdForFilename(photoId)

    /** 标记指定照片存在未落盘的手账脏草稿，低内存裁剪时严禁驱逐该条目。 */
    fun markDraftDirty(photoId: String) {
        if (photoId.isBlank()) return
        val key = normalizeCacheKey(photoId)
        synchronized(cacheLock) {
            dirtyDraftKeys.add(key)
        }
    }

    /** 标记指定照片的手账草稿已安全落盘，解除低内存保护锁。 */
    fun markDraftClean(photoId: String) {
        if (photoId.isBlank()) return
        val key = normalizeCacheKey(photoId)
        synchronized(cacheLock) {
            dirtyDraftKeys.remove(key)
        }
    }

    /** 当前是否存在尚未落盘的手账脏草稿。 */
    fun hasDirtyDrafts(): Boolean = synchronized(cacheLock) {
        dirtyDraftKeys.isNotEmpty()
    }

    /** 清空脏草稿保护标记（仅供单元测试重置状态）。 */
    internal fun clearDirtyDraftMarkers() {
        synchronized(cacheLock) {
            dirtyDraftKeys.clear()
        }
    }

    /**
     * 非阻塞内存 LRU 快查（零磁盘 I/O，可安全在组合期初始化状态）。
     * 命中返回缓存文档（含已知为空的负缓存文档），未命中返回 `null`。
     */
    fun peekCachedDocument(photoId: String): PaperJournalDocument? {
        if (photoId.isBlank()) return null
        val key = normalizeCacheKey(photoId)
        return synchronized(cacheLock) {
            memoryLruCache[key]
        }
    }

    /** 将指定文档写入有界 LRU 内存缓存（线程安全）。 */
    internal fun putCachedDocument(photoId: String, document: PaperJournalDocument) {
        if (photoId.isBlank()) return
        val key = normalizeCacheKey(photoId)
        val cleanDoc = document.sanitized()
        synchronized(cacheLock) {
            memoryLruCache[key] = cleanDoc
        }
    }

    /** 返回当前有界 LRU 内存缓存中的文档条目数（供单元测试校验容量上限）。 */
    fun cachedEntryCount(): Int = synchronized(cacheLock) {
        memoryLruCache.size
    }

    /**
     * 按分级内存压力安全水位收缩手账 LRU 内存缓存：
     * - 仅淘汰已落盘的干净条目（按最久未使用顺序），当 [preserveDirtyDrafts] 为 `true` 时绝不驱逐未落盘脏草稿；
     * - 返回本次实际释放的干净条目数量。
     */
    fun trimMemoryCache(
        targetMaxEntries: Int,
        preserveDirtyDrafts: Boolean = true,
    ): Int {
        val safeTarget = targetMaxEntries.coerceAtLeast(0)
        return synchronized(cacheLock) {
            if (memoryLruCache.size <= safeTarget) return@synchronized 0
            var removed = 0
            val iterator = memoryLruCache.entries.iterator()
            while (iterator.hasNext() && memoryLruCache.size > safeTarget) {
                val entry = iterator.next()
                if (preserveDirtyDrafts && dirtyDraftKeys.contains(entry.key)) {
                    continue
                }
                iterator.remove()
                removed++
            }
            removed
        }
    }

    /** 清空已落盘的手账 LRU 内存缓存（接入 `LifeCameraApplication` 低内存与修剪回调，严格保留未落盘脏草稿）。 */
    fun clearMemoryCache() {
        trimMemoryCache(targetMaxEntries = 0, preserveDirtyDrafts = true)
    }

    private fun updateCacheAndBumpRevision(photoId: String, document: PaperJournalDocument) {
        val key = normalizeCacheKey(photoId)
        val cleanDoc = document.sanitized()
        synchronized(cacheLock) {
            if (photoId.isNotBlank()) {
                memoryLruCache[key] = cleanDoc
                dirtyDraftKeys.remove(key)
            }
            _journalRevision.value = PaperJournalMemoryCacheContract.nextRevision(_journalRevision.value)
        }
    }

    /** 将任意 `photoId` 清洗为安全单层文件名，防御路径穿越与非法字符。 */
    fun sanitizePhotoIdForFilename(photoId: String): String {
        val trimmed = photoId.trim()
        if (trimmed.isEmpty()) return "unknown_photo"
        val cleaned = buildString(trimmed.length) {
            for (ch in trimmed) {
                if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-') {
                    append(ch)
                } else {
                    append('_')
                }
            }
        }.trim('_')
        return cleaned.ifEmpty { "photo_${trimmed.hashCode().toUInt()}" }.take(96)
    }

    /** 解析指定 `photoId` 在 `baseDir` 下的目标持久化文件。 */
    fun resolveDocumentFile(baseDir: File, photoId: String): File =
        File(baseDir, "${sanitizePhotoIdForFilename(photoId)}$FILE_EXTENSION")

    /**
     * 同步读取指定照片的手账文档（供纯 JVM 单测与 IO 线程调用）。
     * - 文件不存在或为空：返回 [PaperJournalDocument.empty]；
     * - JSON 损坏/截断/反序列化异常：安全自愈返回 [PaperJournalDocument.empty]，绝不崩溃。
     */
    fun loadDocumentSync(baseDir: File, photoId: String): PaperJournalDocument = synchronized(ioLock) {
        val file = resolveDocumentFile(baseDir, photoId)
        if (!file.exists() || !file.isFile) {
            return@synchronized PaperJournalAutosavePolicySpec.createCorruptedFallbackDocument(photoId)
        }
        if (file.length() <= 0L) {
            runCatching { file.delete() }
            return@synchronized PaperJournalAutosavePolicySpec.createCorruptedFallbackDocument(photoId)
        }
        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            if (PaperJournalAutosavePolicySpec.shouldTreatPayloadAsCorrupted(raw)) {
                runCatching { file.delete() }
                return@synchronized PaperJournalAutosavePolicySpec.createCorruptedFallbackDocument(photoId)
            }
            val migrated = MediaStoreExifAndMigrationIntegrityContract.migratePaperJournalJson(
                rawJson = raw,
                photoIdFallback = photoId,
            )
            if (migrated.report.isWholePayloadCorrupt) {
                runCatching { file.delete() }
                return@synchronized PaperJournalAutosavePolicySpec.createCorruptedFallbackDocument(photoId)
            }
            migrated.document
        }.getOrElse {
            // 读取损坏/截断 JSON 时安全自愈：移除损坏手账文件并返回空文档，绝不崩溃或触碰原图
            runCatching { file.delete() }
            PaperJournalAutosavePolicySpec.createCorruptedFallbackDocument(photoId)
        }
    }

    /**
     * 缓存优先同步加载（供 IO 线程与纯 JVM 单元测试验证 LRU 命中与回填行为）。
     */
    fun loadDocumentCachedSync(baseDir: File, photoId: String): PaperJournalDocument {
        if (photoId.isBlank()) return PaperJournalDocument.empty(photoId)
        peekCachedDocument(photoId)?.let { return it }
        val loaded = loadDocumentSync(baseDir, photoId)
        putCachedDocument(photoId, loaded)
        return loaded
    }

    /**
     * 同步原子写入指定照片的手账文档（`.tmp` + `fsync` + `rename`）。
     * 若文档内笔迹、贴纸与文字便签全部为空则清理旧文件，避免残留空 JSON 垃圾。
     * 落盘成功后同步更新有界 LRU 内存缓存并递增 [journalRevision]。
     */
    fun saveDocumentSync(baseDir: File, document: PaperJournalDocument): Boolean = synchronized(ioLock) {
        val sanitizedDoc = document.sanitized()
        val targetFile = resolveDocumentFile(baseDir, sanitizedDoc.photoId)
        if (!sanitizedDoc.hasJournalContent) {
            val deletedOrClean = if (targetFile.exists()) {
                runCatching { targetFile.delete() }.getOrDefault(false)
            } else {
                true
            }
            if (deletedOrClean) {
                updateCacheAndBumpRevision(
                    photoId = sanitizedDoc.photoId,
                    document = PaperJournalDocument.empty(sanitizedDoc.photoId),
                )
            }
            return@synchronized deletedOrClean
        }
        val parent = targetFile.absoluteFile.parentFile ?: return@synchronized false
        val tmpFile = File(parent, PaperJournalAutosavePolicySpec.buildAtomicTmpFileName(targetFile.name))
        try {
            if (!parent.exists()) {
                parent.mkdirs()
            }
            val encoded = json.encodeToString(sanitizedDoc)
            val bytes = encoded.toByteArray(Charsets.UTF_8)
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            atomicRename(tmpFile, targetFile)
            updateCacheAndBumpRevision(
                photoId = sanitizedDoc.photoId,
                document = sanitizedDoc,
            )
            true
        } catch (_: Throwable) {
            false
        } finally {
            if (tmpFile.exists()) {
                runCatching { tmpFile.delete() }
            }
        }
    }

    /**
     * 同步删除指定照片的手账文件。
     * 删除成功后同步将内存缓存更新为空文档并递增 [journalRevision]。
     */
    fun deleteDocumentSync(baseDir: File, photoId: String): Boolean = synchronized(ioLock) {
        val file = resolveDocumentFile(baseDir, photoId)
        val deletedOrMissing = if (!file.exists()) {
            true
        } else {
            runCatching { file.delete() }.getOrDefault(false)
        }
        if (deletedOrMissing) {
            updateCacheAndBumpRevision(
                photoId = photoId,
                document = PaperJournalDocument.empty(photoId),
            )
        }
        deletedOrMissing
    }

    /**
     * 缓存优先异步加载手账文档：
     * - 命中内存 LRU 缓存时直接返回，零磁盘 I/O；
     * - 未命中时严格在 `Dispatchers.IO` 读盘并回填至有界 LRU 缓存。
     */
    suspend fun loadDocumentCached(context: Context, photoId: String): PaperJournalDocument {
        if (photoId.isBlank()) return PaperJournalDocument.empty(photoId)
        peekCachedDocument(photoId)?.let { return it }
        val appContext = context.applicationContext
        val loaded = withContext(Dispatchers.IO) {
            loadDocumentSync(journalDirectory(appContext), photoId)
        }
        putCachedDocument(photoId, loaded)
        return loaded
    }

    /** 异步在 `Dispatchers.IO` 加载手账文档并同步回填缓存（保持既有调用兼容与协程取消卫生）。 */
    suspend fun loadDocument(context: Context, photoId: String): PaperJournalDocument {
        val appContext = context.applicationContext
        val loaded = withContext(Dispatchers.IO) {
            loadDocumentSync(journalDirectory(appContext), photoId)
        }
        putCachedDocument(photoId, loaded)
        return loaded
    }

    /** 异步在 `Dispatchers.IO` 原子保存手账文档（保持协程取消卫生）。 */
    suspend fun saveDocument(context: Context, document: PaperJournalDocument): Boolean =
        withContext(Dispatchers.IO) {
            saveDocumentSync(journalDirectory(context.applicationContext), document)
        }

    /**
     * 供 `ON_PAUSE` / `ON_STOP` / `onDispose` 触发的非阻塞后台立即刷盘：
     * - 绑定独立 `SupervisorJob + Dispatchers.IO` 作用域，严禁阻塞主线程 I/O；
     * - 即使详情页 Composable 已退出组合树，后台原子写盘仍会完整提交，绝不丢失最后一笔创作。
     */
    fun saveDocumentAsync(
        context: Context,
        document: PaperJournalDocument,
        onComplete: ((Boolean) -> Unit)? = null,
    ) {
        val appContext = context.applicationContext
        persistenceScope.launch {
            val saved = saveDocumentSync(journalDirectory(appContext), document)
            onComplete?.invoke(saved)
        }
    }

    /** 异步在 `Dispatchers.IO` 删除手账文档。 */
    suspend fun deleteDocument(context: Context, photoId: String): Boolean =
        withContext(Dispatchers.IO) {
            deleteDocumentSync(journalDirectory(context.applicationContext), photoId)
        }

    private fun atomicRename(sourceTmp: File, destination: File) {
        try {
            Files.move(
                sourceTmp.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                sourceTmp.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
